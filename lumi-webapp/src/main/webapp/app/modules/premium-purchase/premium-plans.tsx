import React, { useEffect, useRef, useState } from 'react';
import { ArrowRight, Crown, PackageOpen, UsersRound } from 'lucide-react';
import { Link, useNavigate } from 'react-router';
import { useBodyScrollLock } from 'app/shared/util/use-body-scroll-lock';
import { useAppSelector } from 'app/config/store';
import { Authority } from 'app/shared/jhipster/constants';
import { premiumApi, premiumMoney, premiumPackageLabel, type PremiumOrder, type PremiumPlan } from './premium-api';
import './premium-purchase.scss';

const PremiumPlans = () => {
  const navigate = useNavigate();
  const account = useAppSelector(state => state.authentication.account);
  const isAuthenticated = useAppSelector(state => state.authentication.isAuthenticated);
  const isParent = (account.authorities ?? []).includes(Authority.PARENT);
  const isInstructor = (account.authorities ?? []).includes(Authority.INSTRUCTOR);
  const isBuyer = isParent || isInstructor;
  const [plans, setPlans] = useState<PremiumPlan[]>([]);
  const [myOrders, setMyOrders] = useState<PremiumOrder[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [selected, setSelected] = useState<PremiumPlan | null>(null);
  useBodyScrollLock(selected !== null);
  const [accepted, setAccepted] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [purchaseError, setPurchaseError] = useState('');
  const keysRef = useRef<Record<number, string>>({});

  useEffect(() => {
    let active = true;
    premiumApi
      .plans()
      .then(items => {
        if (active) setPlans(items);
      })
      .catch(() => {
        if (active) setError('Không tải được danh sách gói. Vui lòng thử lại.');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!isBuyer) return;
    let active = true;
    premiumApi
      .mine()
      .then(items => {
        if (active) setMyOrders(items);
      })
      .catch(() => undefined);
    return () => {
      active = false;
    };
  }, [isBuyer]);

  const visiblePlans = plans.filter(
    plan =>
      plan.packageType !== 'INSTRUCTOR_CLASS' &&
      plan.packageType !== 'PARENT_PERSONAL' &&
      (!isAuthenticated ||
        (!isParent && !isInstructor) ||
        (isParent && plan.packageType.startsWith('PARENT_')) ||
        (isInstructor && plan.packageType.startsWith('INSTRUCTOR_'))),
  );

  const blockingOrder = myOrders.find(
    order =>
      (order.status === 'PAID' && (!order.entitlementExpiresAt || Date.parse(order.entitlementExpiresAt) > Date.now())) ||
      (order.status === 'PENDING' && Date.parse(order.expiresAt) > Date.now()),
  );

  const purchase = async () => {
    if (!selected || !accepted || submitting) return;
    setSubmitting(true);
    setPurchaseError('');
    try {
      const key = keysRef.current[selected.id] ?? crypto.randomUUID();
      keysRef.current[selected.id] = key;
      const order = await premiumApi.create(selected.id, key);
      if (order.status === 'EXPIRED') {
        delete keysRef.current[selected.id];
        throw new Error('Đơn cũ đã hết hạn. Hãy xác nhận lại để tạo đơn mới.');
      }
      void navigate(`/premium/orders/${order.orderId}/payment`);
    } catch (failure) {
      setPurchaseError(
        failure instanceof Error && !('response' in failure)
          ? failure.message
          : 'Chưa tạo được đơn. Nếu đã có đơn chờ thanh toán, hãy xem trong Gói của tôi.',
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <main className="premium-page">
      <div className="premium-container">
        <header className="premium-page-header">
          <h1>Chọn gói Premium</h1>
          {isBuyer && (
            <Link to="/premium/my" className="premium-nav-link">
              Gói của tôi <ArrowRight size={18} aria-hidden="true" />
            </Link>
          )}
        </header>

        {loading && (
          <p className="premium-message" role="status">
            Đang tải danh sách gói…
          </p>
        )}
        {error && (
          <p className="premium-message premium-error" role="alert">
            {error}
          </p>
        )}
        {!loading && !error && visiblePlans.length === 0 && (
          <section className="premium-empty-catalog" role="status">
            <span className="premium-empty-icon">
              <PackageOpen size={30} aria-hidden="true" />
            </span>
            <h2>Hiện chưa có gói Premium đang bán.</h2>
          </section>
        )}
        {blockingOrder && (
          <p className="premium-message" role="status">
            Bạn đã có {blockingOrder.status === 'PENDING' ? 'đơn Premium đang chờ thanh toán' : 'gói Premium còn hạn'}.{' '}
            <Link to="/premium/my">Xem gói của tôi →</Link>
          </p>
        )}
        <div className="premium-plan-grid">
          {visiblePlans.map(plan => (
            <article className={`premium-plan-card${selected?.id === plan.id ? ' selected' : ''}`} key={plan.id}>
              <div className="premium-plan-icon">
                {plan.packageType === 'PARENT_FAMILY' ? <UsersRound size={24} /> : <Crown size={24} />}
              </div>
              <span className="premium-plan-type">{premiumPackageLabel(plan.packageType)}</span>
              <h2>{plan.name}</h2>
              <div className="premium-plan-price">{premiumMoney(plan.price)}</div>
              <p className="premium-plan-term">cho {plan.durationDays} ngày</p>
              {isAuthenticated && !isBuyer ? (
                <span className="premium-plan-unavailable">Chỉ phụ huynh và giảng viên được mua</span>
              ) : !plan.paymentReady ? (
                <span className="premium-plan-unavailable">Thanh toán tạm chưa sẵn sàng</span>
              ) : blockingOrder ? (
                <span className="premium-plan-unavailable">
                  {blockingOrder.status === 'PENDING' ? 'Đang có đơn chờ thanh toán' : 'Đã có gói còn hạn'}
                </span>
              ) : isBuyer ? (
                <button
                  type="button"
                  className="premium-button"
                  onClick={() => {
                    setSelected(plan);
                    setAccepted(false);
                    setPurchaseError('');
                  }}
                >
                  Chọn gói
                </button>
              ) : !isAuthenticated ? (
                <Link className="premium-button" to="/login">
                  Đăng nhập để mua
                </Link>
              ) : null}
            </article>
          ))}
        </div>

        {selected && (
          <div
            className="premium-overlay"
            role="presentation"
            onMouseDown={event => event.target === event.currentTarget && !submitting && setSelected(null)}
          >
            <section className="premium-dialog" role="dialog" aria-modal="true" aria-labelledby="premium-confirm-title">
              <button type="button" className="premium-close" aria-label="Đóng" disabled={submitting} onClick={() => setSelected(null)}>
                ×
              </button>
              <h2 id="premium-confirm-title">Xác nhận mua {selected.name}</h2>
              <dl className="premium-summary">
                <div>
                  <dt>Loại gói</dt>
                  <dd>{premiumPackageLabel(selected.packageType)}</dd>
                </div>
                <div>
                  <dt>Thời hạn</dt>
                  <dd>{selected.durationDays} ngày từ khi thanh toán thành công</dd>
                </div>
                <div>
                  <dt>Thanh toán</dt>
                  <dd>{premiumMoney(selected.price)}</dd>
                </div>
              </dl>
              <label className="premium-confirm-check">
                <input type="checkbox" checked={accepted} onChange={event => setAccepted(event.target.checked)} /> Tôi xác nhận loại gói,
                thời hạn và số tiền trên.
              </label>
              {purchaseError && (
                <p className="premium-message premium-error" role="alert">
                  {purchaseError} <Link to="/premium/my">Gói của tôi</Link>
                </p>
              )}
              <button type="button" className="premium-button" disabled={!accepted || submitting} onClick={() => void purchase()}>
                {submitting ? 'Đang tạo đơn…' : 'Tiếp tục thanh toán'}
              </button>
            </section>
          </div>
        )}
      </div>
    </main>
  );
};

export default PremiumPlans;
