import React from 'react';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import AdminTaxRemittances from './admin-tax-remittances';
import { financeApi, type TaxRecordView } from './finance-api';

vi.mock('app/modules/administration/layout/admin-layout', () => ({
  default: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));
vi.mock('app/shared/util/use-body-scroll-lock', () => ({ useBodyScrollLock: vi.fn() }));
vi.mock('./finance-api', async importOriginal => {
  const actual = await importOriginal<typeof import('./finance-api')>();
  return { ...actual, financeApi: { ...actual.financeApi, adminTaxes: vi.fn(), recordTaxRemittance: vi.fn() } };
});

const record: TaxRecordView = {
  orderId: 12,
  instructorLogin: 'teacher',
  paidAt: '2026-12-01T00:00:00Z',
  paidAmount: 1000000,
  platformFee: 200000,
  instructorBeforeTax: 800000,
  instructorVat: 50000,
  instructorPit: 20000,
  withheldTax: 70000,
  refundedTax: 0,
  remainingTax: 70000,
  remittedTax: 0,
  remittanceStatus: 'HELD',
  remittedAt: null,
  remittanceReference: null,
  remittanceDocument: null,
};

beforeEach(() => {
  vi.mocked(financeApi.adminTaxes).mockResolvedValue({ items: [record], total: 1 });
  vi.mocked(financeApi.recordTaxRemittance).mockResolvedValue({ ...record, remittedTax: 70000, remittanceStatus: 'REMITTED' });
});
afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it('shows held tax and records a manual remittance with a document reference', async () => {
  render(
    <MemoryRouter>
      <AdminTaxRemittances />
    </MemoryRouter>,
  );
  expect(await screen.findByText('teacher')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Ghi nhận nộp' }));
  const dialog = screen.getByRole('dialog');
  fireEvent.change(screen.getByLabelText(/Mã giao dịch/), { target: { value: 'TAX-123' } });
  fireEvent.change(screen.getByLabelText(/Mã hoặc liên kết chứng từ/), { target: { value: 'Chung-tu-123' } });
  fireEvent.submit(dialog.querySelector('form')!);
  await waitFor(() =>
    expect(financeApi.recordTaxRemittance).toHaveBeenCalledWith(
      12,
      expect.objectContaining({ amount: 70000, reference: 'TAX-123', documentReference: 'Chung-tu-123' }),
    ),
  );
});

it('requires every field and rejects dates before payment or in the future', async () => {
  render(
    <MemoryRouter>
      <AdminTaxRemittances />
    </MemoryRouter>,
  );
  expect(await screen.findByText('teacher')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Ghi nhận nộp' }));
  const dialog = screen.getByRole('dialog');
  expect(dialog.querySelectorAll('.admin-finance-dialog-field-label [aria-hidden="true"]')).toHaveLength(4);
  fireEvent.change(screen.getByLabelText(/Ngày nộp/), { target: { value: '2026-11-30T00:00:00' } });
  fireEvent.submit(dialog.querySelector('form')!);
  expect(screen.getByText('Ngày nộp không được trước ngày thanh toán của đơn.')).toBeTruthy();
  expect(screen.getByText('Nhập mã giao dịch.')).toBeTruthy();
  expect(screen.getByText('Nhập mã hoặc liên kết chứng từ.')).toBeTruthy();
  expect(financeApi.recordTaxRemittance).not.toHaveBeenCalled();

  const tomorrow = new Date(Date.now() + 86400000);
  const futureLocal = new Date(tomorrow.getTime() - tomorrow.getTimezoneOffset() * 60000).toISOString().slice(0, 19);
  fireEvent.change(screen.getByLabelText(/Ngày nộp/), { target: { value: futureLocal } });
  expect(screen.getByText('Ngày nộp không được ở tương lai.')).toBeTruthy();
});

it('rejects an amount above the outstanding tax', async () => {
  render(
    <MemoryRouter>
      <AdminTaxRemittances />
    </MemoryRouter>,
  );
  expect(await screen.findByText('teacher')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Ghi nhận nộp' }));
  const dialog = screen.getByRole('dialog');
  fireEvent.change(screen.getByLabelText(/Số tiền thực tế đã nộp/), { target: { value: '70001' } });
  fireEvent.submit(dialog.querySelector('form')!);
  expect(screen.getByText('Số tiền không được vượt 70.000 ₫.')).toBeTruthy();
  expect(financeApi.recordTaxRemittance).not.toHaveBeenCalled();
});

it('calculates overpayment after a refund and records a positive recovered amount', async () => {
  vi.mocked(financeApi.adminTaxes).mockResolvedValue({
    items: [{ ...record, refundedTax: 56000, remainingTax: 14000, remittedTax: 70000, remittanceStatus: 'ADJUSTMENT_REQUIRED' }],
    total: 1,
  });
  render(
    <MemoryRouter>
      <AdminTaxRemittances />
    </MemoryRouter>,
  );
  expect(await screen.findByText('Nộp thừa 56.000 ₫')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Xử lý nộp thừa' }));
  expect(screen.getByLabelText(/Số tiền đã được hoàn hoặc bù trừ/).getAttribute('value')).toBe('56000');
  fireEvent.change(screen.getByLabelText(/Mã giao dịch/), { target: { value: 'RECOVERY-123' } });
  fireEvent.change(screen.getByLabelText(/Mã hoặc liên kết chứng từ/), { target: { value: 'PROOF-123' } });
  fireEvent.submit(screen.getByRole('dialog').querySelector('form')!);
  await waitFor(() => expect(financeApi.recordTaxRemittance).toHaveBeenCalledWith(12, expect.objectContaining({ amount: -56000 })));
});

it('does not offer remittance during the refund window', async () => {
  vi.mocked(financeApi.adminTaxes).mockResolvedValue({ items: [{ ...record, remittanceStatus: 'WAITING_PERIOD' }], total: 1 });
  render(
    <MemoryRouter>
      <AdminTaxRemittances />
    </MemoryRouter>,
  );
  expect(await screen.findByText('Chờ hết hạn hoàn tiền')).toBeTruthy();
  expect(screen.queryByRole('button', { name: 'Ghi nhận nộp' })).toBeNull();
});
