import React from 'react';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import * as api from './course-exam.api';
import { CourseExamAnswerQueue, ExamDraftConflict, examDraftStore, type ExamDraft, type ExamDraftStore } from './course-exam-draft';
import { CourseExamInfo } from './course-exam-overview';
import CourseExamTake from './course-exam-take';
import CourseExamResult from './course-exam-result';
import LessonExams from './lesson-exams';
import LearningCurriculum from '../course-learning/components/learning-curriculum';
import type { CourseExamAttempt, CourseExamOverview, CourseExamResult as Result } from './course-exam.model';
import type { CourseLearning } from '../course-learning/course-learning.model';

vi.mock('app/config/store', () => ({ useAppSelector: () => 42 }));
vi.mock('./course-exam.api', async importOriginal => ({
  ...(await importOriginal<typeof import('./course-exam.api')>()),
  getCourseExam: vi.fn(),
  startCourseExam: vi.fn(),
  saveCourseExamAnswer: vi.fn(),
  submitCourseExam: vi.fn(),
  getCourseExamResult: vi.fn(),
}));
vi.mock('./course-exam-draft', async importOriginal => ({
  ...(await importOriginal<typeof import('./course-exam-draft')>()),
  examDraftStore: vi.fn(),
}));

const attempt: CourseExamAttempt = {
  courseId: 1,
  examId: 2,
  attemptId: 3,
  title: 'Kiểm tra phân số',
  status: 'IN_PROGRESS',
  deadlineAt: '2099-01-01T00:30:00Z',
  serverTime: '2099-01-01T00:00:00Z',
  rowVersion: 0,
  questions: [
    {
      id: 10,
      content: '1 + 1 = ?',
      score: 5,
      options: [
        { id: 11, content: '2' },
        { id: 12, content: '3' },
      ],
    },
    {
      id: 20,
      content: '2 + 2 = ?',
      score: 5,
      options: [
        { id: 21, content: '4' },
        { id: 22, content: '5' },
      ],
    },
  ],
  savedAnswers: [],
};
const best = {
  attemptId: 4,
  earnedScore: 8,
  totalScore: 10,
  scorePercent: 80,
  passPercent: 60,
  passed: true,
  submittedAt: '2026-11-22T00:00:00Z',
};
const overview: CourseExamOverview = {
  courseId: 1,
  examId: 2,
  title: attempt.title,
  assessmentType: 'EXAM',
  questionCount: 2,
  durationMinutes: 30,
  passScore: 60,
  maxAttempts: null,
  remainingAttempts: null,
  usedAttempts: 1,
  opensAt: null,
  closesAt: null,
  inProgressAttemptId: 3,
  deadlineAt: attempt.deadlineAt,
  serverTime: attempt.serverTime,
  canStart: false,
  canResume: true,
  blockReason: null,
  hasPassed: true,
  completedAttempts: 1,
  bestAttempt: best,
  latestAttempt: best,
};
const result: Result = {
  courseId: 1,
  examId: 2,
  attemptId: 3,
  title: attempt.title,
  status: 'SUBMITTED',
  submittedAt: '2026-11-22T00:00:00Z',
  totalQuestions: 1,
  earnedScore: 0,
  totalScore: 10,
  scorePercent: 0,
  passPercent: 60,
  passed: false,
  resultAvailable: true,
  answersAvailable: true,
  hasPassed: true,
  completedAttempts: 2,
  bestAttempt: best,
  latestAttempt: { ...best, attemptId: 3, earnedScore: 0, scorePercent: 0, passed: false },
  feedback: [
    {
      questionId: 10,
      content: '1 + 1 = ?',
      maxScore: 10,
      earnedScore: 0,
      options: attempt.questions[0].options,
      selectedOptionId: 12,
      correctOptionId: 11,
      isCorrect: false,
      explanation: 'Một cộng một bằng hai.',
    },
  ],
};
const memoryStore = (initial?: ExamDraft): ExamDraftStore => {
  let draft = initial;
  return {
    read: vi.fn(() => Promise.resolve(draft)),
    write: vi.fn(value => {
      draft = structuredClone(value);
      return Promise.resolve();
    }),
    clear: vi.fn(() => {
      draft = undefined;
      return Promise.resolve();
    }),
  };
};
const deferred = <T,>() => {
  let resolve!: (value: T) => void;
  let reject!: (reason?: unknown) => void;
  const promise = new Promise<T>((done, fail) => {
    resolve = done;
    reject = fail;
  });
  return { promise, resolve, reject };
};
const saved = (questionId: number, optionId: number | null, rowVersion: number) => ({
  attemptId: 3,
  questionId,
  optionId,
  rowVersion,
  deadlineAt: attempt.deadlineAt,
  serverTime: attempt.serverTime,
});

