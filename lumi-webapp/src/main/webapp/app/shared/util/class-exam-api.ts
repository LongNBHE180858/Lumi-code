import axios from 'axios';
import type { ApiResponse } from 'app/shared/model/api-response.model';

export interface ExamSummary {
  id: number;
  materialId: number | null;
  title: string;
  durationMinutes: number;
  passScore: number;
  status: 'DRAFT' | 'ACTIVE' | 'ARCHIVED' | 'AVAILABLE' | 'UPCOMING' | 'CLOSED' | 'COMPLETED';
  questionCount: number;
  assignedStudentId?: number | null;
  assignedByParent?: boolean;
  assessmentType?: 'EXAM' | 'PRACTICE';
  maxAttempts?: number | null;
  usedAttempts?: number;
  remainingAttempts?: number | null;
  resultReleaseMode?: 'IMMEDIATE' | 'AFTER_CLOSE';
  answerReleaseMode?: 'AFTER_SUBMIT' | 'AFTER_CLOSE' | 'NEVER';
  opensAt?: string | null;
  closesAt?: string | null;
  shuffleQuestions?: boolean | null;
  requiresAccessCode?: boolean;
  accessCode?: string | null;
}

export interface ExamQuestionInput {
  content: string;
  explanation: string;
  points: number;
  options: { content: string }[];
  correctIndex: number;
}

export interface SaveExam {
  materialId: number;
  title: string;
  durationMinutes: number;
  passScore: number;
  assignedStudentId: number | null;
  questions: ExamQuestionInput[];
}

export interface ExamEditor {
  summary: ExamSummary;
  questions: ExamQuestionInput[];
}

export interface ExamAttempt {
  attemptId: number;
  examId: number;
  deadlineAt: string | null;
  assessmentType?: 'EXAM' | 'PRACTICE';
  monitoringEnabled?: boolean;
  questions: { id: number; content: string; points: number; options: { id: number; content: string }[] }[];
  savedAnswers?: { questionId: number; optionId: number | null }[];
  remainingAttempts?: number | null;
}

export interface ExamResult {
  attemptId: number;
  status: 'SUBMITTED' | 'AUTO_SUBMITTED';
  score: number | null;
  passed: boolean | null;
  submittedAt: string;
  resultAvailableAt: string;
  answersAvailableAt: string | null;
  feedback: {
    questionId: number;
    question: string;
    selected: string | null;
    correct: string;
    isCorrect: boolean;
    explanation: string | null;
    options?: string[];
    topic?: string | null;
    difficulty?: number | null;
  }[];
  instructorFeedback?: string | null;
}

export interface ViolationResponse {
  violationCount: number;
  monitoringStatus: string;
  locked: boolean;
  parentNotified: boolean;
  message: string;
}

export interface ProctorEventView {
  id: number;
  violationType: string;
  occurredAt: string;
  reviewStatus: 'PENDING' | 'CONFIRMED' | 'DISMISSED';
  reviewedAt: string | null;
  reviewNote: string | null;
}

export interface LiveStudentAttempt {
  attemptId: number;
  studentId: number;
  studentName: string;
  studentEmail: string | null;
  status: string;
  monitoringStatus: string;
  score: number | null;
  instructorFeedback: string | null;
  startTime: string;
  lastActiveAt: string | null;
  online: boolean;
  violationCount: number;
  events: ProctorEventView[];
}

export interface ExamMonitoringView {
  examId: number;
  examTitle: string;
  totalAttempts: number;
  onlineCount: number;
  flaggedCount: number;
  lockedCount: number;
  attempts: LiveStudentAttempt[];
}

export interface ClassProgress {
  students: {
    studentId: number;
    name: string;
    completedExams: number;
    totalExams: number;
    averageScore: number;
    weakTopics: {
      topic: string;
      correctCount: number;
      totalCount: number;
    }[];
    instructorRemark?: string | null;
    remarkUpdatedAt?: string | null;
  }[];
  classAverageScore: number;
  totalExams: number;
}

const unwrap = <T>(body: ApiResponse<T>): T => {
  if (body.code !== 1000 || body.data == null) throw new Error(body.message || 'Không xử lý được bài kiểm tra.');
  return body.data;
};

export const getInstructorExams = async (classId: number): Promise<ExamSummary[]> =>
  unwrap((await axios.get<ApiResponse<ExamSummary[]>>(`api/instructor/classes/${classId}/exams`)).data);

export const getInstructorExam = async (classId: number, examId: number): Promise<ExamEditor> =>
  unwrap((await axios.get<ApiResponse<ExamEditor>>(`api/instructor/classes/${classId}/exams/${examId}`)).data);

export const createClassExam = async (classId: number, values: SaveExam): Promise<ExamSummary> =>
  unwrap((await axios.post<ApiResponse<ExamSummary>>(`api/instructor/classes/${classId}/exams`, values)).data);

