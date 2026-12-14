from collections import Counter, defaultdict
from docx import Document
from docx.oxml.ns import qn

d=Document(r'D:/9/DA/code/.codex-tmp/report3_cloud_current.docx')
body=d.element.body
def txt(e): return ''.join(t.text or '' for t in e.iter(qn('w:t')))
def val(e,name):
    x=e.find(qn(name)) if e is not None else None
    return dict(x.attrib) if x is not None else None
def fmt(p):
    pr=p.find(qn('w:pPr'))
    return (str(val(pr,'w:ind')),str(val(pr,'w:spacing')),str(val(pr,'w:numPr')),str(val(pr,'w:jc')))

in_ii=False; heading=''; tables=[]
for e in body:
    if e.tag==qn('w:p'):
        s=txt(e).strip()
        if s=='II. Use Case Specifications': in_ii=True
        if s=='III. Functional Requirements': in_ii=False
        if in_ii and s and len(s)<100 and (s[0].isdigit() or s.startswith('Z1.')): heading=s
    elif in_ii and e.tag in (qn('w:tbl'),qn('w:sdt')):
        rows=list(e.iter(qn('w:tr')))
        if not rows: continue
        samples=[]
        for r in rows:
            cells=[txt(tc).strip() for tc in r if tc.tag==qn('w:tc')]
            if cells: samples.append(cells)
        if not samples or not any('Primary Actors' in ' '.join(x) for x in samples[:3]):continue
        ps=[p for p in e.iter(qn('w:p'))]
        byrole=defaultdict(Counter)
        for p in ps:
            s=txt(p).strip()
            if not s:continue
            role='numbered' if s[:2].rstrip('.').isdigit() else 'text'
            byrole[role][fmt(p)]+=1
        tables.append((heading,len(rows),byrole,samples[:3]))

print('UC tables:',len(tables))
for h,n,roles,samp in tables:
    print('\n',h,'rows',n)
    for role,c in roles.items():
        print(' ',role,[(k,v) for k,v in c.most_common(3)])
    print(' sample',samp[:2])
