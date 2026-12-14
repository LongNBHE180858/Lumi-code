from docx import Document
from docx.oxml.ns import qn
p=r'D:/9/DA/code/Tài liệu/Report-7_Final Project Document.docx'
d=Document(p)
def txt(e):return ''.join(x.text or '' for x in e.iter(qn('w:t')))
body=list(d.element.body)
for i,e in enumerate(body):
    if e.tag==qn('w:p') and 'Entity Purposes' in txt(e):
        start=i-10;end=i+10
        break
else:raise SystemExit('not found')
for i in range(start,end):
    e=body[i];s=txt(e).strip()
    if e.tag==qn('w:p'):
        ppr=e.find(qn('w:pPr'));ps=ppr.find(qn('w:pStyle')) if ppr is not None else None
        style=ps.get(qn('w:val')) if ps is not None else '-'
        print(i,'P',style,repr(s[:300]))
    elif e.tag==qn('w:tbl'):
        rows=list(e.iter(qn('w:tr')))
        print(i,'TABLE',len(rows))
        for j,r in enumerate(rows[:6]):
            cs=[c for c in r if c.tag==qn('w:tc')]
            print('  ',j,[txt(c)[:250] for c in cs])
    else:print(i,'OTHER',e.tag,repr(s[:200]))
