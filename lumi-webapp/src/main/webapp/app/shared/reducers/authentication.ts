import { Storage } from 'react-jhipster';
import { createAsyncThunk, createSlice, type PayloadAction } from '@reduxjs/toolkit';
import { AxiosResponse, isAxiosError } from 'axios';
import { AppThunk } from 'app/config/store';
import { AUTHENTICATION_TOKEN_KEY } from 'app/shared/jhipster/constants';
import { setLocale } from 'app/shared/reducers/locale';

import {
  REFRESH_TOKEN_KEY,
  saveTokens,
  clearTokens,
  getAccessToken,
  getRefreshToken,
  apiLogout,
  apiLogin,
  apiLogin2fa,
  apiLoginStudent,
  apiLoginTeacher,
  apiRefreshToken,
  apiGetAccount,
  apiGetSessions,
  apiRevokeSession,
  apiRevokeOtherSessions,
  type LoginSessionOptions,
} from 'app/shared/api/auth.api';
import { serializeAxiosError } from './reducer.utils';

export const initialState = {
  loading: false,
  isAuthenticated: false,
  loginSuccess: false,
  loginError: false, // Errors returned from server side
  showModalLogin: false,
  account: {} as any,
  errorMessage: null as unknown as string, // Errors returned from server side
  redirectMessage: null as unknown as string,
  sessionHasBeenFetched: false,
  logoutUrl: null as unknown as string,
  sessions: [] as any[],
  twoFactorRequired: false,
  twoFactorEmail: null as string | null,
  twoFactorChallengeId: null as string | null,
};

export type AuthenticationState = Readonly<typeof initialState>;

// Actions

export const getSession = (): AppThunk<Promise<void>> => async (dispatch, getState) => {
  await dispatch(getAccount());

  const { account } = getState().authentication;
  if (account?.langKey) {
    const langKey = Storage.session.get('locale', account.langKey);
    await dispatch(setLocale(langKey));
  }
};

export const getAccount = createAsyncThunk(
  'authentication/get_account',
  async () => {
    const accessToken = getAccessToken();
    try {
      return await apiGetAccount();
    } catch (error) {
      if (!isAxiosError(error) || error.response?.status !== 401) throw error;

      const restoreSession = async () => {
        // Another tab may have already rotated the tokens while this request was in flight.
        if (getAccessToken() !== accessToken && getAccessToken()) return apiGetAccount();

        const refreshToken = getRefreshToken();
        if (!refreshToken) throw error;

        const response = await apiRefreshToken(refreshToken);
        const data = response.data?.data;
        // A logout or a new login in another tab takes precedence over this refresh.
        if (getRefreshToken() === refreshToken && getAccessToken() === accessToken && data?.access_token) {
          saveTokens(data.access_token, data.refresh_token ?? refreshToken);
        }
        return apiGetAccount();
      };

      // The server invalidates a refresh token as soon as it is used.
      return navigator.locks ? navigator.locks.request('lumi-auth-refresh', restoreSession) : restoreSession();
    }
  },
  { serializeError: serializeAxiosError },
);

interface IAuthParams {
  username: string;
  password: string;
  rememberMe?: boolean;
  options?: LoginSessionOptions;
}

export const authenticate = createAsyncThunk(
  'authentication/login',
  async (auth: IAuthParams) => apiLogin(auth.username, auth.password, auth.rememberMe, auth.options),
  {
    serializeError: serializeAxiosError,
  },
);

export const authenticateStudent = createAsyncThunk(
  'authentication/login_student',
  async (auth: IAuthParams) => apiLoginStudent(auth.username, auth.password, auth.rememberMe, auth.options),
  {
    serializeError: serializeAxiosError,
  },
);

export const authenticateTeacher = createAsyncThunk(
  'authentication/login_teacher',
  async (auth: IAuthParams) => apiLoginTeacher(auth.username, auth.password, auth.rememberMe, auth.options),
  {
    serializeError: serializeAxiosError,
  },
);

export const authenticate2fa = createAsyncThunk(
  'authentication/login_2fa',
  async ({ challengeId, otpCode, options }: { challengeId: string; otpCode: string; options?: LoginSessionOptions }) =>
    apiLogin2fa(challengeId, otpCode, options),
  {
    serializeError: serializeAxiosError,
  },
);

