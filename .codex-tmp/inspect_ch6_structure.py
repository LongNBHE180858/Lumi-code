from docx import Document
from docx.oxml.ns import qn
d=Document(r'D:/9/DA/code/Tài liệu/Report-7_Final Project Document.docx')
def txt(e):return ''.join(t.text or '' for t in e.iter(qn('w:t')))
for i,e in enumerate(d.element.body):
    if i<390:continue
    if e.tag==qn('w:p'):
        ppr=e.find(qn('w:pPr'))
        st=ppr.find(qn('w:pStyle')) if ppr is not None else None
        style=st.get(qn('w:val')) if st is not None else '-'
        print(i,'P',style,repr(txt(e)[:130]))
    elif e.tag==qn('w:tbl'):
        rows=list(e.iter(qn('w:tr')))
        cols=[len([c for c in r if c.tag==qn('w:tc')]) for r in rows]
        print(i,'T',len(rows),cols[:8],repr(txt(e)[:100]))
    else:print(i,'OTHER',e.tag)
