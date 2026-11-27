import React from 'react';
import { configureStore } from '@reduxjs/toolkit';
import axios from 'axios';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { Provider } from 'react-redux';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { Authority } from 'app/shared/jhipster/constants';

import UserManagementCreate from './user-management-create';
import userManagement from './user-management.reducer';

describe('Admin account creation', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.spyOn(axios, 'get').mockImplementation((url: string) => {
      if (url === 'api/admin/roles') {
        return Promise.resolve({ data: [Authority.STUDENT, Authority.INSTRUCTOR] });
      }
      return Promise.resolve({ data: [], headers: { 'x-total-count': '0' } });
    });
    vi.spyOn(axios, 'post').mockResolvedValue({ data: { login: 'instructor-test' } });
  });

  const renderForm = () => {
    const store = configureStore({ reducer: { userManagement } });
    render(
      <Provider store={store}>
        <MemoryRouter>
          <UserManagementCreate />
        </MemoryRouter>
      </Provider>,
    );
  };

  it('keeps the selected role and shows the matching fields when switching roles', async () => {
    renderForm();
    const role = document.getElementById('businessRole') as HTMLSelectElement;
    await waitFor(() => expect(role.querySelectorAll('option').length).toBe(2));

    fireEvent.change(role, { target: { value: Authority.INSTRUCTOR } });
    expect((role as HTMLSelectElement).value).toBe(Authority.INSTRUCTOR);
    expect(screen.getByText('Hồ sơ giảng viên')).toBeTruthy();
    expect(document.getElementById('instructorPhoneNumber')).toBeTruthy();

    fireEvent.change(role, { target: { value: Authority.STUDENT } });
    expect((role as HTMLSelectElement).value).toBe(Authority.STUDENT);
    expect(screen.queryByText('Hồ sơ giảng viên')).toBeNull();
    expect(document.getElementById('instructorPhoneNumber')).toBeNull();
  });

  it('submits the instructor fields with the selected role', async () => {
    renderForm();
    const role = document.getElementById('businessRole') as HTMLSelectElement;
    await waitFor(() => expect(role.querySelectorAll('option').length).toBe(2));

    fireEvent.change(document.getElementById('login') as HTMLElement, { target: { value: 'instructor-test' } });
    fireEvent.change(document.getElementById('firstName') as HTMLElement, { target: { value: 'Demo' } });
    fireEvent.change(document.getElementById('lastName') as HTMLElement, { target: { value: 'Teacher' } });
    fireEvent.change(document.getElementById('email') as HTMLElement, { target: { value: 'teacher@example.com' } });
    fireEvent.change(role, { target: { value: Authority.INSTRUCTOR } });
    fireEvent.change(document.getElementById('instructorPhoneNumber') as HTMLElement, { target: { value: '0901234567' } });
    fireEvent.change(document.getElementById('instructorBirthDate') as HTMLElement, { target: { value: '1990-01-01' } });
    fireEvent.change(document.getElementById('instructorGradeLevel') as HTMLElement, { target: { value: '6' } });
    fireEvent.click(document.querySelector('[data-cy="entityCreateSaveButton"]') as HTMLElement);

    await waitFor(() =>
      expect(axios.post).toHaveBeenCalledWith(
        'api/admin/users',
        expect.objectContaining({
          authorities: [Authority.USER, Authority.INSTRUCTOR],
          instructorProfile: expect.objectContaining({
            phoneNumber: '0901234567',
            birthDate: '1990-01-01',
            gradeLevel: 6,
          }),
        }),
      ),
    );
  });
});
