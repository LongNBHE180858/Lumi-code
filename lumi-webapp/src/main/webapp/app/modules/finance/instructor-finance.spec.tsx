import React from 'react';
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import InstructorFinance from './instructor-finance';
import { financeApi, type PayoutView, type TaxRecordView, type TransactionView } from './finance-api';
import { getMyTaxVerification } from 'app/modules/profile/profile.api';

vi.mock('./finance-api', async importOriginal => {
  const actual = await importOriginal<typeof import('./finance-api')>();
  return {
    ...actual,
    financeApi: {
      ...actual.financeApi,
      wallet: vi.fn(),
      myPayouts: vi.fn(),
      transactions: vi.fn(),
      taxes: vi.fn(),
      requestPayout: vi.fn(),
    },
  };
});
vi.mock('app/modules/profile/profile.api', () => ({ getMyTaxVerification: vi.fn() }));

const payout = (id: number, amount: number, status: string): PayoutView => ({
  id,
  instructorLogin: 'teacher',
  amount,
  bankCode: 'VCB',
  bankAccount: '123456789',
  accountHolderName: 'TEACHER',
  status,
  createdAt: '2026-11-26T00:00:00Z',
  processedAt: null,
  rejectionReason: null,
  transferReference: null,
});

const transaction = (id: number): TransactionView => ({
  id,
  type: 'SALE',
  amount: 50000,
  status: 'POSTED',
  balanceBucket: 'PENDING',
  occurredAt: '2026-12-14T00:00:00Z',
  orderId: 123,
});

const taxRecord = (orderId: number): TaxRecordView => ({
  orderId,
  instructorLogin: 'teacher',
  paidAt: '2026-12-14T00:00:00Z',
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
});

const intersections: IntersectionObserverCallback[] = [];

beforeEach(() => {
  intersections.length = 0;
  vi.stubGlobal(
    'IntersectionObserver',
    class {
      constructor(callback: IntersectionObserverCallback) {
        intersections.push(callback);
      }
      observe() {}
      disconnect() {}
    },
  );
  vi.mocked(financeApi.wallet).mockResolvedValue({ pendingAmount: 80000, availableAmount: 150000, processingPayoutAmount: 125000 });
  vi.mocked(financeApi.myPayouts).mockResolvedValue({ items: [payout(1, 50000, 'PENDING')], nextCursor: null });
  vi.mocked(financeApi.transactions).mockResolvedValue({ items: [], nextCursor: null });
  vi.mocked(financeApi.taxes).mockResolvedValue({ items: [], nextCursor: null });
  vi.mocked(financeApi.requestPayout).mockResolvedValue(payout(4, 50000, 'PENDING'));
  vi.mocked(getMyTaxVerification).mockResolvedValue({
    status: 'APPROVED',
    bankCode: 'VCB',
    bankName: 'Vietcombank',
    maskedBankAccount: '*****6789',
    accountHolderName: 'TEACHER',
  } as never);
});
afterEach(() => {
  cleanup();
  vi.clearAllMocks();
  vi.unstubAllGlobals();
});

it('shows reserved payout money and submits only an amount', async () => {
  render(
    <MemoryRouter>
      <InstructorFinance />
    </MemoryRouter>,
  );
  expect(await screen.findByText('125.000 ₫')).toBeTruthy();
  const breadcrumb = screen.getByRole('navigation', { name: 'Đường dẫn điều hướng' });
  expect(within(breadcrumb).getByRole('link', { name: 'Trang chủ' }).getAttribute('href')).toBe('/');
  expect(within(breadcrumb).getByText('Ví giảng viên').getAttribute('aria-current')).toBe('page');
  expect(screen.getByRole('heading', { name: 'Tạm khóa' })).toBeTruthy();
  expect(screen.getByText('Đang xử lý rút')).toBeTruthy();
  expect(screen.getByText(/Vietcombank · \*\*\*\*\*6789/)).toBeTruthy();
  fireEvent.change(screen.getByRole('spinbutton'), { target: { value: '50000' } });
  fireEvent.click(screen.getByRole('button', { name: 'Gửi yêu cầu' }));
  await waitFor(() => expect(financeApi.requestPayout).toHaveBeenCalledWith({ amount: 50000 }));
});

it('blocks withdrawal while the bank profile is awaiting approval', async () => {
  vi.mocked(getMyTaxVerification).mockResolvedValueOnce({ status: 'PENDING' } as never);
  render(
    <MemoryRouter>
      <InstructorFinance />
    </MemoryRouter>,
  );
  expect(await screen.findByText(/hoàn tất xác minh tài khoản ngân hàng/)).toBeTruthy();
  expect(screen.getByRole('button', { name: 'Gửi yêu cầu' }).hasAttribute('disabled')).toBe(true);
});

