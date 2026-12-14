import type { ExamSummary } from 'app/shared/util/class-exam-api';

export interface AiSourceUnit {
  unitKey: string;
  chapterTitle: string;
  title: string;
  chapterNumber: number | null;
  lessonNumber: number | null;
  available: boolean;
}

export interface AiSourceBook {
  documentId: number;
  title: string;
  subjectName: string;
  gradeLevel: number | null;
  fullyReviewed: boolean;
  units: AiSourceUnit[];
}

export interface AiSources {
  books: AiSourceBook[];
  remainingToday: number;
  maxQuestions: number;
}

export interface AiBlueprintRow {
  difficulty: number;
  count: number;
}

export interface AiExamRequest {
  sourceType: 'BOOK' | 'UPLOAD';
  documentId: number | null;
  unitKeys: string[];
  totalQuestions: number;
  blueprint: AiBlueprintRow[];
  title: string;
  durationMinutes: number;
  passScore: number;
  assignedStudentId: number | null;
  materialId: number | null;
  assessmentType: 'EXAM' | 'PRACTICE';
  maxAttempt: number | null;
  resultReleaseMode: 'IMMEDIATE' | 'AFTER_CLOSE';
  answerReleaseMode: 'AFTER_SUBMIT' | 'AFTER_CLOSE' | 'NEVER';
  shuffleQuestions: boolean;
  openAt: string;
  closesAt: string;
}

export interface AiQuestionEdit {
  content: string;
  options: string[];
  correctIndex: number;
  explanation: string;
}

export interface AiReviewQuestion extends AiQuestionEdit {
  questionId: number;
  difficulty: number;
  sourceLabel: string;
  sourceQuote: string | null;
  sourceKind?: 'THEORY' | 'EXAMPLE' | 'REFERENCE' | null;
  checkStatus: 'PASSED' | 'FAILED' | 'PENDING';
  checkMessage: string | null;
  teacherEdited?: boolean;
  confirmed: boolean;
}

export interface AiExamReview {
  summary: ExamSummary;
  blueprint: AiBlueprintRow[];
  questions: AiReviewQuestion[];
  remainingOperations: number;
  readyToApprove: boolean;
  totalRequired: number;
  missing: AiBlueprintRow[];
}

export const AI_EXAM_LEVELS = [
  { difficulty: 1, label: 'Nhận biết' },
  { difficulty: 2, label: 'Thông hiểu' },
  { difficulty: 3, label: 'Vận dụng' },
  { difficulty: 4, label: 'Vận dụng cao' },
];

export const AI_EXAM_MAX_UNITS = 5;
