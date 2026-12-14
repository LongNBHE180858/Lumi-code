from collections import Counter
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
import os
import re
import subprocess

from docx import Document
from lxml import etree


source = Path(r"D:\9\DA\code\Tài liệu\Report-3_Software Requirement Specification.docx")
backup = Path(r"D:\9\DA\code\.codex-tmp\report3-gb-msg\Report-3_Software Requirement Specification.docx")
assert source.read_bytes() == backup.read_bytes(), "The source changed since the baseline was inspected"
ns = {"w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main"}


def cells(row):
    return row.xpath("./w:tc", namespaces=ns)


def cell_text(cell):
    return "".join(cell.xpath(".//w:t/text()", namespaces=ns)).strip()


head = Document(
    BytesIO(
        subprocess.check_output(
            ["git", "show", "HEAD:Tài liệu/Report-3_Software Requirement Specification.docx"],
            cwd=r"D:\9\DA\code",
        )
    )
)
head_gb = next(
    table
    for table in head.tables
    if sum(
        bool(re.fullmatch(r"GB-\d+", row.cells[0].text.strip()))
        for row in table.rows
    ) > 100
)
old_defs = {
    int(row.cells[0].text.strip()[3:]): row.cells[1].text.strip()
    for row in head_gb.rows
    if re.fullmatch(r"GB-\d+", row.cells[0].text.strip())
    and row.cells[1].text.strip()
}

with ZipFile(backup) as original:
    root = etree.fromstring(original.read("word/document.xml"))
    gb_table = next(
        table
        for table in root.xpath(".//w:tbl", namespaces=ns)
        if any(
            len(cells(row)) and cell_text(cells(row)[0]) == "GB-01"
            for row in table.xpath("./w:tr", namespaces=ns)
        )
    )
    new_defs = {
        int(cell_text(cells(row)[0])[3:]): cell_text(cells(row)[1])
        for row in gb_table.xpath("./w:tr", namespaces=ns)
        if len(cells(row)) > 1
        and re.fullmatch(r"GB-\d+", cell_text(cells(row)[0]))
        and cell_text(cells(row)[1])
    }
    by_content = {content: number for number, content in new_defs.items()}
    mapping = {
        number: by_content[content]
        for number, content in old_defs.items()
        if content in by_content
    }
    mapping.update({23: 21, 122: 115, 139: 137})
    def_nodes = {
        node
        for row in gb_table.xpath("./w:tr", namespaces=ns)
        if len(cells(row)) and re.fullmatch(r"GB-\d+", cell_text(cells(row)[0]))
        for node in cells(row)[0].xpath(".//w:t", namespaces=ns)
    }
    pat = re.compile(r"\bGB-(\d+)\b")
    changed = Counter()
    for node in root.xpath(".//w:t", namespaces=ns):
        if node in def_nodes or not node.text:
            continue

        def replace(match):
            old = int(match.group(1))
            assert old in mapping, (old, node.text)
            new = mapping[old]
            if new != old:
                changed[(old, new)] += 1
            return f"GB-{new:02d}"

        node.text = pat.sub(replace, node.text)

    xml = etree.tostring(root, encoding="UTF-8", xml_declaration=True, standalone=True)
    temporary = source.with_suffix(".docx.tmp")
    with ZipFile(temporary, "w") as result:
        for info in original.infolist():
            result.writestr(
                info,
                xml if info.filename == "word/document.xml" else original.read(info.filename),
            )

new_doc = Document(temporary)
old_doc = Document(backup)
for table_index in (117, 118):
    old_ids = [
        (row.cells[0].text, row.cells[1].text)
        for row in old_doc.tables[table_index].rows
    ]
    new_ids = [
        (row.cells[0].text, row.cells[1].text)
        for row in new_doc.tables[table_index].rows
    ]
    if table_index == 117:
        assert [x[0] for x in old_ids] == [x[0] for x in new_ids]
    else:
        assert old_ids == new_ids

print("Changed GB references:", sum(changed.values()))
print("Mappings:", ", ".join(f"{a}->{b} ({count})" for (a, b), count in sorted(changed.items())))
os.replace(temporary, source)
print("Saved:", source)
