#!/usr/bin/env python3
"""
Sinh bộ dữ liệu huấn luyện SFT (.jsonl) cho mô hình Qwen3-8B (chẩn đoán điểm mạnh/yếu & lộ trình LUMI).
- Khớp 100% công thức toán học của Backend Java (trọng số 50/35/15 + làm mượt Bayes m=5, C=0.5 + gom cụm 0.8).
- Phủ đều 8 nhóm chân dung học sinh thực tế trên danh mục SGK chuẩn Lớp 1-9.
- Hỗ trợ 2 chế độ: --mode offline (mẫu câu sư phạm đa dạng, chạy tức thì) và --mode distill (làm giàu qua Gemini API).
"""

from __future__ import annotations

import argparse
import json
import os
import random
import time
import urllib.error
import urllib.request
from decimal import Decimal, ROUND_HALF_UP
from pathlib import Path
from typing import Any


WEIGHT_EASY = Decimal("50")
WEIGHT_MEDIUM = Decimal("35")
WEIGHT_HARD = Decimal("15")
BAYES_M = Decimal("5")
BAYES_C = Decimal("0.50")
BAYES_PRIOR_NUM = BAYES_M * BAYES_C  # 2.50
HUNDRED = Decimal("100")

SYSTEM_PROMPT = (
    "Bạn là chuyên gia cố vấn học tập cá nhân hóa của nền tảng giáo dục LUMI (Chương trình GDPT 2018 từ Lớp 1 đến Lớp 9).\n"
    "Dựa trên hồ sơ năng lực thực tế của học sinh (đã tính theo trọng số Dễ 50% - Trung bình 35% - Khó 15%, làm mượt Bayes m=5, C=0.5 và quan hệ tiên quyết), "
    "hãy phân tích điểm mạnh, nguyên nhân lỗ hổng kiến thức và lý do ưu tiên ôn tập cho từng bước.\n"
    "Quy tắc bắt buộc:\n"
    "1. Chỉ sử dụng đúng số liệu % và số câu trong dữ liệu đầu vào, tuyệt đối không tự bịa thêm con số hay tên bài học ngoài danh sách.\n"
    "2. Phân biệt rõ bản chất lỗ hổng dựa trên phân bố Dễ/TB/Khó và độ tin cậy (số câu đã làm).\n"
    "3. Chỉ trả về duy nhất 1 JSON object hợp lệ (không dùng markdown code fence), đúng cấu trúc:\n"
    '{"overallSummary":"...","strengths":["..."],"weaknesses":["..."],"stepReasons":["..."]}\n'
    "trong đó mảng stepReasons có đúng số phần tử và thứ tự tương ứng với candidateSteps."
)

STUDENT_LAST_NAMES = ["Nguyễn", "Trần", "Lê", "Phạm", "Hoàng", "Vũ", "Đặng", "Bùi", "Đỗ", "Hồ", "Ngô", "Dương"]
STUDENT_MID_NAMES = ["Minh", "Hoàng", "Gia", "Bảo", "Thanh", "Phương", "Quốc", "Đức", "Ngọc", "Thảo", "Tuấn", "ánh"]
STUDENT_FIRST_NAMES = ["Nam", "An", "Linh", "Huy", "Châu", "Khang", "Vy", "Phúc", "Mai", "Quân", "Hà", "Long", "Nhi", "Khôi"]

ARCHETYPES = [
    "foundational_gap",
    "stretch_needed",
    "prerequisite_bottleneck",
    "low_evidence",
    "similar_recovery",
    "chapter_imbalance",
    "high_mastery",
    "early_stage",
]


def round_scale(val: Decimal, scale: int) -> Decimal:
    quant = Decimal("1") if scale == 0 else Decimal("1." + ("0" * scale))
    return val.quantize(quant, rounding=ROUND_HALF_UP)


def format_decimal_prose(val: Decimal | float | None) -> str:
    """Giống hệt StudentRoadmapServiceImpl.formatDecimal(BigDecimal)."""
    if val is None:
        return "0"
    d = Decimal(str(val))
    rounded1 = round_scale(d, 1)
    stripped = rounded1.normalize()
    if stripped == stripped.to_integral():
        return str(int(stripped))
    return f"{rounded1:.1f}"


def format_credit_str(val: Decimal) -> str:
    rounded2 = round_scale(val, 2)
    if rounded2 == rounded2.to_integral():
        return str(int(rounded2))
    s = f"{rounded2:.2f}".rstrip("0").rstrip(".")
    return s


def format_tier_ratio(credit: Decimal, count: int) -> str:
    if count <= 0:
        return "0/0"
    return f"{format_credit_str(credit)}/{count}"


def compute_node_scores(
    easy_credit: Decimal,
    easy_count: int,
    med_credit: Decimal,
    med_count: int,
    hard_credit: Decimal,
    hard_count: int,
) -> tuple[Decimal, Decimal]:
    """Tính masteryScore và bayesianMasteryScore khớp 100% từng chữ số thập phân với Java."""
    active_w = Decimal("0")
    raw_sum = Decimal("0")
    bayes_sum = Decimal("0")

    for w, cred, cnt in (
        (WEIGHT_EASY, easy_credit, easy_count),
        (WEIGHT_MEDIUM, med_credit, med_count),
        (WEIGHT_HARD, hard_credit, hard_count),
    ):
        if cnt > 0:
            active_w += w
            p_raw = round_scale(cred / Decimal(cnt), 10)
            p_bayes = round_scale((cred + BAYES_PRIOR_NUM) / (Decimal(cnt) + BAYES_M), 10)
            raw_sum += w * p_raw
            bayes_sum += w * p_bayes

    if active_w == 0:
        return Decimal("0.00"), Decimal("50.00")

    mastery = round_scale((raw_sum * HUNDRED) / active_w, 2)
    bayes = round_scale((bayes_sum * HUNDRED) / active_w, 2)
    mastery = max(Decimal("0.00"), min(HUNDRED, mastery))
    bayes = max(Decimal("0.00"), min(HUNDRED, bayes))
    return mastery, bayes


