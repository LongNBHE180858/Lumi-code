export interface CourseExamScore {
  attemptId: number;
  earnedScore: number;
  totalScore: number;
  scorePercent: number;
  passPercent: number;
  passed: boolean;
  submittedAt: string;
}

export interface CourseExamHistory {
  hasPassed: boolean;
  completedAttempts: number;
  bestAttempt: CourseExamScore | null;
  latestAttempt: CourseExamScore | null;
}

export interface CourseExamOverview extends CourseExamHistory {
  courseId: number;
  examId: number;
  title: string;
  assessmentType: string;
  questionCount: number;
  durationMinutes: number | null;
  passScore: number;
  maxAttempts: number | null;
  usedAttempts: number;
  remainingAttempts: number | null;
  opensAt: string | null;
  closesAt: string | null;
  inProgressAttemptId: number | null;
  deadlineAt: string | null;
  serverTime: string;
  canStart: boolean;
  canResume: boolean;
  blockReason: string | null;
}

export interface CourseExamOption {
  id: number;
  content: string;
}

export interface CourseExamAttempt {
  courseId: number;
  examId: number;
  attemptId: number;
  title: string;
  status: string;
  deadlineAt: string;
  serverTime: string;
  rowVersion: number;
  questions: { id: number; content: string; score: number; options: CourseExamOption[] }[];
  savedAnswers: { questionId: number; optionId: number | null }[];
}

export interface CourseExamSavedAnswer {
  attemptId: number;
  questionId: number;
  optionId: number | null;
  rowVersion: number;
  deadlineAt: string;
  serverTime: string;
}

export interface CourseExamResult extends CourseExamHistory {
  courseId: number;
  examId: number;
  attemptId: number;
  title: string;
  status: string;
  submittedAt: string;
  totalQuestions: number;
  earnedScore: number | null;
  totalScore: number | null;
  scorePercent: number | null;
  passPercent: number | null;
  passed: boolean | null;
  resultAvailable: boolean;
  answersAvailable: boolean;
  feedback: {
    questionId: number;
    content: string;
    maxScore: number;
    earnedScore: number;
    options: CourseExamOption[];
    selectedOptionId: number | null;
    correctOptionId: number | null;
    isCorrect: boolean | null;
    explanation: string | null;
  }[];
}

export const validExamId = (value?: string | null) => !!value && /^[1-9]\d*$/.test(value) && Number.isSafeInteger(Number(value));
export const courseExamPath = (courseId: number, examId: number, suffix = '', lessonId?: number) =>
  `/student/courses/${courseId}/exams/${examId}${suffix}${lessonId ? `?lessonId=${lessonId}` : ''}`;
export const courseExamBackPath = (courseId: number, lessonId?: number) =>
  `/student/courses/${courseId}/learning${lessonId ? `/${lessonId}?tab=EXAM` : ''}`;
export const examNumber = (value: number | null) =>
  value == null ? '—' : new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 2 }).format(value);
