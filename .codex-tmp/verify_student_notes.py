from pathlib import Path
from zipfile import ZipFile
from docx import Document
from docx.oxml.ns import qn

src = Path(r'C:/Users/Long0/Downloads/Report-3_Software Requirement Specification.docx')
out = Path(r'D:/9/DA/code/.codex-tmp/report3_without_student_notes_feature.docx')

def inspect(path):
    d = Document(path)
    body = d.element.body
    full = '\n'.join(''.join(t.text or '' for t in p.iter(qn('w:t'))) for p in body.iter(qn('w:p')))
    with ZipFile(path) as z:
        assert z.testzip() is None
    return d, full

a, before = inspect(src)
b, after = inspect(out)
for token in ['DBR-28', 'GB-40', 'GB-41', 'MSG53', 'MSG54', 'MSG55', 'Student Notes', 'Notes Screen', 'video_timestamp', 'Private Student notes', 'private notes']:
    assert token not in after, token
assert '4.2.2 Discussion Screen' in after
assert '4.2.3 Course Review Screen' in after
assert '4.2.4 Course Review Screen' in before
assert len(a.tables) == 114 and len(b.tables) == 113
assert len(a.inline_shapes) == 82 and len(b.inline_shapes) == 81
assert 'Allows students to watch lessons, read files, ask questions, and download files.' in after
assert 'No Student data outside the authorized monitoring scope is displayed.' in after
assert 'Student personal data, including grades, is private and never used as public knowledge data.' in after
assert 'System checks the active link and consent scope before returning monitoring data.' in after
print('Source bytes:',src.stat().st_size,'Candidate bytes:',out.stat().st_size)
print('Tables:',len(a.tables),'->',len(b.tables),'Images:',len(a.inline_shapes),'->',len(b.inline_shapes))
print('ZIP and feature-reference checks passed')
