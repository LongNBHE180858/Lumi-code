import React, { useCallback, useEffect, useRef, useState } from 'react';
import { ArrowLeft, CheckCircle2, Clock3, Copy } from 'lucide-react';
import { Link, useParams } from 'react-router';
import { premiumApi, premiumDate, premiumMoney, premiumPackageLabel, type PremiumBankInfo, type PremiumOrder } from './premium-api';
import './premium-purchase.scss';

const CopyField = ({ label, value }: { label: string; value: string }) => {
  const [copied, setCopied] = useState(false);
  return (
    <div className="premium-copy-field">
      <dt>{label}</dt>
      <dd>
        <strong>{value}</strong>
        <button
          type="button"
          aria-label={`Sao chép ${label}`}
          onClick={() =>
            void navigator.clipboard
              .writeText(value)
              .then(() => setCopied(true))
              .catch(() => setCopied(false))
          }
        >
          <Copy size={15} />
          {copied ? 'Đã sao chép' : 'Sao chép'}
        </button>
      </dd>
    </div>
  );
};

const PremiumPayment = () => {
  const { orderId: rawOrderId } = useParams<{ orderId: string }>();
  const parsed = Number(rawOrderId);
  const orderId = rawOrderId && /^\d+$/.test(rawOrderId) && Number.isSafeInteger(parsed) && parsed > 0 ? parsed : null;
  const [order, setOrder] = useState<PremiumOrder | null>(null);
  const [bank, setBank] = useState<PremiumBankInfo | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [remaining, setRemaining] = useState(0);
  const deadlineRef = useRef(0);
  const runningRef = useRef(false);

  const refresh = useCallback(async () => {
    if (orderId === null || runningRef.current || document.hidden) return;
    runningRef.current = true;
    try {
      const current = await premiumApi.order(orderId);
      if (current.orderId !== orderId) throw new Error('Thông tin đơn hàng không hợp lệ.');
      setOrder(current);
      deadlineRef.current = performance.now() + Math.max(0, Date.parse(current.expiresAt) - Date.parse(current.serverTime));
      setRemaining(Math.max(0, Math.ceil((deadlineRef.current - performance.now()) / 1000)));
      if (current.status === 'PENDING' && current.paymentRequired) {
        const payment = await premiumApi.payment(orderId);
        if (payment.orderId !== orderId) throw new Error('Thông tin thanh toán không hợp lệ.');
        if (payment.status !== 'PENDING' || !payment.paymentRequired) {
          setBank(null);
          setOrder({ ...current, status: payment.status, paymentRequired: payment.paymentRequired });
        } else if (
          payment.paymentInfo?.amount === current.amount &&
          payment.paymentInfo.currency === 'VND' &&
          payment.paymentInfo.qrImageUrl.startsWith('https://')
        ) {
          setBank(payment.paymentInfo);
        } else {
          setBank(null);
          throw new Error('Thông tin chuyển khoản không khớp đơn hàng. Vui lòng thử lại.');
        }
      } else {
        setBank(null);
      }
      setError('');
    } catch (failure) {
      setBank(null);
      setError(
        failure instanceof Error && !('response' in failure)
          ? failure.message
          : 'Chưa kiểm tra được thanh toán. Vui lòng thử lại; không chuyển tiền lần nữa.',
      );
    } finally {
      setLoading(false);
      runningRef.current = false;
    }
  }, [orderId]);

  useEffect(() => {
    if (orderId === null) {
      setLoading(false);
      return;
    }
    setLoading(true);
    void refresh();
    const poller = window.setInterval(() => void refresh(), 5000);
    const ticker = window.setInterval(() => setRemaining(Math.max(0, Math.ceil((deadlineRef.current - performance.now()) / 1000))), 1000);
    const onVisibility = () => {
      if (document.hidden) setBank(null);
      else void refresh();
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      clearInterval(poller);
      clearInterval(ticker);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [orderId, refresh]);

  const showQr = order?.status === 'PENDING' && remaining > 0 && bank;
  return (
    <main className="premium-page">
      <div className="premium-container premium-narrow">
        <header className="premium-page-header">
          <div>
            <h1>{order?.status === 'PAID' ? 'Thanh toán thành công' : 'Thanh toán gói Premium'}</h1>
            {order && <p>Đơn #{order.orderId}</p>}
          </div>
          <Link to="/premium/my" className="premium-nav-link">
            <ArrowLeft size={18} aria-hidden="true" /> Gói của tôi
          </Link>
        </header>
        {orderId === null && (
          <p className="premium-message premium-error" role="alert">
            Mã đơn hàng không hợp lệ.
          </p>
        )}
        {loading && (
          <p className="premium-message" role="status">
            Đang kiểm tra đơn hàng…
          </p>
        )}
        {error && (
          <p className="premium-message premium-error" role="alert">
            {error}{' '}
            <button type="button" className="premium-inline-button" onClick={() => void refresh()}>
              Thử lại
            </button>
          </p>
        )}
        {order && (
          <div className="premium-payment-layout">
            <section className="premium-surface">
              {showQr ? (
                <>
                  <div className="premium-payment-title">
                    <h2>Quét QR để thanh toán</h2>
                    <span>
                      <Clock3 size={16} /> {String(Math.floor(remaining / 60)).padStart(2, '0')}:{String(remaining % 60).padStart(2, '0')}
                    </span>
                  </div>
                  <div className="premium-qr-wrap">
                    <img src={bank.qrImageUrl} alt={`Mã QR thanh toán đơn LUMI${order.orderId}`} />
                  </div>
                  <dl className="premium-bank-fields">
                    <CopyField label="Ngân hàng" value={bank.bankName} />
                    <CopyField label="Chủ tài khoản" value={bank.accountName} />
                    <CopyField label="Số tài khoản" value={bank.accountNumber} />
                    <CopyField label="Số tiền" value={String(bank.amount)} />
                    <CopyField label="Nội dung chuyển khoản" value={bank.transferContent} />
                  </dl>
                  <p className="premium-payment-note">
                    Giữ đúng số tiền và nội dung chuyển khoản. Trang sẽ tự cập nhật khi ngân hàng xác nhận giao dịch.
                  </p>
                </>
              ) : (
                <div className="premium-payment-result" role="status">
                  {order.status === 'PAID' ? <CheckCircle2 size={44} /> : <Clock3 size={44} />}
                  <h2>
                    {order.status === 'PAID'
                      ? 'Đã ghi nhận gói Premium'
                      : order.status === 'EXPIRED' || remaining === 0
                        ? 'Đơn đã hết hạn hoặc đang xác nhận'
                        : 'Đang chờ thanh toán'}
                  </h2>
                  <p>
                    {order.status === 'PAID'
                      ? 'Thanh toán đã được xác nhận. Bạn có thể xem gói trong Gói của tôi.'
                      : 'Nếu đã chuyển tiền, hãy đợi hệ thống đối soát hoặc liên hệ hỗ trợ. Không chuyển tiền theo mã QR đã hết hạn.'}
                  </p>
                  <Link className="premium-button" to="/premium/my">
                    Xem gói của tôi
                  </Link>
                </div>
              )}
            </section>
            <aside className="premium-surface premium-order-aside">
              <h2>Chi tiết đơn</h2>
              <dl className="premium-summary">
                <div>
                  <dt>Gói</dt>
                  <dd>{order.planName}</dd>
                </div>
                <div>
                  <dt>Loại</dt>
                  <dd>{premiumPackageLabel(order.packageType)}</dd>
                </div>
                <div>
                  <dt>Ngày tạo</dt>
                  <dd>{premiumDate(order.createdAt)}</dd>
                </div>
                <div>
                  <dt>Tổng thanh toán</dt>
                  <dd>{premiumMoney(order.amount)}</dd>
                </div>
                {order.paidAt && (
                  <div>
                    <dt>Đã thanh toán</dt>
                    <dd>{premiumDate(order.paidAt)}</dd>
                  </div>
                )}
                {order.entitlementExpiresAt && (
                  <div>
                    <dt>Hết hạn</dt>
                    <dd>{premiumDate(order.entitlementExpiresAt)}</dd>
                  </div>
                )}
              </dl>
            </aside>
          </div>
        )}
      </div>
    </main>
  );
};

export default PremiumPayment;
