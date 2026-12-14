import axios from 'axios';
import type { CourseExamAttempt, CourseExamSavedAnswer } from './course-exam.model';

export interface ExamDraft {
  rowVersion: number;
  pending: Record<number, number | null>;
}
export interface ExamDraftStore {
  read: () => Promise<ExamDraft | undefined>;
  write: (draft: ExamDraft) => Promise<void>;
  clear: () => Promise<void>;
}

// Chỉ lưu lựa chọn của tài khoản/lượt hiện tại; không lưu câu hỏi hay đáp án đúng.
export const examDraftStore = (accountId: number, courseId: number, examId: number, attemptId: number): ExamDraftStore => {
  const key = `${accountId}:${courseId}:${examId}:${attemptId}`;
  const open = () =>
    new Promise<IDBDatabase>((resolve, reject) => {
      const request = indexedDB.open('lumi-course-exam-drafts', 1);
      request.onupgradeneeded = () => request.result.createObjectStore('drafts');
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(new Error('Không mở được bộ nhớ lưu bài trên trình duyệt.'));
      request.onblocked = () => reject(new Error('Bộ nhớ lưu bài đang bị chặn. Hãy đóng tab kiểm tra cũ và thử lại.'));
    });
  const transaction = async <T>(mode: IDBTransactionMode, operation: (store: IDBObjectStore) => IDBRequest<T>) => {
    const db = await open();
    try {
      return await new Promise<T>((resolve, reject) => {
        const tx = db.transaction('drafts', mode);
        const request = operation(tx.objectStore('drafts'));
        tx.oncomplete = () => resolve(request.result);
        tx.onerror = () => reject(new Error('Không lưu được bài trên trình duyệt. Hãy kiểm tra dung lượng bộ nhớ.'));
        tx.onabort = () => reject(new Error('Lưu bài trên trình duyệt bị gián đoạn.'));
      });
    } finally {
      db.close();
    }
  };
  return {
    read: () => transaction<ExamDraft | undefined>('readonly', store => store.get(key)),
    async write(draft) {
      await transaction('readwrite', store => store.put(draft, key));
    },
    async clear() {
      await transaction('readwrite', store => store.delete(key));
    },
  };
};

export class ExamDraftConflict extends Error {
  constructor() {
    super('Bài làm trên máy chủ đã thay đổi. Hãy tải lại và chọn dùng đáp án trên máy chủ để tránh ghi đè bài ở tab khác.');
  }
}

/** Một hàng đợi cho mỗi lượt: lưu IndexedDB trước, rồi tuần tự gửi theo version toàn lượt. */
export class CourseExamAnswerQueue {
  rowVersion: number;
  pending: Record<number, number | null> = {};
  conflict = false;
  private persistence: Promise<void> = Promise.resolve();
  private running: Promise<void> | null = null;
  private stopped = false;

  constructor(
    private attempt: CourseExamAttempt,
    private store: ExamDraftStore,
    private send: (questionId: number, optionId: number | null, version: number) => Promise<CourseExamSavedAnswer>,
    private canSave: () => boolean,
    private changed: () => void,
  ) {
    this.rowVersion = attempt.rowVersion;
  }

  async restore() {
    const draft = await this.store.read();
    if (!draft || !Object.keys(draft.pending).length) return {};
    if (draft.rowVersion !== this.rowVersion) {
      this.conflict = true;
      throw new ExamDraftConflict();
    }
    for (const [questionId, optionId] of Object.entries(draft.pending)) {
      const question = this.attempt.questions.find(item => item.id === Number(questionId));
      if (!question || (optionId !== null && !question.options.some(option => option.id === optionId))) {
        this.conflict = true;
        throw new ExamDraftConflict();
      }
    }
    this.pending = { ...draft.pending };
    return { ...this.pending };
  }

  private persist() {
    const draft = { rowVersion: this.rowVersion, pending: { ...this.pending } };
    this.persistence = this.persistence.catch(() => undefined).then(() => this.store.write(draft));
    return this.persistence;
  }

  async select(questionId: number, optionId: number | null) {
    if (this.stopped || this.conflict || !this.canSave()) throw new Error('Bài kiểm tra đã khóa lựa chọn đáp án.');
    this.pending[questionId] = optionId;
    this.changed();
    await this.persist();
  }

  flush(): Promise<void> {
    if (this.running) return this.running;
    if (this.conflict) return Promise.reject(new ExamDraftConflict());
    this.running = this.drain().finally(() => {
      this.running = null;
      this.changed();
    });
    return this.running;
  }

  private async drain() {
    while (!this.stopped && Object.keys(this.pending).length) {
      await this.persistence;
      if (!this.canSave()) throw new Error('Đã hết giờ. Các đáp án chưa đồng bộ không thể gửi thêm.');
      const questionId = Number(Object.keys(this.pending)[0]);
      const optionId = this.pending[questionId];
      try {
        const saved = await this.send(questionId, optionId, this.rowVersion);
        this.rowVersion = saved.rowVersion;
        if (this.pending[questionId] === optionId) delete this.pending[questionId];
        await this.persist();
        this.changed();
      } catch (cause) {
        if (axios.isAxiosError(cause) && cause.response?.status === 409) this.conflict = true;
        throw cause;
      }
    }
  }

  async settle() {
    await this.running;
    await this.persistence;
  }
  async clear() {
    await this.settle();
    await this.store.clear();
  }
  stop() {
    this.stopped = true;
  }
}