export const login2fa: (
  challengeId: string,
  otpCode: string,
  rememberMe?: boolean,
  options?: LoginSessionOptions,
) => AppThunk<Promise<any>> =
  (challengeId, otpCode, rememberMe = false, options = {}) =>
  async dispatch => {
    const response = (await dispatch(authenticate2fa({ challengeId, otpCode, options })).unwrap()) as AxiosResponse;
    const data = response?.data?.data;
    if (!data?.access_token) throw new Error('Không nhận được access token sau khi xác thực 2FA.');
    saveTokens(data.access_token, data.refresh_token ?? '', rememberMe);
    dispatch(AuthenticationSlice.actions.resetTwoFactor());
    dispatch(getSession());
    return data;
  };

export const login: (username: string, password: string, rememberMe?: boolean, options?: LoginSessionOptions) => AppThunk<Promise<any>> =
  (username, password, rememberMe = false, options = {}) =>
  async dispatch => {
    const response = (await dispatch(authenticate({ username, password, rememberMe, options })).unwrap()) as AxiosResponse;
    const data = response?.data?.data;
    if (data?.access_token) {
      saveTokens(data.access_token, data.refresh_token ?? '', rememberMe);
      dispatch(getSession());
    }
    return data;
  };

export const loginStudent: (
  username: string,
  password: string,
  rememberMe?: boolean,
  options?: LoginSessionOptions,
) => AppThunk<Promise<any>> =
  (username, password, rememberMe = false, options = {}) =>
  async dispatch => {
    const response = (await dispatch(authenticateStudent({ username, password, rememberMe, options })).unwrap()) as AxiosResponse;
    const data = response?.data?.data;
    if (data?.access_token) {
      saveTokens(data.access_token, data.refresh_token ?? '', rememberMe);
      dispatch(getSession());
    }
    return data;
  };

export const loginTeacher: (
  username: string,
  password: string,
  rememberMe?: boolean,
  options?: LoginSessionOptions,
) => AppThunk<Promise<any>> =
  (username, password, rememberMe = false, options = {}) =>
  async dispatch => {
    const response = (await dispatch(authenticateTeacher({ username, password, rememberMe, options })).unwrap()) as AxiosResponse;
    const data = response?.data?.data;
    if (data?.access_token) {
      saveTokens(data.access_token, data.refresh_token ?? '', rememberMe);
      dispatch(getSession());
    }
    return data;
  };

export const refreshSession = (): AppThunk => async dispatch => {
  const refreshToken = getRefreshToken();
  if (refreshToken) {
    try {
      const rememberMe = Boolean(Storage.local.get(REFRESH_TOKEN_KEY));
      const res = await apiRefreshToken(refreshToken);
      const data = res.data?.data;
      if (data?.access_token) {
        saveTokens(data.access_token, data.refresh_token ?? refreshToken, rememberMe);
        dispatch(getSession());
      }
    } catch {
      clearTokens();
      dispatch(logoutSession());
    }
  }
};

export const getActiveSessions = createAsyncThunk('authentication/get_sessions', async () => apiGetSessions(), {
  serializeError: serializeAxiosError,
});

export const revokeSessionThunk = createAsyncThunk(
  'authentication/revoke_session',
  async (sessionId: number | string) => {
    await apiRevokeSession(sessionId);
    return sessionId;
  },
  { serializeError: serializeAxiosError },
);

export const revokeOtherSessionsThunk = createAsyncThunk(
  'authentication/revoke_other_sessions',
  async () => {
    await apiRevokeOtherSessions();
  },
  { serializeError: serializeAxiosError },
);

export const clearAuthToken = () => {
  if (Storage.local.get(AUTHENTICATION_TOKEN_KEY)) {
    Storage.local.remove(AUTHENTICATION_TOKEN_KEY);
  }
  if (Storage.session.get(AUTHENTICATION_TOKEN_KEY)) {
    Storage.session.remove(AUTHENTICATION_TOKEN_KEY);
  }
};

export const logout: () => AppThunk = () => dispatch => {
  clearTokens();
  clearAuthToken();
  dispatch(logoutSession());
};

export const logoutWithApi = (): AppThunk => async dispatch => {
  const refreshToken = getRefreshToken();
  if (refreshToken) {
    try {
      await apiLogout(refreshToken);
    } catch {
      /**/
    }
  }
  clearTokens();
  clearAuthToken();
  dispatch(logoutSession());
};

export const clearAuthentication = messageKey => dispatch => {
  clearTokens();
  clearAuthToken();
  dispatch(authError(messageKey));
  dispatch(clearAuth());
};

