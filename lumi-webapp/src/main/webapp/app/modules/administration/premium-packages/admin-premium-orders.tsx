import React, { useEffect, useState } from 'react';
import {
  premiumApi,
  premiumDate,
  premiumMoney,
  premiumOrdersPageSize,
  type AdminPremiumOrder,
} from 'app/modules/premium-purchase/premium-api';
import AdminPremiumPagination from './admin-premium-pagination';
import './admin-premium-packages.scss';

const reviewLabels: Record<string, string> = {
  ORDER_DATA_INVALID: 'Dữ liệu đơn không hợp lệ',
  ORDER_ALREADY_PAID: 'Đơn đã thanh toán',
  ORDER_NOT_PAYABLE: 'Đơn không thể thanh toán',
  PACKAGE_DISCONTINUED: 'Gói đã ngừng bán',
  AMOUNT_MISMATCH: 'Sai số tiền',
  TRANSACTION_TIME_INVALID: 'Thời gian giao dịch không hợp lệ',
  PAYMENT_AFTER_DEADLINE: 'Chuyển khoản sau hạn',
  ACCOUNT_NOT_ELIGIBLE: 'Tài khoản không hợp lệ',
  ACTIVE_PREMIUM_EXISTS: 'Đã có gói còn hạn',
  ORDER_DURATION_INVALID: 'Thời hạn gói không hợp lệ',
};

const AdminPremiumOrders = () => {
  const [items, setItems] = useState<AdminPremiumOrder[]>([]);
  const [page, setPage] = useState(0);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    premiumApi
      .adminOrders(page)
      .then(result => {
        if (!active) return;
        setItems(result.content);
        setTotal(result.totalElements);
      })
      .catch(() => {
        if (active) {
          setItems([]);
          setError('Không tải được đơn Premium.');
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [page]);
  return (
    <section className="admin-premium-card" id="premium-orders">
      <div className="admin-premium-heading">
        <div>
          <h2>Đơn mua Premium</h2>
          <p>Theo dõi thanh toán và thời hạn gói đã mua.</p>
        </div>
      </div>
      {error && (
        <p className="admin-premium-error" role="alert">
          {error}
        </p>
      )}
      <div className="admin-premium-table-wrap">
        <table>
          <thead>
            <tr>
              <th>Mã đơn</th>
              <th>Người mua</th>
              <th>Gói</th>
              <th>Giá</th>
              <th>Trạng thái</th>
              <th>Ngày mua</th>
              <th>Hết hạn gói</th>
              <th>Mã giao dịch</th>
              <th>Cần đối soát</th>
            </tr>
          </thead>
          <tbody>
            {items.map(({ order, buyerLogin, paymentReference, reviewReason }) => (
              <tr key={order.orderId}>
                <td>#{order.orderId}</td>
                <td>{buyerLogin}</td>
                <td>{order.planName}</td>
                <td>{premiumMoney(order.amount)}</td>
                <td>
                  <span className={`admin-premium-status${order.status === 'PAID' ? ' active' : ''}`}>
                    {order.status === 'PAID'
                      ? 'Đã thanh toán'
                      : order.status === 'PENDING'
                        ? 'Chờ thanh toán'
                        : order.status === 'EXPIRED'
                          ? 'Hết hạn'
                          : 'Đã hủy'}
                  </span>
                </td>
                <td>{premiumDate(order.paidAt ?? order.createdAt)}</td>
                <td>{premiumDate(order.entitlementExpiresAt)}</td>
                <td>{paymentReference ?? '—'}</td>
                <td>{reviewReason ? (reviewLabels[reviewReason] ?? reviewReason) : '—'}</td>
              </tr>
            ))}
            {!loading && items.length === 0 && (
              <tr>
                <td colSpan={9} className="admin-premium-empty">
                  Chưa có đơn Premium.
                </td>
              </tr>
            )}
            {loading && (
              <tr>
                <td colSpan={9} className="admin-premium-empty">
                  Đang tải danh sách…
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      <AdminPremiumPagination
        page={page}
        pageSize={premiumOrdersPageSize}
        total={total}
        itemCount={items.length}
        itemLabel="đơn"
        ariaLabel="Phân trang đơn Premium"
        loading={loading}
        onPageChange={setPage}
      />
    </section>
  );
};

export default AdminPremiumOrders;
