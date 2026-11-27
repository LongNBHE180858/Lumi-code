import React, { useState, useEffect, useRef } from 'react';
import { Modal, Button, Form, Row, Col, Badge, Card, Collapse } from 'react-bootstrap';
import { FontAwesomeIcon } from '@fortawesome/react-fontawesome';
import { faPlus, faTrash, faCheckCircle, faImage, faChevronDown, faChevronUp, faLightbulb } from '@fortawesome/free-solid-svg-icons';
import { toast } from 'react-toastify';
import { ICreateQuestionInput, IQuestionDetailDTO } from '../../course-builder.reducer';

export interface QuestionEditorModalProps {
  show: boolean;
  title?: string;
  question?: IQuestionDetailDTO | null;
  hideDifficulty?: boolean;
  hideScore?: boolean;
  hideExplanation?: boolean;
  onClose: () => void;
  onSave: (input: ICreateQuestionInput) => Promise<void>;
}

interface ISimilarQuestionItem {
  id?: number;
  content: string;
  image?: { dataUrl: string; name: string } | null;
  difficulty: string;
  explanation: string;
  options: { content: string; isCorrect: boolean }[];
  isExpanded: boolean;
}

const IMAGE_MARKDOWN_REGEX = /!\[(.*?)\]\((.*?)\)/;

const extractImageAndText = (fullContent: string) => {
  const match = fullContent.match(IMAGE_MARKDOWN_REGEX);
  if (match) {
    const rawUrl = match[2];
    const textWithoutImage = fullContent.replace(match[0], '').trim();
    return {
      text: textWithoutImage,
      image: { dataUrl: rawUrl, name: match[1] || 'Hình minh họa' },
    };
  }
  return {
    text: fullContent,
    image: null,
  };
};

const combineTextAndImage = (text: string, image: { dataUrl: string; name: string } | null) => {
  if (!image) return text.trim();
  return `${text.trim()}\n\n![${image.name || 'Hình minh họa'}](${image.dataUrl})`;
};

