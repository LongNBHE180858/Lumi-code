import React from 'react';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import ClassExams from './class-exams';
import { getAiExamSources } from 'app/modules/instructor/classes/ai-exam/ai-exam.api';
import { getInstructorExams } from 'app/shared/util/class-exam-api';
import { getInstructorClassMembers } from 'app/shared/util/classroom-api';
import { getQuestionBanks } from 'app/shared/util/question-bank-api';

vi.mock('app/shared/util/classroom-api', () => ({
  classroomError: (error: Error) => error.message,
  getInstructorClassMembers: vi.fn(),
}));
vi.mock('app/shared/util/class-exam-api', () => ({
  createExamFromMatrix: vi.fn(),
  generateExamPreview: vi.fn(),
  getInstructorExams: vi.fn(),
  updateClassExamStatus: vi.fn(),
}));
vi.mock('app/shared/util/question-bank-api', () => ({ getBankTopics: vi.fn(), getQuestionBanks: vi.fn() }));
vi.mock('app/modules/instructor/classes/ai-exam/ai-exam.api', () => ({ getAiExamSources: vi.fn(), getAiExamReview: vi.fn() }));

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it('shows the matrix introduction everywhere except on the AI screens', async () => {
  vi.mocked(getInstructorClassMembers).mockResolvedValue({
    items: [],
    page: 0,
    totalPages: 1,
    totalElements: 0,
    activeCount: 0,
    pendingCount: 0,
  });
  vi.mocked(getQuestionBanks).mockResolvedValue([]);
  vi.mocked(getInstructorExams).mockResolvedValue([]);
  vi.mocked(getAiExamSources).mockResolvedValue({ books: [], remainingToday: 1, maxQuestions: 30 });
  const heading = { name: 'Bài kiểm tra theo ma trận' };
  render(<ClassExams classId={3} lessons={[]} />);
  expect(screen.getByRole('heading', heading)).toBeTruthy();

  fireEvent.click(screen.getByRole('button', { name: 'Tạo đề bằng AI' }));
  expect(await screen.findByText('Còn 1 lượt hôm nay')).toBeTruthy();
  expect(screen.queryByRole('heading', heading)).toBeNull();

  fireEvent.click(screen.getByRole('button', { name: 'Hủy' }));
  expect(screen.getByRole('heading', heading)).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: '+ Tạo bài kiểm tra từ ma trận' }));
  expect(screen.getByRole('heading', heading)).toBeTruthy();
  expect(screen.queryByRole('button', { name: 'Tạo đề bằng AI' })).toBeNull();
});
