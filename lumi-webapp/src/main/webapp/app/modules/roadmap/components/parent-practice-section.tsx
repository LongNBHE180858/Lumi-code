import React from 'react';
import type { ParentPracticeSummary } from '../roadmap.model';
import { formatRoadmapPercent } from '../roadmap.model';

interface ParentPracticeSectionProps {
  viewerRole: 'STUDENT' | 'PARENT';
  studentName: string;
  practices: ParentPracticeSummary[];
  onStartQuiz: (examId: number) => void;
  onViewResult: (examId: number) => void;
  onEditPractice?: (examId: number) => void;
}

const FOCUS_BADGES: Record<string, { label: string; cls: string }> = {
  WEAKNESS: { label: 'Củng cố điểm yếu', cls: 'is-weakness' },
  STRENGTH: { label: 'Nâng cao điểm mạnh', cls: 'is-strength' },
  MIXED: { label: 'Tổng hợp kiến thức', cls: 'is-mixed' },
};

const formatDateShort = (iso?: string | null): string => {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleString('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
};

export const ParentPracticeSection: React.FC<ParentPracticeSectionProps> = ({
  viewerRole,
  studentName,
  practices,
  onStartQuiz,
  onViewResult,
  onEditPractice,
}) => {
  if (practices.length === 0) {
    return null;
  }

  return (
    <section className="parent-practice-section" aria-label="Bài tập luyện tập từ phụ huynh">
      <div className="pps-header">
        <div>
          <h3>📝 {viewerRole === 'PARENT' ? `Bài tập luyện tập đã giao cho ${studentName}` : 'Bài tập luyện tập Phụ huynh giao'}</h3>
          <p>
            {viewerRole === 'PARENT'
              ? 'Theo dõi tiến độ và kết quả các bài trắc nghiệm bạn đã giao từ báo cáo phân tích năng lực.'
              : 'Hoàn thành các bài trắc nghiệm bố/mẹ giao để cải thiện ngay mức độ nắm vững kiến thức trên lộ trình.'}
          </p>
        </div>
      </div>

      <div className="pps-grid">
        {practices.map(item => {
          const focus = FOCUS_BADGES[item.focusType] ?? FOCUS_BADGES.WEAKNESS;
          const completed = item.attemptCount > 0;

          return (
            <article key={item.examId} className={`pps-card ${completed ? 'is-completed' : 'is-pending'}`}>
              <div className="pps-card-top">
                <span className={`pps-focus-badge ${focus.cls}`}>{focus.label}</span>
                <span className="pps-meta-text">
                  {item.questionCount} câu · {item.durationMinutes ?? 20} phút
                </span>
              </div>

              <h4>{item.title}</h4>

              {item.tags.length > 0 && (
                <div className="pps-tags">
                  {item.tags.slice(0, 3).map(t => (
                    <span key={t.nodeId} className="pps-tag-pill">
                      {t.gradeLevel != null ? `Lớp ${t.gradeLevel} · ` : ''}
                      {t.title}
                    </span>
                  ))}
                  {item.tags.length > 3 && <span className="pps-tag-pill">+{item.tags.length - 3} chủ đề</span>}
                </div>
              )}

              <div className="pps-card-footer">
                <div className="pps-status-info">
                  {completed ? (
                    <>
                      <strong className="score-text">
                        Điểm gần nhất: {formatRoadmapPercent(item.latestScore)}%
                        {item.attemptCount > 1 && item.bestScore != null ? ` (Cao nhất: ${formatRoadmapPercent(item.bestScore)}%)` : ''}
                      </strong>
                      <small>
                        Đã làm {item.attemptCount} lượt
                        {item.latestSubmittedAt ? ` · ${formatDateShort(item.latestSubmittedAt)}` : ''}
                      </small>
                    </>
                  ) : (
                    <>
                      <span className="pending-text">{viewerRole === 'STUDENT' ? 'Chưa làm bài' : 'Chờ con hoàn thành'}</span>
                      <small>Giao lúc {formatDateShort(item.createdAt)}</small>
                    </>
                  )}
                </div>

                <div className="pps-actions">
                  {viewerRole === 'STUDENT' ? (
                    <>
                      {completed && (
                        <button type="button" className="roadmap-btn is-outline is-sm" onClick={() => onViewResult(item.examId)}>
                          Xem kết quả
                        </button>
                      )}
                      <button type="button" className="roadmap-btn is-primary is-sm" onClick={() => onStartQuiz(item.examId)}>
                        {completed ? 'Làm lại' : 'Làm bài ngay →'}
                      </button>
                    </>
                  ) : (
                    <>
                      {!completed && onEditPractice && (
                        <button type="button" className="roadmap-btn is-ai-outline is-sm" onClick={() => onEditPractice(item.examId)}>
                          ✏️ Sửa đề
                        </button>
                      )}
                      <button type="button" className="roadmap-btn is-outline is-sm" onClick={() => onViewResult(item.examId)}>
                        {completed ? 'Xem kết quả của con' : 'Xem đề đã giao'}
                      </button>
                    </>
                  )}
                </div>
              </div>
            </article>
          );
        })}
      </div>
    </section>
  );
};

export default ParentPracticeSection;
