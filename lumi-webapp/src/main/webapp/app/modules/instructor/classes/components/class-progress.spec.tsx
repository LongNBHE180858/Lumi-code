import React from 'react';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import ClassProgress from './class-progress';
import { getClassProgress, saveStudentProgressRemark } from 'app/shared/util/class-exam-api';
import { getClassLearningProgress } from 'app/shared/util/classroom-api';

vi.mock('app/shared/util/class-exam-api', () => ({ getClassProgress: vi.fn(), saveStudentProgressRemark: vi.fn() }));
vi.mock('app/shared/util/classroom-api', () => ({
  getClassLearningProgress: vi.fn(),
  classroomError: (error: Error) => error.message,
}));

vi.mock('app/shared/util/class-activity-api', () => ({ getLessonCounts: vi.fn().mockResolvedValue([]) }));

afterEach(() => {
  cleanup();
  window.localStorage.clear();
  vi.clearAllMocks();
});

it('paginates students and resets to the first page when searching', async () => {
  vi.mocked(getClassLearningProgress).mockResolvedValue({ students: [] });
  vi.mocked(getClassProgress).mockResolvedValue({
    classAverageScore: 75,
    totalExams: 1,
    students: Array.from({ length: 10 }, (_, index) => ({
      studentId: index + 1,
      name: `Học sinh ${index + 1}`,
      completedExams: 1,
      totalExams: 1,
      averageScore: 75,
      weakTopics: [],
    })),
  });

  render(<ClassProgress classId={3} />);
  expect(await screen.findByText('Học sinh 1')).toBeTruthy();
  expect(screen.queryByText('Học sinh 9')).toBeNull();
  const pages = screen.getByRole('navigation', { name: 'Trang học sinh' });
  fireEvent.click(within(pages).getByRole('button', { name: 'Sau' }));
  expect(screen.getByText('Học sinh 9')).toBeTruthy();
  expect(screen.queryByText('Học sinh 1')).toBeNull();
  fireEvent.change(screen.getByLabelText('Tìm học sinh'), { target: { value: 'Học sinh 1' } });
  expect(screen.getByText('Học sinh 1')).toBeTruthy();
  expect(screen.getByText('Học sinh 10')).toBeTruthy();
});

it('shows only weak topics and their aggregates in the progress detail', async () => {
  vi.mocked(getClassLearningProgress).mockResolvedValue({ students: [] });
  vi.mocked(getClassProgress).mockResolvedValue({
    classAverageScore: 40,
    totalExams: 2,
    students: [
      {
        studentId: 11,
        name: 'An',
        completedExams: 2,
        totalExams: 2,
        averageScore: 40,
        weakTopics: [{ topic: 'Phân số', correctCount: 2, totalCount: 5 }],
      },
    ],
  });

  render(<ClassProgress classId={3} />);
  fireEvent.click(await screen.findByText('Xem chủ đề cần ôn và ghi nhận xét'));
  expect(screen.getByText('Phân số')).toBeTruthy();
  expect(screen.getByText(/Đúng 2\/5 câu/)).toBeTruthy();
  expect(screen.queryByText('Câu cần xem lại')).toBeNull();
  expect(screen.queryByLabelText('Lọc theo bài kiểm tra')).toBeNull();
});

it('shows completion rate, filters students needing support and saves a remark to the server', async () => {
  vi.mocked(getClassLearningProgress).mockResolvedValue({ students: [] });
  vi.mocked(getClassProgress).mockResolvedValue({
    classAverageScore: 70,
    totalExams: 2,
    students: [
      {
        studentId: 11,
        name: 'An',
        completedExams: 1,
        totalExams: 2,
        averageScore: 40,
        weakTopics: [{ topic: 'Phân số', correctCount: 0, totalCount: 1 }],
      },
      { studentId: 12, name: 'Bình', completedExams: 2, totalExams: 2, averageScore: 100, weakTopics: [] },
    ],
  });
  vi.mocked(saveStudentProgressRemark).mockResolvedValue({
    studentId: 11,
    remark: 'Ôn lại phân số.',
    updatedAt: '2026-11-30T02:50:00Z',
  });

  render(<ClassProgress classId={3} />);
  expect(await screen.findByText('75%')).toBeTruthy();
  fireEvent.click(screen.getByLabelText('Chỉ xem học sinh cần hỗ trợ'));
  expect(screen.getByText('An')).toBeTruthy();
  expect(screen.queryByText('Bình')).toBeNull();
  fireEvent.click(screen.getByText('Xem chủ đề cần ôn và ghi nhận xét'));
  expect(screen.getByText('Phân số')).toBeTruthy();
  fireEvent.change(screen.getByLabelText('Nhận xét về kết quả học tập'), { target: { value: 'Ôn lại phân số.' } });
  fireEvent.click(screen.getByRole('button', { name: 'Lưu nhận xét' }));
  await waitFor(() => expect(saveStudentProgressRemark).toHaveBeenCalledWith(3, 11, 'Ôn lại phân số.'));
  expect(await screen.findByText('Đã lưu và gửi nhận xét tới học sinh.')).toBeTruthy();
});

it('explains why a student with a weak topic needs support', async () => {
  vi.mocked(getClassLearningProgress).mockResolvedValue({ students: [] });
  vi.mocked(getClassProgress).mockResolvedValue({
    classAverageScore: 80,
    totalExams: 1,
    students: [
      {
        studentId: 11,
        name: 'An',
        completedExams: 1,
        totalExams: 1,
        averageScore: 80,
        weakTopics: [{ topic: 'Phân số', correctCount: 0, totalCount: 3 }],
      },
    ],
  });

  render(<ClassProgress classId={3} />);
  expect(await screen.findByText('An')).toBeTruthy();
  fireEvent.click(screen.getByLabelText('Chỉ xem học sinh cần hỗ trợ'));
  expect(screen.getByText('An')).toBeTruthy();
});