def sample_credit(rng: random.Random, count: int, mode: str) -> Decimal:
    """Sinh tổng điểm quy đổi hợp lệ (tổ hợp của 1.0, 0.8 và 0.0) cho count cụm câu."""
    if count <= 0:
        return Decimal("0.00")

    credits = Decimal("0.00")
    for _ in range(count):
        r = rng.random()
        if mode == "perfect":
            credits += Decimal("1.00")
        elif mode == "strong":
            credits += Decimal("1.00") if r < 0.85 else (Decimal("0.80") if r < 0.96 else Decimal("0.00"))
        elif mode == "similar_heavy":
            credits += Decimal("0.80") if r < 0.68 else (Decimal("1.00") if r < 0.85 else Decimal("0.00"))
        elif mode == "moderate":
            credits += Decimal("1.00") if r < 0.58 else (Decimal("0.80") if r < 0.78 else Decimal("0.00"))
        elif mode == "weak":
            credits += Decimal("1.00") if r < 0.25 else (Decimal("0.80") if r < 0.40 else Decimal("0.00"))
        else:  # very_weak
            credits += Decimal("1.00") if r < 0.12 else (Decimal("0.80") if r < 0.22 else Decimal("0.00"))
    return round_scale(credits, 2)


def make_practiced_tag(
    lesson: dict[str, Any],
    grade: int,
    semester: int,
    chapter_title: str,
    easy_cnt: int,
    easy_cred: Decimal,
    med_cnt: int,
    med_cred: Decimal,
    hard_cnt: int,
    hard_cred: Decimal,
) -> dict[str, Any]:
    mastery, bayes = compute_node_scores(easy_cred, easy_cnt, med_cred, med_cnt, hard_cred, hard_cnt)
    evidence = easy_cnt + med_cnt + hard_cnt
    return {
        "nodeId": lesson["nodeId"],
        "grade": grade,
        "semester": semester,
        "chapter": chapter_title,
        "title": lesson["title"],
        "masteryScore": float(mastery),
        "bayesianMasteryScore": float(bayes),
        "evidenceCount": evidence,
        "tiers": {
            "easy": format_tier_ratio(easy_cred, easy_cnt),
            "medium": format_tier_ratio(med_cred, med_cnt),
            "hard": format_tier_ratio(hard_cred, hard_cnt),
        },
        "prerequisites": list(lesson.get("prerequisites", [])),
        "_meta": {
            "masteryDec": mastery,
            "bayesDec": bayes,
            "easyCnt": easy_cnt,
            "easyCred": easy_cred,
            "medCnt": med_cnt,
            "medCred": med_cred,
            "hardCnt": hard_cnt,
            "hardCred": hard_cred,
        },
    }


def generate_student_name(rng: random.Random) -> str:
    last = rng.choice(STUDENT_LAST_NAMES)
    mid = rng.choice(STUDENT_MID_NAMES).capitalize()
    first = rng.choice(STUDENT_FIRST_NAMES)
    return f"{last} {mid} {first}"


def flatten_grade_curriculum(curricula: list[dict[str, Any]], subject_key: str, grade: int) -> list[dict[str, Any]]:
    flat: list[dict[str, Any]] = []
    for unit in curricula:
        if unit["subjectKey"] == subject_key and unit["grade"] == grade:
            for ch in unit["chapters"]:
                for ls in ch["lessons"]:
                    flat.append(
                        {
                            "subjectName": unit["subjectName"],
                            "grade": grade,
                            "semester": unit["semester"],
                            "chapter": ch["title"],
                            "lesson": ls,
                        }
                    )
    return flat


