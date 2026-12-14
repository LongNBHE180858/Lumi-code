import React, { useMemo } from 'react';
import { Link } from 'react-router';
import type {
  AiRoadmapAnalysisResponse,
  AnalysisHistoryPeriod,
  AnalysisTagRef,
  PracticeFocusType,
  RecommendedStep,
} from '../roadmap.model';
import { formatRoadmapPercent } from '../roadmap.model';

interface RoadmapAiPanelProps {
  subjectId: number;
  subjectName: string;
  activeGradeLevel: number | null;
  viewerRole: 'STUDENT' | 'PARENT';
  analyzing: boolean;
  analysis: AiRoadmapAnalysisResponse | null;
  analysisError: string | null;
  onAnalyze: (gradeScope: number | null) => void;
  historyOpen: boolean;
  historyLoading: boolean;
  historyError: string | null;
  historyItems: AiRoadmapAnalysisResponse[];
  historyPeriod: AnalysisHistoryPeriod;
  historyDate: string;
  onToggleHistory: () => void;
  onChangeHistoryPeriod: (period: AnalysisHistoryPeriod) => void;
  onChangeHistoryDate: (date: string) => void;
  onSelectHistoryItem: (item: AiRoadmapAnalysisResponse) => void;
  knownTags?: AnalysisTagRef[];
  onAssignPractice?: (tags: AnalysisTagRef[], focusType: PracticeFocusType) => void;
  onOpenTagDetail?: (nodeId: number) => void;
}

const HISTORY_PERIOD_OPTIONS: { value: AnalysisHistoryPeriod; label: string }[] = [
  { value: 'ALL', label: 'Tất cả' },
  { value: 'DAY', label: 'Theo ngày' },
  { value: 'WEEK', label: 'Theo tuần' },
  { value: 'MONTH', label: 'Theo tháng' },
  { value: 'YEAR', label: 'Theo năm' },
];

