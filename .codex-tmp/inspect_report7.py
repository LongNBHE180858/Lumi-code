from pathlib import Path
from docx import Document
from docx.oxml.ns import qn

folder=Path(r'D:/9/DA/code/Tài liệu')
names=['Report-1_Project Introduction.docx','Report-2_Project Management Plan.docx','Report-3_Software Requirement Specification.docx','Report-4_Software Design Specification.docx','Report-7_Final Project Document.docx']
def txt(e): return ''.join(t.text or '' for t in e.iter(qn('w:t')))
for name in names:
    d=Document(folder/name)
    lines=[]
    for i,e in enumerate(d.element.body):
        if e.tag==qn('w:p'):
            s=txt(e).strip()
            if s:lines.append((i,s, e.find(qn('w:pPr')) is not None))
        elif e.tag==qn('w:tbl'):
            s=txt(e).strip()
            if s: lines.append((i,'[TABLE] '+s[:2000],False))
    out=Path(r'D:/9/DA/code/.codex-tmp')/(name.replace('.docx','.txt'))
    out.write_text('\n'.join(f'{i:05d}: {s}' for i,s,_ in lines),encoding='utf-8')
    print(name,'elements',len(list(d.element.body)),'lines',len(lines),'output',out)
