from collections import Counter
from docx import Document
from docx.oxml.ns import qn

PATH = r'D:/9/DA/code/.codex-tmp/report3_cloud_latest.docx'
d = Document(PATH)
def txt(e): return ''.join(t.text or '' for t in e.iter(qn('w:t')))
def val(p, node, attr):
    pr = p.find(qn('w:pPr'))
    x = pr.find(qn('w:'+node)) if pr is not None else None
    v = x.get(qn('w:'+attr)) if x is not None else None
    return round(float(v)) if v is not None else None
in_ii=False; heading=''; tables=[]
for e in d.element.body:
    if e.tag==qn('w:p'):
        s=txt(e).strip()
        if s=='II. Use Case Specifications': in_ii=True
        elif s=='III. Functional Requirements': in_ii=False
        if in_ii and s and len(s)<100 and s[0].isdigit(): heading=s
    elif in_ii and e.tag in (qn('w:tbl'),qn('w:sdt')):
        rows=list(e.iter(qn('w:tr')))
        if not any('Primary Actors' in txt(r) for r in rows[:2]): continue
        anomalies=Counter(); examples={}
        for p in e.iter(qn('w:p')):
            s=txt(p).strip()
            if not s: continue
            pr=p.find(qn('w:pPr'))
            isnum=pr is not None and pr.find(qn('w:numPr')) is not None
            left=val(p,'ind','left'); hang=val(p,'ind','hanging')
            before=val(p,'spacing','before'); after=val(p,'spacing','after'); line=val(p,'spacing','line')
            if isnum and (left is None or left<=600) and ((left is not None and abs(left-425)>5) or (hang is not None and abs(hang-283)>5)):
                k=('list_indent',left,hang);anomalies[k]+=1;examples.setdefault(k,s[:35])
            if before not in (None,0) or after not in (None,0) or line not in (None,240):
                k=('spacing',before,after,line);anomalies[k]+=1;examples.setdefault(k,s[:35])
        tables.append((heading,anomalies,examples))
print('USE_CASE_TABLES',len(tables))
for h,an,ex in tables:
    if an: print(h, '; '.join(f'{k}:{n} [{ex[k]}]' for k,n in an.items()))
