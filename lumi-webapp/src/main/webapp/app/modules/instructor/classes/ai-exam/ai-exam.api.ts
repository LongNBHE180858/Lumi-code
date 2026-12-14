import axios from 'axios';
import type { ApiResponse } from 'app/shared/model/api-response.model';
import type { ExamSummary } from 'app/shared/util/class-exam-api';
import type { AiSources, AiExamRequest, AiExamReview, AiQuestionEdit } from './ai-exam.model';

// Các lời gọi có chạy AI lâu hơn timeout mặc định 60 giây.
const AI_TIMEOUT = 180_000;

const unwrap = <T>(body: ApiResponse<T>): T => {
  if (body.code !== 1000 || body.data == null) throw new Error(body.message || 'Không xử lý được đề AI.');
  return body.data;
};

const base = (classId: number) => `api/instructor/classes/${classId}/ai-exams`;

export const getAiExamSources = async (classId: number): Promise<AiSources> =>
  unwrap((await axios.get<ApiResponse<AiSources>>(`${base(classId)}/sources`)).data);

export const generateAiExam = async (classId: number, values: AiExamRequest, file: File | null): Promise<AiExamReview> => {
  const form = new FormData();
  form.append('request', new Blob([JSON.stringify(values)], { type: 'application/json' }));
  if (file) form.append('file', file);
  return unwrap((await axios.post<ApiResponse<AiExamReview>>(`${base(classId)}/generate`, form, { timeout: AI_TIMEOUT })).data);
};

export const getAiExamReview = async (classId: number, examId: number): Promise<AiExamReview> =>
  unwrap((await axios.get<ApiResponse<AiExamReview>>(`${base(classId)}/${examId}`)).data);

/** Tạo tiếp các câu còn thiếu của đề nháp. */
export const completeAiExam = async (classId: number, examId: number): Promise<AiExamReview> =>
  unwrap((await axios.post<ApiResponse<AiExamReview>>(`${base(classId)}/${examId}/complete`, undefined, { timeout: AI_TIMEOUT })).data);

/** Giáo viên sửa câu: hệ thống kiểm bằng code, không gọi AI. */
export const editAiQuestion = async (classId: number, examId: number, questionId: number, values: AiQuestionEdit): Promise<AiExamReview> =>
  unwrap((await axios.put<ApiResponse<AiExamReview>>(`${base(classId)}/${examId}/questions/${questionId}`, values)).data);

export const regenerateAiQuestion = async (classId: number, examId: number, questionId: number): Promise<AiExamReview> =>
  unwrap(
    (
      await axios.post<ApiResponse<AiExamReview>>(`${base(classId)}/${examId}/questions/${questionId}/regenerate`, undefined, {
        timeout: AI_TIMEOUT,
      })
    ).data,
  );

export const confirmAiQuestion = async (classId: number, examId: number, questionId: number): Promise<AiExamReview> =>
  unwrap((await axios.post<ApiResponse<AiExamReview>>(`${base(classId)}/${examId}/questions/${questionId}/confirm`)).data);

export const approveAiExam = async (
  classId: number,
  examId: number,
  schedule: { openAt: string; closesAt: string },
): Promise<ExamSummary> => unwrap((await axios.post<ApiResponse<ExamSummary>>(`${base(classId)}/${examId}/approve`, schedule)).data);

export const deleteAiExam = async (classId: number, examId: number): Promise<void> => {
  await axios.delete(`${base(classId)}/${examId}`);
};
