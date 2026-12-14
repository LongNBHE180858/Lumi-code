import React, { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import { courseExamError, getCourseExam, startCourseExam } from './course-exam.api';
import { courseExamBackPath, courseExamPath, examNumber, validExamId, type CourseExamOverview } from './course-exam.model';
import './course-exams.scss';

export function CourseExamInfo({ courseId, examId, lessonId }: { courseId: number; examId: number; lessonId?: number }) {
  const [overview, setOverview] = useState<CourseExamOverview | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const [busy, setBusy] = useState(false);
  const startingRef = useRef(false);
  const navigate = useNavigate();
  useEffect(() => {
    const controller = new AbortController();
    setOverview(null);
    setError(null);
    void getCourseExam(courseId, examId, controller.signal)
      .then(data => {
        if (!controller.signal.aborted) setOverview(data);
      })
      .catch(cause => {
        if (!controller.signal.aborted) setError(courseExamError(cause));
      });
    return () => controller.abort();
  }, [courseId, examId, revision]);

  const start = async () => {
    if (overview?.hasPassed && !overview.canResume) return;
    if (startingRef.current) return;
    startingRef.current = true;
    setBusy(true);
    setError(null);
    try {
      const attempt = await startCourseExam(courseId, examId);
      navigate(courseExamPath(courseId, examId, `/attempts/${attempt.attemptId}/take`, lessonId));
    } catch (cause) {
      setError(courseExamError(cause));
    } finally {
      startingRef.current = false;
      setBusy(false);
    }
  };

  return (
    <section className="course-exam-info" aria-label="Thông tin bài kiểm tra">
      {error && (
        <div role="alert" className="course-exam-alert">
          <p>{error}</p>
          <button type="button" onClick={() => setRevision(value => value + 1)}>
            Tải lại thông tin
          </button>
        </div>
      )}
      {!overview && !error && <p role="status">Đang tải thông tin bài kiểm tra…</p>}
      {overview && (
        <>
          <header className="course-exam-hero">
            <span className="course-exam-kicker">BÀI KIỂM TRA</span>
            <h2>{overview.title}</h2>
            <p>
              {overview.questionCount} câu hỏi ·{' '}
              {(overview.durationMinutes ?? 0) > 0 ? `${overview.durationMinutes} phút` : 'Theo giờ đóng đề'}
            </p>
            {overview.hasPassed && <span className="course-exam-badge">✓ Đã đạt bài kiểm tra</span>}
          </header>
          <dl className="course-exam-stats">
            <div>
              <dt>Điều kiện đạt</dt>
              <dd>Từ {examNumber(overview.passScore)}%</dd>
            </div>
            <div>
              <dt>Số lượt làm</dt>
              <dd>Được làm lại đến khi đạt</dd>
            </div>
            <div>
              <dt>Đã hoàn thành</dt>
              <dd>{overview.completedAttempts} lượt</dd>
            </div>
            <div>
              <dt>Điểm cao nhất</dt>
              <dd>
                {overview.bestAttempt
                  ? `${examNumber(overview.bestAttempt.earnedScore)}/${examNumber(overview.bestAttempt.totalScore)} (${examNumber(overview.bestAttempt.scorePercent)}%)`
                  : 'Chưa có'}
              </dd>
            </div>
          </dl>
          {(overview.opensAt || overview.closesAt) && (
            <p className="course-exam-note">
              {overview.opensAt && `Mở: ${new Date(overview.opensAt).toLocaleString('vi-VN')}. `}
              {overview.closesAt && `Đóng: ${new Date(overview.closesAt).toLocaleString('vi-VN')}.`}
            </p>
          )}
          {overview.canResume && overview.deadlineAt && (
            <p className="course-exam-note">Bạn có bài đang làm, hạn nộp: {new Date(overview.deadlineAt).toLocaleString('vi-VN')}.</p>
          )}
          {overview.blockReason && !overview.hasPassed && (
            <p role="status" className="course-exam-alert">
              {overview.blockReason}
            </p>
          )}
          <div className="course-exam-actions">
            {(!overview.hasPassed || overview.canResume) && (
              <button
                type="button"
                className="course-exam-primary"
                disabled={busy || (!overview.canStart && !overview.canResume)}
                onClick={() => void start()}
              >
                {busy
                  ? 'Đang mở bài…'
                  : overview.canResume
                    ? 'Tiếp tục làm bài'
                    : overview.completedAttempts
                      ? 'Làm lại bài kiểm tra'
                      : 'Bắt đầu làm bài'}
              </button>
            )}
            {overview.latestAttempt && (
              <Link to={courseExamPath(courseId, examId, `/attempts/${overview.latestAttempt.attemptId}/result`, lessonId)}>
                Xem kết quả gần nhất
              </Link>
            )}
            {overview.bestAttempt && overview.bestAttempt.attemptId !== overview.latestAttempt?.attemptId && (
              <Link to={courseExamPath(courseId, examId, `/attempts/${overview.bestAttempt.attemptId}/result`, lessonId)}>
                Xem lượt điểm cao nhất
              </Link>
            )}
          </div>
        </>
      )}
    </section>
  );
}

export default function CourseExamOverviewPage() {
  const { courseId, examId } = useParams();
  const [search] = useSearchParams();
  const lessonId = validExamId(search.get('lessonId')) ? Number(search.get('lessonId')) : undefined;
  if (!validExamId(courseId) || !validExamId(examId))
    return (
      <main className="lumi-course-exams">
        <p role="alert">Đường dẫn bài kiểm tra không hợp lệ.</p>
      </main>
    );
  return (
    <main className="lumi-course-exams">
      <Link className="course-exam-back" to={courseExamBackPath(Number(courseId), lessonId)}>
        ← Quay lại khóa học
      </Link>
      <CourseExamInfo key={`${courseId}:${examId}`} courseId={Number(courseId)} examId={Number(examId)} lessonId={lessonId} />
    </main>
  );
}
