import React from 'react';
import { Link } from 'react-router';
import dayjs from 'dayjs';

import { useAppSelector } from 'app/config/store';
import { Authority } from 'app/shared/jhipster/constants';
import { usePurchaseHistory } from './use-purchase-history';
import type { CourseOrderHistoryItem } from './course-purchase.model';
import { amountLabel } from './purchase-shared';

import './course-purchase.scss';

const statusLabels: Record<CourseOrderHistoryItem['status'], string> = {
  PAID: 'Đã thanh toán',
  REFUNDED: 'Đã hoàn tiền',
};

const timeLabel = (value: string | null | undefined) => (value ? dayjs(value).format('DD/MM/YYYY HH:mm') : '—');

// "Hoàn tiền" chỉ hiện khi BE xác nhận đơn còn trong hạn 7 ngày và chưa có yêu cầu nào.
const OrderActions = ({ order }: { order: CourseOrderHistoryItem }) => (
  <div className="history-actions">
    <Link to={`/course-orders/${order.orderId}/receipt`}>Xem biên nhận</Link>
    {order.refundable && <Link to={`/refund-requests?orderId=${order.orderId}`}>Hoàn tiền</Link>}
  </div>
);

const PurchaseHistory = () => {
  const isParent = useAppSelector(
    state => state.authentication.isAuthenticated && (state.authentication.account.authorities ?? []).includes(Authority.PARENT),
  );
  const { data, error, loading, page, setPage, reload } = usePurchaseHistory(isParent);
  const orders = data?.content ?? [];
  const pageCount = Math.max(data?.totalPages ?? 1, 1);

  if (!isParent)
    return (
      <main className="lumi-course-purchase">
        <p className="purchase-feedback">Chỉ phụ huynh được xem lịch sử mua hàng.</p>
      </main>
    );

  return (
    <main className="lumi-course-purchase lumi-purchase-history">
      <div className="purchase-content">
        <header className="purchase-heading">
          <h1>Lịch sử mua hàng</h1>
          <p>Các khóa học bạn đã thanh toán cho con, đơn mới nhất ở trên cùng.</p>
        </header>
        {loading && (
          <p className="purchase-feedback" role="status">
            Đang tải lịch sử mua hàng…
          </p>
        )}
        {error && (
          <div className="purchase-feedback" role="alert">
            <p>{error}</p>
            <button className="purchase-text-button" type="button" onClick={reload}>
              Thử lại
            </button>
          </div>
        )}
        {data && orders.length === 0 && (
          <section className="purchase-panel history-empty">
            <p>Bạn chưa thanh toán khóa học nào.</p>
            <Link to="/courses">Khám phá khóa học →</Link>
          </section>
        )}
        {orders.length > 0 && (
          <section className="purchase-panel history-panel">
            <div className="history-table-wrap">
              <table className="history-table">
                <thead>
                  <tr>
                    <th scope="col">Mã đơn</th>
                    <th scope="col">Khóa học</th>
                    <th scope="col">Học sinh</th>
                    <th scope="col" className="history-amount">
                      Số tiền
                    </th>
                    <th scope="col">Trạng thái</th>
                    <th scope="col">Ngày thanh toán</th>
                    <th scope="col">Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {orders.map(order => (
                    <tr key={order.orderId}>
                      <td>{order.orderCode}</td>
                      <td>{order.courseTitle}</td>
                      <td>{order.studentName}</td>
                      <td className="history-amount">{amountLabel(order.finalPrice)}</td>
                      <td>
                        <span className={`history-status history-status-${order.status.toLowerCase()}`}>{statusLabels[order.status]}</span>
                      </td>
                      <td>{timeLabel(order.paidAt)}</td>
                      <td>
                        <OrderActions order={order} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="history-pagination">
              <span>
                {pageCount > 1 ? `Trang ${page + 1}/${pageCount} · ` : ''}
                {data?.totalElements ?? 0} đơn
              </span>
              {pageCount > 1 && (
                <div>
                  <button
                    type="button"
                    className="payment-secondary-button"
                    disabled={loading || page === 0}
                    onClick={() => setPage(page - 1)}
                  >
                    Trước
                  </button>
                  <button
                    type="button"
                    className="payment-secondary-button"
                    disabled={loading || page + 1 >= pageCount}
                    onClick={() => setPage(page + 1)}
                  >
                    Sau
                  </button>
                </div>
              )}
            </div>
          </section>
        )}
      </div>
    </main>
  );
};

export default PurchaseHistory;