def build_scenario(rng: random.Random, curricula: list[dict[str, Any]], archetype: str) -> tuple[dict[str, Any], str]:
    # Chọn ngẫu nhiên môn và khối lớp sẵn có trong SGK
    available_pairs = sorted({(u["subjectKey"], u["grade"]) for u in curricula})
    subj_key, grade = rng.choice(available_pairs)
    all_items = flatten_grade_curriculum(curricula, subj_key, grade)
    subject_name = all_items[0]["subjectName"]

    multi_grade = rng.random() < 0.12 and archetype not in ("early_stage", "chapter_imbalance")
    scope = f"{subject_name} · Toàn cấp (Lớp 1 - Lớp 9)" if multi_grade else f"{subject_name} · Lớp {grade}"

    practiced: list[dict[str, Any]] = []
    practiced_ids: set[int] = set()

    if archetype == "foundational_gap":
        chosen = all_items[: rng.randint(3, min(6, len(all_items)))]
        gap_indices = set(rng.sample(range(len(chosen)), k=min(2, len(chosen))))
        for idx, it in enumerate(chosen):
            if idx in gap_indices:
                e_cnt = rng.randint(4, 8)
                e_cred = sample_credit(rng, e_cnt, "weak")
                if e_cred / Decimal(e_cnt) > Decimal("0.45"):
                    e_cred = Decimal("1.00")
                m_cnt = rng.randint(2, 5)
                m_cred = sample_credit(rng, m_cnt, "strong")
                h_cnt = rng.randint(1, 3)
                h_cred = sample_credit(rng, h_cnt, "strong")
            else:
                e_cnt, m_cnt, h_cnt = rng.randint(4, 7), rng.randint(3, 5), rng.randint(1, 3)
                e_cred = sample_credit(rng, e_cnt, "perfect")
                m_cred = sample_credit(rng, m_cnt, "strong")
                h_cred = sample_credit(rng, h_cnt, "moderate")
            tag = make_practiced_tag(it["lesson"], it["grade"], it["semester"], it["chapter"], e_cnt, e_cred, m_cnt, m_cred, h_cnt, h_cred)
            practiced.append(tag)
            practiced_ids.add(tag["nodeId"])

    elif archetype == "stretch_needed":
        chosen = all_items[: rng.randint(3, min(6, len(all_items)))]
        for idx, it in enumerate(chosen):
            e_cnt = rng.randint(5, 9)
            m_cnt = rng.randint(3, 6)
            h_cnt = rng.randint(2, 5)
            e_cred = Decimal(e_cnt)
            m_cred = Decimal(m_cnt) if idx > 0 else max(Decimal("1.00"), Decimal(m_cnt - 1))
            h_cred = Decimal("0.00") if idx < 2 else sample_credit(rng, h_cnt, "weak")
            tag = make_practiced_tag(it["lesson"], it["grade"], it["semester"], it["chapter"], e_cnt, e_cred, m_cnt, m_cred, h_cnt, h_cred)
            practiced.append(tag)
            practiced_ids.add(tag["nodeId"])

    elif archetype == "prerequisite_bottleneck":
        # Chọn một cụm bài liên tiếp trong cùng chương để có quan hệ tiên quyết rõ ràng
        start_idx = rng.randint(0, max(0, len(all_items) - 5))
        chosen = all_items[start_idx: start_idx + rng.randint(3, min(5, len(all_items) - start_idx))]
        for idx, it in enumerate(chosen):
            if idx in (len(chosen) - 2, len(chosen) - 1):
                e_cnt, m_cnt, h_cnt = rng.randint(4, 7), rng.randint(2, 4), rng.randint(0, 2)
                e_cred = sample_credit(rng, e_cnt, "weak")
                m_cred = sample_credit(rng, m_cnt, "weak")
                h_cred = sample_credit(rng, h_cnt, "very_weak")
            else:
                e_cnt, m_cnt, h_cnt = rng.randint(4, 8), rng.randint(3, 5), rng.randint(1, 3)
                e_cred = sample_credit(rng, e_cnt, "strong")
                m_cred = sample_credit(rng, m_cnt, "strong")
                h_cred = sample_credit(rng, h_cnt, "moderate")
            tag = make_practiced_tag(it["lesson"], it["grade"], it["semester"], it["chapter"], e_cnt, e_cred, m_cnt, m_cred, h_cnt, h_cred)
            practiced.append(tag)
            practiced_ids.add(tag["nodeId"])

    elif archetype == "low_evidence":
        chosen = all_items[: rng.randint(2, min(5, len(all_items)))]
        for idx, it in enumerate(chosen):
            if idx < 2:
                # Mới làm 1-2 câu đã đạt 100%, điểm Bayes kéo về ~58%-64%
                e_cnt = rng.randint(1, 2)
                m_cnt = rng.randint(0, 1)
                h_cnt = 0
                e_cred = Decimal(e_cnt)
                m_cred = Decimal(m_cnt)
                h_cred = Decimal("0.00")
            else:
                e_cnt, m_cnt, h_cnt = rng.randint(2, 3), rng.randint(1, 2), 0
                e_cred = sample_credit(rng, e_cnt, "moderate")
                m_cred = sample_credit(rng, m_cnt, "weak")
                h_cred = Decimal("0.00")
            tag = make_practiced_tag(it["lesson"], it["grade"], it["semester"], it["chapter"], e_cnt, e_cred, m_cnt, m_cred, h_cnt, h_cred)
            practiced.append(tag)
            practiced_ids.add(tag["nodeId"])

    elif archetype == "similar_recovery":
        chosen = all_items[: rng.randint(3, min(5, len(all_items)))]
        for idx, it in enumerate(chosen):
            e_cnt = rng.randint(4, 7)
            m_cnt = rng.randint(3, 5)
            h_cnt = rng.randint(0, 3)
            if idx < 2:
                # Nhiều câu sai lần đầu nhưng gỡ 0.8 ở câu tương tự -> ~74% - 80%
                e_cred = round_scale(Decimal(e_cnt) * Decimal("0.80"), 2)
                m_cred = round_scale(Decimal(max(0, m_cnt - 1)) * Decimal("0.80"), 2)
                h_cred = sample_credit(rng, h_cnt, "similar_heavy")
            else:
                e_cred = sample_credit(rng, e_cnt, "similar_heavy")
                m_cred = sample_credit(rng, m_cnt, "strong")
                h_cred = sample_credit(rng, h_cnt, "moderate")
            tag = make_practiced_tag(it["lesson"], it["grade"], it["semester"], it["chapter"], e_cnt, e_cred, m_cnt, m_cred, h_cnt, h_cred)
            practiced.append(tag)
            practiced_ids.add(tag["nodeId"])

    elif archetype == "chapter_imbalance":
        by_chapter: dict[str, list[dict[str, Any]]] = {}
        for it in all_items:
            by_chapter.setdefault(it["chapter"], []).append(it)
        chapters = list(by_chapter.keys())
        ch_strong = chapters[0]
        ch_weak = chapters[min(len(chapters) - 1, rng.randint(1, max(1, len(chapters) - 1)))]

        k_strong = rng.randint(min(2, len(by_chapter[ch_strong])), min(3, len(by_chapter[ch_strong])))
        for it in by_chapter[ch_strong][:k_strong]:
            e_cnt, m_cnt, h_cnt = rng.randint(5, 8), rng.randint(4, 6), rng.randint(2, 4)
            tag = make_practiced_tag(
                it["lesson"],
                it["grade"],
                it["semester"],
                it["chapter"],
                e_cnt,
                Decimal(e_cnt),
                m_cnt,
                sample_credit(rng, m_cnt, "perfect"),
                h_cnt,
                sample_credit(rng, h_cnt, "strong"),
            )
            practiced.append(tag)
            practiced_ids.add(tag["nodeId"])

        k_weak = rng.randint(min(2, len(by_chapter[ch_weak])), min(3, len(by_chapter[ch_weak])))
        for it in by_chapter[ch_weak][:k_weak]:
            e_cnt, m_cnt, h_cnt = rng.randint(4, 7), rng.randint(3, 5), rng.randint(1, 3)
            tag = make_practiced_tag(
                it["lesson"],
                it["grade"],
                it["semester"],
                it["chapter"],
                e_cnt,
                sample_credit(rng, e_cnt, "weak"),
                m_cnt,
                sample_credit(rng, m_cnt, "very_weak"),
                h_cnt,
                Decimal("0.00"),
            )
            practiced.append(tag)
            practiced_ids.add(tag["nodeId"])

    elif archetype == "high_mastery":
        chosen = all_items[: rng.randint(4, min(7, len(all_items)))]
        for it in chosen:
            e_cnt, m_cnt, h_cnt = rng.randint(6, 10), rng.randint(5, 8), rng.randint(3, 6)
            e_cred = Decimal(e_cnt)
            m_cred = Decimal(m_cnt) if rng.random() < 0.7 else Decimal(m_cnt - 1) + Decimal("0.80")
            h_cred = sample_credit(rng, h_cnt, "strong")
            if compute_node_scores(e_cred, e_cnt, m_cred, m_cnt, h_cred, h_cnt)[0] < Decimal("85.00"):
                h_cred = Decimal(h_cnt)
            tag = make_practiced_tag(it["lesson"], it["grade"], it["semester"], it["chapter"], e_cnt, e_cred, m_cnt, m_cred, h_cnt, h_cred)
            practiced.append(tag)
            practiced_ids.add(tag["nodeId"])

    else:  # early_stage
        chosen = all_items[: rng.randint(1, 2)]
        for idx, it in enumerate(chosen):
            e_cnt = rng.randint(3, 5)
            m_cnt = rng.randint(1, 3)
            h_cnt = rng.randint(0, 1)
            mode = "strong" if idx == 0 and rng.random() < 0.5 else "moderate"
            tag = make_practiced_tag(
                it["lesson"],
                it["grade"],
                it["semester"],
                it["chapter"],
                e_cnt,
                sample_credit(rng, e_cnt, mode),
                m_cnt,
                sample_credit(rng, m_cnt, "weak" if mode == "moderate" else "moderate"),
                h_cnt,
                sample_credit(rng, h_cnt, "weak"),
            )
            practiced.append(tag)
            practiced_ids.add(tag["nodeId"])

    # Lọc các bài chưa luyện tập kế tiếp để đề xuất EXPLORE giống hệt StudentRoadmapServiceImpl
    unpracticed_items = [it for it in all_items if it["lesson"]["nodeId"] not in practiced_ids]

    weak_tags = sorted(
        [t for t in practiced if t["_meta"]["masteryDec"] < Decimal("80.00")],
        key=lambda t: (t["_meta"]["bayesDec"], t["_meta"]["masteryDec"]),
    )

    candidate_steps: list[dict[str, Any]] = []
    for wt in weak_tags[:4]:
        m_dec = wt["_meta"]["masteryDec"]
        action_type = "REMEDIATE" if m_dec < Decimal("70.00") else "CONSOLIDATE"
        candidate_steps.append(
            {
                "priority": len(candidate_steps) + 1,
                "nodeId": wt["nodeId"],
                "title": wt["title"],
                "grade": wt["grade"],
                "semester": wt["semester"],
                "actionType": action_type,
                "currentMastery": float(m_dec),
            }
        )

    max_explore = 2 if not weak_tags else 1
    added_explore = 0
    for ut in unpracticed_items:
        if len(candidate_steps) >= 5 or added_explore >= max_explore:
            break
        candidate_steps.append(
            {
                "priority": len(candidate_steps) + 1,
                "nodeId": ut["lesson"]["nodeId"],
                "title": ut["lesson"]["title"],
                "grade": ut["grade"],
                "semester": ut["semester"],
                "actionType": "EXPLORE",
                "currentMastery": None,
            }
        )
        added_explore += 1

    avg_mastery = round_scale(
        sum((t["_meta"]["masteryDec"] for t in practiced), Decimal("0.00")) / Decimal(len(practiced)),
        2,
    )
    total_q = sum(t["evidenceCount"] for t in practiced)

    clean_practiced = [{k: v for k, v in t.items() if k != "_meta"} for t in practiced]
    payload = {
        "studentName": generate_student_name(rng),
        "scope": scope,
        "overallAverageMastery": float(avg_mastery),
        "practicedTagCount": len(clean_practiced),
        "totalQuestionsAnswered": total_q,
        "practicedTags": clean_practiced,
        "candidateSteps": candidate_steps,
        "_internalTags": practiced,
        "_avgDec": avg_mastery,
    }
    return payload, archetype


