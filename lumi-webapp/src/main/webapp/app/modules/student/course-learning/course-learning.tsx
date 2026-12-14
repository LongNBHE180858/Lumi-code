import React, { Suspense, useCallback, useRef, useState } from 'react';
import { Link, Navigate, useNavigate, useParams, useSearchParams } from 'react-router';
import { Offcanvas } from 'react-bootstrap';
import { useAppSelector } from 'app/config/store';
import { getCourseLearning, getLearningLesson } from './course-learning.api';
import type {
  CourseLearning as CourseLearningData,
  LessonCompletion,
  LessonDetail,
  LessonTab,
  PositionUpdate,
} from './course-learning.model';
import { getAvailableLessonTabs, lessonPath, tabLabels } from './course-learning.model';
import { useLearningResource } from './use-course-learning';
import { useLessonProgress } from './use-lesson-progress';
import LearningCurriculum from './components/learning-curriculum';
import LessonAi from './components/lesson-ai';
import LessonPdf from './components/lesson-pdf';
import LessonPractice from './components/lesson-practice/lesson-practice';
import LessonVideo from './components/lesson-video';
import LessonExams from '../course-exams/lesson-exams';
import { courseExamPath } from '../course-exams/course-exam.model';
import './course-learning.scss';
const isId = (value: string | undefined) => value !== undefined && /^[1-9]\d*$/.test(value) && Number.isSafeInteger(Number(value));

const LearningFeedback = ({ text, retry }: { text: string; retry?: () => void }) => (
  <div className="learning-feedback" role="alert">
    <p>{text}</p>
    {retry && (
      <button className="learning-button" type="button" onClick={retry}>
        Thử lại
      </button>
    )}
    <Link className="learning-button" to="/student/courses">
      Khóa học của tôi
    </Link>
  </div>
);

