export interface StudentOption {
  studentId: number;
  login: string;
  displayName: string;
  email: string | null;
  relationshipType: string | null;
}

export interface SubjectOption {
  id: number;
  name: string;
  description: string | null;
}

export interface RoadmapContextResponse {
  viewerRole: 'STUDENT' | 'PARENT';
  selectedStudent: StudentOption | null;
  linkedStudents: StudentOption[];
  subjects: SubjectOption[];
  defaultSubjectId: number | null;
}

export interface TreeStats {
  averageMastery: number | null;
  deficitPercentage: number | null;
  practicedTagCount: number;
  totalTagCount: number;
  masteredTagCount: number;
  totalEvidenceCount: number;
}

export interface KnowledgeTagItem {
  nodeId: number;
  code: string | null;
  title: string;
  description: string | null;
  type: string | null;
  orderIndex: number | null;
  masteryScore: number | null;
  bayesianMasteryScore: number | null;
  deficitPercentage: number | null;
  evidenceCount: number;
  easyCount: number | null;
  mediumCount: number | null;
  hardCount: number | null;
  easyCredit: number | null;
  mediumCredit: number | null;
  hardCredit: number | null;
  confidenceLevel: 'UNPRACTICED' | 'NEW' | 'DEVELOPING' | 'HIGH' | null;
  prerequisiteNodeIds: number[];
  prerequisiteTitles: string[];
}

export interface ChapterNode {
  chapterNodeId: number | null;
  code: string | null;
  title: string;
  orderIndex: number | null;
  stats: TreeStats;
  tags: KnowledgeTagItem[];
}

export interface SemesterNode {
  semester: number;
  label: string;
  stats: TreeStats;
  chapters: ChapterNode[];
}

export interface GradeNode {
  gradeId: number | null;
  gradeLevel: number;
  gradeName: string;
  stats: TreeStats;
  semesters: SemesterNode[];
}

export interface RoadmapTreeResponse {
  student: StudentOption;
  subjectId: number;
  subjectName: string;
  overallStats: TreeStats;
  grades: GradeNode[];
}

export interface RelatedLessonItem {
  courseId: number;
  courseTitle: string;
  systemCourse: boolean;
  lessonId: number;
  lessonTitle: string;
  enrolled: boolean;
}

export interface TagDetailResponse {
  tag: KnowledgeTagItem;
  gradeLevel: number | null;
  semester: number | null;
  chapterTitle: string | null;
  relatedLessons: RelatedLessonItem[];
}

export interface AiRoadmapAnalysisRequest {
  studentId?: number | null;
  subjectId: number;
  gradeLevel?: number | null;
}

export interface AnalysisTagRef {
  nodeId: number;
  nodeTitle: string;
  gradeLevel: number | null;
  semester: number | null;
  masteryScore: number | null;
}

export interface RecommendedStep {
  priority: number;
  nodeId: number | null;
  nodeTitle: string;
  gradeId?: number | null;
  gradeLevel: number | null;
  semester: number | null;
  currentMastery: number | null;
  actionType: 'REMEDIATE' | 'CONSOLIDATE' | 'EXPLORE' | null;
  reason: string;
  suggestedCourseId: number | null;
  suggestedCourseTitle: string | null;
  suggestedLessonId: number | null;
  suggestedLessonTitle: string | null;
  enrolled: boolean;
  courseMatchType?: 'EXACT_LESSON' | 'SAME_CHAPTER' | 'SAME_GRADE_SUBJECT' | null;
  relatedCourseCount?: number;
}

export type AnalysisHistoryPeriod = 'ALL' | 'DAY' | 'WEEK' | 'MONTH' | 'YEAR';

export interface AiRoadmapAnalysisResponse {
  analysisId?: number | null;
  generatedAt: string;
  aiPowered: boolean;
  modelName?: string | null;
  subjectId?: number | null;
  gradeLevel?: number | null;
  scopeTitle: string;
  overallSummary: string;
  strengths: string[];
  weaknesses: string[];
  strengthTags?: AnalysisTagRef[];
  weaknessTags?: AnalysisTagRef[];
  recommendedSteps: RecommendedStep[];
}

