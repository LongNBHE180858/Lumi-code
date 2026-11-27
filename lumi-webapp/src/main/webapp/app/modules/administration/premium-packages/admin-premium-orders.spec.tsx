import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import AdminPremiumOrders from './admin-premium-orders';
import { premiumApi, type PremiumOrderPage } from 'app/modules/premium-purchase/premium-api';

vi.mock('../layout/admin-layout', () => ({ default: ({ children }: { children: React.ReactNode }) => <div>{children}</div> }));
vi.mock('app/modules/premium-purchase/premium-api', async importOriginal => {
  const actual = await importOriginal<typeof import('app/modules/premium-purchase/premium-api')>();
  return { ...actual, premiumApi: { ...actual.premiumApi, adminOrders: vi.fn() } };
});

const response: PremiumOrderPage = {
  content: [
    {
      order: {
        orderId: 31,
        buyerId: 19,
        planId: 2,
        packageKey: 'key',
        planName: 'Gia đình Plus',
        packageType: 'PARENT_FAMILY',
        amount: 120000,
        status: 'PAID',
        createdAt: '2026-11-24T08:00:00Z',
        expiresAt: '2026-11-24T08:15:00Z',
        paidAt: '2026-11-24T08:01:00Z',
        entitlementStartsAt: '2026-11-24T08:01:00Z',
        entitlementExpiresAt: '2026-12-24T08:01:00Z',
        paymentRequired: false,
        serverTime: '2026-11-24T08:01:00Z',
      },
      buyerLogin: 'parent-1',
      paymentReference: 'BANK-31',
      paymentStatus: 'SUCCESS',
      reviewReason: 'AMOUNT_MISMATCH',
    },
  ],
  totalElements: 1,
  totalPages: 1,
  number: 0,
};

describe('AdminPremiumOrders', () => {
  beforeEach(() => vi.clearAllMocks());

  it('shows purchase, payment reference, and a review reason', async () => {
    vi.mocked(premiumApi.adminOrders).mockResolvedValue(response);
    render(
      <MemoryRouter>
        <AdminPremiumOrders />
      </MemoryRouter>,
    );
    expect(await screen.findByText('parent-1')).toBeTruthy();
    expect(screen.getByText('BANK-31')).toBeTruthy();
    expect(screen.getByText('Sai số tiền')).toBeTruthy();
    expect(screen.getByText('Đã thanh toán')).toBeTruthy();
    expect(screen.getByText('Hiển thị 1–1 trong tổng số 1 đơn.')).toBeTruthy();
  });

  it('shows an empty state', async () => {
    vi.mocked(premiumApi.adminOrders).mockResolvedValue({ content: [], totalElements: 0, totalPages: 0, number: 0 });
    render(
      <MemoryRouter>
        <AdminPremiumOrders />
      </MemoryRouter>,
    );
    expect(await screen.findByText('Chưa có đơn Premium.')).toBeTruthy();
    expect(screen.queryByRole('navigation', { name: 'Phân trang đơn Premium' })).toBeNull();
  });

  it('requests another page of orders', async () => {
    vi.mocked(premiumApi.adminOrders).mockResolvedValue({ ...response, totalElements: 41, totalPages: 3 });
    render(
      <MemoryRouter>
        <AdminPremiumOrders />
      </MemoryRouter>,
    );
    await screen.findByText('parent-1');
    fireEvent.click(screen.getByRole('button', { name: 'Trang 3' }));
    await waitFor(() => expect(premiumApi.adminOrders).toHaveBeenCalledWith(2));
  });

  it('shows an API error', async () => {
    vi.mocked(premiumApi.adminOrders).mockRejectedValue(new Error('network'));
    render(
      <MemoryRouter>
        <AdminPremiumOrders />
      </MemoryRouter>,
    );
    expect((await screen.findByRole('alert')).textContent).toContain('Không tải được');
  });
});
