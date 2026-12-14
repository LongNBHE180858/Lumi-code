from docx import Document
from pathlib import Path
d=Document(Path(r'D:\9\DA\code\Tài liệu\Report-7_Final Project Document.docx'))
for i,t in enumerate(d.tables):
    if 24<=i<=38:
        c=t.rows[0].cells[0]; b=t.rows[1].cells[0] if len(t.rows)>1 else c
        print('TABLE',i,'rows',len(t.rows),'headers',[x.text[:25] for x in t.rows[0].cells], 'widths',[round(x.width.inches,2) if x.width else None for x in t.rows[0].cells], 'font-size',c.paragraphs[0].runs[0].font.size.pt if c.paragraphs[0].runs and c.paragraphs[0].runs[0].font.size else None,b.paragraphs[0].runs[0].font.size.pt if b.paragraphs[0].runs and b.paragraphs[0].runs[0].font.size else None)
for i,p in enumerate(d.paragraphs):
    if p.text in ('1. Test & Quality Summary','The tables below summarize final test results and defect statistics across Reports 5.1–5.5 (1,593 recorded test items: 1,522 Passed = 95.54%, 67 Failed/Blocked, 4 Pending/N/A; 43 supplementary SecurityTest checks in Report 5.2 and 1,751 automated unit tests in Report 5.1 are tracked separately).','1. Business/Organizational Evaluation'):
        print('PARA',i,p.text[:120],p.style.name,'ppr',p._p.pPr is not None,'runs',[(r.text[:20],r.font.size.pt if r.font.size else None,r.italic,r.bold) for r in p.runs])