function LessonWorkspace({
  course: initialCourse,
  detail,
  reload,
}: {
  course: CourseLearningData;
  detail: LessonDetail;
  reload: () => void;
}) {
  const navigate = useNavigate();
  const [search] = useSearchParams();
  const [course, setCourse] = useState(initialCourse);
  const tabs = getAvailableLessonTabs(detail.lesson.availableTabs);
  const [tab, setTab] = useState<LessonTab | null>(() =>
    search.get('tab') === 'EXAM' && tabs.includes('EXAM')
      ? 'EXAM'
      : tabs.includes(detail.defaultTab as LessonTab)
        ? (detail.defaultTab as LessonTab)
        : (tabs[0] ?? null),
  );
  const savedPdf = detail.progress.pdfPosition;
  const [materialId, setMaterialId] = useState(
    savedPdf && detail.lesson.theoryMaterials.some(item => item.id === savedPdf.materialId)
      ? savedPdf.materialId
      : (detail.lesson.theoryMaterials[0]?.id ?? null),
  );
  const [sidebarMode, setSidebarMode] = useState<'tree' | 'ai'>('tree');
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [switching, setSwitching] = useState(false);
  const transitionLockRef = useRef(false);
  const captureMediaRef = useRef<(() => void) | null>(null);
  const positionsRef = useRef({
    pdf: new Map<number, number>(savedPdf ? [[savedPdf.materialId, savedPdf.pageNumber]] : []),
    video: detail.progress.videoPositionSeconds || 0,
  });
  const registerCapture = useCallback((capture: (() => void) | null) => {
    captureMediaRef.current = capture;
  }, []);
  const onCompleted = (result: LessonCompletion) =>
    setCourse(previous => ({
      ...previous,
      progress: result.progress,
      chapters: previous.chapters.map(chapter => {
        const lessons = chapter.lessons.map(lesson =>
          lesson.id === result.lessonId ? { ...lesson, status: result.status, completedAt: result.completedAt } : lesson,
        );
        return { ...chapter, lessons, completedLessons: lessons.filter(lesson => lesson.status === 'COMPLETED').length };
      }),
    }));
  const progress = useLessonProgress(detail, onCompleted);
  const curriculumCourse = {
    ...course,
    chapters: course.chapters.map(chapter => ({
      ...chapter,
      lessons: chapter.lessons.map(lesson =>
        lesson.id === detail.lesson.id ? { ...lesson, status: progress.lessonStatus, availableTabs: detail.lesson.availableTabs } : lesson,
      ),
    })),
  };
  const reportPosition = (position: PositionUpdate) => {
    if (position.contentType === 'PDF') positionsRef.current.pdf.set(position.materialId, position.pageNumber);
    else positionsRef.current.video = position.positionSeconds;
    progress.schedule(position);
  };
  const material = detail.lesson.theoryMaterials.find(item => item.id === materialId);

  const transition = async (action: () => void) => {
    if (transitionLockRef.current || progress.busy) return;
    transitionLockRef.current = true;
    setSwitching(true);
    captureMediaRef.current?.();
    try {
      if (await progress.flush()) action();
    } finally {
      transitionLockRef.current = false;
      setSwitching(false);
    }
  };
  const goLesson = (id: number) => {
    if (id === detail.lesson.id) {
      setDrawerOpen(false);
      return;
    }
    void transition(() => navigate(lessonPath(course.courseId, id)));
  };
  const changeTab = (next: LessonTab) => {
    if (!tabs.includes(next)) return;
    if (next === tab) {
      setDrawerOpen(false);
      return;
    }
    void transition(() => {
      setTab(next);
      setDrawerOpen(false);
    });
  };
  const complete = () => {
    captureMediaRef.current?.();
    void progress.complete();
  };

  return (
    <>
      <div className="learning-back-row">
        <Link
          to={`/courses/${course.courseId}`}
          className="learning-button"
          onClick={event => {
            event.preventDefault();
            void transition(() => navigate(`/courses/${course.courseId}`));
          }}
        >
          ← Chi tiết khóa học
        </Link>
        <p>{course.title}</p>
      </div>
      <section className="learning-lesson-header" aria-labelledby="learning-lesson-title">
        <div className="learning-source">
          <span className={`learning-source-badge${course.isSystemCourse ? ' is-system' : ''}`}>
            {course.isSystemCourse
              ? 'Nội dung hệ thống LUMI · Miễn phí'
              : course.authorDisplayName
                ? `Giáo viên · ${course.authorDisplayName}`
                : 'Khóa học của giáo viên'}
          </span>
          <p>
            {[course.subjectName, course.gradeLevel != null ? `Lớp ${course.gradeLevel}` : null, course.bookSeries]
              .filter(Boolean)
              .join(' · ')}
          </p>
        </div>
        <div className="learning-heading">
          <div>
            <h1 id="learning-lesson-title">{detail.lesson.title}</h1>
            <p>
              {detail.chapterTitle} / Bài {detail.lessonNumber} trên {detail.totalLessons}
            </p>
          </div>
          <div className="learning-heading-actions">
            <button
              type="button"
              className="learning-button learning-mobile-tree"
              onClick={() => {
                setSidebarMode('tree');
                setDrawerOpen(true);
              }}
            >
              Danh sách bài · {Math.round(Number(course.progress.progressPercent))}%
            </button>
            <button
              type="button"
              className="learning-button is-ai"
              onClick={() => {
                if (sidebarMode === 'ai') {
                  setSidebarMode('tree');
                } else {
                  setSidebarMode('ai');
                  setDrawerOpen(true);
                }
              }}
            >
              {sidebarMode === 'ai' ? 'Danh sách bài học' : 'Hỏi AI về bài này'}
            </button>
          </div>
        </div>
      </section>
      <div className="learning-layout">
        <div className="learning-main">
          <div className="learning-content">
            {tabs.length > 0 && (
              <div className="learning-tabs" role="tablist" aria-label="Nội dung bài học">
                {tabs.map(value => (
                  <button
                    key={value}
                    type="button"
                    role="tab"
                    id={`lesson-tab-${value}`}
                    aria-selected={tab === value}
                    aria-controls="lesson-tab-panel"
                    tabIndex={tab === value ? 0 : -1}
                    disabled={switching || progress.busy}
                    onClick={() => changeTab(value)}
                    onKeyDown={event => {
                      if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return;
                      event.preventDefault();
                      const index =
                        event.key === 'Home'
                          ? 0
                          : event.key === 'End'
                            ? tabs.length - 1
                            : (tabs.indexOf(value) + (event.key === 'ArrowRight' ? 1 : -1) + tabs.length) % tabs.length;
                      changeTab(tabs[index]);
                      document.getElementById(`lesson-tab-${tabs[index]}`)?.focus();
                    }}
                  >
                    {tabLabels[value]}
                  </button>
                ))}
              </div>
            )}
            <div id="lesson-tab-panel" role={tab ? 'tabpanel' : undefined} aria-labelledby={tab ? `lesson-tab-${tab}` : undefined}>
              {tab === null ? (
                <div className="learning-placeholder" role="status">
                  Bài học chưa có nội dung được công bố.
                </div>
              ) : tab === 'THEORY' ? (
                material ? (
                  <>
                    <Suspense
                      fallback={
                        <p className="learning-feedback" role="status">
                          Đang mở trình đọc PDF…
                        </p>
                      }
                    >
                      <LessonPdf
                        key={material.id}
                        courseId={course.courseId}
                        lessonId={detail.lesson.id}
                        material={material}
                        initialPage={positionsRef.current.pdf.get(material.id) ?? 1}
                        onPosition={reportPosition}
                        materials={detail.lesson.theoryMaterials}
                        disabled={switching || progress.busy}
                        onMaterialChange={id => {
                          void transition(() => setMaterialId(id));
                        }}
                      />
                    </Suspense>
                  </>
                ) : (
                  <div className="learning-placeholder">Bài học chưa có tài liệu lý thuyết.</div>
                )
              ) : tab === 'VIDEO' ? (
                detail.lesson.video ? (
                  <LessonVideo
                    courseId={course.courseId}
                    lesson={detail.lesson}
                    initialPosition={positionsRef.current.video}
                    onPosition={reportPosition}
                    registerCapture={registerCapture}
                  />
                ) : (
                  <div className="learning-placeholder">Bài học chưa có video.</div>
                )
              ) : tab === 'PRACTICE' ? (
                <LessonPractice courseId={course.courseId} lessonId={detail.lesson.id} practiceId={detail.lesson.practices?.[0]?.id} />
              ) : (
                <LessonExams courseId={course.courseId} lessonId={detail.lesson.id} exams={detail.lesson.exams ?? []} />
              )}
            </div>
          </div>
          <div className="learning-lesson-actions">
            <button
              className="learning-button"
              type="button"
              disabled={detail.previousLessonId == null || switching || progress.busy}
              onClick={() => goLesson(detail.previousLessonId!)}
            >
              ← Bài trước
            </button>
            <button
              className="learning-button is-primary learning-complete"
              type="button"
              disabled={progress.completed || progress.busy || switching || Boolean(progress.error)}
              onClick={complete}
            >
              {progress.busy ? 'Đang lưu…' : progress.completed ? '✓ Đã hoàn thành bài' : 'Hoàn thành bài'}
            </button>
            <button
              className="learning-button"
              type="button"
              disabled={detail.nextLessonId == null || switching || progress.busy}
              onClick={() => goLesson(detail.nextLessonId!)}
            >
              Bài tiếp theo →
            </button>
          </div>
          <p className="learning-action-caption">Chuyển bài không tự đánh dấu hoàn thành.</p>
          {progress.error ? (
            <div className="learning-save-error" role="alert">
              <p>{progress.error}</p>
              {progress.conflict ? (
                <button type="button" className="learning-button" onClick={reload}>
                  Tải lại bài học
                </button>
              ) : (
                <button
                  type="button"
                  className="learning-button"
                  onClick={() => {
                    void progress.retry();
                  }}
                >
                  Thử lưu lại
                </button>
              )}
            </div>
          ) : (
            <p className="learning-save-status" role="status">
              {progress.status}
            </p>
          )}
          <div className="learning-tools" aria-label="Công cụ bổ trợ chưa được triển khai" />
        </div>
        <Offcanvas responsive="lg" placement="end" show={drawerOpen} onHide={() => setDrawerOpen(false)} className="learning-sidebar">
          <Offcanvas.Header closeButton>
            <Offcanvas.Title>{sidebarMode === 'ai' ? 'Hỏi AI về bài này' : 'Nội dung khóa học'}</Offcanvas.Title>
          </Offcanvas.Header>
          <Offcanvas.Body>
            <div className="learning-sidebar-heading">
              <h2>{sidebarMode === 'ai' ? 'Hỏi AI về bài này' : 'Nội dung khóa học'}</h2>
              {sidebarMode === 'ai' && (
                <button type="button" className="learning-button" onClick={() => setSidebarMode('tree')}>
                  Đóng
                </button>
              )}
            </div>
            <div hidden={sidebarMode !== 'tree'}>
              <LearningCurriculum
                course={curriculumCourse}
                lessonId={detail.lesson.id}
                tab={tab}
                onLesson={goLesson}
                onTab={changeTab}
                onExam={(examId, fromLessonId) => {
                  void transition(() => navigate(courseExamPath(course.courseId, examId, '', fromLessonId ?? detail.lesson.id)));
                }}
              />
            </div>
            <div hidden={sidebarMode !== 'ai'}>
              <LessonAi lessonId={detail.lesson.id} title={detail.lesson.title} />
            </div>
          </Offcanvas.Body>
        </Offcanvas>
      </div>
    </>
  );
}

