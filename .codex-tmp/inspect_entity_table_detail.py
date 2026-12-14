from docx import Document
from docx.oxml.ns import qn
d=Document(r'D:/9/DA/code/Tài liệu/Report-7_Final Project Document.docx')
t=d.tables[[i for i,e in enumerate(d.element.body) if e.tag==qn('w:tbl') and any('Job Posting' in (x.text or '') for x in e.iter(qn('w:t')))][0] if False else 0]
for i,e in enumerate(d.element.body):
 if e.tag==qn('w:tbl') and any((x.text or '')=='Job Posting' for x in e.iter(qn('w:t'))):t=e;break
else:raise SystemExit('not found')
for i,row in enumerate(t.iter(qn('w:tr'))):
 print('ROW',i)
 for c in [x for x in row if x.tag==qn('w:tc')]:
  print(' CELL',[x.text for x in c.iter(qn('w:t'))], 'PARAS',len(list(c.iter(qn('w:p')))), 'RUNS',len(list(c.iter(qn('w:r')))))
  print(' XML',str(c.xml)[:800])
