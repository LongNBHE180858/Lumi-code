import axios from 'axios';
import type { ApiResponse } from 'app/shared/model/api-response.model';
import type { CheckQuestionResponse, PracticeAnswerItem, PracticeAttempt, PracticeOverview, PracticeResult } from './lesson-practice.model';

const unwrap = <T>(body: ApiResponse<T>): T => {
  if (body?.code !== 1000 || body.status !== 200 || body.data == null) {
    throw new Error(body?.message || 'Không thể xử lý bài luyện tập.');
  }
  return body.data;
};

const practiceBaseUrl = (courseId: number, lessonId: number, examId: number) =>
  `api/student/courses/${courseId}/lessons/${lessonId}/practices/${examId}`;

export const getPracticeOverview = async (courseId: number, lessonId: number, examId: number, signal?: AbortSignal) =>
  unwrap((await axios.get<ApiResponse<PracticeOverview>>(practiceBaseUrl(courseId, lessonId, examId), { signal })).data);

export const startPracticeAttempt = async (courseId: number, lessonId: number, examId: number) =>
  unwrap((await axios.post<ApiResponse<PracticeAttempt>>(`${practiceBaseUrl(courseId, lessonId, examId)}/attempts`)).data);

export const savePracticeDraft = async (
  courseId: number,
  lessonId: number,
  examId: number,
  attemptId: number,
  answers: PracticeAnswerItem[],
) =>
  unwrap(
    (
      await axios.put<ApiResponse<{ savedCount: number; lastSavedAt: string }>>(
        `${practiceBaseUrl(courseId, lessonId, examId)}/attempts/${attemptId}/answers`,
        { answers },
      )
    ).data,
  );

export const checkPracticeQuestion = async (
  courseId: number,
  lessonId: number,
  examId: number,
  attemptId: number,
  questionId: number,
  optionId: number,
) =>
  unwrap(
    (
      await axios.post<ApiResponse<CheckQuestionResponse>>(
        `${practiceBaseUrl(courseId, lessonId, examId)}/attempts/${attemptId}/questions/${questionId}/check`,
        { optionId },
      )
    ).data,
  );

export const submitPractice = async (
  courseId: number,
  lessonId: number,
  examId: number,
  attemptId: number,
  answers?: PracticeAnswerItem[],
) =>
  unwrap(
    (
      await axios.post<ApiResponse<PracticeResult>>(
        `${practiceBaseUrl(courseId, lessonId, examId)}/attempts/${attemptId}/submit`,
        answers ? { answers } : {},
      )
    ).data,
  );

export const getPracticeResult = async (courseId: number, lessonId: number, examId: number, attemptId: number, signal?: AbortSignal) =>
  unwrap(
    (
      await axios.get<ApiResponse<PracticeResult>>(`${practiceBaseUrl(courseId, lessonId, examId)}/attempts/${attemptId}/result`, {
        signal,
      })
    ).data,
  );
