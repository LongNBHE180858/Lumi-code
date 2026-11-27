import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { ticketApi } from './ticket-api';
import TicketList from './ticket-list';

vi.mock('./ticket-api', () => ({
  ticketApi: {
    listMine: vi.fn(),
    listAdmin: vi.fn(),
    create: vi.fn(),
  },
}));

vi.mock('app/modules/administration/layout/admin-layout', () => ({
  default: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));

describe('TicketList', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    Object.defineProperty(URL, 'createObjectURL', { configurable: true, value: vi.fn(() => 'blob:ticket-preview') });
    Object.defineProperty(URL, 'revokeObjectURL', { configurable: true, value: vi.fn() });
    vi.mocked(ticketApi.listMine).mockResolvedValue({ data: [], headers: { 'x-total-count': '0' } } as never);
  });

  it('creates a ticket with the first message and opens its detail page', async () => {
    vi.mocked(ticketApi.create).mockResolvedValue({ data: { id: 42 } } as never);
    render(
      <MemoryRouter initialEntries={['/support-tickets']}>
        <Routes>
          <Route path="/support-tickets" element={<TicketList />} />
          <Route path="/support-tickets/:id" element={<div>Chi tiết yêu cầu 42</div>} />
        </Routes>
      </MemoryRouter>,
    );

    fireEvent.click(screen.getByRole('button', { name: 'Tạo yêu cầu' }));
    expect(screen.queryByText('TRUNG TÂM HỖ TRỢ')).toBeNull();
    fireEvent.change(screen.getByLabelText('Tiêu đề'), { target: { value: 'Cần hỗ trợ đăng nhập' } });
    fireEvent.change(screen.getByLabelText('Nội dung'), { target: { value: 'Tôi không nhận được mã.' } });
    fireEvent.click(screen.getByRole('button', { name: 'Gửi yêu cầu' }));

    await waitFor(() =>
      expect(ticketApi.create).toHaveBeenCalledWith({
        type: 'GENERAL',
        subject: 'Cần hỗ trợ đăng nhập',
        content: 'Tôi không nhận được mã.',
      }),
    );
    expect(await screen.findByText('Chi tiết yêu cầu 42')).toBeTruthy();
  });

  it('includes selected images in the first ticket message', async () => {
    vi.mocked(ticketApi.create).mockResolvedValue({ data: { id: 43 } } as never);
    render(
      <MemoryRouter initialEntries={['/support-tickets']}>
        <Routes>
          <Route path="/support-tickets" element={<TicketList />} />
          <Route path="/support-tickets/:id" element={<div>Chi tiết yêu cầu</div>} />
        </Routes>
      </MemoryRouter>,
    );

    fireEvent.click(screen.getByRole('button', { name: 'Tạo yêu cầu' }));
    fireEvent.change(screen.getByLabelText('Tiêu đề'), { target: { value: 'Ảnh lỗi' } });
    fireEvent.change(screen.getByLabelText('Nội dung'), { target: { value: 'Giao diện bị lỗi' } });
    const image = new File([new Uint8Array([1])], 'issue.png', { type: 'image/png' });
    fireEvent.change(screen.getByLabelText(/Ảnh đính kèm/), { target: { files: [image] } });
    fireEvent.click(screen.getByRole('button', { name: 'Gửi yêu cầu' }));

    await waitFor(() =>
      expect(ticketApi.create).toHaveBeenCalledWith({ type: 'GENERAL', subject: 'Ảnh lỗi', content: 'Giao diện bị lỗi' }, [image]),
    );
  });

  it('keeps admin filters in table headers and opens details from the subject', async () => {
    vi.mocked(ticketApi.listAdmin).mockResolvedValue({
      data: [
        {
          id: 42,
          type: 'GENERAL',
          subject: 'Cần hỗ trợ',
          status: 'OPEN',
          createdAt: '2026-11-14T02:14:00Z',
          userId: 10,
          userLogin: 'student',
        },
      ],
      headers: { 'x-total-count': '1' },
    } as never);
    render(
      <MemoryRouter initialEntries={['/admin/support-tickets']}>
        <Routes>
          <Route path="/admin/support-tickets" element={<TicketList admin />} />
        </Routes>
      </MemoryRouter>,
    );

    expect((await screen.findByRole('link', { name: 'Cần hỗ trợ' })).getAttribute('href')).toBe('/admin/support-tickets/42');
    expect(screen.getAllByRole('columnheader')).toHaveLength(6);
    expect(screen.queryByRole('link', { name: 'Xem yêu cầu #42' })).toBeNull();
    expect(screen.getByText('Hiển thị 1–1 trong tổng số 1 yêu cầu.')).toBeTruthy();
    expect(screen.getByRole('navigation', { name: 'Phân trang yêu cầu hỗ trợ' })).toBeTruthy();
    expect((screen.getByRole('button', { name: 'Trang 1' }) as HTMLButtonElement).getAttribute('aria-current')).toBe('page');
    expect((screen.getByRole('button', { name: 'Trang đầu' }) as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByRole('button', { name: 'Trang cuối' }) as HTMLButtonElement).disabled).toBe(true);
    expect(screen.queryByText('TRUNG TÂM HỖ TRỢ')).toBeNull();

    fireEvent.change(screen.getByLabelText('Loại'), { target: { value: 'ACCOUNT' } });
    fireEvent.change(screen.getByLabelText('Trạng thái'), { target: { value: 'RESOLVED' } });
    await waitFor(() => expect(ticketApi.listAdmin).toHaveBeenCalledWith(0, 10, 'RESOLVED', 'ACCOUNT', undefined));
  });

  it('keeps admin filters available when no tickets match', async () => {
    vi.mocked(ticketApi.listAdmin).mockResolvedValue({ data: [], headers: { 'x-total-count': '0' } } as never);
    render(
      <MemoryRouter initialEntries={['/admin/support-tickets']}>
        <TicketList admin />
      </MemoryRouter>,
    );

    expect(await screen.findByText('Chưa có yêu cầu nào.')).toBeTruthy();
    expect(screen.getByLabelText('Loại')).toBeTruthy();
    expect(screen.getByLabelText('Trạng thái')).toBeTruthy();
  });

  it('paginates admin tickets with numbered pages and first and last controls', async () => {
    vi.mocked(ticketApi.listAdmin).mockResolvedValue({
      data: [
        {
          id: 42,
          type: 'GENERAL',
          subject: 'Cần hỗ trợ',
          status: 'OPEN',
          createdAt: '2026-11-14T02:14:00Z',
          userId: 10,
          userLogin: 'student',
        },
      ],
      headers: { 'x-total-count': '23' },
    } as never);
    render(
      <MemoryRouter initialEntries={['/admin/support-tickets']}>
        <TicketList admin />
      </MemoryRouter>,
    );

    expect(await screen.findByText('Hiển thị 1–10 trong tổng số 23 yêu cầu.')).toBeTruthy();
    expect((screen.getByRole('button', { name: 'Trang 1' }) as HTMLButtonElement).getAttribute('aria-current')).toBe('page');
    expect((screen.getByRole('button', { name: 'Trang đầu' }) as HTMLButtonElement).disabled).toBe(true);

    fireEvent.click(screen.getByRole('button', { name: 'Trang 3' }));
    await waitFor(() => expect(ticketApi.listAdmin).toHaveBeenCalledWith(2, 10, undefined, undefined, undefined));
    expect(await screen.findByText('Hiển thị 21–23 trong tổng số 23 yêu cầu.')).toBeTruthy();
    expect((screen.getByRole('button', { name: 'Trang cuối' }) as HTMLButtonElement).disabled).toBe(true);

    fireEvent.click(screen.getByRole('button', { name: 'Trang đầu' }));
    await waitFor(() => expect(ticketApi.listAdmin).toHaveBeenCalledWith(0, 10, undefined, undefined, undefined));
  });
});
