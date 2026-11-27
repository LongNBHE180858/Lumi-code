import React from 'react';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import PremiumPayment from './premium-payment';
import { premiumApi, type PremiumOrder } from './premium-api';

vi.mock('./premium-api', async importOriginal => {
  const actual = await importOriginal<typeof import('./premium-api')>();
  return { ...actual, premiumApi: { ...actual.premiumApi, order: vi.fn(), payment: vi.fn() } };
});

const order: PremiumOrder = {
  orderId: 31,
  buyerId: 19,
  planId: 2,
  packageKey: 'key',
  planName: 'Gia đình',
  packageType: 'PARENT_FAMILY',
  amount: 120000,
  status: 'PENDING',
  createdAt: '2026-11-24T08:00:00Z',
  expiresAt: '2026-11-24T08:15:00Z',
  paidAt: null,
  entitlementStartsAt: null,
  entitlementExpiresAt: null,
  paymentRequired: true,
  serverTime: '2026-11-24T08:01:00Z',
};

const renderPage = () =>
  render(
    <MemoryRouter initialEntries={['/premium/orders/31/payment']}>
      <Routes>
        <Route path="/premium/orders/:orderId/payment" element={<PremiumPayment />} />
      </Routes>
    </MemoryRouter>,
  );

describe('PremiumPayment', () => {
  beforeEach(() => vi.clearAllMocks());

  it('shows QR only when amount matches the saved order and has no refund action', async () => {
    vi.mocked(premiumApi.order).mockResolvedValue(order);
    vi.mocked(premiumApi.payment).mockResolvedValue({
      orderId: 31,
      status: 'PENDING',
      paymentRequired: true,
      expiresAt: order.expiresAt,
      serverTime: order.serverTime,
      paymentInfo: {
        bankCode: 'MB',
        bankName: 'MB Bank',
        accountNumber: '123456789',
        accountName: 'LUMI',
        amount: 120000,
        currency: 'VND',
        transferContent: 'LUMI31',
        qrImageUrl: 'https://example.com/qr.png',
      },
    });
    renderPage();
    expect(await screen.findByAltText('Mã QR thanh toán đơn LUMI31')).toBeTruthy();
    expect(screen.queryByText('THANH TOÁN PREMIUM')).toBeNull();
    expect(screen.queryByText(/quyền lợi sử dụng khác chưa được kích hoạt/i)).toBeNull();
    expect(screen.queryByRole('link', { name: /hoàn tiền/i })).toBeNull();
  });

  it('shows a confirmed purchase without a QR', async () => {
    vi.mocked(premiumApi.order).mockResolvedValue({
      ...order,
      status: 'PAID',
      paymentRequired: false,
      paidAt: order.createdAt,
      entitlementExpiresAt: '2026-12-24T08:00:00Z',
    });
    renderPage();
    expect(await screen.findByText('Đã ghi nhận gói Premium')).toBeTruthy();
    expect(screen.queryByAltText('Mã QR thanh toán đơn LUMI31')).toBeNull();
    expect(premiumApi.payment).not.toHaveBeenCalled();
  });

  it('rejects QR instructions when the transfer amount differs from the order', async () => {
    vi.mocked(premiumApi.order).mockResolvedValue(order);
    vi.mocked(premiumApi.payment).mockResolvedValue({
      orderId: 31,
      status: 'PENDING',
      paymentRequired: true,
      expiresAt: order.expiresAt,
      serverTime: order.serverTime,
      paymentInfo: {
        bankCode: 'MB',
        bankName: 'MB Bank',
        accountNumber: '123456789',
        accountName: 'LUMI',
        amount: 119000,
        currency: 'VND',
        transferContent: 'LUMI31',
        qrImageUrl: 'https://example.com/qr.png',
      },
    });
    renderPage();
    expect((await screen.findByRole('alert')).textContent).toContain('không khớp đơn hàng');
    expect(screen.queryByAltText('Mã QR thanh toán đơn LUMI31')).toBeNull();
  });
});
