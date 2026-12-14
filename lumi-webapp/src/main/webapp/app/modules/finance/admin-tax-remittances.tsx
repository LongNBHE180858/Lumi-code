import React, { useCallback, useEffect, useState } from 'react';
import { ReceiptText, RefreshCw, X } from 'lucide-react';
import { useSearchParams } from 'react-router';
import AdminLayout from 'app/modules/administration/layout/admin-layout';
import { useBodyScrollLock } from 'app/shared/util/use-body-scroll-lock';
import { dateLabel, errorLabel, financeApi, moneyLabel, type TaxRecordView } from './finance-api';
import AdminFinancePagination, { PAGE_SIZE } from './admin-finance-pagination';
import './finance.scss';

const statusLabel = (status: string) =>
  ({
    HELD: 'LUMI đang giữ',
    PARTIAL: 'Đã nộp một phần',
    REMITTED: 'Đã nộp thay',
    ADJUSTMENT_REQUIRED: 'Nộp thừa, chờ xử lý',
    WAITING_PERIOD: 'Chờ hết hạn hoàn tiền',
    NONE: 'Không phát sinh',
    LEGACY_REVIEW: 'Đơn cũ cần đối soát',
    REFUND_PENDING: 'Đang xử lý hoàn tiền',
  })[status] ?? status;

const localDateTime = (date: Date) => new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 19);

interface RemittanceDialogProps {
  record: TaxRecordView;
  busy: boolean;
  error: string;
  onClose: () => void;
  onSubmit: (amount: number, remittedAt: string, reference: string, documentReference: string) => void;
}

