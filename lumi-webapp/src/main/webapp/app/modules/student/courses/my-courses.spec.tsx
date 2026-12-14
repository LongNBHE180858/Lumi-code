import React from 'react';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, expect, it } from 'vitest';
import { MyCourseCard } from './my-courses';
import type { MyCourse } from './my-courses.model';

const course = (changes: Partial<MyCourse> = {}): MyCourse => ({
  courseId: 7,
  title: 'Toán sách lớp 9',
  thumbnailUrl: null,
  thumbnailExpiresAt: null,
  isSystemCourse: false,
  authorDisplayName: 'Nguyễn Minh Tuấn',
  subjectId: 1,
  subjectName: 'Toán',
  gradeId: 9,
  gradeLevel: 9,
  gradeName: 'Lớp 9',
  enrollmentId: 3,
  enrollmentStatus: 'ACTIVE',
  accessStatus: 'ACTIVE',
  enrolledAt: '2026-11-20T00:00:00Z',
  expiresAt: '2027-02-20T00:00:00Z',
  completedLessons: 1,
  totalLessons: 1,
  progressPercent: 100,
  learningStatus: 'COMPLETED',
  lastAccessedLessonId: null,
  lastAccessedLessonTitle: null,
  canLearn: true,
  ...changes,
});

const showCard = (changes: Partial<MyCourse> = {}) =>
  render(
    <MemoryRouter>
      <MyCourseCard course={course(changes)} />
    </MemoryRouter>,
  );

const reviewLink = () => screen.queryByRole('link', { name: /Đánh giá/ });

afterEach(() => {
  cleanup();
});

it('links to the review section once a fifth of the lessons is done', () => {
  showCard({ progressPercent: 20, learningStatus: 'IN_PROGRESS', completedLessons: 1, totalLessons: 5 });

  expect(reviewLink()?.getAttribute('href')).toBe('/courses/7#course-reviews');
});

it('hides the review link below twenty percent', () => {
  showCard({ progressPercent: 0, learningStatus: 'NOT_STARTED', completedLessons: 0, totalLessons: 3 });

  expect(reviewLink()).toBeNull();
});

it('hides the review link when the course can no longer be studied', () => {
  showCard({ accessStatus: 'UNAVAILABLE', canLearn: false });

  expect(reviewLink()).toBeNull();
});

it('shows the review link beside the status badge, not as an extra button', () => {
  showCard();

  expect(reviewLink()?.closest('.my-course-badges')).toBeTruthy();
  expect(screen.getByRole('link', { name: 'Ôn lại khóa học' })).toBeTruthy();
});

it('opens the course detail from the course title', () => {
  showCard();

  expect(screen.getByRole('link', { name: 'Toán sách lớp 9' }).getAttribute('href')).toBe('/courses/7');
});

it('keeps the title as plain text when the course is no longer public', () => {
  showCard({ accessStatus: 'UNAVAILABLE', canLearn: false });

  expect(screen.getByRole('heading', { name: 'Toán sách lớp 9' })).toBeTruthy();
  expect(screen.queryByRole('link', { name: 'Toán sách lớp 9' })).toBeNull();
});
