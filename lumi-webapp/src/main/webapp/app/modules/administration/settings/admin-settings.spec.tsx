import React from 'react';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import AdminSettings from './admin-settings';
import { courseCommissionApi } from 'app/shared/util/course-commission-api';

vi.mock('../layout/admin-layout', () => ({ default: ({ children }: { children: React.ReactNode }) => <div>{children}</div> }));
vi.mock('app/shared/util/course-commission-api', () => ({
  courseCommissionApi: { get: vi.fn(), update: vi.fn(), updateTaxRates: vi.fn() },
}));

beforeEach(() => {
  vi.mocked(courseCommissionApi.get).mockResolvedValue({
    data: {
      lumiPercent: 20,
      instructorPercent: 80,
      maxLumiPercent: 93,
      taxRates: { instructorVatPercent: 5, instructorPitPercent: 2, lumiVatPercent: 8 },
    },
  } as never);
  vi.mocked(courseCommissionApi.update).mockResolvedValue({
    data: {
      lumiPercent: 20.5,
      instructorPercent: 79.5,
      maxLumiPercent: 93,
      taxRates: { instructorVatPercent: 5, instructorPitPercent: 2, lumiVatPercent: 8 },
    },
  } as never);
  vi.mocked(courseCommissionApi.updateTaxRates).mockResolvedValue({
    data: {
      lumiPercent: 20,
      instructorPercent: 80,
      maxLumiPercent: 91.5,
      taxRates: { instructorVatPercent: 6.5, instructorPitPercent: 2, lumiVatPercent: 8 },
    },
  } as never);
});
afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it('saves a decimal LUMI rate and shows the instructor remainder', async () => {
  render(<AdminSettings />);
  const input = await screen.findByLabelText('Tỷ lệ LUMI (%)');
  fireEvent.change(input, { target: { value: '20,5' } });
  expect(screen.getByText('79,5%')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Lưu tỷ lệ' }));
  await waitFor(() => expect(courseCommissionApi.update).toHaveBeenCalledWith(20.5));
  expect(await screen.findByText('Đã lưu tỷ lệ hoa hồng.')).toBeTruthy();
});

it('rejects more than two decimal places', async () => {
  render(<AdminSettings />);
  const input = await screen.findByLabelText('Tỷ lệ LUMI (%)');
  fireEvent.change(input, { target: { value: '20,555' } });
  expect(screen.getByText('Nhập tỷ lệ từ 0 đến 93%, tối đa 2 chữ số thập phân.')).toBeTruthy();
  expect(screen.getByRole('button', { name: 'Lưu tỷ lệ' }).hasAttribute('disabled')).toBe(true);
});

it('saves tax rates and rejects rates that exceed the instructor share', async () => {
  render(<AdminSettings />);
  const vat = await screen.findByLabelText('GTGT giảng viên (%)');
  fireEvent.change(vat, { target: { value: '81' } });
  expect(screen.getByRole('button', { name: 'Lưu mức thuế' }).hasAttribute('disabled')).toBe(true);
  fireEvent.change(vat, { target: { value: '6,5' } });
  fireEvent.click(screen.getByRole('button', { name: 'Lưu mức thuế' }));
  await waitFor(() =>
    expect(courseCommissionApi.updateTaxRates).toHaveBeenCalledWith({
      instructorVatPercent: 6.5,
      instructorPitPercent: 2,
      lumiVatPercent: 8,
    }),
  );
});
