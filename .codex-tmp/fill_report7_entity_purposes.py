from copy import deepcopy
from pathlib import Path
from shutil import copy2
from tempfile import NamedTemporaryFile
from zipfile import ZipFile
from lxml import etree

SOURCE = Path(r'D:/9/DA/code/Tài liệu/Report-7_Final Project Document.docx')
BACKUP = Path(r'D:/9/DA/code/.codex-tmp/Report-7_before_entity_purposes.docx')
W = 'http://schemas.openxmlformats.org/wordprocessingml/2006/main'
Q = lambda n: '{' + W + '}' + n

PURPOSES = [
 ('JHI_USER', 'Stores login identities and account status for platform users across all roles.'),
 ('COURSE_ENROLLMENTS', 'Records a student’s access to a course and the enrollment period and progress.'),
 ('LESSON_PROGRESS', 'Tracks a student’s completion and learning activity for individual lessons.'),
 ('COURSE_REVIEWS', 'Stores student ratings and written feedback for courses.'),
 ('SYSTEM_PLANS', 'Defines Premium plan prices, duration, target role, limits, and available features.'),
 ('COURSES', 'Stores course details, author, subject, grade, price, and publication status.'),
 ('WISHLISTS', 'Records courses saved by students for later consideration.'),
 ('USER_PROFILES', 'Stores additional personal, school, grade, and instructor profile information.'),
 ('AUTH_SESSIONS', 'Tracks authenticated sessions, refresh-token state, expiry, and revocation.'),
 ('PARENT_STUDENT_LINKS', 'Records parent–student links, guardian verification, and separate monitoring consent.'),
 ('CONTENT_REPORTS', 'Stores reports of inappropriate or incorrect learning content for review.'),
 ('PAYOUT_REQUESTS', 'Records instructor withdrawal requests and the administrator’s processing result.'),
 ('AI_CONVERSATIONS', 'Groups a user’s AI tutoring exchanges into conversations.'),
 ('AUDIT_LOGS', 'Records significant user and administrator actions for accountability.'),
 ('CHAPTERS', 'Organizes a course into ordered chapters.'),
 ('CLASS_MEMBERS', 'Records student applications, membership decisions, and participation in classes.'),
 ('QUESTIONS', 'Stores questions used in practice activities and assessments.'),
 ('QUESTION_OPTIONS', 'Stores the selectable answer options for questions.'),
 ('EXAMS', 'Defines examinations, their class or course context, and assessment settings.'),
 ('EXAM_QUESTIONS', 'Associates questions with exams and preserves their order and scoring.'),
 ('EXAM_ATTEMPTS', 'Records each student’s examination attempt, timing, status, and result.'),
 ('EXAM_ANSWERS', 'Stores answers submitted for questions within an exam attempt.'),
 ('PROCTOR_EVENTS', 'Records browser or exam-rule violations observed during an attempt.'),
 ('CLASSES', 'Stores instructor-led class details, enrollment rules, and learning activities.'),
 ('LESSONS', 'Organizes ordered learning units within course chapters.'),
 ('DISCUSSIONS', 'Stores discussion topics for course or class communication.'),
 ('STUDENT_KNOWLEDGE_PROGRESS', 'Tracks each student’s mastery and supporting evidence for knowledge nodes.'),
 ('SUBJECTS', 'Defines the academic subjects used to classify learning content.'),
 ('GRADES', 'Defines school grade levels used to classify courses and content.'),
 ('KNOWLEDGE_NODES', 'Represents curriculum concepts and skills in the knowledge graph.'),
 ('KNOWLEDGE_EDGES', 'Represents directed relationships, including prerequisites, between knowledge nodes.'),
 ('ORDERS', 'Records course or Premium purchases, price snapshots, payment status, and entitlements.'),
 ('REFUNDS', 'Records refund requests, decisions, amounts, and related order and payment details.'),
 ('PAYMENTS', 'Records payment-provider transactions and their reconciliation with orders.'),
 ('TEACHER_VERIFICATIONS', 'Stores instructor identity, tax, and bank verification submissions and review status.'),
 ('NOTIFICATIONS', 'Stores in-system messages and alerts addressed to users.'),
 ('SUPPORT_TICKETS', 'Tracks user support requests, ownership, status, and recent activity.'),
 ('TICKET_MESSAGES', 'Stores messages exchanged within support tickets, including image references.'),
 ('AI_MESSAGES', 'Stores individual user and assistant messages in AI conversations.'),
 ('QUESTION_BANKS', 'Groups reusable questions for teaching and assessment.'),
 ('QUESTION_KNOWLEDGE_LINKS', 'Maps questions to the knowledge nodes they assess.'),
 ('CLASS_MATERIALS', 'Stores files and learning resources published for a class.'),
 ('ASSIGNMENTS', 'Defines learning tasks assigned within a class.'),
 ('ASSIGNMENT_STUDENTS', 'Records which students are targeted by an assignment.'),
 ('ASSIGNMENT_SUBMISSIONS', 'Stores student submissions and results for assigned tasks.'),
 ('DISCUSSION_REPLIES', 'Stores replies to discussion topics.'),
 ('COURSE_MATERIALS', 'Stores lesson files and supplementary course resources.'),
 ('COURSE_REVIEW_REQUESTS', 'Tracks course submissions for content review and publication decisions.'),
 ('INSTRUCTOR_WALLETS', 'Tracks an instructor’s pending and available earnings.'),
 ('WALLET_TRANSACTIONS', 'Records ledger entries for earnings, releases, refunds, and withdrawals.'),
 ('LEARNING_DOCUMENTS', 'Tracks uploaded learning documents through extraction and search indexing.'),
 ('PDF_CHUNKS', 'Stores searchable segments extracted from learning documents for AI retrieval.'),
 ('AI_GENERATED_CONTENTS', 'Stores generated learning content, source context, version, and review status.'),
 ('STUDENT_STREAKS', 'Tracks students’ current and longest activity streaks and reward balance.'),
 ('SEPAY_WEBHOOK_EVENTS', 'Records incoming SePay transaction events for deduplication and reconciliation.'),
 ('CHAPTER_KNOWLEDGE_LINKS', 'Maps course chapters to the knowledge nodes they cover.'),
 ('LESSON_KNOWLEDGE_LINKS', 'Maps lessons to the knowledge nodes they cover.'),
]
assert len(PURPOSES) == 57 and len({n for n,_ in PURPOSES}) == 57

