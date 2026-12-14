import './instructor-tax-bank-card.scss';

import React, { useCallback, useEffect, useState } from 'react';
import axios from 'axios';
import { Button } from 'react-bootstrap';
import { Link, useLocation } from 'react-router';
import { toast } from 'react-toastify';

import { bankMatches, getFallbackBanks, loadBanks, type Bank } from 'app/modules/finance/banks';
import {
  getMyTaxVerification,
  lookupInstructorBankAccount,
  revealMyTaxVerification,
  sendTaxVerificationOtp,
  upsertMyTaxVerification,
} from './profile.api';
import type { RevealedTaxVerification, TaxVerificationView } from './profile.model';

const POLICY_VERSION = 'PDPD-2026.1';

const normalizeVietnameseUpper = (value: string) =>
  value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/gi, 'D')
    .toUpperCase()
    .replace(/[^A-Z0-9\s]/g, ' ')
    .replace(/\s+/g, ' ');

const statusMeta: Record<string, { label: string; className: string }> = {
  APPROVED: { label: 'Đã phê duyệt', className: 'status-approved' },
  PENDING: { label: 'Chờ Quản trị viên duyệt', className: 'status-pending' },
  REJECTED: { label: 'Bị từ chối - Cần cập nhật', className: 'status-rejected' },
  UNVERIFIED: { label: 'Chưa cập nhật', className: 'status-unverified' },
};

const extractApiError = (error: unknown, fallback: string): string => {
  if (axios.isAxiosError(error)) {
    const data = error.response?.data as { message?: string; detail?: string; title?: string } | undefined;
    return data?.detail || data?.message || data?.title || fallback;
  }
  if (error instanceof Error && error.message) return error.message;
  return fallback;
};

interface SavedSummaryProps {
  data: TaxVerificationView;
  revealed: RevealedTaxVerification | null;
  revealing: boolean;
  onToggleReveal: () => void;
  onStartEdit: () => void;
}

const TaxSavedSummary: React.FC<SavedSummaryProps> = ({ data, revealed, revealing, onToggleReveal, onStartEdit }) => (
  <>
    <div className="tax-summary-grid">
      <div className="tax-summary-item">
        <span className="summary-label">Số CCCD (12 số)</span>
        <span className="summary-value">{revealed ? revealed.nationalId : data.maskedNationalId || '—'}</span>
      </div>
      <div className="tax-summary-item">
        <span className="summary-label">Mã số thuế cá nhân</span>
        <span className="summary-value">{revealed ? revealed.taxId : data.maskedTaxId || '—'}</span>
      </div>
      <div className="tax-summary-item">
        <span className="summary-label">Ngân hàng thụ hưởng</span>
        <span className="summary-value">{data.bankName || data.bankCode || '—'}</span>
      </div>
      <div className="tax-summary-item">
        <span className="summary-label">Số tài khoản ngân hàng</span>
        <span className="summary-value">{revealed ? revealed.bankAccount : data.maskedBankAccount || '—'}</span>
      </div>
      <div className="tax-summary-item">
        <span className="summary-label">Tên chủ tài khoản</span>
        <span className="summary-value">{data.accountHolderName || '—'}</span>
      </div>
    </div>
    <div className="small text-muted mb-3">
      Dữ liệu được mã hóa <strong>AES-256-GCM</strong>. Đã xác nhận đồng ý xử lý dữ liệu (phiên bản{' '}
      <code>{data.consentPolicyVersion || POLICY_VERSION}</code>) lúc{' '}
      {data.consentAcceptedAt ? new Date(data.consentAcceptedAt).toLocaleString('vi-VN') : '—'}.
      {revealed && <span className="ms-2 text-primary fw-semibold">(Đang hiển thị số gốc — sẽ tự động che lại sau 60 giây)</span>}
    </div>
    <div className="d-flex flex-wrap gap-2">
      <Button variant="outline-secondary" size="sm" disabled={revealing} onClick={onToggleReveal}>
        {revealing ? 'Đang giải mã...' : revealed ? 'Ẩn thông tin gốc' : 'Hiện thông tin gốc (CCCD / MST / STK)'}
      </Button>
      <Button variant="outline-primary" size="sm" onClick={onStartEdit}>
        Cập nhật lại CCCD / MST / Ngân hàng (yêu cầu 2FA)
      </Button>
    </div>
  </>
);

