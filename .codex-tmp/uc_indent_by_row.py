from collections import Counter
from docx import Document
from docx.oxml.ns import qn
d=Document(r'D:/9/DA/code/.codex-tmp/report3_cloud_current.docx')
def txt(e):return ''.join(t.text or '' for t in e.iter(qn('w:t')))
def indent(p):
 pr=p.find(qn('w:pPr')); x=pr.find(qn('w:ind')) if pr is not None else None
 if x is None:return None
 return tuple(round(float(x.get(qn('w:'+k)))) if x.get(qn('w:'+k)) is not None else None for k in ('left','hanging','firstLine'))
target={'1.8 Edit Personal Profile','3.5 View AI Suggestions','4.1 Make Payment','6.2 Generate AI Practice','6.3 Lesson Practice','7.3 Generate AI Exam','9.3 Set Price & Submit','9.11 Summarize Teaching Content','10.4 Assign Learning Tasks','12.5 Review Instructor Application'}
h=''
for e in d.element.body:
 if e.tag==qn('w:p'):
  s=txt(e).strip()
  if s in target:h=s
 elif h and e.tag in (qn('w:tbl'),qn('w:sdt')) and 'Primary Actors' in txt(e)[:150]:
  print('\n',h)
  for tr in e.iter(qn('w:tr')):
   cs=[c for c in tr if c.tag==qn('w:tc')]
   if cs and txt(cs[0]).strip() in ('Normal Flow','Alternative Flows','Preconditions','Postconditions'):
    ctr=Counter(indent(p) for p in cs[-1].iter(qn('w:p')) if txt(p).strip() and p.find(qn('w:pPr')) is not None and p.find(qn('w:pPr')).find(qn('w:numPr')) is not None)
    print(txt(cs[0]).strip(),ctr)
  h=''