const RemittanceDialog = ({ record, busy, error, onClose, onSubmit }: RemittanceDialogProps) => {
  useBodyScrollLock();
  const adjustment = record.remittanceStatus === 'ADJUSTMENT_REQUIRED';
  const difference = record.remainingTax - record.remittedTax;
  const [amount, setAmount] = useState(String(Math.abs(difference)));
  const [remittedAt, setRemittedAt] = useState(() => localDateTime(new Date()));
  const [currentTime, setCurrentTime] = useState(() => new Date());
  const [reference, setReference] = useState('');
  const [documentReference, setDocumentReference] = useState('');
  const [attempted, setAttempted] = useState(false);
  const paidAt = new Date(record.paidAt);
  const paidAtValid = !Number.isNaN(paidAt.getTime());
  const parsedAmount = Number(amount);
  const amountError =
    !/^\d+$/.test(amount.trim()) || !Number.isSafeInteger(parsedAmount) || parsedAmount <= 0
      ? 'Nhập số tiền nguyên lớn hơn 0.'
      : parsedAmount > Math.abs(difference)
        ? `Số tiền không được vượt ${moneyLabel(Math.abs(difference))}.`
        : difference === 0
          ? 'Đơn không còn khoản thuế cần đối soát.'
          : '';
  const parsedDate = remittedAt ? new Date(remittedAt) : null;
  const dateError =
    !parsedDate || Number.isNaN(parsedDate.getTime())
      ? `Chọn ngày ${adjustment ? 'xử lý' : 'nộp'} hợp lệ.`
      : !paidAtValid
        ? 'Không xác định được ngày thanh toán của đơn.'
        : parsedDate < paidAt
          ? `Ngày ${adjustment ? 'xử lý' : 'nộp'} không được trước ngày thanh toán của đơn.`
          : parsedDate > currentTime
            ? `Ngày ${adjustment ? 'xử lý' : 'nộp'} không được ở tương lai.`
            : '';
  const referenceError = !reference.trim() ? 'Nhập mã giao dịch.' : reference.trim().length > 255 ? 'Mã giao dịch tối đa 255 ký tự.' : '';
  const documentError = !documentReference.trim()
    ? 'Nhập mã hoặc liên kết chứng từ.'
    : documentReference.trim().length > 1000
      ? 'Chứng từ tối đa 1000 ký tự.'
      : '';
  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    setAttempted(true);
    if (amountError || dateError || referenceError || documentError || !parsedDate) return;
    onSubmit(adjustment ? -parsedAmount : parsedAmount, parsedDate.toISOString(), reference.trim(), documentReference.trim());
  };
  return (
    <div className="admin-finance-overlay" role="presentation" onMouseDown={event => event.target === event.currentTarget && onClose()}>
      <section className="admin-finance-dialog" role="dialog" aria-modal="true" aria-labelledby="tax-remittance-title">
        <button className="admin-finance-dialog-close" type="button" aria-label="Đóng" onClick={onClose} disabled={busy}>
          <X size={20} />
        </button>
        <h2 id="tax-remittance-title">{adjustment ? 'Ghi nhận xử lý nộp thừa' : 'Ghi nhận nộp thuế'}</h2>
        <p className="admin-finance-dialog-subtitle">
          Đơn #{record.orderId} · {record.instructorLogin}
        </p>
        <dl className="admin-finance-dialog-details">
          <div>
            <dt>Thuế phải nộp của đơn</dt>
            <dd>{moneyLabel(record.remainingTax)}</dd>
          </div>
          <div>
            <dt>Đã nộp sau đối soát</dt>
            <dd>{moneyLabel(record.remittedTax)}</dd>
          </div>
          <div>
            <dt>{adjustment ? 'Nộp thừa cần xử lý' : 'Còn thiếu cần nộp'}</dt>
            <dd>{moneyLabel(Math.abs(difference))}</dd>
          </div>
        </dl>
        {error && (
          <p className="admin-finance-error" role="alert">
            {error}
          </p>
        )}
        <form noValidate onSubmit={submit}>
          <label className="admin-finance-dialog-field">
            <span className="admin-finance-dialog-field-label">
              {adjustment ? 'Số tiền đã được hoàn hoặc bù trừ' : 'Số tiền thực tế đã nộp'} <span aria-hidden="true">*</span>
            </span>
            <input
              required
              type="number"
              step="1"
              value={amount}
              onChange={event => setAmount(event.target.value)}
              aria-invalid={attempted && !!amountError}
            />
            {attempted && amountError && (
              <span className="admin-finance-dialog-field-error" role="alert">
                {amountError}
              </span>
            )}
          </label>
          <label className="admin-finance-dialog-field">
            <span className="admin-finance-dialog-field-label">
              {adjustment ? 'Ngày xử lý' : 'Ngày nộp'} <span aria-hidden="true">*</span>
            </span>
            <input
              required
              type="datetime-local"
              step="1"
              min={paidAtValid ? localDateTime(paidAt) : undefined}
              max={localDateTime(currentTime)}
              value={remittedAt}
              onChange={event => {
                setRemittedAt(event.target.value);
                setCurrentTime(new Date());
              }}
              aria-invalid={attempted && !!dateError}
            />
            {attempted && dateError && (
              <span className="admin-finance-dialog-field-error" role="alert">
                {dateError}
              </span>
            )}
          </label>
          <label className="admin-finance-dialog-field">
            <span className="admin-finance-dialog-field-label">
              Mã giao dịch <span aria-hidden="true">*</span>
            </span>
            <input
              required
              maxLength={255}
              value={reference}
              onChange={event => setReference(event.target.value)}
              aria-invalid={attempted && !!referenceError}
            />
            {attempted && referenceError && (
              <span className="admin-finance-dialog-field-error" role="alert">
                {referenceError}
              </span>
            )}
          </label>
          <label className="admin-finance-dialog-field">
            <span className="admin-finance-dialog-field-label">
              Mã hoặc liên kết chứng từ <span aria-hidden="true">*</span>
            </span>
            <input
              required
              maxLength={1000}
              value={documentReference}
              onChange={event => setDocumentReference(event.target.value)}
              aria-invalid={attempted && !!documentError}
            />
            {attempted && documentError && (
              <span className="admin-finance-dialog-field-error" role="alert">
                {documentError}
              </span>
            )}
          </label>
          <div className="admin-finance-dialog-actions">
            <button className="admin-finance-button" type="button" onClick={onClose} disabled={busy}>
              Hủy
            </button>
            <button className="admin-finance-button primary" type="submit" disabled={busy}>
              {adjustment ? 'Ghi nhận xử lý' : 'Ghi nhận nộp'}
            </button>
          </div>
        </form>
      </section>
    </div>
  );
};