export const AuthenticationSlice = createSlice({
  name: 'authentication',
  initialState,
  reducers: {
    updateAccountAvatar(state, action: PayloadAction<{ accountId: number; imageUrl: string }>) {
      if (state.isAuthenticated && state.account.id === action.payload.accountId) {
        state.account.imageUrl = action.payload.imageUrl;
      }
    },
    logoutSession() {
      return {
        ...initialState,
        showModalLogin: true,
      };
    },
    authError(state, action) {
      return {
        ...state,
        showModalLogin: true,
        redirectMessage: action.payload,
      };
    },
    clearAuth(state) {
      return {
        ...state,
        loading: false,
        showModalLogin: true,
        isAuthenticated: false,
      };
    },
    resetTwoFactor(state) {
      state.twoFactorRequired = false;
      state.twoFactorEmail = null;
      state.twoFactorChallengeId = null;
    },
  },
  extraReducers(builder) {
    builder
      .addCase(authenticate.rejected, (state, action) => ({
        ...initialState,
        errorMessage: action.error.message!,
        showModalLogin: true,
        loginError: !(isAxiosError(action.error) && action.error.response?.status === 409),
      }))
      .addCase(authenticate.fulfilled, (state, action) => {
        const data = action.payload?.data?.data;
        return {
          ...state,
          loading: false,
          loginError: false,
          showModalLogin: false,
          loginSuccess: !data?.is_2fa_required,
          twoFactorRequired: Boolean(data?.is_2fa_required),
          twoFactorEmail: data?.email ?? null,
          twoFactorChallengeId: data?.challenge_id ?? null,
        };
      })
      .addCase(getAccount.rejected, (state, action) => ({
        ...state,
        loading: false,
        isAuthenticated: false,
        sessionHasBeenFetched: true,
        showModalLogin: true,
        errorMessage: action.error.message!,
      }))
      .addCase(getAccount.fulfilled, (state, action) => {
        const isAuthenticated = action.payload?.data?.activated;
        return {
          ...state,
          isAuthenticated,
          loading: false,
          sessionHasBeenFetched: true,
          account: action.payload.data,
        };
      })
      .addCase(authenticate.pending, state => {
        state.loading = true;
      })
      .addCase(authenticateStudent.pending, state => {
        state.loading = true;
      })
      .addCase(authenticateTeacher.pending, state => {
        state.loading = true;
      })
      .addCase(authenticate2fa.pending, state => {
        state.loading = true;
        state.loginError = false;
        state.errorMessage = null as unknown as string;
      })
      .addCase(authenticateStudent.rejected, (state, action) => ({
        ...initialState,
        errorMessage: action.error.message!,
        showModalLogin: true,
        loginError: !(isAxiosError(action.error) && action.error.response?.status === 409),
      }))
      .addCase(authenticateTeacher.rejected, (state, action) => ({
        ...initialState,
        errorMessage: action.error.message!,
        showModalLogin: true,
        loginError: !(isAxiosError(action.error) && action.error.response?.status === 409),
      }))
      .addCase(authenticate2fa.rejected, (state, action) => ({
        ...state,
        loading: false,
        loginError: true,
        errorMessage: action.error.message!,
      }))
      .addCase(authenticateStudent.fulfilled, (state, action) => {
        const data = action.payload?.data?.data;
        return {
          ...state,
          loading: false,
          loginError: false,
          showModalLogin: false,
          loginSuccess: !data?.is_2fa_required,
          twoFactorRequired: Boolean(data?.is_2fa_required),
          twoFactorEmail: data?.email ?? null,
          twoFactorChallengeId: data?.challenge_id ?? null,
        };
      })
      .addCase(authenticateTeacher.fulfilled, (state, action) => {
        const data = action.payload?.data?.data;
        return {
          ...state,
          loading: false,
          loginError: false,
          showModalLogin: false,
          loginSuccess: !data?.is_2fa_required,
          twoFactorRequired: Boolean(data?.is_2fa_required),
          twoFactorEmail: data?.email ?? null,
          twoFactorChallengeId: data?.challenge_id ?? null,
        };
      })
      .addCase(authenticate2fa.fulfilled, state => ({
        ...state,
        loading: false,
        loginError: false,
        showModalLogin: false,
        loginSuccess: true,
        twoFactorRequired: false,
      }))
      .addCase(getAccount.pending, state => {
        state.loading = true;
      })
      .addCase(getActiveSessions.fulfilled, (state, action) => {
        state.sessions = Array.isArray(action.payload?.data) ? action.payload.data : [];
      })
      .addCase(revokeSessionThunk.fulfilled, (state, action) => {
        state.sessions = state.sessions.filter(s => s.id !== action.payload);
      })
      .addCase(revokeOtherSessionsThunk.fulfilled, state => {
        state.sessions = state.sessions.filter(s => s.isCurrent);
      });
  },
});

export const { logoutSession, authError, clearAuth, resetTwoFactor, updateAccountAvatar } = AuthenticationSlice.actions;

// Reducer
export default AuthenticationSlice.reducer;