def has_fractional_recovery(meta: dict[str, Any]) -> bool:
    for key in ("easyCred", "medCred", "hardCred"):
        val: Decimal = meta[key]
        if val != val.to_integral():
            return True
    return False


def diagnose_tag_weakness(rng: random.Random, tag: dict[str, Any], tag_by_title: dict[str, dict[str, Any]]) -> str:
    meta = tag["_meta"]
    m_str = format_decimal_prose(meta["masteryDec"])
    b_str = format_decimal_prose(meta["bayesDec"])
    ev = tag["evidenceCount"]
    title = tag["title"]
    loc = f"Lớp {tag['grade']} - HK{tag['semester']}"

    e_cnt, e_cred = meta["easyCnt"], meta["easyCred"]
    m_cnt, m_cred = meta["medCnt"], meta["medCred"]
    h_cnt, h_cred = meta["hardCnt"], meta["hardCred"]

    easy_ratio = float(e_cred / Decimal(e_cnt)) if e_cnt > 0 else 1.0
    med_ratio = float(m_cred / Decimal(m_cnt)) if m_cnt > 0 else 1.0
    hard_ratio = float(h_cred / Decimal(h_cnt)) if h_cnt > 0 else 1.0

    weak_prereqs = [
        p for p in tag["prerequisites"] if p in tag_by_title and tag_by_title[p]["_meta"]["masteryDec"] < Decimal("70.00")
    ]

    if weak_prereqs:
        pre = weak_prereqs[0]
        pre_score = format_decimal_prose(tag_by_title[pre]["_meta"]["masteryDec"])
        templates = [
            f"{loc} · {title} hiện đạt {m_str}% ({ev} câu, điểm tin cậy Bayes {b_str}%), chịu ảnh hưởng trực tiếp từ lỗ hổng ở bài tiên quyết \"{pre}\" ({pre_score}%).",
            f"Hổng dây chuyền tại {title} ({loc}, đạt {m_str}% trên {ev} câu): do kiến thức nền ở \"{pre}\" mới đạt {pre_score}% nên học sinh gặp lúng túng khi sang bài này.",
        ]
        return rng.choice(templates)

    if e_cnt > 0 and easy_ratio <= 0.55:
        templates = [
            f"{loc} · {title} đạt {m_str}% ({ev} câu): mất điểm đáng tiếc ngay ở tầng Dễ ({tag['tiers']['easy']}, chiếm trọng số 50%), cho thấy khái niệm và quy tắc cơ bản chưa thật vững.",
            f"Lỗ hổng nền tảng ở {title} ({loc}, đạt {m_str}%, Bayes {b_str}%): tỷ lệ tầng Dễ mới đạt {tag['tiers']['easy']} trên tổng {ev} câu, cần xem kỹ lại lý thuyết SGK trước khi giải bài nâng cao.",
        ]
        return rng.choice(templates)

    if has_fractional_recovery(meta):
        templates = [
            f"{loc} · {title} đạt {m_str}% (Dễ {tag['tiers']['easy']}, TB {tag['tiers']['medium']}): có nhiều câu sai ở lượt đầu và chỉ gỡ lại 0.8 điểm nhờ câu tương tự, phản ánh kỹ năng áp dụng trực tiếp còn thiếu ổn định.",
            f"{title} ({loc}) dừng ở mức {m_str}% trên {ev} câu (điểm Bayes {b_str}%): điểm lẻ từ các cụm câu tương tự (Dễ {tag['tiers']['easy']}, TB {tag['tiers']['medium']}) cho thấy học sinh vẫn cần gợi ý mới làm đúng.",
        ]
        return rng.choice(templates)

    if h_cnt > 0 and easy_ratio >= 0.85 and med_ratio >= 0.80 and hard_ratio < 0.50:
        templates = [
            f"{loc} · {title} đạt {m_str}%: nắm chắc tầng Dễ ({tag['tiers']['easy']}) và Trung bình ({tag['tiers']['medium']}), chỉ hụt điểm ở tầng Khó ({tag['tiers']['hard']}).",
            f"Ở {title} ({loc}, {m_str}%), phần cơ bản rất ổn định (Dễ {tag['tiers']['easy']}, TB {tag['tiers']['medium']}) nhưng kỹ năng xử lý câu vận dụng cao tầng Khó ({tag['tiers']['hard']}) còn hạn chế.",
        ]
        return rng.choice(templates)

    if ev <= 3:
        templates = [
            f"{loc} · {title} đạt {m_str}% nhưng mới thực hiện {ev} câu (điểm tin cậy Bayes {b_str}%), dữ liệu còn mỏng nên cần luyện thêm để khẳng định độ vững.",
            f"{title} ({loc}) mới ghi nhận {ev} câu luyện tập (đạt {m_str}%, Bayes {b_str}%), chưa trải đủ các mức độ Dễ/TB/Khó.",
        ]
        return rng.choice(templates)

    templates = [
        f"{loc} · {title} hiện đạt {m_str}% sau {ev} câu (Dễ {tag['tiers']['easy']}, TB {tag['tiers']['medium']}, Khó {tag['tiers']['hard']}; Bayes {b_str}%), chưa chạm ngưỡng thành thạo 80%.",
        f"Cần củng cố {title} ({loc}): tổng điểm đạt {m_str}% trên {ev} câu (tầng TB {tag['tiers']['medium']}, điểm tin cậy Bayes {b_str}%).",
    ]
    return rng.choice(templates)


