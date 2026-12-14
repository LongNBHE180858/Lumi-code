import React from 'react';
import { MemoryRouter } from 'react-router';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';

import InstructorTaxBankCard from './instructor-tax-bank-card';
import * as profileApi from './profile.api';
import * as banksApi from 'app/modules/finance/banks';

vi.mock('./instructor-tax-bank-card.scss', () => ({}));
vi.mock('react-toastify', () => ({ toast: { success: vi.fn(), error: vi.fn(), info: vi.fn() } }));

beforeEach(() => {
  vi.clearAllMocks();
  vi.spyOn(banksApi, 'loadBanks').mockResolvedValue(banksApi.getFallbackBanks());
});

afterEach(cleanup);

it('allows custom bank account holder name independent of registered account name', async () => {
  vi.spyOn(profileApi, 'getMyTaxVerification').mockResolvedValue({
    id: null,
    status: 'UNVERIFIED',
    hasExistingProfile: false,
    maskedNationalId: null,
    maskedTaxId: null,
    bankCode: null,
    bankName: null,
    maskedBankAccount: null,
    accountHolderName: null,
    registeredFullName: 'BinhNT09 Ngô',
    bankLookupEnabled: false,
    consentAcceptedAt: null,
    consentPolicyVersion: 'PDPD-2026.1',
    submittedAt: null,
    reviewedAt: null,
    approvedAt: null,
    rejectionReason: null,
  });

  const upsertSpy = vi.spyOn(profileApi, 'upsertMyTaxVerification').mockResolvedValue({
    id: 11,
    status: 'PENDING',
    hasExistingProfile: true,
    maskedNationalId: '********1024',
    maskedTaxId: '********1024',
    bankCode: 'MB',
    bankName: 'MBBank - Ngân hàng TMCP Quân đội',
    maskedBankAccount: '******3494',
    accountHolderName: 'NGO THANH BINH',
    registeredFullName: 'BinhNT09 Ngô',
    bankLookupEnabled: false,
    consentAcceptedAt: '2026-12-01T00:00:00Z',
    consentPolicyVersion: 'PDPD-2026.1',
    submittedAt: '2026-12-01T00:00:00Z',
    reviewedAt: null,
    approvedAt: null,
    rejectionReason: null,
  });

  render(
    <MemoryRouter initialEntries={['/account/settings?returnCourseId=7#tax-bank-verification']}>
      <InstructorTaxBankCard />
    </MemoryRouter>,
  );

  await screen.findByLabelText(/Số CCCD \/ Định danh cá nhân/);
  expect(screen.queryByLabelText(/Họ và tên trên CCCD/)).toBeNull();
  expect(screen.getByRole('link', { name: /Quay lại khóa học đang soạn/ }).getAttribute('href')).toBe('/instructor/courses/7/builder');
  expect(screen.queryByRole('button', { name: /Đối chiếu/ })).toBeNull();

  const submitBtn = screen.getByRole('button', { name: 'Lưu & Gửi xác minh hồ sơ' }) as HTMLButtonElement;
  const consentCheckbox = screen.getByLabelText(/chấp nhận cung cấp Số CCCD, Mã số thuế cá nhân/i) as HTMLInputElement;

  expect(consentCheckbox.checked).toBe(false);
  expect(submitBtn.disabled).toBe(true);

  fireEvent.change(screen.getByLabelText(/Số CCCD \/ Định danh cá nhân/), { target: { value: '001095001024' } });
  const bankInput = screen.getByLabelText(/Ngân hàng nhận doanh thu/);
  fireEvent.focus(bankInput);
  fireEvent.change(bankInput, { target: { value: 'MBBank' } });
  fireEvent.click(await screen.findByRole('option', { name: /MBBank/ }));
  fireEvent.change(screen.getByLabelText(/Số tài khoản ngân hàng/), { target: { value: '0323453494' } });
  fireEvent.change(screen.getByLabelText(/Tên chủ tài khoản ngân hàng/), { target: { value: 'Ngô Thanh Bình' } });

  fireEvent.click(consentCheckbox);
  expect(submitBtn.disabled).toBe(false);

  fireEvent.click(submitBtn);

  await waitFor(() => expect(upsertSpy).toHaveBeenCalledOnce());
  expect(upsertSpy).toHaveBeenCalledWith(
    expect.objectContaining({
      nationalId: '001095001024',
      taxId: '001095001024',
      bankCode: 'MB',
      bankAccount: '0323453494',
      accountHolderName: 'NGO THANH BINH',
      consentAccepted: true,
      policyVersion: 'PDPD-2026.1',
    }),
  );
  expect(await screen.findAllByText('********1024')).toHaveLength(2);
});

