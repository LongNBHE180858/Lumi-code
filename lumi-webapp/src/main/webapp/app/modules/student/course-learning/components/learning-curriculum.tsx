import React from 'react';
import type { CourseLearning as CourseLearningData, LessonTab } from '../course-learning.model';
import { getAvailableLessonTabs, tabLabels } from '../course-learning.model';
export default function LearningCurriculum({
  course,
  lessonId,
  tab,
  onLesson,
  onTab,
}: {
  course: CourseLearningData;
  lessonId: number;
  tab: LessonTab | null;
  onLesson: (id: number) => void;
  onTab: (tab: LessonTab) => void;
}) {
  const percent = Math.max(0, Math.min(100, Number(course.progress.progressPercent) || 0));
  return (
    <div className="learning-curriculum">
      <div className="learning-course-progress">
        <div>
          <span>
            {course.progress.completedLessons}/{course.progress.totalLessons} bài đã hoàn thành
          </span>
          <strong>{Math.round(percent)}%</strong>
        </div>
        <div role="progressbar" aria-label="Tiến độ khóa học" aria-valuemin={0} aria-valuemax={100} aria-valuenow={percent}>
          <span style={{ width: `${percent}%` }} />
        </div>
        <p>Chỉ tính bài học, không cộng các mục con.</p>
      </div>
      <div className="learning-chapters">
        {course.chapters.map(chapter => (
          <details
            key={`${chapter.id}:${chapter.lessons.some(lesson => lesson.id === lessonId)}`}
            open={chapter.lessons.some(lesson => lesson.id === lessonId)}
          >
            <summary>
              <span>{chapter.title}</span>
              <small>
                {chapter.completedLessons}/{chapter.totalLessons}
              </small>
            </summary>
            <div>
              {!chapter.lessons.length && <p className="learning-empty-chapter">Chương chưa có bài học.</p>}
              {chapter.lessons.map(lesson => (
                <div key={lesson.id}>
                  <button
                    type="button"
                    className={`learning-lesson-link${lesson.id === lessonId ? ' is-current' : ''}`}
                    aria-current={lesson.id === lessonId ? 'page' : undefined}
                    onClick={() => onLesson(lesson.id)}
                  >
                    <span>
                      {lesson.title}
                      <small>
                        {lesson.status === 'COMPLETED' ? 'Đã hoàn thành' : lesson.status === 'IN_PROGRESS' ? 'Đang học' : 'Chưa bắt đầu'}
                      </small>
                    </span>
                    <span aria-label={lesson.status === 'COMPLETED' ? 'Hoàn thành' : 'Chưa hoàn thành'}>
                      {lesson.status === 'COMPLETED' ? '✓' : '○'}
                    </span>
                  </button>
                  {lesson.id === lessonId && (
                    <div className="learning-lesson-children">
                      {getAvailableLessonTabs(lesson.availableTabs).map(value => (
                        <button key={value} type="button" className={tab === value ? 'is-active' : ''} onClick={() => onTab(value)}>
                          {tabLabels[value]}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              ))}
            </div>
          </details>
        ))}
      </div>
    </div>
  );
}
