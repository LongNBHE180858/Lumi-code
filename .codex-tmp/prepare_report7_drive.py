from copy import deepcopy
from pathlib import Path
from docx import Document
from docx.oxml.ns import qn
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.shared import Inches

source=Path(r'D:\9\DA\code\Tài liệu\Report-7_Final Project Document.docx')
output=Path(r'D:\9\DA\code\.codex-tmp\Report-7_chapter6_drive_revision.docx')
d=Document(source)

body_sample=next(p for p in d.paragraphs if p.text.startswith('The tables below summarize final test results'))
chapter=False
count=0
for p in d.paragraphs:
    if p.text=='Chapter 6 - Conclusion and Future Work':chapter=True
    elif chapter and p.style.name=='normal' and p.text.strip():
        old=p._p.pPr
        if old is not None:p._p.remove(old)
        if body_sample._p.pPr is not None:p._p.insert(0,deepcopy(body_sample._p.pPr))
        for run in p.runs:
            old=run._r.rPr
            if old is not None:run._r.remove(old)
            if body_sample.runs[0]._r.rPr is not None:run._r.insert(0,deepcopy(body_sample.runs[0]._r.rPr))
        count+=1

sample=d.tables[30]
assert [c.text for c in sample.rows[0].cells]==['Item','Location / Format','Notes']
expected=[['Process concern','As-is evidence (Chapter 1, Section 3.1)','With LUMI / evaluation status'],['Project objective (Chapter 2)','Assessment','Evidence and qualification'],['Priority','Action','Result to verify']]
widths=((1.65,1.90,2.75),(2.00,1.05,3.25),(0.60,3.00,2.70))
for t,heads,ww in zip(d.tables[-3:],expected,widths):
    assert [c.text for c in t.rows[0].cells]==heads
    old=t._tbl.tblPr
    t._tbl.remove(old)
    t._tbl.insert(0,deepcopy(sample._tbl.tblPr))
    t.alignment=WD_TABLE_ALIGNMENT.LEFT
    for ri,row in enumerate(t.rows):
        modelrow=sample.rows[0 if ri==0 else 1]
        for ci,cell in enumerate(row.cells):
            model=modelrow.cells[ci]
            old=cell._tc.tcPr
            if old is not None:cell._tc.remove(old)
            cell._tc.insert(0,deepcopy(model._tc.tcPr))
            p=cell.paragraphs[0]
            mp=model.paragraphs[0]
            old=p._p.pPr
            if old is not None:p._p.remove(old)
            if mp._p.pPr is not None:p._p.insert(0,deepcopy(mp._p.pPr))
            for r in p.runs:
                old=r._r.rPr
                if old is not None:r._r.remove(old)
                if mp.runs[0]._r.rPr is not None:r._r.insert(0,deepcopy(mp.runs[0]._r.rPr))
    for ci,w in enumerate(ww):
        t.columns[ci].width=Inches(w)
        for row in t.rows:row.cells[ci].width=Inches(w)
    print('table',len(t.rows),'rows, align',t.alignment,'width',sum(ww))

d.save(output)
print('output',output,'body paragraphs normalized',count)
