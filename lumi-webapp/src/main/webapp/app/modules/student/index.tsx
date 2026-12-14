import React from 'react';
import { Route } from 'react-router';
import ErrorBoundaryRoutes from 'app/shared/error/error-boundary-routes';

import StudentClasses from './classes';
import MyCourses from './courses/my-courses';
import CourseLearning from './course-learning/course-learning';
import CourseExamOverview from './course-exams/course-exam-overview';
import CourseExamTake from './course-exams/course-exam-take';
import CourseExamResult from './course-exams/course-exam-result';
import StudentClassroom from './classes/student-classroom';
import StudentExamHub from './classes/student-exam-hub';
import StudentExamResult from './classes/student-exam-result';
import StudentExamTake from './classes/student-exam-take';
import { Navigate } from 'react-router';

const StudentRoutes = () => (
  <div>
    <ErrorBoundaryRoutes>
      <Route index element={<Navigate to="classes" replace />} />
      <Route path="courses" element={<MyCourses />} />
      <Route path="courses/:courseId/learning/:lessonId?" element={<CourseLearning />} />
      <Route path="courses/:courseId/exams/:examId" element={<CourseExamOverview />} />
      <Route path="courses/:courseId/exams/:examId/attempts/:attemptId/take" element={<CourseExamTake />} />
      <Route path="courses/:courseId/exams/:examId/attempts/:attemptId/result" element={<CourseExamResult />} />
      <Route path="classes" element={<StudentClasses />} />
      <Route path="classes/:id" element={<StudentClassroom />} />
      <Route path="classes/:id/exams" element={<StudentExamHub />} />
      <Route path="classes/:id/exams/:examId/take" element={<StudentExamTake />} />
      <Route path="classes/:id/exams/:examId/attempts/:attemptId/result" element={<StudentExamResult />} />
      <Route path="assignments" element={<Navigate to="/student/classes" replace />} />
    </ErrorBoundaryRoutes>
  </div>
);

export default StudentRoutes;
