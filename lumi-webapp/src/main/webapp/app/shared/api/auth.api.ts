import axios from 'axios';
import { Storage } from 'react-jhipster';

const AUTH_API = 'api/auth';
export const REFRESH_TOKEN_KEY = 'lumi-refresh-token';
export const ACCESS_TOKEN_KEY = 'jhi-authenticationToken'; // giữ cũ để axios interceptor vẫn hoạt động
const BROWSER_ID_KEY = 'lumi-browser-id';

export const getBrowserId = (): string => {
  let browserId = Storage.local.get(BROWSER_ID_KEY) as string | undefined;
  if (!browserId || !/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(browserId)) {
    if (typeof crypto.randomUUID === 'function') {
      browserId = crypto.randomUUID();
    } else {
      const bytes = crypto.getRandomValues(new Uint8Array(16));
      bytes[6] = (bytes[6] % 16) + 64;
      bytes[8] = (bytes[8] % 64) + 128;
      const hex = Array.from(bytes, value => value.toString(16).padStart(2, '0')).join('');
      browserId = `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
    }
    Storage.local.set(BROWSER_ID_KEY, browserId);
  }
  return browserId;
};

export interface LoginSessionOptions {
  terminateOtherSessions?: boolean;
  switchBrowserAccount?: boolean;
}

// --- Token helpers ---
export const saveTokens = (accessToken: string, refreshToken: string, rememberMe?: boolean) => {
  void rememberMe;
  Storage.session.remove(ACCESS_TOKEN_KEY);
  Storage.session.remove(REFRESH_TOKEN_KEY);
  Storage.local.set(REFRESH_TOKEN_KEY, refreshToken);
  Storage.local.set(ACCESS_TOKEN_KEY, accessToken);
};

export const getAccessToken = () => Storage.local.get(ACCESS_TOKEN_KEY) || Storage.session.get(ACCESS_TOKEN_KEY);

export const getRefreshToken = () => Storage.local.get(REFRESH_TOKEN_KEY) || Storage.session.get(REFRESH_TOKEN_KEY);

export const clearTokens = () => {
  [ACCESS_TOKEN_KEY, REFRESH_TOKEN_KEY].forEach(key => {
    Storage.local.remove(key);
    Storage.session.remove(key);
  });
};

// --- API calls ---
export const apiLogin = (username: string, password: string, rememberMe = false, options: LoginSessionOptions = {}) =>
  axios.post<any>(`${AUTH_API}/login`, { username, password, rememberMe, browserId: getBrowserId(), ...options });

export const apiLogin2fa = (challengeId: string, otpCode: string, options: LoginSessionOptions = {}) =>
  axios.post<any>(`${AUTH_API}/login/2fa`, { challengeId, otpCode, browserId: getBrowserId(), ...options });

export const apiResendLoginOtp = (challengeId: string) => axios.post<void>(`${AUTH_API}/login/2fa/resend`, { challengeId });

export const apiSendOtp = (email: string, purpose: string) => axios.post<any>(`${AUTH_API}/otp/send`, { email, purpose });

export const apiVerifyOtp = (email: string, otpCode: string, purpose: string) =>
  axios.post<any>(`${AUTH_API}/otp/verify`, { email, otpCode, purpose });

export const apiLogout = (refreshToken: string) => axios.post<any>(`${AUTH_API}/logout`, { refreshToken });

export const apiForgotPasswordInit = (email: string) => axios.post<any>(`${AUTH_API}/forgot-password/init`, { email });

export const apiForgotPasswordFinish = (email: string, otpCode: string, newPassword: string) =>
  axios.post<any>(`${AUTH_API}/forgot-password/finish`, { email, otpCode, newPassword });

export const apiChangePassword = (currentPassword: string, newPassword: string) =>
  axios.post<any>(`${AUTH_API}/password/change`, { currentPassword, newPassword });

export const apiGetAccount = () => axios.get<any>('api/account');

// --- Registration APIs ---
export const apiRegister = (data: any) => axios.post<any>(`${AUTH_API}/register`, data);
export const apiRegisterStudent = (data: any) => axios.post<any>(`${AUTH_API}/student/register`, data);
export const apiRegisterPrimaryStudent = (data: any) => axios.post<any>(`${AUTH_API}/student/primary/register`, data);
export const apiCreateParentLinkCode = () => axios.post<any>('api/parent/student-link-code');
export const apiRegisterInstructor = (data: any) => axios.post<any>(`${AUTH_API}/instructor/register`, data);
export const apiRegisterParents = (data: any) => axios.post<any>(`${AUTH_API}/parents/register`, data);

// --- Role-specific Login APIs ---
export const apiLoginStudent = (username: string, password: string, rememberMe = false, options: LoginSessionOptions = {}) =>
  axios.post<any>(`${AUTH_API}/student/login`, { username, password, rememberMe, browserId: getBrowserId(), ...options });
export const apiLoginTeacher = (username: string, password: string, rememberMe = false, options: LoginSessionOptions = {}) =>
  axios.post<any>(`${AUTH_API}/teacher/login`, { username, password, rememberMe, browserId: getBrowserId(), ...options });

// --- Token Refresh ---
export const apiRefreshToken = (refreshToken: string, deviceInfo?: string) =>
  axios.post<any>(`${AUTH_API}/refresh`, { refreshToken, deviceInfo });

// --- Session Management APIs ---
export const apiGetSessions = () => axios.get<any>(`${AUTH_API}/account/sessions`);
export const apiRevokeSession = (sessionId: number | string) => axios.delete<any>(`${AUTH_API}/account/sessions/${sessionId}`);
export const apiRevokeOtherSessions = () => axios.delete<any>(`${AUTH_API}/account/sessions/other`);

// --- 2FA Management APIs ---
export const apiGet2faStatus = () => axios.get<any>(`${AUTH_API}/2fa/status`);
export const apiInit2fa = () => axios.post<any>(`${AUTH_API}/2fa/init`, { purpose: 'STATUS2FA' });
export const apiConfirm2fa = (otpCode: string, enable: boolean, email: string) =>
  axios.post<any>(`${AUTH_API}/2fa/confirm`, { email, purpose: 'STATUS2FA', otpCode, is2faEnable: enable });
