import React, { useCallback, useEffect, useState } from 'react';
import axios from 'axios';

import {
  teacherTaxVerificationsApi,
  type AdminRevealedTaxVerification,
  type AdminTaxVerificationItem,
  type TaxVerificationStatusFilter,
} from '../instructor-applications-api';

const pageSize = 10;
const DEFAULT_TAX_PORTAL_URL = 'https://tracuunnt.gdt.gov.vn/tcnnt/mstcn.jsp';

const taxStatuses: { value: TaxVerificationStatusFilter; label: string }[] = [
  { value: 'PENDING', label: 'Chờ duyệt' },
  { value: 'APPROVED', label: 'Đã phê duyệt' },
  { value: 'REJECTED', label: 'Đã từ chối' },
];

const formatDateTime = (value: string | null) => (value ? new Date(value).toLocaleString('vi-VN') : '—');

const modalTitle = (mode: 'details' | 'approve' | 'reject') => {
  if (mode === 'approve') return 'Xác nhận phê duyệt hồ sơ thuế & ngân hàng';
  if (mode === 'reject') return 'Từ chối hồ sơ thuế & ngân hàng';
  return 'Chi tiết hồ sơ thuế & ngân hàng';
};

const VietQrVerificationBox: React.FC<{
  revealed: AdminRevealedTaxVerification;
  accountHolderName: string | null;
  qrFailed: boolean;
  onQrError: () => void;
}> = ({ revealed, accountHolderName, qrFailed, onQrError }) => {
  if (!revealed.vietQrImageUrl) return null;
  return (
    <div
      className="mb-3 p-3 d-flex flex-column align-items-center text-center"
      style={{ background: '#f0f9ff', border: '1px solid #bae6fd', borderRadius: 12 }}
    >
      <div className="fw-semibold small mb-2" style={{ color: '#0c4a6e' }}>
        Mã VietQR kiểm tra chủ tài khoản ({revealed.bankCode} • {revealed.bankAccount})
      </div>
      {!qrFailed ? (
        <img
          src={revealed.vietQrImageUrl}
          alt={`Mã VietQR tài khoản ${revealed.bankAccount}`}
          style={{ maxWidth: 210, width: '100%', borderRadius: 10, background: '#fff', padding: 6 }}
          onError={onQrError}
        />
      ) : (
        <div className="small text-muted">
          Không tải được ảnh VietQR lúc này. Bạn vẫn có thể bấm Copy Số tài khoản ở trên để kiểm tra trên App Ngân hàng.
        </div>
      )}
      <div className="small text-muted mt-2">
        Dùng App Ngân hàng quét mã này (chưa cần bấm chuyển tiền) để đối chiếu tên chủ tài khoản thật trên NAPAS với{' '}
        <strong>{accountHolderName || '—'}</strong>.
      </div>
    </div>
  );
};

interface TaxVerificationModalProps {
  selected: AdminTaxVerificationItem;
  dialogMode: 'details' | 'approve' | 'reject';
  reason: string;
  setReason: (value: string) => void;
  acting: boolean;
  actionError: string;
  onClose: () => void;
  onConfirm: () => void;
}

