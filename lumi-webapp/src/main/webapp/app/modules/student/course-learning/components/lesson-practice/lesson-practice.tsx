import React, { useEffect, useState } from 'react';
import { checkPracticeQuestion, getPracticeOverview, getPracticeResult, startPracticeAttempt, submitPractice } from './lesson-practice.api';
import type { AnswerFeedback, PracticeAttempt, PracticeOverview, PracticeQuestion, PracticeResult } from './lesson-practice.model';
import './lesson-practice.scss';

interface LessonPracticeProps {
  courseId: number;
  lessonId: number;
  practiceId?: number | null;
  onPracticePassed?: () => void;
}

const optionLetters = ['A', 'B', 'C', 'D', 'E', 'F'];

export const LessonPractice: React.FC<LessonPracticeProps> = ({ courseId, lessonId, practiceId, onPracticePassed }) => {
  const [viewMode, setViewMode] = useState<'OVERVIEW' | 'DOING' | 'RESULT'>('OVERVIEW');
  const [loading, setLoading] = useState(true);
  const [checking, setChecking] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [overview, setOverview] = useState<PracticeOverview | null>(null);
  const [attempt, setAttempt] = useState<PracticeAttempt | null>(null);
  const [result, setResult] = useState<PracticeResult | null>(null);

  const [currentIndex, setCurrentIndex] = useState(0);
  const [selectedAnswers, setSelectedAnswers] = useState<Record<number, number | null>>({});
  const [checkedAnswers, setCheckedAnswers] = useState<Record<number, AnswerFeedback>>({});
  const [similarQuestionsMap, setSimilarQuestionsMap] = useState<Record<number, PracticeQuestion[]>>({});

  // Active similar question mode for current parent question
  const [activeSimilarForParent, setActiveSimilarForParent] = useState<number | null>(null);
  const [similarSelectedAnswers, setSimilarSelectedAnswers] = useState<Record<number, number | null>>({});
  const [similarCheckedAnswers, setSimilarCheckedAnswers] = useState<Record<number, AnswerFeedback>>({});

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
          checkedMap[q.id] = q.checkedAnswer;
          if (q.checkedAnswer.selectedOptionId != null) {
            answersMap[q.id] = q.checkedAnswer.selectedOptionId;
          }
        }
        if (q.similarQuestions && q.similarQuestions.length > 0) {
          simsMap[q.id] = q.similarQuestions;
          q.similarQuestions.forEach(sq => {
            if (sq.checkedAnswer) {
              simCheckedMap[sq.id] = sq.checkedAnswer;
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
        [questionId]: {
          selectedOptionId: response.selectedOptionId,
          correctOptionId: response.correctOptionId,
          isCorrect: response.isCorrect,
          explanation: response.explanation,
        },
      }));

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

      setSimilarCheckedAnswers(prev => ({
        ...prev,
        [similarQId]: {
          selectedOptionId: response.selectedOptionId,
          correctOptionId: response.correctOptionId,
          isCorrect: response.isCorrect,
          explanation: response.explanation,
        },
      }));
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
            củng cố kiến thức!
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
              <div className="meta-label">Hình thức</div>
              <div className="meta-value">Từng câu</div>
            </div>
          </div>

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
          </div>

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
                Câu {currentIndex + 1}: {currentQ.content}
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
                      <div className="option-text">{opt.content}</div>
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
                  {currentFeedback.explanation && (
                    <div className="feedback-explanation">
                      <strong>💡 Giải thích chi tiết:</strong>
                      <span>{currentFeedback.explanation}</span>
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
                  <span>🎯 Câu hỏi tương tự để cải thiện kiến thức</span>
                </div>
                <div className="similar-badge">Cùng chủ đề</div>
              </div>

              <div className="similar-question-content">{activeSimilarQ.content}</div>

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
                        <div className="option-text">{opt.content}</div>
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
                      ? '🎉 Tuyệt vời! Bạn đã làm đúng câu hỏi tương tự.'
                      : '✕ Vẫn chưa chính xác, hãy đọc kỹ lời giải bên dưới nhé.'}
                  </div>
                  {similarFeedback.explanation && (
                    <div className="feedback-explanation">
                      <strong>💡 Giải thích chi tiết:</strong>
                      <span>{similarFeedback.explanation}</span>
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
            Đúng {result.correctCount}/{result.totalQuestions} câu hỏi · Điểm đạt yêu cầu: {result.passScore}/100
          </p>

          <div className="result-buttons">
            <button type="button" className="learning-button is-primary" onClick={handleStartPractice}>
              Luyện tập lại
            </button>
            <button type="button" className="learning-button" onClick={() => setViewMode('OVERVIEW')}>
              ← Về trang tổng quan
            </button>
          </div>
        </div>

        {/* Detailed feedback list */}
        <div className="review-section">
          <h4 className="review-heading">Xem lại tất cả câu hỏi và lời giải chi tiết</h4>

          <div className="review-list">
            {result.feedback.map((item, idx) => (
              <div key={item.questionId} className={`review-card ${item.isCorrect ? 'is-correct' : 'is-incorrect'}`}>
                <div className="review-card-header">
                  <span className="question-index">Câu {idx + 1}</span>
                  <span className={`status-tag ${item.isCorrect ? 'is-correct' : 'is-incorrect'}`}>
                    {item.isCorrect ? '✓ Đúng' : '✕ Sai'}
                  </span>
                </div>

                <div className="review-question-text">{item.content}</div>

                <div className="review-options">
                  {item.options.map((opt, oIdx) => {
                    const letter = optionLetters[oIdx] || String(oIdx + 1);
                    const isCorrectAnswer = opt.id === item.correctOptionId;
                    const isUserWrongChoice = opt.id === item.selectedOptionId && !item.isCorrect;

                    let optionClass = 'review-option';
                    if (isCorrectAnswer) optionClass += ' is-correct-answer';
                    else if (isUserWrongChoice) optionClass += ' is-user-wrong';

                    return (
                      <div key={opt.id} className={optionClass}>
                        <strong>{letter}.</strong>
                        <span>{opt.content}</span>
                        {isCorrectAnswer && <span style={{ marginLeft: 'auto' }}>✓ Đáp án đúng</span>}
                        {isUserWrongChoice && <span style={{ marginLeft: 'auto' }}>✕ Bạn đã chọn</span>}
                      </div>
                    );
                  })}
                </div>

                {item.explanation && (
                  <div className="review-explanation">
                    <strong>💡 Giải thích chi tiết:</strong>
                    <span>{item.explanation}</span>
                  </div>
                )}
              </div>
            ))}
          </div>
        </div>
      </div>
    );
  }

  return null;
};

export default LessonPractice;
