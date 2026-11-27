import { useCallback, useEffect, useState } from 'react';
import axios from 'axios';

import { useAppSelector } from 'app/config/store';
import { getMyCourses } from './my-courses.api';
import type { MyCourseFilters, MyCoursesResponse } from './my-courses.model';

export const useMyCourses = (filters: MyCourseFilters) => {
  const accountId = useAppSelector(state => (state.authentication.isAuthenticated ? (state.authentication.account.id ?? null) : null));
  const key = JSON.stringify({ accountId, ...filters });
  const [state, setState] = useState<{
    key: string;
    data: MyCoursesResponse | null;
    loading: boolean;
    error: string | null;
    forbidden: boolean;
  }>({ key: '', data: null, loading: false, error: null, forbidden: false });
  const [reloadCount, setReloadCount] = useState(0);
  const reload = useCallback(() => setReloadCount(count => count + 1), []);

  useEffect(() => {
    if (accountId === null) return;
    const controller = new AbortController();
    setState({ key, data: null, loading: true, error: null, forbidden: false });
    const load = async () => {
      try {
        const data = await getMyCourses(filters, controller.signal);
        if (!controller.signal.aborted) setState({ key, data, loading: false, error: null, forbidden: false });
      } catch (error) {
        if (controller.signal.aborted) return;
        const forbidden = axios.isAxiosError(error) && error.response?.status === 403;
        setState({
          key,
          data: null,
          loading: false,
          forbidden,
          error: forbidden
            ? 'Tài khoản của bạn chưa được phép xem khóa học học sinh.'
            : 'Không tải được khóa học của bạn. Vui lòng thử lại.',
        });
      }
    };
    void load();
    return () => controller.abort();
  }, [key, reloadCount]);

  const current = accountId !== null && state.key === key;
  return {
    data: current ? state.data : null,
    loading: accountId !== null && (!current || state.loading),
    error: current ? state.error : null,
    forbidden: current && state.forbidden,
    reload,
  };
};
