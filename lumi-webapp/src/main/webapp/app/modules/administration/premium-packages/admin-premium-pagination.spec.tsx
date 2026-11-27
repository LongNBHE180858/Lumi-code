import React from 'react';
import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import AdminPremiumPagination from './admin-premium-pagination';

describe('AdminPremiumPagination', () => {
  it('hides pagination for an empty list', () => {
    render(
      <AdminPremiumPagination
        page={0}
        pageSize={10}
        total={0}
        itemCount={0}
        itemLabel="gói"
        ariaLabel="Phân trang gói Premium"
        loading={false}
        onPageChange={vi.fn()}
      />,
    );
    expect(screen.queryByRole('navigation', { name: 'Phân trang gói Premium' })).toBeNull();
  });

  it('shows the item range and disables navigation on a single page', () => {
    render(
      <AdminPremiumPagination
        page={0}
        pageSize={10}
        total={3}
        itemCount={3}
        itemLabel="gói"
        ariaLabel="Phân trang gói Premium"
        loading={false}
        onPageChange={vi.fn()}
      />,
    );
    expect(screen.getByText('Hiển thị 1–3 trong tổng số 3 gói.')).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Trang 1' }).getAttribute('aria-current')).toBe('page');
    expect((screen.getByRole('button', { name: 'Trang đầu' }) as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByRole('button', { name: 'Trang cuối' }) as HTMLButtonElement).disabled).toBe(true);
  });

  it('shows five page numbers around the current page and navigates to the last page', () => {
    const onPageChange = vi.fn();
    render(
      <AdminPremiumPagination
        page={4}
        pageSize={10}
        total={72}
        itemCount={10}
        itemLabel="gói"
        ariaLabel="Phân trang gói Premium"
        loading={false}
        onPageChange={onPageChange}
      />,
    );
    expect(screen.getByText('Hiển thị 41–50 trong tổng số 72 gói.')).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Trang 3' })).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Trang 7' })).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Trang 2' })).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Trang cuối' }));
    expect(onPageChange).toHaveBeenCalledWith(7);
  });

  it('hides the controls when the current page has no rows', () => {
    render(
      <AdminPremiumPagination
        page={1}
        pageSize={10}
        total={11}
        itemCount={0}
        itemLabel="gói"
        ariaLabel="Phân trang gói Premium"
        loading={false}
        onPageChange={vi.fn()}
      />,
    );
    expect(screen.queryByRole('navigation', { name: 'Phân trang gói Premium' })).toBeNull();
  });
});
