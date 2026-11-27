import { useCallback, useEffect, useRef, useState } from 'react';
import axios from 'axios';
import { useNavigate } from 'react-router';
import { useAppSelector } from 'app/config/store';

import { enrollFreeCourse, getCourseOverview, getCourseReviews } from './course-detail.api';
import type { CourseReviewSort } from './course-detail.model';

interface ResourceState<T> {
  key: string | null;
  revision: number;
  data: T | null;
  loading: boolean;
  notFound: boolean;
  error: string | null;
}

const useCourseResource = <T>(key: string | null, load: (signal: AbortSignal) => Promise<T>) => {
  const [revision, setRevision] = useState(0);
  const [state, setState] = useState<ResourceState<T>>({
    key: null,
    revision: 0,
    data: null,
    loading: false,
    notFound: false,
    error: null,
  });
  const reload = useCallback(() => setRevision(value => value + 1), []);

  useEffect(() => {
    if (key === null) return;
    const controller = new AbortController();
    setState({ key, revision, data: null, loading: true, notFound: false, error: null });
    void load(controller.signal).then(
      data => {
        if (!controller.signal.aborted) setState({ key, revision, data, loading: false, notFound: false, error: null });
      },
      (error: unknown) => {
        if (controller.signal.aborted) return;
        const notFound = axios.isAxiosError(error) && error.response?.status === 404;
        setState({
          key,
          revision,
          data: null,
          loading: false,
          notFound,
          error: notFound ? 'Khóa học không tồn tại hoặc không còn được công khai.' : 'Không tải được dữ liệu. Vui lòng thử lại.',
        });
      },
    );
    return () => controller.abort();
  }, [key, load, revision]);

  const current = key !== null && state.key === key && state.revision === revision;
  return {
    data: current ? state.data : null,
    loading: key !== null && (!current || state.loading),
    error: current ? state.error : null,
    notFound: current && state.notFound,
    reload,
  };
};

export const useCourseOverview = (id: number | null) => {
  const viewer = useAppSelector(state =>
    JSON.stringify({
      authenticated: state.authentication.isAuthenticated,
      id: state.authentication.account.id ?? null,
      authorities: state.authentication.account.authorities ?? [],
    }),
  );
  const load = useCallback((signal: AbortSignal) => getCourseOverview(id!, signal), [id]);
  return useCourseResource(id === null ? null : `${id}:${viewer}`, load);
};

export const useFreeCourseEnrollment = (courseId: number) => {
  const navigate = useNavigate();
  const lockedRef = useRef(false);
  const mountedRef = useRef(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);
  const enroll = async () => {
    if (lockedRef.current) return;
    lockedRef.current = true;
    setBusy(true);
    setError(null);
    try {
      await enrollFreeCourse(courseId);
      if (mountedRef.current) navigate(`/student/courses/${courseId}/learning`);
    } catch (cause) {
      if (!mountedRef.current) return;
      const status = axios.isAxiosError(cause) ? cause.response?.status : null;
      setError(
        status === 401
          ? 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.'
          : status === 403
            ? 'Bạn chưa đủ điều kiện đăng ký miễn phí khóa học này.'
            : status === 404
              ? 'Khóa học không còn khả dụng.'
              : status === 409
                ? 'Chưa thể đăng ký: quyền học cũ đã kết thúc hoặc thời hạn khóa học chưa hợp lệ. Vui lòng tải lại trang để kiểm tra.'
                : 'Chưa đăng ký được khóa học. Vui lòng thử lại.',
      );
    } finally {
      lockedRef.current = false;
      if (mountedRef.current) setBusy(false);
    }
  };
  return { enroll, busy, error };
};

export const useCourseReviews = (id: number, page: number, sort: CourseReviewSort) => {
  const load = useCallback((signal: AbortSignal) => getCourseReviews(id, page, sort, signal), [id, page, sort]);
  return useCourseResource(`${id}:${page}:${sort}`, load);
};
