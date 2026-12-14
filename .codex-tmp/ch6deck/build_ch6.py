from io import BytesIO

from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.util import Inches, Pt


SOURCE = r"C:\Users\Long0\Downloads\Final_Lumi.pptx"
OUTPUT = r"D:\9\DA\code\Tài liệu\Final_Lumi_Chapter6.pptx"

NAVY = RGBColor(23, 48, 89)
ORANGE = RGBColor(241, 112, 36)
MUTED = RGBColor(94, 110, 122)
PALE_BLUE = RGBColor(237, 244, 250)
PALE_ORANGE = RGBColor(255, 241, 229)
WHITE = RGBColor(255, 255, 255)
LINE = RGBColor(199, 215, 229)

prs = Presentation(SOURCE)
logo_blob = prs.slides[25].part.related_part("rId2").blob
blank_layout = prs.slides[29].slide_layout
slides = [prs.slides[29], prs.slides.add_slide(blank_layout), prs.slides.add_slide(blank_layout)]
for slide in slides[1:]:
    slide.background.fill.solid()
    slide.background.fill.fore_color.rgb = RGBColor(255, 251, 244)


def box(slide, x, y, w, h, fill=WHITE, border=LINE, radius=True):
    kind = MSO_SHAPE.ROUNDED_RECTANGLE if radius else MSO_SHAPE.RECTANGLE
    shp = slide.shapes.add_shape(kind, Inches(x), Inches(y), Inches(w), Inches(h))
    shp.fill.solid()
    shp.fill.fore_color.rgb = fill
    shp.line.color.rgb = border
    shp.line.width = Pt(1.2)
    if radius:
        try:
            shp.adjustments[0] = 0.08
        except Exception:
            pass
    return shp


def txt(slide, text, x, y, w, h, size, color=NAVY, bold=False, font="Arial", align=None):
    shp = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = shp.text_frame
    tf.clear()
    tf.word_wrap = True
    tf.margin_left = Inches(0.02)
    tf.margin_right = Inches(0.02)
    tf.margin_top = Inches(0.02)
    tf.margin_bottom = Inches(0.02)
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    for idx, line in enumerate(text.split("\n")):
        p = tf.paragraphs[0] if idx == 0 else tf.add_paragraph()
        p.text = line
        p.space_before = Pt(0)
        p.space_after = Pt(0)
        if align is not None:
            p.alignment = align
        for run in p.runs:
            run.font.name = font
            run.font.size = Pt(size)
            run.font.bold = bold
            run.font.color.rgb = color
    return shp


def header(slide, title, subtitle, page):
    slide.shapes.add_picture(BytesIO(logo_blob), Inches(15.77), Inches(0.09), width=Inches(4.13), height=Inches(1.27))
    txt(slide, title, 0.75, 0.29, 15.1, 0.95, 49, NAVY, True, "Arial")
    txt(slide, subtitle, 0.77, 1.48, 16.8, 0.55, 27, NAVY, True, "Arial")
    txt(slide, str(page), 17.71, 10.50, 1.04, 0.27, 15, MUTED, False, "Montserrat")


# Slide 30: baseline needs and organizational evaluation.
s = slides[0]
header(s, "5.1 Business / Organizational Evaluation", "Initial needs survey: 63 respondents", 21)
needs = [
    (0.80, 2.45, "71.4%", "Students", "Difficulty solving problems and identifying mistakes", PALE_BLUE),
    (10.12, 2.45, "48.6%", "Students", "Text-heavy learning materials are difficult to use", PALE_ORANGE),
    (0.80, 5.24, "83.3%", "Instructors", "Need to monitor online examinations", PALE_ORANGE),
    (10.12, 5.24, "59.1%", "Parents", "Lack time to follow their children's learning", PALE_BLUE),
]
for x, y, metric, group, detail, fill in needs:
    box(s, x, y, 8.85, 2.45, fill)
    txt(s, metric, x + 0.29, y + 0.16, 3.05, 0.72, 36, NAVY, True)
    txt(s, group, x + 3.35, y + 0.30, 4.95, 0.48, 23, ORANGE, True)
    txt(s, detail, x + 0.29, y + 1.02, 8.18, 1.08, 23, NAVY)
box(s, 0.80, 8.34, 18.17, 1.22, WHITE, LINE, False)
txt(s, "Organizational impact has not yet been measured in a post-use pilot.", 1.10, 8.61, 17.55, 0.68, 24, NAVY, True)

# Slide 31: project conclusions supported by the AI workbooks.
s = slides[1]
header(s, "5.2 Project Conclusion", "Measured AI results in the tested scope", 22)
results = [
    (0.80, "AI Chatbot", "94.17%", "Overall weighted answer score", "Math: 92.5%  |  History: 95.83%"),
    (7.15, "Response speed", "2.96 s", "Mean over 120 answer runs", "6 runs exceeded 5 seconds"),
    (13.50, "AI-generated exams", "39 / 40", "Correct answer keys", "4 papers; 8 near-duplicate questions"),
]
for x, label, metric, detail, note in results:
    box(s, x, 2.75, 5.70, 4.72, PALE_BLUE)
    box(s, x, 2.75, 5.70, 0.16, ORANGE, ORANGE, False)
    txt(s, label, x + 0.30, 3.15, 5.13, 0.62, 24, NAVY, True)
    txt(s, metric, x + 0.30, 3.91, 5.13, 1.00, 40, NAVY, True)
    txt(s, detail, x + 0.30, 5.11, 5.13, 0.82, 22, NAVY)
    txt(s, note, x + 0.30, 6.23, 5.13, 0.86, 19, MUTED)
box(s, 0.80, 8.10, 18.40, 1.52, PALE_ORANGE, PALE_ORANGE, False)
txt(s, "Scope: 40 unique chatbot questions repeated 3 times; four tested books. Instructor review is still pending.", 1.10, 8.34, 17.80, 1.04, 22, NAVY)

# Slide 32: limitations and next actions.
s = slides[2]
header(s, "5.3 Limitations & Future Work", "Next steps for evidence and product quality", 23)
box(s, 0.80, 2.42, 8.90, 6.99, PALE_BLUE)
box(s, 10.08, 2.42, 9.12, 6.99, PALE_ORANGE)
txt(s, "Current limitations", 1.12, 2.76, 8.22, 0.62, 27, NAVY, True)
limits = [
    "AI tests cover Math Grade 9 and History Grades 8–9 only.",
    "Instructor rubric scores and answer-key review remain pending.",
    "No post-use pilot measures learning or operational impact.",
    "Final acceptance results must be reconciled with Chapter 5.",
]
for i, line in enumerate(limits):
    txt(s, "• " + line, 1.17, 3.59 + i * 1.28, 8.12, 1.13, 22, NAVY)
txt(s, "Priority actions", 10.42, 2.76, 8.30, 0.62, 27, NAVY, True)
actions = [
    "1  Obtain instructor scoring against the Chapter 2 rubrics.",
    "2  Broaden grade coverage and reduce duplicate exam items.",
    "3  Complete acceptance tests and resolve blocking defects.",
    "4  Run a supervised student, instructor and parent pilot.",
]
for i, line in enumerate(actions):
    txt(s, line, 10.46, 3.59 + i * 1.28, 8.30, 1.13, 22, NAVY)

prs.save(OUTPUT)
print("saved Chapter 6 deck")
print("slides", len(prs.slides))
