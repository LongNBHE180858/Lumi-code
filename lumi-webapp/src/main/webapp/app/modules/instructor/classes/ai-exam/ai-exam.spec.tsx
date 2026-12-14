import type { AiExamReview as Review, AiReviewQuestion } from './ai-exam.model';
import React from 'react';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import AiExamWizard from './ai-exam-wizard';
import AiExamReview from './ai-exam-review';
import {
  approveAiExam,
  completeAiExam,
  confirmAiQuestion,
  editAiQuestion,
  generateAiExam,
  getAiExamReview,
  getAiExamSources,
} from 'app/modules/instructor/classes/ai-exam/ai-exam.api';

vi.mock('app/shared/util/classroom-api', () => ({ classroomError: (error: Error) => error.message }));
vi.mock('app/modules/instructor/classes/ai-exam/ai-exam.api', () => ({
  approveAiExam: vi.fn(),
  completeAiExam: vi.fn(),
  confirmAiQuestion: vi.fn(),
  deleteAiExam: vi.fn(),
  editAiQuestion: vi.fn(),
  generateAiExam: vi.fn(),
  getAiExamReview: vi.fn(),
  getAiExamSources: vi.fn(),
  regenerateAiQuestion: vi.fn(),
}));

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

const question = (overrides: Partial<AiReviewQuestion> = {}): AiReviewQuestion => ({
  questionId: 60,
  content: 'Nghiệm của $x^2=4$?',
  options: ['1', '2', '3', '4'],
  correctIndex: 1,
  explanation: 'Giải',
  difficulty: 1,
  sourceLabel: 'Toán 9, trang 6',
  sourceQuote: 'trích',
  checkStatus: 'PASSED',
  checkMessage: null,
  confirmed: false,
  ...overrides,
});

const review = (item: AiReviewQuestion, readyToApprove = false): Review => ({
  summary: {
    id: 40,
    materialId: null,
    title: 'Đề AI',
    durationMinutes: 15,
    passScore: 60,
    status: 'DRAFT',
    questionCount: 1,
    opensAt: new Date().toISOString(),
    closesAt: new Date(Date.now() + 86_400_000).toISOString(),
  },
  blueprint: [{ difficulty: 1, count: 1 }],
  questions: [item],
  remainingOperations: 5,
  readyToApprove,
  totalRequired: 1,
  missing: [],
});

const incomplete = (): Review => ({
  ...review(question({ confirmed: true })),
  totalRequired: 3,
  missing: [{ difficulty: 2, count: 2 }],
});

const showReview = (initial: Review) =>
  render(<AiExamReview classId={3} initial={initial} onApproved={vi.fn()} onDeleted={vi.fn()} onBack={vi.fn()} />);

const sources = {
  remainingToday: 3,
  maxQuestions: 30,
  books: [
    {
      documentId: 1,
      title: 'Toán 9',
      subjectName: 'Toán',
      gradeLevel: 9,
      fullyReviewed: false,
      units: [
        { unitKey: 'bai-01', chapterTitle: 'C1', title: 'Bài 1. Phương trình', chapterNumber: 1, lessonNumber: 1, available: true },
        { unitKey: 'bai-31', chapterTitle: 'C10', title: 'Bài 31. Hình trụ', chapterNumber: 10, lessonNumber: 31, available: false },
      ],
    },
  ],
};

it('separates the solution from an example reference and explains the different data', () => {
  render(
    <AiExamReview
      classId={3}
      initial={review(question({ sourceKind: 'EXAMPLE' }))}
      onApproved={vi.fn()}
      onDeleted={vi.fn()}
      onBack={vi.fn()}
    />,
  );
  const solution = screen.getByText('Lời giải câu hỏi').closest('details');
  const reference = screen.getByText('Kiến thức/phương pháp tham khảo').closest('details');
  expect(solution).not.toBe(reference);
  expect(solution?.textContent).toContain('Giải');
  expect(solution?.textContent).not.toContain('Toán 9, trang 6');
  expect(reference?.textContent).toContain('Ví dụ tham khảo');
  expect(reference?.textContent).toContain('Toán 9, trang 6');
  expect(reference?.textContent).toContain('không phải lời giải');
});