def diagnose_tag_strength(rng: random.Random, tag: dict[str, Any]) -> str:
    meta = tag["_meta"]
    m_str = format_decimal_prose(meta["masteryDec"])
    b_str = format_decimal_prose(meta["bayesDec"])
    ev = tag["evidenceCount"]
    title = tag["title"]
    loc = f"Lớp {tag['grade']} - HK{tag['semester']}"

    if ev <= 3:
        templates = [
            f"{loc} · {title}: khởi đầu thuận lợi với {m_str}% trên {ev} câu đầu tiên (điểm tin cậy Bayes {b_str}%), nên làm thêm câu hỏi để kiểm chứng bền vững.",
            f"Bước đầu nắm đúng hướng ở {title} ({loc}, đạt {m_str}% với {ev} câu; điểm Bayes {b_str}% do cỡ mẫu còn ít).",
        ]
        return rng.choice(templates)

    if meta["hardCnt"] > 0 and meta["hardCred"] < Decimal(meta["hardCnt"]) * Decimal("0.5") and meta["easyCred"] == Decimal(meta["easyCnt"]):
        templates = [
            f"{loc} · {title} đạt {m_str}% ({ev} câu): nắm tuyệt đối tầng Dễ ({tag['tiers']['easy']}) và vững tầng Trung bình ({tag['tiers']['medium']}), nền tảng lý thuyết rất chắc chắn.",
            f"Nền tảng nhận biết - thông hiểu rất vững tại {title} ({loc}, đạt {m_str}% với Dễ {tag['tiers']['easy']}, TB {tag['tiers']['medium']}), chỉ còn dư địa rèn thêm ở tầng Khó ({tag['tiers']['hard']}).",
        ]
        return rng.choice(templates)

    templates = [
        f"{loc} · {title}: thành thạo vững vàng {m_str}% qua {ev} câu hỏi (Dễ {tag['tiers']['easy']}, TB {tag['tiers']['medium']}, Khó {tag['tiers']['hard']}; Bayes {b_str}%).",
        f"Làm chủ tốt {title} ({loc}) với mức hiểu {m_str}% trên {ev} câu (điểm tin cậy Bayes {b_str}%), xử lý chắc các câu Dễ ({tag['tiers']['easy']}) và Trung bình ({tag['tiers']['medium']}).",
    ]
    return rng.choice(templates)


