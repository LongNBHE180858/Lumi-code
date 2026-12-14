import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import ParentRefunds from './parent-refunds';
import { financeApi } from './finance-api';

vi.mock('./finance-api', async importOriginal => {
  const actual = await importOriginal<typeof import('./finance-api')>();
  return { ...actual, financeApi: { ...actual.financeApi, myRefunds: vi.fn(), eligibleRefundOrders: vi.fn(), requestRefund: vi.fn() } };
});

vi.mock('./banks', async importOriginal => {
  const actual = await importOriginal<typeof import('./banks')>();
  return { ...actual, loadBanks: vi.fn().mockRejectedValue(new Error('offline')) };
});

describe('ParentRefunds', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(financeApi.myRefunds).mockResolvedValue([]);
    vi.mocked(financeApi.eligibleRefundOrders).mockResolvedValue([{ orderId: 2700, courseTitle: 'Toán lớp 6' }]);
    vi.mocked(financeApi.requestRefund).mockResolvedValue({} as never);
  });

  it('shows eligible orders and required markers, then sends the selected order and bank', async () => {
    render(
      <MemoryRouter>
        <ParentRefunds />
      </MemoryRouter>,
    );
    const order = await screen.findByRole('option', { name: '***700 · Toán lớp 6' });
    expect(order).toBeTruthy();
    expect(screen.getByText(/chưa đủ 7 ngày và học sinh đã học dưới 20%/)).toBeTruthy();
    expect(document.querySelectorAll('.finance-required')).toHaveLength(5);
    fireEvent.change(screen.getByRole('combobox', { name: 'Đơn hàng' }), { target: { value: '2700' } });
    fireEvent.change(screen.getByRole('combobox', { name: 'Ngân hàng nhận tiền' }), { target: { value: 'vietcom' } });
    fireEvent.click(screen.getByRole('option', { name: /Vietcombank/ }));
    fireEvent.change(screen.getByRole('textbox', { name: 'Số tài khoản' }), { target: { value: '123456789' } });
    fireEvent.change(screen.getByRole('textbox', { name: 'Tên chủ tài khoản' }), { target: { value: 'Phụ huynh' } });
    fireEvent.change(screen.getByRole('textbox', { name: 'Lý do hoàn tiền' }), { target: { value: 'Không phù hợp' } });
    fireEvent.click(screen.getByRole('button', { name: 'Gửi yêu cầu hoàn tiền' }));

    await waitFor(() =>
      expect(financeApi.requestRefund).toHaveBeenCalledWith({
        orderId: 2700,
        reason: 'Không phù hợp',
        bankCode: 'VCB',
        bankAccount: '123456789',
        accountHolderName: 'Phụ huynh',
      }),
    );
  });

  it('shows an empty state when there are no refundable orders', async () => {
    vi.mocked(financeApi.eligibleRefundOrders).mockResolvedValue([]);
    render(
      <MemoryRouter>
        <ParentRefunds />
      </MemoryRouter>,
    );
    const option = await screen.findByRole('option', { name: 'Không có đơn hàng có thể hoàn' });
    expect(option).toBeTruthy();
    expect(screen.getByRole('combobox', { name: 'Đơn hàng' }).hasAttribute('disabled')).toBe(true);
  });
});
