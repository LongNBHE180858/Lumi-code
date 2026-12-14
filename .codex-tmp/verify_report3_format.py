from copy import deepcopy
from zipfile import ZipFile
from lxml import etree
from pathlib import Path

source=Path(r'D:/9/DA/code/.codex-tmp/report3_cloud_latest.docx')
output=Path(r'D:/9/DA/code/.codex-tmp/Report-3_Section-II_Table-Formatting.docx')
w='{http://schemas.openxmlformats.org/wordprocessingml/2006/main}'
with ZipFile(source) as a, ZipFile(output) as b:
    x=etree.fromstring(a.read('word/document.xml'))
    y=etree.fromstring(b.read('word/document.xml'))
    assert a.namelist()==b.namelist()
    assert b.testzip() is None
    assert all(a.read(n)==b.read(n) for n in a.namelist() if n!='word/document.xml')
px=list(x.iter(w+'p')); py=list(y.iter(w+'p'))
assert len(px)==len(py)
changed=[]
for i,(p,q) in enumerate(zip(px,py)):
    if etree.tostring(p)!=etree.tostring(q):
        changed.append(i)
        pp=deepcopy(p);qq=deepcopy(q)
        for item in (pp,qq):
            pr=item.find(w+'pPr')
            if pr is not None:
                for name in ('ind','spacing'):
                    node=pr.find(w+name)
                    if node is not None:pr.remove(node)
        assert etree.tostring(pp)==etree.tostring(qq),f'Other change in paragraph {i}'
for root in (x,y):
    for pr in root.iter(w+'pPr'):
        for name in ('ind','spacing'):
            node=pr.find(w+name)
            if node is not None:pr.remove(node)
assert etree.tostring(x)==etree.tostring(y),'Non-format change in document XML'
print('CHANGED_PARAGRAPHS',len(changed))
print('ONLY_INDENT_AND_SPACING_CHANGED',True)
print('ALL_OTHER_DOCX_PARTS_IDENTICAL',True)
print('DOCX_ZIP_VALID',True)