export const QuestionEditorModal = ({
  show,
  title,
  question,
  hideDifficulty = false,
  hideScore = false,
  hideExplanation = false,
  onClose,
  onSave,
}: QuestionEditorModalProps) => {
  // Main question states
  const [content, setContent] = useState('');
  const [image, setImage] = useState<{ dataUrl: string; name: string } | null>(null);
  const [difficulty, setDifficulty] = useState('MEDIUM');
  const [explanation, setExplanation] = useState('');
  const [score, setScore] = useState(1);
  const [options, setOptions] = useState<{ content: string; isCorrect: boolean }[]>([
    { content: '', isCorrect: true },
    { content: '', isCorrect: false },
    { content: '', isCorrect: false },
    { content: '', isCorrect: false },
  ]);

  // Similar questions state
  const [similarQuestions, setSimilarQuestions] = useState<ISimilarQuestionItem[]>([]);
  const [saving, setSaving] = useState(false);

  const fileInputRef = useRef<HTMLInputElement>(null);
  const simFileInputRefs = useRef<{ [key: number]: HTMLInputElement | null }>({});

  const resetForm = () => {
    setContent('');
    setImage(null);
    setDifficulty('MEDIUM');
    setExplanation('');
    setScore(1);
    setOptions([
      { content: '', isCorrect: true },
      { content: '', isCorrect: false },
      { content: '', isCorrect: false },
      { content: '', isCorrect: false },
    ]);
    setSimilarQuestions([]);
  };

  useEffect(() => {
    if (question) {
      const extracted = extractImageAndText(question.content || '');
      setContent(extracted.text);
      setImage(extracted.image);

      const diffStr = String(question.difficulty ?? '').toUpperCase();
      const diffVal = diffStr === '1' || diffStr === 'EASY' ? 'EASY' : diffStr === '5' || diffStr === 'HARD' ? 'HARD' : 'MEDIUM';
      setDifficulty(diffVal);
      setExplanation(question.explanation || '');
      setScore(question.score || 1);
      setOptions(
        question.options?.length
          ? question.options.map(o => ({ content: o.content, isCorrect: o.isCorrect }))
          : [
              { content: '', isCorrect: true },
              { content: '', isCorrect: false },
              { content: '', isCorrect: false },
              { content: '', isCorrect: false },
            ],
      );

      // Load similar questions
      if (question.similarQuestions && question.similarQuestions.length > 0) {
        setSimilarQuestions(
          question.similarQuestions.map(sq => {
            const sqExt = extractImageAndText(sq.content || '');
            const sqDiff = String(sq.difficulty ?? '').toUpperCase();
            return {
              id: sq.id,
              content: sqExt.text,
              image: sqExt.image,
              difficulty: sqDiff === '1' || sqDiff === 'EASY' ? 'EASY' : sqDiff === '5' || sqDiff === 'HARD' ? 'HARD' : 'MEDIUM',
              explanation: sq.explanation || '',
              options: sq.options?.length
                ? sq.options.map(o => ({ content: o.content, isCorrect: o.isCorrect }))
                : [
                    { content: '', isCorrect: true },
                    { content: '', isCorrect: false },
                    { content: '', isCorrect: false },
                    { content: '', isCorrect: false },
                  ],
              isExpanded: false,
            };
          }),
        );
      } else {
        setSimilarQuestions([]);
      }
    } else {
      resetForm();
    }
  }, [question, show]);

  // Main question options handling
  const handleOptionContentChange = (index: number, val: string) => {
    const updated = [...options];
    updated[index].content = val;
    setOptions(updated);
  };

  const handleSetCorrect = (index: number) => {
    const updated = options.map((opt, i) => ({
      ...opt,
      isCorrect: i === index,
    }));
    setOptions(updated);
  };

  const handleAddOption = () => {
    setOptions([...options, { content: '', isCorrect: false }]);
  };

  const handleRemoveOption = (index: number) => {
    if (options.length <= 2) {
      toast.error('Câu hỏi cần tối thiểu 2 phương án trả lời.');
      return;
    }
    const updated = options.filter((_, i) => i !== index);
    if (!updated.some(o => o.isCorrect) && updated.length > 0) {
      updated[0].isCorrect = true;
    }
    setOptions(updated);
  };

  // Image Upload helper
  const handleSelectImage = (file: File, callback: (img: { dataUrl: string; name: string }) => void) => {
    if (!file.type.startsWith('image/')) {
      toast.error('Vui lòng chọn tệp hình ảnh (PNG, JPG, WEBP)');
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      toast.error('Dung lượng ảnh tối đa là 5MB.');
      return;
    }
    const reader = new FileReader();
    reader.onload = e => {
      if (e.target?.result) {
        callback({ dataUrl: e.target.result as string, name: file.name });
      }
    };
    reader.readAsDataURL(file);
  };

  // Similar questions handling
  const handleAddSimilarQuestion = () => {
    setSimilarQuestions(prev => [
      ...prev,
      {
        content: '',
        image: null,
        difficulty: 'MEDIUM',
        explanation: '',
        options: [
          { content: '', isCorrect: true },
          { content: '', isCorrect: false },
          { content: '', isCorrect: false },
          { content: '', isCorrect: false },
        ],
        isExpanded: true,
      },
    ]);
  };

  const handleToggleSimilarExpand = (idx: number) => {
    setSimilarQuestions(prev => prev.map((sq, i) => (i === idx ? { ...sq, isExpanded: !sq.isExpanded } : sq)));
  };

  const handleRemoveSimilarQuestion = (idx: number) => {
    setSimilarQuestions(prev => prev.filter((_, i) => i !== idx));
  };

  const handleUpdateSimilarField = (idx: number, field: keyof ISimilarQuestionItem, value: any) => {
    setSimilarQuestions(prev => prev.map((sq, i) => (i === idx ? { ...sq, [field]: value } : sq)));
  };

  const handleSimilarOptionChange = (qIdx: number, optIdx: number, val: string) => {
    setSimilarQuestions(prev =>
      prev.map((sq, i) => {
        if (i !== qIdx) return sq;
        const newOpts = [...sq.options];
        newOpts[optIdx].content = val;
        return { ...sq, options: newOpts };
      }),
    );
  };

  const handleSimilarSetCorrect = (qIdx: number, optIdx: number) => {
    setSimilarQuestions(prev =>
      prev.map((sq, i) => {
        if (i !== qIdx) return sq;
        const newOpts = sq.options.map((opt, oi) => ({
          ...opt,
          isCorrect: oi === optIdx,
        }));
        return { ...sq, options: newOpts };
      }),
    );
  };

  const handleSimilarAddOption = (qIdx: number) => {
    setSimilarQuestions(prev =>
      prev.map((sq, i) => {
        if (i !== qIdx) return sq;
        return { ...sq, options: [...sq.options, { content: '', isCorrect: false }] };
      }),
    );
  };

  const handleSimilarRemoveOption = (qIdx: number, optIdx: number) => {
    setSimilarQuestions(prev =>
      prev.map((sq, i) => {
        if (i !== qIdx) return sq;
        if (sq.options.length <= 2) {
          toast.error('Câu hỏi tương tự cần tối thiểu 2 phương án trả lời.');
          return sq;
        }
        const newOpts = sq.options.filter((_, oi) => oi !== optIdx);
        if (!newOpts.some(o => o.isCorrect) && newOpts.length > 0) {
          newOpts[0].isCorrect = true;
        }
        return { ...sq, options: newOpts };
      }),
    );
  };

  const validateInputs = (): ICreateQuestionInput | null => {
    if (!content.trim()) {
      toast.error('Vui lòng nhập nội dung câu hỏi chính.');
      return null;
    }
    if (options.some(o => !o.content.trim())) {
      toast.error('Vui lòng điền nội dung cho tất cả các phương án của câu hỏi chính.');
      return null;
    }
    if (!options.some(o => o.isCorrect)) {
      toast.error('Vui lòng đánh dấu ít nhất 1 đáp án đúng cho câu hỏi chính.');
      return null;
    }

    // Validate similar questions
    for (let i = 0; i < similarQuestions.length; i++) {
      const sq = similarQuestions[i];
      if (!sq.content.trim()) {
        toast.error(`Vui lòng nhập nội dung cho Câu hỏi tương tự #${i + 1}.`);
        return null;
      }
      if (sq.options.some(o => !o.content.trim())) {
        toast.error(`Vui lòng điền đầy đủ các phương án cho Câu hỏi tương tự #${i + 1}.`);
        return null;
      }
      if (!sq.options.some(o => o.isCorrect)) {
        toast.error(`Vui lòng đánh dấu đáp án đúng cho Câu hỏi tương tự #${i + 1}.`);
        return null;
      }
    }

    const compiledMainContent = combineTextAndImage(content, image);
    const compiledSims: ICreateQuestionInput[] = similarQuestions.map((sq, idx) => ({
      content: combineTextAndImage(sq.content, sq.image),
      difficulty: sq.difficulty,
      explanation: sq.explanation.trim(),
      score: 1,
      orderIndex: idx,
      options: sq.options.map((o, oi) => ({ content: o.content.trim(), isCorrect: o.isCorrect, orderIndex: oi })),
    }));

    return {
      content: compiledMainContent,
      difficulty: hideDifficulty ? 'MEDIUM' : difficulty,
      explanation: hideExplanation ? '' : explanation.trim(),
      score: hideScore ? 1 : score,
      orderIndex: 0,
      options: options.map((o, idx) => ({ content: o.content.trim(), isCorrect: o.isCorrect, orderIndex: idx })),
      similarQuestions: compiledSims,
    };
  };

  // Submit and Close
  const handleSubmit = async () => {
    const payload = validateInputs();
    if (!payload) return;

    setSaving(true);
    try {
      await onSave(payload);
      onClose();
    } catch (err: any) {
      toast.error(err?.response?.data?.message || 'Có lỗi xảy ra khi lưu câu hỏi.');
    } finally {
      setSaving(false);
    }
  };

  // Save and continue adding next question
  const handleSaveAndAddAnother = async () => {
    const payload = validateInputs();
    if (!payload) return;

    setSaving(true);
    try {
      await onSave(payload);
      resetForm();
      toast.success('Đã lưu câu hỏi thành công. Mời tiếp tục nhập câu tiếp theo!');
    } catch (err: any) {
      toast.error(err?.response?.data?.message || 'Có lỗi xảy ra khi lưu câu hỏi.');
    } finally {
      setSaving(false);
    }
  };

  const modalTitle = title || (question ? 'Chỉnh sửa câu hỏi luyện tập' : 'Thêm câu hỏi luyện tập mới');

  return (
    <Modal show={show} onHide={onClose} size="xl" centered backdrop="static" scrollable>
      <Modal.Header closeButton={!saving}>
        <Modal.Title className="fw-bold fs-5 text-dark">{modalTitle}</Modal.Title>
      </Modal.Header>

      <Modal.Body className="p-4 bg-light-subtle">
        {/* CARD 1: CÂU HỎI CHÍNH */}
        <Card className="p-4 border-0 shadow-sm rounded-4 mb-4 bg-white">
          <div className="d-flex justify-content-between align-items-center mb-3">
            <h6 className="fw-bold text-primary mb-0">1. CÂU HỎI CHÍNH (Hiển thị trong bài luyện tập)</h6>
            <Badge bg="primary-subtle" className="text-primary px-2 py-1">
              Câu hỏi chính
            </Badge>
          </div>

          <Form.Group className="mb-3">
            <Form.Label className="fw-semibold small">
              Nội dung câu hỏi <span className="text-danger">*</span>
            </Form.Label>
            <Form.Control
              as="textarea"
              rows={3}
              placeholder="Nhập nội dung câu hỏi... (Hỗ trợ công thức toán $...$ hoặc $$...$$)"
              value={content}
              onChange={e => setContent(e.target.value)}
              disabled={saving}
              className="rounded-3"
            />
          </Form.Group>

          {/* Ảnh minh họa câu hỏi chính */}
          <div className="mb-3">
            <div className="d-flex align-items-center gap-2 mb-2">
              <span className="fw-semibold small text-muted">Ảnh minh họa (tùy chọn):</span>
              <input
                type="file"
                ref={fileInputRef}
                style={{ display: 'none' }}
                accept="image/*"
                onChange={e => {
                  const file = e.target.files?.[0];
                  if (file) handleSelectImage(file, img => setImage(img));
                  e.target.value = '';
                }}
              />
              <Button
                variant="outline-secondary"
                size="sm"
                className="rounded-pill px-3 py-1"
                disabled={saving}
                onClick={() => fileInputRef.current?.click()}
              >
                <FontAwesomeIcon icon={faImage} className="me-1 text-primary" />
                {image ? 'Đổi ảnh khác' : 'Tải ảnh lên'}
              </Button>
            </div>

            {image && (
              <div
                className="p-2 border rounded-3 bg-light d-flex align-items-center justify-content-between"
                style={{ maxWidth: '420px' }}
              >
                <div className="d-flex align-items-center gap-2 text-truncate">
                  <img
                    src={image.dataUrl}
                    alt="Preview"
                    className="rounded border"
                    style={{ width: '48px', height: '48px', objectFit: 'cover' }}
                  />
                  <span className="small text-truncate" title={image.name}>
                    {image.name}
                  </span>
                </div>
                <Button variant="link" size="sm" className="text-danger p-1" onClick={() => setImage(null)} title="Xóa ảnh">
                  <FontAwesomeIcon icon={faTrash} />
                </Button>
              </div>
            )}
          </div>

          {/* Độ khó & Điểm số */}
          {(!hideDifficulty || !hideScore) && (
            <Row className="mb-3">
              {!hideDifficulty && (
                <Col md={hideScore ? 12 : 6}>
                  <Form.Group>
                    <Form.Label className="fw-semibold small">Mức độ khó</Form.Label>
                    <Form.Select value={difficulty} onChange={e => setDifficulty(e.target.value)} disabled={saving} className="rounded-3">
                      <option value="EASY">Dễ (Nhận biết)</option>
                      <option value="MEDIUM">Trung bình (Thông hiểu)</option>
                      <option value="HARD">Khó (Vận dụng)</option>
                    </Form.Select>
                  </Form.Group>
                </Col>
              )}
              {!hideScore && (
                <Col md={hideDifficulty ? 12 : 6}>
                  <Form.Group>
                    <Form.Label className="fw-semibold small">Điểm số</Form.Label>
                    <Form.Control
                      type="number"
                      min={0.5}
                      step={0.5}
                      value={score}
                      onChange={e => setScore(parseFloat(e.target.value) || 1)}
                      disabled={saving}
                      className="rounded-3"
                    />
                  </Form.Group>
                </Col>
              )}
            </Row>
          )}

          {/* Phương án trả lời câu hỏi chính */}
          <div className="mb-3">
            <Form.Label className="fw-semibold small mb-2">
              Các phương án trả lời <span className="text-danger">*</span> (Tick chọn 1 đáp án đúng)
            </Form.Label>
            {options.map((opt, idx) => (
              <div key={idx} className="d-flex align-items-center gap-2 mb-2">
                <Form.Check
                  type="radio"
                  name="mainCorrectOption"
                  id={`main-opt-${idx}`}
                  checked={opt.isCorrect}
                  onChange={() => handleSetCorrect(idx)}
                  disabled={saving}
                  title="Đánh dấu đáp án đúng"
                  className="fs-5"
                />
                <span className="badge rounded-pill bg-light text-dark border px-2 py-1">{String.fromCharCode(65 + idx)}</span>
                <Form.Control
                  type="text"
                  placeholder={`Nội dung phương án ${String.fromCharCode(65 + idx)}`}
                  value={opt.content}
                  onChange={e => handleOptionContentChange(idx, e.target.value)}
                  disabled={saving}
                  className="rounded-3"
                />
                {opt.isCorrect && (
                  <Badge bg="success" className="px-2 py-1 text-nowrap">
                    <FontAwesomeIcon icon={faCheckCircle} className="me-1" /> Đáp án đúng
                  </Badge>
                )}
                <Button
                  variant="outline-danger"
                  size="sm"
                  disabled={saving || options.length <= 2}
                  onClick={() => handleRemoveOption(idx)}
                  className="rounded-circle"
                  title="Xóa phương án"
                >
                  <FontAwesomeIcon icon={faTrash} />
                </Button>
              </div>
            ))}

            <Button variant="outline-primary" size="sm" className="mt-1 rounded-pill" onClick={handleAddOption} disabled={saving}>
              <FontAwesomeIcon icon={faPlus} className="me-1" /> Thêm phương án
            </Button>
          </div>

          {/* Giải thích đáp án câu hỏi chính */}
          {!hideExplanation && (
            <Form.Group className="mt-2">
              <Form.Label className="fw-semibold small">
                <FontAwesomeIcon icon={faLightbulb} className="text-warning me-1" />
                Giải thích đáp án & phương pháp làm (tùy chọn)
              </Form.Label>
              <Form.Control
                as="textarea"
                rows={2}
                placeholder="Giải thích chi tiết các bước làm để học sinh hiểu bài khi xem đáp án..."
                value={explanation}
                onChange={e => setExplanation(e.target.value)}
                disabled={saving}
                className="rounded-3"
              />
            </Form.Group>
          )}
        </Card>

        {/* CARD 2: CÂU HỎI TƯƠNG TỰ (SIMILAR QUESTIONS) */}
        <Card className="p-4 border-0 shadow-sm rounded-4 bg-white border-start border-4 border-warning">
          <div className="d-flex justify-content-between align-items-center mb-2">
            <div>
              <h6 className="fw-bold text-dark mb-0">
                2. CÂU HỎI TƯƠNG TỰ (Tùy chọn)
                <Badge bg="warning-subtle" className="text-warning-emphasis ms-2 rounded-pill">
                  {similarQuestions.length} câu
                </Badge>
              </h6>
              <span className="text-muted small">
                Học sinh làm sai câu chính sẽ có nút <strong>"Làm câu hỏi tương tự"</strong> để luyện tập cải thiện kiến thức ngay tại chỗ.
              </span>
            </div>
            <Button variant="warning" size="sm" className="rounded-pill fw-semibold" onClick={handleAddSimilarQuestion} disabled={saving}>
              <FontAwesomeIcon icon={faPlus} className="me-1" /> Thêm câu hỏi tương tự
            </Button>
          </div>

          {similarQuestions.length === 0 ? (
            <div className="p-3 border rounded-3 bg-light text-muted small mt-2 text-center">
              Chưa có câu hỏi tương tự nào cho câu hỏi này. Nhấn <strong>"+ Thêm câu hỏi tương tự"</strong> để bổ sung câu hỏi biến thể.
            </div>
          ) : (
            <div className="d-flex flex-column gap-3 mt-3">
              {similarQuestions.map((sq, qIdx) => (
                <div key={qIdx} className="border rounded-3 overflow-hidden shadow-sm bg-white">
                  {/* Header câu hỏi tương tự */}
                  <div
                    className="p-3 bg-light d-flex justify-content-between align-items-center cursor-pointer"
                    style={{ cursor: 'pointer' }}
                    onClick={() => handleToggleSimilarExpand(qIdx)}
                  >
                    <div className="d-flex align-items-center gap-2 text-truncate" style={{ maxWidth: '80%' }}>
                      <Badge bg="warning" className="text-dark">
                        Câu tương tự #{qIdx + 1}
                      </Badge>
                      <span className="fw-semibold text-truncate small text-dark">
                        {sq.content ? sq.content : '(Chưa nhập nội dung câu hỏi)'}
                      </span>
                    </div>
                    <div className="d-flex align-items-center gap-2">
                      <Button
                        variant="link"
                        size="sm"
                        className="text-danger p-0 me-2"
                        title="Xóa câu hỏi tương tự này"
                        onClick={e => {
                          e.stopPropagation();
                          handleRemoveSimilarQuestion(qIdx);
                        }}
                      >
                        <FontAwesomeIcon icon={faTrash} />
                      </Button>
                      <FontAwesomeIcon icon={sq.isExpanded ? faChevronUp : faChevronDown} className="text-muted" />
                    </div>
                  </div>

                  {/* Body câu hỏi tương tự (Collapse) */}
                  <Collapse in={sq.isExpanded}>
                    <div className="p-3 border-top">
                      <Form.Group className="mb-3">
                        <Form.Label className="fw-semibold small">
                          Nội dung câu hỏi tương tự <span className="text-danger">*</span>
                        </Form.Label>
                        <Form.Control
                          as="textarea"
                          rows={2}
                          placeholder="Nhập nội dung câu hỏi tương tự..."
                          value={sq.content}
                          onChange={e => handleUpdateSimilarField(qIdx, 'content', e.target.value)}
                          disabled={saving}
                          className="rounded-3"
                        />
                      </Form.Group>

                      {/* Ảnh minh họa cho câu tương tự */}
                      <div className="mb-3">
                        <div className="d-flex align-items-center gap-2 mb-2">
                          <span className="fw-semibold small text-muted">Ảnh minh họa (tùy chọn):</span>
                          <input
                            type="file"
                            ref={el => (simFileInputRefs.current[qIdx] = el)}
                            style={{ display: 'none' }}
                            accept="image/*"
                            onChange={e => {
                              const file = e.target.files?.[0];
                              if (file) {
                                handleSelectImage(file, img => handleUpdateSimilarField(qIdx, 'image', img));
                              }
                              e.target.value = '';
                            }}
                          />
                          <Button
                            variant="outline-secondary"
                            size="sm"
                            className="rounded-pill px-3 py-1"
                            disabled={saving}
                            onClick={() => simFileInputRefs.current[qIdx]?.click()}
                          >
                            <FontAwesomeIcon icon={faImage} className="me-1 text-primary" />
                            {sq.image ? 'Đổi ảnh khác' : 'Tải ảnh lên'}
                          </Button>
                        </div>

                        {sq.image && (
                          <div
                            className="p-2 border rounded-3 bg-light d-flex align-items-center justify-content-between"
                            style={{ maxWidth: '380px' }}
                          >
                            <div className="d-flex align-items-center gap-2 text-truncate">
                              <img
                                src={sq.image.dataUrl}
                                alt="Preview"
                                className="rounded border"
                                style={{ width: '40px', height: '40px', objectFit: 'cover' }}
                              />
                              <span className="small text-truncate" title={sq.image.name}>
                                {sq.image.name}
                              </span>
                            </div>
                            <Button
                              variant="link"
                              size="sm"
                              className="text-danger p-1"
                              onClick={() => handleUpdateSimilarField(qIdx, 'image', null)}
                              title="Xóa ảnh"
                            >
                              <FontAwesomeIcon icon={faTrash} />
                            </Button>
                          </div>
                        )}
                      </div>

                      {/* Phương án cho câu hỏi tương tự */}
                      <div className="mb-3">
                        <Form.Label className="fw-semibold small mb-2">Các phương án trả lời:</Form.Label>
                        {sq.options.map((opt, optIdx) => (
                          <div key={optIdx} className="d-flex align-items-center gap-2 mb-2">
                            <Form.Check
                              type="radio"
                              name={`sim-${qIdx}-opt`}
                              id={`sim-${qIdx}-opt-${optIdx}`}
                              checked={opt.isCorrect}
                              onChange={() => handleSimilarSetCorrect(qIdx, optIdx)}
                              disabled={saving}
                              title="Đánh dấu đáp án đúng"
                            />
                            <span className="badge rounded-pill bg-light text-dark border px-2 py-1">
                              {String.fromCharCode(65 + optIdx)}
                            </span>
                            <Form.Control
                              type="text"
                              placeholder={`Phương án ${String.fromCharCode(65 + optIdx)}`}
                              value={opt.content}
                              onChange={e => handleSimilarOptionChange(qIdx, optIdx, e.target.value)}
                              disabled={saving}
                              className="rounded-3"
                            />
                            {opt.isCorrect && (
                              <Badge bg="success" className="px-2 py-1 text-nowrap">
                                <FontAwesomeIcon icon={faCheckCircle} /> Đúng
                              </Badge>
                            )}
                            <Button
                              variant="outline-danger"
                              size="sm"
                              disabled={saving || sq.options.length <= 2}
                              onClick={() => handleSimilarRemoveOption(qIdx, optIdx)}
                              className="rounded-circle"
                              title="Xóa phương án"
                            >
                              <FontAwesomeIcon icon={faTrash} />
                            </Button>
                          </div>
                        ))}

                        <Button
                          variant="outline-secondary"
                          size="sm"
                          className="mt-1 rounded-pill"
                          onClick={() => handleSimilarAddOption(qIdx)}
                          disabled={saving}
                        >
                          <FontAwesomeIcon icon={faPlus} className="me-1" /> Thêm phương án
                        </Button>
                      </div>

                      {/* Giải thích câu hỏi tương tự */}
                      <Form.Group>
                        <Form.Label className="fw-semibold small">Giải thích đáp án câu tương tự</Form.Label>
                        <Form.Control
                          as="textarea"
                          rows={2}
                          placeholder="Giải thích cách làm câu hỏi tương tự này..."
                          value={sq.explanation}
                          onChange={e => handleUpdateSimilarField(qIdx, 'explanation', e.target.value)}
                          disabled={saving}
                          className="rounded-3"
                        />
                      </Form.Group>
                    </div>
                  </Collapse>
                </div>
              ))}
            </div>
          )}
        </Card>
      </Modal.Body>

      <Modal.Footer className="d-flex justify-content-between">
        <Button variant="secondary" onClick={onClose} disabled={saving} className="rounded-3">
          Hủy
        </Button>
        <div className="d-flex align-items-center gap-2">
          {/* Nút Tạo thêm câu bên cạnh nút Lưu */}
          {!question && (
            <Button variant="outline-primary" onClick={handleSaveAndAddAnother} disabled={saving} className="rounded-3 fw-semibold">
              {saving ? 'Đang lưu...' : 'Lưu & Tạo thêm câu'}
            </Button>
          )}
          <Button variant="primary" onClick={handleSubmit} disabled={saving} className="rounded-3 fw-semibold">
            {saving ? 'Đang lưu...' : question ? 'Cập nhật câu hỏi' : 'Lưu câu hỏi'}
          </Button>
        </div>
      </Modal.Footer>
    </Modal>
  );
};

export default QuestionEditorModal;
