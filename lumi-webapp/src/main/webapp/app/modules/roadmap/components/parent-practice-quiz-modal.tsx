import React, { useEffect, useState } from 'react';
import { Modal } from 'react-bootstrap';
import { toast } from 'react-toastify';
import { MathText } from 'app/shared/components/math-text';
import { getParentPracticeDetail, roadmapErrorMessage, submitParentPractice } from '../roadmap.reducer';
import type { ParentPracticeDetailResponse } from '../roadmap.model';
import { formatRoadmapPercent } from '../roadmap.model';

interface ParentPracticeQuizModalProps {
  show: boolean;
  examId: number | null;
  mode: 'QUIZ' | 'RESULT';
  viewerRole: 'STUDENT' | 'PARENT';
  onClose: () => void;
  onSubmitted: () => void;
}

export const ParentPracticeQuizModal: React.FC<ParentPracticeQuizModalProps> = ({
  show,
  examId,
  mode,
  viewerRole,
  onClose,
  onSubmitted,
}) => {
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [detail, setDetail] = useState<ParentPracticeDetailResponse | null>(null);
  const [answers, setAnswers] = useState<Record<number, number>>({});

  useEffect(() => {
    if (!show || examId == null) return;
    setLoading(true);
    setDetail(null);
    setAnswers({});
    getParentPracticeDetail(examId, mode)
      .then(setDetail)
      .catch(err => {
        toast.error(roadmapErrorMessage(err));
        onClose();
      })
      .finally(() => setLoading(false));
  }, [show, examId, mode, onClose]);

  const isTakingQuiz = viewerRole === 'STUDENT' && mode === 'QUIZ' && detail != null && !detail.revealAnswers;
  const answeredCount = Object.keys(answers).length;
  const totalQuestions = detail?.questions.length ?? 0;

  const handleSubmitQuiz = async () => {
    if (!detail || examId == null) return;
    if (answeredCount < totalQuestions) {
      toast.warning(`Bạn mới chọn ${answeredCount}/${totalQuestions} câu. Vui lòng chọn đầy đủ trước khi nộp bài.`);
      return;
    }
    setSubmitting(true);
    try {
      const payload = detail.questions.map(q => ({
        questionId: q.questionId,
        optionId: answers[q.questionId] ?? null,
      }));
      const graded = await submitParentPractice(examId, payload);
      setDetail(graded);
      toast.success(`Nộp bài thành công! Điểm đạt: ${formatRoadmapPercent(graded.summary.latestScore)}%`);
      onSubmitted();
    } catch (err) {
      toast.error(roadmapErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal show={show} onHide={onClose} size="lg" centered backdrop="static" className="parent-practice-quiz-modal">
      <Modal.Header closeButton>
        <Modal.Title>{detail ? detail.summary.title : 'Bài tập luyện tập'}</Modal.Title>
      </Modal.Header>

      <Modal.Body className="ppq-body">
        {loading && <p className="pp-empty-box">Đang tải nội dung câu hỏi…</p>}

        {!loading && detail && (
          <>
            {detail.revealAnswers && (
              <div className="ppq-result-banner">
                {detail.hasAttempt ? (
                  <>
                    <div>
                      <span>Kết quả lượt làm gần nhất</span>
                      <strong>{formatRoadmapPercent(detail.summary.latestScore)}%</strong>
                    </div>
                    <small>Đã hoàn thành {detail.summary.attemptCount} lượt · Điểm đã được cập nhật vào Lộ trình kiến thức</small>
                  </>
                ) : (
                  <span>Học sinh chưa nộp bài làm nào cho đề luyện tập này. Dưới đây là nội dung đề và đáp án đúng.</span>
                )}
              </div>
            )}

            <div className="ppq-question-stack">
              {detail.questions.map((q, idx) => (
                <div key={q.questionId} className="ppq-card">
                  <div className="ppq-q-head">
                    <strong>Câu {idx + 1}.</strong>
                    {detail.revealAnswers && detail.hasAttempt && (
                      <span className={`ppq-status-chip ${q.isCorrect ? 'is-correct' : 'is-wrong'}`}>
                        {q.isCorrect ? '✓ Đúng' : '✕ Chưa đúng'}
                      </span>
                    )}
                  </div>
                  <p className="ppq-q-text">
                    <MathText>{q.content}</MathText>
                  </p>

                  <div className="ppq-options">
                    {q.options.map((opt, optIdx) => {
                      const chosenId = isTakingQuiz ? answers[q.questionId] : q.selectedOptionId;
                      const isChosen = chosenId === opt.id;
                      const isRight = detail.revealAnswers && Boolean(opt.isCorrect);
                      const isWrongChoice = detail.revealAnswers && isChosen && !opt.isCorrect;

                      let cls = 'ppq-opt-row';
                      if (isTakingQuiz && isChosen) cls += ' is-selected';
                      if (isRight) cls += ' is-correct';
                      if (isWrongChoice) cls += ' is-wrong';

                      return (
                        <label key={opt.id} className={cls}>
                          <input
                            type="radio"
                            name={`quiz-q-${q.questionId}`}
                            disabled={!isTakingQuiz}
                            checked={Boolean(isChosen)}
                            onChange={() => setAnswers(prev => ({ ...prev, [q.questionId]: opt.id }))}
                          />
                          <span className="opt-code">{String.fromCharCode(65 + optIdx)}.</span>
                          <span className="opt-text">
                            <MathText>{opt.content}</MathText>
                          </span>
                        </label>
                      );
                    })}
                  </div>

                  {detail.revealAnswers && q.explanation && (
                    <div className="ppq-explanation">
                      <strong>💡 Giải thích:</strong> <MathText>{q.explanation}</MathText>
                    </div>
                  )}
                </div>
              ))}
            </div>
          </>
        )}
      </Modal.Body>

      <Modal.Footer className="pp-modal-footer">
        {isTakingQuiz ? (
          <>
            <span className="pp-summary-count">
              Đã trả lời:{' '}
              <strong>
                {answeredCount}/{totalQuestions} câu
              </strong>
            </span>
            <div className="pp-footer-btns">
              <button type="button" className="roadmap-btn is-outline" onClick={onClose} disabled={submitting}>
                Để sau
              </button>
              <button type="button" className="roadmap-btn is-primary" onClick={() => void handleSubmitQuiz()} disabled={submitting}>
                {submitting ? 'Đang chấm điểm…' : 'Nộp bài & Xem điểm'}
              </button>
            </div>
          </>
        ) : (
          <button type="button" className="roadmap-btn is-primary" onClick={onClose}>
            Đóng
          </button>
        )}
      </Modal.Footer>
    </Modal>
  );
};

export default ParentPracticeQuizModal;