const formatAnalysisTime = (iso?: string | null): string => {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleString('vi-VN', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
};

const resolveStepBadge = (actionType?: string | null) => {
  if (actionType === 'REMEDIATE') return { text: 'Bù lỗ hổng ưu tiên', className: 'step-remediate' };
  if (actionType === 'CONSOLIDATE') return { text: 'Củng cố lên ≥ 80%', className: 'step-consolidate' };
  return { text: 'Học mới tiếp theo', className: 'step-explore' };
};

const resolveCourseMatchLabel = (matchType?: string | null): string => {
  if (matchType === 'SAME_CHAPTER') return 'Khóa học cùng chương';
  if (matchType === 'SAME_GRADE_SUBJECT') return 'Khóa học cùng khối lớp';
  return 'Bài học khớp trực tiếp';
};

const buildCourseBrowseUrl = (subjectId: number, step: RecommendedStep): string => {
  const params = new URLSearchParams();
  params.set('subjectId', String(subjectId));
  if (step.gradeId != null) {
    params.set('gradeIds', String(step.gradeId));
  } else if (step.gradeLevel != null) {
    params.set('gradeLevel', String(step.gradeLevel));
  }
  return `/courses?${params.toString()}`;
};

const matchTagFromText = (
  text: string,
  explicitList: AnalysisTagRef[] | undefined,
  idx: number,
  pool: AnalysisTagRef[],
): AnalysisTagRef | null => {
  const lower = text.toLowerCase();
  if (explicitList && explicitList.length > 0) {
    const byTitle = explicitList
      .filter(t => t.nodeTitle && lower.includes(t.nodeTitle.toLowerCase()))
      .sort((a, b) => b.nodeTitle.length - a.nodeTitle.length)[0];
    if (byTitle) return byTitle;
    if (idx < explicitList.length) return explicitList[idx];
  }
  const matched = pool
    .filter(t => t.nodeTitle && lower.includes(t.nodeTitle.toLowerCase()))
    .sort((a, b) => b.nodeTitle.length - a.nodeTitle.length)[0];
  return matched ?? null;
};

const dedupeTags = (items: (AnalysisTagRef | null)[]): AnalysisTagRef[] => {
  const map = new Map<number, AnalysisTagRef>();
  items.forEach(item => {
    if (item && !map.has(item.nodeId)) map.set(item.nodeId, item);
  });
  return Array.from(map.values());
};

export const RoadmapAiPanel: React.FC<RoadmapAiPanelProps> = ({
  subjectId,
  subjectName,
  activeGradeLevel,
  viewerRole,
  analyzing,
  analysis,
  analysisError,
  onAnalyze,
  historyOpen,
  historyLoading,
  historyError,
  historyItems,
  historyPeriod,
  historyDate,
  onToggleHistory,
  onChangeHistoryPeriod,
  onChangeHistoryDate,
  onSelectHistoryItem,
  knownTags = [],
  onAssignPractice,
  onOpenTagDetail,
}) => {
  const isParent = viewerRole === 'PARENT' && Boolean(onAssignPractice);

  const strengthRowTags = useMemo(
    () => (analysis ? analysis.strengths.map((line, i) => matchTagFromText(line, analysis.strengthTags, i, knownTags)) : []),
    [analysis, knownTags],
  );

  const weaknessRowTags = useMemo(
    () => (analysis ? analysis.weaknesses.map((line, i) => matchTagFromText(line, analysis.weaknessTags, i, knownTags)) : []),
    [analysis, knownTags],
  );

  const allStrengthTags = useMemo(
    () => (analysis?.strengthTags?.length ? analysis.strengthTags : dedupeTags(strengthRowTags)),
    [analysis, strengthRowTags],
  );

  const allWeaknessTags = useMemo(
    () => (analysis?.weaknessTags?.length ? analysis.weaknessTags : dedupeTags(weaknessRowTags)),
    [analysis, weaknessRowTags],
  );

  return (
    <section className="roadmap-ai-panel" aria-label="Phân tích năng lực và gợi ý lộ trình bằng AI">
      <div className="ai-panel-header">
        <div className="ai-header-left">
          <div className="ai-sparkle-icon">✨</div>
          <div>
            <h3>Trợ lý AI Phân tích Năng lực & Gợi ý Lộ trình</h3>
            <p>
              Tổng hợp từ tỷ lệ nắm vững phân tầng (50/35/15), độ tin cậy Bayes và chuỗi kiến thức tiên quyết môn{' '}
              <strong>{subjectName}</strong>.
            </p>
          </div>
        </div>

        <div className="ai-header-actions">
          <button
            type="button"
            className={`roadmap-btn is-history-toggle ${historyOpen ? 'is-active' : ''}`}
            onClick={onToggleHistory}
            aria-expanded={historyOpen}
          >
            {historyOpen ? '🕒 Ẩn lịch sử phân tích' : '🕒 Lịch sử phân tích'}
          </button>
          {activeGradeLevel != null && (
            <button type="button" className="roadmap-btn is-ai-outline" disabled={analyzing} onClick={() => onAnalyze(activeGradeLevel)}>
              {analyzing ? 'Đang phân tích…' : `Phân tích riêng Lớp ${activeGradeLevel}`}
            </button>
          )}
          <button type="button" className="roadmap-btn is-ai-primary" disabled={analyzing} onClick={() => onAnalyze(null)}>
            {analyzing ? 'Đang phân tích dữ liệu…' : '✨ Phân tích toàn diện lộ trình'}
          </button>
        </div>
      </div>

      {historyOpen && (
        <div className="ai-history-box">
          <div className="history-filter-bar">
            <div className="history-period-pills" role="group" aria-label="Lọc lịch sử theo thời gian">
              {HISTORY_PERIOD_OPTIONS.map(opt => (
                <button
                  key={opt.value}
                  type="button"
                  className={`history-pill-btn ${historyPeriod === opt.value ? 'is-active' : ''}`}
                  onClick={() => onChangeHistoryPeriod(opt.value)}
                >
                  {opt.label}
                </button>
              ))}
            </div>

            {historyPeriod !== 'ALL' && (
              <label className="history-date-picker">
                <span>Mốc thời gian:</span>
                <input type="date" value={historyDate} onChange={e => onChangeHistoryDate(e.target.value)} />
              </label>
            )}
          </div>

          {historyError && (
            <div className="ai-error-banner" role="alert">
              {historyError}
            </div>
          )}

          {historyLoading ? (
            <p className="history-empty">Đang tải lịch sử phân tích…</p>
          ) : historyItems.length === 0 ? (
            <p className="history-empty">Chưa có bản phân tích nào được lưu trong khoảng thời gian đã chọn.</p>
          ) : (
            <div className="history-list">
              {historyItems.map((item, idx) => {
                const isSelected =
                  (analysis?.analysisId != null && item.analysisId === analysis.analysisId) ||
                  (analysis?.generatedAt != null && item.generatedAt === analysis.generatedAt);
                return (
                  <button
                    key={item.analysisId ?? `${item.generatedAt}-${idx}`}
                    type="button"
                    className={`history-item-btn ${isSelected ? 'is-selected' : ''}`}
                    onClick={() => onSelectHistoryItem(item)}
                  >
                    <div className="history-item-top">
                      <span className="history-item-scope">{item.scopeTitle}</span>
                      <span className="history-item-badge">{item.aiPowered ? '🤖 Mô hình AI LUMI' : '📊 Chẩn đoán Học thuật'}</span>
                      <span className="history-item-time">{formatAnalysisTime(item.generatedAt)}</span>
                    </div>
                    <p className="history-item-summary">{item.overallSummary}</p>
                  </button>
                );
              })}
            </div>
          )}
        </div>
      )}

      {analysisError && (
        <div className="ai-error-banner" role="alert">
          {analysisError}
        </div>
      )}

      {analysis && (
        <div className="ai-report-body">
          <div className="ai-summary-box">
            <div className="ai-summary-meta">
              <span className="scope-chip">📌 Phạm vi: {analysis.scopeTitle}</span>
              <span className="engine-chip">{analysis.aiPowered ? '🤖 Mô hình AI LUMI' : '📊 Chẩn đoán Học thuật LUMI'}</span>
              {analysis.generatedAt && <span className="time-chip">🕒 {formatAnalysisTime(analysis.generatedAt)}</span>}
            </div>
            <p className="ai-summary-text">{analysis.overallSummary}</p>
          </div>

          {(analysis.strengths.length > 0 || analysis.weaknesses.length > 0) && (
            <div className="ai-sw-grid">
              <div className="sw-card is-strength">
                <div className="sw-card-head">
                  <h4>✓ Điểm mạnh đã nắm vững</h4>
                  {isParent && allStrengthTags.length > 0 && (
                    <button type="button" className="sw-assign-group-btn" onClick={() => onAssignPractice?.(allStrengthTags, 'STRENGTH')}>
                      ➕ Giao bài nâng cao
                    </button>
                  )}
                </div>
                {analysis.strengths.length === 0 ? (
                  <p className="sw-empty">Chưa có chủ đề đạt ngưỡng thành thạo ≥ 80%.</p>
                ) : (
                  <ul>
                    {analysis.strengths.map((item, idx) => {
                      const tagRef = strengthRowTags[idx];
                      return (
                        <li key={idx} className="sw-list-row">
                          <span>{item}</span>
                          {isParent && tagRef && (
                            <button type="button" className="sw-inline-assign-btn" onClick={() => onAssignPractice?.([tagRef], 'STRENGTH')}>
                              Giao bài
                            </button>
                          )}
                        </li>
                      );
                    })}
                  </ul>
                )}
              </div>

              <div className="sw-card is-weakness">
                <div className="sw-card-head">
                  <h4>⚠ Kiến thức cần củng cố thêm</h4>
                  {isParent && allWeaknessTags.length > 0 && (
                    <button type="button" className="sw-assign-group-btn" onClick={() => onAssignPractice?.(allWeaknessTags, 'WEAKNESS')}>
                      ➕ Giao bài củng cố
                    </button>
                  )}
                </div>
                {analysis.weaknesses.length === 0 ? (
                  <p className="sw-empty">Tuyệt vời! Không phát hiện lỗ hổng kiến thức nào trong các phần đã luyện tập.</p>
                ) : (
                  <ul>
                    {analysis.weaknesses.map((item, idx) => {
                      const tagRef = weaknessRowTags[idx];
                      return (
                        <li key={idx} className="sw-list-row">
                          <span>{item}</span>
                          {isParent && tagRef && (
                            <button type="button" className="sw-inline-assign-btn" onClick={() => onAssignPractice?.([tagRef], 'WEAKNESS')}>
                              Giao bài
                            </button>
                          )}
                        </li>
                      );
                    })}
                  </ul>
                )}
              </div>
            </div>
          )}

          {analysis.recommendedSteps.length > 0 && (
            <div className="ai-steps-section">
              <h4>🎯 Lộ trình hành động đề xuất tiếp theo</h4>
              <div className="ai-steps-list">
                {analysis.recommendedSteps.map(step => {
                  const badge = resolveStepBadge(step.actionType);
                  const isExactLesson = !step.courseMatchType || step.courseMatchType === 'EXACT_LESSON';
                  const linkTarget =
                    step.suggestedCourseId != null
                      ? viewerRole === 'STUDENT' && step.enrolled && step.suggestedLessonId != null && isExactLesson
                        ? `/student/courses/${step.suggestedCourseId}/learning/${step.suggestedLessonId}`
                        : `/courses/${step.suggestedCourseId}`
                      : null;
                  const browseCoursesUrl = buildCourseBrowseUrl(analysis.subjectId ?? subjectId, step);

                  return (
                    <div key={`${step.priority}-${step.nodeId ?? step.nodeTitle}`} className="ai-step-card">
                      <div className="step-rank">{step.priority}</div>
                      <div className="step-info">
                        <div className="step-top-row">
                          <span className={`step-type-badge ${badge.className}`}>{badge.text}</span>
                          {step.gradeLevel != null && (
                            <span className="step-loc">
                              Lớp {step.gradeLevel}
                              {step.semester != null ? ` · Học kỳ ${step.semester}` : ''}
                            </span>
                          )}
                          {step.currentMastery != null && (
                            <span className="step-mastery">Hiện đạt: {formatRoadmapPercent(step.currentMastery)}%</span>
                          )}
                        </div>
                        <h5>{step.nodeTitle}</h5>
                        <p>{step.reason}</p>

                        {step.suggestedCourseTitle && (
                          <div className="step-course-hint">
                            <span className="course-match-chip">{resolveCourseMatchLabel(step.courseMatchType)}</span>
                            <strong>{step.suggestedCourseTitle}</strong>
                            {isExactLesson && step.suggestedLessonTitle && <span>· {step.suggestedLessonTitle}</span>}
                          </div>
                        )}
                      </div>

                      <div className="step-cta">
                        {linkTarget ? (
                          <>
                            <Link to={linkTarget} className="roadmap-btn is-primary is-sm">
                              {viewerRole === 'STUDENT' && step.enrolled && isExactLesson ? 'Luyện tập ngay →' : 'Xem khóa học →'}
                            </Link>
                            {step.nodeId != null && isExactLesson && (step.relatedCourseCount ?? 0) > 1 && onOpenTagDetail && (
                              <button type="button" className="roadmap-btn is-outline is-sm" onClick={() => onOpenTagDetail(step.nodeId)}>
                                +{(step.relatedCourseCount ?? 1) - 1} khóa học khác
                              </button>
                            )}
                          </>
                        ) : (
                          <Link to={browseCoursesUrl} className="roadmap-btn is-outline is-sm">
                            Tìm khóa học liên quan →
                          </Link>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          )}
        </div>
      )}
    </section>
  );
};

export default RoadmapAiPanel;
