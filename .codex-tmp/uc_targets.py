from docx import Document
from docx.oxml.ns import qn
d=Document(r'D:/9/DA/code/.codex-tmp/report3_cloud_current.docx')
def txt(e):return ''.join(t.text or '' for t in e.iter(qn('w:t')))
target={'1.8 Edit Personal Profile','3.5 View AI Suggestions','4.1 Make Payment','6.2 Generate AI Practice','6.3 Lesson Practice','7.3 Generate AI Exam','9.3 Set Price & Submit','9.11 Summarize Teaching Content','10.4 Assign Learning Tasks','12.5 Review Instructor Application'}
all_text='\n'.join(txt(p) for p in d.element.body.iter(qn('w:p')))
h=''
for e in d.element.body:
 if e.tag==qn('w:p'):
  s=txt(e).strip()
  if s in target:h=s
 elif h and e.tag in (qn('w:tbl'),qn('w:sdt')) and 'Primary Actors' in txt(e)[:150]:
  print('\n',h)
  for tr in e.iter(qn('w:tr')):
   cs=[c for c in tr if c.tag==qn('w:tc')]
   if not cs:continue
   label=txt(cs[0]).strip()
   ps=[txt(p).strip() for p in cs[-1].iter(qn('w:p')) if txt(p).strip()]
   if label in ('Normal Flow','Alternative Flows','Preconditions','Postconditions'):
    print(label,'|',len(ps),'|',[(s[:100],all_text.count(s)) for s in ps[:3]])
  h=''
