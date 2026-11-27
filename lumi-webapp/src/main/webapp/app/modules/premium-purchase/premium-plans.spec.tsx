import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import PremiumPlans from './premium-plans';
import { premiumApi, type PremiumOrder, type PremiumPlan } from './premium-api';

const auth = vi.hoisted(() => ({ authenticated: true, authorities: ['ROLE_PARENT'] }));
vi.mock('app/config/store', () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ authentication: { isAuthenticated: auth.authenticated, account: { authorities: auth.authorities } } }),
}));
vi.mock('./premium-api', async importOriginal => {
  const actual = await importOriginal<typeof import('./premium-api')>();
  return { ...actual, premiumApi: { ...actual.premiumApi, plans: vi.fn(), create: vi.fn(), mine: vi.fn() } };
});

const plans: PremiumPlan[] = [
  { id: 1, name: 'Cá nhân', packageType: 'PARENT_PERSONAL', price: 50000, durationDays: 30, coveredPeople: 1, paymentReady: true },
  { id: 2, name: 'Gia đình', packageType: 'PARENT_FAMILY', price: 120000, durationDays: 30, coveredPeople: 4, paymentReady: true },
  { id: 3, name: 'Giảng viên', packageType: 'INSTRUCTOR_PERSONAL', price: 60000, durationDays: 30, coveredPeople: 1, paymentReady: true },
  { id: 4, name: 'Lớp học', packageType: 'INSTRUCTOR_CLASS', price: 100000, durationDays: 30, coveredPeople: null, paymentReady: true },
];

const renderPage = () =>
  render(
    <MemoryRouter initialEntries={['/premium']}>
      <Routes>
        <Route path="/premium" element={<PremiumPlans />} />
        <Route path="/premium/orders/:id/payment" element={<p>Trang thanh toán</p>} />
      </Routes>
    </MemoryRouter>,
  );

describe('PremiumPlans', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    auth.authenticated = true;
    auth.authorities = ['ROLE_PARENT'];
    vi.mocked(premiumApi.plans).mockResolvedValue(plans);
    vi.mocked(premiumApi.mine).mockResolvedValue([]);
  });

  it('offers only the family package to parents and requires acknowledgement before payment', async () => {
    vi.mocked(premiumApi.create).mockResolvedValue({ orderId: 31, status: 'PENDING' } as PremiumOrder);
    renderPage();
    expect(screen.getByRole('heading', { level: 1, name: 'Chọn gói Premium' })).toBeTruthy();
    expect(screen.getByRole('link', { name: 'Gói của tôi' }).getAttribute('href')).toBe('/premium/my');
    expect(await screen.findByRole('heading', { name: 'Gia đình' })).toBeTruthy();
    expect(screen.queryByRole('heading', { name: 'Cá nhân' })).toBeNull();
    expect(screen.queryByText('LUMI PREMIUM')).toBeNull();
    expect(screen.queryByText(/Thông tin quan trọng/i)).toBeNull();
    expect(screen.queryByText(/Phạm vi dự kiến/i)).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Chọn gói' }));
    expect(screen.getByText(/Tôi xác nhận loại gói, thời hạn và số tiền trên/i)).toBeTruthy();
    expect(screen.queryByText(/quyền lợi sử dụng khác chưa được kích hoạt/i)).toBeNull();
    expect((screen.getByRole('button', { name: 'Tiếp tục thanh toán' }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.click(screen.getByRole('checkbox'));
    fireEvent.click(screen.getByRole('button', { name: 'Tiếp tục thanh toán' }));
    await waitFor(() => expect(premiumApi.create).toHaveBeenCalledWith(2, expect.any(String)));
    expect(await screen.findByText('Trang thanh toán')).toBeTruthy();
  });

  it('does not offer purchase when payment integration is unavailable', async () => {
    vi.mocked(premiumApi.plans).mockResolvedValue([{ ...plans[1], paymentReady: false }]);
    renderPage();
    expect(await screen.findByText('Thanh toán tạm chưa sẵn sàng')).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Chọn gói' })).toBeNull();
  });

  it('shows students that only parents and instructors can purchase, regardless of payment setup', async () => {
    auth.authorities = ['ROLE_STUDENT', 'ROLE_USER'];
    vi.mocked(premiumApi.plans).mockResolvedValue(plans.map(plan => ({ ...plan, paymentReady: false })));
    renderPage();

    expect(await screen.findAllByText('Chỉ phụ huynh và giảng viên được mua')).toHaveLength(2);
    expect(screen.queryByText('Thanh toán tạm chưa sẵn sàng')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Chọn gói' })).toBeNull();
    expect(premiumApi.create).not.toHaveBeenCalled();
  });

  it('offers the instructor personal package but excludes the discontinued class package', async () => {
    auth.authorities = ['ROLE_INSTRUCTOR'];
    renderPage();
    expect(await screen.findByRole('heading', { name: 'Giảng viên' })).toBeTruthy();
    expect(screen.queryByRole('heading', { name: 'Lớp học' })).toBeNull();
    expect(screen.queryByRole('heading', { name: 'Gia đình' })).toBeNull();
    expect(screen.getAllByRole('button', { name: 'Chọn gói' })).toHaveLength(1);
  });
});
