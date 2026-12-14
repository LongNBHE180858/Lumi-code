import React from 'react';
import type { AxiosResponse } from 'axios';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';

import TaxVerificationSection from './tax-verification-section';
import {
  teacherTaxVerificationsApi,
  type AdminRevealedTaxVerification,
  type AdminTaxVerificationItem,
} from '../instructor-applications-api';

beforeEach(() => {
  vi.clearAllMocks();
});

afterEach(cleanup);

it('masks PII in the list by default and reveals full CCCD/STK, tax lookup link, and VietQR in the admin modal', async () => {
  const sampleItem: AdminTaxVerificationItem = {
    id: 21,
    userId: 10,
    login: 'binhnt09_instructor',
    fullName: 'BinhNT09 Ngô',
    email: 'binhnt@fpt.edu.vn',
    phoneNumber: '0323456789',
    status: 'PENDING',
    maskedNationalId: '********1024',
    maskedTaxId: '********1024',
    bankCode: 'MB',
    bankName: 'MBBank - Ngân hàng TMCP Quân đội',
    maskedBankAccount: '******3494',
    accountHolderName: 'NGO THANH BINH',
    consentAcceptedAt: '2026-12-01T00:00:00Z',
    consentPolicyVersion: 'PDPD-2026.1',
    submittedAt: '2026-12-01T00:00:00Z',
    reviewedAt: null,
    approvedAt: null,
    reviewedByLogin: null,
    rejectionReason: null,
  };

  vi.spyOn(teacherTaxVerificationsApi, 'list').mockResolvedValue({
    data: [sampleItem],
    headers: { 'x-total-count': '1' },
  } as unknown as AxiosResponse<AdminTaxVerificationItem[]>);

  const revealSpy = vi.spyOn(teacherTaxVerificationsApi, 'reveal').mockResolvedValue({
    data: {
      id: 21,
      nationalId: '001095001024',
      taxId: '001095001024',
      bankCode: 'MB',
      bankName: 'MBBank - Ngân hàng TMCP Quân đội',
      bankAccount: '0323453494',
      accountHolderName: 'NGO THANH BINH',
      vietQrImageUrl: 'https://img.vietqr.io/image/MB-0323453494-compact2.png?accountName=NGO%20THANH%20BINH',
      taxPortalLookupUrl: 'https://tracuunnt.gdt.gov.vn/tcnnt/mstcn.jsp',
    },
  } as unknown as AxiosResponse<AdminRevealedTaxVerification>);

  const approveSpy = vi.spyOn(teacherTaxVerificationsApi, 'approve').mockResolvedValue({
    data: { ...sampleItem, status: 'APPROVED' },
  } as unknown as AxiosResponse<AdminTaxVerificationItem>);

  render(<TaxVerificationSection query="" externalRefreshKey={0} />);

  expect(await screen.findByText('BinhNT09 Ngô')).toBeTruthy();
  expect(screen.getByText(/CCCD: \*\*\*\*\*\*\*\*1024/)).toBeTruthy();

  fireEvent.click(screen.getByRole('button', { name: 'Phê duyệt' }));

  expect(screen.getAllByText('********1024').length).toBeGreaterThanOrEqual(1);

  fireEvent.click(screen.getByRole('button', { name: /Hiện thông tin gốc & QR đối chiếu/ }));
  await waitFor(() => expect(revealSpy).toHaveBeenCalledWith(21));

  expect(await screen.findAllByText('001095001024')).toHaveLength(2);
  expect(screen.getByText('0323453494')).toBeTruthy();

  const taxPortalLink = screen.getByRole('link', { name: /Tra cứu trên Tổng cục Thuế/ });
  expect(taxPortalLink.getAttribute('href')).toBe('https://tracuunnt.gdt.gov.vn/tcnnt/mstcn.jsp');

  const qrImg = screen.getByAltText('Mã VietQR tài khoản 0323453494') as HTMLImageElement;
  expect(qrImg.src).toContain('img.vietqr.io/image/MB-0323453494-compact2.png');

  fireEvent.click(screen.getByRole('button', { name: 'Xác nhận phê duyệt' }));
  await waitFor(() => expect(approveSpy).toHaveBeenCalledWith(21));
});
