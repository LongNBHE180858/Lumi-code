import React, { useCallback, useEffect, useState } from 'react';
import { useSearchParams } from 'react-router';
import { dateLabel, errorLabel, financeApi, moneyLabel, statusLabel, type RefundEligibleOrderView, type RefundView } from './finance-api';
import BankSelector from './bank-selector';
import './finance.scss';

const ParentRefunds = () => {
  const [search] = useSearchParams();
  const [requests, setRequests] = useState<RefundView[]>([]);
  const [eligibleOrders, setEligibleOrders] = useState<RefundEligibleOrderView[]>([]);
  const [orderId, setOrderId] = useState('');
  const [ordersLoading, setOrdersLoading] = useState(true);
  const [reason, setReason] = useState('');
  const [bankCode, setBankCode] = useState('');
  const [bankAccount, setBankAccount] = useState('');
  const [accountHolderName, setAccountHolderName] = useState('');
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);
  const load = useCallback(async () => {
    try {
      const [refunded, eligible] = await Promise.all([financeApi.myRefunds(), financeApi.eligibleRefundOrders()]);
      setRequests(refunded);
      setEligibleOrders(eligible);
      setOrderId(current => {
        const selected = current || search.get('orderId') || '';
        return eligible.some(order => String(order.orderId) === selected) ? selected : '';
      });
      setError('');
    } catch (failure) {
      setError(errorLabel(failure));
    } finally {
      setOrdersLoading(false);
    }
  }, [search]);
  useEffect(() => {
    void load();
  }, [load]);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!eligibleOrders.some(order => String(order.orderId) === orderId)) {
      setError('Vui lòng chọn đơn hàng đủ điều kiện hoàn tiền.');
      return;
    }
    if (!bankCode) {
      setError('Vui lòng chọn ngân hàng nhận tiền từ danh sách gợi ý.');
      return;
    }
    setSaving(true);
    setError('');
    setMessage('');
    try {
      await financeApi.requestRefund({ orderId: Number(orderId), reason, bankCode, bankAccount, accountHolderName });
      setReason('');
      setOrderId('');
      setMessage('Đã gửi yêu cầu. Quyền học được giữ nguyên trong lúc chờ duyệt.');
      await load();
    } catch (failure) {
      setError(errorLabel(failure));
    } finally {
      setSaving(false);
    }
  };

  return (
    <main className="finance-page">
      <h1>Yêu cầu hoàn tiền</h1>
      <p>Đơn thanh toán chưa đủ 7 ngày và học sinh đã học dưới 20% khóa học có thể yêu cầu hoàn 80% số tiền đã trả.</p>
      {error && (
        <p className="finance-error" role="alert">
          {error}
        </p>
      )}
      {message && (
        <p className="finance-success" role="status">
          {message}
        </p>
      )}
      <section className="finance-card">
        <h2>Gửi yêu cầu</h2>
        <form onSubmit={event => void submit(event)}>
          <div className="finance-grid">
            <label className="finance-field">
              <span>
                Đơn hàng{' '}
                <span className="finance-required" aria-hidden="true">
                  *
                </span>
              </span>
              <select
                required
                value={orderId}
                disabled={ordersLoading || eligibleOrders.length === 0}
                onChange={event => setOrderId(event.target.value)}
              >
                <option value="">
                  {ordersLoading ? 'Đang tải đơn hàng...' : eligibleOrders.length ? 'Chọn đơn hàng' : 'Không có đơn hàng có thể hoàn'}
                </option>
                {eligibleOrders.map(order => (
                  <option key={order.orderId} value={order.orderId}>
                    {`***${String(order.orderId).slice(-3).padStart(3, '0')} · ${order.courseTitle}`}
                  </option>
                ))}
              </select>
            </label>
            <BankSelector bankCode={bankCode} onChange={setBankCode} label="Ngân hàng nhận tiền" required />
            <label className="finance-field">
              <span>
                Số tài khoản{' '}
                <span className="finance-required" aria-hidden="true">
                  *
                </span>
              </span>
              <input required maxLength={100} value={bankAccount} onChange={event => setBankAccount(event.target.value)} />
            </label>
            <label className="finance-field">
              <span>
                Tên chủ tài khoản{' '}
                <span className="finance-required" aria-hidden="true">
                  *
                </span>
              </span>
              <input required maxLength={255} value={accountHolderName} onChange={event => setAccountHolderName(event.target.value)} />
            </label>
          </div>
          <label className="finance-field">
            <span>
              Lý do hoàn tiền{' '}
              <span className="finance-required" aria-hidden="true">
                *
              </span>
            </span>
            <textarea required value={reason} onChange={event => setReason(event.target.value)} />
          </label>
          <button className="finance-button" type="submit" disabled={saving}>
            Gửi yêu cầu hoàn tiền
          </button>
        </form>
      </section>
      <section className="finance-card">
        <h2>Yêu cầu của tôi</h2>
        <div className="finance-table-wrap">
          <table className="finance-table">
            <thead>
              <tr>
                <th>Mã</th>
                <th>Đơn hàng</th>
                <th>Số tiền hoàn</th>
                <th>Ngày gửi</th>
                <th>Trạng thái</th>
                <th>Kết quả</th>
              </tr>
            </thead>
            <tbody>
              {requests.map(item => (
                <tr key={item.id}>
                  <td>#{item.id}</td>
                  <td>#{item.orderId}</td>
                  <td>{moneyLabel(item.amount)}</td>
                  <td>{dateLabel(item.createdAt)}</td>
                  <td>{statusLabel(item.status)}</td>
                  <td>{item.reviewNote ?? item.refundReference ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {requests.length === 0 && <p>Chưa có yêu cầu hoàn tiền.</p>}
        </div>
      </section>
    </main>
  );
};

export default ParentRefunds;
