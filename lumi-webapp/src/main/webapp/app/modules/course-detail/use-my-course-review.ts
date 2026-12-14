import { useCallback, useEffect, useRef, useState } from 'react';
import axios from 'axios';

import { getMyCourseReview, saveMyCourseReview } from './course-detail.api';
import type { MyCourseReview, SaveMyCourseReview } from './course-detail.model';

const errorMessage = (error: unknown, fallback: string) => {
  const message = axios.isAxiosError<{ message?: string }>(error) ? error.response?.data?.message : null;
  return typeof message === 'string' && message.trim() ? message : fallback;
};

interface ReviewState {
  data: MyCourseReview | null;
  error: string | null;
  loading: boolean;
}

export const useMyCourseReview = (courseId: number, enabled: boolean) => {
  const [revision, setRevision] = useState(0);
  const [state, setState] = useState<ReviewState>({ data: null, error: null, loading: false });
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const mountedRef = useRef(true);
  const reload = useCallback(() => setRevision(value => value + 1), []);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  useEffect(() => {
    if (!enabled) return;
    const controller = new AbortController();
    setState({ data: null, error: null, loading: true });
    const load = async () => {
      try {
        const data = await getMyCourseReview(courseId, controller.signal);
        if (!controller.signal.aborted) setState({ data, error: null, loading: false });
      } catch (error: unknown) {
        if (!controller.signal.aborted) {
          setState({ data: null, error: errorMessage(error, 'Không tải được đánh giá của bạn.'), loading: false });
        }
      }
    };
    void load();
    return () => controller.abort();
  }, [courseId, enabled, revision]);

  // Trả về true khi lưu thành công để trang tải lại danh sách và thống kê sao.
  const save = async (review: SaveMyCourseReview) => {
    setSaving(true);
    setSaveError(null);
    try {
      const data = await saveMyCourseReview(courseId, review);
      if (mountedRef.current) setState({ data, error: null, loading: false });
      return true;
    } catch (error: unknown) {
      if (mountedRef.current) setSaveError(errorMessage(error, 'Chưa lưu được đánh giá. Vui lòng thử lại.'));
      return false;
    } finally {
      if (mountedRef.current) setSaving(false);
    }
  };

  return { ...state, saving, saveError, save, reload };
};
