import React from 'react';
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, expect, it, vi } from 'vitest';
import {
  createParentClassLinkCode,
  createParentPracticeAssignment,
  getChildClass,
  getChildClasses,
  getParentPracticeAssignments,
  getParentPracticeSuggestions,
} from 'app/shared/util/class-activity-api';
import { getParentMonitoring, updateMonitoringConsent } from 'app/shared/util/class-exam-api';
import ParentDashboard from './parent-dashboard';

vi.mock('app/shared/util/class-activity-api', () => ({
  createParentClassLinkCode: vi.fn(),
  getChildClasses: vi.fn(),
  getChildClass: vi.fn(),
  getParentPracticeAssignments: vi.fn(),
  getParentPracticeSuggestions: vi.fn(),
  createParentPracticeAssignment: vi.fn(),
}));
vi.mock('app/shared/util/class-exam-api', () => ({ getParentMonitoring: vi.fn(), updateMonitoringConsent: vi.fn() }));

afterEach(cleanup);

it('opens a separate practice view and combines the requested counts from multiple topics', async () => {
  const classroom = { id: 4, name: 'Toán 6', instructorName: 'Giáo viên An', membershipStatus: 'ACTIVE' as const, status: 'ACTIVE' };
  vi.mocked(getChildClasses).mockResolvedValue([classroom]);
  vi.mocked(getChildClass).mockResolvedValue({ classroom, lessons: [], assignments: [], announcements: [], instructorRemark: null });
  vi.mocked(getParentMonitoring).mockResolvedValue({
    children: [
      { studentId: 12, studentName: 'Gia Hân', studentEmail: null, totalAttempts: 0, totalViolations: 0, lockedAttempts: 0, attempts: [] },
    ],
  });
  vi.mocked(getParentPracticeAssignments).mockResolvedValue([]);
  const question = (questionId: number, knowledgeNodeId: number, knowledgeNodeName: string) => ({
    questionId,
    knowledgeNodeId,
    knowledgeNodeName,
  });
  vi.mocked(getParentPracticeSuggestions).mockResolvedValue({
    questions: [
      question(10, 1, 'Quy đồng'),
      question(11, 2, 'So sánh'),
      ...Array.from({ length: 29 }, (_, id) => question(100 + id, 2, 'So sánh')),
    ],
  });
  vi.mocked(createParentPracticeAssignment).mockResolvedValue({
    assignmentId: 5,
    examId: 6,
    title: 'Bài luyện tổng hợp',
    questionCount: 2,
    durationMinutes: 30,
    dueAt: null,
    createdAt: '',
    status: 'NOT_STARTED',
    score: null,
    latestAttemptId: null,
    submittedAt: null,
  });

  render(
    <MemoryRouter initialEntries={['/parent?studentId=12&classId=4']}>
      <ParentDashboard />
    </MemoryRouter>,
  );
  const open = await screen.findByRole('button', { name: 'Giao bài luyện cho con' });
  expect(screen.queryByRole('heading', { name: 'Chọn chủ đề và số câu' })).toBeNull();
  fireEvent.click(open);
  fireEvent.change(await screen.findByLabelText('Chủ đề 1'), { target: { value: '1' } });
  expect(within(screen.getByLabelText('Số câu dòng 1')).queryByRole('option', { name: '2' })).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: 'Thêm chủ đề' }));
  const secondTopic = screen.getByLabelText('Chủ đề 2');
  expect((within(secondTopic).getByRole('option', { name: /Quy đồng/ }) as HTMLOptionElement).disabled).toBe(true);
  fireEvent.change(secondTopic, { target: { value: '2' } });
  const secondCount = within(screen.getByLabelText('Số câu dòng 2'));
  expect(secondCount.getByRole('option', { name: '29' })).toBeTruthy();
  expect(secondCount.queryByRole('option', { name: '30' })).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: 'Giao bài (2 câu)' }));
  expect(await screen.findByRole('heading', { name: 'Bài luyện đã giao' })).toBeTruthy();
  expect(createParentPracticeAssignment).toHaveBeenCalledWith(12, 4, {
    title: 'Bài luyện tổng hợp',
    questionIds: [10, 11],
    durationMinutes: 30,
    dueAt: null,
  });
});

