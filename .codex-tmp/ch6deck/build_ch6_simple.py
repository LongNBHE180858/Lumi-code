from io import BytesIO

from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import MSO_ANCHOR
from pptx.util import Inches, Pt


SOURCE = r"C:\Users\Long0\Downloads\Final_Lumi.pptx"
OUTPUT = r"D:\9\DA\code\Tài liệu\Final_Lumi_Chapter6_simple.pptx"
NAVY = RGBColor(23, 48, 89)
BLACK = RGBColor(25, 25, 25)
WHITE = RGBColor(255, 255, 255)
CREAM = RGBColor(255, 251, 244)
GRID = RGBColor(173, 173, 173)
MUTED = RGBColor(94, 110, 122)

prs = Presentation(SOURCE)
logo = prs.slides[25].part.related_part("rId2").blob
slides = [prs.slides[29], prs.slides.add_slide(prs.slides[29].slide_layout), prs.slides.add_slide(prs.slides[29].slide_layout)]
for slide in slides[1:]:
    slide.background.fill.solid()
    slide.background.fill.fore_color.rgb = CREAM


def text(slide, value, x, y, w, h, size=27, color=BLACK, bold=False):
    shape = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    frame = shape.text_frame
    frame.clear()
    frame.word_wrap = True
    frame.margin_left = Inches(0.03)
    frame.margin_right = Inches(0.03)
    frame.margin_top = Inches(0.02)
    frame.margin_bottom = Inches(0.02)
    frame.vertical_anchor = MSO_ANCHOR.MIDDLE
    p = frame.paragraphs[0]
    p.text = value
    p.space_before = Pt(0)
    p.space_after = Pt(0)
    for run in p.runs:
        run.font.name = "Arial Bold" if bold else "Arial"
        run.font.size = Pt(size)
        run.font.bold = bold
        run.font.color.rgb = color
    return shape


def header(slide, title, subtitle, number):
    slide.shapes.add_picture(BytesIO(logo), Inches(15.77), Inches(0.09), width=Inches(4.13), height=Inches(1.27))
    text(slide, title, 0.95, 0.43, 14.8, 0.95, 56, NAVY, True)
    text(slide, subtitle, 0.98, 1.70, 17.9, 0.58, 31, NAVY, True)
    text(slide, str(number), 17.72, 10.49, 1.05, 0.28, 15, MUTED)


def cell(slide, value, x, y, w, h, fill, color, bold=False, size=26):
    shape = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(h))
    shape.fill.solid()
    shape.fill.fore_color.rgb = fill
    shape.line.color.rgb = GRID
    shape.line.width = Pt(0.7)
    text(slide, value, x + 0.12, y + 0.05, w - 0.24, h - 0.10, size, color, bold)


def two_column_table(slide, headers, rows, x=1.0, y=2.65, left=5.0, right=13.0, row_h=1.27):
    cell(slide, headers[0], x, y, left, 0.7, NAVY, WHITE, True, 26)
    cell(slide, headers[1], x + left, y, right, 0.7, NAVY, WHITE, True, 26)
    for index, (label, result) in enumerate(rows):
        top = y + 0.7 + index * row_h
        cell(slide, label, x, top, left, row_h, WHITE, BLACK, True, 25)
        cell(slide, result, x + left, top, right, row_h, WHITE, BLACK, False, 25)


s = slides[0]
header(s, "5.1 Survey Results", "LUMI experience survey", 21)
two_column_table(s, ("Item", "Result"), [
    ("Responses", "106 in total; 85 had used LUMI and 21 had not"),
    ("Usefulness", "44/85 rated LUMI 4 or 5 out of 5; average 3.51/5"),
    ("Continue using", "42/85 yes; 30/85 unsure; 13/85 no"),
    ("Most used feature", "Learning/PDF and AI explanations: 51/85"),
], y=2.73, row_h=1.20)
text(s, "Comments mention clearer explanations, practice for weak areas, and simpler progress reports.", 1.05, 8.90, 17.7, 0.83, 26, NAVY)

s = slides[1]
header(s, "5.2 Project Conclusion", "Results from the AI evaluations", 22)
two_column_table(s, ("Test", "Result"), [
    ("Chatbot answers", "Math: 92.5%; History: 95.83% weighted score"),
    ("Response time", "2.96 seconds on average across 120 answer runs"),
    ("AI-generated exams", "39/40 answer keys correct across four exam papers"),
    ("Test coverage", "Four textbooks; 40 unique chatbot questions"),
], y=2.73, row_h=1.20)
text(s, "Instructor review and tests across more grades are still needed.", 1.05, 8.90, 17.7, 0.83, 26, NAVY)

s = slides[2]
header(s, "5.3 Future Work", "Next steps", 23)
items = [
    "Ask instructors to review AI answers and score generated content.",
    "Test more grades and textbooks; reduce repeated exam questions.",
    "Finish acceptance tests and fix remaining defects.",
    "Compare learning and teaching outcomes before and after LUMI use.",
]
for index, item in enumerate(items):
    text(s, f"•  {item}", 1.35, 2.95 + index * 1.55, 17.4, 1.10, 31, BLACK)

prs.save(OUTPUT)
print("saved simple Chapter 6 deck", len(prs.slides))
