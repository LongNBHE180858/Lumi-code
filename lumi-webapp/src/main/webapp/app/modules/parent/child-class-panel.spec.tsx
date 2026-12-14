import React from 'react';
import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import { getChildClass, getChildClasses } from 'app/shared/util/class-activity-api';
import { ChildClassPanel } from './child-class-panel';

vi.mock('app/shared/util/class-activity-api', () => ({
  getChildClass: vi.fn(),
  getChildClasses: vi.fn(),
  getParentPracticeSuggestions: vi.fn().mockResolvedValue({ questions: [] }),
  getParentPracticeAssignments: vi.fn().mockResolvedValue([]),
  createParentPracticeAssignment: vi.fn(),
}));

afterEach(cleanup);

it('renders assigned work and teacher remark without an unsupported lesson completion status', async () => {
  const classroom = { id: 4, name: 'Toán 6', instructorName: 'Giáo viên A', membershipStatus: 'ACTIVE' as const, status: 'ACTIVE' };
  vi.mocked(getChildClasses).mockResolvedValue([classroom]);
  vi.mocked(getChildClass).mockResolvedValue({
    classroom,
    lessons: [{ id: 8, title: 'Phân số', fileType: 'PDF', completed: true }],
    assignments: [{ id: 9, title: 'Ôn phân số', status: 'RETURNED', dueAt: null, score: null, feedback: 'Sửa câu 2' }],
    announcements: [],
    instructorRemark: 'Ôn lại phân số',
  });

  render(<ChildClassPanel studentId={12} selectedClassId={4} onSelect={vi.fn()} onOpenPractice={vi.fn()} />);

  expect(await screen.findByText('Ôn phân số')).toBeTruthy();
  expect(screen.queryByText('Phân số')).toBeNull();
  expect(screen.queryByText(/Bài học \(/)).toBeNull();
  expect(screen.getByText('Cần nộp lại')).toBeTruthy();
  expect(screen.getByText('Ôn lại phân số')).toBeTruthy();
  expect(getChildClasses).toHaveBeenCalledWith(12);
  expect(getChildClass).toHaveBeenCalledWith(12, 4);
});