it('uses a generic label when an old question has no source classification', () => {
  render(<AiExamReview classId={3} initial={review(question())} onApproved={vi.fn()} onDeleted={vi.fn()} onBack={vi.fn()} />);
  expect(screen.getByText('Đoạn tham khảo')).toBeTruthy();
  expect(screen.queryByText('Ví dụ tham khảo')).toBeNull();
});

it('sends the selected lesson and a blueprint that matches the total', async () => {
  vi.mocked(getAiExamSources).mockResolvedValue(sources);
  vi.mocked(generateAiExam).mockResolvedValue(review(question()));
  const onCreated = vi.fn();
  render(<AiExamWizard classId={3} lessons={[]} students={[]} onCreated={onCreated} onCancel={vi.fn()} />);

  expect(await screen.findByRole('checkbox', { name: /Bài 1\./ })).toBeTruthy();
  expect(screen.getByLabelText('Vận dụng cao')).toBeTruthy();
  expect(screen.queryByLabelText('Nâng cao')).toBeNull();
  expect(screen.getByRole<HTMLInputElement>('checkbox', { name: /Bài 31/ }).disabled).toBe(true);
  fireEvent.click(screen.getByRole('button', { name: 'Tạo đề nháp' }));
  expect(screen.getByRole('alert').textContent).toContain('tên bài kiểm tra');
  expect(generateAiExam).not.toHaveBeenCalled();

  fireEvent.change(screen.getByLabelText('Tên bài kiểm tra'), { target: { value: 'Đề AI' } });
  fireEvent.click(screen.getByRole('checkbox', { name: /Bài 1\./ }));
  fireEvent.click(screen.getByRole('button', { name: 'Tạo đề nháp' }));

  await waitFor(() => expect(onCreated).toHaveBeenCalled());
  const [classId, request, file] = vi.mocked(generateAiExam).mock.calls[0];
  expect(classId).toBe(3);
  expect(file).toBeNull();
  expect(request.unitKeys).toEqual(['bai-01']);
  expect(request.blueprint.reduce((sum, row) => sum + row.count, 0)).toBe(request.totalQuestions);
  expect(request.blueprint.every(row => row.count > 0)).toBe(true);
});

it('tells the teacher what is supported before generating', async () => {
  vi.mocked(getAiExamSources).mockResolvedValue(sources);
  render(<AiExamWizard classId={3} lessons={[]} students={[]} onCreated={vi.fn()} onCancel={vi.fn()} />);
  expect(await screen.findByRole('checkbox', { name: /Bài 1\./ })).toBeTruthy();
  expect(screen.getByText(/Chưa hỗ trợ câu tự luận/)).toBeTruthy();
  expect(screen.queryByText(/có thể không đọc được/)).toBeNull();
  fireEvent.click(screen.getByRole('radio', { name: 'Tài liệu của tôi' }));
  expect(screen.getByText(/có thể không đọc được/)).toBeTruthy();
});

it('blocks generation when the daily quota is used up', async () => {
  vi.mocked(getAiExamSources).mockResolvedValue({ ...sources, remainingToday: 0 });
  render(<AiExamWizard classId={3} lessons={[]} students={[]} onCreated={vi.fn()} onCancel={vi.fn()} />);
  expect(await screen.findByText('Còn 0 lượt hôm nay')).toBeTruthy();
  expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Tạo đề nháp' }).disabled).toBe(true);
});

it('opens an incomplete draft and fills it only when the teacher asks', async () => {
  vi.mocked(completeAiExam).mockResolvedValue({ ...review(question({ confirmed: true })), totalRequired: 1 });
  showReview(incomplete());
  expect(screen.getByText(/Đã có 1\/3 câu/)).toBeTruthy();
  expect(screen.getByText(/còn thiếu 2 câu.*2 câu thông hiểu/)).toBeTruthy();
  expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Duyệt đề' }).disabled).toBe(true);
  expect(completeAiExam).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole('button', { name: 'Tạo tiếp 2 câu' }));
  await waitFor(() => expect(screen.queryByRole('button', { name: /Tạo tiếp/ })).toBeNull());
  expect(completeAiExam).toHaveBeenCalledWith(3, 40);
});

