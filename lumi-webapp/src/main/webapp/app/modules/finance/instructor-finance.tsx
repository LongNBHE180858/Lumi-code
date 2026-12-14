import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router';
import { getMyTaxVerification } from 'app/modules/profile/profile.api';
import type { TaxVerificationView } from 'app/modules/profile/profile.model';
import {
  dateLabel,
  errorLabel,
  financeApi,
  moneyLabel,
  statusLabel,
  type PayoutView,
  type CursorPage,
  type TransactionView,
  type TaxRecordView,
  type WalletView,
} from './finance-api';
import './finance.scss';

const transactionTypeLabel = (type: string) =>
  ({ SALE: 'Doanh thu', REFUND: 'Hoàn tiền', PAYOUT: 'Rút tiền', ADJUSTMENT: 'Điều chỉnh' })[type] ?? type;

const bucketLabel = (bucket: string) => ({ PENDING: 'Tạm khóa', AVAILABLE: 'Có thể rút' })[bucket] ?? bucket;

const remittanceLabel = (status: string) =>
  ({
    HELD: 'LUMI đang giữ',
    PARTIAL: 'Đã nộp một phần',
    REMITTED: 'Đã nộp thay',
    ADJUSTMENT_REQUIRED: 'Nộp thừa, chờ xử lý',
    WAITING_PERIOD: 'Chờ hết hạn hoàn tiền',
    REFUND_PENDING: 'Đang xử lý hoàn tiền',
    LEGACY_REVIEW: 'Đơn cũ cần đối soát',
    NONE: 'Không phát sinh',
  })[status] ?? status;

const AutoLoadMore = ({
  scrollRoot,
  cursor,
  nextCursor,
  loading,
  error,
  onLoad,
  onRetry,
}: {
  scrollRoot: React.RefObject<HTMLDivElement | null>;
  cursor: string | null;
  nextCursor: string | null;
  loading: boolean;
  error: string;
  onLoad: (cursor: string) => void;
  onRetry: () => void;
}) => {
  const markerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (
      loading ||
      error ||
      !nextCursor ||
      nextCursor === cursor ||
      !scrollRoot.current ||
      !markerRef.current ||
      typeof IntersectionObserver === 'undefined'
    )
      return;
    const observer = new IntersectionObserver(
      entries => {
        if (entries.some(entry => entry.isIntersecting)) onLoad(nextCursor);
      },
      { root: scrollRoot.current, rootMargin: '120px 0px' },
    );
    observer.observe(markerRef.current);
    return () => observer.disconnect();
  }, [scrollRoot, cursor, nextCursor, loading, error, onLoad]);

  return (
    <div ref={markerRef} className="instructor-wallet-load-state" role="status">
      {error ? (
        <>
          <span>{error}</span>
          <button type="button" className="finance-secondary" onClick={onRetry}>
            Tải lại
          </button>
        </>
      ) : loading ? (
        'Đang tải...'
      ) : nextCursor ? (
        'Cuộn xuống để xem thêm'
      ) : (
        'Đã hiển thị tất cả'
      )}
    </div>
  );
};