def build_step_reason(
    rng: random.Random,
    step: dict[str, Any],
    tag_by_id: dict[int, dict[str, Any]],
    tag_by_title: dict[str, dict[str, Any]],
) -> str:
    action = step["actionType"]
    if action == "EXPLORE":
        templates = [
            f"Sau khi giữ nhịp các bài đã học, hãy mở rộng sang \"{step['title']}\" (Lớp {step['grade']} - HK{step['semester']}) để tiếp nối mạch kiến thức SGK.",
            f"Đơn vị kiến thức kế tiếp trong lộ trình Lớp {step['grade']} - HK{step['semester']} chưa có lượt luyện tập; phù hợp để học mới và kiểm tra mức hiểu ban đầu.",
        ]
        return rng.choice(templates)

    tag = tag_by_id[step["nodeId"]]
    meta = tag["_meta"]
    m_str = format_decimal_prose(meta["masteryDec"])
    b_str = format_decimal_prose(meta["bayesDec"])
    ev = tag["evidenceCount"]

    weak_prereqs = [
        p for p in tag["prerequisites"] if p in tag_by_title and tag_by_title[p]["_meta"]["masteryDec"] < Decimal("70.00")
    ]
    if weak_prereqs:
        pre = weak_prereqs[0]
        pre_score = format_decimal_prose(tag_by_title[pre]["_meta"]["masteryDec"])
        return (
            f"Hiện đạt {m_str}% ({ev} câu, Bayes {b_str}%). Vì bài này phụ thuộc vào \"{pre}\" (đang đạt {pre_score}%), "
            f"cần rà soát lại khái niệm từ bài tiên quyết rồi làm lại các câu Dễ ({tag['tiers']['easy']}) và Trung bình ({tag['tiers']['medium']}) để vượt mốc 80%."
        )

    if meta["easyCnt"] > 0 and (meta["easyCred"] / Decimal(meta["easyCnt"])) <= Decimal("0.55"):
        return (
            f"Ưu tiên vá gấp lỗ hổng tầng Dễ ({tag['tiers']['easy']}, trọng số 50%) khiến tổng điểm đang dừng ở {m_str}% ({ev} câu, Bayes {b_str}%). "
            "Hãy đọc lại định nghĩa/quy tắc cơ bản trong bài học trước khi luyện tập lại."
        )

    if has_fractional_recovery(meta):
        return (
            f"Đang đạt {m_str}% trên {ev} câu (Bayes {b_str}%), trong đó nhiều câu mới đạt 0.8 điểm nhờ câu tương tự (Dễ {tag['tiers']['easy']}, TB {tag['tiers']['medium']}). "
            "Nên làm lại một lượt luyện tập độc lập để trả lời đúng ngay câu chính, nâng điểm lên trên 80%."
        )

    if action == "CONSOLIDATE":
        return (
            f"Đã tiệm cận ngưỡng thành thạo với {m_str}% qua {ev} câu (Dễ {tag['tiers']['easy']}, TB {tag['tiers']['medium']}, Khó {tag['tiers']['hard']}; Bayes {b_str}%). "
            "Chỉ cần luyện bổ sung các dạng câu Trung bình và Khó để bứt lên mốc 80%+."
        )

    return (
        f"Mức hiểu hiện tại đạt {m_str}% trên {ev} câu (điểm tin cậy Bayes {b_str}%; Dễ {tag['tiers']['easy']}, TB {tag['tiers']['medium']}). "
        "Cần ôn kỹ lại lý thuyết trọng tâm và luyện tập lại để kéo mức thành thạo vượt ngưỡng 80%."
    )


