import React, { useCallback, useEffect, useState } from 'react';
import { classroomError } from 'app/shared/util/classroom-api';
import {
  forceSubmitExamAttempt,
  getExamLiveMonitoring,
  reviewExamViolation,
  saveExamAttemptFeedback,
  type ExamMonitoringView,
} from 'app/shared/util/class-exam-api';

interface Props {
  classId: number;
  examId: number;
  onClose?: () => void;
}

const VIOLATION_LABELS: Record<string, string> = {
  TAB_SWITCH: 'Chuyển tab trình duyệt',
  WINDOW_BLUR: 'Rời khỏi cửa sổ thi',
  FULLSCREEN_EXIT: 'Thoát toàn màn hình',
  FORBIDDEN_SHORTCUT: 'Phím tắt bị cấm (F12 / Copy / Paste)',
  CONTEXT_MENU: 'Mở menu chuột phải',
};

export const ClassExamMonitoring: React.FC<Props> = ({ classId, examId, onClose }) => {
  const [data, setData] = useState<ExamMonitoringView | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [feedbackDrafts, setFeedbackDrafts] = useState<Record<number, string>>({});

  const load = useCallback(
    async (silent = false) => {
      if (!silent) setLoading(true);
      try {
        const result = await getExamLiveMonitoring(classId, examId);
        setData(result);
        setError(null);
        setFeedbackDrafts(prev => {
          const next = { ...prev };
          result.attempts.forEach(item => {
            if (next[item.attemptId] === undefined) {
              next[item.attemptId] = item.instructorFeedback ?? '';
            }
          });
          return next;
        });
      } catch (cause) {
        setError(classroomError(cause));
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [classId, examId],
  );

  useEffect(() => {
    void load(false);
    const timer = window.setInterval(() => {
      void load(true);
    }, 5000);
    return () => window.clearInterval(timer);
  }, [load]);

  const handleReview = async (eventId: number, status: 'CONFIRMED' | 'DISMISSED') => {
    setBusyId(`event-${eventId}`);
    setNotice(null);
    try {
      await reviewExamViolation(classId, examId, eventId, status);
      setNotice(status === 'CONFIRMED' ? 'Đã xác nhận vi phạm.' : 'Đã bỏ qua vi phạm.');
      await load(true);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setBusyId(null);
    }
  };

  const handleSaveFeedback = async (attemptId: number) => {
    setBusyId(`fb-${attemptId}`);
    setNotice(null);
    try {
      await saveExamAttemptFeedback(classId, examId, attemptId, feedbackDrafts[attemptId] ?? '');
      setNotice('Đã lưu nhận xét và gửi thông báo tới học sinh.');
      await load(true);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setBusyId(null);
    }
  };

  const handleForceSubmit = async (attemptId: number, studentName: string) => {
    if (!window.confirm(`Xác nhận thu bài và nộp ngay lập tức cho học sinh ${studentName}?`)) {
      return;
    }
    setBusyId(`force-${attemptId}`);
    setNotice(null);
    setError(null);
    try {
      await forceSubmitExamAttempt(classId, examId, attemptId);
      setNotice(`Đã khóa và nộp bài ngay lập tức cho học sinh ${studentName}.`);
      await load(true);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="classroom-monitoring-panel">
      <div className="classroom-section-heading">
        <div>
          <h3>Giám sát trực tiếp & Nhận xét: {data?.examTitle ?? `Đề #${examId}`}</h3>
          <p>Tự động cập nhật mỗi 5 giây về trạng thái làm bài, kết nối và cảnh báo vi phạm của học sinh.</p>
        </div>
        <div className="classroom-member-actions">
          <button type="button" className="classroom-secondary-action" onClick={() => void load(false)}>
            Làm mới
          </button>
          {onClose && (
            <button type="button" className="classroom-outline-button" onClick={onClose}>
              Đóng
            </button>
          )}
        </div>
      </div>

      {error && (
        <p className="classroom-error" role="alert">
          {error}
        </p>
      )}
      {notice && (
        <p className="classroom-notice" role="status">
          {notice}
        </p>
      )}
      {loading && !data && <p>Đang tải dữ liệu giám sát...</p>}

      {data && (
        <>
          <div className="classroom-metric-grid">
            <div className="classroom-metric-card">
              <span>Tổng lượt làm</span>
              <strong>{data.totalAttempts}</strong>
            </div>
            <div className="classroom-metric-card">
              <span>Đang trực tuyến</span>
              <strong>{data.onlineCount}</strong>
            </div>
            <div className="classroom-metric-card">
              <span>Có vi phạm</span>
              <strong>{data.flaggedCount}</strong>
            </div>
            <div className="classroom-metric-card">
              <span>Tự khóa (≥ 3 lần)</span>
              <strong>{data.lockedCount}</strong>
            </div>
          </div>

          {data.attempts.length === 0 ? (
            <p className="classroom-soft-note">Chưa có học sinh nào bắt đầu làm bài kiểm tra này.</p>
          ) : (
            <div className="classroom-monitoring-list">
              {data.attempts.map(attempt => (
                <div className="classroom-monitoring-card" key={attempt.attemptId}>
                  <div className="classroom-monitoring-card-head">
                    <div>
                      <strong>{attempt.studentName}</strong>
                      <small>{attempt.studentEmail || `Học sinh #${attempt.studentId}`}</small>
                    </div>
                    <div className="classroom-lesson-practice-chips">
                      <span className={attempt.online ? 'is-status is-open' : 'is-status'}>
                        {attempt.online ? '● Trực tuyến' : '○ Ngoại tuyến'}
                      </span>
                      <span className="is-questions">
                        {attempt.status === 'IN_PROGRESS' ? 'Đang làm' : attempt.score != null ? `Đã nộp (${attempt.score}%)` : 'Đã nộp'}
                      </span>
                      <span
                        className={`is-status${
                          attempt.violationCount >= 2 ? ' is-in-progress' : attempt.violationCount === 1 ? ' is-in-progress' : ' is-open'
                        }`}
                      >
                        Vi phạm: {attempt.violationCount}/3 ({attempt.monitoringStatus})
                      </span>
                      {attempt.status === 'IN_PROGRESS' && (
                        <button
                          type="button"
                          className="classroom-danger-action"
                          disabled={busyId === `force-${attempt.attemptId}`}
                          onClick={() => void handleForceSubmit(attempt.attemptId, attempt.studentName)}
                        >
                          {busyId === `force-${attempt.attemptId}` ? 'Đang thu bài...' : '⚡ Nộp bài ngay lập tức'}
                        </button>
                      )}
                    </div>
                  </div>

                  {attempt.events.length > 0 && (
                    <div className="classroom-monitoring-events">
                      {attempt.events.map(ev => (
                        <div className="classroom-monitoring-event" key={ev.id}>
                          <div>
                            <strong>{VIOLATION_LABELS[ev.violationType] ?? ev.violationType}</strong>
                            <small>
                              {ev.occurredAt ? new Date(ev.occurredAt).toLocaleTimeString('vi-VN') : ''}
                              {ev.reviewNote ? ` · ${ev.reviewNote}` : ''} · Trạng thái: {ev.reviewStatus}
                            </small>
                          </div>
                          <div className="classroom-member-actions">
                            <button
                              type="button"
                              className="classroom-secondary-action"
                              disabled={busyId === `event-${ev.id}` || ev.reviewStatus === 'CONFIRMED'}
                              onClick={() => void handleReview(ev.id, 'CONFIRMED')}
                            >
                              Xác nhận
                            </button>
                            <button
                              type="button"
                              className="classroom-outline-button"
                              disabled={busyId === `event-${ev.id}` || ev.reviewStatus === 'DISMISSED'}
                              onClick={() => void handleReview(ev.id, 'DISMISSED')}
                            >
                              Bỏ qua
                            </button>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}

                  <div className="classroom-monitoring-feedback">
                    <input
                      type="text"
                      placeholder="Nhập nhận xét chi tiết cho bài làm của học sinh..."
                      value={feedbackDrafts[attempt.attemptId] ?? ''}
                      onChange={e => setFeedbackDrafts(prev => ({ ...prev, [attempt.attemptId]: e.target.value }))}
                    />
                    <button
                      type="button"
                      className="btn-pill-primary"
                      disabled={busyId === `fb-${attempt.attemptId}`}
                      onClick={() => void handleSaveFeedback(attempt.attemptId)}
                    >
                      {busyId === `fb-${attempt.attemptId}` ? 'Đang lưu...' : 'Lưu nhận xét'}
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </>
      )}
    </div>
  );
};

export default ClassExamMonitoring;