beforeEach(() => {
  vi.mocked(api.getCourseExam).mockResolvedValue(overview);
  vi.mocked(api.startCourseExam).mockResolvedValue(attempt);
  vi.mocked(api.getCourseExamResult).mockResolvedValue(result);
  vi.mocked(api.saveCourseExamAnswer).mockImplementation((_course, _exam, _attempt, questionId, optionId, version) =>
    Promise.resolve(saved(questionId, optionId, version + 1)),
  );
  vi.mocked(api.submitCourseExam).mockResolvedValue({ attemptId: 3 });
  vi.mocked(examDraftStore).mockReturnValue(memoryStore());
  vi.stubGlobal(
    'confirm',
    vi.fn(() => true),
  );
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.clearAllMocks();
  vi.unstubAllGlobals();
});

describe('Hàng đợi đáp án course', () => {
  it('lưu cục bộ trước khi gửi và tuần tự dùng version mới nhất khi chọn nhanh', async () => {
    const store = memoryStore();
    const first = deferred<ReturnType<typeof saved>>();
    const send = vi
      .fn()
      .mockImplementationOnce(() => first.promise)
      .mockImplementation((questionId, optionId, version) => Promise.resolve(saved(questionId, optionId, version + 1)));
    const queue = new CourseExamAnswerQueue(attempt, store, send, () => true, vi.fn());
    await queue.select(10, 11);
    expect(store.write).toHaveBeenCalledWith({ rowVersion: 0, pending: { 10: 11 } });
    const syncing = queue.flush();
    await waitFor(() => expect(send).toHaveBeenCalledWith(10, 11, 0));
    await queue.select(10, 12);
    await queue.select(20, 21);
    expect(send).toHaveBeenCalledTimes(1);
    first.resolve(saved(10, 11, 1));
    await syncing;
    expect(send.mock.calls).toEqual([
      [10, 11, 0],
      [10, 12, 1],
      [20, 21, 2],
    ]);
    expect(queue.rowVersion).toBe(3);
    expect(queue.pending).toEqual({});
  });

  it('giữ đáp án khi mất mạng và khôi phục để đồng bộ sau khi tải lại', async () => {
    const store = memoryStore();
    const queue = new CourseExamAnswerQueue(attempt, store, vi.fn().mockRejectedValue(new Error('offline')), () => true, vi.fn());
    await queue.select(10, 12);
    await expect(queue.flush()).rejects.toThrow('offline');
    const send = vi.fn((questionId, optionId, version) => Promise.resolve(saved(questionId, optionId, version + 1)));
    const recovered = new CourseExamAnswerQueue(attempt, store, send, () => true, vi.fn());
    expect(await recovered.restore()).toEqual({ 10: 12 });
    await recovered.flush();
    expect(send).toHaveBeenCalledWith(10, 12, 0);
  });

  it('không phát lại bản nháp cũ nếu version trên máy chủ đã đổi', async () => {
    const send = vi.fn();
    const queue = new CourseExamAnswerQueue(
      { ...attempt, rowVersion: 2 },
      memoryStore({ rowVersion: 1, pending: { 10: 12 } }),
      send,
      () => true,
      vi.fn(),
    );
    await expect(queue.restore()).rejects.toBeInstanceOf(ExamDraftConflict);
    await expect(queue.flush()).rejects.toBeInstanceOf(ExamDraftConflict);
    expect(send).not.toHaveBeenCalled();
  });

  it('gửi null khi bỏ lựa chọn và không gửi đáp án mới sau deadline', async () => {
    let canSave = true;
    const send = vi.fn((questionId, optionId, version) => Promise.resolve(saved(questionId, optionId, version + 1)));
    const queue = new CourseExamAnswerQueue(attempt, memoryStore(), send, () => canSave, vi.fn());
    await queue.select(10, null);
    await queue.flush();
    expect(send).toHaveBeenCalledWith(10, null, 0);
    await queue.select(20, 21);
    canSave = false;
    await expect(queue.flush()).rejects.toThrow('Đã hết giờ');
    expect(send).toHaveBeenCalledTimes(1);
    expect(queue.pending).toEqual({ 20: 21 });
  });

  it('không gửi lên BE nếu lưu IndexedDB thất bại', async () => {
    const store = memoryStore();
    vi.mocked(store.write).mockRejectedValue(new Error('storage full'));
    const send = vi.fn();
    const queue = new CourseExamAnswerQueue(attempt, store, send, () => true, vi.fn());
    await expect(queue.select(10, 11)).rejects.toThrow('storage full');
    await expect(queue.flush()).rejects.toThrow('storage full');
    expect(send).not.toHaveBeenCalled();
  });
});

