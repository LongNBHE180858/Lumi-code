from copy import deepcopy
from pathlib import Path

from docx import Document
from docx.table import Table
from docx.text.paragraph import Paragraph


SOURCE = Path(r"C:\Users\Long0\Downloads\Report-7_Final Project Document.docx")
OUTPUT = Path(r"D:\9\DA\code\Tài liệu\Report-7_Final Project Document_Chapter6_survey_v3.docx")
doc = Document(SOURCE)


def paragraph_starting(prefix):
    matches = [p for p in doc.paragraphs if p.text.startswith(prefix)]
    assert len(matches) == 1, (prefix, len(matches))
    return matches[0]


def replace_paragraph(paragraph, text):
    assert len(paragraph.runs) == 1, paragraph.text[:80]
    paragraph.runs[0].text = text


def add_matching_paragraph_after(anchor, model, text):
    element = deepcopy(model._p)
    anchor_element = anchor._tbl if isinstance(anchor, Table) else anchor._p
    anchor_element.addnext(element)
    paragraph = Paragraph(element, doc._body)
    replace_paragraph(paragraph, text)
    return paragraph


baseline_intro = paragraph_starting("The initial needs survey identified four pain points")
replace_paragraph(
    baseline_intro,
    "The initial needs survey identified four pain points among 63 respondents (35 students, 22 parents and 6 instructors). LUMI implements workflows intended to address them. The figures below are baseline needs-survey responses. A separate LUMI experience survey is summarized after this table.",
)

baseline_table = next(
    table for table in doc.tables if table.rows[0].cells[0].text == "Process concern"
)
csv_intro = add_matching_paragraph_after(
    baseline_table,
    baseline_intro,
    "The LUMI experience survey contains 106 responses: 85 selected that they had used LUMI and answered the experience questions; 21 selected that they had not. Among the 85 experience-branch responses, 51 identify as students, 26 as parents and 8 as instructors. The table below summarizes the answers from the experience branch.",
)

table_element = deepcopy(baseline_table._tbl)
csv_intro._p.addnext(table_element)
csv_table = Table(table_element, doc._body)
rows = [
    (
        "Measure in experience branch",
        "Survey result (n = 85)",
        "Interpretation",
    ),
    (
        "Use in the previous seven days",
        "32 daily (37.6%); 17 every other day (20.0%); 22 about once a week (25.9%); 14 did not use it (16.5%).",
        "Frequency selected by survey respondents.",
    ),
    (
        "Features selected (multiple choices allowed)",
        "Learning/PDF and AI explanations: 51 (60.0%); exam creation or monitoring: 34 (40.0%); practice or exams: 26 (30.6%); child progress: 9 (10.6%).",
        "Selections overlap and do not sum to 85.",
    ),
    (
        "Perceived usefulness",
        "44 rated LUMI 4 or 5 out of 5 (51.8%); mean rating 3.51/5.",
        "Respondents’ rating of perceived usefulness.",
    ),
    (
        "Intention to continue",
        "42 yes (49.4%); 30 unsure (35.3%); 13 no (15.3%).",
        "Respondents’ plans for continued use.",
    ),
]
assert len(csv_table.rows) == len(rows)
for row, content in zip(csv_table.rows, rows):
    for cell, value in zip(row.cells, content):
        assert len(cell.paragraphs) == 1 and len(cell.paragraphs[0].runs) == 1
        cell.paragraphs[0].runs[0].text = value

baseline_close = paragraph_starting("The AI evaluation workbooks report controlled feature tests")
replace_paragraph(
    baseline_close,
    "All 85 experience-branch responses selected ‘No’ for errors or inconveniences. The survey describes respondents’ experience and intended continued use; it does not measure changes in study time, grades, instructor workload or parent engagement. The AI workbooks provide separate results from controlled feature tests.",
)

achievement_table = next(
    table for table in doc.tables if table.rows[0].cells[0].text == "Project objective (Chapter 2)"
)
achievement_table.rows[1].cells[2].paragraphs[0].runs[0].text = (
    "The four baseline needs are documented in Chapter 1. The experience survey reports perceived usefulness and intended continued use, but does not compare outcomes before and after using LUMI."
)

limitations = paragraph_starting("Operational impact and adoption have not been evaluated")
replace_paragraph(
    limitations,
    "The experience survey provides a snapshot of reported use, ratings and intention to continue. Changes in learning outcomes and operational workload still require a before-and-after assessment. Chapter 5 is being completed separately; its final acceptance outcomes and open defects should be checked against the achievement table before submission.",
)

future_intro = paragraph_starting("The next phase should focus on evidence and quality improvements")
replace_paragraph(
    future_intro,
    "Open-ended survey responses mention clearer explanations of mistakes, targeted practice, more readable parent progress information and easier review of AI-generated exams. The next phase should focus on the evidence and quality improvements below:",
)
future_table = next(
    table for table in doc.tables if table.rows[0].cells[0].text == "Priority"
)
future_table.rows[4].cells[1].paragraphs[0].runs[0].text = (
    "Run a supervised follow-up study with students, instructors and parents, recording baseline and post-use process measures alongside brief stakeholder feedback."
)
future_table.rows[4].cells[2].paragraphs[0].runs[0].text = (
    "Measure changes in the four pain points, adoption and operational effects after LUMI use."
)

doc.save(OUTPUT)
print("saved", OUTPUT.name)
print("tables", len(doc.tables))
