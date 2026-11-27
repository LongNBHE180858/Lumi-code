"""Read-only integrity checks for prepared textbook artifacts; no API/DB calls."""
from collections import Counter
import hashlib
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parent
IMAGE = re.compile(r'!\[[^\]]*\]\(([^\n]*?\.(?:jpeg|jpg|png))\)')


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def main():
    book = read(ROOT / 'chunks/book.chunks.json')
    audit = read(ROOT / 'corrections.json')
    report = read(ROOT / 'validation-report.json')
    source_path = ROOT / 'full_book.corrected.md'
    raw_path = ROOT / 'full_book.md'
    source = source_path.read_text(encoding='utf-8').splitlines()
    original = raw_path.read_text(encoding='utf-8').splitlines()
    assert len(source) == len(original)
    assert hashlib.sha256(raw_path.read_bytes()).hexdigest() == audit['rawMarkdownSha256']
    assert hashlib.sha256(source_path.read_bytes()).hexdigest() == book['sourceMarkdownSha256'] == audit['correctedMarkdownSha256']
    assert hashlib.sha256((ROOT/'chunks'/book['sourceFiles']['pdf']).read_bytes()).hexdigest() == book['sourcePdfSha256']

    # The audit must replay exactly, including all format changes.
    replay = original.copy()
    for edit in audit['changes']:
        i = edit['line'] - 1
        assert replay[i].count(edit['before']) == edit['occurrences'], edit
        replay[i] = replay[i].replace(edit['before'], edit['after'])
    assert replay == source, 'Unlogged source changes'

    pages = {}
    current = None
    for n, line in enumerate(source, 1):
        marker = re.fullmatch(r'\{(\d+)\}-+', line)
        if marker:
            current = int(marker[1]) + 1
        pages[n] = current

    chunks = book['chunks']
    assert len(chunks) == report['chunkCount']
    assert [c['chunkIndex'] for c in chunks] == list(range(len(chunks)))
    sample = read(ROOT.parent / 'sach-mau/bai-01.chunks.json')
    required = set(sample['chunks'][0])
    coverage = Counter()
    by_index = {c['chunkIndex']: c for c in chunks}
    for c in chunks:
        assert required <= set(c)
        assert c['chunkText'].strip()
        rows = []
        for r in c['sourceRanges']:
            assert 1 <= r['startLine'] <= r['endLine'] <= len(source)
            assert r['ocrPageId'] == r['pageNumber'] - 1
            assert r['printedPageNumber'] == r['pageNumber'] - 2
            for n in range(r['startLine'], r['endLine'] + 1):
                assert pages[n] == r['pageNumber']
                rows.append(n)
                if source[n-1].strip():
                    coverage[n] += 1
        text = '\n'.join(source[n-1] for n in rows).strip()
        text = IMAGE.sub(lambda m: m[0].replace('](', '](../', 1), text)
        assert text == c['chunkText'], c['chunkIndex']
        used_pages = sorted({pages[n] for n in rows if source[n-1].strip()})
        assert [used_pages[0], used_pages[-1]] == [c['pageNumber'], c['pageEndNumber']]
        assert [p-2 for p in used_pages] == c['printedPageNumbers']
        refs = list(dict.fromkeys(m[1] for m in IMAGE.finditer(text)))
        assert refs == c['imageRefs']
        for ref in refs:
            assert (ROOT/'chunks'/ref).is_file(), ref
        for index in c['contextChunkIndexes']:
            assert 0 <= index < c['chunkIndex']
            assert by_index[index]['unitKey'] == c['unitKey']
        assert '![]()' not in text and not re.search(r'^\{\d+\}-+', text, re.M)
        assert text.count('$$') % 2 == 0
        assert text.replace('$$', '').count('$') % 2 == 0
        latex = re.sub(r'\\[{}]', '', text)
        assert latex.count('{') == latex.count('}'), c['chunkIndex']
        for env in ['cases', 'aligned', 'array']:
            assert text.count('\\begin{'+env+'}') == text.count('\\end{'+env+'}')
        assert '![](' not in c['title'], c['title']
    assert max(coverage.values()) == 1, 'Duplicate excerpt lines'

    units = []
    for unit in report['units']:
        payload = read(ROOT/'chunks'/unit['file'])
        group = payload['chunks']
        assert len(group) == unit['chunkCount']
        assert group == chunks[unit['firstChunkIndex']:unit['lastChunkIndex']+1]
        assert [c['lessonChunkIndex'] for c in group] == list(range(len(group)))
        units.append(payload)
    assert sorted(p['lessonNumber'] for p in units if p['lessonNumber']) == list(range(1,18))
    assert sum(len(p['chunks']) for p in units) == len(chunks)

    # First seven chunks preserve the reviewed sample's semantic boundaries
    # and content, apart from bullet/table formatting and image locations.
    def normalized(text):
        text = IMAGE.sub(lambda m: '![]('+m[1].split('/')[-1]+')', text)
        text = re.sub(r'-{3,}', '---', text)
        return re.sub(r'\s+', '', text.replace('- • ', '- '))
    lesson_one = [c for c in chunks if c['unitKey'] == 'bai-01']
    for actual, expected in zip(lesson_one[:7], sample['chunks'], strict=True):
        assert normalized(actual['chunkText']) == normalized(expected['chunkText']), actual['title']

    # Known source-sensitive regressions: a lost root must be corrected;
    # an intentionally false statement must remain inside a discussion.
    assert r'\frac{\sqrt{A}}{\sqrt{B}} = \sqrt{\frac{A}{B}}' in '\n'.join(source)
    debate = next(c for c in chunks if 'Vì  $\\sqrt{(-3)^2} = -3$' in c['chunkText'])
    assert debate['contentType'] == 'discussion' and 'cách làm của Vuông có đúng không' in debate['chunkText']
    challenge = next(c for c in chunks if 'Cho góc  $xMy$' in c['chunkText'])
    assert challenge['contentType'] == 'challenge'
    print(f'PASS: {len(chunks)} chunks; {len(units)} unit files; 17 lessons; '
          f'audit replay, sample parity, source ranges, images, LaTeX and context references.')


if __name__ == '__main__':
    main()
