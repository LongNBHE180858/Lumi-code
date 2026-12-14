import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Modal } from 'react-bootstrap';
import { toast } from 'react-toastify';
import { MathText } from 'app/shared/components/math-text';
import {
  createParentPractice,
  getParentPracticeForEdit,
  getParentPracticeTags,
  getSimilarBankQuestions,
  roadmapErrorMessage,
  searchParentQuestionBank,
  updateParentPractice,
  uploadParentPracticeImage,
} from '../roadmap.reducer';
import type {
  AnalysisTagRef,
  BankQuestionItem,
  EditManualQuestionView,
  ManualQuestionInput,
  ParentPracticeSummary,
  ParentPracticeTag,
  PracticeFocusType,
  UploadedPracticeImageResponse,
} from '../roadmap.model';

interface ParentAssignModalProps {
  show: boolean;
  editingExamId?: number | null;
  studentId: number;
  studentName: string;
  subjectId: number;
  subjectName: string;
  initialTags: AnalysisTagRef[];
  initialFocusType: PracticeFocusType;
  strengthPresets: AnalysisTagRef[];
  weaknessPresets: AnalysisTagRef[];
  onClose: () => void;
  onCreated: (created: ParentPracticeSummary) => void;
  onUpdated?: (updated: ParentPracticeSummary) => void;
}

const TIER_LABELS: Record<string, string> = {
  EASY: 'Dễ',
  MEDIUM: 'Trung bình',
  HARD: 'Khó',
};

const EMPTY_OPTIONS = ['', '', '', ''];

interface SimilarDraftItem {
  content: string;
  difficulty: number;
  options: string[];
  correctIdx: number;
  explanation: string;
  image: UploadedPracticeImageResponse | null;
}

const createEmptySimilarDraft = (difficulty = 2): SimilarDraftItem => ({
  content: '',
  difficulty,
  options: [...EMPTY_OPTIONS],
  correctIdx: 0,
  explanation: '',
  image: null,
});

const combineContentAndImageUrl = (text: string, image: UploadedPracticeImageResponse | null, usePreview = false): string => {
  const clean = text.trim();
  if (!image) return clean;
  const imgUrl = usePreview ? image.previewUrl : image.storageUrl;
  const imgTag = `![${image.fileName || 'Hình minh họa'}](${imgUrl})`;
  return clean ? `${clean}\n\n${imgTag}` : imgTag;
};

interface ManualQuestionDraft {
  text: string;
  image: UploadedPracticeImageResponse | null;
  difficulty: number;
  options: string[];
  correctIdx: number;
  explanation: string;
  similarQuestions: SimilarDraftItem[];
}

const toManualQuestionInput = (draft: ManualQuestionDraft): ManualQuestionInput => ({
  content: combineContentAndImageUrl(draft.text, draft.image, false),
  difficulty: draft.difficulty,
  explanation: draft.explanation.trim() || undefined,
  options: draft.options.map((content, idx) => ({ content: content.trim(), correct: idx === draft.correctIdx })),
  similarQuestions:
    draft.similarQuestions.length > 0
      ? draft.similarQuestions.map(sq => ({
          content: combineContentAndImageUrl(sq.content, sq.image, false),
          difficulty: sq.difficulty,
          explanation: sq.explanation.trim() || undefined,
          options: sq.options.map((content, idx) => ({ content: content.trim(), correct: idx === sq.correctIdx })),
        }))
      : undefined,
});

const fromEditManualView = (view: EditManualQuestionView): ManualQuestionDraft => {
  const opts = [...view.options.map(o => o.content)];
  while (opts.length < 4) opts.push('');
  const correctIdx = Math.max(
    0,
    view.options.findIndex(o => o.correct),
  );
  return {
    text: view.text ?? '',
    image: view.image ?? null,
    difficulty: view.difficulty ?? 2,
    options: opts.slice(0, 4),
    correctIdx,
    explanation: view.explanation ?? '',
    similarQuestions: (view.similarQuestions ?? []).map(sq => {
      const sOpts = [...sq.options.map(o => o.content)];
      while (sOpts.length < 4) sOpts.push('');
      const sCorrect = Math.max(
        0,
        sq.options.findIndex(o => o.correct),
      );
      return {
        content: sq.text ?? '',
        difficulty: sq.difficulty ?? 2,
        options: sOpts.slice(0, 4),
        correctIdx: sCorrect,
        explanation: sq.explanation ?? '',
        image: sq.image ?? null,
      };
    }),
  };
};

const getQuestionFingerprint = (q: BankQuestionItem): string => {
  const norm = (s: string) => s.trim().replace(/\s+/g, ' ').toLowerCase();
  const sortedOpts = q.options
    .map(o => `${Boolean(o.isCorrect)}:${norm(o.content)}`)
    .sort()
    .join('||');
  return `${norm(q.content)}###${sortedOpts}`;
};

