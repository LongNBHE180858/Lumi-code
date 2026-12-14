import axios from 'axios';
import type { ApiResponse } from 'app/shared/model/api-response.model';
import type {
  AiRoadmapAnalysisRequest,
  AiRoadmapAnalysisResponse,
  AnalysisHistoryPeriod,
  BankQuestionItem,
  BankQuestionPage,
  CreateParentPracticeRequest,
  EditPracticeResponse,
  ParentPracticeDetailResponse,
  ParentPracticeSummary,
  ParentPracticeTag,
  RoadmapContextResponse,
  RoadmapTreeResponse,
  TagDetailResponse,
  UploadedPracticeImageResponse,
} from './roadmap.model';

const unwrap = <T>(body: ApiResponse<T>): T => {
  if (body?.code !== 1000 || body.status !== 200 || body.data == null) {
    throw new Error(body?.message || 'Không thể tải dữ liệu lộ trình kiến thức.');
  }
  return body.data;
};

export const getRoadmapContext = async (studentId?: number | null, signal?: AbortSignal) =>
  unwrap(
    (
      await axios.get<ApiResponse<RoadmapContextResponse>>('api/roadmap/context', {
        params: studentId != null ? { studentId } : undefined,
        signal,
      })
    ).data,
  );

export const getRoadmapTree = async (subjectId: number, studentId?: number | null, signal?: AbortSignal) =>
  unwrap(
    (
      await axios.get<ApiResponse<RoadmapTreeResponse>>('api/roadmap/tree', {
        params: { subjectId, ...(studentId != null ? { studentId } : {}) },
        signal,
      })
    ).data,
  );

export const getRoadmapTagDetail = async (nodeId: number, studentId?: number | null, signal?: AbortSignal) =>
  unwrap(
    (
      await axios.get<ApiResponse<TagDetailResponse>>(`api/roadmap/nodes/${nodeId}/detail`, {
        params: studentId != null ? { studentId } : undefined,
        signal,
      })
    ).data,
  );

export const analyzeStudentRoadmap = async (payload: AiRoadmapAnalysisRequest) =>
  unwrap((await axios.post<ApiResponse<AiRoadmapAnalysisResponse>>('api/roadmap/ai-analysis', payload, { timeout: 185000 })).data);

export const getRoadmapAnalysisHistory = async (
  subjectId: number,
  studentId?: number | null,
  period: AnalysisHistoryPeriod = 'ALL',
  date?: string | null,
  signal?: AbortSignal,
) =>
  unwrap(
    (
      await axios.get<ApiResponse<AiRoadmapAnalysisResponse[]>>('api/roadmap/ai-analysis/history', {
        params: {
          subjectId,
          period,
          ...(studentId != null ? { studentId } : {}),
          ...(period !== 'ALL' && date ? { date } : {}),
        },
        signal,
      })
    ).data,
  );

export const getParentPracticeTags = async (subjectId: number, signal?: AbortSignal) =>
  unwrap(
    (
      await axios.get<ApiResponse<ParentPracticeTag[]>>('api/roadmap/parent-practices/tags', {
        params: { subjectId },
        signal,
      })
    ).data,
  );

export const searchParentQuestionBank = async (
  subjectId: number,
  nodeIds: number[],
  difficultyTier = 'ALL',
  keyword = '',
  lastId?: number | null,
  size = 20,
  signal?: AbortSignal,
) =>
  unwrap(
    (
      await axios.get<ApiResponse<BankQuestionPage>>('api/roadmap/parent-practices/question-bank', {
        params: {
          subjectId,
          ...(nodeIds.length > 0 ? { nodeIds: nodeIds.join(',') } : {}),
          ...(difficultyTier !== 'ALL' ? { difficultyTier } : {}),
          ...(keyword.trim() ? { keyword: keyword.trim() } : {}),
          ...(lastId != null ? { lastId } : {}),
          size,
        },
        signal,
      })
    ).data,
  );

export const getSimilarBankQuestions = async (questionIds: number[]) =>
  unwrap(
    (
      await axios.get<ApiResponse<BankQuestionItem[]>>('api/roadmap/parent-practices/question-bank/similar', {
        params: { questionIds: questionIds.join(',') },
      })
    ).data,
  );

export const uploadParentPracticeImage = async (file: File) => {
  const formData = new FormData();
  formData.append('file', file);
  return unwrap(
    (
      await axios.post<ApiResponse<UploadedPracticeImageResponse>>('api/roadmap/parent-practices/images', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
      })
    ).data,
  );
};

export const createParentPractice = async (payload: CreateParentPracticeRequest) =>
  unwrap((await axios.post<ApiResponse<ParentPracticeSummary>>('api/roadmap/parent-practices', payload)).data);

export const getParentPracticeForEdit = async (examId: number) =>
  unwrap((await axios.get<ApiResponse<EditPracticeResponse>>(`api/roadmap/parent-practices/${examId}/edit`)).data);

export const updateParentPractice = async (examId: number, payload: CreateParentPracticeRequest) =>
  unwrap((await axios.put<ApiResponse<ParentPracticeSummary>>(`api/roadmap/parent-practices/${examId}`, payload)).data);

export const getParentPractices = async (studentId?: number | null, subjectId?: number | null, signal?: AbortSignal) =>
  unwrap(
    (
      await axios.get<ApiResponse<ParentPracticeSummary[]>>('api/roadmap/parent-practices', {
        params: {
          ...(studentId != null ? { studentId } : {}),
          ...(subjectId != null ? { subjectId } : {}),
        },
        signal,
      })
    ).data,
  );

export const getParentPracticeDetail = async (examId: number, mode: 'QUIZ' | 'RESULT' = 'QUIZ') =>
  unwrap(
    (
      await axios.get<ApiResponse<ParentPracticeDetailResponse>>(`api/roadmap/parent-practices/${examId}`, {
        params: { mode },
      })
    ).data,
  );

export const submitParentPractice = async (examId: number, answers: { questionId: number; optionId: number | null }[]) =>
  unwrap(
    (
      await axios.post<ApiResponse<ParentPracticeDetailResponse>>(`api/roadmap/parent-practices/${examId}/submit`, {
        answers,
      })
    ).data,
  );

export const roadmapErrorMessage = (error: unknown): string => {
  if (axios.isAxiosError(error)) {
    const status = error.response?.status;
    const serverMsg = (error.response?.data as { message?: string } | undefined)?.message;
    if (serverMsg) return serverMsg;
    if (status === 401) return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.';
    if (status === 403) return 'Bạn không có quyền xem lộ trình kiến thức của tài khoản này.';
    if (status === 404) return 'Không tìm thấy nội dung lộ trình kiến thức.';
  }
  if (error instanceof Error && error.message) return error.message;
  return 'Đã xảy ra lỗi khi tải lộ trình kiến thức.';
};
