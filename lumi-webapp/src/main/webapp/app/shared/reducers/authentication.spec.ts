import { beforeEach, describe, expect, it, vi } from 'vitest';
import { Storage } from 'react-jhipster';

import { configureStore } from '@reduxjs/toolkit';
import axios from 'axios';

import { AUTHENTICATION_TOKEN_KEY } from 'app/shared/jhipster/constants';
import { clearTokens, getRefreshToken, saveTokens } from 'app/shared/api/auth.api';
import authentication, {
  authError,
  authenticate,
  clearAuth,
  clearAuthToken,
  clearAuthentication,
  getAccount,
  initialState,
  logout,
  logoutSession,
} from 'app/shared/reducers/authentication';

describe('Authentication reducer tests', () => {
  it('restores the current account in a new store when the shared access token has expired', async () => {
    const store = configureStore({ reducer: { authentication } });
    const account = { activated: true, login: 'student', authorities: ['ROLE_STUDENT'] };
    const unauthorized = Object.assign(new Error('Unauthorized'), { isAxiosError: true, response: { status: 401 } });
    const get = vi.spyOn(axios, 'get').mockRejectedValueOnce(unauthorized).mockResolvedValueOnce({ data: account });
    const post = vi
      .spyOn(axios, 'post')
      .mockResolvedValue({ data: { data: { access_token: 'new-access', refresh_token: 'new-refresh' } } });
    saveTokens('expired-access', 'shared-refresh');

    try {
      await store.dispatch(getAccount());
      expect(post).toHaveBeenCalledWith('api/auth/refresh', { refreshToken: 'shared-refresh', deviceInfo: undefined });
      expect(getRefreshToken()).toBe('new-refresh');
      expect(store.getState().authentication).toMatchObject({ isAuthenticated: true, sessionHasBeenFetched: true, account });
    } finally {
      get.mockRestore();
      post.mockRestore();
      clearTokens();
    }
  });

  function isAccountEmpty(state): boolean {
    return Object.keys(state.account).length === 0;
  }

  describe('Common tests', () => {
    it('should return the initial state', () => {
      const toTest = authentication(undefined, { type: '' });
      expect(toTest).toMatchObject({
        loading: false,
        isAuthenticated: false,
        errorMessage: null, // Errors returned from server side
        loginSuccess: false,
        loginError: false, // Errors returned from server side
        showModalLogin: false,
        redirectMessage: null,
      });
      expect(isAccountEmpty(toTest)).toBe(true);
    });
  });

  describe('Requests', () => {
    it('should detect a request', () => {
      expect(authentication(undefined, { type: authenticate.pending.type })).toMatchObject({
        loading: true,
      });
      expect(authentication(undefined, { type: getAccount.pending.type })).toMatchObject({
        loading: true,
      });
    });
  });

  describe('Success', () => {
    it('should detect a success on login', () => {
      const toTest = authentication(undefined, { type: authenticate.fulfilled.type });
      expect(toTest).toMatchObject({
        loading: false,
        loginError: false,
        loginSuccess: true,
        showModalLogin: false,
      });
    });

    it('should detect a success on get session and be authenticated', () => {
      const payload = { data: { activated: true } };
      const toTest = authentication(undefined, { type: getAccount.fulfilled.type, payload });
      expect(toTest).toMatchObject({
        isAuthenticated: true,
        loading: false,
        account: payload.data,
      });
    });

    it('should detect a success on get session and not be authenticated', () => {
      const payload = { data: { activated: false } };
      const toTest = authentication(undefined, { type: getAccount.fulfilled.type, payload });
      expect(toTest).toMatchObject({
        isAuthenticated: false,
        loading: false,
        account: payload.data,
      });
    });
  });

  describe('Failure', () => {
    it('should detect a failure on login', () => {
      const error = { message: 'Something happened.' };
      const toTest = authentication(undefined, { type: authenticate.rejected.type, error });

      expect(toTest).toMatchObject({
        errorMessage: error.message,
        showModalLogin: true,
        loginError: true,
      });
      expect(isAccountEmpty(toTest)).toBe(true);
    });

    it('should detect a failure', () => {
      const error = { message: 'Something happened.' };
      const toTest = authentication(undefined, { type: getAccount.rejected.type, error });

      expect(toTest).toMatchObject({
        loading: false,
        isAuthenticated: false,
        showModalLogin: true,
        errorMessage: error.message,
      });
      expect(isAccountEmpty(toTest)).toBe(true);
    });
  });

  describe('Other cases', () => {
    it('should properly reset the current state when a logout is requested', () => {
      const toTest = authentication(undefined, logoutSession());
      expect(toTest).toMatchObject({
        loading: false,
        isAuthenticated: false,
        loginSuccess: false,
        loginError: false,
        showModalLogin: true,
        errorMessage: null,
        redirectMessage: null,
      });
      expect(isAccountEmpty(toTest)).toBe(true);
    });

    it('should properly define an error message and change the current state to display the login modal', () => {
      const message = 'redirect me please';
      const toTest = authentication(undefined, authError(message));
      expect(toTest).toMatchObject({
        loading: false,
        isAuthenticated: false,
        loginSuccess: false,
        loginError: false,
        showModalLogin: true,
        errorMessage: null,
        redirectMessage: message,
      });
      expect(isAccountEmpty(toTest)).toBe(true);
    });

    it('should clear authentication', () => {
      const toTest = authentication({ ...initialState, isAuthenticated: true }, clearAuth());
      expect(toTest).toMatchObject({
        loading: false,
        showModalLogin: true,
        isAuthenticated: false,
      });
    });
  });

  describe('Actions', () => {
    let store;

    const resolvedObject = { value: 'whatever' };
    const getState = vi.fn();
    const dispatch = vi.fn();
    const extra = {};
    beforeEach(() => {
      store = configureStore({
        reducer: (state = [], action) => [...state, action],
      });
      axios.get = vi.fn().mockResolvedValue(resolvedObject);
    });

    it('dispatches GET_SESSION_PENDING and GET_SESSION_FULFILLED actions', async () => {
      const result = await getAccount()(dispatch, getState, extra);

      expect(dispatch).toHaveBeenCalledWith(
        expect.objectContaining({
          type: getAccount.pending.type,
          meta: expect.objectContaining({ requestStatus: 'pending' }),
        }),
      );
      expect(getAccount.fulfilled.match(result)).toBe(true);
    });

    it('dispatches LOGOUT actions', async () => {
      await store.dispatch(logout());
      expect(store.getState()).toEqual([expect.any(Object), expect.objectContaining(logoutSession())]);
    });

    it('dispatches CLEAR_AUTH actions', async () => {
      await store.dispatch(clearAuthentication('message'));
      expect(store.getState()).toEqual([expect.any(Object), expect.objectContaining(authError('message')), clearAuth()]);
    });

    it('dispatches LOGIN, GET_SESSION and SET_LOCALE success and request actions', async () => {
      const loginResponse = { headers: { authorization: 'auth' } };
      axios.post = vi.fn().mockResolvedValue(loginResponse);

      const result = await authenticate('test', 'test')(dispatch, getState, extra);

      expect(dispatch).toHaveBeenCalledWith(
        expect.objectContaining({
          type: authenticate.pending.type,
          meta: expect.objectContaining({ requestStatus: 'pending' }),
        }),
      );
      expect(authenticate.fulfilled.match(result)).toBe(true);
    });
  });
  describe('clearAuthToken', () => {
    it('clears the local token when rememberMe is false on clearAuthToken', () => {
      saveTokens('TestToken', 'refresh', false);
      expect(Storage.session.get(AUTHENTICATION_TOKEN_KEY)).toBeUndefined();
      expect(Storage.local.get(AUTHENTICATION_TOKEN_KEY)).toBe('TestToken');
      clearAuthToken();
      expect(Storage.session.get(AUTHENTICATION_TOKEN_KEY)).toBeUndefined();
      expect(Storage.local.get(AUTHENTICATION_TOKEN_KEY)).toBeUndefined();
    });
    it('clears the local storage token on clearAuthToken', () => {
      saveTokens('TestToken', 'refresh', true);
      expect(Storage.session.get(AUTHENTICATION_TOKEN_KEY)).toBeUndefined();
      expect(Storage.local.get(AUTHENTICATION_TOKEN_KEY)).toBe('TestToken');
      clearAuthToken();
      expect(Storage.session.get(AUTHENTICATION_TOKEN_KEY)).toBeUndefined();
      expect(Storage.local.get(AUTHENTICATION_TOKEN_KEY)).toBeUndefined();
    });
  });
});
