import React from 'react';
import { Modal, Button, Badge, Card } from 'react-bootstrap';
import { FontAwesomeIcon } from '@fortawesome/react-fontawesome';
import { faCheckCircle, faCircleQuestion } from '@fortawesome/free-solid-svg-icons';
import { IQuestionDetailDTO } from '../../course-builder.reducer';

interface QuestionDetailModalProps {
  show: boolean;
  question: IQuestionDetailDTO | null;
  onClose: () => void;
}

const IMAGE_MARKDOWN_REGEX = /!\[(.*?)\]\((.*?)\)/;

const parseContent = (content: string) => {
  const match = content.match(IMAGE_MARKDOWN_REGEX);
  if (match) {
    const rawUrl = match[2];
    const textWithoutImage = content.replace(match[0], '').trim();
    return {
      text: textWithoutImage,
      imageUrl: rawUrl,
      imageAlt: match[1] || 'Hình minh họa',
    };
  }
  return {
    text: content,
    imageUrl: null,
    imageAlt: '',
  };
};

export const QuestionDetailModal = ({ show, question, onClose }: QuestionDetailModalProps) => {
  if (!question) return null;

  const difficultyText = (diff: any) => {
    const s = String(diff ?? '').toUpperCase();
    if (s === '1' || s === 'EASY') return { label: 'Dễ', bg: 'success' };
    if (s === '5' || s === 'HARD') return { label: 'Khó', bg: 'danger' };
    return { label: 'Trung bình', bg: 'warning' };
  };

  const diffInfo = difficultyText(question.difficulty);
  const parsedMain = parseContent(question.content || '');

  return (
    <Modal show={show} onHide={onClose} size="lg" centered scrollable>
      <Modal.Header closeButton>
        <Modal.Title className="fw-bold h5 mb-0">
          <FontAwesomeIcon icon={faCircleQuestion} className="text-primary me-2" />
          Chi tiết câu hỏi luyện tập
        </Modal.Title>
      </Modal.Header>
      <Modal.Body className="p-4">
        <div className="mb-3 d-flex flex-wrap gap-2 align-items-center">
          {question.knowledgeNodes && question.knowledgeNodes.length > 0
            ? question.knowledgeNodes.map(kn => (
                <Badge key={kn.id} bg="info-subtle" className="text-info-emphasis border border-info-subtle px-2 py-1">
                  📌 {kn.title}
                </Badge>
              ))
            : question.knowledgeNodeTitle && (
                <Badge bg="info-subtle" className="text-info-emphasis border border-info-subtle px-2 py-1">
                  📌 {question.knowledgeNodeTitle}
                </Badge>
              )}
          <Badge bg={diffInfo.bg} className="px-2 py-1">
            Độ khó: {diffInfo.label}
          </Badge>
          {question.score != null && (
            <Badge bg="secondary" className="px-2 py-1">
              Điểm: {question.score}
            </Badge>
          )}
          {question.similarQuestions && question.similarQuestions.length > 0 && (
            <Badge bg="warning" className="text-dark px-2 py-1">
              {question.similarQuestions.length} câu hỏi tương tự
            </Badge>
          )}
        </div>

        {/* Nội dung câu hỏi chính */}
        <div className="p-3 bg-light rounded-3 mb-3 border">
          <div className="text-muted small fw-semibold mb-1">Nội dung câu hỏi:</div>
          <div className="fw-semibold text-dark fs-6" style={{ whiteSpace: 'pre-line' }}>
            {parsedMain.text}
          </div>
          {parsedMain.imageUrl && (
            <div className="mt-3 text-center">
              <img
                src={parsedMain.imageUrl}
                alt={parsedMain.imageAlt}
                className="img-fluid rounded border shadow-sm"
                style={{ maxHeight: '280px' }}
              />
            </div>
          )}
        </div>

        {/* Phương án trả lời */}
        <div className="mb-3">
          <div className="fw-semibold small text-muted mb-2">Các phương án trả lời:</div>
          <div className="d-flex flex-column gap-2">
            {question.options?.map((opt, idx) => (
              <div
                key={opt.id || idx}
                className={`p-2 px-3 rounded-3 border d-flex justify-content-between align-items-center ${
                  opt.isCorrect ? 'bg-success-subtle border-success text-success-emphasis fw-semibold' : 'bg-white'
                }`}
              >
                <div className="d-flex align-items-center gap-2">
                  <span className="badge rounded-pill bg-light text-dark border">{String.fromCharCode(65 + idx)}</span>
                  <span>{opt.content}</span>
                </div>
                {opt.isCorrect && (
                  <Badge bg="success" className="px-2 py-1 d-flex align-items-center gap-1">
                    <FontAwesomeIcon icon={faCheckCircle} /> Đáp án đúng
                  </Badge>
                )}
              </div>
            ))}
          </div>
        </div>

        {/* Giải thích */}
        {question.explanation && (
          <div className="p-3 bg-info-subtle text-info-emphasis rounded-3 border border-info-subtle mb-3">
            <div className="fw-bold small mb-1">Giải thích đáp án:</div>
            <div className="small" style={{ whiteSpace: 'pre-line' }}>
              {question.explanation}
            </div>
          </div>
        )}

        {/* Danh sách câu hỏi tương tự con */}
        {question.similarQuestions && question.similarQuestions.length > 0 && (
          <div className="mt-4 pt-3 border-top">
            <h6 className="fw-bold text-dark mb-3">Danh sách câu hỏi tương tự ({question.similarQuestions.length} câu)</h6>
            <div className="d-flex flex-column gap-3">
              {question.similarQuestions.map((sq, sqIdx) => {
                const parsedSq = parseContent(sq.content || '');
                return (
                  <Card key={sq.id || sqIdx} className="p-3 border rounded-3 bg-light-subtle">
                    <div className="fw-bold small text-warning-emphasis mb-1">Câu tương tự #{sqIdx + 1}:</div>
                    <div className="small text-dark mb-2" style={{ whiteSpace: 'pre-line' }}>
                      {parsedSq.text}
                    </div>
                    {parsedSq.imageUrl && (
                      <div className="mb-2 text-center">
                        <img src={parsedSq.imageUrl} alt="Minh họa" className="img-fluid rounded border" style={{ maxHeight: '180px' }} />
                      </div>
                    )}
                    <div className="d-flex flex-column gap-1 mb-2">
                      {sq.options?.map((opt, oi) => (
                        <div
                          key={opt.id || oi}
                          className={`p-1 px-2 rounded border small d-flex justify-content-between align-items-center ${
                            opt.isCorrect ? 'bg-success-subtle border-success text-success fw-semibold' : 'bg-white'
                          }`}
                        >
                          <span>
                            <strong>{String.fromCharCode(65 + oi)}.</strong> {opt.content}
                          </span>
                          {opt.isCorrect && (
                            <Badge bg="success" className="px-1 py-0">
                              Đúng
                            </Badge>
                          )}
                        </div>
                      ))}
                    </div>
                    {sq.explanation && (
                      <div className="small text-muted fst-italic">
                        <strong>Giải thích:</strong> {sq.explanation}
                      </div>
                    )}
                  </Card>
                );
              })}
            </div>
          </div>
        )}
      </Modal.Body>
      <Modal.Footer>
        <Button variant="secondary" onClick={onClose} className="rounded-3">
          Đóng
        </Button>
      </Modal.Footer>
    </Modal>
  );
};

export default QuestionDetailModal;
