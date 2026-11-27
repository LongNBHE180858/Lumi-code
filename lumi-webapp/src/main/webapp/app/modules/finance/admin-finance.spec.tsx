import React from 'react';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import AdminFinance from './admin-finance';
import { financeApi, type PayoutView, type RefundView } from './finance-api';

vi.mock('app/modules/administration/layout/admin-layout', () => ({
  default: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));

vi.mock('./finance-api', async importOriginal => {
  const actual = await importOriginal<typeof import('./finance-api')>();
  return { ...actual, financeApi: { ...actual.financeApi, payouts: vi.fn(), refunds: vi.fn() } };
});

const payout = (id: number): PayoutView => ({
  id,
  instructorLogin: `instructor-${id}`,
  amount: 50000,
  bankCode: 'VCB',
  bankAccount: '123456789',
  accountHolderName: 'Giảng viên',
  status: 'COMPLETED',
  createdAt: '2026-11-26T00:00:00Z',
  processedAt: null,
  rejectionReason: null,
  transferReference: null,
});

const refund = (id: number): RefundView => ({
  id,
  orderId: id + 100,
  buyerLogin: `parent-${id}`,
  amount: 80000,
  reason: 'Lý do',
  bankCode: 'VCB',
  bankAccount: '123456789',
  accountHolderName: 'Phụ huynh',
  status: 'COMPLETED',
  createdAt: '2026-11-26T00:00:00Z',
  processedAt: null,
  reviewNote: null,
  refundReference: null,
});

describe('AdminFinance', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(financeApi.payouts).mockImplementation(page =>
      Promise.resolve({ items: page === 0 ? Array.from({ length: 10 }, (_, index) => payout(index + 1)) : [payout(11)], total: 11 }),
    );
    vi.mocked(financeApi.refunds).mockImplementation(page =>
      Promise.resolve({ items: page === 0 ? Array.from({ length: 10 }, (_, index) => refund(index + 1)) : [refund(11)], total: 11 }),
    );
  });

  it('paginates the admin payout and refund tables independently', async () => {
    render(
      <MemoryRouter>
        <AdminFinance />
      </MemoryRouter>,
    );
    const payoutSection = screen.getByRole('region', { name: 'Yêu cầu rút tiền' });
    const refundSection = screen.getByRole('region', { name: 'Yêu cầu hoàn tiền' });
    expect(await within(payoutSection).findByText('Hiển thị 1–10 trong tổng số 11 yêu cầu.')).toBeTruthy();
    expect(within(refundSection).getByText('Hiển thị 1–10 trong tổng số 11 yêu cầu.')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: 'Yêu cầu rút tiền: Trang sau' }));
    await waitFor(() => expect(within(payoutSection).getByText('Hiển thị 11–11 trong tổng số 11 yêu cầu.')).toBeTruthy());
    expect(within(refundSection).getByText('Hiển thị 1–10 trong tổng số 11 yêu cầu.')).toBeTruthy();
    expect(financeApi.payouts).toHaveBeenCalledWith(1, 10);
    expect(financeApi.refunds).toHaveBeenCalledWith(0, 10);

    fireEvent.click(screen.getByRole('button', { name: 'Yêu cầu hoàn tiền: Trang sau' }));
    await waitFor(() => expect(within(refundSection).getByText('Hiển thị 11–11 trong tổng số 11 yêu cầu.')).toBeTruthy());
    expect(within(payoutSection).getByText('Hiển thị 11–11 trong tổng số 11 yêu cầu.')).toBeTruthy();
    expect(financeApi.refunds).toHaveBeenCalledWith(1, 10);
  });
});
