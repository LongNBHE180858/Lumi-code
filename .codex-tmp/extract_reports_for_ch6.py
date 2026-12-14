from pathlib import Path
from docx import Document
from docx.oxml.ns import qn
folder=Path(r'D:/9/DA/code/Tài liệu')
names=['Report-1_Project Introduction.docx','Report-2_Project Management Plan.docx','Report-3_Software Requirement Specification.docx','Report-4_Software Design Specification.docx','Report-5.0_Test Documentation.docx','Report-6_Software User Guides.docx','Report-7_Final Project Document.docx']
def text(e):return ''.join(t.text or '' for t in e.iter(qn('w:t'))).strip()
for name in names:
 d=Document(folder/name); out=[]
 for i,e in enumerate(d.element.body):
  if e.tag==qn('w:p'):
   s=text(e)
   if s:out.append(f'{i:04d} P {s}')
  elif e.tag==qn('w:tbl'):
   out.append(f'{i:04d} TABLE')
   for j,row in enumerate(e.iter(qn('w:tr'))):
    cells=[c for c in row if c.tag==qn('w:tc')]
    out.append(f'   {j:03d} | '+' | '.join(text(c).replace('\n',' / ') for c in cells))
  elif e.tag==qn('w:sdt'):
   out.append(f'{i:04d} SDT {text(e)[:350]}')
 dest=Path(r'D:/9/DA/code/.codex-tmp')/('ch6_'+name.replace('.docx','.txt'))
 dest.write_text('\n'.join(out),encoding='utf-8')
 print(name,'lines',len(out),'body',len(list(d.element.body)))