it('appends payout history on scroll and resets it when filtered', async () => {
  vi.mocked(financeApi.myPayouts)
    .mockResolvedValueOnce({ items: [payout(10, 50000, 'PENDING')], nextCursor: 'next-page' })
    .mockResolvedValueOnce({ items: [payout(9, 75000, 'PENDING')], nextCursor: null });
  render(
    <MemoryRouter>
      <InstructorFinance />
    </MemoryRouter>,
  );
  expect(await screen.findByText('#10')).toBeTruthy();
  await waitFor(() => expect(intersections).toHaveLength(1));
  act(() => intersections[0]([{ isIntersecting: true } as IntersectionObserverEntry], {} as IntersectionObserver));
  expect(await screen.findByText('#9')).toBeTruthy();
  expect(screen.getByText('#10')).toBeTruthy();
  expect(financeApi.myPayouts).toHaveBeenCalledWith({ cursor: 'next-page', status: undefined });
  fireEvent.change(screen.getByRole('combobox', { name: 'Trạng thái' }), { target: { value: 'PENDING' } });
  await waitFor(() => expect(financeApi.myPayouts).toHaveBeenCalledWith({ cursor: undefined, status: 'PENDING' }));
  await waitFor(() => expect(screen.queryByText('#9')).toBeNull());
  expect(screen.queryByRole('button', { name: 'Tiếp' })).toBeNull();
});

it('searches transactions by transaction or order ID on the server', async () => {
  render(
    <MemoryRouter>
      <InstructorFinance />
    </MemoryRouter>,
  );
  fireEvent.change(screen.getByRole('textbox', { name: 'Tìm giao dịch ví' }), { target: { value: '#123' } });
  fireEvent.click(screen.getAllByRole('button', { name: 'Tìm' })[1]);
  await waitFor(() =>
    expect(financeApi.transactions).toHaveBeenCalledWith({ cursor: undefined, type: undefined, bucket: undefined, search: '#123' }),
  );
});

it('places transaction search beside the title and filters in their column headers', async () => {
  render(
    <MemoryRouter>
      <InstructorFinance />
    </MemoryRouter>,
  );
  const section = screen.getByRole('heading', { name: 'Giao dịch ví' }).closest('section');
  expect(section).toBeTruthy();
  const search = within(section!).getByRole('textbox', { name: 'Tìm giao dịch ví' });
  expect(search.closest('form')?.parentElement?.classList.contains('instructor-wallet-section-heading')).toBe(true);
  const type = within(section!).getByRole('combobox', { name: /Loại/ });
  const bucket = within(section!).getByRole('combobox', { name: /Khoản/ });
  expect(type.closest('th')).toBeTruthy();
  expect(bucket.closest('th')).toBeTruthy();
  fireEvent.change(type, { target: { value: 'SALE' } });
  await waitFor(() =>
    expect(financeApi.transactions).toHaveBeenCalledWith({ cursor: undefined, type: 'SALE', bucket: undefined, search: undefined }),
  );
});

it('appends wallet transactions on scroll and starts a new search from the first cursor', async () => {
  vi.mocked(financeApi.transactions)
    .mockResolvedValueOnce({ items: [transaction(12)], nextCursor: 'transaction-next' })
    .mockResolvedValueOnce({ items: [transaction(11)], nextCursor: null });
  render(
    <MemoryRouter>
      <InstructorFinance />
    </MemoryRouter>,
  );
  expect(await screen.findByText('#12')).toBeTruthy();
  await waitFor(() => expect(intersections).toHaveLength(1));
  act(() => intersections[0]([{ isIntersecting: true } as IntersectionObserverEntry], {} as IntersectionObserver));
  expect(await screen.findByText('#11')).toBeTruthy();
  expect(screen.getByText('#12')).toBeTruthy();
  expect(financeApi.transactions).toHaveBeenCalledWith({
    cursor: 'transaction-next',
    type: undefined,
    bucket: undefined,
    search: undefined,
  });

  fireEvent.change(screen.getByRole('textbox', { name: 'Tìm giao dịch ví' }), { target: { value: '123' } });
  fireEvent.click(screen.getAllByRole('button', { name: 'Tìm' })[1]);
  await waitFor(() =>
    expect(financeApi.transactions).toHaveBeenCalledWith({ cursor: undefined, type: undefined, bucket: undefined, search: '123' }),
  );
  await waitFor(() => expect(screen.queryByText('#11')).toBeNull());
});

it('appends tax records when their list reaches the bottom', async () => {
  vi.mocked(financeApi.taxes)
    .mockResolvedValueOnce({ items: [taxRecord(12)], nextCursor: 'tax-next' })
    .mockResolvedValueOnce({ items: [taxRecord(11)], nextCursor: null });
  render(
    <MemoryRouter>
      <InstructorFinance />
    </MemoryRouter>,
  );
  expect(await screen.findByText('#12')).toBeTruthy();
  await waitFor(() => expect(intersections).toHaveLength(1));
  act(() => intersections[0]([{ isIntersecting: true } as IntersectionObserverEntry], {} as IntersectionObserver));
  expect(await screen.findByText('#11')).toBeTruthy();
  expect(screen.getByText('#12')).toBeTruthy();
  expect(financeApi.taxes).toHaveBeenCalledWith({ cursor: 'tax-next', search: undefined });
});
