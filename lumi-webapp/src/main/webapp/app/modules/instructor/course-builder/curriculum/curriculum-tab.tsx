import React, { useEffect, useImperativeHandle, useRef, useState } from 'react';
import { useStore } from 'react-redux';
import type { IRootState } from 'app/config/store';
import { Row, Col, Card, Button, Form, Modal } from 'react-bootstrap';
import { FontAwesomeIcon } from '@fortawesome/react-fontawesome';
import {
  faGripVertical,
  faPlus,
  faChevronRight,
  faChevronDown,
  faArrowLeft,
  faArrowRight,
  faPen,
  faTrash,
  faRightLeft,
  faListCheck,
  faWandMagicSparkles,
  faBookOpen,
  faCheck,
  faXmark,
} from '@fortawesome/free-solid-svg-icons';

import LessonEditor, { ILessonData } from './lesson/lesson-editor';
import ChapterExamEditor from './chapter-exam-editor';
import { useAppDispatch, useAppSelector } from 'app/config/store';
import type { IKnowledgeLinkRef } from 'app/shared/model/chapter.model';
import { toast } from 'react-toastify';
import { builderErrorText } from '../course-builder-error';
import { isBuilderReadOnly } from '../course-lifecycle';
import { chapterDuration, formatDuration, lessonSeconds } from './lesson/video-duration';
import {
  createChapter,
  updateChapter,
  deleteChapter,
  reorderCurriculum,
  createLesson,
  updateLesson,
  deleteLesson,
  getCourseBuilder,
  moveLesson,
  createChapterExam,
  getChapterExams,
  deleteExam,
  initFromCurriculum,
  getCourseSgkOptions,
  IExamSummaryDTO,
} from '../course-builder.reducer';

interface CurriculumTabProps {
  onBack: () => void;
  onNext: () => void;
  navigationRef?: React.Ref<CurriculumNavigation>;
  isSystemCourse?: boolean;
}

export interface CurriculumNavigation {
  requestLeave: (action: () => void) => void;
}

interface IChapterItem {
  id: number;
  title: string;
  totalLessons: number;
  durationText: string;
  knowledgeNodes: IKnowledgeLinkRef[];
  lessons: ILessonData[];
}

const resolveKnowledgeLinks = (
  links?: IKnowledgeLinkRef[] | null,
  fallbackId?: number | null,
  fallbackTitle?: string | null,
): IKnowledgeLinkRef[] => {
  if (links && links.length > 0) return links;
  if (fallbackId != null && fallbackId > 0) {
    return [{ id: fallbackId, title: fallbackTitle || `Kiến thức #${fallbackId}` }];
  }
  return [];
};

const areIdListsEqual = (a: number[], b: number[]) => a.length === b.length && a.every((v, idx) => v === b[idx]);

// Tự động sinh tên không trùng lặp (ví dụ: 'Chương mới' -> 'Chương mới (1)' -> 'Chương mới (2)')
const generateUniqueTitle = (baseTitle: string, existingTitles: string[]): string => {
  const trimmedBase = baseTitle.trim();
  const normalizedExisting = new Set(existingTitles.map(t => t.trim().toLowerCase()));

  if (!normalizedExisting.has(trimmedBase.toLowerCase())) {
    return trimmedBase;
  }

  const match = trimmedBase.match(/^(.*?)\s*\((\d+)\)$/);
  const root = match ? match[1].trim() : trimmedBase;
  let index = match ? parseInt(match[2], 10) + 1 : 1;

  while (true) {
    const suffix = ` (${index})`;
    const candidate = `${root.slice(0, 255 - suffix.length).trimEnd()}${suffix}`;
    if (!normalizedExisting.has(candidate.toLowerCase())) {
      return candidate;
    }
    index++;
  }
};

// Xác định bài đang chọn và trạng thái bản nháp của editor.
const getLessonEditorState = (chapter: IChapterItem | undefined, activeLessonId: number | null, draft: ILessonData | null) => {
  const currentLesson = chapter?.lessons.find(lesson => lesson.id === activeLessonId) ?? chapter?.lessons[0];
  const currentLessonIndex = chapter ? chapter.lessons.findIndex(lesson => lesson.id === currentLesson?.id) + 1 : 0;
  // Chỉ giữ các trường đang soạn; metadata media luôn lấy mới nhất từ BE.
  const editorLesson =
    draft && currentLesson && draft.id === currentLesson.id
      ? {
          ...currentLesson,
          title: draft.title,
          description: draft.description,
          isPreview: draft.isPreview,
          knowledgeNodeId: draft.knowledgeNodeId,
          knowledgeNodeTitle: draft.knowledgeNodeTitle,
          knowledgeNodes: draft.knowledgeNodes,
        }
      : currentLesson;
  const hasLessonChanges = Boolean(
    currentLesson &&
    editorLesson &&
    (editorLesson.title !== currentLesson.title ||
      editorLesson.description !== currentLesson.description ||
      editorLesson.isPreview !== currentLesson.isPreview ||
      !areIdListsEqual(
        editorLesson.knowledgeNodes.map(n => n.id),
        currentLesson.knowledgeNodes.map(n => n.id),
      )),
  );
  const lessonTitleError = editorLesson && !editorLesson.title.trim() ? 'Vui lòng nhập tên bài học.' : '';

  return { currentLesson, currentLessonIndex, editorLesson, hasLessonChanges, lessonTitleError };
};

