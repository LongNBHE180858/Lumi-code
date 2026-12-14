import React from 'react';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import ClassStudentsTab from './class-students-tab';
import { getLessonCounts } from 'app/shared/util/class-activity-api';
import { getClassLearningProgress, getInstructorClassMembers } from 'app/shared/util/classroom-api';
import { getClassProgress, saveStudentProgressRemark } from 'app/shared/util/class-exam-api';

vi.mock('app/shared/util/class-activity-api', () => ({
  getLessonCounts: vi.fn(),
  inviteToClass: vi.fn(),
}));
vi.mock('app/shared/util/classroom-api', () => ({
  approveClassMember: vi.fn(),
  classroomError: (error: Error) => error.message,
  getClassLearningProgress: vi.fn(),
  getInstructorClassMembers: vi.fn(),
  rejectClassMember: vi.fn(),
  removeClassMember: vi.fn(),
}));
vi.mock('app/shared/util/class-exam-api', () => ({
  getClassProgress: vi.fn(),
  saveStudentProgressRemark: vi.fn(),
}));

beforeEach(() => {
  vi.mocked(getInstructorClassMembers).mockResolvedValue({
    items: [
      { id: 1, studentId: 101, name: 'Nguyễn An', email: 'an@example.com', status: 'ACTIVE', joinedAt: '2026-11-01T00:00:00Z' },
      { id: 2, studentId: 102, name: 'Trần Bình', email: 'binh@example.com', status: 'PENDING', joinedAt: null },
    ],
    page: 0,
    totalPages: 1,
    totalElements: 2,
    activeCount: 1,
    pendingCount: 1,
  });
  vi.mocked(getClassProgress).mockResolvedValue({
    classAverageScore: 80,
    totalExams: 2,
    students: [
      {
        studentId: 101,
        name: 'Nguyễn An',
        completedExams: 1,
        totalExams: 2,
        averageScore: 85,
        weakTopics: [{ topic: 'Căn thức', correctCount: 1, totalCount: 3 }],
        instructorRemark: 'Chăm chỉ',
        remarkUpdatedAt: null,
      },
    ],
  });
  vi.mocked(getClassLearningProgress).mockResolvedValue({
    students: [{ studentId: 101, submittedAssignments: 2, totalAssignments: 3 } as any],
  });
  vi.mocked(getLessonCounts).mockResolvedValue([{ studentId: 101, completedLessons: 3, totalLessons: 4 }]);
  vi.mocked(saveStudentProgressRemark).mockResolvedValue({
    studentId: 101,
    remark: 'Tiến bộ rõ rệt',
    updatedAt: '2026-12-08T00:00:00Z',
  });
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it('filters students, opens detail drawer, saves remark, and assigns a personal exam', async () => {
  const onAssign = vi.fn();
  render(<ClassStudentsTab classId={9} joinCode="TOAN9A" onAssignPersonalExam={onAssign} />);

  expect(await screen.findByText('Nguyễn An')).toBeTruthy();
  expect(screen.getByText('Trần Bình')).toBeTruthy();

  fireEvent.change(screen.getByLabelText('Tìm học sinh'), { target: { value: 'Nguyễn An' } });
  expect(screen.queryByText('Trần Bình')).toBeNull();

  fireEvent.click(screen.getByRole('button', { name: 'Chi tiết →' }));
  const drawer = screen.getByRole('dialog', { name: 'Hồ sơ Nguyễn An' });
  expect(within(drawer).getByText('Căn thức')).toBeTruthy();
  expect(within(drawer).getByText('85%')).toBeTruthy();

  fireEvent.change(within(drawer).getByLabelText('Nhận xét của giáo viên'), { target: { value: 'Tiến bộ rõ rệt' } });
  fireEvent.click(within(drawer).getByRole('button', { name: 'Lưu nhận xét' }));
  await waitFor(() => expect(saveStudentProgressRemark).toHaveBeenCalledWith(9, 101, 'Tiến bộ rõ rệt'));

  fireEvent.click(within(drawer).getByRole('button', { name: '+ Giao bài kiểm tra riêng' }));
  expect(onAssign).toHaveBeenCalledWith(101);
});
