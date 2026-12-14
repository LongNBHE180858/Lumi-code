import re
from pathlib import Path
from docx import Document
from docx.oxml.ns import qn
src=Path(r'C:/Users/Long0/Downloads/Report-3_Software Requirement Specification.docx')
out=Path(r'D:/9/DA/code/.codex-tmp/report3_without_student_notes_feature.docx')
d=Document(src)
def text(e): return ''.join(t.text or '' for t in e.iter(qn('w:t')))
def cells(tr): return [text(tc).strip() for tc in tr if tc.tag==qn('w:tc')]
def row(key):
    found=[tr for tr in d.element.body.iter(qn('w:tr')) if key in cells(tr)]
    assert len(found)==1,(key,len(found))
    return found[0]
def replace(e,old,new):
    found=[t for t in e.iter(qn('w:t')) if (t.text or '').strip()==old]
    assert len(found)==1,(old,len(found),text(e)[:150])
    v=found[0].text
    found[0].text=v[:len(v)-len(v.lstrip())]+new+v[len(v.rstrip()):]
def drop(tr): tr.getparent().remove(tr)
for key in ['DBR-28','GB-40','GB-41','MSG53','MSG54','MSG55']: drop(row(key))
r=[tr for tr in d.element.body.iter(qn('w:tr')) if cells(tr)[:2]==['Notes','Manage own notes']]
assert len(r)==1
drop(r[0])
replace(row('GB-64'),'Student personal data (like notes, grades) is private and never used as public knowledge data.','Student personal data, including grades, is private and never used as public knowledge data.')
r=row('GB-129')
for old,new in [
 ('Parents can view Progress Report, Grade Book, Learning Streak, and Violation Alerts; private notes are hidden.','Parents can view Progress Report, Grade Book, Learning Streak, and Violation Alerts only when the Parent–Student link and applicable consent are valid.'),
 ('Protect personal privacy of student notes.','Protect the Student’s learning and assessment data from unauthorized access.'),
 ('System hides private notes when parent views student data.','System checks the active link and consent scope before returning monitoring data.')]: replace(r,old,new)
changed=[]
for tr in row('MSG56').getparent():
    if tr.tag!=qn('w:tr'): continue
    c=cells(tr)
    if len(c)>1 and re.fullmatch(r'MSG\d+',c[1]) and c[0].isdigit() and int(c[0])>=51:
        tc=next(tc for tc in tr if tc.tag==qn('w:tc'))
        replace(tc,c[0],str(int(c[0])-3))
        changed.append(c[0])
assert changed[0]=='51'
start=next(p._p for p in d.paragraphs if p.text.strip()=='4.2.2 Notes Screen')
end=next(p._p for p in d.paragraphs if p.text.strip()=='4.2.3 Discussion Screen')
blocks=[];x=start
while x is not end:
    assert x is not None
    blocks.append(x);x=x.getnext()
assert sum(b.tag==qn('w:tbl') for b in blocks)==1
assert sum(len(list(b.iter(qn('w:drawing')))) for b in blocks)==1
for b in blocks:b.getparent().remove(b)
for old,new in [('4.2.3 Discussion Screen','4.2.2 Discussion Screen'),('4.2.4 Course Review Screen','4.2.3 Course Review Screen')]:
    p=next(p for p in d.paragraphs if p.text.strip()==old)
    replace(p._p,old,new)
for old,new in [
 ('Allows students to watch lessons, read files, take notes, ask questions, download files.','Allows students to watch lessons, read files, ask questions, and download files.'),
 ('Private Student notes are not displayed.','No Student data outside the authorized monitoring scope is displayed.')]:
    found=[p for p in d.element.body.iter(qn('w:p')) if text(p).strip()==old]
    assert len(found)==1,(old,len(found))
    replace(found[0],old,new)
d.save(out)
print(out,'screen blocks',len(blocks),'message ordinals',len(changed))
