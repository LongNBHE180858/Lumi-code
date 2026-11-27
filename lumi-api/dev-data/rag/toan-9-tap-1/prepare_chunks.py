"""Prepare local textbook data. Standard library only; never connects to the DB.

Run: python dev-data/rag/toan-9-tap-1/prepare_chunks.py
Source ranges refer to full_book.corrected.md (1-based, inclusive).
Corrections preserve line count, so the same ranges also locate the raw OCR.
"""
from __future__ import annotations

import hashlib
import json
import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent
RAW_SHA256 = '12e3786d30810b07fb24a14b4619f3f67a55ac44e6494a2fac37b1caa042bc39'
IMAGE = re.compile(r'!\[[^\]]*\]\(([^\n]*?\.(?:jpeg|jpg|png))\)')
PAGE = re.compile(r'^\{(\d+)\}-+$')

# Phrase-specific corrections, not a general Vietnamese spell checker.
# They must never change operators, numbers or intentionally false statements.
SPELLING = {
    'HƯỚNG DẦN': 'HƯỚNG DẪN', 'LỜI NÓI BẢU': 'LỜI NÓI ĐẦU',
    'VỔI CUỘC SỐNG': 'VỚI CUỘC SỐNG',
    'HAI ẤN': 'HAI ẨN', 'MỘT ẤN': 'MỘT ẨN',
    'hai ấn': 'hai ẩn', 'một ấn': 'một ẩn',
    'CHỨA ẤN': 'CHỨA ẨN', 'BẮT PHƯƠNG TRÌNH': 'BẤT PHƯƠNG TRÌNH',
    'CÂM TAY': 'CẦM TAY', 'BằNG CÁCH': 'BẰNG CÁCH',
    'CUỔI CHƯƠNG': 'CUỐI CHƯƠNG', 'CUỔI CHƯỜNG': 'CUỐI CHƯƠNG',
    'CUỐI CHƯỚNG': 'CUỐI CHƯƠNG', 'BIỂN ĐỔI ĐƠN GIẢN': 'BIẾN ĐỔI ĐƠN GIẢN',
    'VỐI PHÉP NHÂN': 'VỚI PHÉP NHÂN', 'TRỤC CĂN THỨC Ở MẦU': 'TRỤC CĂN THỨC Ở MẪU',
    'MỘT SỔ HỆ THỨC': 'MỘT SỐ HỆ THỨC', 'CẠNH HUYÊN': 'CẠNH HUYỀN',
    'MỞ ĐẢU VỀ': 'MỞ ĐẦU VỀ', 'Dường tròn': 'Đường tròn',
    'ĐƯỜNG THẮNG': 'ĐƯỜNG THẲNG', 'TƯƠNG ĐỔI': 'TƯƠNG ĐỐI',
    'HìNH QUAT TRÒN': 'HÌNH QUẠT TRÒN',
    'hình quat tròn': 'hình quạt tròn', 'Hình quat tròn': 'Hình quạt tròn',
    'hình quát tròn': 'hình quạt tròn', 'Hình quát tròn': 'Hình quạt tròn',
    'TÍNH CHIỄU CAO': 'TÍNH CHIỀU CAO', 'TRA CỨU TỬ NGỮ': 'TRA CỨU TỪ NGỮ',
    'bất đảng thức': 'bất đẳng thức', 'Bất đảng thức': 'Bất đẳng thức',
    'BẤT ĐẪNG THỨC': 'BẤT ĐẲNG THỨC',
    'căn thúc': 'căn thức', 'biểu thúc': 'biểu thức', 'đẳng thúc': 'đẳng thức',
    'Chúng minh': 'Chứng minh', 'Chúng tỏ': 'Chứng tỏ',
    'Quy động mẫu': 'Quy đồng mẫu', 'quy động mẫu': 'quy đồng mẫu',
    'thoát mãn': 'thoả mãn', 'bắc cẩu': 'bắc cầu',
    'cùng chiếu': 'cùng chiều', 'ngược chiếu': 'ngược chiều',
    'bao nhiều': 'bao nhiêu', 'đúng yên': 'đứng yên',
    'hiệu điện thể': 'hiệu điện thế', 'hiệu điện thê': 'hiệu điện thế',
    'huống dẫn': 'hướng dẫn', 'cánh buôm': 'cánh buồm',
    'tượng trung': 'tượng trưng', 'đường viên': 'đường viền',
    'Chia ba mỗi quả quýt rổi': 'Chia ba mỗi quả quýt rồi',
    'Trực căn thức': 'Trục căn thức',
    'c) Về hai đường thẳng': 'c) Vẽ hai đường thẳng',
    'trên via hè': 'trên vỉa hè', 'cạnh kể với góc': 'cạnh kề với góc',
    'cần tại đỉnh': 'cân tại đỉnh', 'để đựng đổ': 'để đựng đồ',
    'Một phân hình tròn': 'Một phần hình tròn',
    '| Phân nằm giữa': '| Phần nằm giữa',
    'Bác dụ định': 'Bác dự định', 'Hồi  $x$': 'Hỏi  $x$',
    'Tuân tới': 'Tuần tới', 'thấy thể dục': 'thầy thể dục',
    'Thay đấu “?”': 'Thay dấu “?”',
    'Cộng từng về': 'Cộng từng vế', 'Chia hai về': 'Chia hai vế',
    'cạnh kê': 'cạnh kề', 'ở hai bên hổ nước': 'ở hai bên hồ nước',
    'Tứ giác lỗi': 'Tứ giác lồi', 'toà chung cu': 'toà chung cư',
}