const AdminTaxRemittances = () => {
  const [search, setSearch] = useSearchParams();
  const pageValue = Number(search.get('page'));
  const page = Number.isSafeInteger(pageValue) && pageValue > 0 ? pageValue : 1;
  const [records, setRecords] = useState<TaxRecordView[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [actionError, setActionError] = useState('');
  const [message, setMessage] = useState('');
  const [selected, setSelected] = useState<TaxRecordView | null>(null);
  const load = useCallback(async () => {
    setLoading(true);
    try {
      const next = await financeApi.adminTaxes(page - 1, PAGE_SIZE);
      setRecords(next.items);
      setTotal(next.total);
      setError('');
    } catch (failure) {
      setError(errorLabel(failure));
    } finally {
      setLoading(false);
    }
  }, [page]);
  useEffect(() => {
    void load();
  }, [load]);
  const save = async (amount: number, remittedAt: string, reference: string, documentReference: string) => {
    if (!selected) return;
    setBusy(true);
    setActionError('');
    try {
      await financeApi.recordTaxRemittance(selected.orderId, { amount, remittedAt, reference, documentReference });
      setSelected(null);
      setMessage(amount < 0 ? 'Đã ghi nhận khoản nộp thừa được hoàn hoặc bù trừ.' : 'Đã ghi nhận lần nộp thuế.');
      await load();
    } catch (failure) {
      setActionError(errorLabel(failure));
    } finally {
      setBusy(false);
    }
  };
  return (
    <AdminLayout>
      <main className="admin-page-content admin-finance">
        <header className="admin-finance-heading">
          <div>
            <h1>Thuế giảng viên</h1>
            <p>Đối soát tiền LUMI giữ và các lần nộp thay.</p>
          </div>
          <button className="admin-finance-button" type="button" onClick={() => void load()} disabled={loading || busy}>
            <RefreshCw size={16} /> Làm mới
          </button>
        </header>
        {error && (
          <p className="admin-finance-error" role="alert">
            {error}
          </p>
        )}
        {message && (
          <p className="admin-finance-success" role="status">
            {message}
          </p>
        )}
        <section className="admin-finance-card admin-finance-section">
          <div className="admin-finance-section-heading">
            <div>
              <h2>Khoản thuế theo đơn</h2>
              <p>Chỉ ghi nhận sau khi đã nộp hoặc điều chỉnh thực tế.</p>
            </div>
            <span>{total} đơn</span>
          </div>
          <div className="admin-finance-table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Đơn</th>
                  <th>Giảng viên</th>
                  <th>Ngày thanh toán</th>
                  <th>Thuế đã giữ</th>
                  <th>Điều chỉnh hoàn</th>
                  <th>Thuế phải nộp</th>
                  <th>Đã nộp sau đối soát</th>
                  <th>Chênh lệch</th>
                  <th>Trạng thái</th>
                  <th>Chứng từ</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {records.map(item => (
                  <tr key={item.orderId}>
                    <td>#{item.orderId}</td>
                    <td>{item.instructorLogin}</td>
                    <td>{dateLabel(item.paidAt)}</td>
                    <td>{moneyLabel(item.withheldTax)}</td>
                    <td>{moneyLabel(item.refundedTax)}</td>
                    <td>{moneyLabel(item.remainingTax)}</td>
                    <td>{moneyLabel(item.remittedTax)}</td>
                    <td>
                      {item.remittedTax > item.remainingTax
                        ? `Nộp thừa ${moneyLabel(item.remittedTax - item.remainingTax)}`
                        : item.remittedTax < item.remainingTax
                          ? `Còn thiếu ${moneyLabel(item.remainingTax - item.remittedTax)}`
                          : 'Đã đủ'}
                    </td>
                    <td>{statusLabel(item.remittanceStatus)}</td>
                    <td>{item.remittanceDocument ?? '—'}</td>
                    <td>
                      {!['REMITTED', 'NONE', 'LEGACY_REVIEW', 'REFUND_PENDING', 'WAITING_PERIOD'].includes(item.remittanceStatus) && (
                        <button
                          className="admin-finance-button"
                          type="button"
                          onClick={() => {
                            setActionError('');
                            setSelected(item);
                          }}
                        >
                          <ReceiptText size={15} /> {item.remittanceStatus === 'ADJUSTMENT_REQUIRED' ? 'Xử lý nộp thừa' : 'Ghi nhận nộp'}
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            {!loading && records.length === 0 && <p className="admin-finance-empty">Chưa có đơn cần đối soát.</p>}
          </div>
          <AdminFinancePagination
            page={page}
            total={total}
            label="Thuế giảng viên"
            itemName="đơn"
            loading={loading}
            onPageChange={next => setSearch({ page: String(next) })}
          />
        </section>
        {selected && (
          <RemittanceDialog
            record={selected}
            busy={busy}
            error={actionError}
            onClose={() => !busy && setSelected(null)}
            onSubmit={(...args) => void save(...args)}
          />
        )}
      </main>
    </AdminLayout>
  );
};

export default AdminTaxRemittances;
