import axios from 'axios';
import type { ApiResponse } from 'app/shared/model/api-response.model';
import type { ClassAssignmentSubmission } from './classroom-api';

export interface LessonActivity {
  materialId: number;
  pdfPage: number | null;
  videoSecond: number | null;
  pdfCompleted: boolean;
  videoCompleted: boolean;
}

export interface LessonCount {
  studentId: number;
  completedLessons: number;
  totalLessons: number;
}

export interface ClassAnnouncement {
  id: number;
  title: string;
  content: string;
  createdAt: string;
}

export interface ChildClass {
  id: number;
  name: string;
  instructorName: string;
  membershipStatus: 'ACTIVE' | 'PENDING' | 'INVITED';
  status: string;
}

export interface ChildClassView {
  classroom: ChildClass;
  lessons: { id: number; title: string; fileType: string; completed: boolean }[];
  assignments: { id: number; title: string; dueAt: string | null; status: string; score: number | null; feedback: string | null }[];
  announcements: ClassAnnouncement[];
  instructorRemark: string | null;
}

export const getLessonActivity = async (classId: number) =>
  (await axios.get<LessonActivity[]>(`api/student/classes/${classId}/lesson-activity`)).data;

export const saveLessonActivity = (classId: number, materialId: number, media: 'PDF' | 'VIDEO', position: number, completed: boolean) =>
  axios.put(`api/student/classes/${classId}/lesson-activity/${materialId}`, { media, position, completed });

export const getLessonCounts = async (classId: number) =>
  (await axios.get<LessonCount[]>(`api/instructor/classes/${classId}/lesson-activity`)).data;

export const getAnnouncements = async (classId: number) =>
  (await axios.get<ClassAnnouncement[]>(`api/classes/${classId}/announcements`)).data;

export const publishAnnouncement = (classId: number, title: string, content: string) =>
  axios.post(`api/instructor/classes/${classId}/announcements`, { title, content });

export const getChildClasses = async (studentId: number) =>
  (await axios.get<ChildClass[]>(`api/parent/students/${studentId}/classes`)).data;

export const getChildClass = async (studentId: number, classId: number) =>
  (await axios.get<ChildClassView>(`api/parent/students/${studentId}/classes/${classId}`)).data;

export const createParentClassLinkCode = async () => {
  const response = await axios.post<ApiResponse<{ code: string; expiresAt: string }>>('api/parent/student-link-code');
  if (!response.data.data) throw new Error(response.data.message);
  return response.data.data;
};

export const linkToParent = (code: string) => axios.post('api/student/parent-links', { code });

export const inviteToClass = (classId: number, username: string) =>
  axios.post(`api/instructor/classes/${classId}/invitations`, { username });

export const acceptClassInvitation = (classId: number) => axios.post(`api/student/classes/${classId}/accept-invitation`);

export const leaveClass = (classId: number) => axios.delete(`api/student/classes/${classId}/membership`);

export const updateClassTask = (classId: number, taskId: number, values: { title: string; instructions: string; dueAt: string | null }) =>
  axios.put(`api/instructor/classes/${classId}/assignments/${taskId}`, values);

export const withdrawClassTask = (classId: number, taskId: number) =>
  axios.delete(`api/instructor/classes/${classId}/assignments/${taskId}`);

export const returnClassTask = async (classId: number, taskId: number, submissionId: number, version: number, feedback: string) => {
  const response = await axios.put<ApiResponse<ClassAssignmentSubmission>>(
    `api/instructor/classes/${classId}/assignments/${taskId}/submissions/${submissionId}/return`,
    { version, feedback },
  );
  if (!response.data.data) throw new Error(response.data.message);
  return response.data.data;
};

export interface PracticeBankOption {
  bankId: number;
  name: string;
  questionCount: number;
}

export interface PracticeTopicOption {
  topicKey: string;
  topicName: string;
  availableCount: number;
  weaknessScore: number | null;
}

export interface PracticeQuestion {
  questionId: number;
  content?: string;
  topicKey?: string;
  knowledgeNodeId: number | null;
  knowledgeNodeName: string;
  bankId?: number | null;
  bankName?: string | null;
}

export interface PracticeSuggestionsView {
  banks?: PracticeBankOption[];
  topics?: PracticeTopicOption[];
  questions: PracticeQuestion[];
}

export interface ParentPracticeAssignment {
  assignmentId: number;
  examId: number;
  title: string;
  questionCount: number;
  durationMinutes: number;
  dueAt: string | null;
  createdAt: string;
  status: 'NOT_STARTED' | 'IN_PROGRESS' | 'COMPLETED';
  score: number | null;
  latestAttemptId: number | null;
  submittedAt: string | null;
}

export const getParentPracticeSuggestions = async (
  studentId: number,
  classId: number,
  bankId?: number | null,
): Promise<PracticeSuggestionsView> => {
  const response = await axios.get<ApiResponse<PracticeSuggestionsView>>(
    `api/parent/children/${studentId}/classes/${classId}/practice-suggestions`,
    { params: bankId ? { bankId } : undefined },
  );
  if (!response.data.data) throw new Error(response.data.message);
  return response.data.data;
};

export const getParentPracticeAssignments = async (studentId: number, classId: number): Promise<ParentPracticeAssignment[]> => {
  const response = await axios.get<ApiResponse<ParentPracticeAssignment[]>>(
    `api/parent/children/${studentId}/classes/${classId}/practice-assignments`,
  );
  if (!response.data.data) throw new Error(response.data.message);
  return response.data.data;
};

export const createParentPracticeAssignment = async (
  studentId: number,
  classId: number,
  payload: {
    title: string;
    questionIds?: number[];
    topicSelections?: { topicKey: string; count: number }[];
    bankId?: number | null;
    durationMinutes: number;
    dueAt: string | null;
  },
): Promise<ParentPracticeAssignment> => {
  const response = await axios.post<ApiResponse<ParentPracticeAssignment>>(
    `api/parent/children/${studentId}/classes/${classId}/practice-assignments`,
    payload,
  );
  if (!response.data.data) throw new Error(response.data.message);
  return response.data.data;
};
