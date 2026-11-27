import { useCallback, useEffect, useState } from 'react';
import { learningError } from './course-learning.api';
export const useLearningResource = <T>(load: (signal: AbortSignal) => Promise<T>) => {
  const [state, setState] = useState<{ loader: typeof load; data: T | null; loading: boolean; error: string | null }>({
    loader: load,
    data: null,
    loading: true,
    error: null,
  });
  const [revision, setRevision] = useState(0);
  const reload = useCallback(() => setRevision(value => value + 1), []);
  useEffect(() => {
    const controller = new AbortController();
    setState({ loader: load, data: null, loading: true, error: null });
    void load(controller.signal)
      .then(data => {
        if (!controller.signal.aborted) setState({ loader: load, data, loading: false, error: null });
      })
      .catch(error => {
        if (!controller.signal.aborted) setState({ loader: load, data: null, loading: false, error: learningError(error) });
      });
    return () => controller.abort();
  }, [load, revision]);
  return {
    data: state.loader === load ? state.data : null,
    loading: state.loader !== load || state.loading,
    error: state.loader === load ? state.error : null,
    reload,
  };
};

/** Serialize position and completion writes so each request uses the last server version. */