it('reveals unmasked values to the owner and requires 2FA OTP when editing an already saved profile', async () => {
  vi.spyOn(profileApi, 'getMyTaxVerification').mockResolvedValue({
    id: 11,
    status: 'APPROVED',
    hasExistingProfile: true,
    maskedNationalId: '********1024',
    maskedTaxId: '********1024',
    bankCode: 'MB',
    bankName: 'MBBank',
    maskedBankAccount: '******3494',
    accountHolderName: 'NGO THANH BINH',
    registeredFullName: 'BinhNT09 Ngô',
    bankLookupEnabled: false,
    consentAcceptedAt: '2026-12-01T00:00:00Z',
    consentPolicyVersion: 'PDPD-2026.1',
    submittedAt: '2026-12-01T00:00:00Z',
    reviewedAt: '2026-12-01T01:00:00Z',
    approvedAt: '2026-12-01T01:00:00Z',
    rejectionReason: null,
  });
  const revealSpy = vi.spyOn(profileApi, 'revealMyTaxVerification').mockResolvedValue({
    id: 11,
    nationalId: '001095001024',
    taxId: '001095001024',
    bankCode: 'MB',
    bankName: 'MBBank',
    bankAccount: '0323453494',
    accountHolderName: 'NGO THANH BINH',
    vietQrImageUrl: 'https://img.vietqr.io/image/MB-0323453494-compact2.png',
    taxPortalLookupUrl: 'https://tracuunnt.gdt.gov.vn/tcnnt/mstcn.jsp',
  });
  const sendOtpSpy = vi.spyOn(profileApi, 'sendTaxVerificationOtp').mockResolvedValue({
    message: 'Đã gửi OTP',
    cooldownSeconds: 60,
  });
  const upsertSpy = vi.spyOn(profileApi, 'upsertMyTaxVerification').mockResolvedValue({
    id: 11,
    status: 'PENDING',
    hasExistingProfile: true,
    maskedNationalId: '********9999',
    maskedTaxId: '********9999',
    bankCode: 'MB',
    bankName: 'MBBank',
    maskedBankAccount: '******8888',
    accountHolderName: 'NGO THANH BINH',
    registeredFullName: 'BinhNT09 Ngô',
    bankLookupEnabled: false,
    consentAcceptedAt: '2026-12-01T02:00:00Z',
    consentPolicyVersion: 'PDPD-2026.1',
    submittedAt: '2026-12-01T02:00:00Z',
    reviewedAt: null,
    approvedAt: null,
    rejectionReason: null,
  });

  render(
    <MemoryRouter initialEntries={['/account/settings']}>
      <InstructorTaxBankCard />
    </MemoryRouter>,
  );

  fireEvent.click(await screen.findByRole('button', { name: /Hiện thông tin gốc/ }));
  await waitFor(() => expect(revealSpy).toHaveBeenCalledOnce());
  expect(await screen.findAllByText('001095001024')).toHaveLength(2);
  expect(screen.getByText('0323453494')).toBeTruthy();

  fireEvent.click(screen.getByRole('button', { name: /Cập nhật lại CCCD \/ MST \/ Ngân hàng/ }));

  fireEvent.change(screen.getByLabelText(/Số CCCD \/ Định danh cá nhân/), { target: { value: '001095019999' } });
  fireEvent.change(screen.getByLabelText(/Số tài khoản ngân hàng/), { target: { value: '1029388888' } });
  fireEvent.click(screen.getByLabelText(/chấp nhận cung cấp Số CCCD, Mã số thuế cá nhân/i));

  fireEvent.click(screen.getByRole('button', { name: 'Lưu & Gửi xác minh hồ sơ' }));
  expect(await screen.findByText(/Vui lòng nhập mã OTP 6 chữ số/)).toBeTruthy();
  expect(upsertSpy).not.toHaveBeenCalled();

  fireEvent.click(screen.getByRole('button', { name: 'Gửi mã OTP qua Email' }));
  await waitFor(() => expect(sendOtpSpy).toHaveBeenCalledOnce());

  fireEvent.change(screen.getByLabelText('Mã OTP xác thực 2FA'), { target: { value: '123456' } });
  fireEvent.click(screen.getByRole('button', { name: 'Lưu & Gửi xác minh hồ sơ' }));

  await waitFor(() => expect(upsertSpy).toHaveBeenCalledOnce());
  expect(upsertSpy).toHaveBeenCalledWith(expect.objectContaining({ otpCode: '123456' }));
});