it('keeps the questions it has when filling the draft fails', async () => {
  vi.mocked(completeAiExam).mockRejectedValue(new Error('Hết quota AI'));
  vi.mocked(getAiExamReview).mockResolvedValue(incomplete());
  showReview(incomplete());
  fireEvent.click(screen.getByRole('button', { name: 'Tạo tiếp 2 câu' }));
  expect((await screen.findByRole('alert')).textContent).toContain('Hết quota AI');
  expect(screen.getByText('Đã xác nhận')).toBeTruthy();
});

it('requires confirmation before approval and renders formulas', async () => {
  vi.mocked(confirmAiQuestion).mockResolvedValue(review(question({ confirmed: true }), true));
  vi.mocked(approveAiExam).mockResolvedValue({ ...review(question()).summary, status: 'ACTIVE' });
  const onApproved = vi.fn();
  const { container } = render(
    <AiExamReview classId={3} initial={review(question())} onApproved={onApproved} onDeleted={vi.fn()} onBack={vi.fn()} />,
  );
  expect(container.querySelector('.katex')).toBeTruthy();
  expect(screen.getByText(/Nội dung do AI tạo có thể có sai sót/)).toBeTruthy();
  const approve = screen.getByRole<HTMLButtonElement>('button', { name: 'Duyệt đề' });
  expect(approve.disabled).toBe(true);

  fireEvent.click(screen.getByRole('button', { name: 'Xác nhận câu 1' }));
  await waitFor(() => expect(approve.disabled).toBe(false));
  fireEvent.click(approve);
  await waitFor(() => expect(onApproved).toHaveBeenCalledWith('Đề AI'));
});

it('does not allow confirming a question that failed its check', () => {
  render(
    <AiExamReview
      classId={3}
      initial={review(question({ checkStatus: 'FAILED', checkMessage: 'AI giải lại ra đáp án khác' }))}
      onApproved={vi.fn()}
      onDeleted={vi.fn()}
      onBack={vi.fn()}
    />,
  );
  expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Xác nhận câu 1' }).disabled).toBe(true);
  expect(screen.getByText('AI giải lại ra đáp án khác')).toBeTruthy();
  expect(screen.getByText('Cần giáo viên xem')).toBeTruthy();
  expect(screen.getByText(/1 câu cần xem lại/)).toBeTruthy();
});

it('saves a teacher edit without AI and asks the teacher to confirm it again', async () => {
  vi.mocked(editAiQuestion).mockResolvedValue({
    ...review(question({ content: 'Câu mới', teacherEdited: true })),
    remainingOperations: 0,
  });
  showReview({ ...review(question({ confirmed: true }), true), remainingOperations: 0 });
  // Hết lượt AI vẫn sửa tay được.
  fireEvent.click(screen.getByRole('button', { name: 'Sửa' }));
  fireEvent.change(screen.getByLabelText(/Nội dung/), { target: { value: 'Câu mới' } });
  fireEvent.click(screen.getByRole('button', { name: 'Lưu' }));
  expect(await screen.findByText('Giáo viên đã sửa')).toBeTruthy();
  expect(screen.queryByText('AI giải lại: khớp')).toBeNull();
  expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Xác nhận câu 1' }).disabled).toBe(false);
  expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Duyệt đề' }).disabled).toBe(true);
  expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Sinh lại' }).disabled).toBe(true);
});

it('keeps the edit form open with the typed text when saving is refused', async () => {
  vi.mocked(editAiQuestion).mockRejectedValue(new Error('Công thức trong đáp án bị lỗi'));
  vi.mocked(getAiExamReview).mockResolvedValue(review(question()));
  showReview(review(question()));
  fireEvent.click(screen.getByRole('button', { name: 'Sửa' }));
  fireEvent.change(screen.getByLabelText(/Nội dung/), { target: { value: 'Đang sửa dở' } });
  fireEvent.click(screen.getByRole('button', { name: 'Lưu' }));
  expect((await screen.findByRole('alert')).textContent).toContain('Công thức trong đáp án bị lỗi');
  expect(screen.getByLabelText<HTMLTextAreaElement>(/Nội dung/).value).toBe('Đang sửa dở');
});