const TaxVerificationModal: React.FC<TaxVerificationModalProps> = ({
  selected,
  dialogMode,
  reason,
  setReason,
  acting,
  actionError,
  onClose,
  onConfirm,
}) => {
  const [revealed, setRevealed] = useState<AdminRevealedTaxVerification | null>(null);
  const [revealing, setRevealing] = useState(false);
  const [revealError, setRevealError] = useState('');
  const [copiedField, setCopiedField] = useState<'cccd' | 'bank' | null>(null);
  const [qrFailed, setQrFailed] = useState(false);

  const handleToggleReveal = async () => {
    if (revealed) {
      setRevealed(null);
      setQrFailed(false);
      return;
    }
    setRevealing(true);
    setRevealError('');
    setQrFailed(false);
    try {
      const res = await teacherTaxVerificationsApi.reveal(selected.id);
      setRevealed(res.data);
    } catch {
      setRevealError('Không thể giải mã thông tin gốc lúc này. Vui lòng kiểm tra quyền Quản trị viên và thử lại.');
    } finally {
      setRevealing(false);
    }
  };

  const copyValue = async (value: string, field: 'cccd' | 'bank') => {
    try {
      await navigator.clipboard.writeText(value);
      setCopiedField(field);
      window.setTimeout(() => setCopiedField(prev => (prev === field ? null : prev)), 2000);
    } catch {
      // Ignore clipboard permission errors
    }
  };

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        background: 'rgba(15, 23, 42, 0.45)',
        zIndex: 1050,
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 16,
      }}
      role="dialog"
      aria-modal="true"
    >
      <div
        style={{
          background: '#fff',
          borderRadius: 16,
          maxWidth: 620,
          width: '100%',
          maxHeight: '90vh',
          overflowY: 'auto',
          padding: 24,
          boxShadow: '0 20px 50px rgba(15, 23, 42, 0.25)',
        }}
      >
        <div className="d-flex justify-content-between align-items-start gap-2 mb-3 flex-wrap">
          <h4 className="fw-bold mb-0">{modalTitle(dialogMode)}</h4>
          <button
            type="button"
            className="instructor-applications-button"
            disabled={revealing || acting}
            onClick={() => void handleToggleReveal()}
          >
            {revealing ? 'Đang giải mã...' : revealed ? 'Ẩn thông tin gốc' : 'Hiện thông tin gốc & QR đối chiếu'}
          </button>
        </div>

        <div className="small text-muted mb-3" style={{ background: '#f8fafc', padding: '8px 12px', borderRadius: 10 }}>
          Thao tác mở xem số CCCD/MST và Số tài khoản đầy đủ được ghi nhận vào <strong>Nhật ký hoạt động (Audit Log)</strong> để tuân thủ
          Nghị định 13/2023/NĐ-CP.
        </div>

        {revealError && (
          <div className="instructor-applications-error mb-3" role="alert">
            {revealError}
          </div>
        )}

        <dl className="row small mb-3 gy-2">
          <dt className="col-sm-5 text-muted">Giảng viên</dt>
          <dd className="col-sm-7 fw-semibold mb-0">
            {selected.fullName} ({selected.login})
          </dd>

          <dt className="col-sm-5 text-muted">Email / SĐT</dt>
          <dd className="col-sm-7 mb-0">
            {selected.email || '—'} • {selected.phoneNumber || '—'}
          </dd>

          <dt className="col-sm-5 text-muted">{revealed ? 'Số CCCD (12 số)' : 'Số CCCD (che bảo mật)'}</dt>
          <dd className="col-sm-7 fw-semibold mb-0 d-flex align-items-center flex-wrap gap-2">
            <span>{revealed ? revealed.nationalId : selected.maskedNationalId || '—'}</span>
            {revealed && (
              <button
                type="button"
                className="btn btn-outline-secondary btn-sm py-0 px-2"
                onClick={() => void copyValue(revealed.nationalId, 'cccd')}
              >
                {copiedField === 'cccd' ? 'Đã copy' : 'Copy'}
              </button>
            )}
          </dd>

          <dt className="col-sm-5 text-muted">Mã số thuế (TT 86/2024)</dt>
          <dd className="col-sm-7 fw-semibold mb-0 d-flex align-items-center flex-wrap gap-2">
            <span>{revealed ? revealed.taxId : selected.maskedTaxId || '—'}</span>
            {revealed && (
              <a
                href={revealed.taxPortalLookupUrl || DEFAULT_TAX_PORTAL_URL}
                target="_blank"
                rel="noopener noreferrer"
                className="small fw-semibold text-decoration-none"
              >
                Tra cứu trên Tổng cục Thuế ↗
              </a>
            )}
          </dd>

          <dt className="col-sm-5 text-muted">Ngân hàng</dt>
          <dd className="col-sm-7 mb-0">{selected.bankName || selected.bankCode || '—'}</dd>

          <dt className="col-sm-5 text-muted">{revealed ? 'Số tài khoản đầy đủ' : 'Số tài khoản (che bảo mật)'}</dt>
          <dd className="col-sm-7 fw-semibold mb-0 d-flex align-items-center flex-wrap gap-2">
            <span>{revealed ? revealed.bankAccount : selected.maskedBankAccount || '—'}</span>
            {revealed && (
              <button
                type="button"
                className="btn btn-outline-secondary btn-sm py-0 px-2"
                onClick={() => void copyValue(revealed.bankAccount, 'bank')}
              >
                {copiedField === 'bank' ? 'Đã copy' : 'Copy'}
              </button>
            )}
          </dd>

          <dt className="col-sm-5 text-muted">Tên chủ tài khoản</dt>
          <dd className="col-sm-7 fw-bold text-dark mb-0">{selected.accountHolderName || '—'}</dd>

          <dt className="col-sm-5 text-muted">Đồng ý NĐ 13/2023/NĐ-CP</dt>
          <dd className="col-sm-7 mb-0">
            {formatDateTime(selected.consentAcceptedAt)} ({selected.consentPolicyVersion || '—'})
          </dd>

          {selected.rejectionReason && (
            <>
              <dt className="col-sm-5 text-danger">Lý do từ chối</dt>
              <dd className="col-sm-7 text-danger mb-0">{selected.rejectionReason}</dd>
            </>
          )}
        </dl>

        {revealed && (
          <VietQrVerificationBox
            revealed={revealed}
            accountHolderName={selected.accountHolderName}
            qrFailed={qrFailed}
            onQrError={() => setQrFailed(true)}
          />
        )}

        {dialogMode === 'reject' && (
          <div className="mb-3">
            <label htmlFor="tax-reject-reason" className="form-label fw-semibold small">
              Lý do từ chối *
            </label>
            <textarea
              id="tax-reject-reason"
              className="form-control"
              rows={3}
              maxLength={2000}
              value={reason}
              disabled={acting}
              onChange={e => setReason(e.target.value)}
              placeholder="Nhập lý do cụ thể để giảng viên kiểm tra và cập nhật lại..."
            />
          </div>
        )}

        {actionError && (
          <div className="instructor-applications-error" role="alert">
            {actionError}
          </div>
        )}

        <div className="d-flex justify-content-end gap-2 mt-3">
          <button type="button" className="instructor-applications-button" disabled={acting} onClick={onClose}>
            Đóng
          </button>
          {dialogMode === 'approve' && (
            <button type="button" className="instructor-applications-button primary" disabled={acting} onClick={onConfirm}>
              {acting ? 'Đang duyệt...' : 'Xác nhận phê duyệt'}
            </button>
          )}
          {dialogMode === 'reject' && (
            <button type="button" className="instructor-applications-button danger" disabled={acting} onClick={onConfirm}>
              {acting ? 'Đang gửi...' : 'Xác nhận từ chối'}
            </button>
          )}
        </div>
      </div>
    </div>
  );
};