export const updateClassExam = async (
  classId: number,
  examId: number,
  values: Omit<SaveExam, 'materialId' | 'questions'> & { status: 'ACTIVE' | 'ARCHIVED'; questions?: ExamQuestionInput[] },
): Promise<ExamSummary> =>
  unwrap((await axios.put<ApiResponse<ExamSummary>>(`api/instructor/classes/${classId}/exams/${examId}`, values)).data);

export const updateClassExamStatus = async (classId: number, examId: number, status: 'ACTIVE' | 'ARCHIVED'): Promise<ExamSummary> =>
  unwrap((await axios.patch<ApiResponse<ExamSummary>>(`api/instructor/classes/${classId}/exams/${examId}/status`, { status })).data);

export const updateClassExamAccessCode = async (
  classId: number,
  examId: number,
  payload: { requiresAccessCode: boolean; regenerate?: boolean },
): Promise<ExamSummary> =>
  unwrap((await axios.patch<ApiResponse<ExamSummary>>(`api/instructor/classes/${classId}/exams/${examId}/access-code`, payload)).data);

export interface MatrixRow {
  topic?: string;
  difficulty?: number;
  count: number;
  points?: number;
}

export interface GeneratePreviewRequest {
  bankId?: number;
  bankIds?: number[];
  matrix: MatrixRow[];
}

export interface PickedQuestion {
  questionId: number;
  content: string;
  difficulty: number;
  topic: string;
  points: number;
  options: string[];
  correctIndex: number;
  explanation?: string;
}

export interface CreateFromMatrixRequest {
  title: string;
  durationMinutes: number;
  passScore: number;
  assignedStudentId?: number | null;
  materialId?: number | null;
  bankId?: number;
  bankIds?: number[];
  questionIds: number[];
  pointsPerQuestion?: number;
  assessmentType: 'EXAM' | 'PRACTICE';
  maxAttempt: number | null;
  resultReleaseMode: 'IMMEDIATE' | 'AFTER_CLOSE';
  answerReleaseMode: 'AFTER_SUBMIT' | 'AFTER_CLOSE' | 'NEVER';
  shuffleQuestions: boolean;
  openAt: string;
  closesAt: string;
  requiresAccessCode?: boolean;
}

export const generateExamPreview = async (classId: number, values: GeneratePreviewRequest): Promise<PickedQuestion[]> =>
  unwrap((await axios.post<ApiResponse<PickedQuestion[]>>(`api/instructor/classes/${classId}/exams/generate-preview`, values)).data);

export const createExamFromMatrix = async (classId: number, values: CreateFromMatrixRequest): Promise<ExamSummary> =>
  unwrap((await axios.post<ApiResponse<ExamSummary>>(`api/instructor/classes/${classId}/exams/from-matrix`, values)).data);

export const getClassProgress = async (classId: number): Promise<ClassProgress> =>
  unwrap((await axios.get<ApiResponse<ClassProgress>>(`api/instructor/classes/${classId}/progress`)).data);

export const getStudentExams = async (classId: number): Promise<ExamSummary[]> =>
  unwrap((await axios.get<ApiResponse<ExamSummary[]>>(`api/student/classes/${classId}/exams`)).data);

export interface TopicPracticeQuestion {
  questionId: number;
  question: string;
  options: string[];
  correct: string;
  explanation: string | null;
  topic: string;
  difficulty: number | null;
  bankName: string | null;
}

export const getStudentTopicPracticeQuestions = async (classId: number, topic?: string): Promise<TopicPracticeQuestion[]> =>
  unwrap(
    (
      await axios.get<ApiResponse<TopicPracticeQuestion[]>>(`api/student/classes/${classId}/practice-questions`, {
        params: topic && topic.trim() ? { topic: topic.trim() } : undefined,
      })
    ).data,
  );

export const getStudentExamResults = async (classId: number, examId: number): Promise<ExamResult[]> =>
  unwrap((await axios.get<ApiResponse<ExamResult[]>>(`api/student/classes/${classId}/exams/${examId}/results`)).data);

export const getStudentExamResult = async (classId: number, examId: number, attemptId: number): Promise<ExamResult> =>
  unwrap((await axios.get<ApiResponse<ExamResult>>(`api/student/classes/${classId}/exams/${examId}/attempts/${attemptId}/result`)).data);

export const startClassExam = async (classId: number, examId: number, accessCode?: string): Promise<ExamAttempt> =>
  unwrap(
    (
      await axios.post<ApiResponse<ExamAttempt>>(
        `api/student/classes/${classId}/exams/${examId}/attempts`,
        accessCode === undefined ? undefined : { accessCode },
      )
    ).data,
  );

export const saveClassExamAnswers = async (
  classId: number,
  examId: number,
  attemptId: number,
  answers: { questionId: number; optionId: number | null }[],
): Promise<void> => {
  await axios.put(`api/student/classes/${classId}/exams/${examId}/attempts/${attemptId}/answers`, { answers });
};

