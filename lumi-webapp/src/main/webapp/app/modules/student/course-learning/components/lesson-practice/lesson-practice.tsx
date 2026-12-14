import React, { useEffect, useState } from 'react';
import ReactMarkdown, { defaultUrlTransform } from 'react-markdown';
import remarkGfm from 'remark-gfm';
import remarkMath from 'remark-math';
import rehypeKatex from 'rehype-katex';
import 'katex/dist/katex.min.css';
import {
  checkPracticeQuestion,
  getPracticeOverview,
  getPracticeResult,
  startPracticeAttempt,
  submitPractice,
} from './lesson-practice.reducer';
import type {
  AnswerFeedback,
  CheckQuestionResponse,
  KnowledgeNodeProgress,
  LessonMastery,
  PracticeAttempt,
  PracticeOverview,
  PracticeQuestion,
  PracticeResult,
} from './lesson-practice.model';
import './lesson-practice.scss';

interface LessonPracticeProps {
  courseId: number;
  lessonId: number;
  practiceId?: number | null;
  onPracticePassed?: () => void;
}

const optionLetters = ['A', 'B', 'C', 'D', 'E', 'F'];

const allowPracticeUrl = (url: string) => (url.startsWith('data:image/') ? url : defaultUrlTransform(url));

const formatPercent = (value?: number | null): string => {
  if (value == null || Number.isNaN(Number(value))) return '0';
  const rounded = Math.round(Number(value) * 10) / 10;
  return Number.isInteger(rounded) ? String(rounded) : rounded.toFixed(1);
};

const resolveDifficultyMeta = (difficulty?: number | null, tier?: string | null) => {
  const normalizedTier = tier
    ? tier.toUpperCase()
    : difficulty != null && difficulty <= 2
      ? 'EASY'
      : difficulty != null && difficulty >= 4
        ? 'HARD'
        : 'MEDIUM';
  if (normalizedTier === 'EASY') return { label: 'Mức Dễ', className: 'tier-easy' };
  if (normalizedTier === 'HARD') return { label: 'Mức Khó', className: 'tier-hard' };
  return { label: 'Mức Trung bình', className: 'tier-medium' };
};

const formatTierBreakdown = (easy?: number | null, medium?: number | null, hard?: number | null): string => {
  const parts: string[] = [];
  if (easy && easy > 0) parts.push(`Dễ: ${easy}`);
  if (medium && medium > 0) parts.push(`TB: ${medium}`);
  if (hard && hard > 0) parts.push(`Khó: ${hard}`);
  return parts.join(' · ');
};

const resolveConfidenceBadge = (level?: string | null, count?: number | null) => {
  if (!count || count <= 0) return null;
  if (level === 'HIGH') return { text: 'Độ tin cậy cao', className: 'conf-high' };
  if (level === 'DEVELOPING') return { text: 'Đang củng cố', className: 'conf-developing' };
  return { text: `Đã luyện ${count} câu`, className: 'conf-new' };
};

const RichPracticeContent: React.FC<{
  content?: string | null;
  inline?: boolean;
  onImageClick?: (src: string, alt: string) => void;
}> = ({ content, inline = false, onImageClick }) => {
  if (!content) return null;
  return (
    <span className={`rich-practice-content ${inline ? 'is-inline' : ''}`}>
      <ReactMarkdown
        remarkPlugins={[remarkGfm, remarkMath]}
        rehypePlugins={[rehypeKatex]}
        urlTransform={allowPracticeUrl}
        skipHtml
        components={{
          a: ({ children }) => <span>{children}</span>,
          p: ({ children }) => (inline ? <span className="rich-inline-p">{children}</span> : <p className="rich-block-p">{children}</p>),
          img({ src, alt }) {
            const imgAlt = alt || 'Hình minh họa';
            return (
              <img
                src={src}
                alt={imgAlt}
                title="Bấm để xem ảnh lớn"
                className={`rich-practice-image ${onImageClick && src ? 'is-clickable' : ''}`}
                onClick={
                  onImageClick && src
                    ? e => {
                        e.stopPropagation();
                        onImageClick(src, imgAlt);
                      }
                    : undefined
                }
              />
            );
          },
        }}
      >
        {content}
      </ReactMarkdown>
    </span>
  );
};

const readIsCorrectFlag = (payload?: { isCorrect?: boolean; correct?: boolean } | null): boolean =>
  Boolean(payload?.isCorrect ?? payload?.correct);

const toAnswerFeedback = (res: CheckQuestionResponse): AnswerFeedback => ({
  selectedOptionId: res.selectedOptionId,
  correctOptionId: res.correctOptionId,
  isCorrect: readIsCorrectFlag(res as CheckQuestionResponse & { correct?: boolean }),
  explanation: res.explanation,
  knowledgeNodeId: res.knowledgeNodeId,
  knowledgeNodeTitle: res.knowledgeNodeTitle,
  masteryScore: res.masteryScore,
  bayesianMasteryScore: res.bayesianMasteryScore,
  deficitPercentage: res.deficitPercentage,
  knowledgeNodes: res.knowledgeNodes,
});