interface TaxVerificationSectionProps {
  query: string;
  externalRefreshKey: number;
}

const TaxVerificationSection: React.FC<TaxVerificationSectionProps> = ({ query, externalRefreshKey }) => {
  const [status, setStatus] = useState<TaxVerificationStatusFilter>('PENDING');
  const [page, setPage] = useState(0);
  const [items, setItems] = useState<AdminTaxVerificationItem[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [refreshKey, setRefreshKey] = useState(0);

  const [selected, setSelected] = useState<AdminTaxVerificationItem | null>(null);
  const [dialogMode, setDialogMode] = useState<'details' | 'approve' | 'reject' | null>(null);
  const [reason, setReason] = useState('');
  const [acting, setActing] = useState(false);
  const [actionError, setActionError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');

  const reload = useCallback(() => setRefreshKey(v => v + 1), []);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setLoadError('');
    teacherTaxVerificationsApi
      .list(status, page, pageSize)
      .then(res => {
        if (!active) return;
        setItems(res.data);
        setTotal(Number(res.headers['x-total-count'] ?? res.data.length));
      })
      .catch(() => {
        if (!active) return;
        setItems([]);
        setTotal(0);
        setLoadError('Không tải được danh sách hồ sơ thuế & ngân hàng. Vui lòng thử lại.');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [status, page, refreshKey, externalRefreshKey]);

  const openModal = (item: AdminTaxVerificationItem, mode: 'details' | 'approve' | 'reject') => {
    setSelected(item);
    setDialogMode(mode);
    setReason('');
    setActionError('');
  };

  const closeModal = () => {
    if (acting) return;
    setSelected(null);
    setDialogMode(null);
    setReason('');
    setActionError('');
  };

  const confirmDecision = async () => {
    if (!selected || !dialogMode || dialogMode === 'details' || acting) return;
    const trimmed = reason.trim();
    if (dialogMode === 'reject' && (!trimmed || trimmed.length > 2000)) {
      setActionError('Vui lòng nhập lý do từ chối (tối đa 2000 ký tự).');
      return;
    }
    setActing(true);
    setActionError('');
    try {
      if (dialogMode === 'approve') {
        await teacherTaxVerificationsApi.approve(selected.id);
        setSuccessMessage(`Đã phê duyệt hồ sơ thuế & ngân hàng của giảng viên ${selected.fullName}.`);
      } else {
        await teacherTaxVerificationsApi.reject(selected.id, trimmed);
        setSuccessMessage(`Đã từ chối hồ sơ thuế & ngân hàng của giảng viên ${selected.fullName}.`);
      }
      setSelected(null);
      setDialogMode(null);
      if (items.length === 1 && page > 0) setPage(page - 1);
      else reload();
    } catch (error) {
      if (axios.isAxiosError(error) && error.response?.status === 409) {
        setActionError('Hồ sơ đã được xử lý trước đó. Vui lòng tải lại danh sách.');
      } else {
        setActionError('Không thể xử lý yêu cầu lúc này. Vui lòng thử lại.');
      }
    } finally {
      setActing(false);
    }
  };

  const search = query.trim().toLocaleLowerCase('vi');
  const visible = search
    ? items.filter(item =>
        [item.fullName, item.login, item.email, item.bankName, item.bankCode, item.accountHolderName].some(v =>
          v?.toLocaleLowerCase('vi').includes(search),
        ),
      )
    : items;
  const pageCount = Math.ceil(total / pageSize);

  return (
    <div>
      <div className="instructor-applications-tabs" role="group" aria-label="Lọc hồ sơ thuế theo trạng thái">
        {taxStatuses.map(tab => (
          <button
            key={tab.value}
            type="button"
            className={status === tab.value ? 'active' : ''}
            aria-pressed={status === tab.value}
            onClick={() => {
              setStatus(tab.value);
              setPage(0);
              setSuccessMessage('');
            }}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {loadError && (
        <div className="instructor-applications-error" role="alert">
          {loadError}
        </div>
      )}
      {successMessage && (
        <div className="instructor-applications-success" role="status">
          {successMessage}
        </div>
      )}

      {loading ? (
        <p className="py-3 text-muted">Đang tải danh sách hồ sơ thuế &amp; ngân hàng...</p>
      ) : visible.length === 0 ? (
        <p className="py-3 text-muted">Không có hồ sơ thuế &amp; ngân hàng nào ở trạng thái này.</p>
      ) : (
        <div className="table-responsive">
          <table className="table align-middle">
            <thead>
              <tr>
                <th>Giảng viên</th>
                <th>CCCD / MST (che bảo mật)</th>
                <th>Ngân hàng &amp; Số TK</th>
                <th>Chủ tài khoản</th>
                <th>Ngày gửi</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {visible.map(item => (
                <tr key={item.id}>
                  <td>
                    <div className="fw-bold">{item.fullName}</div>
                    <div className="small text-muted">{item.email || item.login}</div>
                  </td>
                  <td>
                    <div>CCCD: {item.maskedNationalId || '—'}</div>
                    <div className="small text-muted">MST: {item.maskedTaxId || '—'}</div>
                  </td>
                  <td>
                    <div>{item.bankName || item.bankCode || '—'}</div>
                    <div className="small text-muted">STK: {item.maskedBankAccount || '—'}</div>
                  </td>
                  <td>{item.accountHolderName || '—'}</td>
                  <td className="small">{formatDateTime(item.submittedAt)}</td>
                  <td>
                    <div className="d-flex flex-wrap gap-2">
                      <button type="button" className="instructor-applications-button" onClick={() => openModal(item, 'details')}>
                        Xem
                      </button>
                      {item.status === 'PENDING' && (
                        <>
                          <button
                            type="button"
                            className="instructor-applications-button primary"
                            onClick={() => openModal(item, 'approve')}
                          >
                            Phê duyệt
                          </button>
                          <button type="button" className="instructor-applications-button danger" onClick={() => openModal(item, 'reject')}>
                            Từ chối
                          </button>
                        </>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {pageCount > 1 && (
        <div className="d-flex justify-content-between align-items-center mt-3">
          <span className="small text-muted">
            Trang {page + 1} / {pageCount} (Tổng {total} hồ sơ)
          </span>
          <div className="d-flex gap-2">
            <button type="button" className="instructor-applications-button" disabled={page <= 0} onClick={() => setPage(p => p - 1)}>
              Trước
            </button>
            <button
              type="button"
              className="instructor-applications-button"
              disabled={page + 1 >= pageCount}
              onClick={() => setPage(p => p + 1)}
            >
              Sau
            </button>
          </div>
        </div>
      )}

      {selected && dialogMode && (
        <TaxVerificationModal
          key={`${selected.id}-${dialogMode}`}
          selected={selected}
          dialogMode={dialogMode}
          reason={reason}
          setReason={setReason}
          acting={acting}
          actionError={actionError}
          onClose={closeModal}
          onConfirm={() => void confirmDecision()}
        />
      )}
    </div>
  );
};

export default TaxVerificationSection;
