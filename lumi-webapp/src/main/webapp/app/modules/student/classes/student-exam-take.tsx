import React, { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { useNavigate, useParams } from 'react-router';
import { MathText } from 'app/shared/components/math-text';
import { classroomError } from 'app/shared/util/classroom-api';
import {
  getStudentExams,
  recordExamViolation,
  saveClassExamAnswers,
  sendExamHeartbeat,
  startClassExam,
  submitClassExam,
  type ExamAttempt,
} from 'app/shared/util/class-exam-api';
import '../classroom.scss';
import './student-exam-pages.scss';

const timeLeft = (deadlineAt: string | null): number | null =>
  deadlineAt ? Math.max(0, Math.ceil((new Date(deadlineAt).getTime() - Date.now()) / 1000)) : null;

const formatTime = (seconds: number | null): string => {
  if (seconds === null) return 'Không giới hạn';
  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  const remaining = seconds % 60;
  return [hours, minutes, remaining]
    .filter((_, index) => hours > 0 || index > 0)
    .map(part => String(part).padStart(2, '0'))
    .join(':');
};

export const StudentExamTake: React.FC = () => {
  const { id, examId: examIdParam } = useParams();
  const classId = Number(id);
  const examId = Number(examIdParam);
  const navigate = useNavigate();
  const [attempt, setAttempt] = useState<ExamAttempt | null>(null);
  const [title, setTitle] = useState('Bài kiểm tra');
  const [assessmentType, setAssessmentType] = useState<'EXAM' | 'PRACTICE' | null>(null);
  const [selected, setSelected] = useState<Record<number, number>>({});
  const [currentQuestionIndex, setCurrentQuestionIndex] = useState(0);
  const [remainingSeconds, setRemainingSeconds] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [antiCheatNotice, setAntiCheatNotice] = useState<string | null>(null);
  const [violationCount, setViolationCount] = useState(0);
  const [monitoringEnabled, setMonitoringEnabled] = useState(false);
  const [isFullscreen, setIsFullscreen] = useState(false);
  const submittingRef = useRef(false);
  const lastViolationAtRef = useRef(0);
  const enteredFullscreenRef = useRef(false);
  const latestAnswers = useRef<Record<number, number>>({});
  const pendingSave = useRef<Promise<void>>(Promise.resolve());
  const saveVersion = useRef(0);
  const [saveState, setSaveState] = useState<'saving' | 'saved' | 'error' | null>(null);
  const [needAccessCode, setNeedAccessCode] = useState(false);
  const [accessCodeInput, setAccessCodeInput] = useState('');
  const [accessCodeError, setAccessCodeError] = useState<string | null>(null);
  const [verifyingCode, setVerifyingCode] = useState(false);

  const beginExamAttempt = (code?: string) => {
    setLoading(true);
    setError(null);
    setAccessCodeError(null);
    return startClassExam(classId, examId, code)
      .then(data => {
        setAttempt(data);
        setMonitoringEnabled(data.monitoringEnabled === true);
        setNeedAccessCode(false);
        setAccessCodeInput('');
        setCurrentQuestionIndex(0);
        const restored = (data.savedAnswers ?? []).reduce<Record<number, number>>((choices, answer) => {
          if (answer.optionId != null) choices[answer.questionId] = answer.optionId;
          return choices;
        }, {});
        latestAnswers.current = restored;
        setSelected(restored);
        setSaveState(null);
        setRemainingSeconds(timeLeft(data.deadlineAt));
      })
      .catch(cause => {
        const message = classroomError(cause);
        if (code !== undefined || message.includes('mã')) {
          setNeedAccessCode(true);
          setAccessCodeError(message);
        } else {
          setError(message);
        }
      })
      .finally(() => {
        setLoading(false);
        setVerifyingCode(false);
      });
  };

  useEffect(() => {
    if (!Number.isSafeInteger(classId) || classId <= 0 || !Number.isSafeInteger(examId) || examId <= 0) {
      setError('Đường dẫn bài kiểm tra không hợp lệ.');
      setLoading(false);
      return;
    }
    let active = true;
    setLoading(true);
    setError(null);
    setNeedAccessCode(false);
    setAccessCodeError(null);
    void getStudentExams(classId)
      .then(exams => {
        if (!active) return;
        const exam = exams.find(item => item.id === examId);
        setTitle(exam?.title ?? 'Bài kiểm tra');
        setAssessmentType(exam?.assessmentType === 'PRACTICE' ? 'PRACTICE' : 'EXAM');
        if (exam?.requiresAccessCode) {
          setNeedAccessCode(true);
          setLoading(false);
          return;
        }
        void beginExamAttempt();
      })
      .catch(() => {
        if (!active) return;
        void beginExamAttempt();
      });
    return () => {
      active = false;
    };
  }, [classId, examId]);

  const handleSubmitAccessCode = (event: React.FormEvent) => {
    event.preventDefault();
    const cleaned = accessCodeInput.trim();
    if (!/^\d{6}$/.test(cleaned)) {
      setAccessCodeError('Vui lòng nhập đủ 6 chữ số của mã vào bài.');
      return;
    }
    setVerifyingCode(true);
    void beginExamAttempt(cleaned);
  };

  useEffect(() => {
    if (!attempt?.deadlineAt) return;
    const update = () => setRemainingSeconds(timeLeft(attempt.deadlineAt));
    update();
    const interval = window.setInterval(update, 1000);
    return () => window.clearInterval(interval);
  }, [attempt]);

  useLayoutEffect(() => {
    if (!attempt || !monitoringEnabled) return;
    let active = true;
    const stopMonitoring = () => {
      setMonitoringEnabled(false);
      setAntiCheatNotice(null);
      setViolationCount(0);
    };
    const reportViolation = (
      type: 'TAB_SWITCH' | 'WINDOW_BLUR' | 'FULLSCREEN_EXIT' | 'FORBIDDEN_SHORTCUT' | 'CONTEXT_MENU',
      detail: string,
      fallbackMessage: string,
    ) => {
      if (submittingRef.current) return;
      const now = Date.now();
      if (now - lastViolationAtRef.current < 2000) {
        setAntiCheatNotice(fallbackMessage);
        return;
      }
      lastViolationAtRef.current = now;
      setAntiCheatNotice(fallbackMessage);
      void recordExamViolation(classId, examId, attempt.attemptId, type, detail)
        .then(res => {
          if (!active) return;
          if (res.monitoringStatus === 'DISABLED') {
            stopMonitoring();
            return;
          }
          setViolationCount(res.violationCount);
          setAntiCheatNotice(res.message);
          if (res.locked) {
            navigate('/student/classes/' + classId + '/exams/' + examId + '/attempts/' + attempt.attemptId + '/result', { replace: true });
          }
        })
        .catch(() => undefined);
    };

    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.repeat || event.isComposing) return;
      const key = event.key.toUpperCase();
      if (event.key === 'Escape' && document.fullscreenElement) {
        reportViolation(
          'FULLSCREEN_EXIT',
          'Nhấn Esc để thoát toàn màn hình',
          'Cảnh báo: Bạn vừa thoát chế độ toàn màn hình khi đang làm bài!',
        );
        return;
      }
      const isForbiddenShortcut =
        event.key === 'F12' ||
        ((event.ctrlKey || event.metaKey) && event.shiftKey && (key === 'I' || key === 'J' || key === 'C')) ||
        (event.metaKey && event.altKey && (key === 'I' || key === 'J' || key === 'C')) ||
        ((event.ctrlKey || event.metaKey) && (key === 'U' || key === 'C' || key === 'V' || key === 'X' || key === 'S' || key === 'P'));
      if (isForbiddenShortcut) {
        event.preventDefault();
        reportViolation(
          'FORBIDDEN_SHORTCUT',
          `Phím tắt bị cấm (${event.key})`,
          'Không được phép mở F12 / công cụ nhà phát triển hoặc sao chép trong lúc làm bài kiểm tra!',
        );
      }
    };
    const handleContextMenu = (event: MouseEvent) => {
      event.preventDefault();
      reportViolation('CONTEXT_MENU', 'Mở menu chuột phải', 'Không được phép sử dụng chuột phải trong lúc làm bài kiểm tra!');
    };
    const handleClipboard = (event: ClipboardEvent) => {
      event.preventDefault();
      reportViolation(
        'FORBIDDEN_SHORTCUT',
        `Sử dụng ${event.type} trong lúc làm bài`,
        'Không được phép sao chép, cắt hoặc dán trong lúc làm bài kiểm tra!',
      );
    };
    const handleVisibilityChange = () => {
      if (document.visibilityState === 'hidden') {
        reportViolation(
          'TAB_SWITCH',
          'Chuyển tab hoặc thu nhỏ trình duyệt',
          'Cảnh báo: Không được phép chuyển tab trong khi làm bài kiểm tra!',
        );
      }
    };
    const handleBlur = () => {
      if (document.visibilityState === 'visible') {
        reportViolation('WINDOW_BLUR', 'Mất tiêu điểm cửa sổ làm bài', 'Cảnh báo: Không được phép rời khỏi cửa sổ làm bài kiểm tra!');
      }
    };
    const handleFullscreenChange = () => {
      const active = Boolean(document.fullscreenElement);
      setIsFullscreen(active);
      if (active) {
        enteredFullscreenRef.current = true;
      } else if (enteredFullscreenRef.current) {
        reportViolation('FULLSCREEN_EXIT', 'Thoát chế độ toàn màn hình', 'Cảnh báo: Bạn vừa thoát chế độ toàn màn hình khi đang làm bài!');
      }
    };

    window.addEventListener('keydown', handleKeyDown);
    window.addEventListener('contextmenu', handleContextMenu);
    document.addEventListener('copy', handleClipboard);
    document.addEventListener('cut', handleClipboard);
    document.addEventListener('paste', handleClipboard);
    document.addEventListener('visibilitychange', handleVisibilityChange);
    window.addEventListener('blur', handleBlur);
    document.addEventListener('fullscreenchange', handleFullscreenChange);

    const heartbeatTimer = window.setInterval(() => {
      if (!submittingRef.current) {
        void sendExamHeartbeat(classId, examId, attempt.attemptId)
          .then(res => {
            if (!active) return;
            if (res?.monitoringStatus === 'DISABLED') {
              stopMonitoring();
              return;
            }
            if (res?.forceSubmitted && !submittingRef.current) {
              submittingRef.current = true;
              navigate(`/student/classes/${classId}/exams/${examId}/attempts/${attempt.attemptId}/result`, { replace: true });
            }
          })
          .catch(() => undefined);
      }
    }, 5_000);

    return () => {
      active = false;
      window.removeEventListener('keydown', handleKeyDown);
      window.removeEventListener('contextmenu', handleContextMenu);
      document.removeEventListener('copy', handleClipboard);
      document.removeEventListener('cut', handleClipboard);
      document.removeEventListener('paste', handleClipboard);
      document.removeEventListener('visibilitychange', handleVisibilityChange);
      window.removeEventListener('blur', handleBlur);
      document.removeEventListener('fullscreenchange', handleFullscreenChange);
      window.clearInterval(heartbeatTimer);
    };
  }, [attempt, monitoringEnabled, classId, examId, navigate]);

  const enterFullscreen = async () => {
    try {
      await document.documentElement.requestFullscreen();
      setIsFullscreen(true);
      enteredFullscreenRef.current = true;
    } catch {
      setAntiCheatNotice('Trình duyệt không hỗ trợ hoặc đã chặn chế độ toàn màn hình.');
    }
  };

  useEffect(() => {
    if (!antiCheatNotice) return;
    const timer = window.setTimeout(() => setAntiCheatNotice(null), 5000);
    return () => window.clearTimeout(timer);
  }, [antiCheatNotice]);

  const persistAnswers = () => {
    if (!attempt || submittingRef.current || remainingSeconds === 0) return;
    const version = ++saveVersion.current;
    setSaveState('saving');
    pendingSave.current = pendingSave.current.then(async () => {
      if (version !== saveVersion.current) return;
      const answers = Object.entries(latestAnswers.current).map(([questionId, optionId]) => ({ questionId: Number(questionId), optionId }));
      try {
        await saveClassExamAnswers(classId, examId, attempt.attemptId, answers);
        if (version === saveVersion.current) setSaveState('saved');
      } catch {
        if (version === saveVersion.current) setSaveState('error');
      }
    });
  };

  useEffect(() => {
    if (!attempt || saveState !== 'error') return;
    window.addEventListener('online', persistAnswers);
    return () => window.removeEventListener('online', persistAnswers);
  }, [attempt, saveState, remainingSeconds]);

  const submit = async (automatic: boolean) => {
    if (!attempt || submittingRef.current) return;
    if (!automatic && remainingSeconds !== 0) {
      const unanswered = attempt.questions.length - Object.keys(selected).length;
      if (unanswered > 0 && !window.confirm(`Bạn còn ${unanswered} câu chưa trả lời. Vẫn nộp bài?`)) return;
    }
    submittingRef.current = true;
    setBusy(true);
    setError(null);
    try {
      const answers =
        automatic || remainingSeconds === 0
          ? undefined
          : attempt.questions.map(question => ({ questionId: question.id, optionId: selected[question.id] ?? null }));
      const result = await submitClassExam(classId, examId, attempt.attemptId, answers);
      navigate(`/student/classes/${classId}/exams/${examId}/attempts/${result.attemptId}/result`, { replace: true });
    } catch (cause) {
      setError(classroomError(cause));
      submittingRef.current = false;
      setBusy(false);
    }
  };

  useEffect(() => {
    if (attempt && remainingSeconds === 0 && !submittingRef.current) void submit(true);
  }, [attempt, remainingSeconds]);

  const isPractice = (attempt?.assessmentType ?? assessmentType) === 'PRACTICE';
  const answeredCount = attempt ? attempt.questions.filter(question => selected[question.id] != null).length : 0;
  const currentQuestion = attempt?.questions[currentQuestionIndex];
  const showQuestion = (index: number) => {
    if (!attempt || index < 0 || index >= attempt.questions.length) return;
    setCurrentQuestionIndex(index);
    window.requestAnimationFrame(() => {
      document.getElementById('exam-current-question')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
    });
  };

  return (
    <main className="classroom-page exam-space exam-take-page">
      <button type="button" className="classroom-back" onClick={() => navigate(`/student/classes/${classId}/exams`)}>
        ← Danh sách bài kiểm tra
      </button>
      <header className="exam-take-hero">
        <div>
          <span className="exam-space-kicker">{isPractice ? 'PHÒNG LUYỆN TẬP' : 'PHÒNG KIỂM TRA'}</span>
          <h1>{title}</h1>
          <p>{attempt ? `${attempt.questions.length} câu hỏi · ${answeredCount} câu đã trả lời` : 'Đang chuẩn bị bài kiểm tra của bạn'}</p>
        </div>
      </header>
      {attempt && (
        <div className="exam-take-sticky-bar">
          <div>
            <small>ĐANG LÀM BÀI</small>
            <strong>
              Câu {currentQuestionIndex + 1}/{attempt.questions.length}
            </strong>
          </div>
          <div className="classroom-member-actions">
            <div
              className={`classroom-exam-timer${remainingSeconds !== null && remainingSeconds <= 60 ? ' is-urgent' : ''}`}
              role="timer"
              aria-label="Thời gian còn lại"
            >
              <small>THỜI GIAN CÒN LẠI</small>
              <strong>{formatTime(remainingSeconds)}</strong>
            </div>
            <button type="button" className="btn-pill-primary" disabled={busy} onClick={() => void submit(false)}>
              {busy ? 'Đang nộp...' : 'Nộp bài ngay'}
            </button>
          </div>
        </div>
      )}
      {attempt && monitoringEnabled && !isFullscreen && (
        <div className="exam-proctor-banner" role="status">
          <span>Chế độ giám sát đang bật (Vi phạm: {violationCount}/3). Hãy bật toàn màn hình để làm bài ổn định.</span>
          <button type="button" className="classroom-secondary-action" onClick={() => void enterFullscreen()}>
            Bật toàn màn hình
          </button>
        </div>
      )}
      {loading && <p className="exam-space-loading">Đang mở bài kiểm tra...</p>}
      {antiCheatNotice && (
        <div
          className={`classroom-error${violationCount === 1 ? ' is-warning' : ''}`}
          role="alert"
          style={{ display: 'inline-flex', alignItems: 'center', gap: '8px' }}
        >
          <span>{antiCheatNotice}</span>
          <button
            type="button"
            style={{
              border: 'none',
              background: 'transparent',
              color: 'inherit',
              padding: '0 4px',
              fontSize: '14px',
              fontWeight: 700,
              cursor: 'pointer',
              lineHeight: 1,
            }}
            aria-label="Đóng cảnh báo"
            onClick={() => setAntiCheatNotice(null)}
          >
            ✕
          </button>
        </div>
      )}
      {error && (
        <p className="classroom-error" role="alert">
          {error}
        </p>
      )}
      {!loading && !attempt && !needAccessCode && (
        <button type="button" className="exam-take-back-action" onClick={() => navigate(`/student/classes/${classId}/exams`)}>
          Về danh sách bài kiểm tra
        </button>
      )}
      {needAccessCode && !attempt && (
        <div className="classroom-code-modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="exam-access-code-title">
          <form className="classroom-code-modal" onSubmit={handleSubmitAccessCode}>
            <span className="exam-space-kicker">XÁC THỰC VÀO PHÒNG THI</span>
            <h2 id="exam-access-code-title">Nhập mã vào bài kiểm tra</h2>
            <p>
              Bài kiểm tra <strong>{title}</strong> yêu cầu mã gồm 6 chữ số do giáo viên cung cấp.
            </p>
            <label htmlFor="exam-access-code-input" className="classroom-code-input-label">
              Mã vào bài (6 chữ số)
            </label>
            <input
              id="exam-access-code-input"
              type="text"
              inputMode="numeric"
              autoComplete="one-time-code"
              maxLength={6}
              autoFocus
              className="classroom-code-input"
              placeholder="000000"
              value={accessCodeInput}
              onChange={e => {
                setAccessCodeInput(e.target.value.replace(/\D/g, '').slice(0, 6));
                setAccessCodeError(null);
              }}
            />
            {accessCodeError && (
              <p className="classroom-error" role="alert">
                {accessCodeError}
              </p>
            )}
            <div className="classroom-code-modal-actions">
              <button type="button" className="classroom-outline-button" onClick={() => navigate(`/student/classes/${classId}/exams`)}>
                Quay lại
              </button>
              <button type="submit" className="btn-pill-primary" disabled={verifyingCode}>
                {verifyingCode ? 'Đang kiểm tra...' : 'Vào làm bài'}
              </button>
            </div>
          </form>
        </div>
      )}
      {attempt && (
        <div className="classroom-exam-form">
          <div className="exam-attempt-layout">
            <aside className="exam-attempt-rail" aria-label="Tiến độ câu hỏi">
              <span className="exam-space-kicker">BẢN ĐỒ CÂU HỎI</span>
              <strong>
                {answeredCount}/{attempt.questions.length} đã trả lời
              </strong>
              <div className="exam-attempt-progress">
                <span style={{ width: `${attempt.questions.length ? (answeredCount / attempt.questions.length) * 100 : 0}%` }} />
              </div>
              <div className="exam-question-jump">
                {attempt.questions.map((question, index) => (
                  <button
                    type="button"
                    className={`${selected[question.id] != null ? 'is-answered' : ''}${index === currentQuestionIndex ? ' is-current' : ''}`}
                    key={question.id}
                    aria-label={`Đến câu ${index + 1}`}
                    aria-current={index === currentQuestionIndex ? 'step' : undefined}
                    onClick={() => showQuestion(index)}
                  >
                    {index + 1}
                  </button>
                ))}
              </div>
              <small>Chọn số câu để chuyển nhanh.</small>
            </aside>
            <div className="exam-attempt-questions">
              {currentQuestion && (
                <fieldset
                  id="exam-current-question"
                  className="classroom-exam-question"
                  key={currentQuestion.id}
                  disabled={busy || remainingSeconds === 0}
                >
                  <legend>
                    <span>Câu {currentQuestionIndex + 1}</span> <MathText>{currentQuestion.content}</MathText>{' '}
                    <small>{currentQuestion.points} điểm</small>
                  </legend>
                  {currentQuestion.options.map(option => (
                    <label
                      className={`classroom-choice${selected[currentQuestion.id] === option.id ? ' is-selected' : ''}`}
                      key={option.id}
                    >
                      <input
                        type="radio"
                        name={`question-${currentQuestion.id}`}
                        checked={selected[currentQuestion.id] === option.id}
                        onChange={() => {
                          latestAnswers.current = { ...latestAnswers.current, [currentQuestion.id]: option.id };
                          setSelected(latestAnswers.current);
                          persistAnswers();
                        }}
                      />
                      <MathText>{option.content}</MathText>
                    </label>
                  ))}
                </fieldset>
              )}
              {remainingSeconds === 0 && <p className="classroom-notice">Đã hết thời gian. Hệ thống đang chốt bài từ đáp án đã lưu.</p>}
              <div className="exam-take-submit-bar">
                <div>
                  <strong>
                    Đã trả lời {answeredCount}/{attempt.questions.length} câu
                  </strong>
                  <small role="status">
                    {saveState === 'saving'
                      ? 'Đang lưu đáp án…'
                      : saveState === 'saved'
                        ? 'Đã lưu đáp án'
                        : 'Đáp án được lưu khi bạn chọn.'}
                  </small>
                  {saveState === 'error' && (
                    <button type="button" className="classroom-outline-button" onClick={persistAnswers} disabled={remainingSeconds === 0}>
                      Chưa lưu được đáp án · Thử lại
                    </button>
                  )}
                </div>
                <div className="exam-take-navigation">
                  <button
                    type="button"
                    className="is-secondary"
                    disabled={currentQuestionIndex === 0 || busy}
                    onClick={() => showQuestion(currentQuestionIndex - 1)}
                  >
                    Câu trước
                  </button>
                  {currentQuestionIndex < attempt.questions.length - 1 ? (
                    <button type="button" disabled={busy} onClick={() => showQuestion(currentQuestionIndex + 1)}>
                      Câu tiếp →
                    </button>
                  ) : (
                    <button type="button" disabled={busy} onClick={() => void submit(false)}>
                      {busy ? 'Đang nộp bài...' : 'Nộp bài kiểm tra'}
                    </button>
                  )}
                </div>
              </div>
            </div>
          </div>
        </div>
      )}
    </main>
  );
};

export default StudentExamTake;