export const CurriculumTab = ({ onBack, onNext, navigationRef, isSystemCourse }: CurriculumTabProps) => {
  const dispatch = useAppDispatch();
  const store = useStore<IRootState>();

  const { data, loading, saving, errorMessage, errorStatus, sgkOptions = [] } = useAppSelector(state => state.courseBuilder);

  useEffect(() => {
    if (data?.course?.id && data?.course?.subject?.id) {
      void dispatch(getCourseSgkOptions(data.course.id));
    }
  }, [dispatch, data?.course?.id, data?.course?.subject?.id, data?.course?.grade?.id]);

  const [showSgkModal, setShowSgkModal] = useState(false);
  const [initingSgk, setInitingSgk] = useState(false);
  const [selectedSemester, setSelectedSemester] = useState<number>(1);
  const [includeDisciplineTags, setIncludeDisciplineTags] = useState<boolean>(true);

  const openSgkModal = () => {
    if (data?.course?.semester !== undefined && data.course.semester !== null) {
      setSelectedSemester(data.course.semester);
    } else {
      const title = data?.course?.title || '';
      if (/học\s*kỳ\s*2|học\s*kì\s*2|hk\s*2|hk2/i.test(title)) {
        setSelectedSemester(2);
      } else {
        setSelectedSemester(1);
      }
    }
    setShowSgkModal(true);
  };

  const handleInitSgkCurriculum = async (overwrite: boolean) => {
    if (!data?.course?.id) return;
    setInitingSgk(true);
    try {
      await dispatch(
        initFromCurriculum({
          courseId: data.course.id,
          overwrite,
          semester: selectedSemester,
          includeTags: includeDisciplineTags,
        }),
      ).unwrap();
      toast.success('Đã khởi tạo thành công toàn bộ khung chương và bài học theo chuẩn SGK!');
      setShowSgkModal(false);
      setLessonDraft(null);
    } catch (err: any) {
      toast.error(builderErrorText(err, 'Không thể khởi tạo khung bài học SGK.'));
    } finally {
      setInitingSgk(false);
    }
  };

  const [activeChapterId, setActiveChapterId] = useState<number | null>(null);
  const [activeLessonId, setActiveLessonId] = useState<number | null>(null);
  const [activeExamId, setActiveExamId] = useState<number | null>(null);
  const [chapterExams, setChapterExams] = useState<Record<number, IExamSummaryDTO[]>>({});
  const [examToDelete, setExamToDelete] = useState<{ chapterId: number; examId: number; title: string } | null>(null);

  // null: không nhập, 'new': thêm chương, number: đổi tên chương
  const [editingChapter, setEditingChapter] = useState<number | 'new' | null>(null);
  const [chapterTitle, setChapterTitle] = useState('');
  const [editingChapterKnowledgeNodeIds, setEditingChapterKnowledgeNodeIds] = useState<number[]>([]);
  const [showChapterSgkPicker, setShowChapterSgkPicker] = useState(false);

  const [chapterToDelete, setChapterToDelete] = useState<IChapterItem | null>(null);
  const [chapterBusy, setChapterBusy] = useState(false);
  const chapterRequestRef = useRef(false);

  const [lessonDraft, setLessonDraft] = useState<ILessonData | null>(null);
  const [lessonToDelete, setLessonToDelete] = useState<ILessonData | null>(null);
  const [lessonToMove, setLessonToMove] = useState<ILessonData | null>(null);
  const [moveChapterId, setMoveChapterId] = useState<number | null>(null);
  const [pendingAction, setPendingAction] = useState<(() => void) | null>(null);

  const lessonRequestRef = useRef(false);
  const controlsDisabled =
    saving || loading || isBuilderReadOnly(data) || chapterBusy || editingChapter !== null || [403, 404, 409].includes(errorStatus!);

  const formatFileSize = (bytes?: number | null) => {
    if (bytes == null) return 'Chưa có thông tin dung lượng';
    return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
  };

  // Lưu vị trí (index) của chương đang được nhấc lên và vị trí đang rê chuột qua
  const [draggedIndex, setDraggedIndex] = useState<number | null>(null);
  const [dropPosition, setDropPosition] = useState<number | null>(null);
  const [draggedLesson, setDraggedLesson] = useState<{ chapterId: number; index: number } | null>(null);
  const [lessonDropPosition, setLessonDropPosition] = useState<number | null>(null);
  const [showAllChapters, setShowAllChapters] = useState(false);

  // Chuyển dữ liệu BE thành cấu trúc mà giao diện hiện tại đang dùng.
  const chapters: IChapterItem[] = (data?.chapters ?? []).map(node => ({
    id: node.chapter.id,
    title: node.chapter.title ?? '',
    totalLessons: node.lessons.length,
    durationText: chapterDuration(node.lessons.map(item => item.lesson)),
    knowledgeNodes: resolveKnowledgeLinks(node.chapter.knowledgeNodes, node.chapter.knowledgeNodeId, node.chapter.knowledgeNodeTitle),
    lessons: node.lessons.map(({ lesson, materials }) => {
      const lessonKnList = resolveKnowledgeLinks(lesson.knowledgeNodes, lesson.knowledgeNodeId, lesson.knowledgeNodeTitle);
      return {
        id: lesson.id,
        title: lesson.title ?? '',
        duration: lessonSeconds(lesson) != null ? formatDuration(lessonSeconds(lesson)!) : 'Chưa có thời lượng',
        description: lesson.description ?? '',
        videoFileName: lesson.videoFileName ?? '',
        videoSize: formatFileSize(lesson.videoSizeBytes),
        videoStatus: lesson.videoUrl ? 'Đã có video' : 'Chưa có video',
        isPreview: lesson.isPreview ?? false,
        knowledgeNodeId: lesson.knowledgeNodeId ?? lessonKnList[0]?.id ?? null,
        knowledgeNodeTitle: lesson.knowledgeNodeTitle ?? lessonKnList[0]?.title ?? null,
        knowledgeNodes: lessonKnList,
        attachments: materials.map(material => ({
          id: material.id!,
          name: material.displayName || material.fileName || 'Tài liệu',
          size: formatFileSize(material.fileSizeBytes),
          type: material.fileType || material.mimeType || 'Tài liệu',
          status: 'Đã tải lên',
        })),
      };
    }),
  }));

  const currentChapter = chapters.find(chapter => chapter.id === activeChapterId) ?? chapters[0];
  const visibleChapters = showAllChapters ? chapters : chapters.slice(0, 6);

  const { currentLesson, currentLessonIndex, editorLesson, hasLessonChanges, lessonTitleError } = getLessonEditorState(
    currentChapter,
    activeLessonId,
    lessonDraft,
  );

  const requestAction = (action: () => void) => {
    // Lỗi quyền hoặc xung đột chỉ khóa ghi, vẫn cho phép rời trang và bỏ bản nháp.
    if (saving || loading || chapterBusy || editingChapter !== null || chapterRequestRef.current || lessonRequestRef.current) return;

    if (hasLessonChanges) {
      // Dùng hàm bọc vì React coi function truyền vào setter là updater.
      setPendingAction(() => action);
      return;
    }
    action();
  };

  useImperativeHandle(navigationRef, () => ({ requestLeave: requestAction }));

  const refreshChapterExams = async (chapterId: number) => {
    if (!data?.course.id) return;
    try {
      const res = await dispatch(getChapterExams({ courseId: data.course.id, chapterId })).unwrap();
      const chapterOnly = res.filter(e => !e.lessonId && e.assessmentType === 'CHAPTER_QUIZ');
      setChapterExams(prev => ({ ...prev, [chapterId]: chapterOnly }));
    } catch {
      /* ignore */
    }
  };

  useEffect(() => {
    if (currentChapter?.id) {
      void refreshChapterExams(currentChapter.id);
    }
  }, [currentChapter?.id, data?.course.id]);

  const selectLesson = (chapterId: number, lessonId: number | null) => {
    setLessonDraft(null);
    setActiveChapterId(chapterId);
    setActiveLessonId(lessonId);
    setActiveExamId(null);
    void refreshChapterExams(chapterId);
  };

  const selectChapterExam = (chapterId: number, examId: number) => {
    setLessonDraft(null);
    setActiveChapterId(chapterId);
    setActiveLessonId(null);
    setActiveExamId(examId);
  };
  // Kiểm tra tên chương hiện tại có bị trùng lặp với các chương khác không
  const effectiveChapterTitle =
    chapterTitle.trim() || (editingChapter === 'new' ? 'Chương mới' : (chapters.find(c => c.id === editingChapter)?.title ?? 'Chương mới'));

  const otherChapterTitles = chapters
    .filter(chapter => editingChapter === 'new' || chapter.id !== editingChapter)
    .map(chapter => chapter.title);

  const isDuplicateTitle = Boolean(
    editingChapter !== null &&
    effectiveChapterTitle &&
    otherChapterTitles.some(t => t.trim().toLowerCase() === effectiveChapterTitle.toLowerCase()),
  );

  const suggestedNextTitle = isDuplicateTitle ? generateUniqueTitle(effectiveChapterTitle, otherChapterTitles) : '';

  const startAddChapter = () => {
    const nextTitle = generateUniqueTitle(
      'Chương mới',
      chapters.map(c => c.title),
    );
    setEditingChapter('new');
    setChapterTitle(nextTitle);
    setEditingChapterKnowledgeNodeIds([]);
    setShowChapterSgkPicker(false);
  };

  const startRenameChapter = (chapter: IChapterItem) => {
    setEditingChapter(chapter.id);
    setChapterTitle(chapter.title);
    setEditingChapterKnowledgeNodeIds(chapter.knowledgeNodes.map(kn => kn.id));
    setShowChapterSgkPicker(false);
  };

  const cancelEditChapter = () => {
    if (chapterBusy) return;

    setEditingChapter(null);
    setChapterTitle('');
    setEditingChapterKnowledgeNodeIds([]);
    setShowChapterSgkPicker(false);
  };

  const toggleEditingChapterKnowledgeNode = (nodeId: number) => {
    setEditingChapterKnowledgeNodeIds(prev => (prev.includes(nodeId) ? prev.filter(id => id !== nodeId) : [...prev, nodeId]));
  };

  const saveChapterTitle = async (resolvedTitle?: string, resolvedKnowledgeNodeIds?: number[]) => {
    if (!data || saving || chapterRequestRef.current || editingChapter === null) return;

    const isNew = editingChapter === 'new';
    const currentEditingChapterObj = chapters.find(chapter => chapter.id === editingChapter);
    const originalTitle = currentEditingChapterObj?.title ?? 'Chương mới';
    const originalKnIds = currentEditingChapterObj?.knowledgeNodes.map(kn => kn.id) ?? [];
    const otherTitles = chapters.filter(chapter => isNew || chapter.id !== editingChapter).map(chapter => chapter.title);

    let title = (resolvedTitle ?? chapterTitle).trim() || (isNew ? 'Chương mới' : originalTitle);
    title = generateUniqueTitle(title, otherTitles);
    setChapterTitle(title);

    const knIds = resolvedKnowledgeNodeIds !== undefined ? resolvedKnowledgeNodeIds : editingChapterKnowledgeNodeIds;

    if (!isNew && title === originalTitle && areIdListsEqual(knIds, originalKnIds)) {
      cancelEditChapter();
      return;
    }

    chapterRequestRef.current = true;
    setChapterBusy(true);
    try {
      const payload = {
        courseId: data.course.id,
        version: data.course.version,
        title,
        knowledgeNodeIds: knIds,
        knowledgeNodeId: knIds[0] ?? 0,
      };
      const result = isNew
        ? await dispatch(createChapter(payload)).unwrap()
        : await dispatch(updateChapter({ ...payload, chapterId: editingChapter as number })).unwrap();

      if (isNew) {
        const newChapter = result.chapters.find(node => !chapters.some(chapter => chapter.id === node.chapter.id));
        if (newChapter) {
          setActiveChapterId(newChapter.chapter.id);
          setActiveLessonId(null);
          if (result.chapters.length > 6) setShowAllChapters(true);
        }
      }
      setEditingChapter(null);
      setChapterTitle('');
      setEditingChapterKnowledgeNodeIds([]);
      setShowChapterSgkPicker(false);
      toast.success(isNew ? 'Đã thêm chương.' : 'Đã cập nhật chương.');
    } catch (error) {
      toast.error(builderErrorText(error, 'Không thể lưu chương. Vui lòng thử lại.'));
    } finally {
      chapterRequestRef.current = false;
      setChapterBusy(false);
    }
  };

  const submitWithAutoRename = (targetTitle?: string, targetKnIds?: number[]) => {
    const isNew = editingChapter === 'new';
    const originalTitle = chapters.find(chapter => chapter.id === editingChapter)?.title ?? 'Chương mới';
    const raw = (targetTitle ?? chapterTitle).trim() || (isNew ? 'Chương mới' : originalTitle);

    const otherTitles = chapters.filter(chapter => isNew || chapter.id !== editingChapter).map(chapter => chapter.title);

    const finalTitle = generateUniqueTitle(raw, otherTitles);
    setChapterTitle(finalTitle);
    void saveChapterTitle(finalTitle, targetKnIds);
  };

  const renderChapterInput = () => (
    <div
      className="flex-grow-1 position-relative"
      style={{ minWidth: 0 }}
      onBlur={event => {
        if (event.currentTarget.contains(event.relatedTarget as Node | null)) return;
        if (!chapterRequestRef.current && editingChapter !== null) {
          setShowChapterSgkPicker(false);
          submitWithAutoRename();
        }
      }}
    >
      <div className="d-flex align-items-center gap-1">
        <Form.Control
          autoFocus
          size="sm"
          aria-label="Tên chương"
          value={chapterTitle}
          maxLength={255}
          isInvalid={isDuplicateTitle}
          readOnly={chapterBusy}
          onFocus={event => event.target.select()}
          onClick={event => event.stopPropagation()}
          onChange={event => {
            setChapterTitle(event.target.value);
          }}
          onKeyDown={event => {
            event.stopPropagation();
            if (event.nativeEvent.isComposing) return;
            if (event.key === 'Enter') {
              event.preventDefault();
              setShowChapterSgkPicker(false);
              submitWithAutoRename();
            } else if (event.key === 'Escape') {
              event.preventDefault();
              cancelEditChapter();
            }
          }}
        />
        {sgkOptions.length > 0 && (
          <Button
            type="button"
            variant={editingChapterKnowledgeNodeIds.length > 0 ? 'primary' : 'outline-primary'}
            size="sm"
            className="flex-shrink-0 text-nowrap"
            style={{ fontSize: '11px', padding: '4px 8px' }}
            title="Liên kết chủ đề SGK & chọn tên chương mẫu"
            onMouseDown={event => {
              event.preventDefault();
              event.stopPropagation();
              setShowChapterSgkPicker(prev => !prev);
            }}
          >
            <FontAwesomeIcon icon={faBookOpen} className="me-1" />
            SGK{editingChapterKnowledgeNodeIds.length > 0 ? ` (${editingChapterKnowledgeNodeIds.length})` : ''}
          </Button>
        )}
        <Button
          type="button"
          variant="success"
          size="sm"
          className="flex-shrink-0"
          style={{ fontSize: '11px', padding: '4px 7px' }}
          title="Lưu chương"
          onMouseDown={event => {
            event.preventDefault();
            event.stopPropagation();
            setShowChapterSgkPicker(false);
            submitWithAutoRename();
          }}
        >
          <FontAwesomeIcon icon={faCheck} />
        </Button>
        <Button
          type="button"
          variant="outline-secondary"
          size="sm"
          className="flex-shrink-0"
          style={{ fontSize: '11px', padding: '4px 7px' }}
          title="Hủy"
          onMouseDown={event => {
            event.preventDefault();
            event.stopPropagation();
            cancelEditChapter();
          }}
        >
          <FontAwesomeIcon icon={faXmark} />
        </Button>
      </div>
      {showChapterSgkPicker && sgkOptions.length > 0 && (
        <div
          className="position-absolute start-0 end-0 mt-1 bg-white border rounded-3 shadow-lg p-2"
          style={{ zIndex: 1050, maxHeight: '260px', overflowY: 'auto' }}
          onMouseDown={event => event.preventDefault()}
        >
          <div className="d-flex justify-content-between align-items-center pb-1 mb-1 border-bottom">
            <span className="text-muted fw-semibold" style={{ fontSize: '11px' }}>
              Tick chọn chủ đề SGK liên quan (có thể chọn nhiều &amp; tự đặt tên chương):
            </span>
            {editingChapterKnowledgeNodeIds.length > 0 && (
              <button
                type="button"
                className="btn btn-link btn-sm p-0 text-danger text-decoration-none"
                style={{ fontSize: '11px' }}
                onMouseDown={event => {
                  event.preventDefault();
                  event.stopPropagation();
                  setEditingChapterKnowledgeNodeIds([]);
                }}
              >
                Bỏ chọn ({editingChapterKnowledgeNodeIds.length})
              </button>
            )}
          </div>
          {sgkOptions.map((opt, idx) => {
            const nodeId = opt.knowledgeNodeId;
            const isChecked = nodeId != null && editingChapterKnowledgeNodeIds.includes(nodeId);
            return (
              <div
                key={nodeId ?? idx}
                className={`d-flex align-items-center justify-content-between gap-1 rounded-2 px-2 py-1 mt-1 ${
                  isChecked ? 'bg-primary-subtle' : 'bg-light-subtle'
                }`}
                style={{ fontSize: '12px' }}
              >
                <label
                  className="d-flex align-items-center gap-2 mb-0 flex-grow-1 cursor-pointer"
                  style={{ minWidth: 0, cursor: nodeId != null ? 'pointer' : 'default' }}
                  onMouseDown={event => {
                    event.preventDefault();
                    event.stopPropagation();
                    if (nodeId != null) toggleEditingChapterKnowledgeNode(nodeId);
                  }}
                >
                  {nodeId != null && (
                    <input type="checkbox" className="form-check-input mt-0 flex-shrink-0" checked={isChecked} onChange={() => {}} />
                  )}
                  <span className="text-truncate">{opt.title}</span>
                  {opt.semester && (
                    <span className="badge bg-info-subtle text-info-emphasis flex-shrink-0" style={{ fontSize: '10px' }}>
                      HK{opt.semester}
                    </span>
                  )}
                </label>
                <button
                  type="button"
                  className="btn btn-outline-secondary btn-sm py-0 px-1 flex-shrink-0"
                  style={{ fontSize: '10px' }}
                  title="Điền tên chương này vào ô tiêu đề"
                  onMouseDown={event => {
                    event.preventDefault();
                    event.stopPropagation();
                    setChapterTitle(opt.title);
                    if (nodeId != null && !editingChapterKnowledgeNodeIds.includes(nodeId)) {
                      setEditingChapterKnowledgeNodeIds(prev => [...prev, nodeId]);
                    }
                  }}
                >
                  Dùng tên
                </button>
              </div>
            );
          })}
        </div>
      )}
      {isDuplicateTitle && (
        <div className="text-danger small mt-1" style={{ fontSize: '11px', lineHeight: '1.2' }}>
          Tên chương đã tồn tại. Nhấn Enter để tự động đổi thành{' '}
          <button
            type="button"
            className="btn btn-link p-0 text-danger fw-bold text-decoration-underline"
            style={{ fontSize: '11px' }}
            onMouseDown={event => {
              event.preventDefault();
              setChapterTitle(suggestedNextTitle);
            }}
          >
            &ldquo;{suggestedNextTitle}&rdquo;
          </button>
        </div>
      )}
    </div>
  );

  const handleDeleteChapter = async () => {
    if (!data || saving || chapterRequestRef.current || !chapterToDelete) return;
    const chapterId = chapterToDelete.id;
    chapterRequestRef.current = true;
    setChapterBusy(true);

    try {
      await dispatch(
        deleteChapter({
          courseId: data.course.id,
          chapterId,
          version: data.course.version,
        }),
      ).unwrap();

      if (activeChapterId === chapterId) {
        setActiveChapterId(null);
        setActiveLessonId(null);
      }

      toast.success('Đã xóa chương.');
      setChapterToDelete(null);
    } catch (error) {
      toast.error(builderErrorText(error, 'Không thể xóa chương. Vui lòng kiểm tra thông báo lỗi.'));
    } finally {
      chapterRequestRef.current = false;
      setChapterBusy(false);
    }
  };

  if (loading && !data) {
    return <div className="p-4 text-center text-muted">Đang tải nội dung bài học...</div>;
  }

  if (!data) {
    return <div className="alert alert-info">Bạn cần lưu thông tin khóa học trước khi tạo nội dung bài học.</div>;
  }

  const handleAddLesson = async (chapterId: number) => {
    const latest = store.getState().courseBuilder;
    if (!latest.data || latest.saving || chapterBusy || chapterRequestRef.current || lessonRequestRef.current) return;

    lessonRequestRef.current = true;
    const chapter = latest.data.chapters.find(node => node.chapter.id === chapterId);
    const title = generateUniqueTitle('Bài học mới', chapter?.lessons.map(item => item.lesson.title ?? '') ?? []);

    try {
      const result = await dispatch(
        createLesson({
          courseId: data.course.id,
          chapterId,
          version: latest.data.course.version,
          lesson: {
            title,
            description: '',
            isPreview: false,
          },
        }),
      ).unwrap();

      const previousIds = new Set(data.chapters.flatMap(node => node.lessons.map(item => item.lesson.id)));
      const newLesson = result.chapters.find(node => node.chapter.id === chapterId)?.lessons.find(item => !previousIds.has(item.lesson.id));

      if (newLesson) {
        selectLesson(chapterId, newLesson.lesson.id);
      }

      toast.success('Đã thêm bài học.');
    } catch (error) {
      toast.error(builderErrorText(error, 'Không thể thêm bài học. Vui lòng thử lại.'));
    } finally {
      lessonRequestRef.current = false;
    }
  };

  const handleSaveLesson = async () => {
    if (
      !data ||
      !editorLesson ||
      !hasLessonChanges ||
      lessonTitleError ||
      saving ||
      chapterBusy ||
      chapterRequestRef.current ||
      lessonRequestRef.current
    )
      return false;

    lessonRequestRef.current = true;

    const otherTitles = currentChapter.lessons.filter(lesson => lesson.id !== editorLesson.id).map(lesson => lesson.title);
    const title = generateUniqueTitle(editorLesson.title, otherTitles);

    const editorKnIds = editorLesson.knowledgeNodes.map(n => n.id);
    const currentKnIds = currentLesson?.knowledgeNodes.map(n => n.id) ?? [];
    const knChanged = !areIdListsEqual(editorKnIds, currentKnIds);

    try {
      await dispatch(
        updateLesson({
          courseId: data.course.id,
          lessonId: editorLesson.id,
          version: data.course.version,
          lesson: {
            title,
            description: editorLesson.description,
            isPreview: editorLesson.isPreview,
            ...(knChanged ? { knowledgeNodeIds: editorKnIds, knowledgeNodeId: editorKnIds[0] ?? 0 } : {}),
          },
        }),
      ).unwrap();

      setLessonDraft(null);
      toast.success('Đã lưu bài học.');
      return true;
    } catch (error) {
      // Không xóa bản nháp khi lưu lỗi.
      toast.error(builderErrorText(error, 'Không thể lưu bài học. Nội dung đang nhập vẫn được giữ lại.'));
      return false;
    } finally {
      lessonRequestRef.current = false;
    }
  };

  const handleDeleteLesson = async () => {
    if (!data || !lessonToDelete || saving || chapterBusy || chapterRequestRef.current || lessonRequestRef.current) return;

    lessonRequestRef.current = true;

    try {
      await dispatch(
        deleteLesson({
          courseId: data.course.id,
          lessonId: lessonToDelete.id,
          version: data.course.version,
        }),
      ).unwrap();

      if (currentLesson?.id === lessonToDelete.id) {
        setActiveChapterId(currentChapter?.id ?? null);
        setActiveLessonId(null);
        setLessonDraft(null);
      }

      setLessonToDelete(null);
      toast.success('Đã xóa bài học.');
    } catch (error) {
      toast.error(builderErrorText(error, 'Không thể xóa bài học. Vui lòng thử lại.'));
    } finally {
      lessonRequestRef.current = false;
    }
  };

  const handleDrop = async (position: number) => {
    const sourceIndex = draggedIndex;
    setDraggedIndex(null);
    setDropPosition(null);
    if (sourceIndex === null || saving || chapterRequestRef.current || editingChapter !== null) return;

    // Vị trí chèn được tính trước khi bỏ chương khỏi mảng.
    const targetIndex = position > sourceIndex ? position - 1 : position;
    if (sourceIndex === targetIndex) return;

    const updated = [...data.chapters];
    const [moved] = updated.splice(sourceIndex, 1);
    updated.splice(targetIndex, 0, moved);

    chapterRequestRef.current = true;
    setChapterBusy(true);
    try {
      await dispatch(
        reorderCurriculum({
          courseId: data.course.id,
          version: data.course.version,
          chapters: updated.map(node => ({
            id: node.chapter.id,
            lessonIds: node.lessons.map(item => item.lesson.id),
          })),
        }),
      ).unwrap();
      // Giữ bài đang chọn ngay cả khi trước đó đang dùng chương mặc định.
      setActiveChapterId(currentChapter?.id ?? null);
      setActiveLessonId(currentLesson?.id ?? null);
    } catch (error) {
      toast.error(builderErrorText(error, 'Không thể lưu thứ tự chương. Vui lòng thử lại.'));
    } finally {
      chapterRequestRef.current = false;
      setChapterBusy(false);
    }
  };

  const handleLessonDrop = async (chapterId: number, position: number) => {
    const source = draggedLesson;
    setDraggedLesson(null);
    setLessonDropPosition(null);
    if (!source || source.chapterId !== chapterId || controlsDisabled || chapterRequestRef.current || lessonRequestRef.current) return;

    const targetIndex = position > source.index ? position - 1 : position;
    if (source.index === targetIndex) return;

    const order = data.chapters.map(node => {
      const lessonIds = node.lessons.map(item => item.lesson.id);
      if (node.chapter.id === chapterId) {
        const [moved] = lessonIds.splice(source.index, 1);
        lessonIds.splice(targetIndex, 0, moved);
      }
      return { id: node.chapter.id, lessonIds };
    });

    lessonRequestRef.current = true;
    try {
      await dispatch(reorderCurriculum({ courseId: data.course.id, version: data.course.version, chapters: order })).unwrap();
      setActiveChapterId(currentChapter.id);
      setActiveLessonId(currentLesson?.id ?? null);
    } catch (error) {
      toast.error(builderErrorText(error, 'Không thể lưu thứ tự bài học. Nội dung đang nhập vẫn được giữ lại.'));
    } finally {
      lessonRequestRef.current = false;
    }
  };

  const handleMoveLesson = async () => {
    const latest = store.getState().courseBuilder;
    if (!lessonToMove || moveChapterId === null || !latest.data || controlsDisabled || lessonRequestRef.current) return;
    const movedId = lessonToMove.id;
    lessonRequestRef.current = true;
    try {
      await dispatch(
        moveLesson({
          courseId: latest.data.course.id,
          lessonId: movedId,
          chapterId: moveChapterId,
          title: proposedMoveTitle(),
          version: latest.data.course.version,
        }),
      ).unwrap();
      selectLesson(moveChapterId, movedId);
      setShowAllChapters(true);
      setLessonToMove(null);
      toast.success('Đã chuyển bài học.');
    } catch (error) {
      toast.error(builderErrorText(error));
    } finally {
      lessonRequestRef.current = false;
    }
  };

  const proposedMoveTitle = () => {
    if (!lessonToMove) return '';
    const target = chapters.find(chapter => chapter.id === moveChapterId);
    return generateUniqueTitle(lessonToMove.title, target?.lessons.map(lesson => lesson.title) ?? []);
  };

  const renderMoveDialog = () => (
    <Modal show={lessonToMove !== null} onHide={() => !saving && setLessonToMove(null)} centered backdrop="static" keyboard={!saving}>
      <Modal.Header closeButton={!saving}>
        <Modal.Title>Chuyển bài học sang chương khác</Modal.Title>
      </Modal.Header>
      <Modal.Body>
        <div className="mb-2">{lessonToMove?.title}</div>
        <Form.Select
          aria-label="Chương đích"
          value={moveChapterId ?? ''}
          disabled={saving}
          onChange={event => setMoveChapterId(Number(event.target.value))}
        >
          <option value="" disabled>
            Chọn chương đích
          </option>
          {chapters
            .filter(chapter => !chapter.lessons.some(lesson => lesson.id === lessonToMove?.id))
            .map(chapter => (
              <option key={chapter.id} value={chapter.id}>
                {chapter.title}
              </option>
            ))}
        </Form.Select>
        <div className="small text-muted mt-2">Bài học sẽ được đặt ở cuối chương đích.</div>
        {lessonToMove && proposedMoveTitle() !== lessonToMove.title && (
          <div className="text-warning mt-2" role="status">
            Chương đích đã có bài cùng tên. Bài được chuyển sẽ đổi tên thành <strong>{proposedMoveTitle()}</strong>.
          </div>
        )}
      </Modal.Body>
      <Modal.Footer>
        <Button variant="outline-secondary" disabled={saving} onClick={() => setLessonToMove(null)}>
          Hủy
        </Button>
        <Button disabled={controlsDisabled || moveChapterId === null} onClick={handleMoveLesson}>
          {proposedMoveTitle() !== lessonToMove?.title ? 'Chuyển và đổi tên' : 'Chuyển bài học'}
        </Button>
      </Modal.Footer>
    </Modal>
  );

  const renderLessonEditor = () =>
    currentChapter && currentLesson ? (
      <LessonEditor
        key={currentLesson.id}
        lesson={editorLesson!}
        chapterTitle={currentChapter.title}
        chapterKnowledgeNodes={currentChapter.knowledgeNodes}
        lessonIndex={currentLessonIndex}
        totalLessonsInChapter={currentChapter.totalLessons}
        saving={saving || chapterBusy}
        disabled={controlsDisabled}
        hasChanges={hasLessonChanges}
        titleError={lessonTitleError}
        onUpdateLesson={setLessonDraft}
        onSave={() => void handleSaveLesson()}
      />
    ) : (
      <Card className="p-4 rounded-4 border-0 shadow-sm text-center text-muted">
        {currentChapter ? 'Chương này chưa có bài học.' : 'Chưa có nội dung bài học để hiển thị.'}
      </Card>
    );

  const handleAddChapterExam = async (chapterId: number) => {
    if (!data || saving || controlsDisabled) return;
    const targetChapter = chapters.find(c => c.id === chapterId);
    const existing = chapterExams[chapterId] || [];
    const defaultTitle = generateUniqueTitle(
      `Kiểm tra: ${targetChapter?.title || 'Chương'}`,
      existing.map(e => e.title),
    );

    try {
      const created = await dispatch(
        createChapterExam({
          courseId: data.course.id,
          chapterId,
          input: {
            title: defaultTitle,
            durationMinutes: 15,
            passScore: 60,
          },
        }),
      ).unwrap();

      toast.success('Đã tạo bài kiểm tra chương.');
      await refreshChapterExams(chapterId);
      selectChapterExam(chapterId, created.id);
    } catch {
      toast.error('Không thể tạo bài kiểm tra chương.');
    }
  };

  const handleConfirmDeleteChapterExam = async () => {
    if (!data || !examToDelete) return;
    try {
      await dispatch(deleteExam({ courseId: data.course.id, examId: examToDelete.examId })).unwrap();
      toast.success('Đã xóa bài kiểm tra.');
      if (activeExamId === examToDelete.examId) {
        setActiveExamId(null);
        if (currentChapter?.lessons.length) {
          setActiveLessonId(currentChapter.lessons[0].id);
        }
      }
      void refreshChapterExams(examToDelete.chapterId);
    } catch {
      toast.error('Không thể xóa bài kiểm tra.');
    } finally {
      setExamToDelete(null);
    }
  };

  return (
    <div>
      {errorMessage && (
        <div className="alert alert-danger" role="alert">
          {errorMessage}
          <Button size="sm" className="ms-2" disabled={saving || loading} onClick={() => void dispatch(getCourseBuilder(data.course.id))}>
            {loading ? 'Đang tải lại…' : 'Tải lại dữ liệu'}
          </Button>
        </div>
      )}
      <Row className="g-4">
        {/* CỘT TRÁI: DANH SÁCH ĐỀ CƯƠNG (CHƯƠNG & BÀI HỌC) */}
        <Col lg={5}>
          <Card className="p-4 rounded-4 border-0 shadow-sm mb-3">
            <div className="d-flex justify-content-between align-items-center mb-3">
              <h5 className="fw-bold mb-0">Đề cương khóa học</h5>
            </div>

            <div className="d-flex flex-column gap-3">
              {chapters.length === 0 &&
                (isSystemCourse ? (
                  <div className="p-4 text-center rounded-4 border border-primary-subtle bg-primary-subtle bg-opacity-25 my-2">
                    <div className="mb-2 text-primary" style={{ fontSize: '2rem' }}>
                      <FontAwesomeIcon icon={faWandMagicSparkles} />
                    </div>
                    <h6 className="fw-bold text-primary mb-1">Khởi tạo nhanh khung bài học SGK</h6>
                    <p className="small text-muted mb-3">
                      Hệ thống có thể tự động tạo sẵn toàn bộ các Chương và Bài học theo chuẩn SGK{' '}
                      <strong>{data?.course?.bookSeries || 'Kết nối tri thức'}</strong> cho môn{' '}
                      <strong>{data?.course?.subject?.name || ''}</strong> {data?.course?.grade?.name || ''}.
                    </p>
                    <Button
                      variant="primary"
                      className="rounded-pill px-4 fw-semibold shadow-sm"
                      disabled={controlsDisabled || initingSgk}
                      onClick={openSgkModal}
                    >
                      <FontAwesomeIcon icon={faWandMagicSparkles} className="me-2" />
                      {initingSgk ? 'Đang tạo...' : '⚡ Khởi tạo bài học theo SGK'}
                    </Button>
                  </div>
                ) : (
                  <div className="text-muted text-center py-4">Khóa học chưa có chương nào.</div>
                ))}
              {visibleChapters.map((ch, index) => {
                const isExpanded = ch.id === currentChapter?.id;
                const isDragging = draggedIndex === index;

                return (
                  <div
                    key={ch.id}
                    onDragOver={e => {
                      if (draggedIndex === null || controlsDisabled) return;
                      e.preventDefault();
                      e.dataTransfer.dropEffect = 'move';
                      const bounds = e.currentTarget.getBoundingClientRect();
                      setDropPosition(e.clientY < bounds.top + bounds.height / 2 ? index : index + 1);
                    }}
                    onDragLeave={e => {
                      if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setDropPosition(null);
                    }}
                    onDrop={e => {
                      e.preventDefault();
                      e.stopPropagation();
                      const bounds = e.currentTarget.getBoundingClientRect();
                      void handleDrop(e.clientY < bounds.top + bounds.height / 2 ? index : index + 1);
                    }}
                    className={`border rounded-3 bg-white position-relative ${isDragging ? 'opacity-50' : ''}`}
                  >
                    {draggedIndex !== null &&
                      (dropPosition === index || (index === visibleChapters.length - 1 && dropPosition === index + 1)) && (
                        <div
                          className="position-absolute start-0 w-100 bg-primary rounded"
                          style={{
                            height: 3,
                            top: dropPosition === index ? -7 : undefined,
                            bottom: dropPosition === index + 1 ? -7 : undefined,
                            pointerEvents: 'none',
                          }}
                        />
                      )}
                    {/* Chapter Header */}
                    <div
                      className={`p-3 d-flex justify-content-between align-items-center cursor-pointer ${
                        isExpanded ? 'bg-light border-bottom' : ''
                      }`}
                      onClick={() => {
                        if (editingChapter !== null || draggedIndex !== null) return;
                        if (ch.id === currentChapter?.id) {
                          void refreshChapterExams(ch.id);
                          return;
                        }
                        requestAction(() => selectLesson(ch.id, null));
                      }}
                      style={{ cursor: 'pointer' }}
                    >
                      <div className="d-flex align-items-center gap-2 w-100" style={{ minWidth: 0 }}>
                        {/* thẻ kéo vị trí chương */}
                        <span
                          className="text-muted"
                          title="Kéo để đổi thứ tự chương"
                          style={{ cursor: controlsDisabled ? 'default' : 'grab' }}
                          draggable={!saving && !chapterBusy && editingChapter === null && chapterToDelete === null}
                          onClick={event => event.stopPropagation()}
                          onDragStart={event => {
                            event.stopPropagation();
                            event.dataTransfer.effectAllowed = 'move';
                            event.dataTransfer.setData('text/plain', String(ch.id));
                            setDraggedIndex(index);
                          }}
                          onDragEnd={() => {
                            setDraggedIndex(null);
                            setDropPosition(null);
                          }}
                        >
                          <FontAwesomeIcon icon={faGripVertical} />
                        </span>
                        <FontAwesomeIcon icon={isExpanded ? faChevronDown : faChevronRight} className="text-muted small" />
                        {editingChapter === ch.id ? renderChapterInput() : <span className="fw-bold small text-dark">{ch.title}</span>}
                      </div>
                    </div>

                    {/* Chapter Metadata & Sub-lessons */}
                    <div className="px-3 py-2 bg-light d-flex justify-content-between align-items-center text-muted small border-bottom">
                      <span className="d-flex align-items-center gap-1.5">
                        <span className="badge bg-white text-secondary border px-2 py-1 fw-normal" style={{ fontSize: '11.5px' }}>
                          {ch.totalLessons} bài
                        </span>
                        {ch.durationText && (
                          <span className="text-secondary small" style={{ fontSize: '12px' }}>
                            • {ch.durationText}
                          </span>
                        )}
                      </span>
                      <div className="d-flex align-items-center gap-1">
                        <Button
                          variant="outline-secondary"
                          size="sm"
                          className="py-1 px-2 border-0 rounded-pill d-inline-flex align-items-center gap-1 shadow-none"
                          style={{
                            fontSize: '11.5px',
                            backgroundColor: 'rgba(108, 117, 125, 0.08)',
                            color: '#495057',
                          }}
                          disabled={controlsDisabled}
                          onClick={() => startRenameChapter(ch)}
                          title="Đổi tên chương & liên kết chủ đề SGK"
                        >
                          <FontAwesomeIcon icon={faPen} style={{ fontSize: '10px' }} />
                          <span className="fw-medium">Sửa</span>
                        </Button>

                        <Button
                          variant="outline-danger"
                          size="sm"
                          className="py-1 px-2 border-0 rounded-pill d-inline-flex align-items-center gap-1 shadow-none"
                          style={{
                            fontSize: '11.5px',
                            backgroundColor: 'rgba(220, 53, 69, 0.08)',
                            color: '#dc3545',
                          }}
                          disabled={controlsDisabled}
                          onClick={() => setChapterToDelete(ch)}
                          title="Xóa chương"
                        >
                          <FontAwesomeIcon icon={faTrash} style={{ fontSize: '10px' }} />
                          <span className="fw-medium">Xóa</span>
                        </Button>
                      </div>
                    </div>
                    {ch.knowledgeNodes.length > 0 && (
                      <div className="px-3 py-1 bg-white border-bottom d-flex flex-wrap align-items-center gap-1">
                        {ch.knowledgeNodes.map(kn => (
                          <span
                            key={kn.id}
                            className="badge bg-info-subtle text-info-emphasis border border-info-subtle fw-normal text-truncate"
                            style={{ fontSize: '10.5px', maxWidth: '100%' }}
                            title={`Liên kết SGK: ${kn.title}`}
                          >
                            📘 {kn.title}
                          </span>
                        ))}
                      </div>
                    )}

                    {/* Lessons list if expanded */}
                    {isExpanded && (
                      <div className="p-2 d-flex flex-column gap-1 bg-white">
                        {ch.lessons.map((ls, idx) => {
                          const isSelected = !activeExamId && ch.id === currentChapter?.id && ls.id === currentLesson?.id;
                          return (
                            <div
                              key={ls.id}
                              onDragOver={event => {
                                if (!draggedLesson || draggedLesson.chapterId !== ch.id || controlsDisabled) return;
                                event.preventDefault();
                                event.stopPropagation();
                                event.dataTransfer.dropEffect = 'move';
                                const bounds = event.currentTarget.getBoundingClientRect();
                                setLessonDropPosition(event.clientY < bounds.top + bounds.height / 2 ? idx : idx + 1);
                              }}
                              onDragLeave={event => {
                                if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setLessonDropPosition(null);
                              }}
                              onDrop={event => {
                                if (!draggedLesson) return;
                                event.preventDefault();
                                event.stopPropagation();
                                const bounds = event.currentTarget.getBoundingClientRect();
                                void handleLessonDrop(ch.id, event.clientY < bounds.top + bounds.height / 2 ? idx : idx + 1);
                              }}
                              onClick={() => {
                                if (isSelected) return;
                                requestAction(() => selectLesson(ch.id, ls.id));
                              }}
                              className={`p-2 rounded-2 d-flex justify-content-between align-items-center cursor-pointer ${
                                isSelected ? 'bg-primary-subtle text-primary border border-primary-subtle' : 'hover-bg-light'
                              }`}
                              style={{
                                cursor: 'pointer',
                                opacity: draggedLesson?.index === idx ? 0.5 : 1,
                                boxShadow: lessonDropPosition === idx ? '0 -3px 0 var(--bs-primary)' : undefined,
                                borderBottom:
                                  lessonDropPosition === idx + 1 && idx === ch.lessons.length - 1
                                    ? '3px solid var(--bs-primary)'
                                    : undefined,
                              }}
                            >
                              <div className="d-flex align-items-center gap-2">
                                <span
                                  className="text-muted cursor-grab"
                                  title="Kéo để đổi thứ tự bài học"
                                  style={{ cursor: controlsDisabled ? 'default' : 'grab' }}
                                  draggable={!controlsDisabled}
                                  onClick={event => event.stopPropagation()}
                                  onDragStart={event => {
                                    event.stopPropagation();
                                    event.dataTransfer.effectAllowed = 'move';
                                    event.dataTransfer.setData('text/plain', String(ls.id));
                                    setDraggedLesson({ chapterId: ch.id, index: idx });
                                  }}
                                  onDragEnd={() => {
                                    setDraggedLesson(null);
                                    setLessonDropPosition(null);
                                  }}
                                >
                                  <FontAwesomeIcon icon={faGripVertical} />
                                </span>
                                <span className="small fw-semibold">
                                  {idx + 1}. {ls.title}
                                </span>
                              </div>
                              <div className="d-flex align-items-center gap-1.5 ms-auto">
                                <span
                                  className="badge bg-light text-secondary border fw-normal py-1 px-2 me-1"
                                  style={{ fontSize: '11px' }}
                                >
                                  {ls.duration}
                                </span>
                                <Button
                                  size="sm"
                                  variant="outline-primary"
                                  className="py-1 px-2 border-0 rounded-pill d-inline-flex align-items-center gap-1 shadow-none"
                                  style={{
                                    fontSize: '11.5px',
                                    backgroundColor: 'rgba(13, 110, 253, 0.08)',
                                    color: '#0d6efd',
                                  }}
                                  disabled={controlsDisabled || chapters.length < 2}
                                  title="Chuyển sang chương khác"
                                  aria-label="Chuyển chương"
                                  onClick={event => {
                                    event.stopPropagation();
                                    requestAction(() => {
                                      setLessonDraft(null);
                                      setMoveChapterId(null);
                                      setLessonToMove(ls);
                                    });
                                  }}
                                >
                                  <FontAwesomeIcon icon={faRightLeft} style={{ fontSize: '10px' }} />
                                  <span className="fw-medium">Chuyển</span>
                                </Button>
                                <Button
                                  size="sm"
                                  variant="outline-danger"
                                  className="py-1 px-2 border-0 rounded-pill d-inline-flex align-items-center gap-1 shadow-none"
                                  style={{
                                    fontSize: '11.5px',
                                    backgroundColor: 'rgba(220, 53, 69, 0.08)',
                                    color: '#dc3545',
                                  }}
                                  disabled={controlsDisabled}
                                  title="Xóa bài học"
                                  onClick={event => {
                                    event.stopPropagation();
                                    setLessonToDelete(ls);
                                  }}
                                >
                                  <FontAwesomeIcon icon={faTrash} style={{ fontSize: '10px' }} />
                                  <span className="fw-medium">Xóa</span>
                                </Button>
                              </div>
                            </div>
                          );
                        })}

                        {/* Danh sách bài kiểm tra của chương - Luôn hiển thị sau list lesson */}
                        {chapterExams[ch.id]?.map(exam => {
                          const isExamSelected = activeExamId === exam.id;
                          return (
                            <div
                              key={exam.id}
                              onClick={() => {
                                if (isExamSelected) return;
                                requestAction(() => selectChapterExam(ch.id, exam.id));
                              }}
                              className={`p-2 rounded-3 border d-flex justify-content-between align-items-center transition-all ${
                                isExamSelected ? 'border-success bg-success-subtle shadow-xs' : 'bg-white'
                              }`}
                              style={{ cursor: 'pointer' }}
                            >
                              <div className="d-flex align-items-center gap-2" style={{ minWidth: 0 }}>
                                <span className="text-success small">
                                  <FontAwesomeIcon icon={faListCheck} />
                                </span>
                                <span className="small fw-semibold text-truncate">{exam.title}</span>
                              </div>
                              <div className="d-flex align-items-center gap-1.5 ms-auto">
                                <span
                                  className="badge bg-light text-secondary border fw-normal py-1 px-2 me-1"
                                  style={{ fontSize: '11px' }}
                                >
                                  {exam.durationMinutes}p • {exam.totalQuestions} câu
                                </span>
                                <Button
                                  size="sm"
                                  variant="outline-danger"
                                  className="py-1 px-2 border-0 rounded-pill d-inline-flex align-items-center gap-1 shadow-none"
                                  style={{
                                    fontSize: '11.5px',
                                    backgroundColor: 'rgba(220, 53, 69, 0.08)',
                                    color: '#dc3545',
                                  }}
                                  disabled={controlsDisabled}
                                  title="Xóa bài kiểm tra"
                                  onClick={event => {
                                    event.stopPropagation();
                                    setExamToDelete({ chapterId: ch.id, examId: exam.id, title: exam.title });
                                  }}
                                >
                                  <FontAwesomeIcon icon={faTrash} style={{ fontSize: '10px' }} />
                                  <span className="fw-medium">Xóa</span>
                                </Button>
                              </div>
                            </div>
                          );
                        })}

                        <div className="d-flex gap-2 mt-2">
                          <Button
                            variant="outline-primary"
                            size="sm"
                            className="flex-grow-1 rounded-3 border-dashed"
                            disabled={controlsDisabled}
                            onClick={() =>
                              requestAction(() => {
                                setLessonDraft(null);
                                void handleAddLesson(ch.id);
                              })
                            }
                          >
                            <FontAwesomeIcon icon={faPlus} className="me-1" />
                            Thêm bài học
                          </Button>
                          <Button
                            variant="outline-success"
                            size="sm"
                            className="rounded-3 border-dashed"
                            disabled={controlsDisabled || ch.lessons.length === 0}
                            title={ch.lessons.length === 0 ? 'Cần có bài học trước khi tạo bài kiểm tra' : 'Thêm bài kiểm tra chương'}
                            onClick={() =>
                              requestAction(() => {
                                void handleAddChapterExam(ch.id);
                              })
                            }
                          >
                            <FontAwesomeIcon icon={faPlus} className="me-1" />
                            Thêm bài kiểm tra
                          </Button>
                        </div>
                      </div>
                    )}
                  </div>
                );
              })}
              {editingChapter === 'new' && (
                <div className="border rounded-3 overflow-hidden bg-white">
                  {/* Chapter Header */}
                  <div className="p-3 d-flex align-items-center gap-2 bg-light">
                    <FontAwesomeIcon icon={faGripVertical} className="text-muted" />
                    <FontAwesomeIcon icon={faChevronRight} className="text-muted small" />
                    {renderChapterInput()}
                  </div>
                </div>
              )}
            </div>

            {chapters.length > 6 && (
              <Button
                variant="link"
                className="w-100 mt-2 text-decoration-none"
                disabled={controlsDisabled || draggedIndex !== null}
                onClick={() => {
                  requestAction(() => {
                    if (showAllChapters && !chapters.slice(0, 6).some(chapter => chapter.id === currentChapter?.id)) {
                      selectLesson(chapters[0].id, null);
                    }
                    setShowAllChapters(!showAllChapters);
                  });
                }}
              >
                {showAllChapters ? 'Thu gọn' : `Hiển thị tất cả (${chapters.length} chương)`}
              </Button>
            )}

            <Button
              variant="outline-secondary"
              className="w-100 rounded-pill mt-3 py-2"
              onClick={() => requestAction(startAddChapter)}
              disabled={controlsDisabled}
            >
              <FontAwesomeIcon icon={faPlus} className="me-1" />
              Thêm chương mới
            </Button>

            {isSystemCourse && chapters.length > 0 && (
              <Button
                variant="outline-primary"
                className="w-100 rounded-pill mt-2 py-2 fw-semibold"
                onClick={openSgkModal}
                disabled={controlsDisabled || initingSgk}
              >
                <FontAwesomeIcon icon={faWandMagicSparkles} className="me-1" />
                Đồng bộ lại khung bài học SGK
              </Button>
            )}

            <div className="text-muted small mt-3 text-center">
              Thời lượng đề cương được tính từ các bài học trong khóa học.
              {/* Mỗi video: 30 phút. Video giới thiệu không nằm trong tổng thời lượng đề cương. */}
            </div>
          </Card>
        </Col>

        {/* CỘT PHẢI: CHI TIẾT BÀI HỌC HOẶC BÀI KIỂM TRA CHƯƠNG ĐANG CHỌN */}
        <Col lg={7}>
          {activeExamId && activeChapterId ? (
            <ChapterExamEditor
              key={`exam-${activeExamId}`}
              courseId={data.course.id}
              chapterId={activeChapterId}
              chapterTitle={currentChapter?.title || ''}
              examId={activeExamId}
              disabled={controlsDisabled}
              onDeleteExam={() => {
                void refreshChapterExams(activeChapterId);
                setActiveExamId(null);
                if (currentChapter?.lessons.length) {
                  setActiveLessonId(currentChapter.lessons[0].id);
                }
              }}
              onExamUpdated={() => {
                void refreshChapterExams(activeChapterId);
              }}
            />
          ) : (
            renderLessonEditor()
          )}
        </Col>
      </Row>
      {renderMoveDialog()}

      <Modal show={pendingAction !== null} onHide={() => !saving && setPendingAction(null)} centered backdrop="static" keyboard={!saving}>
        <Modal.Header closeButton={!saving}>
          <Modal.Title>Bài học có thay đổi chưa lưu</Modal.Title>
        </Modal.Header>
        <Modal.Body>Bạn muốn lưu nội dung đang chỉnh sửa trước khi tiếp tục?</Modal.Body>
        <Modal.Footer>
          <Button variant="outline-secondary" disabled={saving} onClick={() => setPendingAction(null)}>
            Ở lại
          </Button>
          <Button
            variant="outline-danger"
            disabled={saving}
            onClick={() => {
              const action = pendingAction;
              setPendingAction(null);
              setLessonDraft(null);
              action?.();
            }}
          >
            Bỏ thay đổi
          </Button>
          <Button
            variant="primary"
            disabled={controlsDisabled || Boolean(lessonTitleError)}
            onClick={async () => {
              if (await handleSaveLesson()) {
                const action = pendingAction;
                setPendingAction(null);
                action?.();
              }
            }}
          >
            {saving ? 'Đang lưu...' : 'Lưu và tiếp tục'}
          </Button>
        </Modal.Footer>
      </Modal>

      <Modal show={lessonToDelete !== null} onHide={() => !saving && setLessonToDelete(null)} centered backdrop="static" keyboard={!saving}>
        <Modal.Header closeButton={!saving}>
          <Modal.Title>Xóa bài học</Modal.Title>
        </Modal.Header>
        <Modal.Body>
          Bạn có chắc muốn xóa bài học <strong>{lessonToDelete?.title}</strong>?
          <p className="text-muted mt-2 mb-0">Video, tài liệu và nội dung chưa lưu của bài này cũng sẽ bị xóa.</p>
        </Modal.Body>
        <Modal.Footer>
          <Button variant="outline-secondary" disabled={saving} onClick={() => setLessonToDelete(null)}>
            Hủy
          </Button>
          <Button variant="danger" disabled={saving || chapterBusy} onClick={handleDeleteLesson}>
            {saving ? 'Đang xóa...' : 'Xóa bài học'}
          </Button>
        </Modal.Footer>
      </Modal>

      <Modal
        show={chapterToDelete !== null}
        onHide={() => !chapterBusy && setChapterToDelete(null)}
        centered
        backdrop="static"
        keyboard={!chapterBusy}
      >
        <Modal.Header closeButton={!chapterBusy}>
          <Modal.Title>Xóa chương</Modal.Title>
        </Modal.Header>
        <Modal.Body>
          Bạn có chắc muốn xóa chương <strong>{chapterToDelete?.title}</strong>?
          <p className="text-muted mt-2 mb-0">Các bài học và tài liệu trong chương cũng sẽ bị xóa.</p>
        </Modal.Body>
        <Modal.Footer>
          <Button variant="outline-secondary" disabled={chapterBusy} onClick={() => setChapterToDelete(null)}>
            Hủy
          </Button>
          <Button variant="danger" disabled={saving || chapterBusy} onClick={handleDeleteChapter}>
            {chapterBusy ? 'Đang xóa...' : 'Xóa chương'}
          </Button>
        </Modal.Footer>
      </Modal>

      {/* Modal xác nhận xóa bài kiểm tra chương */}
      <Modal show={examToDelete !== null} onHide={() => setExamToDelete(null)} centered>
        <Modal.Header closeButton>
          <Modal.Title className="h6 fw-bold">Xác nhận xóa bài kiểm tra</Modal.Title>
        </Modal.Header>
        <Modal.Body>Bạn có chắc muốn xóa bài kiểm tra &quot;{examToDelete?.title}&quot; cùng toàn bộ câu hỏi của nó không?</Modal.Body>
        <Modal.Footer>
          <Button variant="secondary" size="sm" onClick={() => setExamToDelete(null)}>
            Hủy
          </Button>
          <Button variant="danger" size="sm" onClick={handleConfirmDeleteChapterExam}>
            Xác nhận xóa đề
          </Button>
        </Modal.Footer>
      </Modal>

      {/* Modal xác nhận khởi tạo khung bài học SGK */}
      <Modal show={showSgkModal} onHide={() => !initingSgk && setShowSgkModal(false)} centered backdrop="static">
        <Modal.Header closeButton={!initingSgk}>
          <Modal.Title className="h6 fw-bold d-flex align-items-center gap-2 text-primary">
            <FontAwesomeIcon icon={faWandMagicSparkles} />
            Khởi tạo khung bài học theo SGK
          </Modal.Title>
        </Modal.Header>
        <Modal.Body>
          <p className="mb-3">Hệ thống sẽ tự động tạo khung Chương và Bài học rỗng theo đúng mục lục SGK chuẩn của Bộ GD&ĐT:</p>
          <div className="bg-light p-3 rounded-3 small mb-3 border">
            <div>
              • <strong>Bộ sách:</strong> {data?.course?.bookSeries || 'Kết nối tri thức với cuộc sống'}
            </div>
            <div>
              • <strong>Môn học:</strong> {data?.course?.subject?.name || 'Toán'}
            </div>
            <div>
              • <strong>Khối lớp:</strong> {data?.course?.grade?.name || 'Chưa chọn'}
            </div>
            <div>
              • <strong>Khóa học:</strong> {data?.course?.title || ''}
            </div>
          </div>
          <div className="mb-3">
            <label className="form-label fw-bold small text-muted">Chọn học kỳ khởi tạo:</label>
            <Form.Select
              size="sm"
              value={selectedSemester}
              onChange={e => setSelectedSemester(Number(e.target.value))}
              disabled={initingSgk}
              className="fw-semibold py-2 rounded-2"
            >
              <option value={1}>Học kỳ 1 (Tập 1)</option>
              <option value={2}>Học kỳ 2 (Tập 2)</option>
              <option value={0}>Cả năm học (Bao gồm cả 2 tập)</option>
            </Form.Select>
            <div className="form-text small text-muted mt-1">
              {selectedSemester === 1 && 'Hệ thống sẽ chỉ nạp các chương và bài học thuộc Học kỳ 1 theo SGK.'}
              {selectedSemester === 2 && 'Hệ thống sẽ chỉ nạp các chương và bài học thuộc Học kỳ 2 theo SGK.'}
              {selectedSemester === 0 && 'Hệ thống sẽ nạp toàn bộ các chương và bài học của cả năm học.'}
            </div>
          </div>

          {/* Tùy chọn gắn nhãn phân môn */}
          {((data?.course?.subject?.name || '').toLowerCase().includes('sử') ||
            (data?.course?.subject?.name || '').toLowerCase().includes('địa')) && (
            <div className="p-3 bg-light rounded-3 border mb-3">
              <Form.Check
                type="checkbox"
                id="include-tags-check"
                className="small fw-semibold"
                label="Gắn nhãn phân môn [Lịch sử] / [Địa lí] vào tên bài học để dễ phân biệt"
                checked={includeDisciplineTags}
                onChange={e => setIncludeDisciplineTags(e.target.checked)}
                disabled={initingSgk}
              />
              <div className="form-text small text-muted mt-1 ms-4">
                • <strong>Bật (Khuyên dùng):</strong> Bài học có nhãn <em>&quot;[Địa lí]&quot;</em> hoặc <em>&quot;[Lịch sử]&quot;</em> giúp
                giáo viên và học sinh phân biệt ngay bài nào là Sử, bài nào là Địa.
                <br />• <strong>Tắt:</strong> Giữ nguyên văn tiêu đề 100% y hệt từng chữ theo sách giáo khoa.
              </div>
            </div>
          )}
          {chapters.length > 0 && (
            <div className="alert alert-warning small mb-0">
              <strong>Chú ý:</strong> Khóa học hiện đã có <strong>{chapters.length} chương</strong>. Việc khởi tạo lại sẽ{' '}
              <strong>ghi đè và xóa các chương/bài rỗng hiện tại</strong> để thay thế bằng mục lục SGK chuẩn.
            </div>
          )}
        </Modal.Body>
        <Modal.Footer>
          <Button variant="secondary" disabled={initingSgk} onClick={() => setShowSgkModal(false)}>
            Hủy
          </Button>
          <Button variant="primary" disabled={initingSgk} onClick={() => void handleInitSgkCurriculum(chapters.length > 0)}>
            {initingSgk ? (
              <>
                <span className="spinner-border spinner-border-sm me-2" role="status" aria-hidden="true" />
                Đang khởi tạo...
              </>
            ) : (
              'Xác nhận tạo khung bài học'
            )}
          </Button>
        </Modal.Footer>
      </Modal>

      {/* THANH ĐIỀU HƯỚNG CUỐI TRANG */}
      <div className="d-flex justify-content-between align-items-center mt-4 pt-3 border-top">
        <Button
          variant="outline-secondary"
          className="rounded-pill px-4 py-2"
          disabled={saving || chapterBusy}
          onClick={() => requestAction(onBack)}
        >
          <FontAwesomeIcon icon={faArrowLeft} className="me-2" /> Thông tin khóa học
        </Button>
        <Button variant="primary" className="rounded-pill px-4 py-2" disabled={saving || chapterBusy} onClick={() => requestAction(onNext)}>
          Tiếp: Đề kiểm tra <FontAwesomeIcon icon={faArrowRight} className="ms-2" />
        </Button>
      </div>
    </div>
  );
};

export default CurriculumTab;