export type PracticeFocusType = 'WEAKNESS' | 'STRENGTH' | 'MIXED';

export interface ParentPracticeTag {
  nodeId: number;
  title: string;
  gradeLevel: number | null;
  semester: number | null;
}

export interface PracticeOptionView {
  id: number;
  content: string;
  orderIndex: number;
  isCorrect?: boolean | null;
}

export interface BankQuestionItem {
  id: number;
  content: string;
  difficulty: number | null;
  difficultyTier: 'EASY' | 'MEDIUM' | 'HARD';
  tags: ParentPracticeTag[];
  options: PracticeOptionView[];
  groupQuestionIds?: number[];
  similarCount?: number;
}

export interface BankQuestionPage {
  items: BankQuestionItem[];
  nextCursor: number | null;
  hasMore: boolean;
}

export interface ManualQuestionInput {
  content: string;
  difficulty: number;
  explanation?: string;
  options: { content: string; correct: boolean }[];
  similarQuestions?: ManualQuestionInput[];
}

export interface UploadedPracticeImageResponse {
  storageUrl: string;
  previewUrl: string;
  fileName: string;
}

export interface EditManualQuestionView {
  text: string;
  image: UploadedPracticeImageResponse | null;
  difficulty: number;
  explanation: string | null;
  options: { content: string; correct: boolean }[];
  similarQuestions: EditManualQuestionView[];
}

export interface EditPracticeResponse {
  examId: number;
  studentId: number;
  subjectId: number | null;
  title: string;
  focusType: PracticeFocusType;
  durationMinutes: number | null;
  closesAt: string | null;
  locked: boolean;
  tags: ParentPracticeTag[];
  bankQuestions: BankQuestionItem[];
  manualQuestions: EditManualQuestionView[];
}

export interface CreateParentPracticeRequest {
  studentId: number;
  subjectId: number;
  title: string;
  focusType: PracticeFocusType;
  durationMinutes?: number;
  closesAt?: string | null;
  knowledgeNodeIds: number[];
  bankQuestionIds: number[];
  manualQuestions: ManualQuestionInput[];
}

export interface ParentPracticeSummary {
  examId: number;
  title: string;
  subjectId: number | null;
  focusType: PracticeFocusType;
  questionCount: number;
  durationMinutes: number | null;
  createdAt: string;
  closesAt: string | null;
  parentName: string;
  studentName: string;
  tags: ParentPracticeTag[];
  attemptCount: number;
  latestScore: number | null;
  bestScore: number | null;
  latestSubmittedAt: string | null;
}

export interface ParentPracticeQuestionView {
  questionId: number;
  orderIndex: number;
  content: string;
  difficulty: number | null;
  explanation: string | null;
  options: PracticeOptionView[];
  selectedOptionId: number | null;
  isCorrect: boolean | null;
}

export interface ParentPracticeDetailResponse {
  summary: ParentPracticeSummary;
  hasAttempt: boolean;
  revealAnswers: boolean;
  questions: ParentPracticeQuestionView[];
}

export type MasteryTone = 'mastered' | 'developing' | 'weak' | 'unpracticed';

export const formatRoadmapPercent = (value?: number | null): string => {
  if (value == null || Number.isNaN(Number(value))) return '0';
  const rounded = Math.round(Number(value) * 10) / 10;
  return Number.isInteger(rounded) ? String(rounded) : rounded.toFixed(1);
};

export const getMasteryTone = (score?: number | null): MasteryTone => {
  if (score == null) return 'unpracticed';
  const n = Number(score);
  if (n >= 80) return 'mastered';
  if (n >= 50) return 'developing';
  return 'weak';
};

export const getConfidenceLabel = (level?: string | null, evidenceCount?: number): string => {
  if (!level || level === 'UNPRACTICED' || !evidenceCount) return 'Chưa luyện tập';
  if (level === 'HIGH') return 'Độ tin cậy cao';
  if (level === 'DEVELOPING') return 'Đang củng cố';
  return `Mới luyện (${evidenceCount} câu)`;
};
