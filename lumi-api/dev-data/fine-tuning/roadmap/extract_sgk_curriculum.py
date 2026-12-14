#!/usr/bin/env python3
"""
Trích xuất trực tiếp cây chương trình SGK (Toán Lớp 1-9, Lịch sử Lớp 4-9)
từ SgkCurriculumCatalog.java sang JSON chuẩn kèm quan hệ tiên quyết tuần tự.
"""

from __future__ import annotations

import argparse
import json
import re
from pathlib import Path
from typing import Any


SUBJECT_NAMES = {
    "toan": "Toán học",
    "su": "Lịch sử và Địa lí",
}


def extract_java_string_literals(text: str) -> list[str]:
    """Trích xuất danh sách chuỗi ký tự Java hợp lệ bên trong một đoạn mã."""
    results: list[str] = []
    i = 0
    n = len(text)
    while i < n:
        if text[i] == '"':
            i += 1
            buf: list[str] = []
            while i < n:
                ch = text[i]
                if ch == "\\" and i + 1 < n:
                    nxt = text[i + 1]
                    escapes = {"n": "\n", "t": "\t", "r": "\r", '"': '"', "\\": "\\"}
                    buf.append(escapes.get(nxt, nxt))
                    i += 2
                    continue
                if ch == '"':
                    i += 1
                    break
                buf.append(ch)
                i += 1
            results.append("".join(buf))
        else:
            i += 1
    return results


def find_matching_paren(text: str, open_idx: int) -> int:
    """Tìm vị trí dấu ')' đóng tương ứng với '(' tại open_idx (bỏ qua dấu trong chuỗi)."""
    depth = 0
    in_str = False
    i = open_idx
    n = len(text)
    while i < n:
        ch = text[i]
        if in_str:
            if ch == "\\" and i + 1 < n:
                i += 2
                continue
            if ch == '"':
                in_str = False
        else:
            if ch == '"':
                in_str = True
            elif ch == "(":
                depth += 1
            elif ch == ")":
                depth -= 1
                if depth == 0:
                    return i
        i += 1
    raise ValueError(f"Unbalanced parentheses starting at index {open_idx}")


def parse_sgk_catalog_java(java_source: str) -> dict[str, Any]:
    """Parse toàn bộ các khối catalog.put('<subject>_<grade>_hk<sem>', ...) cho Lớp 1-9."""
    put_pattern = re.compile(r'catalog\.put\s*\(\s*"([a-z]+)_(\d+)_hk([12])"\s*,')
    entries: list[dict[str, Any]] = []
    node_id_seq = 1001

    for match in put_pattern.finditer(java_source):
        subject_key = match.group(1)
        grade = int(match.group(2))
        semester = int(match.group(3))

        if subject_key not in SUBJECT_NAMES or not (1 <= grade <= 9):
            continue

        open_paren_idx = java_source.find("(", match.start())
        close_paren_idx = find_matching_paren(java_source, open_paren_idx)
        put_block = java_source[open_paren_idx:close_paren_idx + 1]

        chapters: list[dict[str, Any]] = []
        ch_pattern = re.compile(r"new\s+SgkChapterTemplate\s*\(")
        prev_chapter_anchor_title: str | None = None

        for ch_idx, ch_match in enumerate(ch_pattern.finditer(put_block), start=1):
            ch_open = put_block.find("(", ch_match.start())
            ch_close = find_matching_paren(put_block, ch_open)
            ch_body = put_block[ch_open + 1:ch_close]

            literals = extract_java_string_literals(ch_body)
            if not literals:
                continue

            chapter_title = literals[0].strip()
            lesson_titles = [lit.strip() for lit in literals[1:] if lit.strip()]
            lessons: list[dict[str, Any]] = []

            prev_core_lesson_title: str | None = None
            chapter_core_titles: list[str] = []

            for ls_idx, ls_title in enumerate(lesson_titles, start=1):
                lower_title = ls_title.lower()
                is_review = (
                    "luyện tập chung" in lower_title
                    or "ôn tập" in lower_title
                    or "bài tập cuối chương" in lower_title
                )

                prereqs: list[str] = []
                if is_review and chapter_core_titles:
                    prereqs = chapter_core_titles[-2:]
                elif prev_core_lesson_title is not None:
                    prereqs = [prev_core_lesson_title]
                elif prev_chapter_anchor_title is not None and ls_idx == 1 and "ôn tập" not in chapter_title.lower():
                    prereqs = [prev_chapter_anchor_title]

                lessons.append(
                    {
                        "nodeId": node_id_seq,
                        "orderIndex": ls_idx,
                        "title": ls_title,
                        "isReview": is_review,
                        "prerequisites": prereqs,
                    }
                )
                node_id_seq += 1

                if not is_review:
                    prev_core_lesson_title = ls_title
                    chapter_core_titles.append(ls_title)

            if chapter_core_titles:
                prev_chapter_anchor_title = chapter_core_titles[-1]

            chapters.append(
                {
                    "chapterIndex": ch_idx,
                    "title": chapter_title,
                    "lessons": lessons,
                }
            )

        entries.append(
            {
                "subjectKey": subject_key,
                "subjectName": SUBJECT_NAMES[subject_key],
                "grade": grade,
                "semester": semester,
                "chapters": chapters,
            }
        )

    entries.sort(key=lambda x: (0 if x["subjectKey"] == "toan" else 1, x["grade"], x["semester"]))

    total_chapters = sum(len(e["chapters"]) for e in entries)
    total_lessons = sum(len(ch["lessons"]) for e in entries for ch in e["chapters"])

    return {
        "source": "SgkCurriculumCatalog.java",
        "curriculumStandard": "GDPT 2018 - Kết nối tri thức với cuộc sống",
        "stats": {
            "subjectSemesterUnits": len(entries),
            "totalChapters": total_chapters,
            "totalLessons": total_lessons,
        },
        "curricula": entries,
    }


def main() -> None:
    script_dir = Path(__file__).resolve().parent
    lumi_api_root = script_dir.parent.parent.parent
    default_java = lumi_api_root / "src" / "main" / "java" / "com" / "lumi" / "service" / "SgkCurriculumCatalog.java"
    default_out = script_dir / "data" / "sgk_curriculum.json"

    parser = argparse.ArgumentParser(description="Trích xuất danh mục SGK Lớp 1-9 từ SgkCurriculumCatalog.java")
    parser.add_argument("--input", type=Path, default=default_java, help="Đường dẫn tới SgkCurriculumCatalog.java")
    parser.add_argument("--output", type=Path, default=default_out, help="Đường dẫn xuất file sgk_curriculum.json")
    args = parser.parse_args()

    if not args.input.exists():
        raise FileNotFoundError(f"Không tìm thấy file nguồn: {args.input}")

    java_source = args.input.read_text(encoding="utf-8")
    catalog_data = parse_sgk_catalog_java(java_source)

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(catalog_data, ensure_ascii=False, indent=2), encoding="utf-8")

    stats = catalog_data["stats"]
    print(
        f"[OK] Đã trích xuất {stats['subjectSemesterUnits']} học kỳ môn học, "
        f"{stats['totalChapters']} chương/chủ đề, {stats['totalLessons']} bài học -> {args.output}"
    )


if __name__ == "__main__":
    main()
