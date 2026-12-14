import React from 'react';
import { cleanup, render } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import MathText from './math-text';

afterEach(cleanup);

it('renders LaTeX between dollar signs and keeps the surrounding text', () => {
  const { container } = render(<MathText>{'Giải $x^2 = 4$ trên tập số thực'}</MathText>);
  expect(container.querySelectorAll('.katex')).toHaveLength(1);
  expect(container.textContent).toContain('Giải ');
  expect(container.textContent).toContain(' trên tập số thực');
});

it('leaves plain text, list-like text and prices untouched', () => {
  for (const text of ['- 3', '1. Nước Nga', '2 * 3 * 4', 'Giá $5 và $10']) {
    const { container, unmount } = render(<MathText>{text}</MathText>);
    expect(container.querySelector('.katex')).toBeNull();
    expect(container.textContent).toBe(text);
    unmount();
  }
});

it('never turns question text into HTML and survives invalid LaTeX', () => {
  const { container } = render(<MathText>{'<img src=x onerror=alert(1)> $\\frac{1$'}</MathText>);
  expect(container.querySelector('img')).toBeNull();
  expect(container.textContent).toContain('<img');
});

it('renders legacy cases with a single slash between equations as separate rows', () => {
  const { container } = render(<MathText>{String.raw`Giải $\begin{cases} x - 2y = 3 \ 2x - 4y = 6 \ \end{cases}$`}</MathText>);
  expect(container.querySelector('.katex-error')).toBeNull();
  expect(container.querySelectorAll('math mtable mtr')).toHaveLength(2);
});

it('preserves valid cases, fractions and explicit math delimiters across lines', () => {
  const { container } = render(<MathText>{String.raw`\[\begin{cases} \frac{x}{2}=3 \\ y=1 \end{cases}\]`}</MathText>);
  expect(container.querySelector('.katex-display')).toBeTruthy();
  expect(container.querySelector('math mfrac')).toBeTruthy();
  expect(container.querySelectorAll('math mtable mtr')).toHaveLength(2);
  expect(container.querySelector('.katex-error')).toBeNull();
});

it('does not treat an intentional numeric spacing command as a row separator', () => {
  const { container } = render(<MathText>{String.raw`$\begin{cases}x=1\ 006 \\ y=2\end{cases}$`}</MathText>);
  expect(container.querySelectorAll('math mtable mtr')).toHaveLength(2);
  expect(container.querySelector('.katex-error')).toBeNull();
});

it('renders all four bare cases options from the reported question without dollar delimiters', () => {
  const options = [
    String.raw`\begin{cases} 0x + 0y = 2 \\ x + y = 1 \end{cases}`,
    String.raw`\begin{cases} x^2 + y = 3 \\ 2x - y = 4 \end{cases}`,
    String.raw`\begin{cases} x - y = 2 \\ 3x + 2y = 5 \end{cases}`,
    String.raw`\begin{cases} 2x = 5 \\ 0x + 0y = 0 \end{cases}`,
  ];
  for (const option of options) {
    const { container, unmount } = render(<MathText>{option}</MathText>);
    expect(container.querySelectorAll('.katex')).toHaveLength(1);
    expect(container.querySelector('.katex-error')).toBeNull();
    expect(container.querySelectorAll('math mtable mtr')).toHaveLength(2);
    unmount();
  }
});

it('renders a bare environment beside delimited formulas without consuming the surrounding text', () => {
  const { container } = render(<MathText>{String.raw`Chọn $x=1$ hoặc \begin{cases}x=2\\y=3\end{cases}. Giải thích $y=3$.`}</MathText>);
  expect(container.querySelectorAll('.katex')).toHaveLength(3);
  expect(container.textContent).toContain('Chọn ');
  expect(container.textContent).toContain(' hoặc ');
  expect(container.textContent).toContain('. Giải thích ');
});

it('keeps incomplete or unsupported environments as plain text', () => {
  for (const text of [String.raw`\begin{cases}x=1`, String.raw`\begin{document}nội dung\end{document}`]) {
    const { container, unmount } = render(<MathText>{text}</MathText>);
    expect(container.querySelector('.katex')).toBeNull();
    expect(container.textContent).toBe(text);
    unmount();
  }
});
