import React from 'react';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import CourseDetail from './course-detail';
import type { CourseOverview } from './course-detail.model';
import { useCourseOverview, useCourseReviews, useFreeCourseEnrollment } from './use-course-detail';

const viewer = vi.hoisted(() => ({ state: { authentication: { isAuthenticated: false, account: { authorities: [] as string[] } } } }));
vi.mock('app/config/store', () => ({ useAppSelector: (select: (state: typeof viewer.state) => unknown) => select(viewer.state) }));
vi.mock('./use-course-detail', () => ({ useCourseOverview: vi.fn(), useCourseReviews: vi.fn(), useFreeCourseEnrollment: vi.fn() }));
vi.mock('./use-my-course-review', () => ({
  useMyCourseReview: () => ({ data: null, error: null, loading: false, saving: false, saveError: null, save: vi.fn(), reload: vi.fn() }),
}));

const baseCourse: CourseOverview = {
  id: 20,
  title: 'Ôn tập Toán 9',
  shortDescription: 'Củng cố kiến thức học kỳ I',
  description: 'Khóa học ôn tập kiến thức cơ bản.',
  learningObjectives: ['Giải phương trình bậc nhất', 'Vận dụng vào bài toán thực tế'],
  targetAudience: 'Học sinh lớp 9 cần củng cố kiến thức.',
  prerequisites: 'Nắm kiến thức Toán lớp 8.',
  bookSeries: 'Kết nối tri thức với cuộc sống',
  semester: 1,
  isSystemCourse: false,
  thumbnailUrl: null,
  hasIntroVideo: false,
  subjectId: 1,
  subjectName: 'Toán',
  gradeId: 9,
  gradeLevel: 9,
  gradeName: 'Lớp 9',
  price: 100000,
  validDurationDays: null,
  accessDurationValue: 3,
  accessDurationUnit: 'MONTH',
  studentAccess: null,
  author: { id: 10, fullName: 'Nguyễn Minh Tuấn', bio: 'Giáo viên Toán', imageUrl: null, teachingScopes: [] },
  chapterCount: 0,
  lessonCount: 0,
  ratingSummary: {
    averageRating: null,
    totalReviews: 0,
    oneStarCount: 0,
    twoStarCount: 0,
    threeStarCount: 0,
    fourStarCount: 0,
    fiveStarCount: 0,
  },
  chapters: [],
};

const showCourse = (changes: Partial<CourseOverview> = {}, path = '/courses/20') => {
  const course = { ...baseCourse, ...changes };
  vi.mocked(useCourseOverview).mockReturnValue({ data: course, loading: false, error: null, notFound: false, reload: vi.fn() });
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/courses/:id" element={<CourseDetail />} />
      </Routes>
    </MemoryRouter>,
  );
};

beforeEach(() => {
  viewer.state.authentication = { isAuthenticated: false, account: { authorities: [] } };
  vi.mocked(useCourseReviews).mockReturnValue({ data: null, loading: false, error: null, notFound: false, reload: vi.fn() });
  vi.mocked(useFreeCourseEnrollment).mockReturnValue({ enroll: vi.fn().mockResolvedValue(undefined), busy: false, error: null });
  vi.stubGlobal(
    'IntersectionObserver',
    class {
      observe() {}
      disconnect() {}
    },
  );
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
  vi.unstubAllGlobals();
});

it('hiển thị thông tin thực tế từ builder thay câu giới thiệu cố định', () => {
  showCourse();
  expect(screen.getByText(baseCourse.shortDescription!)).toBeTruthy();
  expect(screen.queryByText('Nội dung được sắp xếp theo chương và bài học, giúp bạn chủ động học tập.')).toBeNull();
  expect(screen.getByRole('heading', { name: 'Bạn sẽ học được gì?' })).toBeTruthy();
  for (const objective of baseCourse.learningObjectives!) expect(screen.getByText(objective)).toBeTruthy();
  expect(screen.getByText(baseCourse.targetAudience!)).toBeTruthy();
  expect(screen.getByText(baseCourse.prerequisites!)).toBeTruthy();
  expect(screen.getByText(baseCourse.bookSeries!)).toBeTruthy();
  expect(screen.getByText('Học kỳ 1')).toBeTruthy();
  expect(screen.getByRole('heading', { name: 'Giảng viên' })).toBeTruthy();
});

