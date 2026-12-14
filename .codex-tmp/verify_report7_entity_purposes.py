from zipfile import ZipFile
from pathlib import Path
from lxml import etree
from docx import Document

old=Path(r'D:/9/DA/code/.codex-tmp/Report-7_before_entity_purposes.docx')
new=Path(r'D:/9/DA/code/Tài liệu/Report-7_Final Project Document_Entity Purposes.docx')
w='{http://schemas.openxmlformats.org/wordprocessingml/2006/main}'
def txt(e):return ''.join(x.text or '' for x in e.iter(w+'t'))
with ZipFile(old) as a,ZipFile(new) as b:
 assert b.testzip() is None
 assert a.namelist()==b.namelist()
 assert all(a.read(n)==b.read(n) for n in a.namelist() if n!='word/document.xml')
 A=etree.fromstring(a.read('word/document.xml'))
 B=etree.fromstring(b.read('word/document.xml'))
 ba=list(A.find(w+'body'));bb=list(B.find(w+'body'))
 def bounds(body):
  i=next(i for i,e in enumerate(body) if e.tag==w+'p' and txt(e).strip()=='1.3. Entity Relationship Diagram')
  j=next(i for i,e in enumerate(body[i+1:],i+1) if e.tag==w+'p' and txt(e).strip()=='1.4. User Requirements')
  return i,j
 ai,aj=bounds(ba);bi,bj=bounds(bb)
 assert [etree.tostring(e) for e in ba[:ai]]==[etree.tostring(e) for e in bb[:bi]]
 assert [etree.tostring(e) for e in ba[aj:]]==[etree.tostring(e) for e in bb[bj:]]
 assert len(list(A.iter(w+'drawing')))==len(list(B.iter(w+'drawing')))
 section=bb[bi:bj]
 table=next(e for e in section if e.tag==w+'tbl' and 'JHI_USER' in txt(e))
 rows=list(table.iter(w+'tr'))
 assert len(rows)==58
 names=[]
 for row in rows[1:]:
  cells=[c for c in row if c.tag==w+'tc']
  assert len(cells)==2 and txt(cells[1]).strip()
  names.append(txt(cells[0]).strip())
 assert len(set(names))==57
 assert not any('Job Posting' in txt(e) for e in section)
 assert not any('Provide the ERD using the Crow-Foot' in txt(e) for e in section)
 assert any(list(e.iter(w+'drawing')) for e in section)
Document(new)
print('VALID_DOCX',new)
print('ENTITY_ROWS',len(names),'TOTAL_ROWS',len(rows))
print('OUTSIDE_SECTION_UNCHANGED',True)
print('ALL_MEDIA_AND_OTHER_PARTS_UNCHANGED',True)
print('DRAWINGS',len(list(B.iter(w+'drawing'))))
