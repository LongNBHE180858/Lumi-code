import axios from 'axios';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { premiumApi, premiumDate, premiumMoney } from './premium-api';

describe('premiumApi', () => {
  afterEach(() => vi.restoreAllMocks());

  it('uses the public catalog and parent order endpoints', async () => {
    const get = vi.spyOn(axios, 'get').mockResolvedValue({ data: [] });
    const post = vi.spyOn(axios, 'post').mockResolvedValue({ data: { orderId: 31, status: 'PENDING' } });

    await premiumApi.plans();
    await premiumApi.create(2, '2ef03b79-67f2-4d27-9d30-30ad9f5522cc');
    await premiumApi.order(31);
    await premiumApi.payment(31);
    await premiumApi.mine();
    await premiumApi.adminOrders(1);

    expect(get).toHaveBeenCalledWith('/api/premium-packages');
    expect(post).toHaveBeenCalledWith(
      '/api/premium-orders',
      { planId: 2 },
      {
        headers: { 'Idempotency-Key': '2ef03b79-67f2-4d27-9d30-30ad9f5522cc' },
      },
    );
    expect(get).toHaveBeenCalledWith('/api/premium-orders/31');
    expect(get).toHaveBeenCalledWith('/api/premium-orders/31/payment-info');
    expect(get).toHaveBeenCalledWith('/api/premium-orders/my');
    expect(get).toHaveBeenCalledWith('/api/admin/premium-orders', { params: { page: 1, size: 10 } });
  });

  it('formats VND and dates for purchase history', () => {
    expect(premiumMoney(120000)).toContain('120');
    expect(premiumDate(null)).toBe('—');
    expect(premiumDate('2026-11-24T08:00:00Z')).not.toBe('—');
  });
});
