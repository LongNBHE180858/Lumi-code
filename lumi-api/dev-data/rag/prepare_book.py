"""Hiệu đính OCR và chia chunk SGK cho RAG. Chỉ dùng thư viện chuẩn; không gọi API, không ghi DB.

Mỗi cuốn sách là một thư mục cạnh file này, chứa:
  full_book.md      bản Marker gốc (không sửa tay)
  run_info.json     thông tin lần chạy OCR
  batch_*/          ảnh do Marker trích
  book_config.py    mọi thứ riêng của cuốn sách (xem toan-9-tap-1/book_config.py)

Chạy từ thư mục lumi-api:
  python dev-data/rag/prepare_book.py toan-9-tap-1              # hiệu đính + chia chunk + kiểm tra
  python dev-data/rag/prepare_book.py toan-9-tap-1 --validate   # chỉ kiểm tra lại các file đã tạo
  python dev-data/rag/prepare_book.py toan-9-tap-2 --suggest-units  # in ranh giới bài/chương để lập UNITS

Kết quả ghi vào thư mục sách: full_book.corrected.md, corrections.json, chunks/*.chunks.json,
validation-report.json. Hiệu đính giữ nguyên số dòng nên sourceRanges tra được ở cả bản gốc.
Mã băm tính trên nội dung đã quy về LF, để git đổi CRLF khi checkout không làm hỏng kiểm tra.
"""
from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import re
from collections import Counter
from pathlib import Path

RAG = Path(__file__).resolve().parent
IMAGE = re.compile(r'!\[[^\]]*\]\(([^\n]*?\.(?:jpeg|jpg|png))\)')
PAGE = re.compile(r'^\{(\d+)\}-+$')
REQUIRED_FIELDS = ['chunkIndex', 'pageNumber', 'pageEndNumber', 'printedPageNumbers', 'title',
                   'headingPath', 'chunkText', 'sourceRanges', 'imageRefs']
OVERSIZED = 6000
# Loại đoạn mà một dòng mở đầu định nghĩa/định lí/tính chất được phép tách ra khỏi.
DEFINITION_AFTER = ('concept', 'definition', 'introduction', 'example', 'practice', 'application', 'activity')


# ----------------------------------------------------------------------------- helpers

def sha256_lf(path):
    return hashlib.sha256(path.read_bytes().replace(b'\r\n', b'\n')).hexdigest()


def read_lines(path):
    return path.read_bytes().replace(b'\r\n', b'\n').decode('utf-8').splitlines()


