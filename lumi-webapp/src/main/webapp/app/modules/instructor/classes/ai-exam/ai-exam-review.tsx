import React from 'react';
import { MathText } from 'app/shared/components/math-text';
import type { AiExamReview as Review, AiReviewQuestion } from './ai-exam.model';
import { useAiExamReview } from './use-ai-exam-review';
import './ai-exam.scss';

interface Props {
  classId: number;
  initial: Review;
  onApproved: (title: string) => void;
  onDeleted: (title: string) => void;
  onBack: () => void;
}

const difficultyLabels: Record<number, string> = {
  1: 'Nhận biết',
  2: 'Thông hiểu',
  3: 'Vận dụng',
  4: 'Vận dụng cao',
};

const checkLabels: Record<AiReviewQuestion['checkStatus'], string> = {
  PASSED: 'AI giải lại: khớp',
  FAILED: 'Cần giáo viên xem',
  PENDING: 'Chưa kiểm được',
};

export const AiExamReview: React.FC<Props> = ({ classId, initial, onApproved, onDeleted, onBack }) => {
  const {
    review,
    busy,
    error,
    editingId,
    draft,
    setDraft,
    confirmDelete,
    setConfirmDelete,
    openAt,
    setOpenAt,
    closesAt,
    setClosesAt,
    confirmed,
    needsReview,
    missingCount,
    complete,
    regenerate,
    confirm,
    startEdit,
    stopEdit,
    saveEdit,
    approve,
    remove,
  } = useAiExamReview({ classId, initial, onApproved, onDeleted });

  return (
    <div className="ai-exam">
      <header className="ai-exam__header">
        <div>
          <h3>Duyệt đề nháp: {review.summary.title}</h3>
          <p>
            Đã có {review.questions.length}/{review.totalRequired} câu
            {needsReview > 0 && ` · ${needsReview} câu cần xem lại`} · Đã xác nhận {confirmed}/{review.totalRequired} câu · Còn{' '}
            {review.remainingOperations} lượt sinh lại hoặc tạo tiếp
          </p>
        </div>
        <span className="ai-exam__badge">Nháp</span>
      </header>

      <p className="ai-exam__warning">
        Nội dung do AI tạo có thể có sai sót. Vui lòng kiểm tra câu hỏi, đáp án và lời giải trước khi xác nhận và duyệt đề.
      </p>

      {error && (
        <div className="classroom-error" role="alert">
          {error}
        </div>
      )}

      {missingCount > 0 && (
        <div className="ai-exam__missing" role="status">
          <span>
            {busy === 'complete'
              ? `AI đang soạn thêm ${missingCount} câu còn thiếu. Các câu đã có được giữ nguyên.`
              : `Đề còn thiếu ${missingCount} câu nên chưa duyệt được: ${review.missing
                  .map(row => `${row.count} câu ${(difficultyLabels[row.difficulty] ?? `độ khó ${row.difficulty}`).toLowerCase()}`)
                  .join(', ')}.`}
          </span>
          <button
            type="button"
            className="btn-pill-primary"
            disabled={busy !== null || editingId !== null || review.remainingOperations < 1}
            onClick={() => void complete()}
          >
            {busy === 'complete' ? 'Đang tạo tiếp...' : `Tạo tiếp ${missingCount} câu`}
          </button>
        </div>
      )}

      <ol className="ai-exam__questions">
        {review.questions.map((question, index) => (
          <li key={question.questionId} className={question.confirmed ? 'is-confirmed' : ''}>
            <div className="ai-exam__tags">
              <strong>Câu {index + 1}</strong>
              <span>{difficultyLabels[question.difficulty] ?? `Độ khó ${question.difficulty}`}</span>
              <span className={`is-${question.checkStatus.toLowerCase()}`} title={question.checkMessage ?? undefined}>
                {question.teacherEdited ? 'Giáo viên đã sửa' : checkLabels[question.checkStatus]}
              </span>
              {question.confirmed && <span className="is-passed">Đã xác nhận</span>}
            </div>

            {editingId === question.questionId && draft ? (
              <div className="ai-exam__edit">
                <label className="ai-exam__field">
                  Nội dung (công thức viết trong $...$)
                  <textarea rows={3} value={draft.content} onChange={event => setDraft({ ...draft, content: event.target.value })} />
                </label>
                {draft.options.map((option, optionIndex) => (
                  <div className="ai-exam__edit-option" key={optionIndex}>
                    <input
                      type="radio"
                      name={`ai-correct-${question.questionId}`}
                      aria-label={`Đáp án ${String.fromCharCode(65 + optionIndex)} đúng`}
                      checked={draft.correctIndex === optionIndex}
                      onChange={() => setDraft({ ...draft, correctIndex: optionIndex })}
                    />
                    <input
                      type="text"
                      aria-label={`Đáp án ${String.fromCharCode(65 + optionIndex)}`}
                      value={option}
                      onChange={event =>
                        setDraft({ ...draft, options: draft.options.map((item, i) => (i === optionIndex ? event.target.value : item)) })
                      }
                    />
                  </div>
                ))}
                <label className="ai-exam__field">
                  Lời giải
                  <textarea
                    rows={4}
                    value={draft.explanation}
                    onChange={event => setDraft({ ...draft, explanation: event.target.value })}
                  />
                </label>
                <div className="ai-exam__actions">
                  <button type="button" className="classroom-secondary-action" disabled={busy !== null} onClick={stopEdit}>
                    Bỏ sửa
                  </button>
                  <button
                    type="button"
                    className="btn-pill-primary"
                    disabled={busy !== null}
                    onClick={() => void saveEdit(question.questionId)}
                  >
                    {busy === `edit-${question.questionId}` ? 'Đang lưu...' : 'Lưu'}
                  </button>
                </div>
              </div>
            ) : (
              <>
                <p className="ai-exam__content">
                  <MathText>{question.content}</MathText>
                </p>
                <ul className="ai-exam__options">
                  {question.options.map((option, optionIndex) => (
                    <li key={optionIndex} className={optionIndex === question.correctIndex ? 'is-correct' : ''}>
                      <strong>{String.fromCharCode(65 + optionIndex)}.</strong> <MathText>{option}</MathText>
                      {optionIndex === question.correctIndex && <span> ✓</span>}
                    </li>
                  ))}
                </ul>
                <details className="ai-exam__explanation">
                  <summary>Lời giải câu hỏi</summary>
                  <div className="ai-exam__explanation-text">
                    <MathText>{question.explanation}</MathText>
                  </div>
                </details>
                <details className="ai-exam__reference">
                  <summary>Kiến thức/phương pháp tham khảo</summary>
                  <p>
                    <strong>Tài liệu:</strong> {question.sourceLabel}
                  </p>
                  <p className="ai-exam__reference-note">
                    Đoạn trích là căn cứ kiến thức hoặc phương pháp, không phải lời giải của câu hỏi này. Dữ kiện trong ví dụ tham khảo có
                    thể khác câu hỏi.
                  </p>
                  {question.sourceQuote && (
                    <>
                      <strong>
                        {question.sourceKind === 'THEORY'
                          ? 'Định nghĩa, quy tắc hoặc phương pháp'
                          : question.sourceKind === 'EXAMPLE'
                            ? 'Ví dụ tham khảo'
                            : 'Đoạn tham khảo'}
                      </strong>
                      <blockquote>
                        <MathText>{question.sourceQuote}</MathText>
                      </blockquote>
                    </>
                  )}
                </details>
                {question.checkStatus !== 'PASSED' && question.checkMessage && <p className="ai-exam__warning">{question.checkMessage}</p>}
                <div className="ai-exam__actions">
                  <button
                    type="button"
                    className="classroom-secondary-action"
                    disabled={busy !== null || editingId !== null}
                    onClick={() => startEdit(question)}
                  >
                    Sửa
                  </button>
                  <button
                    type="button"
                    className="classroom-secondary-action"
                    disabled={busy !== null || editingId !== null || review.remainingOperations < 1}
                    onClick={() => void regenerate(question.questionId)}
                  >
                    {busy === `regenerate-${question.questionId}` ? 'Đang sinh lại...' : 'Sinh lại'}
                  </button>
                  {!question.confirmed && (
                    <button
                      type="button"
                      className="btn-pill-primary"
                      disabled={busy !== null || editingId !== null || question.checkStatus !== 'PASSED'}
                      onClick={() => void confirm(question.questionId)}
                    >
                      Xác nhận câu {index + 1}
                    </button>
                  )}
                </div>
              </>
            )}
          </li>
        ))}
      </ol>

      <div className="ai-exam__grid">
        <label className="ai-exam__field">
          Mở đề
          <input type="datetime-local" value={openAt} onChange={event => setOpenAt(event.target.value)} />
        </label>
        <label className="ai-exam__field">
          Đóng đề
          <input type="datetime-local" value={closesAt} onChange={event => setClosesAt(event.target.value)} />
        </label>
      </div>

      <footer className="ai-exam__actions">
        <button type="button" className="classroom-secondary-action" disabled={busy !== null} onClick={onBack}>
          Để sau
        </button>
        {confirmDelete ? (
          <>
            <span>Xóa đề nháp này?</span>
            <button type="button" className="classroom-secondary-action" disabled={busy !== null} onClick={() => setConfirmDelete(false)}>
              Không
            </button>
            <button type="button" className="classroom-secondary-action" disabled={busy !== null} onClick={() => void remove()}>
              Xóa
            </button>
          </>
        ) : (
          <button type="button" className="classroom-secondary-action" disabled={busy !== null} onClick={() => setConfirmDelete(true)}>
            Xóa đề nháp
          </button>
        )}
        <button
          type="button"
          className="btn-pill-primary"
          disabled={busy !== null || editingId !== null || !review.readyToApprove}
          onClick={() => void approve()}
        >
          {busy === 'approve' ? 'Đang duyệt...' : 'Duyệt đề'}
        </button>
      </footer>
    </div>
  );
};

export default AiExamReview;