export const ParentAssignModal: React.FC<ParentAssignModalProps> = ({
  show,
  editingExamId = null,
  studentId,
  studentName,
  subjectId,
  subjectName,
  initialTags,
  initialFocusType,
  strengthPresets,
  weaknessPresets,
  onClose,
  onCreated,
  onUpdated,
}) => {
  const isEditingExam = editingExamId != null;
  const [editLoading, setEditLoading] = useState(false);
  const [title, setTitle] = useState('');
  const [durationMinutes, setDurationMinutes] = useState(20);
  const [focusType, setFocusType] = useState<PracticeFocusType>('WEAKNESS');
  const [selectedTags, setSelectedTags] = useState<ParentPracticeTag[]>([]);

  const [allSubjectTags, setAllSubjectTags] = useState<ParentPracticeTag[]>([]);
  const [tagQuery, setTagQuery] = useState('');

  const [activeTab, setActiveTab] = useState<'BANK' | 'MANUAL'>('BANK');
  const [difficultyFilter, setDifficultyFilter] = useState<'ALL' | 'EASY' | 'MEDIUM' | 'HARD'>('ALL');
  const [bankKeyword, setBankKeyword] = useState('');
  const [debouncedKeyword, setDebouncedKeyword] = useState('');
  const [bankLoading, setBankLoading] = useState(false);
  const [bankLoadingMore, setBankLoadingMore] = useState(false);
  const [bankQuestions, setBankQuestions] = useState<BankQuestionItem[]>([]);
  const [bankNextCursor, setBankNextCursor] = useState<number | null>(null);
  const [bankHasMore, setBankHasMore] = useState(false);
  const [selectedBankIds, setSelectedBankIds] = useState<number[]>([]);
  const [similarByRepId, setSimilarByRepId] = useState<Record<number, BankQuestionItem[]>>({});
  const [expandedSimilarIds, setExpandedSimilarIds] = useState<Record<number, boolean>>({});
  const [loadingSimilarIds, setLoadingSimilarIds] = useState<Record<number, boolean>>({});
  const loadingMoreRef = useRef(false);

  const [manualQuestions, setManualQuestions] = useState<ManualQuestionDraft[]>([]);
  const [editingManualIdx, setEditingManualIdx] = useState<number | null>(null);
  const [draftContent, setDraftContent] = useState('');
  const [draftDifficulty, setDraftDifficulty] = useState(2);
  const [draftOptions, setDraftOptions] = useState<string[]>(EMPTY_OPTIONS);
  const [draftCorrectIdx, setDraftCorrectIdx] = useState(0);
  const [draftExplanation, setDraftExplanation] = useState('');
  const [draftImage, setDraftImage] = useState<UploadedPracticeImageResponse | null>(null);
  const [uploadingImageKey, setUploadingImageKey] = useState<string | null>(null);
  const [draftSimilarQuestions, setDraftSimilarQuestions] = useState<SimilarDraftItem[]>([]);
  const mainImageInputRef = useRef<HTMLInputElement>(null);

  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!show) return;
    setBankKeyword('');
    setDebouncedKeyword('');
    setExpandedSimilarIds({});
    setSimilarByRepId({});
    setEditingManualIdx(null);
    setDraftContent('');
    setDraftOptions([...EMPTY_OPTIONS]);
    setDraftCorrectIdx(0);
    setDraftExplanation('');
    setDraftImage(null);
    setDraftSimilarQuestions([]);
    setUploadingImageKey(null);
    setTagQuery('');

    if (editingExamId != null) {
      setEditLoading(true);
      getParentPracticeForEdit(editingExamId)
        .then(data => {
          setTitle(data.title);
          setDurationMinutes(data.durationMinutes ?? 20);
          setFocusType(data.focusType);
          setSelectedTags(data.tags);
          setSelectedBankIds(data.bankQuestions.map(q => q.id));
          setManualQuestions(data.manualQuestions.map(fromEditManualView));
          setActiveTab(data.bankQuestions.length === 0 && data.manualQuestions.length > 0 ? 'MANUAL' : 'BANK');
        })
        .catch(err => {
          toast.error(roadmapErrorMessage(err));
          onClose();
        })
        .finally(() => setEditLoading(false));
      return;
    }

    const mapped: ParentPracticeTag[] = initialTags.map(t => ({
      nodeId: t.nodeId,
      title: t.nodeTitle,
      gradeLevel: t.gradeLevel,
      semester: t.semester,
    }));
    setSelectedTags(mapped);
    setFocusType(initialFocusType);
    setDifficultyFilter(initialFocusType === 'STRENGTH' ? 'HARD' : 'ALL');
    const defaultTitle =
      mapped.length === 1
        ? `Luyện tập: ${mapped[0].title}`
        : mapped.length > 1
          ? `Luyện tập ${initialFocusType === 'STRENGTH' ? 'nâng cao' : 'củng cố'} ${subjectName} (${mapped.length} chủ đề)`
          : `Bài luyện tập ${subjectName} cho ${studentName}`;
    setTitle(defaultTitle.slice(0, 250));
    setSelectedBankIds([]);
    setManualQuestions([]);
    setActiveTab('BANK');
  }, [show, editingExamId, initialTags, initialFocusType, subjectName, studentName, onClose]);

  useEffect(() => {
    if (!show) return;
    const controller = new AbortController();
    getParentPracticeTags(subjectId, controller.signal)
      .then(setAllSubjectTags)
      .catch(() => setAllSubjectTags([]));
    return () => controller.abort();
  }, [show, subjectId]);

  const selectedNodeIds = useMemo(() => selectedTags.map(t => t.nodeId), [selectedTags]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedKeyword(bankKeyword.trim());
    }, 300);
    return () => window.clearTimeout(timer);
  }, [bankKeyword]);

  useEffect(() => {
    if (!show) return;
    const controller = new AbortController();
    loadingMoreRef.current = false;
    setBankLoading(true);
    setBankLoadingMore(false);
    setBankQuestions([]);
    setBankNextCursor(null);
    setBankHasMore(false);
    setSimilarByRepId({});
    setExpandedSimilarIds({});
    setLoadingSimilarIds({});

    searchParentQuestionBank(subjectId, selectedNodeIds, difficultyFilter, debouncedKeyword, null, 20, controller.signal)
      .then(page => {
        setBankQuestions(page.items ?? []);
        setBankNextCursor(page.nextCursor ?? null);
        setBankHasMore(Boolean(page.hasMore));
      })
      .catch(() => {
        if (!controller.signal.aborted) {
          setBankQuestions([]);
          setBankNextCursor(null);
          setBankHasMore(false);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) setBankLoading(false);
      });
    return () => controller.abort();
  }, [show, subjectId, selectedNodeIds, difficultyFilter, debouncedKeyword]);

  const handleLoadMoreBankQuestions = useCallback(async () => {
    if (loadingMoreRef.current || !bankHasMore || bankLoading || bankNextCursor == null) return;
    loadingMoreRef.current = true;
    setBankLoadingMore(true);
    try {
      const page = await searchParentQuestionBank(subjectId, selectedNodeIds, difficultyFilter, debouncedKeyword, bankNextCursor, 20);
      setBankQuestions(prev => {
        const existingIds = new Set(prev.map(q => q.id));
        const existingFps = new Set(prev.map(getQuestionFingerprint));
        const appended = (page.items ?? []).filter(q => {
          if (existingIds.has(q.id)) return false;
          const fp = getQuestionFingerprint(q);
          if (existingFps.has(fp)) return false;
          existingFps.add(fp);
          return true;
        });
        return [...prev, ...appended];
      });
      setBankNextCursor(page.nextCursor ?? null);
      setBankHasMore(Boolean(page.hasMore));
    } catch {
      // Giữ nguyên danh sách hiện tại nếu tải thêm gặp lỗi tạm thời
    } finally {
      loadingMoreRef.current = false;
      setBankLoadingMore(false);
    }
  }, [bankHasMore, bankLoading, bankNextCursor, subjectId, selectedNodeIds, difficultyFilter, debouncedKeyword]);

  const handleBankListScroll = useCallback(
    (e: React.UIEvent<HTMLDivElement>) => {
      const el = e.currentTarget;
      if (el.scrollHeight - el.scrollTop - el.clientHeight < 60) {
        void handleLoadMoreBankQuestions();
      }
    },
    [handleLoadMoreBankQuestions],
  );

  const toggleTag = (tag: ParentPracticeTag, sourceFocus?: PracticeFocusType) => {
    setSelectedTags(prev => {
      const exists = prev.some(t => t.nodeId === tag.nodeId);
      const next = exists ? prev.filter(t => t.nodeId !== tag.nodeId) : [...prev, tag];
      if (!exists && sourceFocus && prev.length > 0 && focusType !== sourceFocus) {
        setFocusType('MIXED');
      } else if (!exists && sourceFocus && prev.length === 0) {
        setFocusType(sourceFocus);
      }
      return next;
    });
  };

  const searchedTags = useMemo(() => {
    const q = tagQuery.trim().toLowerCase();
    if (!q) return [];
    const selectedSet = new Set(selectedNodeIds);
    return allSubjectTags.filter(t => !selectedSet.has(t.nodeId) && t.title.toLowerCase().includes(q)).slice(0, 8);
  }, [allSubjectTags, tagQuery, selectedNodeIds]);

  const toggleBankQuestion = (id: number) => {
    setSelectedBankIds(prev => (prev.includes(id) ? prev.filter(x => x !== id) : [...prev, id]));
  };

  const handleToggleSimilar = async (repQuestion: BankQuestionItem, e: React.MouseEvent) => {
    e.preventDefault();
    e.stopPropagation();
    const repId = repQuestion.id;
    const nextExpanded = !expandedSimilarIds[repId];
    setExpandedSimilarIds(prev => ({ ...prev, [repId]: nextExpanded }));
    if (!nextExpanded || similarByRepId[repId] != null || loadingSimilarIds[repId]) return;

    setLoadingSimilarIds(prev => ({ ...prev, [repId]: true }));
    try {
      const targetIds = repQuestion.groupQuestionIds?.length ? repQuestion.groupQuestionIds : [repId];
      const similars = await getSimilarBankQuestions(targetIds);
      setSimilarByRepId(prev => ({ ...prev, [repId]: similars }));
    } catch (err) {
      toast.error(roadmapErrorMessage(err));
      setExpandedSimilarIds(prev => ({ ...prev, [repId]: false }));
    } finally {
      setLoadingSimilarIds(prev => ({ ...prev, [repId]: false }));
    }
  };

  const handleCloudImageSelect = async (
    file: File | undefined,
    uploadKey: string,
    onSuccess: (img: UploadedPracticeImageResponse) => void,
  ) => {
    if (!file) return;
    if (!file.type.startsWith('image/')) {
      toast.warning('Vui lòng chỉ chọn tệp hình ảnh (PNG, JPG, WEBP).');
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      toast.warning('Ảnh câu hỏi không được vượt quá 5 MB.');
      return;
    }
    setUploadingImageKey(uploadKey);
    try {
      const uploaded = await uploadParentPracticeImage(file);
      onSuccess(uploaded);
      toast.success('Đã tải ảnh lên cloud thành công.');
    } catch (err) {
      toast.error(roadmapErrorMessage(err));
    } finally {
      setUploadingImageKey(null);
    }
  };

  const resetManualDraftForm = () => {
    setEditingManualIdx(null);
    setDraftContent('');
    setDraftDifficulty(2);
    setDraftOptions([...EMPTY_OPTIONS]);
    setDraftCorrectIdx(0);
    setDraftExplanation('');
    setDraftImage(null);
    setDraftSimilarQuestions([]);
  };

  const handleEditAddedManualQuestion = (idx: number) => {
    const target = manualQuestions[idx];
    if (!target) return;
    setEditingManualIdx(idx);
    setDraftContent(target.text);
    setDraftDifficulty(target.difficulty);
    setDraftOptions([...target.options]);
    setDraftCorrectIdx(target.correctIdx);
    setDraftExplanation(target.explanation);
    setDraftImage(target.image);
    setDraftSimilarQuestions(target.similarQuestions.map(sq => ({ ...sq, options: [...sq.options] })));
  };

  const handleAddManualQuestion = () => {
    if (!draftContent.trim() && !draftImage) {
      toast.warning('Vui lòng nhập nội dung câu hỏi hoặc tải ảnh minh họa.');
      return;
    }
    const cleanOpts = draftOptions.map(o => o.trim());
    if (cleanOpts.some(o => !o)) {
      toast.warning('Vui lòng nhập đầy đủ 4 đáp án lựa chọn.');
      return;
    }

    const validSimilars: SimilarDraftItem[] = [];
    for (let i = 0; i < draftSimilarQuestions.length; i++) {
      const sq = draftSimilarQuestions[i];
      if (!sq.content.trim() && !sq.image) {
        toast.warning(`Câu hỏi tương tự #${i + 1} chưa có nội dung hoặc ảnh.`);
        return;
      }
      const simOpts = sq.options.map(o => o.trim());
      if (simOpts.some(o => !o)) {
        toast.warning(`Vui lòng nhập đầy đủ 4 đáp án cho câu hỏi tương tự #${i + 1}.`);
        return;
      }
      validSimilars.push({ ...sq, options: simOpts });
    }

    const nextDraft: ManualQuestionDraft = {
      text: draftContent.trim(),
      image: draftImage,
      difficulty: draftDifficulty,
      options: cleanOpts,
      correctIdx: draftCorrectIdx,
      explanation: draftExplanation.trim(),
      similarQuestions: validSimilars,
    };

    if (editingManualIdx != null) {
      setManualQuestions(prev => prev.map((item, idx) => (idx === editingManualIdx ? nextDraft : item)));
      toast.success(`Đã cập nhật Câu ${editingManualIdx + 1}.`);
    } else {
      setManualQuestions(prev => [...prev, nextDraft]);
    }
    resetManualDraftForm();
  };

  const totalSelectedCount = selectedBankIds.length + manualQuestions.length;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim()) {
      toast.warning('Vui lòng nhập tên bài luyện tập.');
      return;
    }
    if (selectedNodeIds.length === 0) {
      toast.warning('Vui lòng chọn ít nhất 1 đơn vị kiến thức gắn với bài tập.');
      return;
    }
    if (totalSelectedCount === 0) {
      toast.warning('Vui lòng chọn câu hỏi từ ngân hàng hoặc thêm ít nhất 1 câu hỏi thủ công.');
      return;
    }
    setSubmitting(true);
    try {
      const payload = {
        studentId,
        subjectId,
        title: title.trim(),
        focusType,
        durationMinutes,
        knowledgeNodeIds: selectedNodeIds,
        bankQuestionIds: selectedBankIds,
        manualQuestions: manualQuestions.map(toManualQuestionInput),
      };
      if (isEditingExam && editingExamId != null) {
        const updated = await updateParentPractice(editingExamId, payload);
        toast.success(`Đã cập nhật bài "${updated.title}"!`);
        onUpdated?.(updated);
      } else {
        const created = await createParentPractice(payload);
        toast.success(`Đã giao bài "${created.title}" cho ${studentName}!`);
        onCreated(created);
      }
      onClose();
    } catch (err) {
      toast.error(roadmapErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      show={show}
      onHide={onClose}
      dialogClassName="!max-w-[980px] w-full"
      centered
      backdrop="static"
      className="parent-practice-modal"
    >
      <form onSubmit={e => void handleSubmit(e)}>
        <Modal.Header closeButton>
          <Modal.Title>
            {isEditingExam ? `✏️ Chỉnh sửa bài tập đã giao cho ${studentName}` : `📝 Giao bài tập trắc nghiệm cho ${studentName}`}
          </Modal.Title>
        </Modal.Header>

        <Modal.Body className="pp-modal-body">
          {editLoading && <p className="pp-empty-box">Đang tải dữ liệu bài tập cần chỉnh sửa…</p>}
          <div className="pp-form-row">
            <label className="pp-field is-grow">
              <span>Tên bài luyện tập</span>
              <input
                type="text"
                value={title}
                maxLength={255}
                required
                placeholder="Nhập tiêu đề bài tập..."
                onChange={e => setTitle(e.target.value)}
              />
            </label>
            <label className="pp-field is-duration">
              <span>Thời lượng (phút)</span>
              <input
                type="number"
                min={5}
                max={180}
                value={durationMinutes}
                onChange={e => setDurationMinutes(Math.max(5, Number(e.target.value) || 20))}
              />
            </label>
          </div>

          <div className={`pp-tag-box ${selectedTags.length === 0 ? 'is-required-empty' : ''}`}>
            <div className="pp-tag-box-header">
              <strong>
                🏷 Đơn vị kiến thức gắn với bài tập ({selectedTags.length}) <span className="pp-required-badge">* Bắt buộc</span>
              </strong>
              <small>Kết quả làm bài của con sẽ tự động cập nhật % thành thạo vào các tag này</small>
            </div>

            {selectedTags.length > 0 ? (
              <div className="pp-selected-tags">
                {selectedTags.map(tag => (
                  <span key={tag.nodeId} className="pp-tag-chip is-selected">
                    {tag.gradeLevel != null ? `Lớp ${tag.gradeLevel} · ` : ''}
                    {tag.title}
                    <button type="button" aria-label="Bỏ chọn" onClick={() => toggleTag(tag)}>
                      ×
                    </button>
                  </span>
                ))}
              </div>
            ) : (
              <p className="pp-hint-text is-error">
                Vui lòng chọn ít nhất 1 đơn vị kiến thức từ gợi ý Điểm mạnh / Điểm yếu hoặc tìm kiếm bên dưới.
              </p>
            )}

            {(weaknessPresets.length > 0 || strengthPresets.length > 0) && (
              <div className="pp-preset-groups">
                {weaknessPresets.length > 0 && (
                  <div className="pp-preset-row">
                    <span className="preset-label is-weak">⚠ Điểm yếu cần củng cố:</span>
                    {weaknessPresets.map(wt => {
                      const active = selectedNodeIds.includes(wt.nodeId);
                      return (
                        <button
                          key={wt.nodeId}
                          type="button"
                          className={`pp-preset-btn is-weak ${active ? 'is-active' : ''}`}
                          onClick={() =>
                            toggleTag(
                              { nodeId: wt.nodeId, title: wt.nodeTitle, gradeLevel: wt.gradeLevel, semester: wt.semester },
                              'WEAKNESS',
                            )
                          }
                        >
                          {active ? '✓ ' : '+ '}
                          {wt.nodeTitle}
                        </button>
                      );
                    })}
                  </div>
                )}

                {strengthPresets.length > 0 && (
                  <div className="pp-preset-row">
                    <span className="preset-label is-strong">✓ Điểm mạnh nâng cao:</span>
                    {strengthPresets.map(st => {
                      const active = selectedNodeIds.includes(st.nodeId);
                      return (
                        <button
                          key={st.nodeId}
                          type="button"
                          className={`pp-preset-btn is-strong ${active ? 'is-active' : ''}`}
                          onClick={() =>
                            toggleTag(
                              { nodeId: st.nodeId, title: st.nodeTitle, gradeLevel: st.gradeLevel, semester: st.semester },
                              'STRENGTH',
                            )
                          }
                        >
                          {active ? '✓ ' : '+ '}
                          {st.nodeTitle}
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>
            )}

            <div className="pp-tag-search">
              <input
                type="text"
                value={tagQuery}
                placeholder={`Tìm thêm chủ đề kiến thức môn ${subjectName}...`}
                onChange={e => setTagQuery(e.target.value)}
              />
              {searchedTags.length > 0 && (
                <div className="pp-tag-dropdown">
                  {searchedTags.map(t => (
                    <button
                      key={t.nodeId}
                      type="button"
                      onClick={() => {
                        toggleTag(t);
                        setTagQuery('');
                      }}
                    >
                      + {t.gradeLevel != null ? `Lớp ${t.gradeLevel} - HK${t.semester ?? 1}: ` : ''}
                      {t.title}
                    </button>
                  ))}
                </div>
              )}
            </div>
          </div>

          <div className="pp-source-tabs">
            <button type="button" className={`pp-tab-btn ${activeTab === 'BANK' ? 'is-active' : ''}`} onClick={() => setActiveTab('BANK')}>
              📚 Ngân hàng câu hỏi ({selectedBankIds.length} đã chọn)
            </button>
            <button
              type="button"
              className={`pp-tab-btn ${activeTab === 'MANUAL' ? 'is-active' : ''}`}
              onClick={() => setActiveTab('MANUAL')}
            >
              ✍️ Tạo câu hỏi thủ công ({manualQuestions.length} đã tạo)
            </button>
          </div>

          {activeTab === 'BANK' ? (
            <div className="pp-bank-pane">
              <div className="pp-bank-toolbar">
                <div className="pp-diff-pills">
                  {(['ALL', 'EASY', 'MEDIUM', 'HARD'] as const).map(tier => (
                    <button
                      key={tier}
                      type="button"
                      className={`diff-pill ${difficultyFilter === tier ? 'is-active' : ''}`}
                      onClick={() => setDifficultyFilter(tier)}
                    >
                      {tier === 'ALL' ? 'Tất cả độ khó' : TIER_LABELS[tier]}
                    </button>
                  ))}
                </div>

                <input
                  type="search"
                  className="pp-bank-search"
                  value={bankKeyword}
                  placeholder="Tìm theo nội dung câu hỏi..."
                  onChange={e => setBankKeyword(e.target.value)}
                />

                {bankQuestions.length > 0 && (
                  <button
                    type="button"
                    className="pp-link-btn"
                    onClick={() => {
                      const allIds = bankQuestions.map(q => q.id);
                      const allChosen = allIds.every(id => selectedBankIds.includes(id));
                      setSelectedBankIds(prev =>
                        allChosen ? prev.filter(id => !allIds.includes(id)) : Array.from(new Set([...prev, ...allIds])),
                      );
                    }}
                  >
                    {bankQuestions.every(q => selectedBankIds.includes(q.id)) ? 'Bỏ chọn tất cả' : 'Chọn tất cả đã tải'}
                  </button>
                )}
              </div>

              {bankLoading ? (
                <p className="pp-empty-box">Đang tìm câu hỏi phù hợp với kiến thức đã chọn…</p>
              ) : bankQuestions.length === 0 ? (
                <p className="pp-empty-box">
                  Chưa có câu hỏi ngân hàng khớp bộ lọc hiện tại. Bạn có thể đổi mức độ khó hoặc chuyển sang tab{' '}
                  <strong>Tạo câu hỏi thủ công</strong>.
                </p>
              ) : (
                <div className="pp-question-list" onScroll={handleBankListScroll}>
                  {bankQuestions.map(q => {
                    const checked = selectedBankIds.includes(q.id);
                    const similarCount = q.similarCount ?? 0;
                    const isExpanded = Boolean(expandedSimilarIds[q.id]);
                    const isLoadingSimilar = Boolean(loadingSimilarIds[q.id]);
                    const similarItems = similarByRepId[q.id] ?? [];
                    return (
                      <div key={q.id} className="pp-q-group">
                        <label className={`pp-q-card ${checked ? 'is-checked' : ''}`}>
                          <input type="checkbox" checked={checked} onChange={() => toggleBankQuestion(q.id)} />
                          <div className="pp-q-body">
                            <div className="pp-q-meta">
                              <span className={`tier-badge is-${q.difficultyTier.toLowerCase()}`}>
                                {TIER_LABELS[q.difficultyTier] ?? q.difficultyTier}
                              </span>
                              {q.tags.map(t => (
                                <span key={t.nodeId} className="q-tag-label">
                                  {t.title}
                                </span>
                              ))}
                              {similarCount > 0 && (
                                <button
                                  type="button"
                                  className={`pp-similar-toggle ${isExpanded ? 'is-open' : ''}`}
                                  onClick={e => void handleToggleSimilar(q, e)}
                                >
                                  {isExpanded ? 'Ẩn câu tương tự' : `Xem câu tương tự (${similarCount})`}
                                </button>
                              )}
                            </div>
                            <div className="pp-q-content">
                              <MathText>{q.content}</MathText>
                            </div>
                            <div className="pp-q-opts">
                              {q.options.map((opt, idx) => (
                                <span key={opt.id} className={opt.isCorrect ? 'is-correct' : ''}>
                                  {String.fromCharCode(65 + idx)}. <MathText>{opt.content}</MathText>
                                </span>
                              ))}
                            </div>
                          </div>
                        </label>

                        {isExpanded && (
                          <div className="pp-similar-drawer">
                            {isLoadingSimilar ? (
                              <span className="pp-load-more-status">Đang tải câu hỏi tương tự…</span>
                            ) : similarItems.length === 0 ? (
                              <span className="pp-load-more-status">Không có câu hỏi tương tự phù hợp.</span>
                            ) : (
                              similarItems.map(sq => {
                                const sqChecked = selectedBankIds.includes(sq.id);
                                return (
                                  <label key={sq.id} className={`pp-q-card pp-similar-card ${sqChecked ? 'is-checked' : ''}`}>
                                    <input type="checkbox" checked={sqChecked} onChange={() => toggleBankQuestion(sq.id)} />
                                    <div className="pp-q-body">
                                      <div className="pp-q-meta">
                                        <span className="q-tag-label">Câu tương tự</span>
                                        <span className={`tier-badge is-${sq.difficultyTier.toLowerCase()}`}>
                                          {TIER_LABELS[sq.difficultyTier] ?? sq.difficultyTier}
                                        </span>
                                      </div>
                                      <div className="pp-q-content">
                                        <MathText>{sq.content}</MathText>
                                      </div>
                                      <div className="pp-q-opts">
                                        {sq.options.map((opt, idx) => (
                                          <span key={opt.id} className={opt.isCorrect ? 'is-correct' : ''}>
                                            {String.fromCharCode(65 + idx)}. <MathText>{opt.content}</MathText>
                                          </span>
                                        ))}
                                      </div>
                                    </div>
                                  </label>
                                );
                              })
                            )}
                          </div>
                        )}
                      </div>
                    );
                  })}

                  <div className="pp-load-more-row">
                    {bankLoadingMore ? (
                      <span className="pp-load-more-status">Đang tải thêm câu hỏi…</span>
                    ) : bankHasMore ? (
                      <button type="button" className="pp-link-btn" onClick={() => void handleLoadMoreBankQuestions()}>
                        Tải thêm câu hỏi
                      </button>
                    ) : (
                      <span className="pp-load-more-status">Đã hiển thị toàn bộ {bankQuestions.length} câu hỏi phù hợp</span>
                    )}
                  </div>
                </div>
              )}
            </div>
          ) : (
            <div className="pp-manual-pane">
              <div className="pp-manual-builder">
                <div className="pp-form-row">
                  <label className="pp-field is-grow">
                    <span>Nội dung câu hỏi</span>
                    <textarea
                      rows={2}
                      value={draftContent}
                      placeholder="Nhập câu hỏi trắc nghiệm..."
                      onChange={e => setDraftContent(e.target.value)}
                    />
                  </label>
                  <label className="pp-field is-duration">
                    <span>Độ khó</span>
                    <select value={draftDifficulty} onChange={e => setDraftDifficulty(Number(e.target.value))}>
                      <option value={2}>Dễ</option>
                      <option value={3}>Trung bình</option>
                      <option value={4}>Khó </option>
                    </select>
                  </label>
                </div>

                <div className="pp-image-upload-row">
                  <input
                    ref={mainImageInputRef}
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    style={{ display: 'none' }}
                    onChange={e => {
                      const file = e.target.files?.[0];
                      e.target.value = '';
                      void handleCloudImageSelect(file, 'MAIN', img => setDraftImage(img));
                    }}
                  />
                  <button
                    type="button"
                    className="roadmap-btn is-outline is-sm"
                    disabled={uploadingImageKey === 'MAIN'}
                    onClick={() => mainImageInputRef.current?.click()}
                  >
                    {uploadingImageKey === 'MAIN' ? 'Đang tải ảnh lên cloud…' : draftImage ? '🖼️ Đổi ảnh minh họa' : '🖼️ Tải ảnh lên'}
                  </button>
                  <small className="pp-upload-hint">Hỗ trợ PNG, JPG, WEBP ≤ 5MB (lưu trực tiếp lên Cloud)</small>
                </div>

                {draftImage && (
                  <div className="pp-image-preview-box">
                    <img src={draftImage.previewUrl} alt={draftImage.fileName} />
                    <div className="pp-image-preview-meta">
                      <span>{draftImage.fileName}</span>
                      <button type="button" className="pp-remove-btn" onClick={() => setDraftImage(null)}>
                        Xóa ảnh
                      </button>
                    </div>
                  </div>
                )}

                <div className="pp-options-grid">
                  {draftOptions.map((optVal, idx) => (
                    <div key={idx} className={`pp-opt-input ${draftCorrectIdx === idx ? 'is-correct' : ''}`}>
                      <input
                        type="radio"
                        name="manualCorrectOption"
                        checked={draftCorrectIdx === idx}
                        onChange={() => setDraftCorrectIdx(idx)}
                        title="Đánh dấu là đáp án đúng"
                      />
                      <span className="opt-letter">{String.fromCharCode(65 + idx)}.</span>
                      <input
                        type="text"
                        value={optVal}
                        placeholder={`Nhập đáp án ${String.fromCharCode(65 + idx)}`}
                        onChange={e => {
                          const next = [...draftOptions];
                          next[idx] = e.target.value;
                          setDraftOptions(next);
                        }}
                      />
                    </div>
                  ))}
                </div>

                <label className="pp-field">
                  <span>Giải thích đáp án (tùy chọn)</span>
                  <input
                    type="text"
                    value={draftExplanation}
                    placeholder="Gợi ý hoặc lời giải ngắn gọn khi con nộp bài..."
                    onChange={e => setDraftExplanation(e.target.value)}
                  />
                </label>

                <div className="pp-manual-similar-box">
                  <div className="pp-manual-similar-head">
                    <strong>🔄 Câu hỏi tương tự ({draftSimilarQuestions.length})</strong>
                    <button
                      type="button"
                      className="roadmap-btn is-ai-outline is-sm"
                      onClick={() => setDraftSimilarQuestions(prev => [...prev, createEmptySimilarDraft(draftDifficulty)])}
                    >
                      + Thêm câu hỏi tương tự
                    </button>
                  </div>

                  {draftSimilarQuestions.length === 0 ? (
                    <small className="pp-upload-hint">Tùy chọn: Thêm biến thể tương tự để hệ thống gợi ý khi học sinh luyện tập lại.</small>
                  ) : (
                    <div className="pp-manual-similar-list">
                      {draftSimilarQuestions.map((sq, sIdx) => (
                        <div key={sIdx} className="pp-similar-draft-card">
                          <div className="pp-similar-draft-head">
                            <span>Câu hỏi tương tự #{sIdx + 1}</span>
                            <button
                              type="button"
                              className="pp-remove-btn"
                              onClick={() => setDraftSimilarQuestions(prev => prev.filter((_, i) => i !== sIdx))}
                            >
                              Xóa
                            </button>
                          </div>

                          <textarea
                            rows={2}
                            value={sq.content}
                            placeholder="Nhập nội dung câu hỏi tương tự..."
                            onChange={e =>
                              setDraftSimilarQuestions(prev =>
                                prev.map((item, i) => (i === sIdx ? { ...item, content: e.target.value } : item)),
                              )
                            }
                          />

                          <div className="pp-image-upload-row">
                            <label className="roadmap-btn is-outline is-sm" style={{ cursor: 'pointer', margin: 0 }}>
                              {uploadingImageKey === `SIM-${sIdx}` ? 'Đang tải ảnh…' : sq.image ? '🖼️ Đổi ảnh minh họa' : '🖼️ Tải ảnh lên'}
                              <input
                                type="file"
                                accept="image/png,image/jpeg,image/webp"
                                style={{ display: 'none' }}
                                disabled={uploadingImageKey === `SIM-${sIdx}`}
                                onChange={e => {
                                  const file = e.target.files?.[0];
                                  e.target.value = '';
                                  void handleCloudImageSelect(file, `SIM-${sIdx}`, img =>
                                    setDraftSimilarQuestions(prev => prev.map((item, i) => (i === sIdx ? { ...item, image: img } : item))),
                                  );
                                }}
                              />
                            </label>
                          </div>

                          {sq.image && (
                            <div className="pp-image-preview-box">
                              <img src={sq.image.previewUrl} alt={sq.image.fileName} />
                              <div className="pp-image-preview-meta">
                                <span>{sq.image.fileName}</span>
                                <button
                                  type="button"
                                  className="pp-remove-btn"
                                  onClick={() =>
                                    setDraftSimilarQuestions(prev => prev.map((item, i) => (i === sIdx ? { ...item, image: null } : item)))
                                  }
                                >
                                  Xóa ảnh
                                </button>
                              </div>
                            </div>
                          )}

                          <div className="pp-options-grid">
                            {sq.options.map((optVal, oIdx) => (
                              <div key={oIdx} className={`pp-opt-input ${sq.correctIdx === oIdx ? 'is-correct' : ''}`}>
                                <input
                                  type="radio"
                                  name={`similarCorrect-${sIdx}`}
                                  checked={sq.correctIdx === oIdx}
                                  onChange={() =>
                                    setDraftSimilarQuestions(prev =>
                                      prev.map((item, i) => (i === sIdx ? { ...item, correctIdx: oIdx } : item)),
                                    )
                                  }
                                  title="Đánh dấu là đáp án đúng"
                                />
                                <span className="opt-letter">{String.fromCharCode(65 + oIdx)}.</span>
                                <input
                                  type="text"
                                  value={optVal}
                                  placeholder={`Đáp án ${String.fromCharCode(65 + oIdx)}`}
                                  onChange={e =>
                                    setDraftSimilarQuestions(prev =>
                                      prev.map((item, i) => {
                                        if (i !== sIdx) return item;
                                        const nextOpts = [...item.options];
                                        nextOpts[oIdx] = e.target.value;
                                        return { ...item, options: nextOpts };
                                      }),
                                    )
                                  }
                                />
                              </div>
                            ))}
                          </div>

                          <input
                            type="text"
                            value={sq.explanation}
                            placeholder="Giải thích câu tương tự (tùy chọn)..."
                            onChange={e =>
                              setDraftSimilarQuestions(prev =>
                                prev.map((item, i) => (i === sIdx ? { ...item, explanation: e.target.value } : item)),
                              )
                            }
                          />
                        </div>
                      ))}
                    </div>
                  )}
                </div>

                <div className="pp-manual-submit-row">
                  <button type="button" className="roadmap-btn is-outline is-sm" onClick={handleAddManualQuestion}>
                    {editingManualIdx != null ? '💾 Lưu câu hỏi đang sửa' : '➕ Thêm câu hỏi này vào đề'}
                  </button>
                  {editingManualIdx != null && (
                    <button type="button" className="roadmap-btn is-sm" onClick={resetManualDraftForm}>
                      Hủy sửa
                    </button>
                  )}
                </div>
              </div>

              {manualQuestions.length > 0 && (
                <div className="pp-manual-added">
                  <strong>Câu hỏi tự tạo đã thêm ({manualQuestions.length})</strong>
                  {manualQuestions.map((mq, idx) => (
                    <div key={idx} className={`pp-added-row ${editingManualIdx === idx ? 'is-editing' : ''}`}>
                      <div>
                        <span>
                          Câu {idx + 1}: <MathText>{combineContentAndImageUrl(mq.text, mq.image, true)}</MathText>
                        </span>
                        <small>
                          Đáp án đúng:{' '}
                          {mq.options
                            .map((o, i) => (i === mq.correctIdx ? `${String.fromCharCode(65 + i)}. ${o}` : null))
                            .filter(Boolean)
                            .map((txt, i) => (
                              <React.Fragment key={i}>
                                {i > 0 && ', '}
                                <MathText>{txt}</MathText>
                              </React.Fragment>
                            ))}
                          {mq.similarQuestions.length > 0 ? ` · +${mq.similarQuestions.length} câu tương tự` : ''}
                        </small>
                      </div>
                      <div className="pp-added-actions">
                        <button type="button" className="pp-edit-btn" onClick={() => handleEditAddedManualQuestion(idx)}>
                          Sửa
                        </button>
                        <button
                          type="button"
                          className="pp-remove-btn"
                          onClick={() => {
                            if (editingManualIdx === idx) resetManualDraftForm();
                            setManualQuestions(prev => prev.filter((_, i) => i !== idx));
                          }}
                        >
                          Xóa
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}
        </Modal.Body>

        <Modal.Footer className="pp-modal-footer">
          <span className="pp-summary-count">
            Tổng số câu hỏi trong đề: <strong>{totalSelectedCount} câu</strong>
          </span>
          <div className="pp-footer-btns">
            <button type="button" className="roadmap-btn is-outline" onClick={onClose} disabled={submitting}>
              Hủy
            </button>
            <button
              type="submit"
              className="roadmap-btn is-primary"
              disabled={submitting || editLoading || selectedTags.length === 0 || totalSelectedCount === 0}
            >
              {submitting ? 'Đang lưu…' : isEditingExam ? 'Lưu thay đổi bài tập' : `Giao bài cho ${studentName}`}
            </button>
          </div>
        </Modal.Footer>
      </form>
    </Modal>
  );
};

export default ParentAssignModal;