const LessonMasteryCard: React.FC<{ lessonMastery?: LessonMastery | null; compact?: boolean }> = ({ lessonMastery, compact = false }) => {
  if (!lessonMastery || lessonMastery.answeredQuestions <= 0 || lessonMastery.masteryScore == null) {
    return null;
  }
  const mastery = Number(lessonMastery.masteryScore);
  const deficit = lessonMastery.deficitPercentage != null ? Number(lessonMastery.deficitPercentage) : Math.max(0, 100 - mastery);
  const breakdown = formatTierBreakdown(lessonMastery.easyCount, lessonMastery.mediumCount, lessonMastery.hardCount);

  return (
    <div className={`lesson-mastery-box ${compact ? 'is-compact' : ''}`}>
      <div className="lesson-mastery-top">
        <div className="lesson-mastery-title">
          <span>🎯 Mức độ hiểu bài học này:</span>
          <strong>{formatPercent(mastery)}%</strong>
        </div>
        <span className="lesson-mastery-scope">
          Đã đánh giá {lessonMastery.answeredQuestions}/{lessonMastery.totalQuestions} câu
          {breakdown ? ` (${breakdown})` : ''}
        </span>
      </div>
      <div className="lesson-mastery-bar">
        <div
          className={`lesson-mastery-fill ${deficit > 0 ? 'has-deficit' : 'is-complete'}`}
          style={{ width: `${Math.min(100, Math.max(0, mastery))}%` }}
        />
      </div>
      {!compact && (
        <div className="lesson-mastery-footer">
          <span className="formula-hint">Trọng số đánh giá: Dễ 50% · Trung bình 35% · Khó 15%</span>
          {deficit > 0 ? (
            <span className="deficit-note">Còn {formatPercent(deficit)}% kiến thức bài học cần củng cố</span>
          ) : (
            <span className="complete-note">✓ Đã nắm vững 100% câu hỏi đã làm trong bài</span>
          )}
        </div>
      )}
    </div>
  );
};

const renderKnowledgeNodesList = (knItems: KnowledgeNodeProgress[]) => {
  if (!knItems || knItems.length === 0) return null;
  return (
    <div className="d-flex flex-column gap-2">
      {knItems.map(kn => {
        const breakdown = formatTierBreakdown(kn.easyCount, kn.mediumCount, kn.hardCount);
        const conf = resolveConfidenceBadge(kn.confidenceLevel, kn.evidenceCount);
        return (
          <div key={kn.knowledgeNodeId || kn.knowledgeNodeTitle} className="knowledge-progress-indicator">
            <div className="knowledge-header">
              <span className="knowledge-badge">
                📌 Đơn vị kiến thức: <strong>{kn.knowledgeNodeTitle}</strong>
              </span>
              {conf && <span className={`knowledge-confidence-pill ${conf.className}`}>{conf.text}</span>}
            </div>
            {kn.masteryScore != null && (
              <div className="knowledge-stats">
                <div className="mastery-bar-container">
                  <div
                    className={`mastery-bar-fill ${kn.deficitPercentage && kn.deficitPercentage > 0 ? 'has-deficit' : 'is-complete'}`}
                    style={{ width: `${Math.min(100, Math.max(0, kn.masteryScore))}%` }}
                  />
                </div>
                <div className="mastery-labels">
                  <span>
                    Tiến độ tích lũy toàn khóa: <strong>{formatPercent(kn.masteryScore)}%</strong>
                    {kn.evidenceCount != null && kn.evidenceCount > 0 && (
                      <span className="evidence-meta">
                        {' '}
                        ({kn.evidenceCount} câu{breakdown ? ` — ${breakdown}` : ''})
                      </span>
                    )}
                  </span>
                  {kn.deficitPercentage != null && kn.deficitPercentage > 0 ? (
                    <span className="deficit-highlight">
                      Cần củng cố <strong>{formatPercent(kn.deficitPercentage)}%</strong>
                    </span>
                  ) : (
                    <span className="mastered-highlight">✓ Đã nắm vững (100%)</span>
                  )}
                </div>
              </div>
            )}
          </div>
        );
      })}
    </div>
  );
};

const renderKnowledgeProgressList = (feedback: AnswerFeedback) => {
  const knItems: KnowledgeNodeProgress[] =
    feedback.knowledgeNodes && feedback.knowledgeNodes.length > 0
      ? feedback.knowledgeNodes
      : feedback.knowledgeNodeTitle
        ? [
            {
              knowledgeNodeId: feedback.knowledgeNodeId || 0,
              knowledgeNodeTitle: feedback.knowledgeNodeTitle,
              masteryScore: feedback.masteryScore,
              bayesianMasteryScore: feedback.bayesianMasteryScore,
              deficitPercentage: feedback.deficitPercentage,
            },
          ]
        : [];
  return renderKnowledgeNodesList(knItems);
};

