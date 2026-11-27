import { useCallback, useEffect, useState } from 'react';
import { getLessonMedia, learningError } from './course-learning.api';
import type { MediaAccess } from './course-learning.model';
export const useLessonMedia = (courseId: number, lessonId: number, type: 'MATERIAL' | 'VIDEO', materialId: number | null) => {
  const [state, setState] = useState<{ key: string; data: MediaAccess | null; error: string | null }>({ key: '', data: null, error: null });
  const [reload, setReload] = useState(0);
  const key = `${courseId}:${lessonId}:${type}:${materialId}`;
  const renew = useCallback(() => setReload(value => value + 1), []);
  useEffect(() => {
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout>;
    // Keep the current URL visible while renewing it; an error hides expired content.
    setState(previous => (previous.key === key ? { ...previous, error: null } : { key, data: null, error: null }));
    void getLessonMedia(courseId, lessonId, type, materialId, controller.signal)
      .then(data => {
        if (controller.signal.aborted) return;
        const remaining = new Date(data.expiresAt).getTime() - Date.now();
        if (!Number.isFinite(remaining) || remaining <= 0) throw new Error('Expired media URL');
        setState({ key, data, error: null });
        timer = setTimeout(renew, Math.min(2147483647, Math.max(1000, remaining - Math.min(30000, remaining / 2))));
      })
      .catch(error => {
        if (!controller.signal.aborted) setState({ key, data: null, error: learningError(error) });
      });
    return () => {
      controller.abort();
      clearTimeout(timer);
    };
  }, [key, reload]);
  return { data: state.key === key ? state.data : null, error: state.key === key ? state.error : null, renew };
};