interface InstructorTaxBankCardProps {
  onStatusChanged?: () => void;
}

export const InstructorTaxBankCard: React.FC<InstructorTaxBankCardProps> = ({ onStatusChanged }) => {
  const location = useLocation();
  const returnCourseId = new URLSearchParams(location.search).get('returnCourseId');

  const [data, setData] = useState<TaxVerificationView | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);

  const [revealed, setRevealed] = useState<RevealedTaxVerification | null>(null);
  const [revealing, setRevealing] = useState(false);

  const [banks, setBanks] = useState<Bank[]>(getFallbackBanks);
  const [bankQuery, setBankQuery] = useState('');
  const [bankDropdownOpen, setBankDropdownOpen] = useState(false);

  const [nationalId, setNationalId] = useState('');
  const [taxId, setTaxId] = useState('');
  const [syncTaxWithNationalId, setSyncTaxWithNationalId] = useState(true);
  const [bankCode, setBankCode] = useState('');
  const [bankName, setBankName] = useState('');
  const [bankAccount, setBankAccount] = useState('');
  const [accountHolderName, setAccountHolderName] = useState('');
  const [consentAccepted, setConsentAccepted] = useState(false);

  const [otpCode, setOtpCode] = useState('');
  const [otpSending, setOtpSending] = useState(false);
  const [otpCooldown, setOtpCooldown] = useState(0);
  const [otpSentNotice, setOtpSentNotice] = useState<string | null>(null);

  const [lookingUpBank, setLookingUpBank] = useState(false);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const fetchVerification = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    setRevealed(null);
    try {
      const result = await getMyTaxVerification();
      setData(result);
      setEditing(!result.hasExistingProfile);
      setAccountHolderName(result.accountHolderName || '');
      if (result.bankCode) {
        setBankCode(result.bankCode);
        setBankName(result.bankName || result.bankCode);
        setBankQuery(result.bankName || result.bankCode);
      }
    } catch (error) {
      setLoadError(extractApiError(error, 'Không tải được hồ sơ thuế & ngân hàng.'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void fetchVerification();
  }, [fetchVerification]);

  useEffect(() => {
    let mounted = true;
    loadBanks()
      .then(list => {
        if (mounted) setBanks(list);
      })
      .catch(() => {});
    return () => {
      mounted = false;
    };
  }, []);

  useEffect(() => {
    if (location.hash === '#tax-bank-verification') {
      document.getElementById('tax-bank-verification')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  }, [location.hash, loading]);

  useEffect(() => {
    if (otpCooldown <= 0) return undefined;
    const timer = window.setInterval(() => {
      setOtpCooldown(prev => (prev <= 1 ? 0 : prev - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [otpCooldown]);

  useEffect(() => {
    if (!revealed) return undefined;
    const timer = window.setTimeout(() => setRevealed(null), 60000);
    return () => window.clearTimeout(timer);
  }, [revealed]);

  const handleToggleReveal = async () => {
    if (revealed) {
      setRevealed(null);
      return;
    }
    setRevealing(true);
    try {
      const plain = await revealMyTaxVerification();
      setRevealed(plain);
    } catch (error) {
      toast.error(extractApiError(error, 'Không thể hiển thị thông tin gốc lúc này.'));
    } finally {
      setRevealing(false);
    }
  };

  const startEditingExisting = () => {
    setNationalId(revealed?.nationalId || '');
    setTaxId(revealed?.taxId || '');
    setSyncTaxWithNationalId(true);
    setBankAccount(revealed?.bankAccount || '');
    setAccountHolderName(data?.accountHolderName || '');
    if (data?.bankCode) {
      setBankCode(data.bankCode);
      setBankName(data.bankName || data.bankCode);
      setBankQuery(data.bankName || data.bankCode);
    }
    setConsentAccepted(false);
    setOtpCode('');
    setOtpSentNotice(null);
    setFormError(null);
    setEditing(true);

    if (!revealed && data?.hasExistingProfile) {
      revealMyTaxVerification()
        .then(plain => {
          setRevealed(plain);
          setNationalId(prev => prev || plain.nationalId);
          setTaxId(prev => prev || plain.taxId);
          setBankAccount(prev => prev || plain.bankAccount);
        })
        .catch(() => {});
    }
  };

  const handleSelectBank = (bank: Bank) => {
    setBankCode(bank.code);
    setBankName(`${bank.shortName} - ${bank.name}`);
    setBankQuery(`${bank.shortName} (${bank.code})`);
    setBankDropdownOpen(false);
  };

  const handleLookupBank = async () => {
    if (!bankCode || !/^\d{6,25}$/.test(bankAccount.trim())) {
      setFormError('Vui lòng chọn ngân hàng và nhập số tài khoản hợp lệ (6–25 chữ số) trước khi tra cứu.');
      return;
    }
    setLookingUpBank(true);
    setFormError(null);
    try {
      const res = await lookupInstructorBankAccount(bankCode, bankAccount.trim());
      if (res.accountHolderName) {
        setAccountHolderName(res.accountHolderName);
      }
      toast.info(`Đã tra cứu chủ tài khoản qua NAPAS: ${res.accountHolderName}`);
    } catch (error) {
      setFormError(extractApiError(error, 'Không tra cứu được số tài khoản ngân hàng.'));
    } finally {
      setLookingUpBank(false);
    }
  };

  const handleSendOtp = async () => {
    setOtpSending(true);
    setFormError(null);
    try {
      const res = await sendTaxVerificationOtp();
      setOtpSentNotice(res.message);
      setOtpCooldown(res.cooldownSeconds ?? 60);
      toast.success('Đã gửi mã OTP 6 chữ số đến email của bạn.');
    } catch (error) {
      setFormError(extractApiError(error, 'Không thể gửi mã OTP lúc này. Vui lòng thử lại.'));
    } finally {
      setOtpSending(false);
    }
  };

  const validateBeforeSubmit = () => {
    const cleanNationalId = nationalId.trim();
    const cleanTaxId = syncTaxWithNationalId ? cleanNationalId : taxId.trim();
    const cleanAccount = bankAccount.trim();
    const cleanHolder = normalizeVietnameseUpper(accountHolderName).trim();

    if (!/^\d{12}$/.test(cleanNationalId)) return 'Số CCCD phải gồm đúng 12 chữ số.';
    if (!/^\d{12}$/.test(cleanTaxId) || cleanTaxId !== cleanNationalId) {
      return 'Theo Thông tư 86/2024/TT-BTC, Mã số thuế cá nhân gồm 12 chữ số trùng với Số định danh cá nhân (CCCD).';
    }
    if (!bankCode) return 'Vui lòng chọn một ngân hàng từ danh sách gợi ý.';
    if (!/^\d{6,25}$/.test(cleanAccount)) return 'Số tài khoản ngân hàng phải từ 6 đến 25 chữ số.';
    if (cleanHolder.length < 2) return 'Vui lòng nhập Tên chủ tài khoản ngân hàng (chữ in hoa không dấu).';
    if (!consentAccepted) {
      return 'Vui lòng tích chọn xác nhận đồng ý cung cấp và bảo mật dữ liệu cá nhân (Nghị định 13/2023/NĐ-CP).';
    }
    if (data?.hasExistingProfile && !/^\d{6}$/.test(otpCode.trim())) {
      return 'Vui lòng nhập mã OTP 6 chữ số (2FA) đã gửi về email để xác nhận thay đổi hồ sơ.';
    }
    return null;
  };

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    setFormError(null);

    const validationError = validateBeforeSubmit();
    if (validationError) {
      setFormError(validationError);
      return;
    }

    const cleanNationalId = nationalId.trim();
    const cleanTaxId = syncTaxWithNationalId ? cleanNationalId : taxId.trim();

    setSaving(true);
    try {
      const updated = await upsertMyTaxVerification({
        nationalId: cleanNationalId,
        taxId: cleanTaxId,
        bankCode,
        bankName: bankName || bankCode,
        bankAccount: bankAccount.trim(),
        accountHolderName: normalizeVietnameseUpper(accountHolderName).trim(),
        consentAccepted,
        policyVersion: POLICY_VERSION,
        otpCode: data?.hasExistingProfile ? otpCode.trim() : undefined,
      });
      setData(updated);
      setRevealed(null);
      setEditing(false);
      setNationalId('');
      setTaxId('');
      setBankAccount('');
      setOtpCode('');
      setConsentAccepted(false);
      toast.success('Đã gửi hồ sơ CCCD/MST & ngân hàng thành công! Hồ sơ đang chờ Quản trị viên phê duyệt.');
      onStatusChanged?.();
    } catch (error) {
      setFormError(extractApiError(error, 'Không thể lưu hồ sơ thuế & ngân hàng. Vui lòng kiểm tra lại thông tin.'));
    } finally {
      setSaving(false);
    }
  };

  const currentStatus = data?.status || 'UNVERIFIED';
  const badge = statusMeta[currentStatus] || statusMeta.UNVERIFIED;
  const matchingBanks = banks.filter(b => bankMatches(b, bankQuery)).slice(0, 8);

  return (
    <section id="tax-bank-verification" className="profile-panel instructor-tax-card" aria-labelledby="instructor-tax-bank-title">
      {returnCourseId && /^\d+$/.test(returnCourseId) && (
        <div className="tax-return-banner">
          <span>Bạn đang cập nhật hồ sơ thuế &amp; ngân hàng để gửi duyệt khóa học có thu phí.</span>
          <Link to={`/instructor/courses/${returnCourseId}/builder`}>← Quay lại khóa học đang soạn</Link>
        </div>
      )}

      <div className="tax-card-header">
        <div>
          <p className="tax-eyebrow">ĐỊNH DANH THUẾ &amp; TÀI KHOẢN NHẬN DOANH THU</p>
          <h3 id="instructor-tax-bank-title" className="profile-panel-title">
            Hồ sơ CCCD, Mã số thuế &amp; Ngân hàng
          </h3>
          <p className="tax-subtitle">
            Bắt buộc được Quản trị viên phê duyệt trước khi gửi duyệt <strong>khóa học có thu phí</strong> (khấu trừ 5% GTGT + 2% TNCN theo
            quy định thuế sàn TMĐT). Khóa học miễn phí không bị chặn bởi bước này.
          </p>
        </div>
        <span className={`tax-status-badge ${badge.className}`}>{badge.label}</span>
      </div>

      {loading && <p role="status">Đang tải thông tin hồ sơ thuế &amp; ngân hàng...</p>}

      {loadError && (
        <div className="tax-alert alert-rejected" role="alert">
          <div>{loadError}</div>
          <Button variant="outline-danger" size="sm" className="mt-2" onClick={() => void fetchVerification()}>
            Thử lại
          </Button>
        </div>
      )}

      {!loading && data && (
        <>
          {currentStatus === 'REJECTED' && data.rejectionReason && (
            <div className="tax-alert alert-rejected" role="alert">
              <strong>Lý do Quản trị viên từ chối:</strong> {data.rejectionReason}
            </div>
          )}

          {currentStatus === 'PENDING' && !editing && (
            <div className="tax-alert alert-pending" role="status">
              Hồ sơ của bạn đã được ghi nhận và đang chờ Quản trị viên xét duyệt. Sau khi được phê duyệt, bạn có thể quay lại khóa học bấm{' '}
              <strong>Tải lại danh sách kiểm tra</strong> để gửi duyệt khóa học có thu phí.
            </div>
          )}

          {currentStatus === 'APPROVED' && !editing && (
            <div className="tax-alert alert-success" role="status">
              Hồ sơ thuế &amp; ngân hàng đã được xác minh hợp lệ. Bạn đủ điều kiện gửi duyệt các khóa học có thu phí và nhận thanh toán
              doanh thu.
            </div>
          )}

          {data.hasExistingProfile && !editing && (
            <TaxSavedSummary
              data={data}
              revealed={revealed}
              revealing={revealing}
              onToggleReveal={() => void handleToggleReveal()}
              onStartEdit={startEditingExisting}
            />
          )}

          {editing && (
            <form onSubmit={e => void handleSubmit(e)} noValidate>
              {data.hasExistingProfile && (
                <div className="tax-alert alert-info">
                  <strong>Lưu ý bảo mật (GB-154):</strong> Việc thay đổi Số CCCD/MST hoặc Tài khoản ngân hàng yêu cầu xác thực OTP 2 lớp
                  (2FA) và sẽ đưa trạng thái xác minh về <strong>Chờ duyệt</strong> cho tới khi Quản trị viên phê duyệt lại.
                </div>
              )}

              {formError && (
                <div className="tax-alert alert-rejected" role="alert">
                  {formError}
                </div>
              )}

              <div className="tax-form-grid">
                <div className="tax-field">
                  <label htmlFor="tax-national-id">Số CCCD / Định danh cá nhân (12 số) *</label>
                  <input
                    id="tax-national-id"
                    type="text"
                    inputMode="numeric"
                    maxLength={12}
                    placeholder="Nhập đúng 12 chữ số CCCD"
                    value={nationalId}
                    disabled={saving}
                    onChange={e => {
                      const digits = e.target.value.replace(/\D/g, '').slice(0, 12);
                      setNationalId(digits);
                      if (syncTaxWithNationalId) setTaxId(digits);
                    }}
                  />
                  <span className="field-hint">Mỗi số CCCD chỉ được liên kết với duy nhất 1 tài khoản giảng viên trên LUMI.</span>
                </div>

                <div className="tax-field">
                  <label htmlFor="tax-personal-tax-id">Mã số thuế cá nhân (12 số) *</label>
                  <input
                    id="tax-personal-tax-id"
                    type="text"
                    inputMode="numeric"
                    maxLength={12}
                    placeholder="12 chữ số trùng số CCCD"
                    value={syncTaxWithNationalId ? nationalId : taxId}
                    disabled={saving || syncTaxWithNationalId}
                    onChange={e => setTaxId(e.target.value.replace(/\D/g, '').slice(0, 12))}
                  />
                  <label className="field-hint d-inline-flex align-items-center gap-2 mt-1" style={{ fontWeight: 500, cursor: 'pointer' }}>
                    <input
                      type="checkbox"
                      checked={syncTaxWithNationalId}
                      disabled={saving}
                      onChange={e => {
                        setSyncTaxWithNationalId(e.target.checked);
                        if (e.target.checked) setTaxId(nationalId);
                      }}
                    />
                    <span>Dùng số CCCD 12 số làm Mã số thuế (theo Thông tư 86/2024/TT-BTC)</span>
                  </label>
                </div>

                <div className="tax-field tax-bank-dropdown-wrap">
                  <label htmlFor="tax-bank-search">Ngân hàng nhận doanh thu *</label>
                  <input
                    id="tax-bank-search"
                    type="text"
                    autoComplete="off"
                    placeholder="Tìm tên hoặc mã ngân hàng (VD: Vietcombank, MB...)"
                    value={bankQuery}
                    disabled={saving}
                    onFocus={() => setBankDropdownOpen(true)}
                    onBlur={() => setBankDropdownOpen(false)}
                    onChange={e => {
                      setBankQuery(e.target.value);
                      setBankCode('');
                      setBankName('');
                      setBankDropdownOpen(true);
                    }}
                  />
                  {bankDropdownOpen && (
                    <div className="tax-bank-options" role="listbox" aria-label="Danh sách ngân hàng">
                      {matchingBanks.map(bank => (
                        <button
                          key={bank.code}
                          type="button"
                          role="option"
                          aria-selected={bank.code === bankCode}
                          onMouseDown={e => e.preventDefault()}
                          onClick={() => handleSelectBank(bank)}
                        >
                          <strong>
                            {bank.shortName} ({bank.code})
                          </strong>
                          <small>{bank.name}</small>
                        </button>
                      ))}
                      {matchingBanks.length === 0 && <div className="p-2 small text-muted">Không tìm thấy ngân hàng phù hợp.</div>}
                    </div>
                  )}
                  <span className="field-hint">
                    {bankCode ? `Đã chọn mã ngân hàng: ${bankCode}` : 'Chọn ngân hàng từ danh sách gợi ý.'}
                  </span>
                </div>

                <div className="tax-field">
                  <label htmlFor="tax-bank-account">Số tài khoản ngân hàng *</label>
                  <div className="tax-inline-input-group">
                    <input
                      id="tax-bank-account"
                      type="text"
                      inputMode="numeric"
                      maxLength={25}
                      placeholder="Nhập số tài khoản ngân hàng"
                      value={bankAccount}
                      disabled={saving}
                      onChange={e => setBankAccount(e.target.value.replace(/\D/g, '').slice(0, 25))}
                    />
                    {data.bankLookupEnabled && (
                      <Button
                        type="button"
                        variant="outline-secondary"
                        size="sm"
                        disabled={saving || lookingUpBank || !bankCode || bankAccount.length < 6}
                        onClick={() => void handleLookupBank()}
                      >
                        {lookingUpBank ? 'Đang tra...' : 'Tra cứu NAPAS'}
                      </Button>
                    )}
                  </div>
                  <span className="field-hint">Chỉ nhập chữ số (từ 6 đến 25 chữ số, không nhập số thẻ ATM).</span>
                </div>

                <div className="tax-field tax-field-wide">
                  <label htmlFor="tax-account-holder">Tên chủ tài khoản ngân hàng (không dấu) *</label>
                  <input
                    id="tax-account-holder"
                    type="text"
                    maxLength={255}
                    placeholder="VD: NGO THANH BINH (nhập chính xác tên chủ tài khoản ngân hàng)"
                    value={accountHolderName}
                    disabled={saving}
                    onChange={e => setAccountHolderName(normalizeVietnameseUpper(e.target.value))}
                  />
                  <span className="field-hint">
                    Tự động chuyển sang chữ IN HOA KHÔNG DẤU theo chuẩn ngân hàng. Bạn tự nhập theo tên thật trên tài khoản ngân hàng (không
                    bắt buộc giống tên hiển thị tài khoản).
                  </span>
                </div>
              </div>

              {data.hasExistingProfile && (
                <div className="tax-2fa-box">
                  <div className="tax-2fa-title">Xác thực bảo mật 2 lớp (2FA) khi thay đổi thông tin</div>
                  <div className="tax-2fa-desc">
                    Nhấn gửi mã OTP để nhận mã 6 chữ số qua email đăng ký tài khoản trước khi lưu thông tin mới.
                  </div>
                  <div className="tax-inline-input-group">
                    <input
                      id="tax-2fa-otp"
                      aria-label="Mã OTP xác thực 2FA"
                      type="text"
                      inputMode="numeric"
                      maxLength={6}
                      placeholder="Nhập mã OTP 6 chữ số"
                      value={otpCode}
                      disabled={saving}
                      onChange={e => setOtpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                      style={{ maxWidth: 240, padding: '8px 12px', borderRadius: 10, border: '1px solid #cbd5e1' }}
                    />
                    <Button
                      type="button"
                      variant="warning"
                      size="sm"
                      disabled={saving || otpSending || otpCooldown > 0}
                      onClick={() => void handleSendOtp()}
                    >
                      {otpSending ? 'Đang gửi...' : otpCooldown > 0 ? `Gửi lại sau ${otpCooldown}s` : 'Gửi mã OTP qua Email'}
                    </Button>
                  </div>
                  {otpSentNotice && <div className="small text-success mt-2">{otpSentNotice}</div>}
                </div>
              )}

              <div className="tax-consent-box">
                <label className="tax-consent-label" htmlFor="tax-pdpd-consent">
                  <input
                    id="tax-pdpd-consent"
                    type="checkbox"
                    checked={consentAccepted}
                    disabled={saving}
                    onChange={e => setConsentAccepted(e.target.checked)}
                  />
                  <span>
                    Tôi xác nhận các thông tin trên là chính xác và{' '}
                    <strong>chấp nhận cung cấp Số CCCD, Mã số thuế cá nhân và Tài khoản ngân hàng</strong> để LUMI phục vụ xác minh danh
                    tính giảng viên, khấu trừ &amp; kê khai thuế sàn TMĐT và chi trả doanh thu khóa học. Hệ thống cam kết mã hóa bảo vệ dữ
                    liệu (<code>AES-256-GCM</code>), che thông tin nhạy cảm và tuân thủ <strong>Nghị định 13/2023/NĐ-CP</strong> về bảo vệ
                    dữ liệu cá nhân. *
                  </span>
                </label>
              </div>

              <div className="tax-actions">
                <Button type="submit" variant="primary" disabled={saving || !consentAccepted}>
                  {saving ? 'Đang xác thực & lưu...' : 'Lưu & Gửi xác minh hồ sơ'}
                </Button>
                {data.hasExistingProfile && (
                  <Button
                    type="button"
                    variant="outline-secondary"
                    disabled={saving}
                    onClick={() => {
                      setEditing(false);
                      setFormError(null);
                    }}
                  >
                    Hủy thay đổi
                  </Button>
                )}
              </div>
            </form>
          )}
        </>
      )}
    </section>
  );
};

export default InstructorTaxBankCard;
