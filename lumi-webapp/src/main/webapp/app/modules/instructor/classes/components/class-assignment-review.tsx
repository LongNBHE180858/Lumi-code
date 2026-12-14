import { returnClassTask } from 'app/shared/util/class-activity-api';
import React, { useEffect, useState } from 'react';
import {
  classroomError,
  getClassAssignmentSubmissions,
  gradeClassAssignment,
  type ClassAssignmentSubmission,
  type ClassAssignmentSubmissionList,
} from 'app/shared/util/classroom-api';
import ClassroomMediaPreview from 'app/shared/components/classroom-media-preview';

export const ClassAssignmentReview: React.FC<{ classId: number; assignmentId: number }> = ({ classId, assignmentId }) => {
  const [data, setData] = useState<ClassAssignmentSubmissionList | null>(null);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [score, setScore] = useState('');
  const [feedback, setFeedback] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    setData(null);
    setSelectedId(null);
    void getClassAssignmentSubmissions(classId, assignmentId)
      .then(result => active && setData(result))
      .catch(cause => active && setError(classroomError(cause)));
    return () => {
      active = false;
    };
  }, [classId, assignmentId]);

  const selected: ClassAssignmentSubmission | undefined = data?.items.find(item => item.id === selectedId);
  const choose = (item: ClassAssignmentSubmission) => {
    setSelectedId(item.id);
    setScore(item.score == null ? '' : String(item.score));
    setFeedback(item.feedback ?? '');
    setNotice(null);
  };

  const grade = async () => {
    if (!selected || score === '' || !Number.isFinite(Number(score)) || Number(score) < 0 || Number(score) > 100) {
      setError('Điểm phải từ 0 đến 100.');
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const updated = await gradeClassAssignment(classId, assignmentId, selected.id, Number(score), feedback.trim(), selected.version);
      setData(current => current && { ...current, items: current.items.map(item => (item.id === updated.id ? updated : item)) });
      setNotice('Đã lưu điểm và nhận xét.');
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  const returnForRevision = async () => {
    if (!selected || !feedback.trim()) {
      setError('Hãy nhập nhận xét để học sinh biết cần sửa gì.');
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const updated = await returnClassTask(classId, assignmentId, selected.id, selected.version, feedback.trim());
      setData(current => current && { ...current, items: current.items.map(item => (item.id === updated.id ? updated : item)) });
      setNotice('Đã yêu cầu học sinh nộp lại.');
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  const gradedCount = data?.items.filter(item => item.status === 'GRADED').length ?? 0;

  return (
    <div className="classroom-review-grid">
      <div className="classroom-review-sidebar">
        <div className="classroom-review-panel-head">
          <h4>
            Danh sách bài nộp ({data?.items.length ?? 0}/{data?.assignedCount ?? 0})
          </h4>
          {data && data.items.length > 0 && <span className="classroom-count-badge">Đã chấm {gradedCount}</span>}
        </div>
        {!data && !error && <p className="classroom-soft-note">Đang tải bài nộp...</p>}
        {data?.items.length === 0 && <div className="classroom-review-empty">Chưa có học sinh nộp bài.</div>}
        <div className="classroom-review-student-list">
          {data?.items.map(item => (
            <button
              type="button"
              className={`classroom-row classroom-review-student${selectedId === item.id ? ' is-selected' : ''}`}
              key={item.id}
              onClick={() => choose(item)}
            >
              <div className="classroom-review-student-top">
                <strong>{item.studentName}</strong>
                <span className={`classroom-status-pill ${item.status === 'GRADED' ? 'is-graded' : 'is-submitted'}`}>
                  {item.status === 'GRADED' ? `${item.score}/100 điểm` : item.status === 'RETURNED' ? 'Chờ nộp lại' : 'Chờ chấm'}
                </span>
              </div>
              <div className="classroom-review-student-meta">
                <small>{new Date(item.submittedAt).toLocaleString('vi-VN')}</small>
                {item.attachments && item.attachments.length > 0 && (
                  <span className="classroom-file-chip is-submitted">📎 {item.attachments.length} tệp</span>
                )}
              </div>
            </button>
          ))}
        </div>
      </div>
      <div className="classroom-review-detail">
        <div className="classroom-review-panel-head">
          <div>
            <h4>Chấm và nhận xét</h4>
            {selected && (
              <small className="classroom-review-selected-meta">
                Học sinh: <strong>{selected.studentName}</strong> · Nộp lúc {new Date(selected.submittedAt).toLocaleString('vi-VN')}
              </small>
            )}
          </div>
          {selected && (
            <span className={`classroom-status-pill ${selected.status === 'GRADED' ? 'is-graded' : 'is-submitted'}`}>
              {selected.status === 'GRADED' ? selected.score + '/100 điểm' : selected.status === 'RETURNED' ? 'Chờ nộp lại' : 'Chờ chấm'}
            </span>
          )}
        </div>

        {!selected ? (
          <div className="classroom-review-empty">
            Chọn một học sinh ở danh sách bên trái để xem nội dung bài làm, mở tệp đính kèm và chấm điểm.
          </div>
        ) : (
          <div className="classroom-review-submission-body">
            <div className="classroom-review-answer-box">
              <span className="classroom-review-section-label">Nội dung trả lời</span>
              <p>{selected.content || 'Học sinh chỉ nộp tệp đính kèm.'}</p>
            </div>
            {selected.attachments && selected.attachments.length > 0 && (
              <div className="classroom-submission-files">
                {selected.attachments.map(file => (
                  <div className="classroom-task-attachment-box is-submitted" key={file.fileName}>
                    <div className="classroom-task-attachment-meta">
                      <span className="classroom-task-attachment-icon">📎</span>
                      <div>
                        <strong>Tệp bài làm: {file.fileName}</strong>
                        {file.sizeBytes > 0 && <span className="classroom-file-size">{(file.sizeBytes / 1024).toFixed(1)} KB</span>}
                      </div>
                    </div>
                    <ClassroomMediaPreview
                      classId={classId}
                      assignmentId={assignmentId}
                      itemId={selected.id}
                      kind="submission"
                      fileType={file.fileType}
                      title={file.fileName}
                    />
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        <div className="classroom-review-grade-form">
          <label className="classroom-review-score">
            Điểm
            <input
              type="number"
              min="0"
              max="100"
              step="0.01"
              disabled={!selected || saving}
              value={score}
              onChange={event => setScore(event.target.value)}
              placeholder="Nhập điểm từ 0 đến 100"
            />
          </label>
          <label>
            Nhận xét
            <textarea
              disabled={!selected || saving}
              rows={4}
              maxLength={2000}
              value={feedback}
              onChange={event => setFeedback(event.target.value)}
              placeholder="Nhận xét chi tiết cho học sinh..."
            />
          </label>
          <div className="assignment-actions classroom-review-actions">
            <button
              type="button"
              className="assignment-secondary"
              disabled={!selected || selected.status === 'RETURNED' || saving}
              onClick={() => void returnForRevision()}
            >
              Yêu cầu nộp lại
            </button>
            <button
              type="button"
              className="assignment-primary"
              disabled={!selected || selected.status === 'RETURNED' || saving}
              onClick={() => void grade()}
            >
              {saving ? 'Đang lưu...' : 'Lưu kết quả'}
            </button>
          </div>
        </div>
        {notice && (
          <p className="classroom-notice" role="status">
            {notice}
          </p>
        )}
        {error && (
          <p className="classroom-error" role="alert">
            {error}
          </p>
        )}
      </div>
    </div>
  );
};

export default ClassAssignmentReview;
