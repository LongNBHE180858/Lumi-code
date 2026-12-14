import React from 'react';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import PaymentReceipt from './payment-receipt';
import type { PaymentReceipt as Receipt } from './course-purchase.model';
import { usePaymentReceipt } from './use-payment-receipt';

const viewer = vi.hoisted(() => ({
  state: { authentication: { isAuthenticated: true, account: { authorities: ['ROLE_PARENT'] as string[] } } },
}));
vi.mock('app/config/store', () => ({ useAppSelector: (select: (state: typeof viewer.state) => unknown) => select(viewer.state) }));
vi.mock('./use-payment-receipt', () => ({ usePaymentReceipt: vi.fn() }));

const receipt: Receipt = {
  orderId: 42,
  orderCode: 'LUMI42',
  courseTitle: 'Toán 6',
  studentName: 'Nguyễn Văn An',
  parentName: 'Nguyễn Thị Lan',
  originalPrice: 100000,
  taxAmount: 10000,
  finalPrice: 110000,
  finalPriceInWords: 'Một trăm mười nghìn đồng chẵn.',
  paidAt: '2026-12-01T01:00:00Z',
  gateway: 'SEPAY',
  paymentReference: 'FT123',
  transactionNo: 'SEPAY:99',
  accessStartsAt: '2026-12-01T01:00:00Z',
  accessExpiresAt: '2027-01-01T01:00:00Z',
};

const reload = vi.fn();

const showReceipt = (path = '/course-orders/42/receipt') =>
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/course-orders/:orderId/receipt" element={<PaymentReceipt />} />
      </Routes>
    </MemoryRouter>,
  );

beforeEach(() => {
  viewer.state.authentication.account.authorities = ['ROLE_PARENT'];
  vi.mocked(usePaymentReceipt).mockReturnValue({ data: receipt, error: null, loading: false, reload });
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it('shows receipt details and prints on request', () => {
  // happy-dom không cài window.print.
  const print = vi.fn();
  Object.defineProperty(window, 'print', { value: print, configurable: true, writable: true });

  showReceipt();

  expect(screen.getByText('Toán 6')).toBeTruthy();
  expect(screen.getAllByText('LUMI42').length).toBeGreaterThan(0);
  expect(screen.getByText('Nguyễn Văn An')).toBeTruthy();
  expect(screen.getByText('FT123')).toBeTruthy();
  expect(screen.getByText(/110\.000/)).toBeTruthy();
  expect(screen.getByText('Một trăm mười nghìn đồng chẵn.')).toBeTruthy();
  expect(screen.getByText('BIÊN NHẬN THANH TOÁN')).toBeTruthy();
  expect(screen.getByRole('link', { name: '‹ Lịch sử mua hàng' }).getAttribute('href')).toBe('/purchase-history');
  expect(usePaymentReceipt).toHaveBeenCalledWith(42, true);

  fireEvent.click(screen.getByRole('button', { name: 'In biên nhận' }));
  expect(print).toHaveBeenCalledTimes(1);
});

it('shows the backend reason and lets the parent retry', () => {
  vi.mocked(usePaymentReceipt).mockReturnValue({ data: null, error: 'Đơn hàng chưa được thanh toán.', loading: false, reload });

  showReceipt();

  expect(screen.getByText('Đơn hàng chưa được thanh toán.')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }));
  expect(reload).toHaveBeenCalledTimes(1);
});

it('rejects an invalid order id without loading', () => {
  showReceipt('/course-orders/abc/receipt');

  expect(screen.getByText('Mã đơn hàng không hợp lệ.')).toBeTruthy();
  expect(usePaymentReceipt).toHaveBeenCalledWith(null, true);
});

it('is limited to parents', () => {
  viewer.state.authentication.account.authorities = ['ROLE_STUDENT'];

  showReceipt();

  expect(screen.getByText('Chỉ phụ huynh được xem biên nhận thanh toán.')).toBeTruthy();
  expect(usePaymentReceipt).toHaveBeenCalledWith(42, false);
});