function LessonLoader({ course, lessonId, reload }: { course: CourseLearningData; lessonId: number; reload: () => void }) {
  const loader = useCallback((signal: AbortSignal) => getLearningLesson(course.courseId, lessonId, signal), [course.courseId, lessonId]);
  const lesson = useLearningResource(loader);
  if (lesson.loading)
    return (
      <p className="learning-feedback" role="status">
        Đang tải bài học…
      </p>
    );
  if (lesson.error || !lesson.data) return <LearningFeedback text={lesson.error || 'Chưa tải được bài học.'} retry={lesson.reload} />;
  return <LessonWorkspace key={lesson.data.lesson.id} course={course} detail={lesson.data} reload={reload} />;
}

function CourseLoader({ courseId }: { courseId: number }) {
  const { lessonId } = useParams();
  const loader = useCallback((signal: AbortSignal) => getCourseLearning(courseId, signal), [courseId]);
  const course = useLearningResource(loader);
  if (course.loading)
    return (
      <p className="learning-feedback" role="status">
        Đang tải nội dung khóa học…
      </p>
    );
  if (course.error || !course.data) return <LearningFeedback text={course.error || 'Chưa tải được khóa học.'} retry={course.reload} />;
  if (!course.data.chapters.some(chapter => chapter.lessons.length))
    return <LearningFeedback text="Khóa học chưa có bài học được công bố." />;
  if (lessonId === undefined) {
    const first = course.data.resumeLessonId ?? course.data.chapters.flatMap(chapter => chapter.lessons)[0]?.id;
    return <Navigate to={lessonPath(courseId, first)} replace />;
  }
  if (!isId(lessonId)) return <LearningFeedback text="Đường dẫn bài học không hợp lệ." />;
  return <LessonLoader key={lessonId} course={course.data} lessonId={Number(lessonId)} reload={course.reload} />;
}

export default function CourseLearning() {
  const { courseId, lessonId } = useParams();
  const accountId = useAppSelector(state => state.authentication.account.id);
  return (
    <main className="lumi-course-learning">
      <div className="learning-container">
        {isId(courseId) ? (
          <CourseLoader key={`${accountId}:${courseId}:${lessonId ?? ''}`} courseId={Number(courseId)} />
        ) : (
          <LearningFeedback text="Đường dẫn khóa học không hợp lệ." />
        )}
      </div>
    </main>
  );
}
