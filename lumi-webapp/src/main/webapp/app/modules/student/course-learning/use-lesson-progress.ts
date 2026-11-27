import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import axios from 'axios';
import { learningError, completeLearningLesson, saveLessonPosition } from './course-learning.api';
import type { LessonCompletion, LessonProgress, PositionUpdate, LessonDetail } from './course-learning.model';
export class LessonProgressWriter {
  private tail: Promise<unknown> = Promise.resolve();
  private version: number;
  private failure: Error | null = null;
  constructor(
    version: number | null,
    private save: (position: PositionUpdate, version: number) => Promise<LessonProgress>,
    private complete: () => Promise<LessonCompletion>,
  ) {
    this.version = version ?? 0;
  }

  private enqueue<T>(write: () => Promise<T & { rowVersion: number | null }>): Promise<T & { rowVersion: number | null }> {
    const task = this.tail.then(async () => {
      if (this.failure) throw this.failure;
      try {
        const result = await write();
        this.version = result.rowVersion ?? this.version;
        return result;
      } catch (error) {
        this.failure = error instanceof Error ? error : new Error('Không lưu được tiến độ.');
        throw error;
      }
    });
    this.tail = task.catch(() => undefined);
    return task;
  }
  position(position: PositionUpdate) {
    return this.enqueue(() => this.save(position, this.version));
  }
  completion() {
    return this.enqueue(() => this.complete());
  }
  async retry() {
    await this.tail;
    this.failure = null;
  }
}

export const useLessonProgress = (detail: LessonDetail, onCompleted: (result: LessonCompletion) => void) => {
  const writer = useMemo(
    () =>
      new LessonProgressWriter(
        detail.progress.rowVersion,
        (position, version) => saveLessonPosition(detail.courseId, detail.lesson.id, position, version),
        () => completeLearningLesson(detail.courseId, detail.lesson.id),
      ),
    [detail],
  );
  const pendingRef = useRef<PositionUpdate | null>(null);
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const inFlightRef = useRef<Promise<boolean> | null>(null);
  const aliveRef = useRef(true);
  const lockedRef = useRef(false);
  const completingRef = useRef(false);
  const [status, setStatus] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const [busy, setBusy] = useState(false);
  const [completed, setCompleted] = useState(detail.progress.status === 'COMPLETED');
  const [lessonStatus, setLessonStatus] = useState(detail.progress.status);

  const failed = useCallback((cause: unknown) => {
    lockedRef.current = true;
    if (!aliveRef.current) return;
    const httpStatus = axios.isAxiosError(cause) ? cause.response?.status : null;
    setConflict(httpStatus === 409 || httpStatus === 403 || httpStatus === 401 || httpStatus === 404);
    setError(learningError(cause));
    setStatus('');
  }, []);

  const flush = useCallback((): Promise<boolean> => {
    if (timerRef.current) clearTimeout(timerRef.current);
    if (inFlightRef.current) return inFlightRef.current;
    if (lockedRef.current) return Promise.resolve(false);
    const task = async () => {
      while (pendingRef.current) {
        const position = pendingRef.current;
        pendingRef.current = null;
        if (aliveRef.current) setStatus('Đang lưu vị trí học…');
        try {
          const saved = await writer.position(position);
          if (aliveRef.current) setLessonStatus(saved.status);
        } catch (cause) {
          pendingRef.current ??= position;
          failed(cause);
          return false;
        }
      }
      if (aliveRef.current) setStatus('Đã lưu vị trí học.');
      return true;
    };
    inFlightRef.current = task().finally(() => {
      inFlightRef.current = null;
    });
    return inFlightRef.current;
  }, [writer, failed]);

  const schedule = useCallback(
    (position: PositionUpdate) => {
      pendingRef.current = position;
      if (timerRef.current) clearTimeout(timerRef.current);
      if (!lockedRef.current)
        timerRef.current = setTimeout(() => {
          void flush();
        }, 600);
    },
    [flush],
  );

  const complete = async () => {
    if (completed || completingRef.current) return;
    completingRef.current = true;
    setBusy(true);
    try {
      if (!(await flush())) return;
      setStatus('Đang lưu hoàn thành bài…');
      const result = await writer.completion();
      if (aliveRef.current) {
        setCompleted(true);
        setLessonStatus(result.status);
        setStatus('Đã lưu hoàn thành bài.');
        onCompleted(result);
      }
    } catch (cause) {
      failed(cause);
    } finally {
      completingRef.current = false;
      if (aliveRef.current) setBusy(false);
    }
  };

  const retry = async () => {
    if (conflict) return;
    await writer.retry();
    lockedRef.current = false;
    setError(null);
    await flush();
  };

  useEffect(() => {
    aliveRef.current = true;
    const hide = () => {
      if (document.visibilityState === 'hidden') void flush();
    };
    const leave = (event: BeforeUnloadEvent) => {
      if (pendingRef.current || inFlightRef.current) {
        event.preventDefault();
        event.returnValue = '';
      }
    };
    document.addEventListener('visibilitychange', hide);
    window.addEventListener('beforeunload', leave);
    return () => {
      aliveRef.current = false;
      if (timerRef.current) clearTimeout(timerRef.current);
      document.removeEventListener('visibilitychange', hide);
      window.removeEventListener('beforeunload', leave);
    };
  }, [flush]);

  return { schedule, flush, complete, retry, status, error, conflict, busy, completed, lessonStatus };
};
