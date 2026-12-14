import React, { useEffect, useState } from 'react';
import { Check, Copy, X } from 'lucide-react';
import { useBodyScrollLock } from 'app/shared/util/use-body-scroll-lock';
import { dateLabel, moneyLabel, statusLabel } from './finance-api';
import type { FinanceAction } from './admin-finance';

interface AdminFinanceDialogProps {
  action: FinanceAction;
  busy: boolean;
  error: string;
  onClose: () => void;
  onConfirm: (detail: string) => void;
}

const AdminFinanceDialog = ({ action, busy, error, onClose, onConfirm }: AdminFinanceDialogProps) => {
  useBodyScrollLock();
  const [detail, setDetail] = useState('');
  const [qrFailed, setQrFailed] = useState(false);
  const [copiedField, setCopiedField] = useState<string | null>(null);
  const [copyError, setCopyError] = useState('');
  const { item, kind, step } = action;
  const subject = kind === 'payout' ? 'rút tiền' : 'hoàn tiền';
  const title =
    kind === 'payout' && step !== 'reject'
      ? 'Chi tiết yêu cầu rút tiền'
      : step === 'approve'
        ? `Duyệt yêu cầu ${subject}`
        : step === 'reject'
          ? `Từ chối yêu cầu ${subject}`
          : `Xác nhận chuyển khoản ${subject}`;
  const trimmed = detail.trim();
  const needsDetail = step !== 'approve';
  const transferContent = kind === 'payout' ? `LUMIRUT${item.id}` : '';

  const copyValue = async (field: string, value: string) => {
    try {
      await navigator.clipboard.writeText(value);
      setCopiedField(field);
      setCopyError('');
      window.setTimeout(() => setCopiedField(current => (current === field ? null : current)), 2000);
    } catch {
      setCopyError('Không thể sao chép. Vui lòng chọn và sao chép thủ công.');
    }
  };

  const copyButton = (field: string, value: string, label: string) => (
    <button
      type="button"
      className="admin-finance-copy"
      aria-label={`Sao chép ${label}`}
      title={copiedField === field ? 'Đã sao chép' : `Sao chép ${label}`}
      onClick={() => void copyValue(field, value)}
    >
      {copiedField === field ? <Check size={16} /> : <Copy size={16} />}
    </button>
  );

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !busy) onClose();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [busy, onClose]);

  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    if (busy || (needsDetail && !trimmed)) return;
    onConfirm(trimmed);
  };

  return (
    <div
      className="admin-finance-overlay"
      role="presentation"
      onMouseDown={event => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <section
        className={`admin-finance-dialog${kind === 'payout' && step !== 'reject' ? ' admin-finance-dialog-payout' : ''}`}
        role="dialog"
        aria-modal="true"
        aria-labelledby="admin-finance-dialog-title"
      >
        <button
          type="button"
          className="admin-finance-dialog-close"
          aria-label="Đóng"
          onClick={onClose}
          disabled={busy}
          autoFocus={step === 'approve'}
        >
          <X size={20} />
        </button>
        <h2 id="admin-finance-dialog-title">{title}</h2>
        <p className="admin-finance-dialog-subtitle">
          {step === 'approve'
            ? 'Kiểm tra thông tin trước khi duyệt yêu cầu.'
            : step === 'reject'
              ? 'Nhập lý do để người gửi biết vì sao yêu cầu bị từ chối.'
              : 'Chỉ xác nhận sau khi đã chuyển khoản cho người nhận.'}
        </p>
        <div className="admin-finance-dialog-content">
          <dl className="admin-finance-dialog-details">
            <div>
              <dt>Mã yêu cầu</dt>
              <dd>#{item.id}</dd>
            </div>
            <div>
              <dt>{kind === 'payout' ? 'Giảng viên' : 'Phụ huynh'}</dt>
              <dd>{kind === 'payout' ? item.instructorLogin : (item.buyerLogin ?? '—')}</dd>
            </div>
            <div className={kind === 'payout' ? 'admin-finance-detail-amount' : undefined}>
              <dt>Số tiền</dt>
              <dd className="admin-finance-copy-value">
                {moneyLabel(item.amount)} {kind === 'payout' && copyButton('amount', String(item.amount), 'số tiền')}
              </dd>
            </div>
            <div>
              <dt>Ngân hàng</dt>
              <dd className="admin-finance-copy-value">
                {item.bankCode || '—'} {kind === 'payout' && item.bankCode && copyButton('bank', item.bankCode, 'mã ngân hàng')}
              </dd>
            </div>
            <div>
              <dt>Số tài khoản</dt>
              <dd className="admin-finance-copy-value">
                {item.bankAccount || '—'} {kind === 'payout' && item.bankAccount && copyButton('account', item.bankAccount, 'số tài khoản')}
              </dd>
            </div>
            <div>
              <dt>Chủ tài khoản</dt>
              <dd className="admin-finance-copy-value">
                {item.accountHolderName || '—'}{' '}
                {kind === 'payout' && item.accountHolderName && copyButton('holder', item.accountHolderName, 'tên chủ tài khoản')}
              </dd>
            </div>
            {kind === 'payout' && (
              <>
                <div>
                  <dt>Ngày gửi yêu cầu</dt>
                  <dd>{dateLabel(item.createdAt)}</dd>
                </div>
                <div>
                  <dt>Xác minh tài khoản</dt>
                  <dd>
                    {item.bankVerificationStatus === 'APPROVED' && item.bankVerifiedAt ? (
                      dateLabel(item.bankVerifiedAt)
                    ) : (
                      <span
                        className={`admin-finance-bank-verification ${item.bankVerificationStatus === 'PENDING' ? 'pending' : 'unverified'}`}
                      >
                        {item.bankVerificationStatus === 'PENDING' ? 'Chưa xác minh' : 'Không xác minh'}
                      </span>
                    )}
                  </dd>
                </div>
                <div className="admin-finance-detail-status">
                  <dt>Trạng thái</dt>
                  <dd>{statusLabel(item.status)}</dd>
                </div>
                {item.processedAt && (
                  <div>
                    <dt>Ngày duyệt</dt>
                    <dd>{dateLabel(item.processedAt)}</dd>
                  </div>
                )}
                {item.transferReference && (
                  <div className="wide">
                    <dt>Mã giao dịch đã chuyển</dt>
                    <dd>{item.transferReference}</dd>
                  </div>
                )}
              </>
            )}
            {kind === 'refund' && (
              <div className="wide">
                <dt>Đơn hàng và lý do</dt>
                <dd>
                  #{item.orderId} · {item.reason}
                </dd>
              </div>
            )}
            {kind === 'refund' && item.instructorReversal != null && (
              <>
                <div>
                  <dt>Đảo doanh thu ví</dt>
                  <dd>{moneyLabel(item.instructorReversal)}</dd>
                </div>
                <div>
                  <dt>Đảo phí LUMI</dt>
                  <dd>{moneyLabel(item.platformFeeReversal ?? 0)}</dd>
                </div>
                <div>
                  <dt>Điều chỉnh thuế giảng viên</dt>
                  <dd>{moneyLabel(item.instructorTaxReversal ?? 0)}</dd>
                </div>
                <div>
                  <dt>VAT trong phí LUMI cần điều chỉnh</dt>
                  <dd>{moneyLabel(item.platformVatReversal ?? 0)}</dd>
                </div>
              </>
            )}
          </dl>
          {kind === 'payout' && step !== 'reject' && (
            <div className="admin-finance-payout-qr">
              <h3>Quét mã chuyển khoản</h3>
              {item.qrImageUrl && !qrFailed ? (
                <img
                  src={item.qrImageUrl}
                  alt={`QR chuyển ${moneyLabel(item.amount)} tới tài khoản ${item.bankAccount}`}
                  onError={() => setQrFailed(true)}
                />
              ) : (
                <p>Không tải được QR. Hãy dùng thông tin tài khoản ở trên để chuyển khoản.</p>
              )}
              <div className="admin-finance-transfer-content">
                <span>Nội dung chuyển khoản</span>
                <div className="admin-finance-copy-value">
                  <strong>{transferContent}</strong> {copyButton('content', transferContent, 'nội dung chuyển khoản')}
                </div>
              </div>
            </div>
          )}
        </div>
        {copyError && (
          <p className="admin-finance-copy-error" role="alert">
            {copyError}
          </p>
        )}
        {step === 'approve' && kind === 'refund' && (
          <p className="admin-finance-dialog-note">Khi duyệt hoàn tiền, quyền học của học sinh sẽ bị thu hồi.</p>
        )}
        <form onSubmit={submit}>
          {step === 'reject' && (
            <label className="admin-finance-dialog-field">
              <span className="admin-finance-dialog-field-label">
                Lý do từ chối <span aria-hidden="true">*</span>
              </span>
              <textarea
                autoFocus
                required
                maxLength={2000}
                rows={4}
                value={detail}
                onChange={event => setDetail(event.target.value)}
                placeholder="Nhập lý do từ chối..."
              />
              <small>{detail.length}/2000 ký tự</small>
            </label>
          )}
          {step === 'complete' && (
            <label className="admin-finance-dialog-field">
              <span className="admin-finance-dialog-field-label">
                Mã giao dịch chuyển khoản <span aria-hidden="true">*</span>
              </span>
              <input
                autoFocus
                required
                maxLength={255}
                value={detail}
                onChange={event => setDetail(event.target.value)}
                placeholder="Nhập mã giao dịch từ ngân hàng"
              />
              <small>{detail.length}/255 ký tự</small>
            </label>
          )}
          {error && (
            <div className="admin-finance-error" role="alert">
              {error}
            </div>
          )}
          <div className="admin-finance-dialog-actions">
            <button type="button" className="admin-finance-button" onClick={onClose} disabled={busy}>
              Hủy
            </button>
            <button
              type="submit"
              className={`admin-finance-button primary${step === 'reject' ? ' danger' : ''}`}
              disabled={busy || (needsDetail && !trimmed)}
            >
              {busy
                ? 'Đang xử lý...'
                : step === 'approve'
                  ? 'Xác nhận duyệt'
                  : step === 'reject'
                    ? 'Xác nhận từ chối'
                    : 'Xác nhận đã chuyển'}
            </button>
          </div>
        </form>
      </section>
    </div>
  );
};

export default AdminFinanceDialog;