it('thông tin đề hiển thị quy tắc làm lại đến khi đạt và tiếp tục lượt đang làm', async () => {
  render(
    <MemoryRouter>
      <CourseExamInfo courseId={1} examId={2} lessonId={9} />
    </MemoryRouter>,
  );
  expect(await screen.findByText('Được làm lại đến khi đạt')).toBeTruthy();
  expect(screen.getByText('8/10 (80%)')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Tiếp tục làm bài' }));
  await waitFor(() => expect(api.startCourseExam).toHaveBeenCalledWith(1, 2));
});

it('đã từng đạt thì ẩn nút làm lại và vẫn cho xem kết quả', async () => {
  vi.mocked(api.getCourseExam).mockResolvedValue({
    ...overview,
    hasPassed: true,
    inProgressAttemptId: null,
    canResume: false,
    canStart: false,
    blockReason: 'Bạn đã đạt bài kiểm tra này, không thể tạo lượt làm mới.',
  });
  render(
    <MemoryRouter>
      <CourseExamInfo courseId={1} examId={2} />
    </MemoryRouter>,
  );
  await screen.findByText('✓ Đã đạt bài kiểm tra');
  expect(screen.queryByRole('button', { name: /Làm lại|Bắt đầu|Tiếp tục/ })).toBeNull();
  expect(screen.getByRole('link', { name: 'Xem kết quả gần nhất' })).toBeTruthy();
  expect(api.startCourseExam).not.toHaveBeenCalled();
});

it('không cho bắt đầu khi BE báo đề đang bị chặn', async () => {
  vi.mocked(api.getCourseExam).mockResolvedValue({
    ...overview,
    hasPassed: false,
    canResume: false,
    canStart: false,
    blockReason: 'Bài kiểm tra chưa đến giờ mở.',
  });
  render(
    <MemoryRouter>
      <CourseExamInfo courseId={1} examId={2} />
    </MemoryRouter>,
  );
  expect(await screen.findByText('Bài kiểm tra chưa đến giờ mở.')).toBeTruthy();
  expect((screen.getByRole('button', { name: 'Làm lại bài kiểm tra' }) as HTMLButtonElement).disabled).toBe(true);
});

it('cho chọn nhiều đề trong một bài và không gọi API khi danh sách rỗng', async () => {
  const view = render(
    <MemoryRouter>
      <LessonExams courseId={1} lessonId={9} exams={[]} />
    </MemoryRouter>,
  );
  expect(screen.getByText('Bài học chưa có bài kiểm tra được công bố.')).toBeTruthy();
  expect(api.getCourseExam).not.toHaveBeenCalled();
  const exam = {
    id: 2,
    title: 'Đề A',
    assessmentType: 'EXAM',
    questionCount: 2,
    durationMinutes: 30,
    passScore: 60,
    maxAttempts: null,
    opensAt: null,
    closesAt: null,
  };
  view.rerender(
    <MemoryRouter>
      <LessonExams courseId={1} lessonId={9} exams={[exam, { ...exam, id: 5, title: 'Đề B' }]} />
    </MemoryRouter>,
  );
  await screen.findByText('Được làm lại đến khi đạt');
  fireEvent.change(screen.getByRole('combobox', { name: 'Bài kiểm tra' }), { target: { value: '5' } });
  await waitFor(() => expect(api.getCourseExam).toHaveBeenLastCalledWith(1, 5, expect.any(AbortSignal)));
});

const takeView = () =>
  render(
    <MemoryRouter initialEntries={['/courses/1/exams/2/attempts/3/take?lessonId=9']}>
      <Routes>
        <Route path="/courses/:courseId/exams/:examId/attempts/:attemptId/take" element={<CourseExamTake />} />
        <Route path="/student/courses/:courseId/exams/:examId/attempts/:attemptId/result" element={<p>Trang kết quả</p>} />
      </Routes>
    </MemoryRouter>,
  );

it('khôi phục đáp án, giữ lựa chọn khi chuyển câu và chờ lưu xong trước khi nộp', async () => {
  vi.mocked(api.startCourseExam).mockResolvedValue({ ...attempt, savedAnswers: [{ questionId: 10, optionId: 11 }] });
  const saving = deferred<ReturnType<typeof saved>>();
  vi.mocked(api.saveCourseExamAnswer).mockReturnValue(saving.promise);
  takeView();
  const option = await screen.findByRole('radio', { name: 'B. 3' });
  await waitFor(() => expect((option as HTMLInputElement).disabled).toBe(false));
  expect((screen.getByRole('radio', { name: 'A. 2' }) as HTMLInputElement).checked).toBe(true);
  fireEvent.click(option);
  await waitFor(() => expect(api.saveCourseExamAnswer).toHaveBeenCalledWith(1, 2, 3, 10, 12, 0));
  fireEvent.click(screen.getByRole('button', { name: 'Câu tiếp →' }));
  fireEvent.click(screen.getByRole('button', { name: '← Câu trước' }));
  expect((screen.getByRole('radio', { name: 'B. 3' }) as HTMLInputElement).checked).toBe(true);
  fireEvent.click(screen.getByRole('button', { name: 'Nộp bài kiểm tra' }));
  expect(api.submitCourseExam).not.toHaveBeenCalled();
  saving.resolve(saved(10, 12, 1));
  await screen.findByText('Trang kết quả');
  expect(api.submitCourseExam).toHaveBeenCalledWith(1, 2, 3, 1);
});

it('tải đường dẫn lượt đã nộp chuyển về kết quả, không tạo lượt thi mới', async () => {
  vi.mocked(api.getCourseExam).mockResolvedValue({ ...overview, inProgressAttemptId: null, canResume: false, canStart: true });
  takeView();
  await screen.findByText('Trang kết quả');
  expect(api.startCourseExam).not.toHaveBeenCalled();
});

it('không nộp bài nếu còn đáp án chưa đồng bộ do mất mạng', async () => {
  vi.mocked(api.saveCourseExamAnswer).mockRejectedValue(new Error('Mất kết nối máy chủ.'));
  takeView();
  const option = await screen.findByRole('radio', { name: 'A. 2' });
  await waitFor(() => expect((option as HTMLInputElement).disabled).toBe(false));
  fireEvent.click(option);
  await screen.findByText('Mất kết nối máy chủ.');
  fireEvent.click(screen.getByRole('button', { name: 'Nộp bài kiểm tra' }));
  await waitFor(() => expect(api.saveCourseExamAnswer).toHaveBeenCalledTimes(2));
  expect(api.submitCourseExam).not.toHaveBeenCalled();
});

it('khóa lựa chọn và nộp bài đã hết giờ theo deadline gốc của BE', async () => {
  vi.mocked(api.startCourseExam).mockResolvedValue({ ...attempt, serverTime: '2099-01-01T00:30:00Z' });
  takeView();
  await screen.findByText('Trang kết quả');
  expect(api.submitCourseExam).toHaveBeenCalledWith(1, 2, 3, 0);
  expect(api.saveCourseExamAnswer).not.toHaveBeenCalled();
});

it('kết quả lượt mới chưa đạt vẫn hiển thị đã từng đạt và lời giải', async () => {
  render(
    <MemoryRouter initialEntries={['/courses/1/exams/2/attempts/3/result']}>
      <Routes>
        <Route path="/courses/:courseId/exams/:examId/attempts/:attemptId/result" element={<CourseExamResult />} />
      </Routes>
    </MemoryRouter>,
  );
  expect(await screen.findByText('Lượt này: Chưa đạt')).toBeTruthy();
  expect(screen.getByText('✓ Bạn đã đạt bài kiểm tra này')).toBeTruthy();
  expect(screen.queryByRole('link', { name: 'Làm lại bài kiểm tra' })).toBeNull();
  expect(screen.getByText('0/10')).toBeTruthy();
  expect(screen.getByText(/Một cộng một bằng hai/)).toBeTruthy();
});

it('sidebar hiển thị đề bài, đề chương và đề cuối khóa theo dữ liệu', () => {
  const exam = { id: 2, title: 'Đề bài', questionCount: 2 };
  const course = {
    progress: { progressPercent: 0, completedLessons: 0, totalLessons: 1 },
    chapters: [
      {
        id: 5,
        title: 'Chương I',
        completedLessons: 0,
        totalLessons: 1,
        lessons: [{ id: 9, title: 'Bài 1', status: 'NOT_STARTED', availableTabs: ['EXAM'], exams: [exam] }],
        exams: [{ ...exam, id: 6, title: 'Đề chương' }],
      },
    ],
    courseExams: [{ ...exam, id: 7, title: 'Đề cuối khóa' }],
  } as unknown as CourseLearning;
  const onExam = vi.fn();
  render(<LearningCurriculum course={course} lessonId={9} tab="EXAM" onLesson={vi.fn()} onTab={vi.fn()} onExam={onExam} />);
  fireEvent.click(screen.getByRole('button', { name: /Đề bài/ }));
  fireEvent.click(screen.getByRole('button', { name: /Đề chương/ }));
  fireEvent.click(screen.getByRole('button', { name: /Đề cuối khóa/ }));
  expect(onExam.mock.calls).toEqual([[2, 9], [6], [7]]);
});
