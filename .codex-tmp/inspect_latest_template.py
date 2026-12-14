from docx import Document
from docx.oxml.ns import qn
d=Document(r'D:/9/DA/code/.codex-tmp/report3_cloud_latest.docx')
def tx(e):return ''.join(t.text or '' for t in e.iter(qn('w:t')))
on=False
for e in d.element.body:
 if e.tag==qn('w:p') and tx(e).strip()=='1.1 Register Student Account':on=True
 elif on and e.tag==qn('w:p') and tx(e).strip()=='1.2 Register Parent Account':break
 elif on and e.tag in (qn('w:tbl'),qn('w:sdt')):
  for r in e.iter(qn('w:tr')):
   cs=[x for x in r if x.tag==qn('w:tc')]
   if not cs:continue
   print('ROW',tx(cs[0]).strip()[:35])
   for p in cs[-1].iter(qn('w:p')):
    s=tx(p).strip()
    if not s:continue
    pr=p.find(qn('w:pPr'))
    print(' ',s[:55],'NUM',pr is not None and pr.find(qn('w:numPr')) is not None,'IND',dict(pr.find(qn('w:ind')).attrib) if pr is not None and pr.find(qn('w:ind')) is not None else None,'SPACE',dict(pr.find(qn('w:spacing')).attrib) if pr is not None and pr.find(qn('w:spacing')) is not None else None)
   print()