def synthesize_offline_target(rng: random.Random, payload: dict[str, Any], archetype: str) -> dict[str, Any]:
    tags: list[dict[str, Any]] = payload["_internalTags"]
    tag_by_id = {t["nodeId"]: t for t in tags}
    tag_by_title = {t["title"]: t for t in tags}

    avg_str = format_decimal_prose(payload["_avgDec"])
    student_name = payload["studentName"]
    scope = payload["scope"]
    tag_cnt = payload["practicedTagCount"]
    total_q = payload["totalQuestionsAnswered"]

    strong_tags = sorted(
        [t for t in tags if t["_meta"]["masteryDec"] >= Decimal("80.00")],
        key=lambda t: t["_meta"]["masteryDec"],
        reverse=True,
    )
    weak_tags = sorted(
        [t for t in tags if t["_meta"]["masteryDec"] < Decimal("80.00")],
        key=lambda t: (t["_meta"]["bayesDec"], t["_meta"]["masteryDec"]),
    )

    strengths = [diagnose_tag_strength(rng, t) for t in strong_tags[:4]]
    weaknesses = [diagnose_tag_weakness(rng, t, tag_by_title) for t in weak_tags[:4]]

    # Xử lý trường hợp đạt >=80% nhưng có bài thiếu tầng Khó hoặc ít câu
    if not weaknesses:
        low_ev = [t for t in tags if t["evidenceCount"] <= 3]
        hard_gap = [
            t
            for t in tags
            if t["_meta"]["hardCnt"] > 0 and (t["_meta"]["hardCred"] / Decimal(t["_meta"]["hardCnt"])) < Decimal("0.50")
        ]
        if low_ev:
            t0 = low_ev[0]
            weaknesses.append(
                f"Tại {t0['title']} (đạt {format_decimal_prose(t0['_meta']['masteryDec'])}%), số lượng câu đã làm còn ít ({t0['evidenceCount']} câu, điểm tin cậy Bayes {format_decimal_prose(t0['_meta']['bayesDec'])}%), cần luyện thêm để củng cố độ tin cậy."
            )
        elif hard_gap:
            t0 = hard_gap[0]
            weaknesses.append(
                f"Chưa có lỗ hổng dưới 80%, tuy nhiên ở {t0['title']} ({format_decimal_prose(t0['_meta']['masteryDec'])}%) tầng Khó mới đạt {t0['tiers']['hard']} — có thể rèn thêm bài tập vận dụng cao."
            )

    if not strengths:
        best = max(tags, key=lambda t: t["_meta"]["masteryDec"])
        strengths.append(
            f"Đã chủ động hoàn thành {total_q} câu luyện tập trên {tag_cnt} bài học (tốt nhất là {best['title']} đạt {format_decimal_prose(best['_meta']['masteryDec'])}%)."
        )

    # Sinh overallSummary giàu ngữ cảnh theo từng nhóm chân dung
    if archetype == "foundational_gap" and weak_tags:
        wt = weak_tags[0]
        summary = (
            f"Trong phạm vi {scope}, {student_name} đã luyện tập {tag_cnt} bài học ({total_q} câu) với mức hiểu trung bình {avg_str}%. "
            f"Đáng chú ý, điểm bị kéo giảm chủ yếu do sai sót ở tầng câu hỏi Dễ (trọng số 50%) tại \"{wt['title']}\" ({format_decimal_prose(wt['_meta']['masteryDec'])}%, Dễ {wt['tiers']['easy']}), "
            "vì vậy cần ưu tiên củng cố lại khái niệm gốc trong SGK trước khi giải bài nâng cao."
        )
    elif archetype == "stretch_needed":
        summary = (
            f"Trong phạm vi {scope}, {student_name} đạt mức hiểu trung bình rất tích cực {avg_str}% qua {tag_cnt} bài ({total_q} câu). "
            "Học sinh nắm vững kiến thức tầng Dễ và Trung bình, phần điểm hao hụt chủ yếu nằm ở tầng Khó (trọng số 15%) nên chỉ cần rèn thêm kỹ năng vận dụng cao."
        )
    elif archetype == "prerequisite_bottleneck" and len(weak_tags) >= 2:
        w1, w2 = weak_tags[0], weak_tags[1]
        summary = (
            f"Qua {total_q} câu luyện tập thuộc {tag_cnt} bài của {scope}, {student_name} đạt trung bình {avg_str}%. "
            f"Phân tích chuỗi tiên quyết cho thấy sự sụt giảm ở \"{w1['title']}\" ({format_decimal_prose(w1['_meta']['masteryDec'])}%) và \"{w2['title']}\" ({format_decimal_prose(w2['_meta']['masteryDec'])}%) có liên hệ chặt chẽ, cần ôn lùi từ bài nền tảng trước."
        )
    elif archetype == "low_evidence":
        t0 = tags[0]
        summary = (
            f"Ở phạm vi {scope}, {student_name} hiện đạt trung bình {avg_str}% trên {tag_cnt} bài học nhưng tổng số câu mới dừng ở {total_q} câu "
            f"(ví dụ \"{t0['title']}\" đạt {format_decimal_prose(t0['_meta']['masteryDec'])}% với điểm tin cậy Bayes {format_decimal_prose(t0['_meta']['bayesDec'])}%). "
            "Em nên tăng số lượt luyện tập ở mỗi bài để đánh giá thực lực chính xác và bền vững hơn."
        )
    elif archetype == "similar_recovery":
        summary = (
            f"Trong {scope}, {student_name} đã làm {total_q} câu trên {tag_cnt} bài, đạt trung bình {avg_str}%. "
            "Hồ sơ cho thấy em biết cách sửa sai khá tốt qua các câu tương tự (ghi nhận mức quy đổi 0.8 điểm), nhưng cần luyện lại để tự làm đúng ngay từ câu chính."
        )
    elif archetype == "chapter_imbalance" and strong_tags and weak_tags:
        st, wt = strong_tags[0], weak_tags[0]
        summary = (
            f"Hồ sơ {scope} của {student_name} ({tag_cnt} bài, {total_q} câu, trung bình {avg_str}%) thể hiện sự chênh lệch rõ giữa các mạch kiến thức: "
            f"rất vững ở {st['chapter']} (như \"{st['title']}\" đạt {format_decimal_prose(st['_meta']['masteryDec'])}%) nhưng còn hổng tại {wt['chapter']} (\"{wt['title']}\" chỉ đạt {format_decimal_prose(wt['_meta']['masteryDec'])}%)."
        )
    elif archetype == "high_mastery":
        summary = (
            f"Xuất sắc! Trong phạm vi {scope}, {student_name} làm chủ toàn diện {tag_cnt} bài học qua {total_q} câu luyện tập với mức hiểu trung bình đạt {avg_str}% "
            "(mọi bài đã học đều vượt mốc 80% kèm độ tin cậy Bayes cao), hoàn toàn sẵn sàng chinh phục các bài mới kế tiếp."
        )
    else:
        summary = (
            f"Giai đoạn khởi đầu của {scope}: {student_name} đã hoàn thành {total_q} câu trên {tag_cnt} bài đầu tiên, đạt mức hiểu trung bình {avg_str}%. "
            + (
                "Hãy củng cố sớm các điểm chưa chạm mốc 80% bên dưới trước khi mở rộng sang bài mới."
                if weak_tags
                else "Nền tảng ban đầu rất tốt, hãy tiếp tục duy trì sang các bài kế tiếp của học kỳ."
            )
        )

    step_reasons = [build_step_reason(rng, step, tag_by_id, tag_by_title) for step in payload["candidateSteps"]]

    return {
        "overallSummary": summary,
        "strengths": strengths,
        "weaknesses": weaknesses,
        "stepReasons": step_reasons,
    }


def strip_fences_and_think(raw: str) -> str:
    import re

    cleaned = re.sub(r"<think>[\s\S]*?</think>", "", raw, flags=re.IGNORECASE).strip()
    if cleaned.startswith("```"):
        nl = cleaned.find("\n")
        if nl > 0:
            cleaned = cleaned[nl + 1:]
        if cleaned.endswith("```"):
            cleaned = cleaned[:-3]
    cleaned = cleaned.strip()
    start = cleaned.find("{")
    end = cleaned.rfind("}")
    if start != -1 and end > start:
        return cleaned[start:end + 1]
    return cleaned


