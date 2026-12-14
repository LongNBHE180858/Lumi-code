from collections import Counter
from docx import Document
from docx.oxml.ns import qn
d=Document(r'D:/9/DA/code/.codex-tmp/report3_cloud_current.docx')
def txt(e):return ''.join(t.text or '' for t in e.iter(qn('w:t')))
def pv(p,n,attr):
    pr=p.find(qn('w:pPr'))
    x=pr.find(qn(n)) if pr is not None else None
    v=x.get(qn('w:'+attr)) if x is not None else None
    return round(float(v)) if v is not None else None
in_ii=False;h='';tbl=[]
for e in d.element.body:
    if e.tag==qn('w:p'):
        s=txt(e).strip()
        if s=='II. Use Case Specifications':in_ii=True
        elif s=='III. Functional Requirements':in_ii=False
        if in_ii and s and len(s)<100 and s[0].isdigit():h=s
    elif in_ii and e.tag in (qn('w:tbl'),qn('w:sdt')):
        rows=list(e.iter(qn('w:tr')))
        if not any('Primary Actors' in txt(r) for r in rows[:2]):continue
        variants=Counter();samples={}
        for p in e.iter(qn('w:p')):
            s=txt(p).strip()
            pr=p.find(qn('w:pPr'))
            if not s or pr is None or pr.find(qn('w:numPr')) is None:continue
            key=(pv(p,'w:ind','left'),pv(p,'w:ind','hanging'),pv(p,'w:ind','firstLine'),pv(p,'w:spacing','line'))
            variants[key]+=1;samples.setdefault(key,s[:70])
        tbl.append((h,variants,samples))
print('template',tbl[0])
for h,vs,samps in tbl:
    odd=[(k,n,samps[k]) for k,n in vs.items() if (k[0] is not None and abs(k[0]-425)>30) or (k[1] is not None and abs(k[1]-283)>30) or (k[3] is not None and k[3]!=240)]
    if odd:print(h,odd)
