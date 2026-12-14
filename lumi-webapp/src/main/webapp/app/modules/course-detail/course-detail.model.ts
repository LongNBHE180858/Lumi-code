import type { InstructorPublicProfile } from 'app/modules/instructor-profile/instructor-profile.model';

export interface CourseRatingSummary {
  averageRating: number | null;
  totalReviews: number;
  oneStarCount: number;
  twoStarCount: number;
  threeStarCount: number;
  fourStarCount: number;
  fiveStarCount: number;
}

export interface CourseLesson {
  id: number;
  title: string;
  orderIndex: number;
  contentType: string | null;
  hasVideo: boolean;
  hasMaterials: boolean;
  durationMinutes: number | null;
}

export interface CourseChapter {
  id: number;
  title: string;
  orderIndex: number;
  lessonCount: number;
  lessons: CourseLesson[];
}

export interface CourseOverview {
  id: number;
  title: string;
  shortDescription: string | null;
  description: string | null;
  learningObjectives: string[] | null;
  targetAudience: string | null;
  prerequisites: string | null;
  bookSeries: string | null;
  semester: number | null;
  isSystemCourse: boolean;
  thumbnailUrl: string | null;
  hasIntroVideo: boolean;
  subjectId: number | null;
  subjectName: string | null;
  gradeId: number | null;
  gradeLevel: number | null;
  gradeName: string | null;
  price: number | null;
  validDurationDays: number | null;
  accessDurationValue: number | null;
  accessDurationUnit: 'DAY' | 'MONTH' | 'YEAR' | null;
  studentAccess: {
    accessStatus: 'NOT_ENROLLED' | 'ACTIVE' | 'EXPIRED' | 'REVOKED' | 'UNAVAILABLE';
    learningStatus: 'NOT_STARTED' | 'IN_PROGRESS' | 'COMPLETED' | null;
    expiresAt: string | null;
    progressPercent?: number | null;
  } | null;
  author: InstructorPublicProfile | null;
  chapterCount: number;
  lessonCount: number;
  ratingSummary: CourseRatingSummary;
  chapters: CourseChapter[];
}

export interface CourseReviewItem {
  id: number;
  displayName: string | null;
  imageUrl: string | null;
  rating: number;
  content: string | null;
  createdAt: string | null;
}

export interface CourseReviewsPage {
  courseId: number;
  ratingSummary: CourseRatingSummary;
  content: CourseReviewItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export type CourseReviewSort = 'createdAt,desc' | 'rating,desc' | 'rating,asc';

// Đánh giá của chính học sinh và điều kiện được đánh giá (GB-45: có quyền học, hoàn thành ≥ 20% bài học).
export interface MyCourseReview {
  eligible: boolean;
  reason: string | null;
  progressPercent: number;
  requiredPercent: number;
  rating: number | null;
  content: string | null;
  updatedAt: string | null;
}

export interface SaveMyCourseReview {
  rating: number;
  content: string | null;
}