# (PDF page, exact OCR fragment, corrected fragment).
# Formula changes below have been compared visually with the supplied PDF.
FORMULAS = [
    (17, '[MODE 5](#) [1](#)', '[MODE] [5] [1]'),
    (17, '[2](#) [3](#) [4](#) [5](#) [6](#) [7](#) [8](#)',
     '[2] [=] [3] [=] [4] [=] [5] [=] [6] [=] [7] [=]'),
    (17, '[8](#)', '[=]'),
    (17, '[AC](#)', '[AC]'), (17, '[▲](#)', '[▲]'), (17, '[▼](#)', '[▼]'),
    (47, r'Bấm các phím  $\sqrt{a}$  1 1 • 1 =  $\sqrt[3]{a}$',
     r'Bấm các phím [√] [1] [1] [.] [1] [=] [S⇔D]'),
    (50, r'$3\sqrt{x^2 - x + 1}$', r'$3\sqrt{x^2} - x + 1$'),
    (51, r'$\sqrt{100} \cdot 4$', r'$\sqrt{100 \cdot 4}$'),
    (52, r'$\sqrt{100} : 4$', r'$\sqrt{100 : 4}$'),
    (52, r'\frac{\sqrt{A}}{\sqrt{B}} = \frac{\sqrt{A}}{\sqrt{B}}',
     r'\frac{\sqrt{A}}{\sqrt{B}} = \sqrt{\frac{A}{B}}'),
    (52, r'= \sqrt{8} : 2 =', r'= \sqrt{8 : 2} ='),
    (52, r'= \sqrt{52a^3} : (13a) =', r'= \sqrt{52a^3 : (13a)} ='),
    (53, r'$a \cdot \frac{\sqrt{2}}{a^2} =', r'$a \cdot \sqrt{\frac{2}{a^2}} ='),
    (53, r'$(a^2 - 1) \cdot \frac{5}{\sqrt{(a-1)^2}}$',
     r'$(a^2 - 1) \cdot \sqrt{\frac{5}{(a-1)^2}}$'),
    (57, r'\sqrt{\left(\frac{2}{7}\right)^2} \cdot 7',
     r'\sqrt{\left(\frac{2}{7}\right)^2 \cdot 7}'),
    (59, r'\frac{C}{\sqrt{A+B}}', r'\frac{C}{\sqrt{A}+B}'),
    (60, r'\sqrt{75} = \sqrt{3 \cdot 5}', r'\sqrt{75} = \sqrt{3 \cdot 5^2}'),
    (60, r'\sqrt{x-1}', r'\sqrt{x}-1'),
    (60, r'\sqrt{x+1}', r'\sqrt{x}+1'),
    (63, r'SHIFT $\sqrt{3}$ $\boxed{3}$ $\boxed{4}$ $\boxed{3}$ $\boxed{3}$',
     'SHIFT [√] [3] [4] [3] [=]'),
    (63, r'SHIFT $\sqrt{12}$ $\boxed{1}$ $\boxed{2}$ $\boxed{3}$',
     'SHIFT [√] [1] [2] [=]'),
    (63, r'SHIFT  $\sqrt{3}$   $\boxed{3}$   $\boxed{4}$   $\boxed{2}$   $\boxed{5}$   $\boxed{3}$',
     'SHIFT [√] [3] [.] [2] [5] [=]'),
    (65, r'- \sqrt{3(\sqrt{3}+1)} + 2', r'- \sqrt{3}(\sqrt{3}+1) + 2'),
    (73, r"$\sin 2 7^\circ 11' \equiv$", '[sin] [2] [7] [°′″] [=]'),
    (73, r"$\cos 3 2^\circ 11' 1 5^\circ 11' \equiv$", '[cos] [3] [2] [°′″] [1] [5] [°′″] [=]'),
    (73, r"$\tan 5 2^\circ 11' 1 2^\circ 11' \equiv$", '[tan] [5] [2] [°′″] [1] [2] [°′″] [=]'),
    (73, r"$\tan 3 5^\circ 11' 2 3^\circ 11' \equiv x^3 \equiv$", '[tan] [3] [5] [°′″] [2] [3] [°′″] [=] [x⁻¹] [=]'),
    (74, r'Bấm tiếp $\cos$', 'Bấm tiếp [°′″]'),
    (74, r'$\sin 0 \cdot 3 \cdot 2 \cdot 1 \cdot 4 = 3$', '[SHIFT] [sin] [0] [.] [3] [2] [1] [4] [=]'),
    (74, r'$\cos 0 \cdot 4 \cdot 3 \cdot 2 \cdot 1 = 4$', '[SHIFT] [cos] [0] [.] [4] [3] [2] [1] [=]'),
    (74, r'$\tan 1 \cdot 2 \cdot 7 \cdot 4 \cdot 2 = 7$', '[SHIFT] [tan] [1] [.] [2] [7] [4] [2] [=]'),
    (74, r'$\cot 1 \cdot 5 \cdot 3 \cdot 8 \cdot 4 \cdot 8 = 5$', '[SHIFT] [tan] [1] [.] [5] [3] [8] [4] [x⁻¹] [=]'),
    (74, 'khoảng cách  $AB$  chứa?', 'khoảng cách  $AB$  chưa?'),
    (109, "( $O; R$ ) và ( $O; R'$ )", "( $O; R$ ) và ( $O'; R'$ )"),
    (109, 'đụng', 'đựng'),
    (111, r"\Delta POA \approx \Delta PO'B", r"\Delta POA \sim \Delta PO'B"),
]