def dump(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')


def load_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


def load_config(book_dir):
    spec = importlib.util.spec_from_file_location('book_config', book_dir / 'book_config.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    defaults = dict(
        EMBEDDING_LABEL=module.BOOK_NAME,
        DEFINITION_PATTERN=None,   # dòng mở đầu định nghĩa/định lí/tính chất cần tách thành chunk riêng
        GLOSSARY_UNITS=[],         # unitKey của bảng thuật ngữ: mỗi thuật ngữ một chunk
        SHORT_EXERCISE_CHARS=None,  # câu bài tập ngắn hơn ngưỡng này được gộp với câu liền trước
        EXERCISE_GROUP_CHARS=800,
        MAX_CHUNK_CHARS=None,      # cắt đoạn dài tại dòng trống; None = không cắt
        # (regex unitKey, regex dòng, contentType, mẫu tiêu đề theo nhóm bắt được, chỉ xét dòng tiêu đề #/**)
        EXTRA_LABELS=[],
        EXCLUDED_LINE_PATTERNS=[], CONCEPT_SUBTOPIC_PATTERN=None, NO_EXAMPLE_PRACTICE_MERGE=[],
        REQUIRED_SOURCE_FRAGMENTS=[], CHUNK_REGRESSIONS=[], LABEL_RECOVERY=[], FORMULAS=[],
        PDF_COMPARISON_PAGES=[], NON_CONTENT_PAGES=set(),
    )
    for name, value in defaults.items():
        if not hasattr(module, name):
            setattr(module, name, value)
    return module


def plain(text):
    return re.sub(r'^[#\s]+', '', text).replace('**', '').strip()


def page_map(lines):
    page, pages, markers = None, {}, []
    for n, text in enumerate(lines, 1):
        m = PAGE.match(text)
        if m:
            page = int(m[1]) + 1
            markers.append(page)
        pages[n] = page
    return pages, markers


def relink(text):
    """Ảnh trong chunk tính tương đối từ thư mục chunks/."""
    return IMAGE.sub(lambda m: m[0].replace('](', '](../', 1), text)


def embedding_text(book_label, headings, title, chunk_text):
    """Văn bản đem đi embedding: có ngữ cảnh sách/chương/bài, bỏ phần không mang nghĩa.

    chunkText giữ nguyên để hiển thị và trích dẫn; chỉ embeddingText được làm sạch.
    """
    path = []
    for h in [book_label] + [h for h in headings if h] + ([title] if title and title not in headings else []):
        if path and re.fullmatch(r'Bài \d+', path[-1]):
            path[-1] += '. ' + h  # "Bài 10" + "Căn bậc ba..." -> "Bài 10. Căn bậc ba..."
        elif path and h.startswith(path[-1]):
            path[-1] = h  # "1 Mục" + "1 Mục (phần 2)" -> "1 Mục (phần 2)"
        else:
            path.append(h)
    body = IMAGE.sub('', chunk_text).replace('![]()', '')
    body = re.sub(r'</?(?:ul|ol)>', '', body)
    body = re.sub(r'<li>\s*', '- ', body)
    body = re.sub(r'</li>|</?b>|</?i>|<br\s*/?>', ' ', body)
    body = re.sub(r'(?m)^\|?[\s|:\-]+\|?$\n?', '', body)  # dòng kẻ của bảng
    # Dòng bảng "| a | b |" -> "a: b" để model đọc như câu, không phải kí hiệu kẻ ô.
    body = re.sub(r'(?m)^\|(.*)\|\s*$', lambda m: ': '.join(c.strip() for c in m[1].split('|') if c.strip()), body)
    body = re.sub(r'[ \t]+\n', '\n', body)
    body = re.sub(r'\n{3,}', '\n\n', body).strip()
    return ' > '.join(path) + '\n\n' + body


def split_long(rows, lines, limit):
    """Cắt đoạn dài hơn limit thành các phần gần bằng nhau, tại dòng trống.

    Không cắt giữa bảng hay khối $$...$$; phần cuối quá ngắn (< 150 kí tự) gộp vào phần trước.
    """
    total = sum(len(lines[n - 1]) + 1 for n in rows)
    if total <= limit:
        return [rows]
    target = total / -(-total // limit)  # chia đều cho số phần tối thiểu cần có
    parts, current, size, in_math = [], [], 0, False
    for n in rows:
        text = lines[n - 1]
        safe = not in_math and not text.strip() and not (current and lines[current[-1] - 1].startswith('|'))
        if safe and size >= target:
            parts.append(current)
            current, size = [], 0
        current.append(n)
        size += len(text) + 1
        if text.count('$$') % 2:
            in_math = not in_math
    if current:
        if parts and sum(len(lines[n - 1]) + 1 for n in current if lines[n - 1].strip()) < 150:
            parts[-1] += current
        else:
            parts.append(current)
    return parts


# ----------------------------------------------------------------------------- labelling

def math_label(text, cfg):
    """Ranh giới ngữ nghĩa của sách Toán; không bao giờ là lời giải hay ranh giới trang."""
    t = plain(text)
    exercise = re.match(cfg.EXERCISE_PATTERN, t)
    if exercise:
        return 'Bài tập ' + exercise[1], 'exercise'
    for pattern, kind in [
        (r'Ví dụ\s+\d+', 'example'), (r'Luyện tập(?:\s+\d+)?', 'practice'),
        (r'Vận dụng(?:\s+\d+)?', 'application'),
        (r'Tranh luận', 'discussion'), (r'Thử thách nhỏ', 'challenge'),
        (r'Thực hành', 'activity'), (r'Nhiệm vụ\s+\d+[^:]*', 'activity'),
        (r'EM CÓ BIẾT\s*\??', 'supplement'),
        (r'[A-B]\. (?:TRẮC NGHIỆM|TỰ LUẬN)', 'exercise-section'),
    ]:
        m = re.match(pattern, t, flags=re.I)
        if m:
            return m[0], kind
    if re.match(r'^\d+\s+[A-ZĐÀ-Ỵ]', t):
        bold = re.match(r'^(?:#+\s*)?\*\*([^*]+)\*\*', text.strip())
        return (bold[1] if bold else IMAGE.sub('', t).strip()), 'concept'
    # Mục con có tiêu đề thường/đậm mà Marker xuất không nhất quán; danh sách riêng từng cuốn.
    if cfg.CONCEPT_SUBTOPIC_PATTERN and re.match(cfg.CONCEPT_SUBTOPIC_PATTERN, t):
        if 'thuật ngữ' not in t:
            bold = re.match(r'^(?:#+\s*)?\*\*([^*]+)\*\*', text.strip())
            return (bold[1] if bold else t[:160]), 'concept'
    return None


def history_label(text, cfg):
    """Ranh giới của sách Lịch sử: mục lớn "1 …", mục nhỏ "a) …", Luyện tập – Vận dụng.

    Chỉ xét dòng tiêu đề (# hoặc in đậm) để dòng mở đầu bằng năm ("1945 …") không bị coi là mục.
    "Em có biết?", tư liệu và câu hỏi "?" thường chen giữa một mục nhỏ rồi nội dung mục tiếp tục,
    nên được giữ trong chunk của mục thay vì tách ra.
    """
    if not text.lstrip().startswith(('#', '**')):
        return None
    t = plain(text)
    if re.match(r'^Luyện tập\s*[–-]\s*Vận dụng|^Luyện tập$|^Vận dụng$', t, flags=re.I):
        return 'Luyện tập – Vận dụng', 'exercise'
    if re.match(r'^[1-9]\s+[A-ZĐÀ-ỸẠ-Ỵ]', t):
        return IMAGE.sub('', t).strip(), 'concept'
    if re.match(r'^[a-dđ]\)\s+\S', t):
        return IMAGE.sub('', t).strip(), 'subsection'
    return None


PROFILES = {'math': math_label, 'history': history_label}


# ----------------------------------------------------------------------------- prepare

def prepare(book_dir, cfg):
    raw_path = book_dir / 'full_book.md'
    raw_sha = sha256_lf(raw_path)
    assert raw_sha == cfg.RAW_SHA256, 'Bản OCR gốc đã đổi: kiểm tra lại mốc dòng trong book_config.py trước.'
    raw = read_lines(raw_path)
    lines = raw.copy()
    page_by_line, markers = page_map(lines)
    first, last = cfg.PDF_PAGES
    assert markers == list(range(first, last + 1)), 'Mốc trang Marker không liên tục.'
    offset = cfg.PRINTED_PAGE_OFFSET
    run = load_json(book_dir / 'run_info.json')
    # Sách ghép từ nhiều lần chạy (merge-marker-runs.py) ghi mã băm của từng PDF nguồn trong "sources".
    pdf_sha = run.get('sha256') or [s['sha256'] for s in run.get('sources', [])]
    pdf_path = book_dir / cfg.PDF_FILENAME
    pdf_checked = pdf_path.is_file()
    if pdf_checked:
        actual = hashlib.sha256(pdf_path.read_bytes()).hexdigest()
        assert actual == pdf_sha or actual in pdf_sha, 'PDF khác bản đã OCR.'
    label = PROFILES[cfg.PROFILE]
    changes = []

    def change(n, before, after, kind, evidence):
        if before not in lines[n - 1]:
            return False
        count = lines[n - 1].count(before)
        lines[n - 1] = lines[n - 1].replace(before, after)
        changes.append(dict(line=n, pageNumber=page_by_line[n],
                            printedPageNumber=page_by_line[n] - offset if page_by_line[n] else None,
                            before=before, after=after, occurrences=count, kind=kind, evidence=evidence))
        return True

    for n in range(1, len(lines) + 1):
        for before, after in cfg.SPELLING.items():
            change(n, before, after, 'spelling', 'Chuẩn hoá cụm từ tiếng Việt/thuật ngữ; xem giới hạn rà soát trong README.')
        for prefix in ['- • ', '- - ', '- – ']:
            if lines[n - 1].startswith(prefix):
                change(n, prefix, '- ', 'format', 'Chuẩn hoá dấu đầu dòng Marker; không thay đổi nội dung.')
        change(n, '[?](#)', '?', 'format', 'Dấu hỏi bài tập, không phải liên kết web.')
        if lines[n - 1].startswith('|'):
            before = lines[n - 1]
            after = (re.sub(r'-{3,}', '---', before) if re.fullmatch(r'[|:\-\s]+', before)
                     else re.sub(r'[ \t]{2,}', ' ', before))
            if after != before:
                change(n, before, after, 'format', 'Bỏ khoảng trắng/dấu gạch căn bảng, giữ nguyên các ô và nội dung.')
        before = lines[n - 1]
        after = re.sub(r'\*\*([^*\n]+)\*\*(?=[\w!])', r'**\1** ', before)
        if after != before:
            change(n, before, after, 'format', 'Tách nhãn in đậm bị dính vào nội dung sau nhãn.')
        if re.match(r'^\*\*?HD\d', lines[n - 1]):
            change(n, 'HD', 'HĐ', 'spelling', 'Nhãn hoạt động HĐ của sách.')

    for page, before, after in cfg.FORMULAS:
        hits = sum(change(n, before, after, 'pdf-confirmed',
                          f'Đối chiếu trực quan PDF trang {page}, trang in {page - offset}.')
                   for n in range(1, len(lines) + 1) if page_by_line[n] == page)
        assert hits, ('Không tìm thấy đoạn cần sửa', page, before)

    # Nhãn bị Marker biến thành ảnh rỗng; giữ nguyên lời nhân vật kể cả khi sai có chủ ý.
    for n, prefix in cfg.LABEL_RECOVERY:
        assert change(n, '![]()', prefix, 'label-recovery',
                      'Nhãn phục hồi theo trang PDF tương ứng; không sửa lời nhân vật.'), ('label', n)
    # Liên kết ảnh rỗng còn lại (biểu tượng nhãn mục Marker không trích được) không mang nội dung.
    for n in range(1, len(lines) + 1):
        change(n, '![]()', '', 'format', 'Xoá liên kết ảnh rỗng do Marker sinh ra; không có ảnh hay chữ nào bị mất.')

    corrected = '\n'.join(lines) + '\n'
    assert len(corrected.splitlines()) == len(raw)
    corrected_path = book_dir / 'full_book.corrected.md'
    corrected_path.write_text(corrected, encoding='utf-8', newline='\n')

    # Chỉ bỏ số trang in đứng riêng ở cuối mỗi trang PDF, và mốc phân trang/ghi chú Marker.
    excluded = set()
    for page in range(first, last + 1):
        positions = [n for n in range(1, len(lines) + 1) if page_by_line[n] == page
                     and lines[n - 1].strip() and not lines[n - 1].startswith('<!--')
                     and not PAGE.match(lines[n - 1])]
        if positions and lines[positions[-1] - 1].strip() == str(page - offset):
            excluded.add(positions[-1])
    for n, text in enumerate(lines, 1):
        if PAGE.match(text) or text.startswith('<!--'):
            excluded.add(n)
    for pattern in cfg.EXCLUDED_LINE_PATTERNS:
        for n, text in enumerate(lines, 1):
            if re.fullmatch(pattern, text.strip()):
                excluded.add(n)

    out = book_dir / 'chunks'
    out.mkdir(exist_ok=True)
    digest = sha256_lf(corrected_path)
    common = dict(
        demoOnly=True, subjectName=cfg.SUBJECT, gradeLevel=cfg.GRADE, bookName=cfg.BOOK_NAME,
        sourceNote=cfg.SOURCE_NOTE, reviewStatus='NEEDS_FULL_SOURCE_REVIEW',
        pdfComparisonPages=cfg.PDF_COMPARISON_PAGES,
        pdfComparisonNote='Đã xem các phần nghi lỗi trên những trang này; không có nghĩa toàn bộ mỗi trang đã được soát hết.',
        sourceFiles=dict(markdown='../full_book.corrected.md', rawMarkdown='../full_book.md',
                         metadata='../run_info.json', pdf='../' + cfg.PDF_FILENAME),
        sourceMarkdownSha256=digest, sourcePdfSha256=pdf_sha,
        pageNumberConvention=('pageNumber/pageEndNumber là trang PDF đếm từ 1; ocrPageId đếm từ 0; printedPageNumbers '
                              f'là số trang in, bằng trang PDF trừ {offset} trong phần nội dung này.'),
        sourceRangeConvention='startLine/endLine đếm từ 1, bao gồm hai đầu, trong full_book.corrected.md. Hiệu đính giữ nguyên số dòng nên có thể đối chiếu cùng dòng của full_book.md. Không phải tọa độ PDF.',
        chunkingNote=cfg.CHUNKING_NOTE,
    )
    all_chunks, manifests, covered = [], [], set()

    def ranges(rows):
        result = []
        for n in rows:
            p = page_by_line[n]
            if result and result[-1]['pageNumber'] == p and result[-1]['endLine'] == n - 1:
                result[-1]['endLine'] = n
            else:
                result.append(dict(ocrPageId=p - 1, pageNumber=p, printedPageNumber=p - offset, startLine=n, endLine=n))
        return result

    def text_for(rows):
        return relink('\n'.join(lines[n - 1] for n in rows).strip())

    for start, end, key, title, chapter, lesson in cfg.UNITS:
        rows = [n for n in range(start, end) if n not in excluded]
        while rows and not lines[rows[0] - 1].strip():
            rows.pop(0)
        while rows and not lines[rows[-1] - 1].strip():
            rows.pop()
        assert rows, key
        assert not covered.intersection(rows), ('Hai unit chồng dòng', key)
        covered.update(rows)
        segments, current = [], []
        current_title = 'Mở đầu và mục tiêu bài học' if lesson else title
        current_kind = 'introduction' if lesson or 'mo-dau' in key else 'concept'
        section = current_section = None

        def flush():
            nonlocal current
            if any(lines[n - 1].strip() for n in current):
                segments.append(dict(rows=current, title=current_title, kind=current_kind, section=current_section))
            current = []

        glossary = key in cfg.GLOSSARY_UNITS
        for n in rows:
            text = lines[n - 1]
            if glossary:
                # Mỗi dòng của bảng thuật ngữ là một chunk; tiêu đề và đầu bảng đi cùng dòng đầu tiên.
                cells = [c.strip() for c in text.strip().strip('|').split('|')]
                is_row = (text.startswith('|') and len(cells) >= 2 and not re.fullmatch(r'[|:\-\s]+', text)
                          and cells[0].upper() != cells[0])
                current.append(n)
                if is_row:
                    segments.append(dict(rows=current, title=cells[0], kind='glossary', section=None))
                    current = []
                continue
            lab = label(text, cfg)
            # Nhãn riêng từng phần (ví dụ HĐ1… trong trải nghiệm, câu "9." trong ôn tập cuối năm).
            for unit_pattern, line_pattern, kind, title_format, headings_only in cfg.EXTRA_LABELS:
                if lab:
                    break
                if not re.match(unit_pattern, key):
                    continue
                if headings_only and not text.lstrip().startswith(('#', '**')):
                    continue
                m = re.match(line_pattern, plain(text))
                if m:
                    lab = (title_format.format(*m.groups(), m[0].strip()), kind)
            # Định nghĩa/định lí/tính chất tách khỏi hoạt động hay ví dụ dẫn dắt đứng trước nó.
            if (not lab and cfg.DEFINITION_PATTERN and current_kind in DEFINITION_AFTER
                    and re.match(cfg.DEFINITION_PATTERN, plain(text))):
                flush()
                # Mục chứa nó đã nằm trong headingPath, nên tiêu đề chỉ nói loại nội dung.
                current_title = 'Định nghĩa, định lí, tính chất'
                current_kind = 'definition'
            if lab:
                flush()
                current_title, current_kind = lab
                if current_kind == 'concept' and re.match(r'^\d+\s', current_title):
                    section = current_title
                if current_kind == 'subsection':
                    current_kind = 'concept'  # mục nhỏ a), b) của sách Sử là nội dung kiến thức của mục lớn
                current_section = section
            # Tiêu đề BÀI TẬP gắn vào câu bài tập đầu tiên, không tạo chunk rỗng nội dung.
            if plain(text) == 'BÀI TẬP':
                flush()
                current_title, current_kind = 'Bài tập', 'exercise-section'
                section = current_section = 'Bài tập'
            current.append(n)
        if glossary and current and segments:
            segments[-1]['rows'] += current  # dòng trống/ghi chú sau bảng
            current = []
        flush()

        merged = []
        for seg in segments:
            def heading_only(part):
                return not any(IMAGE.sub('', lines[n - 1]).strip()
                               and not lines[n - 1].startswith('#')
                               and not re.match(r'^\*\*\d+ ', lines[n - 1])
                               for n in part['rows'])
            if merged and (heading_only(merged[-1]) or
                           (merged[-1]['kind'] == 'exercise-section' and len(text_for(merged[-1]['rows'])) < 110)):
                lead = merged.pop()
                seg['rows'] = lead['rows'] + seg['rows']
            # Ví dụ ngắn đi cùng luyện tập ngay sau; ví dụ dài giữ nguyên một chunk.
            if (merged and seg['kind'] == 'practice' and merged[-1]['kind'] == 'example'
                    and (lesson, seg['title']) not in cfg.NO_EXAMPLE_PRACTICE_MERGE
                    and len(text_for(seg['rows'])) + len(text_for(merged[-1]['rows'])) < 2400):
                merged[-1]['rows'] += seg['rows']
                merged[-1]['title'] += ' và ' + seg['title']
            else:
                merged.append(seg)

        # Câu bài tập rất ngắn liên tiếp gộp thành một chunk để không chiếm chỗ trong top-k.
        if cfg.SHORT_EXERCISE_CHARS:
            grouped = []
            for seg in merged:
                prev = grouped[-1] if grouped else None
                if (prev and seg['kind'] == prev['kind'] == 'exercise'
                        and len(text_for(seg['rows'])) < cfg.SHORT_EXERCISE_CHARS
                        and len(text_for(prev['rows'])) + len(text_for(seg['rows'])) <= cfg.EXERCISE_GROUP_CHARS
                        and len(text_for(prev['rows'])) < cfg.EXERCISE_GROUP_CHARS):
                    prev['rows'] += seg['rows']
                    # "Bài tập 2.1" + "Bài tập 2.3" -> "Bài tập 2.1–2.3"
                    group_title = prev.setdefault('first_title', prev['title'])
                    head = re.match(r'(.*?)(\d+(?:\.\d+)?)$', group_title)
                    tail = re.match(r'(.*?)(\d+(?:\.\d+)?)$', seg['title'])
                    same = head and tail and head[1] == tail[1]
                    prev['title'] = group_title + '–' + (tail[2] if same else seg['title'])
                else:
                    grouped.append(seg)
            merged = grouped

        # Đoạn vượt giới hạn được cắt tại dòng trống (sách Toán để None: không tách ví dụ khỏi lời giải).
        if cfg.MAX_CHUNK_CHARS:
            split = []
            for seg in merged:
                parts = split_long(seg['rows'], lines, cfg.MAX_CHUNK_CHARS)
                for i, rows_part in enumerate(parts):
                    split.append(dict(seg, rows=rows_part,
                                      title=seg['title'] if len(parts) == 1 else f'{seg["title"]} (phần {i + 1})'))
            merged = split

        chunks = []
        for local, seg in enumerate(merged):
            selected = seg['rows']
            while selected and not lines[selected[0] - 1].strip():
                selected.pop(0)
            while selected and not lines[selected[-1] - 1].strip():
                selected.pop()
            text = text_for(selected)
            ps = sorted({page_by_line[n] for n in selected if lines[n - 1].strip()})
            refs = list(dict.fromkeys(m[1] for m in IMAGE.finditer(text)))
            headings = [f'Chương {chapter}. ' + cfg.CHAPTERS[chapter]] if chapter else []
            headings += [f'Bài {lesson}', title] if lesson else [title]
            if seg['section'] and seg['section'] not in headings:
                headings.append(seg['section'])
            chunks.append(dict(
                chunkIndex=len(all_chunks) + len(chunks), lessonChunkIndex=local,
                pageNumber=ps[0], pageEndNumber=ps[-1], printedPageNumbers=[p - offset for p in ps],
                title=seg['title'], headingPath=headings, chunkText=text,
                embeddingText=embedding_text(cfg.EMBEDDING_LABEL, headings, seg['title'], text),
                sourceRanges=ranges(selected), imageRefs=refs,
                chapterNumber=chapter, lessonNumber=lesson, unitKey=key, contentType=seg['kind'],
                reviewStatus='NEEDS_FULL_SOURCE_REVIEW',
            ))
        for pos, c in enumerate(chunks):
            related = []
            if pos and lesson and re.search(r'tình huống mở đầu', c['chunkText'], re.I):
                related.append(chunks[0]['chunkIndex'])
            if re.search(r'Thực hành (?:trên|ở trên)', c['chunkText'], re.I):
                previous = [x for x in chunks[:pos] if x['title'].startswith('Thực hành')]
                if previous:
                    related.append(previous[-1]['chunkIndex'])
            c['contextChunkIndexes'] = list(dict.fromkeys(related))
        all_chunks += chunks
        dump(out / (key + '.chunks.json'), dict(common, title=cfg.TITLE_PREFIX + title, lessonNumber=lesson,
                                                 lessonTitle=title, chapterNumber=chapter, chunks=chunks))
        manifests.append(dict(file=key + '.chunks.json', title=title, lessonNumber=lesson, chapterNumber=chapter,
                              chunkCount=len(chunks), firstChunkIndex=chunks[0]['chunkIndex'],
                              lastChunkIndex=chunks[-1]['chunkIndex']))

    # Mọi dòng nội dung học tập không rỗng phải nằm trong đúng một chunk hoặc bị loại có lý do.
    lo, hi = cfg.CONTENT_PAGES
    omissions = [dict(line=n, pageNumber=page_by_line[n], text=text) for n, text in enumerate(lines, 1)
                 if lo <= (page_by_line[n] or 0) <= hi and page_by_line[n] not in cfg.NON_CONTENT_PAGES
                 and text.strip() and n not in covered and n not in excluded]
    assert not omissions, omissions[:10]
    dump(out / 'book.chunks.json', dict(common, title=cfg.TITLE_PREFIX + 'Toàn bộ nội dung học tập',
                                        lessonNumber=None, lessonTitle=None, chunks=all_chunks))
    dump(book_dir / 'corrections.json', dict(
        rawMarkdownSha256=raw_sha, correctedMarkdownSha256=digest, changes=changes,
        note='pdf-confirmed: sửa theo ảnh PDF đã xem; spelling: chuẩn hoá cụm từ; label-recovery: phục hồi nhãn; format: chỉ cú pháp. Không phải chứng nhận toàn sách đã soát hết.'))

    counts = Counter(c['contentType'] for c in all_chunks)
    lessons = sorted(u['lessonNumber'] for u in manifests if u['lessonNumber'])
    report = dict(
        sourcePdfPages=last - first + 1, sourcePageMarkers=len(markers), unitFiles=len(manifests),
        lessonFiles=len(lessons), chunkCount=len(all_chunks), contentTypes=dict(counts),
        correctionEntries=len(changes), correctionOccurrences=sum(c['occurrences'] for c in changes),
        correctionsByKind=dict(Counter(c['kind'] for c in changes)),
        imageReferenceCount=sum(len(c['imageRefs']) for c in all_chunks),
        uniqueImages=len({r for c in all_chunks for r in c['imageRefs']}),
        minChunkCharacters=min(len(c['chunkText']) for c in all_chunks),
        maxChunkCharacters=max(len(c['chunkText']) for c in all_chunks),
        oversizedChunks=[c['chunkIndex'] for c in all_chunks if len(c['chunkText']) > OVERSIZED],
        validation='PENDING', pdfChecksumChecked=pdf_checked,
        reviewStatus='NEEDS_FULL_SOURCE_REVIEW', pdfComparisonPages=cfg.PDF_COMPARISON_PAGES,
        excludedContent=cfg.EXCLUDED_CONTENT, units=manifests)
    dump(book_dir / 'validation-report.json', report)
    validate(book_dir, cfg)


# ----------------------------------------------------------------------------- validate

def validate(book_dir, cfg):
    """Kiểm tra độc lập trên các file đã ghi ra đĩa."""
    out = book_dir / 'chunks'
    book = load_json(out / 'book.chunks.json')
    audit = load_json(book_dir / 'corrections.json')
    report_path = book_dir / 'validation-report.json'
    report = load_json(report_path)
    source_path, raw_path = book_dir / 'full_book.corrected.md', book_dir / 'full_book.md'
    source, original = read_lines(source_path), read_lines(raw_path)
    offset = cfg.PRINTED_PAGE_OFFSET
    assert len(source) == len(original)
    assert sha256_lf(raw_path) == audit['rawMarkdownSha256'] == cfg.RAW_SHA256
    assert sha256_lf(source_path) == book['sourceMarkdownSha256'] == audit['correctedMarkdownSha256']

    replay = original.copy()
    for edit in audit['changes']:
        i = edit['line'] - 1
        assert replay[i].count(edit['before']) == edit['occurrences'], edit
        replay[i] = replay[i].replace(edit['before'], edit['after'])
    assert replay == source, 'Có thay đổi không được ghi trong corrections.json'

    pages, _ = page_map(source)
    chunks = book['chunks']
    assert len(chunks) == report['chunkCount']
    assert [c['chunkIndex'] for c in chunks] == list(range(len(chunks)))
    coverage = Counter()
    by_index = {c['chunkIndex']: c for c in chunks}
    for c in chunks:
        assert set(REQUIRED_FIELDS) <= set(c), c['chunkIndex']
        assert c['chunkText'].strip()
        rows = []
        for r in c['sourceRanges']:
            assert 1 <= r['startLine'] <= r['endLine'] <= len(source)
            assert r['ocrPageId'] == r['pageNumber'] - 1
            assert r['printedPageNumber'] == r['pageNumber'] - offset
            for n in range(r['startLine'], r['endLine'] + 1):
                assert pages[n] == r['pageNumber']
                rows.append(n)
                if source[n - 1].strip():
                    coverage[n] += 1
        text = relink('\n'.join(source[n - 1] for n in rows).strip())
        assert text == c['chunkText'], c['chunkIndex']
        used = sorted({pages[n] for n in rows if source[n - 1].strip()})
        assert [used[0], used[-1]] == [c['pageNumber'], c['pageEndNumber']]
        assert [p - offset for p in used] == c['printedPageNumbers']
        refs = list(dict.fromkeys(m[1] for m in IMAGE.finditer(text)))
        assert refs == c['imageRefs']
        for ref in refs:
            assert (out / ref).is_file(), ref
        for index in c['contextChunkIndexes']:
            assert 0 <= index < c['chunkIndex'] and by_index[index]['unitKey'] == c['unitKey']
        assert '![]()' not in text and not re.search(r'^\{\d+\}-+', text, re.M), c['chunkIndex']
        # Kiểm tra cặp dấu/môi trường chỉ bắt lỗi trích xuất, không xác nhận toán học đúng.
        assert text.count('$$') % 2 == 0, c['chunkIndex']
        assert text.replace('$$', '').count('$') % 2 == 0, c['chunkIndex']
        latex = re.sub(r'\\[{}]', '', text)
        assert latex.count('{') == latex.count('}'), c['chunkIndex']
        for env in ['cases', 'aligned', 'array']:
            assert text.count('\\begin{' + env + '}') == text.count('\\end{' + env + '}'), c['chunkIndex']
        assert '![](' not in c['title'], c['title']
        emb = c.get('embeddingText', '')
        assert emb.startswith(cfg.EMBEDDING_LABEL), c['chunkIndex']
        assert not IMAGE.search(emb) and '![]()' not in emb and '<li>' not in emb, c['chunkIndex']
    assert not coverage or max(coverage.values()) == 1, 'Một dòng nằm trong hai chunk'

    units = []
    for unit in report['units']:
        payload = load_json(out / unit['file'])
        group = payload['chunks']
        assert group == chunks[unit['firstChunkIndex']:unit['lastChunkIndex'] + 1], unit['file']
        assert [c['lessonChunkIndex'] for c in group] == list(range(len(group)))
        units.append(payload)
    assert sorted(p['lessonNumber'] for p in units if p['lessonNumber']) == list(cfg.LESSONS)
    assert sum(len(p['chunks']) for p in units) == len(chunks)

    # Hồi quy riêng từng cuốn: công thức đã sửa phải còn, phát biểu sai có chủ ý phải nằm trong đúng loại chunk.
    joined = '\n'.join(source)
    for fragment in cfg.REQUIRED_SOURCE_FRAGMENTS:
        assert fragment in joined, fragment
    for wrong in cfg.SPELLING:
        assert wrong not in joined or wrong in cfg.SPELLING.values() or any(
            wrong in right for right in cfg.SPELLING.values()), ('Lỗi OCR còn sót sau hiệu đính', wrong)
    for phrase, must_contain, kind in cfg.CHUNK_REGRESSIONS:
        matches = [c for c in chunks if phrase in c['chunkText']]
        assert len(matches) == 1, (phrase, len(matches))
        assert must_contain in matches[0]['chunkText'] and matches[0]['contentType'] == kind, phrase

    report['validation'] = 'PASS'
    report['checks'] = ['Raw OCR checksum (LF)', 'PDF checksum' if report.get('pdfChecksumChecked') else 'PDF không có trong thư mục: bỏ qua checksum PDF',
                        f'{report["sourcePageMarkers"]} ordered page markers', f'{len(cfg.LESSONS)} lesson files',
                        'All teaching-content lines covered', 'Required chunk fields', 'Global consecutive chunkIndex',
                        'Audit replay reproduces corrected source', 'Source ranges reconstruct chunkText exactly',
                        'Image files exist', 'Balanced LaTeX delimiters and environments',
                        'embeddingText has book/lesson context and no image links or HTML', 'Book-specific regressions']
    dump(report_path, report)
    print(json.dumps({k: v for k, v in report.items() if k not in ['units', 'checks']}, ensure_ascii=False, indent=2))
    print(f'PASS: {len(chunks)} chunks, {len(units)} unit files.')


# ----------------------------------------------------------------------------- suggest

def suggest_units(book_dir):
    """In các dòng giống ranh giới chương/bài để lập UNITS; người lập cấu hình phải duyệt lại."""
    lines = read_lines(book_dir / 'full_book.md')
    pages, _ = page_map(lines)
    pattern = re.compile(r'^(?:#+\s*)?\**\s*(Chương\s+[IVXLC\d]+|CHƯƠNG\s+[IVXLC\d]+|Bài\s+\d+|BÀI\s+\d+|'
                         r'LUYỆN TẬP CHUNG|BÀI TẬP CUỐI|BÀI TẬP CUỔI|BÀI TẬP ÔN TẬP|HOẠT ĐỘNG THỰC HÀNH|'
                         r'BẢNG (?:TRA CỨU|GIẢI THÍCH)|Phần|PHẦN|EM CÓ BIẾT|ĐỌC THÊM)', re.I)
    print(f'sha256(LF) = {sha256_lf(book_dir / "full_book.md")}')
    for n, text in enumerate(lines, 1):
        if pattern.match(text.strip()):
            print(f'{n:6d}  PDF {pages[n]!s:>4}  {text.strip()[:110]}')


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('book', help='tên thư mục sách trong dev-data/rag, ví dụ toan-9-tap-1')
    mode = ap.add_mutually_exclusive_group()
    mode.add_argument('--validate', action='store_true')
    mode.add_argument('--suggest-units', action='store_true')
    args = ap.parse_args()
    book_dir = RAG / args.book
    assert book_dir.is_dir(), book_dir
    if args.suggest_units:
        suggest_units(book_dir)
        return
    cfg = load_config(book_dir)
    (validate if args.validate else prepare)(book_dir, cfg)


if __name__ == '__main__':
    main()
