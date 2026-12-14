import React from 'react';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import MyCourseReviewBox from './my-course-review';
import type { MyCourseReview } from './course-detail.model';
import { useMyCourseReview } from './use-my-course-review';

vi.mock('./use-my-course-review', () => ({ useMyCourseReview: vi.fn() }));

const review = (changes: Partial<MyCourseReview> = {}): MyCourseReview => ({
  eligible: true,
  reason: null,
  progressPercent: 40,
  requiredPercent: 20,
  rating: null,
  content: null,
  updatedAt: null,
  ...changes,
});

const save = vi.fn();
const reload = vi.fn();

const mockReview = (changes: Partial<ReturnType<typeof useMyCourseReview>>) =>
  vi.mocked(useMyCourseReview).mockReturnValue({
    data: null,
    error: null,
    loading: false,
    saving: false,
    saveError: null,
    save,
    reload,
    ...changes,
  });

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it('explains why a student cannot review yet', () => {
  mockReview({
    data: review({ eligible: false, reason: 'Hoàn thành ít nhất 20% bài học để đánh giá (hiện tại 12.5%).', progressPercent: 12.5 }),
  });

  render(<MyCourseReviewBox courseId={5} onSaved={vi.fn()} />);

  expect(screen.getByText(/Hoàn thành ít nhất 20% bài học/)).toBeTruthy();
  expect(screen.getByText('Tiến độ: 12.5% / 20%')).toBeTruthy();
  expect(screen.queryByRole('button', { name: 'Gửi đánh giá' })).toBeNull();
});

it('sends the chosen stars and comment, then refreshes the review list', async () => {
  const onSaved = vi.fn();
  save.mockResolvedValue(true);
  mockReview({ data: review() });

  render(<MyCourseReviewBox courseId={5} onSaved={onSaved} />);

  const submit = screen.getByRole('button', { name: 'Gửi đánh giá' }) as HTMLButtonElement;
  expect(submit.disabled).toBe(true);
  fireEvent.click(screen.getByLabelText('4 sao'));
  fireEvent.change(screen.getByRole('textbox'), { target: { value: '  Bài giảng dễ hiểu  ' } });
  fireEvent.click(submit);

  await waitFor(() => expect(onSaved).toHaveBeenCalledTimes(1));
  expect(save).toHaveBeenCalledWith({ rating: 4, content: 'Bài giảng dễ hiểu' });
  expect(screen.getByText('Đã lưu đánh giá của bạn.')).toBeTruthy();
});

it('fills in an existing review for editing', () => {
  mockReview({ data: review({ rating: 5, content: 'Rất hay', updatedAt: '2026-12-01T01:00:00Z' }) });

  render(<MyCourseReviewBox courseId={5} onSaved={vi.fn()} />);

  expect((screen.getByLabelText('5 sao') as HTMLInputElement).checked).toBe(true);
  expect((screen.getByRole('textbox') as HTMLTextAreaElement).value).toBe('Rất hay');
  expect(screen.getByRole('button', { name: 'Cập nhật đánh giá' })).toBeTruthy();
});

it('shows save and load errors', () => {
  mockReview({ data: review(), saveError: 'Bạn cần có quyền học khóa này để đánh giá.' });
  render(<MyCourseReviewBox courseId={5} onSaved={vi.fn()} />);
  expect(screen.getByRole('alert').textContent).toContain('Bạn cần có quyền học khóa này để đánh giá.');
  cleanup();

  mockReview({ error: 'Không tải được đánh giá của bạn.' });
  render(<MyCourseReviewBox courseId={5} onSaved={vi.fn()} />);
  fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }));
  expect(reload).toHaveBeenCalledTimes(1);
});
