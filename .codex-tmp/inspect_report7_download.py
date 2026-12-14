from docx import Document
from docx.oxml.ns import qn
from pathlib import Path

paths = [
    Path(r'C:\Users\Long0\Downloads\Report-7_Final Project Document.docx'),
    Path(r'D:\9\DA\code\Tài liệu\Report-7_Final Project Document.docx'),
]
for path in paths:
    doc = Document(path)
    print('\nFILE:', path, 'bytes=', path.stat().st_size)
    found = False
    for el in doc.element.body.iterchildren():
        if el.tag not in (qn('w:p'), qn('w:tbl')):
            continue
        text = ''.join(node.text or '' for node in el.iter(qn('w:t'))).strip()
        if el.tag == qn('w:p') and text == 'Chapter 6 - Conclusion and Future Work':
            found = True
        if found:
            print(('P' if el.tag == qn('w:p') else 'TABLE'), text[:4000])
