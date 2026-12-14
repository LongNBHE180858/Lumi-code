from collections import Counter
from docx import Document
from docx.oxml.ns import qn
d=Document(r'D:/9/DA/code/.codex-tmp/report3_cloud_current.docx')
def txt(e):return ''.join(t.text or '' for t in e.iter(qn('w:t')))
def line(p):
 pr=p.find(qn('w:pPr'))
 x=pr.find(qn('w:spacing')) if pr is not None else None
 return x.get(qn('w:line')) if x is not None else None
h=''
for e in d.element.body:
 if e.tag==qn('w:p'):
  s=txt(e).strip()
  if s in ('4.1 Make Payment','4.2 View Purchase'):h=s
 elif h and e.tag in (qn('w:tbl'),qn('w:sdt')) and 'Primary Actors' in txt(e)[:150]:
  print('\n',h)
  for tr in e.iter(qn('w:tr')):
   cs=[tc for tc in tr if tc.tag==qn('w:tc')]
   if cs:
    label=txt(cs[0]).strip()
    print(label,Counter(line(p) for p in cs[-1].iter(qn('w:p')) if txt(p).strip()))
  h=''
