import React from 'react';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import PurchaseHistory from './purchase-history';
import type { CourseOrderHistoryItem, CourseOrderHistoryPage } from './course-purchase.model';
import { usePurchaseHistory } from './use-purchase-history';

const viewer = vi.hoisted(() => ({
  state: { authentication: { isAuthenticated: true, account: { authorities: ['ROLE_PARENT'] as string[] } } },
}));
vi.mock('app/config/store', () => ({ useAppSelector: (select: (state: typeof viewer.state) => unknown) => select(viewer.state) }));
vi.mock('./use-purchase-history', () => ({ usePurchaseHistory: vi.fn() }));

const order = (orderId: number, status: CourseOrderHistoryItem['status'], refundable = false): CourseOrderHistoryItem => ({
  orderId,
  orderCode: `LUMI${orderId}`,
  courseId: 5,
  courseTitle: `Khóa ${orderId}`,
  studentName: 'Nguyễn Minh Anh',
  finalPrice: 110000,
  status,
  paidAt: '2026-12-01T01:05:00Z',
  refundable,
});

const history = (content: CourseOrderHistoryItem[], totalPages = 1): CourseOrderHistoryPage => ({
  content,
  page: 0,
  size: 20,
  totalElements: content.length,
  totalPages,
});

const setPage = vi.fn();
const reload = vi.fn();

const mockHistory = (changes: Partial<ReturnType<typeof usePurchaseHistory>>) =>
  vi.mocked(usePurchaseHistory).mockReturnValue({ data: null, error: null, loading: false, page: 0, setPage, reload, ...changes });

const showHistory = () =>
  render(
    <MemoryRouter>
      <PurchaseHistory />
    </MemoryRouter>,
  );

const hrefs = (name: string) => screen.queryAllByRole('link', { name }).map(link => link.getAttribute('href'));

beforeEach(() => {
  viewer.state.authentication.account.authorities = ['ROLE_PARENT'];
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it('links every order to its receipt and offers refund only when allowed', () => {
  mockHistory({ data: history([order(1, 'PAID', true), order(2, 'PAID'), order(3, 'REFUNDED')]) });

  showHistory();

  expect(screen.getAllByText('Đã thanh toán')).toHaveLength(2);
  expect(screen.getByText('Đã hoàn tiền')).toBeTruthy();
  expect(screen.getAllByText('Nguyễn Minh Anh')).toHaveLength(3);
  expect(hrefs('Xem biên nhận')).toEqual(['/course-orders/1/receipt', '/course-orders/2/receipt', '/course-orders/3/receipt']);
  expect(hrefs('Hoàn tiền')).toEqual(['/refund-requests?orderId=1']);
});

it('hides paging buttons when everything fits on one page', () => {
  mockHistory({ data: history([order(1, 'PAID')]) });

  showHistory();

  expect(screen.getByText('1 đơn')).toBeTruthy();
  expect(screen.queryByRole('button', { name: 'Sau' })).toBeNull();
});

it('moves to the next page', () => {
  mockHistory({ data: history([order(1, 'PAID')], 2) });

  showHistory();

  expect(screen.getByText(/Trang 1\/2/)).toBeTruthy();
  expect((screen.getByRole('button', { name: 'Trước' }) as HTMLButtonElement).disabled).toBe(true);
  fireEvent.click(screen.getByRole('button', { name: 'Sau' }));
  expect(setPage).toHaveBeenCalledWith(1);
});

it('shows an empty state when nothing has been paid', () => {
  mockHistory({ data: history([]) });

  showHistory();

  expect(screen.getByText('Bạn chưa thanh toán khóa học nào.')).toBeTruthy();
  expect(hrefs('Khám phá khóa học →')).toEqual(['/courses']);
});

it('shows the error and lets the parent retry', () => {
  mockHistory({ error: 'Không tải được lịch sử mua hàng. Vui lòng thử lại.' });

  showHistory();

  fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }));
  expect(reload).toHaveBeenCalledTimes(1);
});

it('is limited to parents', () => {
  viewer.state.authentication.account.authorities = ['ROLE_STUDENT'];
  mockHistory({});

  showHistory();

  expect(screen.getByText('Chỉ phụ huynh được xem lịch sử mua hàng.')).toBeTruthy();
  expect(usePurchaseHistory).toHaveBeenCalledWith(false);
});
