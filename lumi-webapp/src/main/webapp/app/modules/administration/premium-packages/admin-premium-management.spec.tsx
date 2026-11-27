import React from 'react';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import AdminPremiumManagement from './admin-premium-management';
import { premiumPackagesApi } from './premium-packages-api';
import { premiumApi } from 'app/modules/premium-purchase/premium-api';

vi.mock('../layout/admin-layout', () => ({ default: ({ children }: { children: React.ReactNode }) => <div>{children}</div> }));
vi.mock('./premium-packages-api', () => ({ premiumPackagesApi: { list: vi.fn() } }));
vi.mock('app/modules/premium-purchase/premium-api', async importOriginal => {
  const actual = await importOriginal<typeof import('app/modules/premium-purchase/premium-api')>();
  return { ...actual, premiumApi: { ...actual.premiumApi, adminOrders: vi.fn() } };
});

describe('AdminPremiumManagement', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(premiumPackagesApi.list).mockResolvedValue({ data: [], headers: { 'x-total-count': '0' } } as never);
    vi.mocked(premiumApi.adminOrders).mockResolvedValue({ content: [], totalElements: 0, totalPages: 0, number: 0 });
  });

  it('shows packages and purchase orders on the same page', async () => {
    render(
      <MemoryRouter>
        <AdminPremiumManagement />
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { level: 1, name: 'Premium' })).toBeTruthy();
    expect(screen.getByRole('heading', { level: 2, name: 'Gói Premium' })).toBeTruthy();
    expect(screen.getByRole('heading', { level: 2, name: 'Đơn mua Premium' })).toBeTruthy();
    expect(await screen.findByText('Chưa có gói Premium nào.')).toBeTruthy();
    expect(await screen.findByText('Chưa có đơn Premium.')).toBeTruthy();
    expect(premiumPackagesApi.list).toHaveBeenCalledWith(0, 10);
    expect(premiumApi.adminOrders).toHaveBeenCalledWith(0);
  });
});