export const submitClassExam = async (
  classId: number,
  examId: number,
  attemptId: number,
  answers?: { questionId: number; optionId: number | null }[],
): Promise<ExamResult> =>
  unwrap(
    (
      await axios.post<ApiResponse<ExamResult>>(
        `api/student/classes/${classId}/exams/${examId}/attempts/${attemptId}/submit`,
        answers === undefined ? undefined : { answers },
      )
    ).data,
  );

export const recordExamViolation = async (
  classId: number,
  examId: number,
  attemptId: number,
  violationType: 'TAB_SWITCH' | 'WINDOW_BLUR' | 'FULLSCREEN_EXIT' | 'FORBIDDEN_SHORTCUT' | 'CONTEXT_MENU',
  detail?: string,
): Promise<ViolationResponse> =>
  unwrap(
    (
      await axios.post<ApiResponse<ViolationResponse>>(`api/student/classes/${classId}/exams/${examId}/attempts/${attemptId}/violations`, {
        violationType,
        detail,
      })
    ).data,
  );

export interface HeartbeatResponse {
  status: string;
  monitoringStatus: string;
  forceSubmitted: boolean;
}

export interface ParentChildAttemptView {
  attemptId: number;
  classId: number | null;
  className: string;
  examId: number | null;
  examTitle: string;
  assessmentType?: 'EXAM' | 'PRACTICE';
  status: string;
  monitoringStatus: string | null;
  score: number | null;
  instructorFeedback: string | null;
  startTime: string | null;
  submittedAt: string | null;
  violationCount: number;
  events: ProctorEventView[];
}

export interface ParentChildOverview {
  studentId: number;
  studentName: string;
  studentEmail: string | null;
  totalAttempts: number;
  totalViolations: number;
  lockedAttempts: number;
  attempts: ParentChildAttemptView[];
  monitoringConsent?: MonitoringConsent;
}

export interface MonitoringConsent {
  linkId: number;
  granted: boolean;
  canGrant: boolean;
  version: string;
  notice: string;
}

export interface ParentMonitoringView {
  children: ParentChildOverview[];
}

export const sendExamHeartbeat = async (classId: number, examId: number, attemptId: number): Promise<HeartbeatResponse> =>
  unwrap(
    (await axios.post<ApiResponse<HeartbeatResponse>>(`api/student/classes/${classId}/exams/${examId}/attempts/${attemptId}/heartbeat`))
      .data,
  );

export const getExamLiveMonitoring = async (classId: number, examId: number): Promise<ExamMonitoringView> =>
  unwrap((await axios.get<ApiResponse<ExamMonitoringView>>(`api/instructor/classes/${classId}/exams/${examId}/monitoring`)).data);

export const forceSubmitExamAttempt = async (classId: number, examId: number, attemptId: number): Promise<LiveStudentAttempt> =>
  unwrap(
    (
      await axios.post<ApiResponse<LiveStudentAttempt>>(
        `api/instructor/classes/${classId}/exams/${examId}/attempts/${attemptId}/force-submit`,
      )
    ).data,
  );

export const getParentMonitoring = async (): Promise<ParentMonitoringView> =>
  unwrap((await axios.get<ApiResponse<ParentMonitoringView>>('api/parent/monitoring')).data);

export const updateMonitoringConsent = async (consent: MonitoringConsent, grant: boolean): Promise<MonitoringConsent> => {
  const url = `api/parent/links/${consent.linkId}/monitoring-consent`;
  const response = grant
    ? await axios.put<ApiResponse<MonitoringConsent>>(url, { version: consent.version })
    : await axios.delete<ApiResponse<MonitoringConsent>>(url);
  return unwrap(response.data);
};

export const reviewExamViolation = async (
  classId: number,
  examId: number,
  eventId: number,
  reviewStatus: 'CONFIRMED' | 'DISMISSED',
  reviewNote?: string,
): Promise<ProctorEventView> =>
  unwrap(
    (
      await axios.put<ApiResponse<ProctorEventView>>(`api/instructor/classes/${classId}/exams/${examId}/violations/${eventId}/review`, {
        reviewStatus,
        reviewNote,
      })
    ).data,
  );

export interface StudentRemarkResponse {
  studentId: number;
  remark: string | null;
  updatedAt: string | null;
}

export const saveExamAttemptFeedback = async (classId: number, examId: number, attemptId: number, feedback: string): Promise<void> => {
  await axios.put(`api/instructor/classes/${classId}/exams/${examId}/attempts/${attemptId}/feedback`, { feedback });
};

export const saveStudentProgressRemark = async (classId: number, studentId: number, remark: string): Promise<StudentRemarkResponse> =>
  unwrap(
    (
      await axios.put<ApiResponse<StudentRemarkResponse>>(`api/instructor/classes/${classId}/students/${studentId}/remark`, {
        remark,
      })
    ).data,
  );
