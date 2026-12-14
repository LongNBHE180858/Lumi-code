import React, { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import { useAppSelector } from 'app/config/store';
import {
  courseExamError,
  getCourseExam,
  getCourseExamResult,
  saveCourseExamAnswer,
  startCourseExam,
  submitCourseExam,
} from './course-exam.api';
import { CourseExamAnswerQueue, examDraftStore } from './course-exam-draft';
import { courseExamBackPath, courseExamPath, examNumber, validExamId, type CourseExamAttempt } from './course-exam.model';
import './course-exams.scss';

const remainingTime = (deadline: string, offset: number) => Math.max(0, Math.ceil((Date.parse(deadline) - (Date.now() + offset)) / 1000));
const formatTime = (seconds: number) =>
  `${Math.floor(seconds / 60)
    .toString()
    .padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}`;

function ExamSession({ attempt, accountId, lessonId }: { attempt: CourseExamAttempt; accountId: number; lessonId?: number }) {
  const { courseId, examId, attemptId } = attempt;
  const navigate = useNavigate();
  const [selected, setSelected] = useState<Record<number, number | null>>(() =>
    Object.fromEntries(attempt.savedAnswers.map(answer => [answer.questionId, answer.optionId])),
  );
  const [index, setIndex] = useState(0);
  const [initialClockOffset] = useState(() => Date.parse(attempt.serverTime) - Date.now());
  const clockOffsetRef = useRef(initialClockOffset);
  const [remaining, setRemaining] = useState(() => remainingTime(attempt.deadlineAt, clockOffsetRef.current));
  const [ready, setReady] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [localError, setLocalError] = useState(false);
  const [saveState, setSaveState] = useState('Đang khôi phục bài làm…');
  const queueRef = useRef<CourseExamAnswerQueue | null>(null);
  const submittingRef = useRef(false);
  const autoRequestedRef = useRef(false);
  const aliveRef = useRef(true);

  const resultPath = courseExamPath(courseId, examId, `/attempts/${attemptId}/result`, lessonId);
  useEffect(() => {
    aliveRef.current = true;
    const store = examDraftStore(accountId, courseId, examId, attemptId);
    const queue = new CourseExamAnswerQueue(
      attempt,
      store,
      async (questionId, optionId, version) => {
        const saved = await saveCourseExamAnswer(courseId, examId, attemptId, questionId, optionId, version);
        clockOffsetRef.current = Date.parse(saved.serverTime) - Date.now();
        return saved;
      },
      () => remainingTime(attempt.deadlineAt, clockOffsetRef.current) > 0,
      () => {
        if (aliveRef.current)
          setSaveState(
            queue.conflict
              ? 'Bài làm bị xung đột. Cần tải lại.'
              : Object.keys(queue.pending).length
                ? 'Đang lưu đáp án…'
                : 'Đã lưu đáp án.',
          );
      },
    );
    queueRef.current = queue;
    void queue
      .restore()
      .then(pending => {
        if (!aliveRef.current) return;
        setSelected(previous => ({ ...previous, ...pending }));
        setReady(true);
        setSaveState(Object.keys(pending).length ? 'Có đáp án chờ đồng bộ.' : 'Đã khôi phục bài làm.');
        if (remainingTime(attempt.deadlineAt, clockOffsetRef.current) > 0) {
          void queue.flush().catch(cause => {
            if (aliveRef.current) setError(courseExamError(cause));
          });
        }
      })
      .catch(cause => {
        if (aliveRef.current) {
          setError(courseExamError(cause));
          setLocalError(true);
        }
      });

    let polling = false;
    const heartbeat = async () => {
      if (polling || submittingRef.current) return;
      polling = true;
      try {
        const info = await getCourseExam(courseId, examId);
        if (!aliveRef.current) return;
        clockOffsetRef.current = Date.parse(info.serverTime) - Date.now();
        setRemaining(remainingTime(attempt.deadlineAt, clockOffsetRef.current));
        if (info.inProgressAttemptId !== attemptId) {
          await getCourseExamResult(courseId, examId, attemptId);
          await queue.clear();
          if (aliveRef.current) navigate(resultPath, { replace: true });
        } else if (remainingTime(attempt.deadlineAt, clockOffsetRef.current) > 0 && !queue.conflict) {
          await queue.flush();
        }
      } catch (cause) {
        if (aliveRef.current) setError(courseExamError(cause));
      } finally {
        polling = false;
      }
    };
    const clock = window.setInterval(() => setRemaining(remainingTime(attempt.deadlineAt, clockOffsetRef.current)), 1000);
    const timer = window.setInterval(() => void heartbeat(), 10000);
    const online = () => void heartbeat();
    const beforeUnload = (event: BeforeUnloadEvent) => {
      if (Object.keys(queue.pending).length) {
        event.preventDefault();
        event.returnValue = '';
      }
    };
    window.addEventListener('online', online);
    window.addEventListener('beforeunload', beforeUnload);
    return () => {
      aliveRef.current = false;
      queue.stop();
      window.clearInterval(clock);
      window.clearInterval(timer);
      window.removeEventListener('online', online);
      window.removeEventListener('beforeunload', beforeUnload);
    };
  }, [attempt, accountId, courseId, examId, attemptId, navigate, resultPath]);

  const choose = async (questionId: number, optionId: number | null) => {
    const queue = queueRef.current;
    if (!queue || !ready || submittingRef.current || remaining === 0 || queue.conflict) return;
    setSelected(previous => ({ ...previous, [questionId]: optionId }));
    setError(null);
    try {
      await queue.select(questionId, optionId);
    } catch (cause) {
      setError(courseExamError(cause));
      setLocalError(true);
      return;
    }
    try {
      await queue.flush();
    } catch (cause) {
      if (aliveRef.current) setError(courseExamError(cause));
    }
  };

  const submit = async (automatic = false) => {
    const queue = queueRef.current;
    if (!queue || submittingRef.current || !ready) return;
    const unanswered = attempt.questions.filter(question => selected[question.id] == null).length;
    if (!automatic && unanswered > 0 && !window.confirm(`Bạn còn ${unanswered} câu chưa trả lời. Vẫn nộp bài?`)) return;
    submittingRef.current = true;
    setBusy(true);
    setError(null);
    try {
      if (remainingTime(attempt.deadlineAt, clockOffsetRef.current) > 0) await queue.flush();
      else await queue.settle();
      const result = await submitCourseExam(courseId, examId, attemptId, queue.rowVersion);
      // Đã nộp thành công: lỗi dọn cache không được khiến người học nộp lại.
      await queue.clear().catch(() => undefined);
      if (aliveRef.current) navigate(courseExamPath(courseId, examId, `/attempts/${result.attemptId}/result`, lessonId), { replace: true });
    } catch (cause) {
      if (aliveRef.current) {
        setError(courseExamError(cause));
        setBusy(false);
      }
      submittingRef.current = false;
    }
  };
  useEffect(() => {
    if (remaining === 0 && ready && !autoRequestedRef.current && !submittingRef.current) {
      autoRequestedRef.current = true;
      void submit(true);
    }
  });

  const retrySave = async () => {
    setError(null);
    try {
      await queueRef.current?.flush();
    } catch (cause) {
      setError(courseExamError(cause));
    }
  };
  const restoreServerAnswers = async () => {
    if (!window.confirm('Bỏ các thay đổi chưa đồng bộ trên máy này và tải đáp án đang lưu trên máy chủ?')) return;
    try {
      await queueRef.current?.settle().catch(() => undefined);
      await examDraftStore(accountId, courseId, examId, attemptId).clear();
      window.location.reload();
    } catch (cause) {
      setError(courseExamError(cause));
    }
  };
  const back = async () => {
    if (busy) return;
    try {
      await queueRef.current?.flush();
    } catch {
      if (!window.confirm('Có đáp án chưa đồng bộ. Vẫn rời bài kiểm tra? Thời gian làm bài tiếp tục chạy.')) return;
    }
    navigate(courseExamBackPath(courseId, lessonId));
  };

  const question = attempt.questions[index];
  const answered = attempt.questions.filter(item => selected[item.id] != null).length;
  const locked = busy || !ready || localError || remaining === 0 || queueRef.current?.conflict;
  return (
    <>
      <button type="button" className="course-exam-back" disabled={busy} onClick={() => void back()}>
        ← Quay lại khóa học
      </button>
      <header className="course-exam-hero">
        <span className="course-exam-kicker">PHÒNG KIỂM TRA</span>
        <h1>{attempt.title}</h1>
        <p>
          {attempt.questions.length} câu hỏi · {answered} câu đã trả lời
        </p>
      </header>
      <div className="course-exam-timer-bar">
        <span>
          Câu {index + 1}/{attempt.questions.length}
        </span>
        <strong role="timer" aria-label="Thời gian còn lại" className={remaining <= 60 ? 'is-urgent' : ''}>
          {formatTime(remaining)}
        </strong>
        <span role="status">{saveState}</span>
      </div>
      {error && (
        <div className="course-exam-alert" role="alert">
          <p>{error}</p>
          {queueRef.current?.conflict || localError ? (
            <button type="button" onClick={() => void restoreServerAnswers()}>
              Dùng đáp án trên máy chủ
            </button>
          ) : remaining > 0 ? (
            <button type="button" onClick={() => void retrySave()}>
              Thử đồng bộ lại
            </button>
          ) : (
            <button type="button" disabled={busy} onClick={() => void submit(true)}>
              Kiểm tra và nộp lại
            </button>
          )}
        </div>
      )}
      {remaining === 0 && (
        <p className="course-exam-note" role="status">
          Đã hết giờ. Hệ thống nộp các đáp án đã lưu trên máy chủ; không nhận thêm lựa chọn.
        </p>
      )}
      <div className="course-exam-layout">
        <aside className="course-exam-panel course-exam-question-map" aria-label="Danh sách câu hỏi">
          <span className="course-exam-kicker">BẢN ĐỒ CÂU HỎI</span>
          <h2>
            {answered}/{attempt.questions.length} đã trả lời
          </h2>
          <div>
            {attempt.questions.map((item, position) => (
              <button
                type="button"
                key={item.id}
                aria-label={`Câu ${position + 1}${selected[item.id] != null ? ', đã trả lời' : ', chưa trả lời'}`}
                aria-current={position === index ? 'step' : undefined}
                className={selected[item.id] != null ? 'is-answered' : ''}
                onClick={() => setIndex(position)}
              >
                {position + 1}
              </button>
            ))}
          </div>
          <p>Có thể chọn số câu để quay lại.</p>
        </aside>
        <section className="course-exam-panel course-exam-question" aria-label="Câu hỏi hiện tại">
          {question && (
            <>
              <span className="course-exam-kicker">
                CÂU {index + 1} · {examNumber(question.score)} ĐIỂM
              </span>
              <h2>{question.content}</h2>
              <fieldset disabled={locked}>
                <legend>Chọn một đáp án</legend>
                {question.options.map((option, position) => (
                  <label key={option.id} className={selected[question.id] === option.id ? 'is-selected' : ''}>
                    <input
                      type="radio"
                      name={`question-${question.id}`}
                      checked={selected[question.id] === option.id}
                      onChange={() => void choose(question.id, option.id)}
                    />
                    <span>
                      {String.fromCharCode(65 + position)}. {option.content}
                    </span>
                  </label>
                ))}
              </fieldset>
              <button type="button" disabled={locked || selected[question.id] == null} onClick={() => void choose(question.id, null)}>
                Bỏ lựa chọn
              </button>
            </>
          )}
          <div className="course-exam-actions">
            <button type="button" disabled={index === 0} onClick={() => setIndex(value => value - 1)}>
              ← Câu trước
            </button>
            <button type="button" disabled={index >= attempt.questions.length - 1} onClick={() => setIndex(value => value + 1)}>
              Câu tiếp →
            </button>
          </div>
          <div className="course-exam-submit">
            <span>
              {answered}/{attempt.questions.length} câu đã trả lời
            </span>
            <button
              type="button"
              className="course-exam-primary"
              disabled={busy || !ready || localError || queueRef.current?.conflict}
              onClick={() => void submit(remaining === 0)}
            >
              {busy ? 'Đang nộp bài…' : 'Nộp bài kiểm tra'}
            </button>
          </div>
        </section>
      </div>
    </>
  );
}

export default function CourseExamTakePage() {
  const { courseId, examId, attemptId } = useParams();
  const [search] = useSearchParams();
  const lessonId = validExamId(search.get('lessonId')) ? Number(search.get('lessonId')) : undefined;
  const accountId = useAppSelector(state => state.authentication.account.id);
  const navigate = useNavigate();
  const [attempt, setAttempt] = useState<CourseExamAttempt | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const valid = validExamId(courseId) && validExamId(examId) && validExamId(attemptId) && !!accountId;
  useEffect(() => {
    if (!valid) return;
    let active = true;
    setAttempt(null);
    setError(null);
    const load = async () => {
      const info = await getCourseExam(Number(courseId), Number(examId));
      if (!active) return;
      // Không tạo lượt mới khi tải lại đường dẫn của lượt đã nộp.
      if (info.inProgressAttemptId !== Number(attemptId)) {
        await getCourseExamResult(Number(courseId), Number(examId), Number(attemptId));
        if (active)
          navigate(courseExamPath(Number(courseId), Number(examId), `/attempts/${attemptId}/result`, lessonId), { replace: true });
        return;
      }
      if (!info.canResume) throw new Error(info.blockReason || 'Bài kiểm tra chưa thể tiếp tục.');
      const resumed = await startCourseExam(Number(courseId), Number(examId));
      if (!active) return;
      if (resumed.attemptId !== Number(attemptId)) throw new Error('Lượt kiểm tra đã thay đổi. Hãy quay lại thông tin đề.');
      setAttempt(resumed);
    };
    void load().catch(cause => {
      if (active) setError(courseExamError(cause));
    });
    return () => {
      active = false;
    };
  }, [valid, courseId, examId, attemptId, accountId, navigate, lessonId, revision]);
  return (
    <main className="lumi-course-exams">
      {!valid ? (
        <p role="alert">Đường dẫn bài làm không hợp lệ hoặc chưa đăng nhập.</p>
      ) : error ? (
        <div role="alert" className="course-exam-alert">
          <p>{error}</p>
          <button type="button" onClick={() => setRevision(value => value + 1)}>
            Thử tải lại
          </button>
          <Link to={courseExamPath(Number(courseId), Number(examId), '', lessonId)}>Thông tin bài kiểm tra</Link>
        </div>
      ) : attempt ? (
        <ExamSession key={`${accountId}:${attempt.attemptId}`} attempt={attempt} accountId={accountId} lessonId={lessonId} />
      ) : (
        <p role="status">Đang khôi phục bài kiểm tra…</p>
      )}
    </main>
  );
}