it('khóa hệ thống hiện nguồn LUMI và ẩn giảng viên ngay cả khi dữ liệu cũ còn author', () => {
  showCourse({ isSystemCourse: true, author: { ...baseCourse.author!, fullName: 'Administrator Administrator' } });
  expect(screen.getByText('Nội dung hệ thống LUMI')).toBeTruthy();
  expect(screen.queryByRole('heading', { name: 'Giảng viên' })).toBeNull();
  expect(screen.queryByRole('link', { name: 'Giảng viên' })).toBeNull();
  expect(screen.queryByText(/Administrator Administrator/)).toBeNull();
  expect(screen.queryByRole('link', { name: 'Xem hồ sơ →' })).toBeNull();
});

it('ẩn các mục chưa nhập, bỏ khoảng trắng và mục tiêu rỗng', () => {
  showCourse({
    shortDescription: '  ',
    description: null,
    learningObjectives: ['', '  '],
    targetAudience: null,
    prerequisites: ' ',
    bookSeries: ' ',
    semester: null,
  });
  expect(screen.queryByRole('heading', { name: 'Giới thiệu khóa học' })).toBeNull();
  expect(screen.queryByRole('heading', { name: 'Bạn sẽ học được gì?' })).toBeNull();
  expect(screen.queryByRole('heading', { name: 'Khóa học dành cho ai?' })).toBeNull();
  expect(screen.queryByRole('heading', { name: 'Yêu cầu trước khi học' })).toBeNull();
  expect(screen.queryByRole('link', { name: 'Tổng quan' })).toBeNull();
  expect(screen.getByRole('heading', { name: 'Đề cương khóa học' })).toBeTruthy();
  expect(screen.queryByText(/Học kỳ/)).toBeNull();
});

it('vẫn hiện phần tổng quan khi chỉ có mục tiêu và không tự sinh nội dung thiếu', () => {
  showCourse({
    shortDescription: null,
    description: null,
    learningObjectives: ['  Giải phương trình  ', ' '],
    targetAudience: null,
    prerequisites: null,
  });
  expect(screen.getByRole('heading', { name: 'Giới thiệu khóa học' })).toBeTruthy();
  expect(screen.getByText('Giải phương trình')).toBeTruthy();
  expect(screen.queryByRole('heading', { name: 'Khóa học dành cho ai?' })).toBeNull();
  expect(screen.queryByText('Thông tin giới thiệu khóa học đang được cập nhật.')).toBeNull();
});

it('giữ đăng ký miễn phí qua tài khoản học sinh, không suy giá từ cờ hệ thống', () => {
  viewer.state.authentication = { isAuthenticated: true, account: { authorities: ['ROLE_STUDENT'] } };
  const view = showCourse({
    isSystemCourse: true,
    price: 0,
    studentAccess: { accessStatus: 'NOT_ENROLLED', learningStatus: null, expiresAt: null },
  });
  fireEvent.click(screen.getAllByRole('button', { name: 'Đăng ký học miễn phí' })[0]);
  expect(vi.mocked(useFreeCourseEnrollment).mock.results[0].value.enroll).toHaveBeenCalledTimes(1);
  view.unmount();
  showCourse({ isSystemCourse: true, price: null, studentAccess: { accessStatus: 'NOT_ENROLLED', learningStatus: null, expiresAt: null } });
  expect(screen.queryByRole('button', { name: 'Đăng ký học miễn phí' })).toBeNull();
  expect(screen.getAllByText('Chưa cập nhật giá').length).toBeGreaterThan(0);
});

it('giữ điều hướng mua khóa có phí cho phụ huynh', () => {
  viewer.state.authentication = { isAuthenticated: true, account: { authorities: ['ROLE_PARENT'] } };
  showCourse();
  const purchaseLinks = screen.getAllByRole('link').filter(link => link.getAttribute('href') === '/courses/20/checkout');
  expect(purchaseLinks.length).toBeGreaterThan(0);
  expect(screen.getByText('Truy cập trong 3 tháng')).toBeTruthy();
});

it('scrolls to the reviews when opened from a review link', () => {
  const scrollIntoView = vi.fn();
  Object.defineProperty(HTMLElement.prototype, 'scrollIntoView', { value: scrollIntoView, configurable: true, writable: true });

  showCourse({}, '/courses/20#course-reviews');

  expect(scrollIntoView).toHaveBeenCalledWith({ block: 'start' });
  expect(scrollIntoView.mock.contexts[0]).toHaveProperty('id', 'course-reviews');
});
