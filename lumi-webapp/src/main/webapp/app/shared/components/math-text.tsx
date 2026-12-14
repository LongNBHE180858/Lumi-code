import React, { useMemo } from 'react';
import katex from 'katex';
import 'katex/dist/katex.min.css';

// Không dùng Markdown: nội dung câu hỏi như "- 3" hay "1. Nước Nga" phải giữ nguyên, chỉ công thức và ảnh minh họa mới được dựng.
// "$" mở không đứng trước khoảng trắng, "$" đóng không đứng sau khoảng trắng và không đứng trước chữ số.
// Nhận cả môi trường cases đầy đủ khi AI quên bọc trong dấu phân cách công thức.
const FORMULA =
  /\$\$([\s\S]+?)\$\$|\$(?!\s)((?:\\[\s\S]|[^$\\])+?)(?<!\s)\$(?!\d)|\\\(([\s\S]+?)\\\)|\\\[([\s\S]+?)\\\]|(\\begin\{cases\}[\s\S]*?\\end\{cases\})/g;

const MARKDOWN_IMAGE = /!\[([^\]]*)\]\(([^)\s]+)\)/g;

const isAllowedImageSrc = (src: string): boolean =>
  /^(data:image\/[a-z0-9.+-]+;base64,[a-z0-9+/=]+|https?:\/\/\S+|\/\S+)$/i.test(src.trim());

type Part = { text: string } | { html: string; display: boolean } | { imageSrc: string; imageAlt: string };

// Một số đề cũ dùng "\ x + y = ..." thay vì "\\ x + y = ..." giữa các dòng cases.
// Chỉ sửa dấu đơn trước một phương trình mới; giữ nguyên lệnh LaTeX và dữ liệu gốc.
const repairCases = (formula: string): string =>
  formula.replace(/\\begin\{cases\}([\s\S]*?)\\end\{cases\}/g, (_, body: string) => {
    const rows = body.replace(/(?<!\\)\\(?![\\a-zA-Z])\s+(?=[a-zA-Z0-9(+-][^\\{}]*=)/g, '\\\\ ').replace(/(?<!\\)\\\s*$/, '');
    return `\\begin{cases}${rows}\\end{cases}`;
  });

const parseMath = (value: string, out: Part[]): void => {
  let last = 0;
  for (const match of value.matchAll(FORMULA)) {
    if (match.index > last) out.push({ text: value.slice(last, match.index) });
    const display = match[1] !== undefined || match[4] !== undefined;
    out.push({
      html: katex.renderToString(repairCases(match[1] ?? match[2] ?? match[3] ?? match[4] ?? match[5]), {
        throwOnError: false,
        displayMode: display,
        trust: false,
      }),
      display,
    });
    last = match.index + match[0].length;
  }
  if (last < value.length) out.push({ text: value.slice(last) });
};

const parse = (value: string): Part[] => {
  const parts: Part[] = [];
  let last = 0;
  for (const match of value.matchAll(MARKDOWN_IMAGE)) {
    if (match.index > last) parseMath(value.slice(last, match.index), parts);
    const alt = match[1] ?? '';
    const src = match[2] ?? '';
    if (isAllowedImageSrc(src)) {
      parts.push({ imageSrc: src.trim(), imageAlt: alt.trim() });
    } else {
      parts.push({ text: match[0] });
    }
    last = match.index + match[0].length;
  }
  if (last < value.length) parseMath(value.slice(last), parts);
  return parts;
};

export const MathText = ({ children }: { children: string | null | undefined }) => {
  const parts = useMemo(() => parse(children ?? ''), [children]);
  return (
    <span style={{ whiteSpace: 'pre-wrap' }}>
      {parts.map((part, index) =>
        'html' in part ? (
          <span
            key={index}
            style={{ display: part.display ? 'block' : 'inline-block', maxWidth: '100%', overflowX: 'auto', verticalAlign: 'middle' }}
            dangerouslySetInnerHTML={{ __html: part.html }}
          />
        ) : 'imageSrc' in part ? (
          <img
            key={index}
            src={part.imageSrc}
            alt={part.imageAlt || 'Hình minh họa'}
            loading="lazy"
            style={{
              display: 'block',
              maxWidth: '100%',
              maxHeight: '320px',
              height: 'auto',
              marginTop: '6px',
              marginBottom: '6px',
              borderRadius: '8px',
              objectFit: 'contain',
            }}
          />
        ) : (
          <React.Fragment key={index}>{part.text}</React.Fragment>
        ),
      )}
    </span>
  );
};

export default MathText;
