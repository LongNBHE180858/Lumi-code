export type LearningStatus = 'NOT_STARTED' | 'IN_PROGRESS' | 'COMPLETED';

export interface MyCourse {
  courseId: number;
  title: string;
  thumbnailUrl: string | null;
  thumbnailExpiresAt: string | null;
  isSystemCourse: boolean;
  authorDisplayName: string | null;
  subjectId: number | null;
  subjectName: string | null;
  gradeId: number | null;
  gradeLevel: number | null;
  gradeName: string | null;
  enrollmentId: number;
  enrollmentStatus: string;
  accessStatus: 'ACTIVE' | 'EXPIRED' | 'REVOKED' | 'UNAVAILABLE';
  enrolledAt: string | null;
  expiresAt: string | null;
  completedLessons: number;
  totalLessons: number;
  progressPercent: number;
  learningStatus: LearningStatus;
  lastAccessedLessonId: number | null;
  lastAccessedLessonTitle: string | null;
  canLearn: boolean;
}

export interface MyCourseFilters {
  page: number;
  keyword: string;
  subjectId: number | null;
  gradeId: number | null;
  learningStatus: LearningStatus | null;
}

export interface MyCoursesResponse {
  items: MyCourse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export const defaultMyCourseFilters: MyCourseFilters = {
  page: 0,
  keyword: '',
  subjectId: null,
  gradeId: null,
  learningStatus: null,
};

export const learningStatusLabels: Record<LearningStatus, string> = {
  NOT_STARTED: 'Chưa bắt đầu',
  IN_PROGRESS: 'Đang học',
  COMPLETED: 'Đã hoàn thành',
};
