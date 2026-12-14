from collections import defaultdict
from copy import deepcopy
from pathlib import Path
from zipfile import ZipFile
from lxml import etree

SOURCE = Path(r'D:/9/DA/code/.codex-tmp/report3_cloud_latest.docx')
OUTPUT = Path(r'D:/9/DA/code/.codex-tmp/Report-3_Section-II_Table-Formatting.docx')
W = 'http://schemas.openxmlformats.org/wordprocessingml/2006/main'
Q = lambda name: f'{{{W}}}{name}'

with ZipFile(SOURCE) as zin:
    original_xml = zin.read('word/document.xml')
root = etree.fromstring(original_xml)
body = root.find(Q('body'))
before = deepcopy(root)

def text(element):
    return ''.join(t.text or '' for t in element.iter(Q('t')))

def integer_attr(element, name):
    if element is None: return None
    value = element.get(Q(name))
    return round(float(value)) if value is not None else None

in_ii = False
heading = ''
changes = defaultdict(lambda: defaultdict(int))
changed_paragraph_ids = set()
tables_found = 0

for element in body:
    if element.tag == Q('p'):
        title = text(element).strip()
        if title == 'II. Use Case Specifications': in_ii = True
        elif title == 'III. Functional Requirements': in_ii = False
        if in_ii and title and len(title) < 100 and title[0].isdigit(): heading = title
        continue
    if not in_ii or element.tag not in (Q('tbl'), Q('sdt')): continue
    rows = list(element.iter(Q('tr')))
    if not any('Primary Actors' in text(row) for row in rows[:2]): continue
    tables_found += 1
    for paragraph in element.iter(Q('p')):
        if not text(paragraph).strip(): continue
        ppr = paragraph.find(Q('pPr'))
        if ppr is None: continue
        numpr = ppr.find(Q('numPr'))
        indent = ppr.find(Q('ind'))
        spacing = ppr.find(Q('spacing'))
        changed = False
        if numpr is not None and indent is not None:
            left = integer_attr(indent, 'left')
            hanging = integer_attr(indent, 'hanging')
            if left is not None and left <= 600:
                if abs(left - 425) > 1 or (hanging is not None and abs(hanging - 283) > 1):
                    indent.set(Q('left'), '425.19685039370086')
                    indent.set(Q('hanging'), '283.46456692913375')
                    changes[heading]['indent'] += 1
                    changed = True
        if spacing is not None:
            bef = integer_attr(spacing, 'before')
            aft = integer_attr(spacing, 'after')
            line = integer_attr(spacing, 'line')
            if bef not in (None, 0) or aft not in (None, 0) or line not in (None, 240):
                if bef is not None: spacing.set(Q('before'), '0')
                if aft is not None: spacing.set(Q('after'), '0')
                if line is not None: spacing.set(Q('line'), '240')
                spacing.set(Q('lineRule'), 'auto')
                changes[heading]['spacing'] += 1
                changed = True
        if changed: changed_paragraph_ids.add(id(paragraph))

new_xml = etree.tostring(root, encoding='UTF-8', xml_declaration=True, standalone=True)
with ZipFile(SOURCE) as zin, ZipFile(OUTPUT, 'w') as zout:
    for item in zin.infolist():
        zout.writestr(item, new_xml if item.filename == 'word/document.xml' else zin.read(item.filename))

assert [t.text for t in before.iter(Q('t'))] == [t.text for t in root.iter(Q('t'))]
for name in ('tbl', 'tr', 'tc', 'p', 'drawing', 'pict', 'numPr', 'sectPr'):
    assert len(list(before.iter(Q(name)))) == len(list(root.iter(Q(name)))), name
with ZipFile(OUTPUT) as z:
    assert z.testzip() is None
    with ZipFile(SOURCE) as original:
        for member in original.namelist():
            if member != 'word/document.xml': assert z.read(member) == original.read(member), member

print(f'TABLES_FOUND={tables_found} CHANGED_TABLES={len(changes)} CHANGED_PARAGRAPHS={len(changed_paragraph_ids)}')
for title, count in changes.items():
    print(f'{title} | indent={count["indent"]} spacing={count["spacing"]}')
print(f'OUTPUT={OUTPUT} BYTES={OUTPUT.stat().st_size}')
