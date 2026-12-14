import { useState } from 'react';
import { classroomError } from 'app/shared/util/classroom-api';
import {
  approveAiExam,
  completeAiExam,
  confirmAiQuestion,
  deleteAiExam,
  editAiQuestion,
  getAiExamReview,
  regenerateAiQuestion,
} from './ai-exam.api';
import type { AiExamReview as Review, AiQuestionEdit, AiReviewQuestion } from './ai-exam.model';

interface ReviewOptions {
  classId: number;
  initial: Review;
  onApproved: (title: string) => void;
  onDeleted: (title: string) => void;
}

const localDateTime = (value?: string | null): string => {
  if (!value) return '';
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
};

export const useAiExamReview = ({ classId, initial, onApproved, onDeleted }: ReviewOptions) => {
  const [review, setReview] = useState(initial);
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [draft, setDraft] = useState<AiQuestionEdit | null>(null);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [openAt, setOpenAt] = useState(() => localDateTime(initial.summary.opensAt));
  const [closesAt, setClosesAt] = useState(() => localDateTime(initial.summary.closesAt));

  const examId = review.summary.id;
  const confirmed = review.questions.filter(question => question.confirmed).length;
  const needsReview = review.questions.filter(question => question.checkStatus !== 'PASSED').length;
  const missingCount = review.missing.reduce((sum, row) => sum + row.count, 0);

  const run = async (key: string, action: () => Promise<Review>): Promise<boolean> => {
    setBusy(key);
    setError(null);
    try {
      setReview(await action());
      return true;
    } catch (cause) {
      setError(classroomError(cause));
      // Tải lại để không hiển thị trạng thái cũ khi đề đã đổi ở nơi khác.
      await getAiExamReview(classId, examId)
        .then(setReview)
        .catch(() => undefined);
      return false;
    } finally {
      setBusy(null);
    }
  };

  const complete = () => run('complete', () => completeAiExam(classId, examId));

  const startEdit = (question: AiReviewQuestion) => {
    setEditingId(question.questionId);
    setDraft({
      content: question.content,
      options: [...question.options],
      correctIndex: question.correctIndex,
      explanation: question.explanation,
    });
  };

  const stopEdit = () => {
    setEditingId(null);
    setDraft(null);
  };

  const saveEdit = async (questionId: number) => {
    if (!draft) return;
    if (!draft.content.trim() || !draft.explanation.trim() || draft.options.some(option => !option.trim())) {
      setError('Câu hỏi, bốn đáp án và lời giải không được để trống.');
      return;
    }
    if (await run(`edit-${questionId}`, () => editAiQuestion(classId, examId, questionId, draft))) stopEdit();
  };

  const approve = async () => {
    const opens = new Date(openAt).getTime();
    const closes = new Date(closesAt).getTime();
    if (!Number.isFinite(opens) || !Number.isFinite(closes) || opens >= closes || closes <= Date.now()) {
      setError('Giờ đóng đề phải sau giờ mở đề và ở tương lai.');
      return;
    }
    setBusy('approve');
    setError(null);
    try {
      await approveAiExam(classId, examId, { openAt: new Date(opens).toISOString(), closesAt: new Date(closes).toISOString() });
      onApproved(review.summary.title);
    } catch (cause) {
      setError(classroomError(cause));
      setBusy(null);
    }
  };

  const remove = async () => {
    setBusy('delete');
    setError(null);
    try {
      await deleteAiExam(classId, examId);
      onDeleted(review.summary.title);
    } catch (cause) {
      setError(classroomError(cause));
      setBusy(null);
    }
  };

  const regenerate = (questionId: number) => run(`regenerate-${questionId}`, () => regenerateAiQuestion(classId, examId, questionId));
  const confirm = (questionId: number) => run(`confirm-${questionId}`, () => confirmAiQuestion(classId, examId, questionId));

  return {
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
  };
};
