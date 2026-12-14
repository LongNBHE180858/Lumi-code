import axios from 'axios';
import type { ApiResponse } from 'app/shared/model/api-response.model';
import type { CourseExamAttempt, CourseExamOverview, CourseExamResult, CourseExamSavedAnswer } from './course-exam.model';

const unwrap = <T>(body: ApiResponse<T>) => {
  if (body?.code !== 1000 || body.data == null) throw new Error(body?.message || 'Không xử lý được bài kiểm tra.');
  return body.data;
};
const url = (courseId: number, examId: number) => `api/student/courses/${courseId}/exams/${examId}`;
export const getCourseExam = async (courseId: number, examId: number, signal?: AbortSignal) =>
  unwrap((await axios.get<ApiResponse<CourseExamOverview>>(url(courseId, examId), { signal })).data);
export const startCourseExam = async (courseId: number, examId: number) =>
  unwrap((await axios.post<ApiResponse<CourseExamAttempt>>(`${url(courseId, examId)}/attempts`)).data);
export const saveCourseExamAnswer = async (
  courseId: number,
  examId: number,
  attemptId: number,
  questionId: number,
  optionId: number | null,
  rowVersion: number,
) =>
  unwrap(
    (
      await axios.put<ApiResponse<CourseExamSavedAnswer>>(`${url(courseId, examId)}/attempts/${attemptId}/answers`, {
        questionId,
        optionId,
        rowVersion,
      })
    ).data,
  );
export const submitCourseExam = async (courseId: number, examId: number, attemptId: number, rowVersion: number) =>
  unwrap(
    (await axios.post<ApiResponse<{ attemptId: number }>>(`${url(courseId, examId)}/attempts/${attemptId}/submit`, { rowVersion })).data,
  );
export const getCourseExamResult = async (courseId: number, examId: number, attemptId: number, signal?: AbortSignal) =>
  unwrap((await axios.get<ApiResponse<CourseExamResult>>(`${url(courseId, examId)}/attempts/${attemptId}/result`, { signal })).data);

export const courseExamError = (error: unknown) => {
  if (axios.isAxiosError(error)) {
    if (error.response?.status === 401) return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.';
    if (error.response?.status === 403) return 'Bạn chưa có quyền làm bài hoặc quyền học đã hết hạn, bị thu hồi.';
    if (error.response?.status === 404) return 'Không tìm thấy bài kiểm tra hoặc bài chưa được công bố.';
    if (typeof error.response?.data?.message === 'string') return error.response.data.message;
    return 'Chưa kết nối được máy chủ. Đáp án chưa đồng bộ cần được lưu lại trước khi nộp.';
  }
  return error instanceof Error ? error.message : 'Không xử lý được bài kiểm tra. Vui lòng thử lại.';
};
