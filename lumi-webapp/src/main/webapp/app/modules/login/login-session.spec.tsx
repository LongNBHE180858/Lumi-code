import React from 'react';
import axios from 'axios';
import { afterEach, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { Provider } from 'react-redux';
import { MemoryRouter } from 'react-router';
import getStore from 'app/config/store';
import { ACCESS_TOKEN_KEY, clearTokens, saveTokens } from 'app/shared/api/auth.api';
import { Storage } from 'react-jhipster';
import { Login } from './login';

afterEach(() => {
  clearTokens();
  vi.restoreAllMocks();
});

it('asks before signing out other devices and sends confirmation only after approval', async () => {
  const request = vi
    .spyOn(axios, 'post')
    .mockRejectedValueOnce({ isAxiosError: true, response: { status: 409, data: { message: 'OTHER_DEVICE_ACTIVE' } }, message: 'Conflict' })
    .mockResolvedValueOnce({ data: { data: {} } });

  render(
    <Provider store={getStore()}>
      <MemoryRouter>
        <Login />
      </MemoryRouter>
    </Provider>,
  );
  fireEvent.change(screen.getByLabelText(/Tên đăng nhập \/ Email/i), { target: { value: 'student' } });
  fireEvent.change(screen.getByLabelText(/^Mật khẩu/i), { target: { value: 'secret123' } });
  fireEvent.click(screen.getByRole('button', { name: 'Đăng nhập' }));

  expect(await screen.findByRole('dialog', { name: 'Tài khoản đang đăng nhập ở nơi khác' })).toBeTruthy();
  expect(request).toHaveBeenCalledTimes(1);
  fireEvent.click(screen.getByRole('button', { name: 'Đăng xuất nơi khác và tiếp tục' }));

  await waitFor(() => expect(request).toHaveBeenCalledTimes(2));
  expect(request.mock.calls[0][1]).not.toHaveProperty('terminateOtherSessions');
  expect(request.mock.calls[1][1]).toMatchObject({ terminateOtherSessions: true });
});

it('keeps the existing browser token when another login fails', async () => {
  saveTokens('existing-token', 'existing-refresh', true);
  vi.spyOn(axios, 'post').mockRejectedValueOnce({ isAxiosError: true, response: { status: 401 }, message: 'Wrong password' });
  render(
    <Provider store={getStore()}>
      <MemoryRouter>
        <Login />
      </MemoryRouter>
    </Provider>,
  );
  fireEvent.change(screen.getByLabelText(/Tên đăng nhập \/ Email/i), { target: { value: 'someone_else' } });
  fireEvent.change(screen.getByLabelText(/^Mật khẩu/i), { target: { value: 'wrong-password' } });
  fireEvent.click(screen.getByRole('button', { name: 'Đăng nhập' }));

  await waitFor(() => expect(screen.getByRole('alert')).toBeTruthy());
  expect(Storage.local.get(ACCESS_TOKEN_KEY)).toBe('existing-token');
});
