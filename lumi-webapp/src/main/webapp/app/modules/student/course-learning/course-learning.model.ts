export type LessonTab = 'THEORY' | 'VIDEO' | 'PRACTICE' | 'EXAM';
export interface CourseProgress {
  completedLessons: number;
  totalLessons: number;
  progressPercent: number;
  learningStatus: string;
  emptyContent: boolean;
}
export interface TheoryMaterial {
  id: number;
  title: string;
  fileType: string;
  mimeType: string | null;
  pageCount: number | null;
  canSavePosition: boolean;
  contentRevision: string;
}
export interface LessonAssessmentItem {
  id: number;
  title: string;
  assessmentType: string;
  questionCount: number;
  durationMinutes: number;
  passScore: number;
  maxAttempts: number | null;
  opensAt: string | null;
  closesAt: string | null;
}
export interface LearningLesson {
  id: number;
  title: string;
  description: string | null;
  status: string;
  completedAt: string | null;
  availableTabs: string[];
  theoryMaterials: TheoryMaterial[];
  video: { title: string | null; durationSeconds: number | null; contentRevision: string } | null;
  practices?: LessonAssessmentItem[];
  exams?: LessonAssessmentItem[];
}
export interface LearningChapter {
  id: number;
  title: string;
  completedLessons: number;
  totalLessons: number;
  lessons: LearningLesson[];
  exams?: LessonAssessmentItem[];
}
export interface CourseLearning {
  courseId: number;
  courseVersion: number;
  title: string;
  isSystemCourse: boolean;
  authorDisplayName: string | null;
  bookSeries: string | null;
  subjectName: string | null;
  gradeLevel: number | null;
  expiresAt: string;
  progress: CourseProgress;
  lastAccessedLessonId: number | null;
  resumeLessonId: number | null;
  chapters: LearningChapter[];
  courseExams?: LessonAssessmentItem[];
}
export interface LessonProgress {
  status: string;
  completedAt: string | null;
  lastAccessedAt: string | null;
  rowVersion: number | null;
  lastContentType: string | null;
  videoPositionSeconds: number;
  pdfPosition: { materialId: number; pageNumber: number } | null;
}
export interface LessonDetail {
  courseId: number;
  courseVersion: number;
  chapterId: number;
  chapterTitle: string;
  lessonNumber: number;
  totalLessons: number;
  lesson: LearningLesson;
  progress: LessonProgress;
  previousLessonId: number | null;
  nextLessonId: number | null;
  defaultTab: string | null;
}
export interface MediaAccess {
  url: string;
  expiresAt: string;
  contentRevision: string;
}
export type PositionUpdate =
  | { contentType: 'PDF'; materialId: number; pageNumber: number; contentRevision: string }
  | { contentType: 'VIDEO'; positionSeconds: number; contentRevision: string };
export interface LessonCompletion {
  lessonId: number;
  status: string;
  completedAt: string;
  rowVersion: number;
  progress: CourseProgress;
}

export const tabLabels: Record<LessonTab, string> = { THEORY: 'Lý thuyết', VIDEO: 'Video', PRACTICE: 'Luyện tập', EXAM: 'Kiểm tra' };
export const getAvailableLessonTabs = (availableTabs: readonly string[]): LessonTab[] =>
  (['THEORY', 'VIDEO', 'PRACTICE', 'EXAM'] as LessonTab[]).filter(tab => availableTabs.includes(tab));
export const lessonPath = (courseId: number, lessonId?: number) => `/student/courses/${courseId}/learning${lessonId ? `/${lessonId}` : ''}`;
