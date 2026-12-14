#!/usr/bin/env python3
"""
Công cụ kiểm định chất lượng Dataset (.jsonl) và chấm điểm thực nghiệm Model API sau khi train QLoRA:
1. --check-dataset : Kiểm tra 100% dòng train/val đúng schema JSON, không dính <think>/fence,
                     khớp công thức 50/35/15 + Bayes và không bịa số % ngoài dữ liệu đầu vào.
2. --eval-endpoint : Bắn tập validation vào API (/v1/chat/completions) để thống kê
                     JSON Valid Rate (%), Step Alignment (%), Numerical Faithfulness (%) và Latency (ms).
"""

from __future__ import annotations

import argparse
import json
import re
import statistics
import sys
import time
import urllib.request
from decimal import Decimal, ROUND_HALF_UP
from pathlib import Path
from typing import Any


WEIGHT_EASY = Decimal("50")
WEIGHT_MEDIUM = Decimal("35")
WEIGHT_HARD = Decimal("15")
BAYES_M = Decimal("5")
BAYES_PRIOR_NUM = Decimal("2.50")
HUNDRED = Decimal("100")

RUBRIC_ALLOWED_PERCENTS = {"15", "35", "50", "70", "80", "85", "100"}
PERCENT_REGEX = re.compile(r"(?<!\d)(\d{1,3}(?:\.\d{1,2})?)\s*%")


def round_scale(val: Decimal, scale: int) -> Decimal:
    quant = Decimal("1") if scale == 0 else Decimal("1." + ("0" * scale))
    return val.quantize(quant, rounding=ROUND_HALF_UP)


def parse_tier_str(ratio_str: str) -> tuple[Decimal, int]:
    cred_s, cnt_s = ratio_str.split("/")
    return Decimal(cred_s), int(cnt_s)


def recompute_scores(tiers: dict[str, str]) -> tuple[Decimal, Decimal]:
    e_cred, e_cnt = parse_tier_str(tiers["easy"])
    m_cred, m_cnt = parse_tier_str(tiers["medium"])
    h_cred, h_cnt = parse_tier_str(tiers["hard"])

    active_w = Decimal("0")
    raw_sum = Decimal("0")
    bayes_sum = Decimal("0")
    for w, cred, cnt in ((WEIGHT_EASY, e_cred, e_cnt), (WEIGHT_MEDIUM, m_cred, m_cnt), (WEIGHT_HARD, h_cred, h_cnt)):
        if cnt > 0:
            active_w += w
            raw_sum += w * round_scale(cred / Decimal(cnt), 10)
            bayes_sum += w * round_scale((cred + BAYES_PRIOR_NUM) / (Decimal(cnt) + BAYES_M), 10)

    mastery = round_scale((raw_sum * HUNDRED) / active_w, 2)
    bayes = round_scale((bayes_sum * HUNDRED) / active_w, 2)
    return mastery, bayes


def allowed_percent_strings_for_payload(user_obj: dict[str, Any]) -> set[str]:
    allowed = set(RUBRIC_ALLOWED_PERCENTS)

    def register_num(val: Any) -> None:
        if val is None:
            return
        d = Decimal(str(val))
        for sc in (0, 1, 2):
            r = round_scale(d, sc)
            allowed.add(str(int(r)) if r == r.to_integral() else f"{r:.{sc}f}".rstrip("0").rstrip("."))
            if sc > 0:
                allowed.add(f"{r:.{sc}f}")

    register_num(user_obj.get("overallAverageMastery"))
    for tag in user_obj.get("practicedTags", []):
        register_num(tag.get("masteryScore"))
        register_num(tag.get("bayesianMasteryScore"))
    for step in user_obj.get("candidateSteps", []):
        register_num(step.get("currentMastery"))
    return allowed


def check_text_percent_faithfulness(assistant_obj: dict[str, Any], allowed_percents: set[str]) -> list[str]:
    corpus_parts = [assistant_obj.get("overallSummary", "")]
    corpus_parts.extend(assistant_obj.get("strengths", []))
    corpus_parts.extend(assistant_obj.get("weaknesses", []))
    corpus_parts.extend(assistant_obj.get("stepReasons", []))
    full_text = "\n".join(str(x) for x in corpus_parts)

    bad: list[str] = []
    for match in PERCENT_REGEX.finditer(full_text):
        num_str = match.group(1)
        norm = num_str.rstrip("0").rstrip(".") if "." in num_str else num_str
        if num_str not in allowed_percents and norm not in allowed_percents:
            bad.append(f"{num_str}%")
    return bad


def strip_fences_and_think(raw: str) -> tuple[str, bool]:
    had_think_or_fence = "<think>" in raw.lower() or "```" in raw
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
        cleaned = cleaned[start:end + 1]
    return cleaned, not had_think_or_fence


