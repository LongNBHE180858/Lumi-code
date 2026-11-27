import React, { useEffect, useState } from 'react';
import { ArrowRight, PackageOpen, ReceiptText } from 'lucide-react';
import { Link } from 'react-router';
import { premiumApi, premiumDate, premiumMoney, premiumPackageLabel, type PremiumOrder } from './premium-api';
import './premium-purchase.scss';

const label = (order: PremiumOrder) => {
  if (order.status === 'PAID')
    return order.entitlementExpiresAt && Date.parse(order.entitlementExpiresAt) <= Date.now() ? 'Đã hết hạn' : 'Đã thanh toán';
  if (order.status === 'PENDING') return 'Chờ thanh toán';
  if (order.status === 'EXPIRED') return 'Đơn hết hạn';
  return 'Đã hủy';
};

const MyPremium = () => {
  const [orders, setOrders] = useState<PremiumOrder[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  useEffect(() => {
    let active = true;
    premiumApi
      .mine()
      .then(items => {
        if (active) setOrders(items);
      })
      .catch(() => {
        if (active) setError('Không tải được danh sách đơn Premium.');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);
  const current = orders.find(
    order => order.status === 'PAID' && (!order.entitlementExpiresAt || Date.parse(order.entitlementExpiresAt) > Date.now()),
  );
  return (
    <main className="premium-page">
      <div className="premium-container">
        <header className="premium-page-header">
          <h1>Gói của tôi</h1>
          <Link to="/premium" className="premium-nav-link">
            Xem các gói <ArrowRight size={18} aria-hidden="true" />
          </Link>
        </header>
        {loading && (
          <p className="premium-message" role="status">
            Đang tải gói của bạn…
          </p>
        )}
        {error && (
          <p className="premium-message premium-error" role="alert">
            {error}
          </p>
        )}
        {!loading && !error && (
          <div className="premium-my-grid">
            <section className="premium-surface premium-current">
              <h2>Gói hiện tại</h2>
              {current ? (
                <div className="premium-current-row">
                  <div>
                    <strong>{current.planName}</strong>
                    <p>
                      {premiumPackageLabel(current.packageType)} · Hết hạn {premiumDate(current.entitlementExpiresAt)}
                    </p>
                  </div>
                  <span className="premium-badge">Đã thanh toán</span>
                </div>
              ) : (
                <div className="premium-empty-content">
                  <PackageOpen size={28} aria-hidden="true" />
                  <p>Bạn chưa có gói Premium còn hạn.</p>
                </div>
              )}
            </section>
            <section className="premium-surface">
              <h2>
                <ReceiptText size={20} /> Lịch sử đơn hàng
              </h2>
              {orders.length === 0 ? (
                <div className="premium-empty-content">
                  <p>Chưa có đơn Premium.</p>
                </div>
              ) : (
                <div className="premium-order-list">
                  {orders.map(order => (
                    <article key={order.orderId} className="premium-order-item">
                      <div>
                        <strong>{order.planName}</strong>
                        <p>
                          Đơn #{order.orderId} · {premiumDate(order.createdAt)}
                        </p>
                      </div>
                      <div>
                        <strong>{premiumMoney(order.amount)}</strong>
                        <span className="premium-badge">{label(order)}</span>
                      </div>
                      <Link to={`/premium/orders/${order.orderId}/payment`}>
                        {order.status === 'PENDING' ? 'Tiếp tục thanh toán' : 'Xem chi tiết'}
                      </Link>
                    </article>
                  ))}
                </div>
              )}
            </section>
          </div>
        )}
      </div>
    </main>
  );
};

export default MyPremium;
