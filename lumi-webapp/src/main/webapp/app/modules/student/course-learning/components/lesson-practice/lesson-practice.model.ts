export interface PracticeOption {
  id: number;
  content: string;
}

export type DifficultyTier = 'EASY' | 'MEDIUM' | 'HARD';

export interface LessonMastery {
  masteryScore?: number | null;
  bayesianMasteryScore?: number | null;
  deficitPercentage?: number | null;
  answeredQuestions: number;
  totalQuestions: number;
  easyCount: number;
  mediumCount: number;
  hardCount: number;
  easyCredit?: number | null;
  mediumCredit?: number | null;
  hardCredit?: number | null;
}

export interface KnowledgeNodeProgress {
  knowledgeNodeId: number;
  knowledgeNodeTitle: string;
  masteryScore?: number | null;
  bayesianMasteryScore?: number | null;
  deficitPercentage?: number | null;
  evidenceCount?: number | null;
  easyCount?: number | null;
  mediumCount?: number | null;
  hardCount?: number | null;
  easyCredit?: number | null;
  mediumCredit?: number | null;
  hardCredit?: number | null;
  confidenceLevel?: 'NEW' | 'DEVELOPING' | 'HIGH' | null;
}

export interface AnswerFeedback {
  selectedOptionId: number | null;
  correctOptionId: number | null;
  isCorrect: boolean;
  explanation: string | null;
  knowledgeNodeId?: number | null;
  knowledgeNodeTitle?: string | null;
  masteryScore?: number | null;
  bayesianMasteryScore?: number | null;
  deficitPercentage?: number | null;
  knowledgeNodes?: KnowledgeNodeProgress[];
}

export interface PracticeQuestion {
  id: number;
  content: string;
  difficulty?: number | null;
  difficultyTier?: DifficultyTier | null;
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
  knowledgeNodeId?: number | null;
  knowledgeNodeTitle?: string | null;
  masteryScore?: number | null;
  bayesianMasteryScore?: number | null;
  deficitPercentage?: number | null;
  knowledgeNodes?: KnowledgeNodeProgress[];
  lessonMastery?: LessonMastery | null;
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
  lessonMastery?: LessonMastery | null;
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
  lessonMastery?: LessonMastery | null;
}

export interface PracticeFeedback {
  questionId: number;
  content: string;
  difficulty?: number | null;
  difficultyTier?: DifficultyTier | null;
  score: number;
  options: PracticeOption[];
  selectedOptionId: number | null;
  correctOptionId: number | null;
  isCorrect: boolean;
  explanation: string | null;
  knowledgeNodeId?: number | null;
  knowledgeNodeTitle?: string | null;
  masteryScore?: number | null;
  bayesianMasteryScore?: number | null;
  deficitPercentage?: number | null;
  knowledgeNodes?: KnowledgeNodeProgress[];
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
  lessonMastery?: LessonMastery | null;
  knowledgeSummary?: KnowledgeNodeProgress[];
  feedback: PracticeFeedback[];
}
