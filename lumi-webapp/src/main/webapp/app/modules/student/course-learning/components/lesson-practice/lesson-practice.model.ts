export interface PracticeOption {
  id: number;
  content: string;
}

export interface AnswerFeedback {
  selectedOptionId: number | null;
  correctOptionId: number | null;
  isCorrect: boolean;
  explanation: string | null;
}

export interface PracticeQuestion {
  id: number;
  content: string;
  score: number;
  options: PracticeOption[];
  hasSimilarQuestion?: boolean;
  checkedAnswer?: AnswerFeedback | null;
  similarQuestions?: PracticeQuestion[];
}

export interface PracticeAnswerItem {
  questionId: number;
  optionId: number | null;
}

export interface CheckQuestionResponse {
  questionId: number;
  selectedOptionId: number;
  correctOptionId: number | null;
  isCorrect: boolean;
  explanation: string | null;
  hasSimilarQuestion: boolean;
  similarQuestions: PracticeQuestion[];
}

export interface PracticeAttemptSummary {
  attemptId: number;
  score: number | null;
  passed: boolean | null;
  status: string;
  submittedAt: string | null;
}

export interface PracticeOverview {
  examId: number;
  title: string;
  durationMinutes: number;
  passScore: number;
  questionCount: number;
  maxAttempts: number | null;
  usedAttempts: number;
  inProgressAttemptId: number | null;
  lastAttempt: PracticeAttemptSummary | null;
}

export interface PracticeAttempt {
  attemptId: number;
  examId: number;
  title: string;
  durationMinutes: number;
  passScore: number;
  deadlineAt: string | null;
  questions: PracticeQuestion[];
  savedAnswers: PracticeAnswerItem[];
}

export interface PracticeFeedback {
  questionId: number;
  content: string;
  score: number;
  options: PracticeOption[];
  selectedOptionId: number | null;
  correctOptionId: number | null;
  isCorrect: boolean;
  explanation: string | null;
}

export interface PracticeResult {
  attemptId: number;
  examId: number;
  title: string;
  status: string;
  score: number;
  passScore: number;
  passed: boolean;
  totalQuestions: number;
  correctCount: number;
  submittedAt: string;
  feedback: PracticeFeedback[];
}
