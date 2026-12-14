from collections import Counter
from statistics import median
from docx import Document
from docx.oxml.ns import qn
from docx.text.paragraph import Paragraph

d=Document(r'D:/9/DA/code/.codex-tmp/report3_cloud_current.docx')
def txt(e): return ''.join(t.text or '' for t in e.iter(qn('w:t')))
def num(e, attr):
    ppr=e.find(qn('w:pPr'))
    if ppr is None:return None
    x=ppr.find(qn('w:ind'))
    if x is None:return None
    v=x.get(qn('w:'+attr))
    return round(float(v)) if v is not None else None
def sp(e, attr):
    ppr=e.find(qn('w:pPr'))
    if ppr is None:return None
    x=ppr.find(qn('w:spacing'))
    if x is None:return None
    v=x.get(qn('w:'+attr))
    return round(float(v)) if v is not None else None
in_ii=False; heading=''; data=[]
for e in d.element.body:
    if e.tag==qn('w:p'):
        s=txt(e).strip()
        if s=='II. Use Case Specifications':in_ii=True
        elif s=='III. Functional Requirements':in_ii=False
        if in_ii and s and len(s)<100 and s[0].isdigit():heading=s
    elif in_ii and e.tag in (qn('w:tbl'),qn('w:sdt')):
        if not any('Primary Actors' in txt(tr) for tr in list(e.iter(qn('w:tr')))[:2]):continue
        paras=[]
        for p in e.iter(qn('w:p')):
            s=txt(p).strip()
            if not s:continue
            row=next((a for a in p.iterancestors(qn('w:tr'))),None)
            label=txt(next((tc for tc in row if tc.tag==qn('w:tc')),row)).strip() if row is not None else ''
            paras.append((label,s,num(p,'left'),num(p,'firstLine'),num(p,'hanging'),sp(p,'before'),sp(p,'after'),sp(p,'line')))
        data.append((heading,paras))

print('count',len(data))
for h,paras in data:
    odd=[]
    for label,s,left,first,hanging,before,after,line in paras:
        if label in ('Normal Flow','Alternative Flows'):
            if left is not None and left>900:odd.append(('large-indent',s[:48],left,first,hanging))
            if before not in (None,0) or after not in (None,0):odd.append(('spacing',s[:48],before,after))
            if line not in (None,240):odd.append(('line',s[:48],line))
    if odd:print(h,'ODD',len(odd),odd[:6])
print('all indent counts',Counter((l,lf,lh) for _,ps in data for label,s,l,lf,lh,b,a,line in ps if label in ('Normal Flow','Alternative Flows')).most_common(20))
