import axios from 'axios';

import type { ApiResponse } from 'app/modules/profile/profile.model';
import type { CourseOverview, CourseReviewsPage, CourseReviewSort, MyCourseReview, SaveMyCourseReview } from './course-detail.model';

export const getCourseOverview = async (id: number, signal: AbortSignal): Promise<CourseOverview> => {
  const { data: body } = await axios.get<ApiResponse<CourseOverview>>(`api/courses/${id}/overview`, { signal });
  if (body?.code !== 1000 || body.status !== 200 || body.data?.id !== id || !Array.isArray(body.data.chapters)) {
    throw new Error('Không tải được thông tin khóa học.');
  }
  return body.data;
};

export const getCourseIntroPlaybackUrl = async (id: number, signal: AbortSignal): Promise<string> => {
  const { data: body } = await axios.get<ApiResponse<{ url: string }>>(`api/courses/${id}/intro-video/playback`, { signal });
  const url = body?.data?.url;
  if (body?.code !== 1000 || body.status !== 200 || typeof url !== 'string' || !/^https?:\/\//i.test(url)) {
    throw new Error('Không lấy được link phát video giới thiệu.');
  }
  return url;
};

export const enrollFreeCourse = async (courseId: number): Promise<void> => {
  const { data: body } = await axios.post<ApiResponse<{ courseId: number; enrollmentId: number; status: string }>>(
    `api/student/courses/${courseId}/enrollment`,
  );
  if (body?.code !== 1000 || ![200, 201].includes(body.status) || body.data?.courseId !== courseId || body.data.status !== 'ACTIVE') {
    throw new Error('Chưa xác nhận được quyền học. Vui lòng thử lại.');
  }
};

export const getCourseReviews = async (
  id: number,
  page: number,
  sort: CourseReviewSort,
  signal: AbortSignal,
): Promise<CourseReviewsPage> => {
  const { data: body } = await axios.get<ApiResponse<CourseReviewsPage>>(`api/courses/${id}/reviews`, {
    params: { page, size: 2, sort },
    signal,
  });
  if (body?.code !== 1000 || body.status !== 200 || body.data?.courseId !== id || !Array.isArray(body.data.content)) {
    throw new Error('Không tải được đánh giá khóa học.');
  }
  return body.data;
};

const checkMyReview = (body: ApiResponse<MyCourseReview> | undefined, message: string) => {
  const review = body?.data;
  if (body?.code !== 1000 || body.status !== 200 || typeof review?.eligible !== 'boolean') {
    throw new Error(message);
  }
  return review;
};

export const getMyCourseReview = async (courseId: number, signal: AbortSignal): Promise<MyCourseReview> => {
  const { data: body } = await axios.get<ApiResponse<MyCourseReview>>(`api/student/courses/${courseId}/review`, { signal });
  return checkMyReview(body, 'Không tải được đánh giá của bạn.');
};

export const saveMyCourseReview = async (courseId: number, review: SaveMyCourseReview): Promise<MyCourseReview> => {
  const { data: body } = await axios.put<ApiResponse<MyCourseReview>>(`api/student/courses/${courseId}/review`, review);
  return checkMyReview(body, 'Chưa lưu được đánh giá. Vui lòng thử lại.');
};