def validate_jsonl_file(path: Path) -> tuple[int, list[str], dict[str, int]]:
    if not path.exists():
        return 0, [f"Không tìm thấy file: {path}"], {}

    errors: list[str] = []
    arch_counts: dict[str, int] = {}
    total = 0

    with path.open("r", encoding="utf-8") as f:
        for line_no, line in enumerate(f, start=1):
            line = line.strip()
            if not line:
                continue
            total += 1
            try:
                rec = json.loads(line)
            except json.JSONDecodeError as exc:
                errors.append(f"{path.name}:{line_no} JSON dòng lỗi: {exc}")
                continue

            arch = rec.get("archetype", "unknown")
            arch_counts[arch] = arch_counts.get(arch, 0) + 1

            msgs = rec.get("messages")
            if not isinstance(msgs, list) or len(msgs) != 3:
                errors.append(f"{path.name}:{line_no} messages phải có đúng 3 phần tử (system, user, assistant)")
                continue

            user_raw = msgs[1].get("content", "")
            asst_raw = msgs[2].get("content", "")

            if "<think>" in asst_raw.lower() or "```" in asst_raw:
                errors.append(f"{path.name}:{line_no} assistant chứa thẻ <think> hoặc markdown code fence")

            try:
                user_obj = json.loads(user_raw)
                asst_obj = json.loads(asst_raw)
            except json.JSONDecodeError as exc:
                errors.append(f"{path.name}:{line_no} user/assistant không phải JSON hợp lệ: {exc}")
                continue

            # Kiểm tra khớp toán học 50/35/15 + Bayes
            for tag in user_obj.get("practicedTags", []):
                exp_m, exp_b = recompute_scores(tag["tiers"])
                got_m = round_scale(Decimal(str(tag["masteryScore"])), 2)
                got_b = round_scale(Decimal(str(tag["bayesianMasteryScore"])), 2)
                if exp_m != got_m or exp_b != got_b:
                    errors.append(
                        f"{path.name}:{line_no} lệch điểm tại node {tag.get('nodeId')}: "
                        f"got=({got_m}, {got_b}) != expected=({exp_m}, {exp_b})"
                    )

            required_keys = {"overallSummary", "strengths", "weaknesses", "stepReasons"}
            if set(asst_obj.keys()) != required_keys:
                errors.append(f"{path.name}:{line_no} sai tập key JSON: {set(asst_obj.keys())}")
                continue

            if not isinstance(asst_obj["overallSummary"], str) or not asst_obj["overallSummary"].strip():
                errors.append(f"{path.name}:{line_no} overallSummary rỗng")
            if not isinstance(asst_obj["strengths"], list) or not isinstance(asst_obj["weaknesses"], list):
                errors.append(f"{path.name}:{line_no} strengths/weaknesses phải là mảng")

            cand_len = len(user_obj.get("candidateSteps", []))
            reasons_len = len(asst_obj.get("stepReasons", []))
            if cand_len != reasons_len:
                errors.append(f"{path.name}:{line_no} độ dài stepReasons ({reasons_len}) != candidateSteps ({cand_len})")

            allowed_pcts = allowed_percent_strings_for_payload(user_obj)
            bad_pcts = check_text_percent_faithfulness(asst_obj, allowed_pcts)
            if bad_pcts:
                errors.append(f"{path.name}:{line_no} phát hiện số % lạ ngoài dữ liệu đầu vào: {bad_pcts}")

    return total, errors, arch_counts


def normalize_chat_endpoint(url: str) -> str:
    u = url.strip().rstrip("/")
    if u.endswith("/chat/completions"):
        return u
    if u.endswith("/v1") or "/openai" in u:
        return u + "/chat/completions"
    return u + "/v1/chat/completions"


