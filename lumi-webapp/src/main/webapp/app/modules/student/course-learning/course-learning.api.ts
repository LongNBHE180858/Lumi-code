import axios from 'axios';
import type { ApiResponse } from 'app/shared/model/api-response.model';
import type { CourseLearning, LessonCompletion, LessonDetail, LessonProgress, MediaAccess, PositionUpdate } from './course-learning.model';

const unwrap = <T>(body: ApiResponse<T>): T => {
  if (body?.code !== 1000 || body.status !== 200 || body.data == null) throw new Error(body?.message || 'Không tải được nội dung học.');
  return body.data;
};
const lessonUrl = (courseId: number, lessonId: number) => `api/student/courses/${courseId}/lessons/${lessonId}`;
export const getCourseLearning = async (courseId: number, signal: AbortSignal) =>
  unwrap((await axios.get<ApiResponse<CourseLearning>>(`api/student/courses/${courseId}/learning`, { signal })).data);
export const getLearningLesson = async (courseId: number, lessonId: number, signal: AbortSignal) =>
  unwrap((await axios.get<ApiResponse<LessonDetail>>(lessonUrl(courseId, lessonId), { signal })).data);
export const getLessonMedia = async (
  courseId: number,
  lessonId: number,
  type: 'MATERIAL' | 'VIDEO',
  materialId: number | null,
  signal: AbortSignal,
) =>
  unwrap(
    (
      await axios.get<ApiResponse<MediaAccess>>(`${lessonUrl(courseId, lessonId)}/media-access`, {
        params: { type, ...(materialId == null ? {} : { materialId }) },
        signal,
      })
    ).data,
  );
export const saveLessonPosition = async (courseId: number, lessonId: number, position: PositionUpdate, rowVersion: number) =>
  unwrap((await axios.put<ApiResponse<LessonProgress>>(`${lessonUrl(courseId, lessonId)}/position`, { ...position, rowVersion })).data);
export const completeLearningLesson = async (courseId: number, lessonId: number) =>
  unwrap((await axios.put<ApiResponse<LessonCompletion>>(`${lessonUrl(courseId, lessonId)}/completion`)).data);

export const learningError = (error: unknown) => {
  const status = axios.isAxiosError(error) ? error.response?.status : null;
  if (status === 401) return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.';
  if (status === 403) return 'Bạn chưa có quyền học hoặc quyền truy cập đã hết hạn, bị thu hồi.';
  if (status === 404) return 'Không tìm thấy nội dung học hoặc nội dung chưa được công bố.';
  if (status === 409) return 'Tiến độ hoặc nội dung đã thay đổi. Hãy tải lại bài học trước khi tiếp tục lưu.';
  return 'Chưa xử lý được yêu cầu. Vui lòng thử lại.';
};