const InstructorFinance = () => {
  const [wallet, setWallet] = useState<WalletView | null>(null);
  const [payoutPage, setPayoutPage] = useState<CursorPage<PayoutView>>({ items: [], nextCursor: null });
  const [transactionPage, setTransactionPage] = useState<CursorPage<TransactionView>>({ items: [], nextCursor: null });
  const [taxPage, setTaxPage] = useState<CursorPage<TaxRecordView>>({ items: [], nextCursor: null });
  const [payoutCursor, setPayoutCursor] = useState<string | null>(null);
  const [transactionCursor, setTransactionCursor] = useState<string | null>(null);
  const [taxCursor, setTaxCursor] = useState<string | null>(null);
  const payoutRootRef = useRef<HTMLDivElement>(null);
  const transactionRootRef = useRef<HTMLDivElement>(null);
  const taxRootRef = useRef<HTMLDivElement>(null);
  const [payoutStatus, setPayoutStatus] = useState('');
  const [transactionType, setTransactionType] = useState('');
  const [transactionBucket, setTransactionBucket] = useState('');
  const [transactionSearchInput, setTransactionSearchInput] = useState('');
  const [transactionSearch, setTransactionSearch] = useState('');
  const [taxSearchInput, setTaxSearchInput] = useState('');
  const [taxSearch, setTaxSearch] = useState('');
  const [payoutRequestVersion, setPayoutRequestVersion] = useState(0);
  const [transactionRequestVersion, setTransactionRequestVersion] = useState(0);
  const [taxRequestVersion, setTaxRequestVersion] = useState(0);
  const [payoutsLoading, setPayoutsLoading] = useState(true);
  const [transactionsLoading, setTransactionsLoading] = useState(true);
  const [taxesLoading, setTaxesLoading] = useState(true);
  const [payoutError, setPayoutError] = useState('');
  const [transactionError, setTransactionError] = useState('');
  const [taxError, setTaxError] = useState('');
  const [taxProfile, setTaxProfile] = useState<TaxVerificationView | null>(null);
  const [amount, setAmount] = useState('');
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);
  const load = useCallback(async () => {
    try {
      const [nextWallet, nextTaxProfile] = await Promise.all([financeApi.wallet(), getMyTaxVerification().catch(() => null)]);
      setWallet(nextWallet);
      setTaxProfile(nextTaxProfile);
      setError('');
    } catch (failure) {
      setError(errorLabel(failure));
    }
  }, []);
  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    let active = true;
    setPayoutsLoading(true);
    setPayoutError('');
    financeApi
      .myPayouts({ cursor: payoutCursor ?? undefined, status: payoutStatus || undefined })
      .then(page => {
        if (active)
          setPayoutPage(current => ({ items: payoutCursor ? [...current.items, ...page.items] : page.items, nextCursor: page.nextCursor }));
      })
      .catch(failure => {
        if (active) setPayoutError(errorLabel(failure));
      })
      .finally(() => {
        if (active) setPayoutsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [payoutCursor, payoutStatus, payoutRequestVersion]);

  useEffect(() => {
    let active = true;
    setTransactionsLoading(true);
    setTransactionError('');
    financeApi
      .transactions({
        cursor: transactionCursor ?? undefined,
        type: transactionType || undefined,
        bucket: transactionBucket || undefined,
        search: transactionSearch || undefined,
      })
      .then(page => {
        if (active)
          setTransactionPage(current => ({
            items: transactionCursor ? [...current.items, ...page.items] : page.items,
            nextCursor: page.nextCursor,
          }));
      })
      .catch(failure => {
        if (active) setTransactionError(errorLabel(failure));
      })
      .finally(() => {
        if (active) setTransactionsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [transactionCursor, transactionType, transactionBucket, transactionSearch, transactionRequestVersion]);

  useEffect(() => {
    let active = true;
    setTaxesLoading(true);
    setTaxError('');
    financeApi
      .taxes({ cursor: taxCursor ?? undefined, search: taxSearch || undefined })
      .then(page => {
        if (active)
          setTaxPage(current => ({ items: taxCursor ? [...current.items, ...page.items] : page.items, nextCursor: page.nextCursor }));
      })
      .catch(failure => {
        if (active) setTaxError(errorLabel(failure));
      })
      .finally(() => {
        if (active) setTaxesLoading(false);
      });
    return () => {
      active = false;
    };
  }, [taxCursor, taxSearch, taxRequestVersion]);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (taxProfile?.status !== 'APPROVED') {
      setError('Cần có hồ sơ ngân hàng đã được duyệt trước khi gửi yêu cầu rút tiền.');
      return;
    }
    setSaving(true);
    setError('');
    setMessage('');
    try {
      await financeApi.requestPayout({ amount: Number(amount) });
      setAmount('');
      setMessage('Đã gửi yêu cầu rút tiền. Số tiền được giữ trong khi chờ admin xử lý.');
      await load();
      setPayoutCursor(null);
      setPayoutPage({ items: [], nextCursor: null });
      setPayoutRequestVersion(version => version + 1);
    } catch (failure) {
      setError(errorLabel(failure));
    } finally {
      setSaving(false);
    }
  };

  return (
    <main className="finance-page instructor-wallet">
      <nav className="instructor-wallet-breadcrumb" aria-label="Đường dẫn điều hướng">
        <Link to="/">Trang chủ</Link>
        <span aria-hidden="true">›</span>
        <span aria-current="page">Ví giảng viên</span>
      </nav>
      <div className="instructor-wallet-heading">
        <h1>Ví giảng viên</h1>
        <p>Theo dõi số dư, yêu cầu rút tiền và các giao dịch của bạn.</p>
      </div>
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
      <div className="instructor-wallet-balances">
        <section className="finance-card instructor-wallet-balance">
          <h2>Tạm khóa</h2>
          <strong>{wallet ? moneyLabel(wallet.pendingAmount) : 'Đang tải...'}</strong>
          <small>Doanh thu đang chờ đủ điều kiện rút</small>
        </section>
        <section className="finance-card instructor-wallet-balance instructor-wallet-balance-primary">
          <h2>Có thể rút</h2>
          <strong>{wallet ? moneyLabel(wallet.availableAmount) : 'Đang tải...'}</strong>
          <small>Số dư hiện có thể yêu cầu rút</small>
        </section>
        <section className="finance-card instructor-wallet-balance">
          <h2>Đang xử lý rút</h2>
          <strong>{wallet ? moneyLabel(wallet.processingPayoutAmount) : 'Đang tải...'}</strong>
          <small>Yêu cầu chờ duyệt hoặc chờ chuyển khoản</small>
        </section>
      </div>
      <section className="finance-card instructor-wallet-section">
        <div className="instructor-wallet-section-heading">
          <div>
            <h2>Yêu cầu rút tiền</h2>
            <p>Chuyển về tài khoản ngân hàng đã được xác minh.</p>
          </div>
        </div>
        <p>Mỗi yêu cầu từ 50.000 đến 10.000.000 ₫, tối đa một yêu cầu mỗi ngày và không vượt số dư có thể rút.</p>
        {taxProfile?.status === 'APPROVED' ? (
          <p>
            Tài khoản nhận: {taxProfile.bankName || taxProfile.bankCode} · {taxProfile.maskedBankAccount} · {taxProfile.accountHolderName}
          </p>
        ) : (
          <p>
            Để rút tiền, hãy <Link to="/profile#tax-bank-verification">hoàn tất xác minh tài khoản ngân hàng</Link>.
          </p>
        )}
        <form className="instructor-wallet-withdrawal" onSubmit={event => void submit(event)}>
          <div>
            <label className="finance-field">
              Số tiền muốn rút
              <input
                required
                type="number"
                min="50000"
                max="10000000"
                step="1"
                value={amount}
                onChange={event => setAmount(event.target.value)}
              />
            </label>
          </div>
          <button
            className="finance-button"
            disabled={saving || !wallet || taxProfile?.status !== 'APPROVED' || Number(amount) > wallet.availableAmount}
            type="submit"
          >
            Gửi yêu cầu
          </button>
        </form>
      </section>
      <section className="finance-card instructor-wallet-section">
        <div className="instructor-wallet-section-heading">
          <div>
            <h2>Lịch sử yêu cầu rút tiền</h2>
            <p>Theo dõi từng yêu cầu và kết quả xử lý.</p>
          </div>
          <label className="instructor-wallet-filter">
            <span>Trạng thái</span>
            <select
              value={payoutStatus}
              onChange={event => {
                setPayoutStatus(event.target.value);
                setPayoutCursor(null);
                setPayoutPage({ items: [], nextCursor: null });
              }}
            >
              <option value="">Tất cả</option>
              <option value="PENDING">Chờ duyệt</option>
              <option value="APPROVED">Chờ chuyển khoản</option>
              <option value="COMPLETED">Hoàn tất</option>
              <option value="REJECTED">Từ chối</option>
            </select>
          </label>
        </div>
        <div className="finance-table-wrap instructor-wallet-list" ref={payoutRootRef}>
          <table className="finance-table">
            <thead>
              <tr>
                <th>Mã</th>
                <th>Số tiền</th>
                <th>Ngày gửi</th>
                <th>Trạng thái</th>
                <th>Kết quả</th>
              </tr>
            </thead>
            <tbody>
              {payoutPage.items.map(item => (
                <tr key={item.id}>
                  <td className="instructor-wallet-strong">#{item.id}</td>
                  <td className="instructor-wallet-strong">{moneyLabel(item.amount)}</td>
                  <td>{dateLabel(item.createdAt)}</td>
                  <td>
                    <span className={`instructor-wallet-status instructor-wallet-status-${item.status.toLowerCase()}`}>
                      {statusLabel(item.status)}
                    </span>
                  </td>
                  <td>{item.rejectionReason ?? item.transferReference ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {!payoutsLoading && !payoutError && payoutPage.items.length === 0 && <p>Không có yêu cầu rút tiền phù hợp.</p>}
          <AutoLoadMore
            scrollRoot={payoutRootRef}
            cursor={payoutCursor}
            nextCursor={payoutPage.nextCursor}
            loading={payoutsLoading}
            error={payoutError}
            onLoad={setPayoutCursor}
            onRetry={() => setPayoutRequestVersion(version => version + 1)}
          />
        </div>
      </section>
      <section className="finance-card instructor-wallet-section">
        <div className="instructor-wallet-section-heading">
          <div>
            <h2>Thuế LUMI giữ để nộp thay</h2>
            <p>Khoản thuế theo từng đơn và chứng từ nộp thay.</p>
          </div>
          <form
            className="instructor-wallet-search"
            onSubmit={event => {
              event.preventDefault();
              setTaxSearch(taxSearchInput.trim());
              setTaxCursor(null);
              setTaxPage({ items: [], nextCursor: null });
              setTaxRequestVersion(version => version + 1);
            }}
          >
            <input
              aria-label="Tìm đơn hàng trong danh sách thuế"
              placeholder="Mã đơn hàng"
              value={taxSearchInput}
              onChange={event => setTaxSearchInput(event.target.value)}
            />
            <button className="finance-secondary" type="submit">
              Tìm
            </button>
          </form>
        </div>
        <div className="finance-table-wrap instructor-wallet-list" ref={taxRootRef}>
          <table className="finance-table">
            <thead>
              <tr>
                <th>Đơn hàng</th>
                <th>Ngày thanh toán</th>
                <th>Thuế giảng viên</th>
                <th>Đối soát</th>
                <th>Trạng thái</th>
                <th>Chứng từ</th>
              </tr>
            </thead>
            <tbody>
              {taxPage.items.map(item => (
                <tr key={item.orderId}>
                  <td className="instructor-wallet-strong">#{item.orderId}</td>
                  <td>{dateLabel(item.paidAt)}</td>
                  <td>
                    <div className="instructor-wallet-stack">
                      <span>GTGT: {moneyLabel(item.instructorVat)}</span>
                      <span>TNCN: {moneyLabel(item.instructorPit)}</span>
                    </div>
                  </td>
                  <td>
                    <div className="instructor-wallet-stack">
                      <span>Đã giữ: {moneyLabel(item.withheldTax)}</span>
                      <span>Hoàn: {moneyLabel(item.refundedTax)}</span>
                      <strong>Còn giữ: {moneyLabel(item.remainingTax)}</strong>
                    </div>
                  </td>
                  <td>
                    <span className="instructor-wallet-status">{remittanceLabel(item.remittanceStatus)}</span>
                  </td>
                  <td>
                    <div className="instructor-wallet-stack">
                      <span>{item.remittanceReference ?? '—'}</span>
                      {item.remittedAt && <small>{dateLabel(item.remittedAt)}</small>}
                      {item.remittanceDocument && <small>{item.remittanceDocument}</small>}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {!taxesLoading && !taxError && taxPage.items.length === 0 && <p>Không có khoản thuế phù hợp.</p>}
          <AutoLoadMore
            scrollRoot={taxRootRef}
            cursor={taxCursor}
            nextCursor={taxPage.nextCursor}
            loading={taxesLoading}
            error={taxError}
            onLoad={setTaxCursor}
            onRetry={() => setTaxRequestVersion(version => version + 1)}
          />
        </div>
      </section>
      <section className="finance-card instructor-wallet-section">
        <div className="instructor-wallet-section-heading">
          <div>
            <h2>Giao dịch ví</h2>
            <p>Tra cứu biến động số dư theo giao dịch hoặc đơn hàng.</p>
          </div>
          <form
            className="instructor-wallet-search"
            onSubmit={event => {
              event.preventDefault();
              setTransactionSearch(transactionSearchInput.trim());
              setTransactionCursor(null);
              setTransactionPage({ items: [], nextCursor: null });
              setTransactionRequestVersion(version => version + 1);
            }}
          >
            <input
              aria-label="Tìm giao dịch ví"
              placeholder="Mã giao dịch hoặc mã đơn hàng"
              value={transactionSearchInput}
              onChange={event => setTransactionSearchInput(event.target.value)}
            />
            <button className="finance-secondary" type="submit">
              Tìm
            </button>
          </form>
        </div>
        <div className="finance-table-wrap instructor-wallet-list" ref={transactionRootRef}>
          <table className="finance-table">
            <thead>
              <tr>
                <th>Mã</th>
                <th>Thời điểm</th>
                <th>
                  <label className="instructor-wallet-column-filter">
                    <span>Loại</span>
                    <select
                      value={transactionType}
                      onChange={event => {
                        setTransactionType(event.target.value);
                        setTransactionCursor(null);
                        setTransactionPage({ items: [], nextCursor: null });
                      }}
                    >
                      <option value="">Tất cả</option>
                      <option value="SALE">Doanh thu</option>
                      <option value="REFUND">Hoàn tiền</option>
                      <option value="PAYOUT">Rút tiền</option>
                      <option value="ADJUSTMENT">Điều chỉnh</option>
                    </select>
                  </label>
                </th>
                <th>Số tiền</th>
                <th>
                  <label className="instructor-wallet-column-filter">
                    <span>Khoản</span>
                    <select
                      value={transactionBucket}
                      onChange={event => {
                        setTransactionBucket(event.target.value);
                        setTransactionCursor(null);
                        setTransactionPage({ items: [], nextCursor: null });
                      }}
                    >
                      <option value="">Tất cả</option>
                      <option value="PENDING">Tạm khóa</option>
                      <option value="AVAILABLE">Có thể rút</option>
                    </select>
                  </label>
                </th>
                <th>Đơn hàng</th>
              </tr>
            </thead>
            <tbody>
              {transactionPage.items.map(item => (
                <tr key={item.id}>
                  <td className="instructor-wallet-strong">#{item.id}</td>
                  <td>{dateLabel(item.occurredAt)}</td>
                  <td>{transactionTypeLabel(item.type)}</td>
                  <td className={item.amount < 0 ? 'instructor-wallet-negative' : 'instructor-wallet-positive'}>
                    {moneyLabel(item.amount)}
                  </td>
                  <td>{bucketLabel(item.balanceBucket)}</td>
                  <td>{item.orderId ? `#${item.orderId}` : '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {!transactionsLoading && !transactionError && transactionPage.items.length === 0 && <p>Không có giao dịch phù hợp.</p>}
          <AutoLoadMore
            scrollRoot={transactionRootRef}
            cursor={transactionCursor}
            nextCursor={transactionPage.nextCursor}
            loading={transactionsLoading}
            error={transactionError}
            onLoad={setTransactionCursor}
            onRetry={() => setTransactionRequestVersion(version => version + 1)}
          />
        </div>
      </section>
    </main>
  );
};

export default InstructorFinance;