PDF_COMPARISON_PAGES = [4, 7, 17, 47, 50, 51, 52, 53, 56, 57, 58, 59,
                        60, 63, 65, 73, 74, 103, 105, 109, 111, 121]

# Lines are deliberate source anchors. A checksum guard prevents applying these
# to a different edition or a newly extracted OCR file.
# start, end-exclusive, filename stem, title, chapter, lesson number
UNITS = [
    (179,191,'chuong-01-mo-dau','Mở đầu chương I',1,None),
    (191,488,'bai-01','Khái niệm phương trình và hệ hai phương trình bậc nhất hai ẩn',1,1),
    (490,799,'bai-02','Giải hệ hai phương trình bậc nhất hai ẩn',1,2),
    (801,882,'chuong-01-doc-them','Giải hệ hai phương trình bậc nhất hai ẩn bằng phương pháp hình học',1,None),
    (884,984,'chuong-01-luyen-tap-chung','Luyện tập chung — Chương I',1,None),
    (986,1114,'bai-03','Giải bài toán bằng cách lập hệ phương trình',1,3),
    (1116,1165,'chuong-01-bai-tap','Bài tập cuối chương I',1,None),
    (1167,1178,'chuong-02-mo-dau','Mở đầu chương II',2,None),
    (1178,1401,'bai-04','Phương trình quy về phương trình bậc nhất một ẩn',2,4),
    (1403,1683,'bai-05','Bất đẳng thức và tính chất',2,5),
    (1685,1781,'chuong-02-luyen-tap-chung','Luyện tập chung — Chương II',2,None),
    (1783,2014,'bai-06','Bất phương trình bậc nhất một ẩn',2,6),
    (2016,2076,'chuong-02-bai-tap','Bài tập cuối chương II',2,None),
    (2076,2096,'chuong-02-doc-them','Bất đẳng thức giữa trung bình cộng và trung bình nhân',2,None),
    (2098,2112,'chuong-03-mo-dau','Mở đầu chương III',3,None),
    (2112,2341,'bai-07','Căn bậc hai và căn thức bậc hai',3,7),
    (2343,2510,'bai-08','Khai căn bậc hai với phép nhân và phép chia',3,8),
    (2512,2594,'chuong-03-luyen-tap-chung-01','Luyện tập chung — Bài 7 và Bài 8',3,None),
    (2596,2861,'bai-09','Biến đổi đơn giản và rút gọn biểu thức chứa căn thức bậc hai',3,9),
    (2863,2991,'bai-10','Căn bậc ba và căn thức bậc ba',3,10),
    (2993,3073,'chuong-03-luyen-tap-chung-02','Luyện tập chung — Bài 9 và Bài 10',3,None),
    (3075,3122,'chuong-03-bai-tap','Bài tập cuối chương III',3,None),
    (3124,3135,'chuong-04-mo-dau','Mở đầu chương IV',4,None),
    (3135,3520,'bai-11','Tỉ số lượng giác của góc nhọn',4,11),
    (3522,3772,'bai-12','Một số hệ thức giữa cạnh, góc trong tam giác vuông và ứng dụng',4,12),
    (3774,3880,'chuong-04-luyen-tap-chung','Luyện tập chung — Chương IV',4,None),
    (3882,3990,'chuong-04-bai-tap','Bài tập cuối chương IV',4,None),
    (3992,4004,'chuong-05-mo-dau','Mở đầu chương V',5,None),
    (4004,4186,'bai-13','Mở đầu về đường tròn',5,13),
    (4188,4390,'bai-14','Cung và dây của một đường tròn',5,14),
    (4392,4608,'bai-15','Độ dài của cung tròn. Diện tích hình quạt tròn và hình vành khuyên',5,15),
    (4610,4719,'chuong-05-luyen-tap-chung-01','Luyện tập chung — Bài 13 đến Bài 15',5,None),
    (4721,4932,'bai-16','Vị trí tương đối của đường thẳng và đường tròn',5,16),
    (4934,5143,'bai-17','Vị trí tương đối của hai đường tròn',5,17),
    (5145,5300,'chuong-05-luyen-tap-chung-02','Luyện tập chung — Bài 16 và Bài 17',5,None),
    (5302,5400,'chuong-05-bai-tap','Bài tập cuối chương V',5,None),
    (5402,5476,'trai-nghiem-01','Pha chế dung dịch theo nồng độ yêu cầu',None,None),
    (5478,5532,'trai-nghiem-02','Tính chiều cao và xác định khoảng cách',None,None),
    (5638,5671,'bang-giai-thich-thuat-ngu','Bảng giải thích thuật ngữ',None,None),
]
CHAPTERS = {
    1: 'Phương trình và hệ hai phương trình bậc nhất hai ẩn',
    2: 'Phương trình và bất phương trình bậc nhất một ẩn',
    3: 'Căn bậc hai và căn bậc ba',
    4: 'Hệ thức lượng trong tam giác vuông', 5: 'Đường tròn',
}


