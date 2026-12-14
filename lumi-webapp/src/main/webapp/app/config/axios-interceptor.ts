import axios, { type AxiosError } from 'axios';
import { toast } from 'react-toastify';

import { getAccessToken } from 'app/shared/api/auth.api';

const TIMEOUT = 1 * 60 * 1000;
axios.defaults.timeout = TIMEOUT;
axios.defaults.baseURL = SERVER_API_URL;

const setupAxiosInterceptors = onUnauthenticated => {
  const isRefreshRequest = (url = '') => /(?:^|\/)api\/auth\/refresh$/.test(url.split('?')[0]);
  const onRequestSuccess = config => {
    const token = getAccessToken();
    if (token && !isRefreshRequest(config.url)) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  };
  const onResponseSuccess = response => response;
  const onResponseError = (err: AxiosError) => {
    const status = err.status ?? err.response?.status ?? 0;
    const url = err.config?.url?.split('?')[0] ?? '';
    const loginRequest = /(?:^|\/)api\/auth\/(?:login(?:\/2fa)?|student\/login|teacher\/login)$/.test(url);
    const sessionCheckRequest = /(?:^|\/)api\/(?:account|authenticate)$/.test(url) && (!err.config?.method || err.config.method === 'get');
    const currentToken = getAccessToken();
    const staleRequest = currentToken && err.config?.headers?.Authorization !== `Bearer ${currentToken}`;
    if (status === 401 && !loginRequest && !sessionCheckRequest && !isRefreshRequest(url) && !staleRequest) {
      onUnauthenticated();
      toast.error('Vui lòng đăng nhập để tiếp tục.', { toastId: 'auth-required-401' });
      if (typeof window !== 'undefined') {
        window.dispatchEvent(new CustomEvent('lumi:unauthorized'));
      }
    }
    return Promise.reject(err);
  };
  axios.interceptors.request.use(onRequestSuccess);
  axios.interceptors.response.use(onResponseSuccess, onResponseError);
};

export default setupAxiosInterceptors;
