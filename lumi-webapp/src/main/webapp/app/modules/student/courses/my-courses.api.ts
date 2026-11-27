import axios from 'axios';

import type { ApiResponse } from 'app/modules/profile/profile.model';
import type { MyCourseFilters, MyCoursesResponse } from './my-courses.model';

export const getMyCourses = async (filters: MyCourseFilters, signal: AbortSignal): Promise<MyCoursesResponse> => {
  const params = new URLSearchParams({ page: String(filters.page), size: '6' });
  if (filters.keyword.trim()) params.set('keyword', filters.keyword.trim());
  if (filters.subjectId !== null) params.set('subjectId', String(filters.subjectId));
  if (filters.gradeId !== null) params.set('gradeId', String(filters.gradeId));
  if (filters.learningStatus !== null) params.set('learningStatus', filters.learningStatus);

  const { data: body } = await axios.get<ApiResponse<MyCoursesResponse>>('api/student/courses', { params, signal });
  if (body?.code !== 1000 || body.status !== 200 || !Array.isArray(body.data?.items)) {
    throw new Error('Không tải được khóa học của bạn.');
  }
  return body.data;
};