def dump(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def plain(text):
    return re.sub(r'^[#\s]+', '', text).replace('**', '').strip()


def label(text):
    """A semantic boundary, never a solution or a page boundary."""
    t = plain(text)
    exercise = re.match(r'^(?:BÀI TẬP\s*)?(?:\$\$)?([1-5]\.\d+)\.', t)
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
        bold = re.match(r'^(?:#+\s*)?\*\*([^*]+)\*\*',text.strip())
        return (bold[1] if bold else IMAGE.sub('',t).strip()), 'concept'
    # Subtopic starts, including plain/bold titles inconsistently emitted by Marker.
    if re.match(r'^(?:Khái niệm |Nghiệm của bất phương trình$|Tính chất của căn bậc hai$|'
                r'Tính căn bậc (?:hai|ba) của một số bằng|'
                r'Giá trị lượng giác |Tỉ số lượng giác của hai góc phụ nhau$|'
                r'Cách giải phương trình chứa|Diện tích hình quạt|'
                r'Giải tam giác vuông là gì\?)', t):
        if 'thuật ngữ' not in t:
            bold = re.match(r'^(?:#+\s*)?\*\*([^*]+)\*\*',text.strip())
            return (bold[1] if bold else t[:160]), 'concept'
    return None


def main():
    raw_bytes = (ROOT / 'full_book.md').read_bytes()
    assert hashlib.sha256(raw_bytes).hexdigest() == RAW_SHA256, 'Raw OCR changed; recheck anchors first.'
    raw = raw_bytes.decode('utf-8').splitlines()
    lines = raw.copy()
    page_by_line = {}
    page = None
    markers = []
    for n, text in enumerate(lines, 1):
        m = PAGE.match(text)
        if m:
            page = int(m[1]) + 1
            markers.append(page)
        page_by_line[n] = page
    assert markers == list(range(1, 124))
    pdf = next(ROOT.glob('*.pdf'))
    run = json.loads((ROOT / 'run_info.json').read_text(encoding='utf-8'))
    assert hashlib.sha256(pdf.read_bytes()).hexdigest() == run['sha256']
    changes = []

    def change(n, before, after, kind, evidence):
        if before not in lines[n-1]:
            return False
        count = lines[n-1].count(before)
        lines[n-1] = lines[n-1].replace(before, after)
        changes.append(dict(line=n, pageNumber=page_by_line[n],
                            printedPageNumber=page_by_line[n]-2 if page_by_line[n] else None,
                            before=before, after=after, occurrences=count, kind=kind, evidence=evidence))
        return True

    for n in range(1, len(lines)+1):
        for before, after in SPELLING.items():
            change(n, before, after, 'spelling', 'Chuẩn hoá cụm từ tiếng Việt/thuật ngữ; xem giới hạn rà soát trong README.')
        # Normalize only duplicated Markdown bullet prefixes.
        for prefix in ['- • ', '- - ', '- – ']:
            if lines[n-1].startswith(prefix):
                change(n, prefix, '- ', 'format', 'Chuẩn hoá dấu đầu dòng Marker; không thay đổi nội dung.')
        change(n, '[?](#)', '?', 'format', 'Dấu hỏi bài tập, không phải liên kết web.')
        if lines[n-1].startswith('|'):
            before=lines[n-1]
            after=(re.sub(r'-{3,}','---',before) if re.fullmatch(r'[|:\-\s]+',before)
                   else re.sub(r'[ \t]{2,}',' ',before))
            if after!=before:
                change(n,before,after,'format','Bỏ khoảng trắng/dấu gạch căn bảng, giữ nguyên các ô và nội dung.')
        before=lines[n-1]
        after=re.sub(r'\*\*([^*\n]+)\*\*(?=[\w!])',r'**\1** ',before)
        if after!=before:
            change(n,before,after,'format','Tách nhãn in đậm bị dính vào nội dung sau nhãn.')
        if re.match(r'^\*\*?HD\d', lines[n-1]):
            change(n, 'HD', 'HĐ', 'spelling', 'Nhãn hoạt động HĐ của sách.')

    for page, before, after in FORMULAS:
        hits = sum(change(n, before, after, 'pdf-confirmed', f'Đối chiếu trực quan PDF trang {page}, trang in {page-2}.')
                   for n in range(1,len(lines)+1) if page_by_line[n] == page)
        assert hits, (page, before)

    # Recover semantic labels lost as empty image syntax. Keep the statements
    # and their follow-up questions verbatim, even when the statements are false.
    for n, prefix in [(2476, '**Tranh luận.** '), (4915, '**Thử thách nhỏ.** '), (5111, '**Tranh luận.** ')]:
        change(n, '![]()', prefix, 'label-recovery', 'Nhãn phục hồi theo trang PDF tương ứng; không sửa lời nhân vật.')
    corrected = '\n'.join(lines) + '\n'
    assert len(corrected.splitlines()) == len(raw)
    (ROOT / 'full_book.corrected.md').write_text(corrected, encoding='utf-8', newline='\n')

    # Remove only the final standalone printed page number on each PDF page.
    excluded = set()
    for page in range(1,124):
        positions = [n for n in range(1,len(lines)+1) if page_by_line[n] == page
                     and lines[n-1].strip() and not lines[n-1].startswith('<!--')
                     and not PAGE.match(lines[n-1])]
        if positions and lines[positions[-1]-1].strip() == str(page-2):
            excluded.add(positions[-1])
    for n,text in enumerate(lines,1):
        if PAGE.match(text) or text.startswith('<!--'):
            excluded.add(n)

    out = ROOT / 'chunks'
    out.mkdir(exist_ok=True)
    digest = hashlib.sha256((ROOT/'full_book.corrected.md').read_bytes()).hexdigest()
    common = dict(
        demoOnly=True, subjectName='Toán', gradeLevel=9,
        bookName='SGK Toán 9, tập một — Kết nối tri thức với cuộc sống',
        sourceNote='Học liệu trích sách thật, đã hiệu đính các lỗi được ghi trong corrections.json. Chưa được phê duyệt; chưa đối chiếu toàn bộ từng dòng của 123 trang. demoOnly=true giữ trạng thái thử nghiệm của mẫu.',
        reviewStatus='NEEDS_FULL_SOURCE_REVIEW',
        pdfComparisonPages=PDF_COMPARISON_PAGES,
        pdfComparisonNote='Đã xem các phần nghi lỗi trên những trang này; không có nghĩa toàn bộ mỗi trang đã được soát hết.',
        sourceFiles=dict(markdown='../full_book.corrected.md', rawMarkdown='../full_book.md',
                         metadata='../run_info.json', pdf='../'+pdf.name),
        sourceMarkdownSha256=digest, sourcePdfSha256=run['sha256'],
        pageNumberConvention='pageNumber/pageEndNumber là trang PDF đếm từ 1; ocrPageId đếm từ 0; printedPageNumbers là số trang in, bằng trang PDF trừ 2 trong phần nội dung này.',
        sourceRangeConvention='startLine/endLine đếm từ 1, bao gồm hai đầu, trong full_book.corrected.md. Hiệu đính giữ nguyên số dòng nên có thể đối chiếu cùng dòng của full_book.md. Không phải tọa độ PDF.',
        chunkingNote='Chia theo bài, mục kiến thức, ví dụ và lời giải, luyện tập, vận dụng, câu bài tập. Không cắt theo trang/kí tự; ghép phần tiếp nối qua trang. Giữ Markdown, LaTeX, ảnh. chunkIndex duy nhất trong toàn sách, lessonChunkIndex đếm lại trong từng file. Ảnh là liên kết tương đối với thư mục chunks; ảnh chưa được embedding hay mô tả bổ sung.',
    )
    all_chunks=[]
    manifests=[]
    covered=set()

    def ranges(rows):
        # Each run is contiguous in the corrected source. Do not misrepresent
        # omitted footers/markers as part of the excerpt.
        result=[]
        for n in rows:
            p=page_by_line[n]
            if result and result[-1]['pageNumber']==p and result[-1]['endLine']==n-1:
                result[-1]['endLine']=n
            else:
                result.append(dict(ocrPageId=p-1,pageNumber=p,printedPageNumber=p-2,startLine=n,endLine=n))
        return result

    def text_for(rows):
        text='\n'.join(lines[n-1] for n in rows).strip()
        return IMAGE.sub(lambda m: m[0].replace('](', '](../',1),text)

    for start,end,key,title,chapter,lesson in UNITS:
        rows=[n for n in range(start,end) if n not in excluded]
        while rows and not lines[rows[0]-1].strip(): rows.pop(0)
        while rows and not lines[rows[-1]-1].strip(): rows.pop()
        assert rows, key
        assert not covered.intersection(rows), key
        covered.update(rows)
        segments=[]
        current=[]
        current_title='Mở đầu và mục tiêu bài học' if lesson else title
        current_kind='introduction' if lesson or 'mo-dau' in key else 'concept'
        section=None
        current_section=None

        def flush():
            nonlocal current
            if any(lines[n-1].strip() for n in current):
                segments.append(dict(rows=current,title=current_title,kind=current_kind,section=current_section))
            current=[]

        for n in rows:
            lab=label(lines[n-1])
            if lab:
                flush()
                current_title,current_kind=lab
                if current_kind=='concept' and re.match(r'^\d+\s',current_title): section=current_title
                current_section=section
            # BÀI TẬP headings attach to first numbered question, rather than
            # producing a content-free chunk of their own.
            if plain(lines[n-1])=='BÀI TẬP':
                flush()
                current_title='Bài tập'
                current_kind='exercise-section'
                section='Bài tập'
                current_section=section
            current.append(n)
        flush()
        # Attach a short lead-in (e.g. "BÀI TẬP" or a section title and icon)
        # to its following content, never detach a definition/proof by size.
        merged=[]
        for seg in segments:
            def heading_only(part):
                return not any(IMAGE.sub('',lines[n-1]).strip()
                               and not lines[n-1].startswith('#')
                               and not re.match(r'^\*\*\d+ ',lines[n-1])
                               for n in part['rows'])
            if merged and (heading_only(merged[-1]) or
                           (merged[-1]['kind']=='exercise-section' and len(text_for(merged[-1]['rows']))<110)):
                lead=merged.pop()
                seg['rows']=lead['rows']+seg['rows']
            # A short example and its immediate practice stay together, as in
            # the sample; long examples remain intact in their own chunk.
            if (merged and seg['kind']=='practice' and merged[-1]['kind']=='example'
                    and not (lesson==1 and seg['title']=='Luyện tập 2')
                    and len(text_for(seg['rows']))+len(text_for(merged[-1]['rows']))<2400):
                merged[-1]['rows']+=seg['rows']
                merged[-1]['title']+=' và '+seg['title']
            else: merged.append(seg)
        chunks=[]
        for local,seg in enumerate(merged):
            selected=seg['rows']
            while selected and not lines[selected[0]-1].strip(): selected.pop(0)
            while selected and not lines[selected[-1]-1].strip(): selected.pop()
            text=text_for(selected)
            ps=sorted({page_by_line[n] for n in selected if lines[n-1].strip()})
            refs=list(dict.fromkeys(m[1] for m in IMAGE.finditer(text)))
            headings=([f'Chương {chapter}. '+CHAPTERS[chapter]] if chapter else [])
            headings+=([f'Bài {lesson}',title] if lesson else [title])
            if seg['section'] and seg['section'] not in headings: headings.append(seg['section'])
            chunks.append(dict(
                chunkIndex=len(all_chunks)+len(chunks),lessonChunkIndex=local,
                pageNumber=ps[0],pageEndNumber=ps[-1],printedPageNumbers=[p-2 for p in ps],
                title=seg['title'],headingPath=headings,chunkText=text,
                sourceRanges=ranges(selected),imageRefs=refs,
                chapterNumber=chapter,lessonNumber=lesson,unitKey=key,contentType=seg['kind'],
                reviewStatus='NEEDS_FULL_SOURCE_REVIEW',
            ))
        for pos,c in enumerate(chunks):
            related=[]
            if pos and lesson and re.search(r'tình huống mở đầu',c['chunkText'],re.I):
                related.append(chunks[0]['chunkIndex'])
            if re.search(r'Thực hành (?:trên|ở trên)',c['chunkText'],re.I):
                previous=[x for x in chunks[:pos] if x['title'].startswith('Thực hành')]
                if previous: related.append(previous[-1]['chunkIndex'])
            c['contextChunkIndexes']=list(dict.fromkeys(related))
        all_chunks+=chunks
        payload=dict(common,title='Toán 9, tập một — '+title,
                     lessonNumber=lesson,lessonTitle=title,chapterNumber=chapter,chunks=chunks)
        dump(out/(key+'.chunks.json'),payload)
        manifests.append(dict(file=key+'.chunks.json',title=title,lessonNumber=lesson,
                              chapterNumber=chapter,chunkCount=len(chunks),
                              firstChunkIndex=chunks[0]['chunkIndex'],lastChunkIndex=chunks[-1]['chunkIndex']))

    # Every nonempty teaching-content line must have been retained, including
    # chapters' opening text and glossary. Exclusions are transparent.
    omissions=[]
    for n,text in enumerate(lines,1):
        if 7 <= (page_by_line[n] or 0) <= 121 and page_by_line[n]!=120:
            if text.strip() and n not in covered and n not in excluded:
                omissions.append(dict(line=n,pageNumber=page_by_line[n],text=text))
    assert not omissions, omissions[:10]
    aggregate=dict(common,title='Toán 9, tập một — Toàn bộ nội dung học tập',
                   lessonNumber=None,lessonTitle=None,chunks=all_chunks)
    dump(out/'book.chunks.json',aggregate)
    dump(ROOT/'corrections.json',dict(rawMarkdownSha256=RAW_SHA256,
         correctedMarkdownSha256=digest,changes=changes,
         note='pdf-confirmed: sửa theo ảnh PDF đã xem; spelling: chuẩn hoá cụm từ; label-recovery: phục hồi nhãn; format: chỉ cú pháp. Không phải chứng nhận toàn sách đã soát hết.'))

    # Independent checks on artifacts read back from disk.
    loaded=json.loads((out/'book.chunks.json').read_text(encoding='utf-8'))
    assert [c['chunkIndex'] for c in loaded['chunks']]==list(range(len(all_chunks)))
    assert {u['lessonNumber'] for u in manifests if u['lessonNumber']}==set(range(1,18))
    for c in loaded['chunks']:
        assert c['chunkText'].strip() and c['pageNumber']<=c['pageEndNumber']
        assert '![]()' not in c['chunkText']
        assert not re.search(r'^\{\d+\}-+',c['chunkText'],re.M)
        expected='\n'.join(lines[n-1] for r in c['sourceRanges']
                           for n in range(r['startLine'],r['endLine']+1)).strip()
        expected=IMAGE.sub(lambda m:m[0].replace('](','](../',1),expected)
        assert expected==c['chunkText'],c['chunkIndex']
        for ref in c['imageRefs']: assert (out/ref).is_file(),ref
        # Bracket/environment checks catch extraction damage, not mathematical validity.
        assert c['chunkText'].count(r'\begin{cases}')==c['chunkText'].count(r'\end{cases}'),c['chunkIndex']
    # Debates with intentional mistakes must keep the evaluation question.
    for phrase,question in [('Vì  $\\sqrt{(-3)^2} = -3$', 'cách làm của Vuông'),
                            ('Nói “hai đường tròn không cắt nhau”','Tròn đúng hay sai')]:
        matches=[c for c in all_chunks if phrase in c['chunkText']]
        assert len(matches)==1 and question in matches[0]['chunkText']
        assert matches[0]['contentType']=='discussion'
    sample=json.loads((ROOT.parent/'sach-mau/bai-01.chunks.json').read_text(encoding='utf-8'))
    required=set(sample['chunks'][0])
    assert all(required.issubset(c) for c in all_chunks)
    counts=Counter(c['contentType'] for c in all_chunks)
    report=dict(sourcePdfPages=123,sourcePageMarkers=123,unitFiles=len(manifests),
                lessonFiles=17,chunkCount=len(all_chunks),contentTypes=dict(counts),
                correctionEntries=len(changes),correctionOccurrences=sum(c['occurrences'] for c in changes),
                correctionsByKind=dict(Counter(c['kind'] for c in changes)),
                imageReferenceCount=sum(len(c['imageRefs']) for c in all_chunks),
                uniqueImages=len({r for c in all_chunks for r in c['imageRefs']}),
                minChunkCharacters=min(len(c['chunkText']) for c in all_chunks),
                maxChunkCharacters=max(len(c['chunkText']) for c in all_chunks),
                oversizedChunks=[c['chunkIndex'] for c in all_chunks if len(c['chunkText'])>6000],
                validation='PASS',
                checks=['PDF checksum','Raw OCR checksum','123 ordered page markers','17 lesson files',
                        'All teaching-content lines covered','Sample chunk fields preserved','Global consecutive chunkIndex',
                        'Source ranges reconstruct chunkText exactly','Image files exist','Balanced cases environments',
                        'Intentional-error discussions keep their follow-up question'],
                reviewStatus='NEEDS_FULL_SOURCE_REVIEW',
                pdfComparisonPages=PDF_COMPARISON_PAGES,
                excludedContent='Trang PDF 1–6 (bìa/lời nói đầu/mục lục), 120 (tra cứu từ ngữ theo số trang), 122–123 (xuất bản/bìa sau), chân trang và mốc phân trang Marker.',
                units=manifests)
    dump(ROOT/'validation-report.json',report)
    print(json.dumps({k:v for k,v in report.items() if k not in ['units','checks']},ensure_ascii=False,indent=2))


if __name__=='__main__':
    main()
