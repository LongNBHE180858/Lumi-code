import { describe, expect, it, vi } from 'vitest';

import axios from 'axios';
import { toast } from 'react-toastify';

import setupAxiosInterceptors from './axios-interceptor';

describe('Axios Interceptor', () => {
  describe('setupAxiosInterceptors', () => {
    const onUnauthenticated = vi.fn();
    setupAxiosInterceptors(onUnauthenticated);

    it('onRequestSuccess is called on fulfilled request', () => {
      expect((axios.interceptors.request as any).handlers[0].fulfilled({ data: 'foo', url: '/test' })).toMatchObject({
        data: 'foo',
      });
    });
    it('onResponseSuccess is called on fulfilled response', () => {
      expect((axios.interceptors.response as any).handlers[0].fulfilled({ data: 'foo' })).toEqual({ data: 'foo' });
    });
    it('onResponseError is called on rejected response', async () => {
      const toastSpy = vi.spyOn(toast, 'error').mockImplementation(() => '');
      const dispatchSpy = vi.spyOn(window, 'dispatchEvent');
      const rejectError = {
        response: {
          statusText: 'Unauthorized',
          status: 401,
          data: { message: 'Unauthorized' },
        },
        config: { url: 'api/classes' },
      };
      await expect((axios.interceptors.response as any).handlers[0].rejected(rejectError)).rejects.toEqual(rejectError);
      expect(onUnauthenticated).toHaveBeenCalledTimes(1);
      expect(toastSpy).toHaveBeenCalledWith('Vui lòng đăng nhập để tiếp tục.', { toastId: 'auth-required-401' });
      expect(dispatchSpy).toHaveBeenCalledWith(expect.objectContaining({ type: 'lumi:unauthorized' }));
      toastSpy.mockRestore();
      dispatchSpy.mockRestore();
    });

    it('does not show login-required toast or redirect for api/account check', async () => {
      const toastSpy = vi.spyOn(toast, 'error').mockImplementation(() => '');
      onUnauthenticated.mockClear();
      const rejectError = { response: { status: 401 }, config: { url: 'api/account' } };
      await expect((axios.interceptors.response as any).handlers[0].rejected(rejectError)).rejects.toEqual(rejectError);
      expect(onUnauthenticated).not.toHaveBeenCalled();
      expect(toastSpy).not.toHaveBeenCalled();
      toastSpy.mockRestore();
    });

    it('does not clear the current session for a failed login attempt', async () => {
      const rejectError = { response: { status: 401 }, config: { url: 'api/auth/login' } };
      await expect((axios.interceptors.response as any).handlers[0].rejected(rejectError)).rejects.toEqual(rejectError);
      expect(onUnauthenticated).not.toHaveBeenCalled();
    });
  });
});