export const LessonPractice: React.FC<LessonPracticeProps> = ({ courseId, lessonId, practiceId, onPracticePassed }) => {
  const [viewMode, setViewMode] = useState<'OVERVIEW' | 'DOING' | 'RESULT'>('OVERVIEW');
  const [loading, setLoading] = useState(true);
  const [checking, setChecking] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [overview, setOverview] = useState<PracticeOverview | null>(null);
  const [attempt, setAttempt] = useState<PracticeAttempt | null>(null);
  const [result, setResult] = useState<PracticeResult | null>(null);
  const [liveLessonMastery, setLiveLessonMastery] = useState<LessonMastery | null>(null);

  const [currentIndex, setCurrentIndex] = useState(0);
  const [selectedAnswers, setSelectedAnswers] = useState<Record<number, number | null>>({});
  const [checkedAnswers, setCheckedAnswers] = useState<Record<number, AnswerFeedback>>({});
  const [similarQuestionsMap, setSimilarQuestionsMap] = useState<Record<number, PracticeQuestion[]>>({});

  // Active similar question mode for current parent question
  const [activeSimilarForParent, setActiveSimilarForParent] = useState<number | null>(null);
  const [similarSelectedAnswers, setSimilarSelectedAnswers] = useState<Record<number, number | null>>({});
  const [similarCheckedAnswers, setSimilarCheckedAnswers] = useState<Record<number, AnswerFeedback>>({});
  const [previewImage, setPreviewImage] = useState<{ src: string; alt: string } | null>(null);

  useEffect(() => {
    if (!previewImage) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setPreviewImage(null);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [previewImage]);

  const handleOpenImage = (src: string, alt: string) => setPreviewImage({ src, alt });

  const refreshOverviewSilently = () => {
    if (!practiceId) return;
    const controller = new AbortController();
    getPracticeOverview(courseId, lessonId, practiceId, controller.signal)
      .then(data => setOverview(data))
      .catch(() => {});
  };

  // 1. Load Practice Overview on mount
  useEffect(() => {
    if (!practiceId) {
      setLoading(false);
      return;
    }
    const controller = new AbortController();
    setLoading(true);
    setError(null);

    getPracticeOverview(courseId, lessonId, practiceId, controller.signal)
      .then(data => {
        setOverview(data);
      })
      .catch(err => {
        if (!controller.signal.aborted) {
          setError(err?.message || 'Không thể tải thông tin bài luyện tập.');
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      });

    return () => {
      controller.abort();
    };
  }, [courseId, lessonId, practiceId]);

  // Handle start or resume practice
  const handleStartPractice = async () => {
    if (!practiceId) return;
    setLoading(true);
    setError(null);
    try {
      const data = await startPracticeAttempt(courseId, lessonId, practiceId);
      setAttempt(data);
      setLiveLessonMastery(data.lessonMastery ?? null);
      setCurrentIndex(0);
      setActiveSimilarForParent(null);

      // Hydrate initial maps
      const answersMap: Record<number, number | null> = {};
      const checkedMap: Record<number, AnswerFeedback> = {};
      const simsMap: Record<number, PracticeQuestion[]> = {};
      const simAnswersMap: Record<number, number | null> = {};
      const simCheckedMap: Record<number, AnswerFeedback> = {};

      data.questions.forEach(q => {
        answersMap[q.id] = null;
        if (q.checkedAnswer) {
          checkedMap[q.id] = {
            ...q.checkedAnswer,
            isCorrect: readIsCorrectFlag(q.checkedAnswer as AnswerFeedback & { correct?: boolean }),
          };
          if (q.checkedAnswer.selectedOptionId != null) {
            answersMap[q.id] = q.checkedAnswer.selectedOptionId;
          }
        }
        if (q.similarQuestions && q.similarQuestions.length > 0) {
          simsMap[q.id] = q.similarQuestions;
          q.similarQuestions.forEach(sq => {
            if (sq.checkedAnswer) {
              simCheckedMap[sq.id] = {
                ...sq.checkedAnswer,
                isCorrect: readIsCorrectFlag(sq.checkedAnswer as AnswerFeedback & { correct?: boolean }),
              };
              if (sq.checkedAnswer.selectedOptionId != null) {
                simAnswersMap[sq.id] = sq.checkedAnswer.selectedOptionId;
              }
            }
          });
        }
      });

      setSelectedAnswers(answersMap);
      setCheckedAnswers(checkedMap);
      setSimilarQuestionsMap(simsMap);
      setSimilarSelectedAnswers(simAnswersMap);
      setSimilarCheckedAnswers(simCheckedMap);
      setViewMode('DOING');
    } catch (err: any) {
      setError(err?.message || 'Không thể bắt đầu bài luyện tập.');
    } finally {
      setLoading(false);
    }
  };

  // View past result from overview
  const handleViewPastResult = async (attemptId: number) => {
    if (!practiceId) return;
    setLoading(true);
    setError(null);
    try {
      const res = await getPracticeResult(courseId, lessonId, practiceId, attemptId);
      setResult(res);
      setViewMode('RESULT');
    } catch (err: any) {
      setError(err?.message || 'Không thể tải kết quả lượt làm trước.');
    } finally {
      setLoading(false);
    }
  };

  // Student selects an option for the main question
  const handleSelectOption = (questionId: number, optionId: number) => {
    if (checkedAnswers[questionId]) return; // locked if already checked
    setSelectedAnswers(prev => ({ ...prev, [questionId]: optionId }));
  };

  // Student selects an option for the similar question
  const handleSelectSimilarOption = (similarQId: number, optionId: number) => {
    if (similarCheckedAnswers[similarQId]) return; // locked if already checked
    setSimilarSelectedAnswers(prev => ({ ...prev, [similarQId]: optionId }));
  };

  // Immediate check for a single question
  const handleCheckQuestion = async (questionId: number) => {
    const selectedOption = selectedAnswers[questionId];
    if (!practiceId || !attempt || selectedOption == null) return;

    setChecking(true);
    setError(null);

    try {
      const response = await checkPracticeQuestion(courseId, lessonId, practiceId, attempt.attemptId, questionId, selectedOption);

      setCheckedAnswers(prev => ({
        ...prev,
        [questionId]: toAnswerFeedback(response),
      }));

      if (response.lessonMastery) {
        setLiveLessonMastery(response.lessonMastery);
      }

      if (response.hasSimilarQuestion && response.similarQuestions?.length > 0) {
        setSimilarQuestionsMap(prev => ({
          ...prev,
          [questionId]: response.similarQuestions,
        }));
      }
    } catch (err: any) {
      setError(err?.message || 'Kiểm tra câu trả lời thất bại.');
    } finally {
      setChecking(false);
    }
  };

  // Check similar question
  const handleCheckSimilarQuestion = async (similarQId: number) => {
    const selectedOption = similarSelectedAnswers[similarQId];
    if (!practiceId || !attempt || selectedOption == null) return;

    setChecking(true);
    setError(null);

    try {
      const response = await checkPracticeQuestion(courseId, lessonId, practiceId, attempt.attemptId, similarQId, selectedOption);
      const fb = toAnswerFeedback(response);

      setSimilarCheckedAnswers(prev => ({
        ...prev,
        [similarQId]: fb,
      }));

      if (activeSimilarForParent != null) {
        setCheckedAnswers(prev => {
          const parentFb = prev[activeSimilarForParent];
          if (!parentFb) return prev;
          return {
            ...prev,
            [activeSimilarForParent]: {
              ...parentFb,
              masteryScore: fb.masteryScore,
              bayesianMasteryScore: fb.bayesianMasteryScore,
              deficitPercentage: fb.deficitPercentage,
              knowledgeNodes: fb.knowledgeNodes,
            },
          };
        });
      }

      if (response.lessonMastery) {
        setLiveLessonMastery(response.lessonMastery);
      }
    } catch (err: any) {
      setError(err?.message || 'Kiểm tra câu hỏi tương tự thất bại.');
    } finally {
      setChecking(false);
    }
  };

  // Submit complete attempt when all or desired questions are finished
  const handleFinishPractice = async () => {
    if (!practiceId || !attempt) return;
    setSubmitting(true);
    setError(null);

    try {
      const res = await submitPractice(courseId, lessonId, practiceId, attempt.attemptId);
      setResult(res);
      if (res.lessonMastery) {
        setLiveLessonMastery(res.lessonMastery);
      }
      refreshOverviewSilently();
      setViewMode('RESULT');
      if (res.passed) {
        onPracticePassed?.();
      }
    } catch (err: any) {
      setError(err?.message || 'Nộp bài luyện tập thất bại. Vui lòng thử lại.');
    } finally {
      setSubmitting(false);
    }
  };

  if (!practiceId) {
    return (
      <div className="learning-placeholder" role="status">
        Bài học này chưa có bộ câu hỏi luyện tập.
      </div>
    );
  }

  if (loading) {
    return (
      <div className="learning-feedback" role="status">
        <p>Đang tải bài luyện tập…</p>
      </div>
    );
  }

  if (error && viewMode === 'OVERVIEW') {
    return (
      <div className="learning-feedback" role="alert">
        <p>{error}</p>
        <button className="learning-button is-primary" type="button" onClick={() => window.location.reload()}>
          Thử lại
        </button>
      </div>
    );
  }

  const imageLightbox = previewImage && (
    <div
      className="practice-image-lightbox"
      role="dialog"
      aria-modal="true"
      aria-label="Xem ảnh phóng to"
      onClick={() => setPreviewImage(null)}
    >
      <div className="practice-image-lightbox-content" onClick={e => e.stopPropagation()}>
        <img src={previewImage.src} alt={previewImage.alt} />
        {previewImage.alt && previewImage.alt !== 'Ảnh minh họa' && <p className="practice-image-lightbox-caption">{previewImage.alt}</p>}
      </div>
    </div>
  );

  // ==================== VIEW 1: OVERVIEW ====================
  if (viewMode === 'OVERVIEW' && overview) {
    return (
      <div className="lesson-practice-container">
        <div className="practice-card practice-overview-hero">
          <div className="hero-icon" aria-hidden="true">
            📝
          </div>
          <h2>{overview.title || 'Luyện tập bài học'}</h2>
          <p className="subtitle">
            Luyện tập từng câu hỏi, kiểm tra và xem ngay giải thích chi tiết. Nếu trả lời sai, bạn sẽ được thử sức với câu hỏi tương tự để
            phục hồi kiến thức!
          </p>

          <div className="overview-meta-grid">
            <div className="meta-item">
              <div className="meta-label">Số câu hỏi</div>
              <div className="meta-value">{overview.questionCount} câu</div>
            </div>
            <div className="meta-item">
              <div className="meta-label">Điểm đạt yêu cầu</div>
              <div className="meta-value">{overview.passScore} / 100</div>
            </div>
            <div className="meta-item">
              <div className="meta-label">Trọng số hiểu bài</div>
              <div className="meta-value is-formula">50 / 35 / 15</div>
            </div>
          </div>

          {overview.lessonMastery && overview.lessonMastery.answeredQuestions > 0 && (
            <div className="overview-mastery-wrapper">
              <LessonMasteryCard lessonMastery={overview.lessonMastery} />
            </div>
          )}

          {overview.lastAttempt && (
            <div className={`previous-score-badge ${overview.lastAttempt.passed ? 'is-passed' : 'is-failed'}`}>
              {overview.lastAttempt.passed
                ? `✓ Đã đạt lần gần nhất (${overview.lastAttempt.score} điểm)`
                : `⚠ Chưa đạt lần gần nhất (${overview.lastAttempt.score} điểm)`}
            </div>
          )}

          <div className="overview-actions">
            <button
              type="button"
              className="learning-button is-primary"
              onClick={handleStartPractice}
              disabled={overview.questionCount === 0}
            >
              {overview.inProgressAttemptId
                ? 'Tiếp tục bài làm dở'
                : overview.usedAttempts > 0
                  ? 'Làm lại bài luyện tập'
                  : 'Bắt đầu luyện tập'}
            </button>
            {overview.lastAttempt?.attemptId ? (
              <button type="button" className="learning-button" onClick={() => handleViewPastResult(overview.lastAttempt.attemptId)}>
                Xem kết quả lần trước
              </button>
            ) : null}
          </div>
        </div>
      </div>
    );
  }

  // ==================== VIEW 2: DOING ====================
  if (viewMode === 'DOING' && attempt) {
    const currentQ = attempt.questions[currentIndex];
    const isChecked = Boolean(checkedAnswers[currentQ?.id]);
    const currentFeedback = checkedAnswers[currentQ?.id];
    const isCurrentCorrect = currentFeedback?.isCorrect;
    const isLastQuestion = currentIndex === attempt.questions.length - 1;
    const diffMeta = currentQ ? resolveDifficultyMeta(currentQ.difficulty, currentQ.difficultyTier) : null;

    // Check if similar questions exist for current question
    const similarQuestions = currentQ ? (similarQuestionsMap[currentQ.id] ?? currentQ.similarQuestions ?? []) : [];
    const hasSimilar = similarQuestions.length > 0;
    const isShowingSimilar = activeSimilarForParent === currentQ?.id;
    const activeSimilarQ = similarQuestions[0]; // first similar question
    const isSimilarChecked = activeSimilarQ ? Boolean(similarCheckedAnswers[activeSimilarQ.id]) : false;
    const similarFeedback = activeSimilarQ ? similarCheckedAnswers[activeSimilarQ.id] : null;

    return (
      <div className="lesson-practice-container">
        {error && (
          <div className="learning-feedback" style={{ margin: 0, padding: '10px 16px' }} role="alert">
            <p>{error}</p>
          </div>
        )}

        <div className="practice-card">
          <div className="practice-doing-header">
            <div className="doing-title-group">
              <h3>{attempt.title}</h3>
              <span>
                Câu {currentIndex + 1} trên {attempt.questions.length}
              </span>
            </div>
            {diffMeta && <span className={`difficulty-tier-badge ${diffMeta.className}`}>{diffMeta.label}</span>}
          </div>

          {liveLessonMastery && liveLessonMastery.answeredQuestions > 0 && <LessonMasteryCard lessonMastery={liveLessonMastery} compact />}

          {/* Stepper buttons with status icons */}
          <div className="practice-stepper" aria-label="Danh sách câu hỏi">
            {attempt.questions.map((q, idx) => {
              const qFeedback = checkedAnswers[q.id];
              const isSelected = selectedAnswers[q.id] != null;
              const isCurrent = idx === currentIndex;

              let stateClass = '';
              let badge = `${idx + 1}`;
              if (qFeedback) {
                if (qFeedback.isCorrect) {
                  stateClass = 'state-correct';
                  badge = `${idx + 1} ✓`;
                } else {
                  stateClass = 'state-incorrect';
                  badge = `${idx + 1} ✕`;
                }
              } else if (isSelected) {
                stateClass = 'state-selected';
              }

              return (
                <button
                  key={q.id}
                  type="button"
                  className={`stepper-btn ${stateClass} ${isCurrent ? 'is-current' : ''}`}
                  onClick={() => {
                    setCurrentIndex(idx);
                    setActiveSimilarForParent(null);
                  }}
                >
                  {badge}
                </button>
              );
            })}
          </div>

          {/* Main Question area */}
          {currentQ && !isShowingSimilar && (
            <div className="practice-question-area">
              <div className="question-title">
                <span className="question-title-prefix">Câu {currentIndex + 1}:</span>{' '}
                <RichPracticeContent content={currentQ.content} onImageClick={handleOpenImage} />
              </div>

              {/* Options */}
              <div className="options-list" role="radiogroup" aria-label="Đáp án lựa chọn">
                {currentQ.options.map((opt, oIndex) => {
                  const letter = optionLetters[oIndex] || String(oIndex + 1);
                  const isSelected = selectedAnswers[currentQ.id] === opt.id;
                  const isCorrectAnswer = isChecked && opt.id === currentFeedback?.correctOptionId;
                  const isUserWrongChoice = isChecked && isSelected && !isCurrentCorrect;

                  let optClass = 'option-item';
                  if (isChecked) optClass += ' is-disabled';
                  if (isCorrectAnswer) optClass += ' is-correct-answer';
                  else if (isUserWrongChoice) optClass += ' is-user-wrong';
                  else if (isSelected) optClass += ' is-selected';

                  return (
                    <div
                      key={opt.id}
                      role="radio"
                      aria-checked={isSelected}
                      tabIndex={isChecked ? -1 : 0}
                      className={optClass}
                      onClick={() => handleSelectOption(currentQ.id, opt.id)}
                      onKeyDown={e => {
                        if (e.key === ' ' || e.key === 'Enter') {
                          e.preventDefault();
                          handleSelectOption(currentQ.id, opt.id);
                        }
                      }}
                    >
                      <div className="option-marker">{letter}</div>
                      <div className="option-text">
                        <RichPracticeContent content={opt.content} inline onImageClick={handleOpenImage} />
                      </div>
                      {isCorrectAnswer && <div className="option-badge">✓ Đáp án đúng</div>}
                      {isUserWrongChoice && <div className="option-badge">✕ Bạn đã chọn</div>}
                    </div>
                  );
                })}
              </div>

              {/* Immediate Feedback Box once checked */}
              {isChecked && currentFeedback && (
                <div className={`immediate-feedback-box ${isCurrentCorrect ? 'is-correct' : 'is-incorrect'}`}>
                  <div className="feedback-title">{isCurrentCorrect ? '🎉 Chính xác! Bạn đã chọn đúng.' : '✕ Chưa chính xác!'}</div>

                  {/* Đơn vị kiến thức & % Thành thạo / Thiếu hụt */}
                  {renderKnowledgeProgressList(currentFeedback)}

                  {currentFeedback.explanation && (
                    <div className="feedback-explanation">
                      <strong>💡 Giải thích chi tiết:</strong>
                      <div>
                        <RichPracticeContent content={currentFeedback.explanation} onImageClick={handleOpenImage} />
                      </div>
                    </div>
                  )}
                </div>
              )}
            </div>
          )}

          {/* Similar Question Panel if student chooses to improve */}
          {isShowingSimilar && activeSimilarQ && (
            <div className="similar-question-panel">
              <div className="similar-header">
                <div className="similar-title">
                  <span>🎯 Câu hỏi tương tự để phục hồi kiến thức (tối đa 80% điểm cụm câu)</span>
                </div>
                <div className="similar-badge">Cùng chủ đề</div>
              </div>

              <div className="similar-question-content">
                <RichPracticeContent content={activeSimilarQ.content} onImageClick={handleOpenImage} />
              </div>

              {!activeSimilarQ.options || activeSimilarQ.options.length === 0 ? (
                <div className="empty-options-notice">Không tìm thấy danh sách phương án cho câu hỏi này.</div>
              ) : (
                <div className="options-list" role="radiogroup" aria-label="Đáp án câu tương tự">
                  {activeSimilarQ.options.map((opt, oIndex) => {
                    const letter = optionLetters[oIndex] || String(oIndex + 1);
                    const isSelected = similarSelectedAnswers[activeSimilarQ.id] === opt.id;
                    const isCorrectAnswer = isSimilarChecked && opt.id === similarFeedback?.correctOptionId;
                    const isUserWrongChoice = isSimilarChecked && isSelected && !similarFeedback?.isCorrect;

                    let optClass = 'option-item';
                    if (isSimilarChecked) optClass += ' is-disabled';
                    if (isCorrectAnswer) optClass += ' is-correct-answer';
                    else if (isUserWrongChoice) optClass += ' is-user-wrong';
                    else if (isSelected) optClass += ' is-selected';

                    return (
                      <div
                        key={opt.id}
                        role="radio"
                        aria-checked={isSelected}
                        tabIndex={isSimilarChecked ? -1 : 0}
                        className={optClass}
                        onClick={() => handleSelectSimilarOption(activeSimilarQ.id, opt.id)}
                        onKeyDown={e => {
                          if (e.key === ' ' || e.key === 'Enter') {
                            e.preventDefault();
                            handleSelectSimilarOption(activeSimilarQ.id, opt.id);
                          }
                        }}
                      >
                        <div className="option-marker">{letter}</div>
                        <div className="option-text">
                          <RichPracticeContent content={opt.content} inline />
                        </div>
                        {isCorrectAnswer && <div className="option-badge">✓ Đáp án đúng</div>}
                        {isUserWrongChoice && <div className="option-badge">✕ Bạn đã chọn</div>}
                      </div>
                    );
                  })}
                </div>
              )}

              {isSimilarChecked && similarFeedback && (
                <div
                  className={`immediate-feedback-box ${similarFeedback.isCorrect ? 'is-correct' : 'is-incorrect'}`}
                  style={{ marginTop: 16 }}
                >
                  <div className="feedback-title">
                    {similarFeedback.isCorrect
                      ? '🎉 Tuyệt vời! Bạn đã phục hồi 80% trọng số của cụm câu hỏi này.'
                      : '✕ Vẫn chưa chính xác (không bị trừ điểm kép). Hãy đọc kỹ lời giải bên dưới và luyện tập lại để đạt 100% nhé!'}
                  </div>

                  {/* Đơn vị kiến thức & % Thành thạo / Thiếu hụt cho câu hỏi tương tự */}
                  {renderKnowledgeProgressList(similarFeedback)}

                  {similarFeedback.explanation && (
                    <div className="feedback-explanation">
                      <strong>💡 Giải thích chi tiết:</strong>
                      <div>
                        <RichPracticeContent content={similarFeedback.explanation} onImageClick={handleOpenImage} />
                      </div>
                    </div>
                  )}
                </div>
              )}

              <div className="similar-actions-bar">
                <button type="button" className="learning-button" onClick={() => setActiveSimilarForParent(null)}>
                  ← Quay lại câu hỏi chính
                </button>

                {!isSimilarChecked ? (
                  <button
                    type="button"
                    className="learning-button is-primary"
                    disabled={similarSelectedAnswers[activeSimilarQ.id] == null || checking}
                    onClick={() => handleCheckSimilarQuestion(activeSimilarQ.id)}
                  >
                    {checking ? 'Đang kiểm tra…' : 'Kiểm tra câu tương tự'}
                  </button>
                ) : (
                  <button type="button" className="learning-button is-primary" onClick={() => setActiveSimilarForParent(null)}>
                    Quay lại câu hỏi chính ✓
                  </button>
                )}
              </div>
            </div>
          )}

          {/* Action Row */}
          {!isShowingSimilar && (
            <div className="practice-actions-row">
              <button
                type="button"
                className="learning-button"
                disabled={currentIndex === 0 || checking || submitting}
                onClick={() => {
                  setCurrentIndex(prev => Math.max(0, prev - 1));
                  setActiveSimilarForParent(null);
                }}
              >
                ← Câu trước
              </button>

              <div style={{ display: 'flex', gap: '10px', alignItems: 'center' }}>
                {/* 1. If not checked yet: button to Check Answer */}
                {!isChecked && (
                  <button
                    type="button"
                    className="learning-button is-primary"
                    disabled={selectedAnswers[currentQ?.id] == null || checking}
                    onClick={() => handleCheckQuestion(currentQ.id)}
                  >
                    {checking ? 'Đang kiểm tra…' : 'Nộp câu trả lời'}
                  </button>
                )}

                {/* 2. If checked & incorrect & has similar questions: show Similar Question Button */}
                {isChecked && !isCurrentCorrect && hasSimilar && (
                  <button
                    type="button"
                    className="learning-button btn-similar-question"
                    onClick={() => setActiveSimilarForParent(currentQ.id)}
                  >
                    🔄 Làm câu hỏi tương tự
                  </button>
                )}

                {/* 3. If checked: Next Question or Complete Practice button */}
                {isChecked && !isLastQuestion && (
                  <button
                    type="button"
                    className="learning-button is-primary"
                    onClick={() => {
                      setCurrentIndex(prev => Math.min(attempt.questions.length - 1, prev + 1));
                      setActiveSimilarForParent(null);
                    }}
                  >
                    Câu tiếp theo →
                  </button>
                )}

                {isChecked && isLastQuestion && (
                  <button type="button" className="learning-button is-primary" disabled={submitting} onClick={handleFinishPractice}>
                    {submitting ? 'Đang hoàn thành…' : 'Hoàn thành bài luyện tập'}
                  </button>
                )}
              </div>
            </div>
          )}
        </div>
        {imageLightbox}
      </div>
    );
  }

  // ==================== VIEW 3: RESULT & REVIEW ====================
  if (viewMode === 'RESULT' && result) {
    return (
      <div className="lesson-practice-container">
        <div className="practice-card result-banner">
          <div className={`score-circle ${result.passed ? 'is-passed' : 'is-failed'}`}>
            <span className="score-number">{result.score}</span>
            <span className="score-max">/ 100</span>
          </div>

          <h3>{result.passed ? 'Chúc mừng! Bạn đã hoàn thành tốt bài luyện tập' : 'Bạn đã hoàn thành bài luyện tập'}</h3>
          <p className="result-detail">
            Đúng {result.correctCount}/{result.totalQuestions} câu hỏi chính · Điểm đạt yêu cầu: {result.passScore}/100
          </p>

          {result.lessonMastery && result.lessonMastery.answeredQuestions > 0 && (
            <div className="result-mastery-section">
              <LessonMasteryCard lessonMastery={result.lessonMastery} />
            </div>
          )}

          {result.knowledgeSummary && result.knowledgeSummary.length > 0 && (
            <div className="result-knowledge-summary">
              <div className="summary-heading">📊 Tiến độ đơn vị kiến thức toàn tài khoản</div>
              {renderKnowledgeNodesList(result.knowledgeSummary)}
            </div>
          )}

          <div className="result-buttons">
            <button type="button" className="learning-button is-primary" onClick={handleStartPractice}>
              Luyện tập lại
            </button>
            <button
              type="button"
              className="learning-button"
              onClick={() => {
                refreshOverviewSilently();
                setViewMode('OVERVIEW');
              }}
            >
              ← Về trang tổng quan
            </button>
          </div>
        </div>

        {/* Detailed feedback list */}
        <div className="review-section">
          <h4 className="review-heading">Xem lại tất cả câu hỏi và lời giải chi tiết</h4>

          <div className="review-list">
            {result.feedback.map((item, idx) => {
              const itemIsCorrect = readIsCorrectFlag(item as typeof item & { correct?: boolean });
              const itemDiff = resolveDifficultyMeta(item.difficulty, item.difficultyTier);
              return (
                <div key={item.questionId} className={`review-card ${itemIsCorrect ? 'is-correct' : 'is-incorrect'}`}>
                  <div className="review-card-header">
                    <div className="review-header-left">
                      <span className="question-index">Câu {idx + 1}</span>
                      <span className={`difficulty-tier-badge is-sm ${itemDiff.className}`}>{itemDiff.label}</span>
                      {(item.knowledgeNodes && item.knowledgeNodes.length > 0
                        ? item.knowledgeNodes
                        : item.knowledgeNodeTitle
                          ? [{ knowledgeNodeId: item.knowledgeNodeId || 0, knowledgeNodeTitle: item.knowledgeNodeTitle }]
                          : []
                      ).map(kn => (
                        <span key={kn.knowledgeNodeId || kn.knowledgeNodeTitle} className="review-knowledge-tag" title="Đơn vị kiến thức">
                          📌 {kn.knowledgeNodeTitle}
                        </span>
                      ))}
                    </div>
                    <span className={`status-tag ${itemIsCorrect ? 'is-correct' : 'is-incorrect'}`}>
                      {itemIsCorrect ? '✓ Đúng' : '✕ Sai'}
                    </span>
                  </div>

                  {(() => {
                    const knList =
                      item.knowledgeNodes && item.knowledgeNodes.length > 0
                        ? item.knowledgeNodes
                        : item.masteryScore != null
                          ? [
                              {
                                knowledgeNodeId: item.knowledgeNodeId || 0,
                                knowledgeNodeTitle: item.knowledgeNodeTitle || '',
                                masteryScore: item.masteryScore,
                                deficitPercentage: item.deficitPercentage,
                              },
                            ]
                          : [];
                    return knList
                      .filter(kn => kn.masteryScore != null)
                      .map(kn => (
                        <div key={kn.knowledgeNodeId || kn.knowledgeNodeTitle} className="review-knowledge-progress">
                          {knList.length > 1 && kn.knowledgeNodeTitle && <span className="me-2 fw-semibold">{kn.knowledgeNodeTitle}:</span>}
                          <span className="mastery-text">
                            Tiến độ kiến thức: <strong>{formatPercent(kn.masteryScore)}%</strong>
                          </span>
                          {kn.deficitPercentage != null && kn.deficitPercentage > 0 ? (
                            <span className="deficit-text"> (Còn thiếu {formatPercent(kn.deficitPercentage)}%)</span>
                          ) : (
                            <span className="mastered-text"> (Đã đạt 100%)</span>
                          )}
                        </div>
                      ));
                  })()}

                  <div className="review-question-text">
                    <RichPracticeContent content={item.content} onImageClick={handleOpenImage} />
                  </div>

                  <div className="review-options">
                    {item.options.map((opt, oIdx) => {
                      const letter = optionLetters[oIdx] || String(oIdx + 1);
                      const isCorrectAnswer = opt.id === item.correctOptionId;
                      const isUserWrongChoice = opt.id === item.selectedOptionId && !itemIsCorrect;

                      let optionClass = 'review-option';
                      if (isCorrectAnswer) optionClass += ' is-correct-answer';
                      else if (isUserWrongChoice) optionClass += ' is-user-wrong';

                      return (
                        <div key={opt.id} className={optionClass}>
                          <strong>{letter}.</strong>
                          <span className="review-option-content">
                            <RichPracticeContent content={opt.content} inline onImageClick={handleOpenImage} />
                          </span>
                          {isCorrectAnswer && <span style={{ marginLeft: 'auto' }}>✓ Đáp án đúng</span>}
                          {isUserWrongChoice && <span style={{ marginLeft: 'auto' }}>✕ Bạn đã chọn</span>}
                        </div>
                      );
                    })}
                  </div>

                  {item.explanation && (
                    <div className="review-explanation">
                      <strong>💡 Giải thích chi tiết:</strong>
                      <div>
                        <RichPracticeContent content={item.explanation} onImageClick={handleOpenImage} />
                      </div>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
        {imageLightbox}
      </div>
    );
  }

  return null;
};

export default LessonPractice;
