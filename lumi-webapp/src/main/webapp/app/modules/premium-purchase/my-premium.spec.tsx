import React from 'react';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import MyPremium from './my-premium';
import { premiumApi, type PremiumOrder } from './premium-api';

vi.mock('./premium-api', async importOriginal => {
  const actual = await importOriginal<typeof import('./premium-api')>();
  return { ...actual, premiumApi: { ...actual.premiumApi, mine: vi.fn() } };
});

const paid: PremiumOrder = {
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
  entitlementExpiresAt: '2099-12-24T08:01:00Z',
  paymentRequired: false,
  serverTime: '2026-11-24T08:01:00Z',
};

describe('MyPremium', () => {
  beforeEach(() => vi.clearAllMocks());

  it('shows the paid package, order history, and no refund action', async () => {
    vi.mocked(premiumApi.mine).mockResolvedValue([paid]);
    render(
      <MemoryRouter>
        <MyPremium />
      </MemoryRouter>,
    );
    expect((await screen.findAllByText('Gia đình Plus')).length).toBeGreaterThan(0);
    expect(screen.getByRole('heading', { level: 1, name: 'Gói của tôi' })).toBeTruthy();
    expect(screen.getByRole('link', { name: 'Xem các gói' }).getAttribute('href')).toBe('/premium');
    expect(screen.getByText('Lịch sử đơn hàng')).toBeTruthy();
    expect(screen.queryByText('LUMI PREMIUM')).toBeNull();
    expect(screen.queryByText(/Theo dõi gói đã mua/i)).toBeNull();
    expect(screen.queryByText(/quyền lợi sử dụng khác chưa được kích hoạt/i)).toBeNull();
    expect(screen.queryByRole('link', { name: /hoàn tiền/i })).toBeNull();
  });

  it('shows an empty state when no purchase exists', async () => {
    vi.mocked(premiumApi.mine).mockResolvedValue([]);
    render(
      <MemoryRouter>
        <MyPremium />
      </MemoryRouter>,
    );
    expect(await screen.findByText('Chưa có đơn Premium.')).toBeTruthy();
    expect(screen.getByText('Bạn chưa có gói Premium còn hạn.')).toBeTruthy();
  });

  it('shows an API error', async () => {
    vi.mocked(premiumApi.mine).mockRejectedValue(new Error('network'));
    render(
      <MemoryRouter>
        <MyPremium />
      </MemoryRouter>,
    );
    expect((await screen.findByRole('alert')).textContent).toContain('Không tải được');
  });
});