def txt(e): return ''.join(t.text or '' for t in e.iter(Q('t')))
def set_cell_text(cell, value):
    texts = list(cell.iter(Q('t')))
    assert len(texts) == 1, (len(texts), value)
    texts[0].text = value

copy2(SOURCE, BACKUP)
with ZipFile(SOURCE) as zin:
    original_xml = zin.read('word/document.xml')
root = etree.fromstring(original_xml)
body = root.find(Q('body'))
children = list(body)
heading = next(i for i,e in enumerate(children) if e.tag==Q('p') and txt(e).strip()=='1.3. Entity Relationship Diagram')
next_heading = next(i for i,e in enumerate(children[heading+1:],heading+1) if e.tag==Q('p') and txt(e).strip()=='1.4. User Requirements')
section = children[heading:next_heading]
instruction = next(e for e in section if e.tag==Q('p') and txt(e).strip().startswith('[Provide the ERD using the Crow-Foot notation'))
table = next(e for e in section if e.tag==Q('tbl') and 'Job Posting' in txt(e))
rows = [e for e in table if e.tag==Q('tr')]
assert len(rows)==3
header, template, old_example = rows
assert txt(header).strip()=='EntityPurpose'
body.remove(instruction)
table.remove(old_example)
table.remove(template)
for entity,purpose in PURPOSES:
    row=deepcopy(template)
    cells=[e for e in row if e.tag==Q('tc')]
    assert len(cells)==2
    set_cell_text(cells[0],entity)
    set_cell_text(cells[1],purpose)
    table.append(row)
header_pr=header.find(Q('trPr'))
if header_pr is None:
    header_pr=etree.Element(Q('trPr'))
    header.insert(0,header_pr)
if header_pr.find(Q('tblHeader')) is None:
    etree.SubElement(header_pr,Q('tblHeader')).set(Q('val'),'true')

new_xml=etree.tostring(root,encoding='UTF-8',xml_declaration=True,standalone=True)
with NamedTemporaryFile(dir=SOURCE.parent,suffix='.docx',delete=False) as tmp:
    temp=Path(tmp.name)
with ZipFile(SOURCE) as zin, ZipFile(temp,'w') as zout:
    for item in zin.infolist():
        zout.writestr(item,new_xml if item.filename=='word/document.xml' else zin.read(item.filename))

with ZipFile(temp) as z:
    assert z.testzip() is None
    test_root=etree.fromstring(z.read('word/document.xml'))
    test_body=test_root.find(Q('body'))
    names=[txt(cells[0]) for r in test_body.iter(Q('tr')) for cells in [[c for c in r if c.tag==Q('tc')]] if len(cells)==2 and txt(cells[0]) in {n for n,_ in PURPOSES}]
    assert names==[n for n,_ in PURPOSES],len(names)
    assert not any('Job Posting' in txt(e) for e in test_body.iter(Q('tbl')))
    assert not any(txt(e).strip().startswith('[Provide the ERD using the Crow-Foot notation') for e in test_body if e.tag==Q('p'))
    with ZipFile(SOURCE) as original:
        assert all(z.read(n)==original.read(n) for n in original.namelist() if n!='word/document.xml')

temp.replace(SOURCE)
print('UPDATED',SOURCE)
print('BACKUP',BACKUP)
print('ENTITIES',len(PURPOSES))
print('IMAGE_COUNT',len(list(root.iter(Q('drawing')))))
