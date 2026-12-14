from pathlib import Path
from zipfile import ZipFile
from lxml import etree
from docx import Document
from io import BytesIO
import os
import re
import shutil
import subprocess
import sys

sys.stdout.reconfigure(encoding="utf-8")


source = Path(r"D:\9\DA\code\Tài liệu\Report-3_Software Requirement Specification.docx")
backup = Path(r"D:\9\DA\code\.codex-tmp\report3-gb-msg\Report-3_Software Requirement Specification.docx")
if not backup.exists():
    shutil.copy2(source, backup)
ns = {"w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main"}


def cells(row):
    return row.xpath("./w:tc", namespaces=ns)


def cell_text(cell):
    return "".join(cell.xpath(".//w:t/text()", namespaces=ns)).strip()


def contains_id(table, column, label):
    return any(
        len(cells(row)) > column and cell_text(cells(row)[column]) == label
        for row in table.xpath("./w:tr", namespaces=ns)
    )


with ZipFile(backup, "r") as original:
    root = etree.fromstring(original.read("word/document.xml"))
    tables = root.xpath(".//w:tbl", namespaces=ns)
    gb_table = next(t for t in tables if contains_id(t, 0, "GB-01"))
    msg_table = next(t for t in tables if contains_id(t, 1, "MSG01"))

    blank = next(
        row
        for row in gb_table.xpath("./w:tr", namespaces=ns)
        if len(cells(row)) and cell_text(cells(row)[0]) == "GB-122"
    )
    assert [cell_text(c) for c in cells(blank)[1:]] == ["", "", "", ""]
    gb_table.remove(blank)

    definition_nodes = set()
    changes = []
    for row in gb_table.xpath("./w:tr", namespaces=ns):
        if not cells(row):
            continue
        label = cell_text(cells(row)[0])
        if not re.fullmatch(r"GB-\d+", label):
            continue
        text_nodes = cells(row)[0].xpath(".//w:t", namespaces=ns)
        assert len(text_nodes) == 1, label
        node = text_nodes[0]
        definition_nodes.add(node)
        n = int(label[3:])
        new = f"GB-{n - 1:02d}" if n > 122 else label
        if new != label:
            node.text = new
            changes.append((label, new, "GB definition"))

    for row in msg_table.xpath("./w:tr", namespaces=ns):
        if len(cells(row)) < 2:
            continue
        label = cell_text(cells(row)[1])
        if not re.fullmatch(r"MSG\d+", label):
            continue
        text_nodes = cells(row)[1].xpath(".//w:t", namespaces=ns)
        assert len(text_nodes) == 1, label
        node = text_nodes[0]
        definition_nodes.add(node)
        new = f"MSG{int(cell_text(cells(row)[0])):02d}"
        if new != label:
            node.text = new
            changes.append((label, new, "MSG definition"))

    head_bytes = subprocess.check_output(
        ["git", "show", "HEAD:Tài liệu/Report-3_Software Requirement Specification.docx"],
        cwd=r"D:\9\DA\code",
    )
    head_document = Document(BytesIO(head_bytes))
    head_gb_table = next(
        table
        for table in head_document.tables
        if sum(
            bool(re.fullmatch(r"GB-\d+", row.cells[0].text.strip()))
            for row in table.rows
        ) > 100
    )
    old_definitions = {
        int(row.cells[0].text.strip()[3:]): row.cells[1].text.strip()
        for row in head_gb_table.rows
        if re.fullmatch(r"GB-\d+", row.cells[0].text.strip())
        and row.cells[1].text.strip()
    }
    new_definitions = {
        int(cell_text(cells(row)[0])[3:]): cell_text(cells(row)[1])
        for row in gb_table.xpath("./w:tr", namespaces=ns)
        if len(cells(row)) > 1
        and re.fullmatch(r"GB-\d+", cell_text(cells(row)[0]))
        and cell_text(cells(row)[1])
    }
    new_by_content = {content: number for number, content in new_definitions.items()}
    gb_reference_map = {
        number: new_by_content[content]
        for number, content in old_definitions.items()
        if content in new_by_content
    }
    gb_reference_map.update({23: 21, 122: 115, 139: 136})

    pattern = re.compile(r"\b(?:GB-\d+|MSG\d+)\b")

    def replace(match, original_text):
        token = match.group()
        n = int(re.search(r"\d+", token).group())
        if token.startswith("MSG"):
            if 38 <= n <= 114:
                return f"MSG{n - 5:02d}"
            if 119 <= n <= 126:
                return f"MSG{n - 9:02d}"
            return token
        assert n in gb_reference_map, (n, original_text)
        return f"GB-{gb_reference_map[n]:02d}"

    for node in root.xpath(".//w:t", namespaces=ns):
        if node in definition_nodes or not node.text:
            continue
        old = node.text
        new = pattern.sub(lambda m: replace(m, old), old)
        if new != old:
            node.text = new
            changes.append((old, new, "reference"))

    output_xml = etree.tostring(
        root, encoding="UTF-8", xml_declaration=True, standalone=True
    )
    temporary = source.with_suffix(".docx.tmp")
    with ZipFile(temporary, "w") as output:
        for info in original.infolist():
            data = output_xml if info.filename == "word/document.xml" else original.read(info.filename)
            output.writestr(info, data)

    document = Document(temporary)
    gb = [
        int(row.cells[0].text.strip()[3:])
        for row in document.tables[117].rows[1:]
        if re.fullmatch(r"GB-\d+", row.cells[0].text.strip())
    ]
    msg = [
        int(row.cells[1].text.strip()[3:])
        for row in document.tables[118].rows[1:]
        if re.fullmatch(r"MSG\d+", row.cells[1].text.strip())
    ]
    assert gb == list(range(1, 145)), (len(gb), gb[-5:])
    assert msg == list(range(1, 118)), (len(msg), msg[-5:])

    references = {"GB": set(), "MSG": set()}
    for node in root.xpath(".//w:t", namespaces=ns):
        if node in definition_nodes:
            continue
        for match in pattern.finditer(node.text or ""):
            code = match.group()
            kind = "MSG" if code.startswith("MSG") else "GB"
            references[kind].add(int(re.search(r"\d+", code).group()))
    assert references["GB"] <= set(gb), references["GB"] - set(gb)
    assert references["MSG"] <= set(msg), references["MSG"] - set(msg)
    assert "order split rate (GB-136)" in "".join(
        root.xpath(".//w:t/text()", namespaces=ns)
    )

print("GB definitions changed:", sum(k == "GB definition" for _, _, k in changes))
print("MSG definitions changed:", sum(k == "MSG definition" for _, _, k in changes))
print("References changed:", sum(k == "reference" for _, _, k in changes))
for old, new, kind in changes:
    if kind == "reference":
        before = pattern.findall(old)
        after = pattern.findall(new)
        print("REF", before, "=>", after)
os.replace(temporary, source)
print("Saved:", source)
print("Backup:", backup)