it('lets a linked parent grant and withdraw monitoring consent for the selected child', async () => {
  const consent = { linkId: 7, granted: false, canGrant: true, version: 'v1', notice: 'Nội dung test giám sát' };
  const child = {
    studentId: 12,
    studentName: 'Gia Hân',
    studentEmail: null,
    totalAttempts: 0,
    totalViolations: 0,
    lockedAttempts: 0,
    attempts: [],
  };
  let latestConsent = consent;
  vi.mocked(getParentMonitoring).mockImplementation(async () => ({ children: [{ ...child, monitoringConsent: latestConsent }] }));
  vi.mocked(updateMonitoringConsent).mockImplementation(async (current, grant) => (latestConsent = { ...current, granted: grant }));
  render(
    <MemoryRouter initialEntries={['/parent?tab=monitoring']}>
      <ParentDashboard />
    </MemoryRouter>,
  );

  expect(await screen.findByText(consent.notice)).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Đồng ý giám sát' }));
  expect(vi.mocked(updateMonitoringConsent)).toHaveBeenCalledWith(consent, true);
  fireEvent.click(await screen.findByRole('button', { name: 'Thu hồi đồng ý' }));
  expect(await screen.findByText('Chưa đồng ý giám sát')).toBeTruthy();
  expect(vi.mocked(updateMonitoringConsent)).toHaveBeenCalledWith({ ...consent, granted: true }, false);
});

it('keeps classes, results and the link form in separate views', async () => {
  vi.mocked(getChildClasses).mockResolvedValue([
    { id: 4, name: 'Toán 6', instructorName: 'Giáo viên An', membershipStatus: 'ACTIVE', status: 'ACTIVE' },
  ]);
  vi.mocked(getParentMonitoring).mockResolvedValue({
    children: [
      {
        studentId: 12,
        studentName: 'Gia Hân',
        studentEmail: null,
        totalAttempts: 1,
        totalViolations: 0,
        lockedAttempts: 0,
        attempts: [
          {
            attemptId: 1,
            classId: 4,
            className: 'Toán 6',
            examId: 2,
            examTitle: 'Kiểm tra phân số',
            status: 'SUBMITTED',
            score: 85,
            instructorFeedback: null,
            monitoringStatus: 'NORMAL',
            violationCount: 0,
            events: [],
            startTime: null,
            submittedAt: null,
          },
        ],
      },
    ],
  });
  vi.mocked(createParentClassLinkCode).mockResolvedValue({ code: 'sample-link-code', expiresAt: '2099-01-01T00:00:00Z' });

  render(
    <MemoryRouter initialEntries={['/parent']}>
      <ParentDashboard />
    </MemoryRouter>,
  );
  expect(await screen.findByRole('button', { name: 'Xem lớp Toán 6' })).toBeTruthy();
  expect(screen.queryByRole('heading', { name: 'Kiểm tra phân số' })).toBeNull();

  fireEvent.click(screen.getByRole('link', { name: 'Kết quả kiểm tra' }));
  expect(await screen.findByRole('heading', { name: 'Kiểm tra phân số' })).toBeTruthy();
  expect(screen.queryByRole('button', { name: 'Xem lớp Toán 6' })).toBeNull();

  fireEvent.click(screen.getByRole('link', { name: 'Liên kết con' }));
  fireEvent.click(screen.getByRole('button', { name: 'Tạo mã liên kết' }));
  expect(((await screen.findByLabelText('Mã liên kết')) as HTMLInputElement).value).toBe('sample-link-code');
  expect(screen.queryByRole('heading', { name: 'Kiểm tra phân số' })).toBeNull();
});
