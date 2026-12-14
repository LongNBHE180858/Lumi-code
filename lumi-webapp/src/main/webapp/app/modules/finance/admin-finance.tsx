import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Check, RefreshCw, Send, X } from 'lucide-react';
import { useSearchParams } from 'react-router';
import AdminLayout from 'app/modules/administration/layout/admin-layout';
import { dateLabel, errorLabel, financeApi, moneyLabel, statusLabel, type PayoutView, type RefundView } from './finance-api';
import AdminFinanceDialog from './admin-finance-dialog';
import AdminFinancePagination, { PAGE_SIZE } from './admin-finance-pagination';
import './finance.scss';

export type FinanceAction =
  | { kind: 'payout'; item: PayoutView; step: 'approve' | 'reject' | 'complete' }
  | { kind: 'refund'; item: RefundView; step: 'approve' | 'reject' | 'complete' };

const pageFromSearch = (search: URLSearchParams, key: string) => {
  const value = Number(search.get(key));
  return Number.isSafeInteger(value) && value > 0 ? value : 1;
};

const AdminFinance = () => {
  const [search, setSearch] = useSearchParams();
  const payoutPage = pageFromSearch(search, 'payoutPage');
  const refundPage = pageFromSearch(search, 'refundPage');
  const [payouts, setPayouts] = useState<PayoutView[]>([]);
  const [refunds, setRefunds] = useState<RefundView[]>([]);
  const [payoutTotal, setPayoutTotal] = useState(0);
  const [refundTotal, setRefundTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [dialog, setDialog] = useState<FinanceAction | null>(null);
  const [actionError, setActionError] = useState('');
  const [busy, setBusy] = useState(false);
  const loadSequenceRef = useRef(0);

  const changePage = useCallback(
    (kind: 'payout' | 'refund', nextPage: number) => {
      const key = kind === 'payout' ? 'payoutPage' : 'refundPage';
      setSearch(current => {
        const next = new URLSearchParams(current);
        if (nextPage === 1) next.delete(key);
        else next.set(key, String(nextPage));
        return next;
      });
    },
    [setSearch],
  );

  const load = useCallback(async () => {
    const sequence = ++loadSequenceRef.current;
    setLoading(true);
    setPayouts([]);
    setRefunds([]);
    try {
      const [nextPayouts, nextRefunds] = await Promise.all([
        financeApi.payouts(payoutPage - 1, PAGE_SIZE),
        financeApi.refunds(refundPage - 1, PAGE_SIZE),
      ]);
      if (sequence !== loadSequenceRef.current) return;
      setPayouts(nextPayouts.items);
      setRefunds(nextRefunds.items);
      setPayoutTotal(nextPayouts.total);
      setRefundTotal(nextRefunds.total);
      setError('');
      const nextPayoutPage =
        payoutPage > 1 && nextPayouts.items.length === 0 ? Math.max(1, Math.ceil(nextPayouts.total / PAGE_SIZE)) : payoutPage;
      const nextRefundPage =
        refundPage > 1 && nextRefunds.items.length === 0 ? Math.max(1, Math.ceil(nextRefunds.total / PAGE_SIZE)) : refundPage;
      if (nextPayoutPage !== payoutPage || nextRefundPage !== refundPage) {
        setSearch(current => {
          const next = new URLSearchParams(current);
          if (nextPayoutPage === 1) next.delete('payoutPage');
          else next.set('payoutPage', String(nextPayoutPage));
          if (nextRefundPage === 1) next.delete('refundPage');
          else next.set('refundPage', String(nextRefundPage));
          return next;
        });
      }
    } catch (failure) {
      if (sequence === loadSequenceRef.current) setError(errorLabel(failure));
    } finally {
      if (sequence === loadSequenceRef.current) setLoading(false);
    }
  }, [payoutPage, refundPage, setSearch]);

  useEffect(() => {
    void load();
  }, [load]);

  const openDialog = (next: FinanceAction) => {
    setActionError('');
    setMessage('');
    setDialog(next);
  };

  const closeDialog = () => {
    if (busy) return;
    setDialog(null);
    setActionError('');
  };

  const confirmAction = async (detail: string) => {
    if (!dialog || busy) return;
    setBusy(true);
    setActionError('');
    try {
      if (dialog.kind === 'payout') {
        if (dialog.step === 'complete') await financeApi.completePayout(dialog.item.id, detail);
        else await financeApi.decidePayout(dialog.item.id, dialog.step === 'approve' ? 'APPROVE' : 'REJECT', detail);
      } else if (dialog.step === 'complete') await financeApi.completeRefund(dialog.item.id, detail);
      else await financeApi.decideRefund(dialog.item.id, dialog.step === 'approve' ? 'APPROVE' : 'REJECT', detail);
      setMessage(
        dialog.step === 'approve' ? 'Đã duyệt yêu cầu.' : dialog.step === 'reject' ? 'Đã từ chối yêu cầu.' : 'Đã ghi nhận chuyển khoản.',
      );
      setDialog(null);
      await load();
    } catch (failure) {
      setActionError(errorLabel(failure));
    } finally {
      setBusy(false);
    }
  };

  const actions = (kind: 'payout' | 'refund', item: PayoutView | RefundView) => (
    <div className="admin-finance-row-actions">
      {item.status === 'PENDING' && (
        <>
          <button type="button" disabled={busy} onClick={() => openDialog({ kind, item, step: 'approve' } as FinanceAction)}>
            <Check size={15} aria-hidden="true" /> {kind === 'payout' ? 'Xem chi tiết' : 'Duyệt'}
          </button>
          <button
            type="button"
            className="danger"
            disabled={busy}
            onClick={() => openDialog({ kind, item, step: 'reject' } as FinanceAction)}
          >
            <X size={15} aria-hidden="true" /> Từ chối
          </button>
        </>
      )}
      {item.status === 'APPROVED' && (
        <button type="button" disabled={busy} onClick={() => openDialog({ kind, item, step: 'complete' } as FinanceAction)}>
          <Send size={15} aria-hidden="true" /> {kind === 'payout' ? 'Xem chi tiết' : 'Xác nhận đã chuyển'}
        </button>
      )}
      {(item.status === 'COMPLETED' || item.status === 'REJECTED') && <span className="admin-finance-no-action">Đã xử lý</span>}
    </div>
  );

  const status = (value: string, detail?: string | null) => (
    <>
      <span className={`admin-finance-status ${value.toLowerCase()}`}>{statusLabel(value)}</span>
      {detail && <small>{detail}</small>}
    </>
  );

  return (
    <AdminLayout>
      <main className="admin-page-content admin-finance">
        <header className="admin-finance-heading">
          <div>
            <h1>Rút tiền & Hoàn tiền</h1>
            <p>Xem và xử lý yêu cầu chuyển khoản của giảng viên và phụ huynh.</p>
          </div>
          <button type="button" className="admin-finance-button" onClick={() => void load()} disabled={loading || busy}>
            <RefreshCw size={16} aria-hidden="true" /> Làm mới
          </button>
        </header>
        {error && (
          <div className="admin-finance-error" role="alert">
            {error}
          </div>
        )}
        {message && (
          <div className="admin-finance-success" role="status">
            {message}
          </div>
        )}

        <section className="admin-finance-card admin-finance-section" aria-labelledby="admin-payouts-title">
          <div className="admin-finance-section-heading">
            <div>
              <h2 id="admin-payouts-title">Yêu cầu rút tiền</h2>
              <p>Duyệt yêu cầu rút tiền và xác nhận chuyển khoản cho giảng viên.</p>
            </div>
            <span>{payoutTotal} yêu cầu</span>
          </div>
          <div className="admin-finance-table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Mã</th>
                  <th>Giảng viên</th>
                  <th>Số tiền</th>
                  <th>Tài khoản nhận</th>
                  <th>Ngày gửi</th>
                  <th>Trạng thái</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {payouts.map(item => (
                  <tr key={item.id}>
                    <td>
                      <strong>#{item.id}</strong>
                    </td>
                    <td>{item.instructorLogin}</td>
                    <td>
                      <strong>{moneyLabel(item.amount)}</strong>
                    </td>
                    <td>
                      <strong>
                        {item.bankCode} · {item.bankAccount}
                      </strong>
                      <small>{item.accountHolderName}</small>
                    </td>
                    <td>{dateLabel(item.createdAt)}</td>
                    <td>{status(item.status, item.rejectionReason ?? item.transferReference)}</td>
                    <td>{actions('payout', item)}</td>
                  </tr>
                ))}
                {payouts.length === 0 && (
                  <tr>
                    <td colSpan={7} className="admin-finance-empty">
                      {loading ? 'Đang tải yêu cầu...' : 'Chưa có yêu cầu rút tiền.'}
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <AdminFinancePagination
            page={payoutPage}
            total={payoutTotal}
            label="Yêu cầu rút tiền"
            loading={loading || busy}
            onPageChange={nextPage => changePage('payout', nextPage)}
          />
        </section>

        <section className="admin-finance-card admin-finance-section" aria-labelledby="admin-refunds-title">
          <div className="admin-finance-section-heading">
            <div>
              <h2 id="admin-refunds-title">Yêu cầu hoàn tiền</h2>
              <p>Duyệt yêu cầu hoàn tiền và ghi nhận chuyển khoản cho phụ huynh.</p>
            </div>
            <span>{refundTotal} yêu cầu</span>
          </div>
          <div className="admin-finance-table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Mã</th>
                  <th>Đơn hàng</th>
                  <th>Phụ huynh</th>
                  <th>Số tiền</th>
                  <th>Lý do</th>
                  <th>Tài khoản nhận</th>
                  <th>Trạng thái</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {refunds.map(item => (
                  <tr key={item.id}>
                    <td>
                      <strong>#{item.id}</strong>
                    </td>
                    <td>#{item.orderId}</td>
                    <td>{item.buyerLogin ?? '—'}</td>
                    <td>
                      <strong>{moneyLabel(item.amount)}</strong>
                    </td>
                    <td>{item.reason}</td>
                    <td>
                      <strong>
                        {item.bankCode} · {item.bankAccount}
                      </strong>
                      <small>{item.accountHolderName}</small>
                    </td>
                    <td>{status(item.status, item.reviewNote ?? item.refundReference)}</td>
                    <td>{actions('refund', item)}</td>
                  </tr>
                ))}
                {refunds.length === 0 && (
                  <tr>
                    <td colSpan={8} className="admin-finance-empty">
                      {loading ? 'Đang tải yêu cầu...' : 'Chưa có yêu cầu hoàn tiền.'}
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <AdminFinancePagination
            page={refundPage}
            total={refundTotal}
            label="Yêu cầu hoàn tiền"
            loading={loading || busy}
            onPageChange={nextPage => changePage('refund', nextPage)}
          />
        </section>
      </main>
      {dialog && <AdminFinanceDialog action={dialog} busy={busy} error={actionError} onClose={closeDialog} onConfirm={confirmAction} />}
    </AdminLayout>
  );
};

export default AdminFinance;
