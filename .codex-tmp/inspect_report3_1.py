from pathlib import Path
import re
from docx import Document
from docx.oxml.ns import qn

path=Path(r'D:/9/DA/code/.codex-tmp/report3_1_inspect.docx')
d=Document(path)
body=d.element.body
def txt(e): return ''.join(t.text or '' for t in e.iter(qn('w:t')))
heading=''
patterns=re.compile(r'(?i)student.?notes|private.?notes|personal.?notes|note.?screen|take.?notes|video_timestamp|DBR-28|GB-40|GB-41|MSG5[3-5]|ghi chú|learning notes|manage own notes')
for i, el in enumerate(body):
    if el.tag==qn('w:p'):
        s=txt(el).strip()
        if re.match(r'^(?:[IVX]+\.|\d+(?:\.\d+){0,4}\s)\S*',s) and len(s)<140:
            heading=s
        if patterns.search(s): print(f'P {i} [{heading}] {s[:500]}')
    elif el.tag==qn('w:tbl'):
        for j,tr in enumerate(el.iter(qn('w:tr'))):
            cells=[txt(tc).strip() for tc in tr if tc.tag==qn('w:tc')]
            if patterns.search(' '.join(cells)):
                print(f'T {i}.{j} [{heading}] {cells!r}'[:1200])
print('Tables',len(d.tables),'Images',len(d.inline_shapes))
els=list(body)
for i,e in enumerate(els):
    if e.tag==qn('w:p') and '4.2.3 Discussion Screen' in txt(e):
        print('AROUND DISCUSSION')
        for j in range(i-15,i+15):
            if 0<=j<len(els): print(j,els[j].tag.split('}')[-1],txt(els[j])[:160])
print('ALL NOTE OCCURRENCES')
for i,e in enumerate(els):
    if re.search(r'(?i)\bnotes?\b|ghi chú',txt(e)):
        print(i,e.tag.split('}')[-1],txt(e).replace('\n',' ')[:300])
        if e.tag in (qn('w:tbl'),):
            for j,tr in enumerate(e.iter(qn('w:tr'))):
                if re.search(r'(?i)\bnotes?\b|ghi chú',txt(tr)):
                    print('  ROW',j,[txt(tc).strip() for tc in tr if tc.tag==qn('w:tc')])
        if e.tag==qn('w:sdt'):
            for j,tr in enumerate(e.iter(qn('w:tr'))):
                if re.search(r'(?i)\bnotes?\b|ghi chú',txt(tr)):
                    print('  SDT ROW',j,[txt(tc).strip() for tc in tr if tc.tag==qn('w:tc')])