def distill_with_gemini(
    api_key: str,
    model: str,
    base_url: str,
    user_json_str: str,
    fallback_target: dict[str, Any],
) -> dict[str, Any]:
    endpoint = base_url.rstrip("/") + "/chat/completions"
    req_body = json.dumps(
        {
            "model": model,
            "messages": [
                {"role": "system", "content": SYSTEM_PROMPT},
                {"role": "user", "content": user_json_str},
            ],
            "temperature": 0.35,
            "max_tokens": 1200,
        },
        ensure_ascii=False,
    ).encode("utf-8")

    req = urllib.request.Request(
        endpoint,
        data=req_body,
        headers={
            "Content-Type": "application/json",
            "Authorization": f"Bearer {api_key}",
        },
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            resp_data = json.loads(resp.read().decode("utf-8"))
        raw_content = resp_data["choices"][0]["message"]["content"]
        parsed = json.loads(strip_fences_and_think(raw_content))
        user_obj = json.loads(user_json_str)
        if (
            isinstance(parsed.get("overallSummary"), str)
            and isinstance(parsed.get("strengths"), list)
            and isinstance(parsed.get("weaknesses"), list)
            and isinstance(parsed.get("stepReasons"), list)
            and len(parsed["stepReasons"]) == len(user_obj["candidateSteps"])
        ):
            return {
                "overallSummary": parsed["overallSummary"].strip(),
                "strengths": [str(x).strip() for x in parsed["strengths"] if str(x).strip()],
                "weaknesses": [str(x).strip() for x in parsed["weaknesses"] if str(x).strip()],
                "stepReasons": [str(x).strip() for x in parsed["stepReasons"]],
            }
    except (urllib.error.URLError, KeyError, json.JSONDecodeError, TimeoutError) as exc:
        print(f"[WARN] Gemini distill lỗi ({exc}), tự động dùng mẫu chuẩn Offline cho dòng này.")
    return fallback_target


def write_jsonl(path: Path, samples: list[dict[str, Any]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8") as f:
        for item in samples:
            f.write(json.dumps(item, ensure_ascii=False) + "\n")


def main() -> None:
    script_dir = Path(__file__).resolve().parent
    default_curriculum = script_dir / "data" / "sgk_curriculum.json"
    default_out_dir = script_dir / "data"

    parser = argparse.ArgumentParser(description="Sinh bộ dataset SFT (.jsonl) huấn luyện Qwen3-8B phân tích điểm mạnh/yếu")
    parser.add_argument("--curriculum", type=Path, default=default_curriculum, help="File sgk_curriculum.json")
    parser.add_argument("--out-dir", type=Path, default=default_out_dir, help="Thư mục lưu roadmap_sft_train/val.jsonl")
    parser.add_argument("--count", type=int, default=1500, help="Tổng số mẫu sinh ra (mặc định 1500 = 1350 train + 150 val)")
    parser.add_argument("--val-ratio", type=float, default=0.10, help="Tỷ lệ tập validation (mặc định 0.10)")
    parser.add_argument("--mode", choices=["offline", "distill"], default="offline", help="offline hoặc distill qua Gemini API")
    parser.add_argument("--api-key", type=str, default=os.environ.get("GEMINI_API_KEY", ""), help="API Key cho chế độ distill")
    parser.add_argument(
        "--base-url",
        type=str,
        default="https://generativelanguage.googleapis.com/v1beta/openai",
        help="OpenAI-compatible base URL cho chế độ distill",
    )
    parser.add_argument("--teacher-model", type=str, default="gemini-2.5-flash", help="Tên model Teacher khi chạy distill")
    parser.add_argument("--seed", type=int, default=2026, help="Random seed cố định để tái lập kết quả")
    args = parser.parse_args()

    if not args.curriculum.exists():
        raise FileNotFoundError(f"Chưa có {args.curriculum}. Hãy chạy extract_sgk_curriculum.py trước!")
    if args.mode == "distill" and not args.api_key:
        raise ValueError("Chế độ --mode distill yêu cầu truyền --api-key hoặc đặt biến môi trường GEMINI_API_KEY.")

    catalog = json.loads(args.curriculum.read_text(encoding="utf-8"))
    curricula = catalog["curricula"]
    rng = random.Random(args.seed)

    train_samples: list[dict[str, Any]] = []
    val_samples: list[dict[str, Any]] = []
    val_target_count = max(1, round(args.count * args.val_ratio))

    by_archetype: dict[str, list[dict[str, Any]]] = {a: [] for a in ARCHETYPES}

    for idx in range(args.count):
        archetype = ARCHETYPES[idx % len(ARCHETYPES)]
        raw_payload, arch = build_scenario(rng, curricula, archetype)
        offline_target = synthesize_offline_target(rng, raw_payload, arch)

        public_user_payload = {k: v for k, v in raw_payload.items() if not k.startswith("_")}
        user_json_str = json.dumps(public_user_payload, ensure_ascii=False)

        if args.mode == "distill":
            target_obj = distill_with_gemini(args.api_key, args.teacher_model, args.base_url, user_json_str, offline_target)
            time.sleep(0.15)
        else:
            target_obj = offline_target

        assistant_json_str = json.dumps(target_obj, ensure_ascii=False)
        record = {
            "archetype": arch,
            "messages": [
                {"role": "system", "content": SYSTEM_PROMPT},
                {"role": "user", "content": user_json_str},
                {"role": "assistant", "content": assistant_json_str},
            ],
        }
        by_archetype[arch].append(record)

    # Chia stratified theo từng archetype để cả train lẫn val đều phủ đủ 8 chân dung học sinh
    per_arch_val = val_target_count // len(ARCHETYPES)
    remainder = val_target_count % len(ARCHETYPES)

    for i, arch in enumerate(ARCHETYPES):
        bucket = by_archetype[arch]
        rng.shuffle(bucket)
        n_val = per_arch_val + (1 if i < remainder else 0)
        val_samples.extend(bucket[:n_val])
        train_samples.extend(bucket[n_val:])

    rng.shuffle(train_samples)
    rng.shuffle(val_samples)

    train_path = args.out_dir / "roadmap_sft_train.jsonl"
    val_path = args.out_dir / "roadmap_sft_val.jsonl"
    write_jsonl(train_path, train_samples)
    write_jsonl(val_path, val_samples)

    print(
        f"[OK] Đã sinh {len(train_samples) + len(val_samples)} mẫu ({args.mode}):\n"
        f"  - Train: {len(train_samples)} mẫu -> {train_path}\n"
        f"  - Val  : {len(val_samples)} mẫu -> {val_path}"
    )


if __name__ == "__main__":
    main()
