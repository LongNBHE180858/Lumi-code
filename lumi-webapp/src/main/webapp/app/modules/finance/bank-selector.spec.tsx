import React from 'react';
import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import BankSelector from './bank-selector';
import { bankMatches } from './banks';

vi.mock('./banks', async importOriginal => {
  const actual = await importOriginal<typeof import('./banks')>();
  return { ...actual, loadBanks: vi.fn().mockRejectedValue(new Error('offline')) };
});

describe('BankSelector', () => {
  it('searches names without accents and sends only a selected bank code', () => {
    const onChange = vi.fn();
    render(<BankSelector bankCode="" onChange={onChange} label="Ngân hàng nhận tiền" />);

    fireEvent.change(screen.getByRole('combobox', { name: 'Ngân hàng nhận tiền' }), { target: { value: 'ngoai thuong' } });
    expect(onChange).toHaveBeenCalledWith('');
    fireEvent.click(screen.getByRole('option', { name: /Vietcombank/ }));
    expect(onChange).toHaveBeenLastCalledWith('VCB');
    expect((screen.getByRole('combobox') as HTMLInputElement).value).toBe('Vietcombank');
  });

  it('supports keyboard selection and invalidates the choice when edited', () => {
    const onChange = vi.fn();
    render(<BankSelector bankCode="" onChange={onChange} label="Ngân hàng nhận tiền" />);
    const input = screen.getByRole('combobox');

    fireEvent.change(input, { target: { value: 'techcom' } });
    fireEvent.keyDown(input, { key: 'Enter' });
    expect(onChange).toHaveBeenLastCalledWith('TCB');

    fireEvent.change(input, { target: { value: 'unknown' } });
    expect(onChange).toHaveBeenLastCalledWith('');
    expect(screen.getByText('Không tìm thấy ngân hàng phù hợp.')).toBeTruthy();
  });

  it('matches names with Vietnamese accents', () => {
    expect(
      bankMatches({ code: 'VBA', shortName: 'Agribank', name: 'Ngân hàng Nông nghiệp và Phát triển Nông thôn Việt Nam' }, 'nong nghiep'),
    ).toBe(true);
  });
});
