import { useCallback, useEffect, useState } from 'react';
import axios from 'axios';

import { getMyCourseOrders } from './course-purchase.api';
import type { CourseOrderHistoryPage } from './course-purchase.model';

const errorMessage = (error: unknown, fallback: string) => {
  const message = axios.isAxiosError<{ message?: string }>(error) ? error.response?.data?.message : null;
  return typeof message === 'string' && message.trim() ? message : fallback;
};

interface HistoryState {
  data: CourseOrderHistoryPage | null;
  error: string | null;
  loading: boolean;
}

export const usePurchaseHistory = (enabled: boolean) => {
  const [page, setPage] = useState(0);
  const [revision, setRevision] = useState(0);
  const [state, setState] = useState<HistoryState>({ data: null, error: null, loading: false });
  const reload = useCallback(() => setRevision(value => value + 1), []);

  useEffect(() => {
    if (!enabled) return;
    const controller = new AbortController();
    // Giữ trang cũ trong lúc tải trang mới để bảng không bị nháy trắng.
    setState(current => ({ ...current, error: null, loading: true }));
    const load = async () => {
      try {
        const data = await getMyCourseOrders(page, controller.signal);
        if (!controller.signal.aborted) setState({ data, error: null, loading: false });
      } catch (error: unknown) {
        if (!controller.signal.aborted) {
          setState({ data: null, error: errorMessage(error, 'Không tải được lịch sử mua hàng. Vui lòng thử lại.'), loading: false });
        }
      }
    };
    void load();
    return () => controller.abort();
  }, [enabled, page, revision]);

  return { ...state, page, setPage, reload };
};
