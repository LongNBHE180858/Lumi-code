import React, { useState } from 'react';
import type { LessonAssessmentItem } from '../course-learning/course-learning.model';
import { CourseExamInfo } from './course-exam-overview';

export default function LessonExams({ courseId, lessonId, exams }: { courseId: number; lessonId: number; exams: LessonAssessmentItem[] }) {
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const selectedExam = exams.find(exam => exam.id === selectedId) ?? exams[0];
  if (!selectedExam)
    return (
      <p className="learning-placeholder" role="status">
        Bài học chưa có bài kiểm tra được công bố.
      </p>
    );
  const examId = selectedExam.id;
  return (
    <div className="course-lesson-exams">
      {exams.length > 1 && (
        <label className="course-exam-picker">
          Bài kiểm tra
          <select value={examId} onChange={event => setSelectedId(Number(event.target.value))}>
            {exams.map(exam => (
              <option key={exam.id} value={exam.id}>
                {exam.title}
              </option>
            ))}
          </select>
        </label>
      )}
      <CourseExamInfo key={examId} courseId={courseId} examId={examId} lessonId={lessonId} />
    </div>
  );
}