def evaluate_endpoint(
    val_path: Path,
    endpoint_url: str,
    api_key: str,
    model_name: str,
    limit: int | None,
) -> None:
    endpoint = normalize_chat_endpoint(endpoint_url)
    rows = [json.loads(line) for line in val_path.read_text(encoding="utf-8").splitlines() if line.strip()]
    if limit is not None and limit > 0:
        rows = rows[:limit]

    n_total = len(rows)
    n_valid_json = 0
    n_clean_no_think = 0
    n_step_aligned = 0
    n_faithful = 0
    latencies_ms: list[float] = []

    print(f"[EVAL] Đang đánh giá {n_total} mẫu trên {endpoint} (model={model_name})...")
    for idx, rec in enumerate(rows, start=1):
        msgs = rec["messages"]
        user_obj = json.loads(msgs[1]["content"])
        allowed_pcts = allowed_percent_strings_for_payload(user_obj)

        req_payload = json.dumps(
            {
                "model": model_name,
                "messages": msgs[:2],
                "temperature": 0.2,
                "max_tokens": 1200,
            },
            ensure_ascii=False,
        ).encode("utf-8")

        req = urllib.request.Request(
            endpoint,
            data=req_payload,
            headers={
                "Content-Type": "application/json",
                "Authorization": f"Bearer {api_key}",
            },
            method="POST",
        )

        t0 = time.perf_counter()
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                resp_obj = json.loads(resp.read().decode("utf-8"))
            elapsed_ms = (time.perf_counter() - t0) * 1000.0
            latencies_ms.append(elapsed_ms)

            raw_content = resp_obj["choices"][0]["message"]["content"]
            cleaned, is_clean = strip_fences_and_think(raw_content)
            if is_clean:
                n_clean_no_think += 1

            parsed = json.loads(cleaned)
            if all(k in parsed for k in ("overallSummary", "strengths", "weaknesses", "stepReasons")):
                n_valid_json += 1
                if len(parsed["stepReasons"]) == len(user_obj.get("candidateSteps", [])):
                    n_step_aligned += 1
                if not check_text_percent_faithfulness(parsed, allowed_pcts):
                    n_faithful += 1
        except Exception as exc:
            elapsed_ms = (time.perf_counter() - t0) * 1000.0
            latencies_ms.append(elapsed_ms)
            print(f"  [Mẫu #{idx}] Lỗi parse/gọi API: {exc}")

    mean_lat = statistics.mean(latencies_ms) if latencies_ms else 0.0
    p50_lat = statistics.median(latencies_ms) if latencies_ms else 0.0
    sorted_lat = sorted(latencies_ms)
    p95_lat = sorted_lat[min(len(sorted_lat) - 1, int(0.95 * len(sorted_lat)))] if sorted_lat else 0.0

    print("\n================ BÁO CÁO ĐÁNH GIÁ MÔ HÌNH (SEP460) ================")
    print(f"| Chỉ số đánh giá                  | Kết quả ({n_total} mẫu Val) |")
    print("|----------------------------------|-------------------------|")
    print(f"| JSON Valid Rate                  | {n_valid_json / n_total * 100:6.2f}% ({n_valid_json}/{n_total}) |")
    print(f"| Step Reasons Alignment Rate      | {n_step_aligned / n_total * 100:6.2f}% ({n_step_aligned}/{n_total}) |")
    print(f"| Numerical Faithfulness Rate      | {n_faithful / n_total * 100:6.2f}% ({n_faithful}/{n_total}) |")
    print(f"| Clean Output (No <think>/Fence)  | {n_clean_no_think / n_total * 100:6.2f}% ({n_clean_no_think}/{n_total}) |")
    print(f"| Latency trung bình / P50 / P95   | {mean_lat:.0f} ms / {p50_lat:.0f} ms / {p95_lat:.0f} ms |")
    print("===================================================================")


def main() -> None:
    script_dir = Path(__file__).resolve().parent
    default_data_dir = script_dir / "data"

    parser = argparse.ArgumentParser(description="Kiểm định Dataset .jsonl và đánh giá chất lượng Endpoint Qwen3-8B")
    parser.add_argument("--check-dataset", action="store_true", help="Kiểm tra toàn diện roadmap_sft_train.jsonl & val.jsonl")
    parser.add_argument("--data-dir", type=Path, default=default_data_dir, help="Thư mục chứa file .jsonl")
    parser.add_argument("--eval-endpoint", type=str, default="", help="URL server (/v1/chat/completions) cần chấm điểm")
    parser.add_argument("--api-key", type=str, default="lumi-local", help="Bearer API key khi gọi --eval-endpoint")
    parser.add_argument("--model", type=str, default="qwen3-8b-roadmap", help="Tên model gửi lên endpoint")
    parser.add_argument("--limit", type=int, default=None, help="Giới hạn số mẫu val khi test nhanh endpoint")
    args = parser.parse_args()

    if not args.check_dataset and not args.eval_endpoint:
        parser.print_help()
        sys.exit(1)

    if args.check_dataset:
        all_ok = True
        for filename in ("roadmap_sft_train.jsonl", "roadmap_sft_val.jsonl"):
            fpath = args.data_dir / filename
            total, errs, arch_counts = validate_jsonl_file(fpath)
            if errs:
                all_ok = False
                print(f"[FAIL] {filename}: phát hiện {len(errs)} lỗi trên {total} dòng:")
                for e in errs[:15]:
                    print(f"  - {e}")
            else:
                print(f"[PASS] {filename}: {total}/{total} mẫu hợp lệ 100% (JSON chuẩn + khớp toán học + không bịa số %).")
                print(f"       Phân bố 8 chân dung: {arch_counts}")
        if not all_ok:
            sys.exit(2)

    if args.eval_endpoint:
        val_path = args.data_dir / "roadmap_sft_val.jsonl"
        if not val_path.exists():
            raise FileNotFoundError(f"Không tìm thấy tập validation tại {val_path}")
        evaluate_endpoint(val_path, args.eval_endpoint, args.api_key, args.model, args.limit)


if __name__ == "__main__":
    main()
