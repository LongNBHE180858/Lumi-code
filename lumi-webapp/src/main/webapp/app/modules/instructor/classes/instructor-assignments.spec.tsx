import React from 'react';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, expect, it, vi } from 'vitest';
import { createClassTask, getInstructorClassroom, type Classroom } from 'app/shared/util/classroom-api';
import { InstructorAssignmentList, InstructorAssignmentPage } from './instructor-assignments';

vi.mock('app/shared/util/classroom-api', () => ({
  classroomError: (error: Error) => error.message,
  getInstructorClassroom: vi.fn(),
  createClassTask: vi.fn(),
}));
vi.mock('app/shared/util/class-activity-api', () => ({ updateClassTask: vi.fn(), withdrawClassTask: vi.fn() }));
vi.mock('./components/class-assignment-review', () => ({ default: () => <h2>Danh sách bài nộp</h2> }));
vi.mock('app/shared/components/classroom-media-preview', () => ({ default: () => null }));

afterEach(cleanup);

it('navigates between the list, review, and create screens', async () => {
  const room: Classroom = {
    id: 7,
    name: 'Toán 9A',
    description: null,
    joinCode: null,
    students: [],
    lessons: [],
    assignments: [{ id: 9, title: 'Ôn căn thức', instructions: 'Làm bài 1', dueAt: null, status: 'PUBLISHED' }],
  };
  vi.mocked(getInstructorClassroom).mockResolvedValue(room);
  vi.mocked(createClassTask).mockResolvedValue(room.assignments[0]);
  render(
    <MemoryRouter initialEntries={['/instructor/classes/7?tab=assignments']}>
      <Routes>
        <Route
          path="/instructor/classes/:id"
          element={<InstructorAssignmentList classId={7} tasks={room.assignments} onRefresh={vi.fn()} />}
        />
        <Route path="/instructor/classes/:id/assignments/new" element={<InstructorAssignmentPage mode="new" />} />
        <Route path="/instructor/classes/:id/assignments/:assignmentId" element={<InstructorAssignmentPage mode="review" />} />
      </Routes>
    </MemoryRouter>,
  );
  fireEvent.click(screen.getByRole('link', { name: 'Xem bài nộp' }));
  expect(await screen.findByRole('heading', { name: 'Danh sách bài nộp' })).toBeTruthy();
  expect(screen.queryByRole('heading', { name: 'Bài đã giao' })).toBeNull();
  fireEvent.click(screen.getByRole('link', { name: /Bài đã giao/ }));
  fireEvent.click(screen.getByRole('link', { name: /Thêm bài tập/ }));
  fireEvent.change(await screen.findByLabelText('Tên bài tập'), { target: { value: 'Ôn phân số' } });
  fireEvent.click(screen.getByRole('button', { name: 'Giao cho cả lớp' }));
  await waitFor(() => expect(createClassTask).toHaveBeenCalledWith(7, { title: 'Ôn phân số', instructions: '', dueAt: null }, null));
  expect(await screen.findByRole('heading', { name: 'Bài đã giao' })).toBeTruthy();
});
