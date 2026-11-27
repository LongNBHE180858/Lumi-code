import React, { useState } from 'react';
import axios from 'axios';
import { apiCreateParentLinkCode } from 'app/shared/api/auth.api';

interface LinkCodeResponse {
  code: string;
  expiresAt: string;
}

export const ParentLinkCodeCard: React.FC = () => {
  const [linkCode, setLinkCode] = useState<LinkCodeResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  const createCode = async () => {
    setLoading(true);
    setError(null);
    setCopied(false);
    try {
      const response = await apiCreateParentLinkCode();
      const value = response.data?.data as LinkCodeResponse | undefined;
      if (!value?.code || !value.expiresAt) throw new Error('Máy chủ không trả mã liên kết.');
      setLinkCode(value);
    } catch (cause) {
      setError(axios.isAxiosError(cause) ? cause.response?.data?.message || 'Không tạo được mã liên kết.' : 'Không tạo được mã liên kết.');
    } finally {
      setLoading(false);
    }
  };

  const copyCode = async () => {
    if (!linkCode) return;
    try {
      await navigator.clipboard.writeText(linkCode.code);
      setCopied(true);
    } catch {
      setError('Không sao chép được mã. Vui lòng chọn và sao chép thủ công.');
    }
  };

  return (
    <div className="profile-parent-code-card">
      <div className="profile-parent-code-header">
        <div>
          <h4>Tạo mã cho con học tiểu học</h4>
          <p>Con đang học lớp 1–5 cần mã này để đăng ký.</p>
        </div>
      </div>
      <button type="button" className="profile-parent-code-create" onClick={() => void createCode()} disabled={loading}>
        <span aria-hidden="true">＋</span> {loading ? 'Đang tạo mã...' : 'Tạo mã liên kết'}
      </button>
      {error && <p role="alert">{error}</p>}
      {linkCode && (
        <div className="profile-parent-code-result" role="status">
          <div className="profile-parent-code-value">
            <span>MÃ LIÊN KẾT CỦA BẠN</span>
            <code>{linkCode.code}</code>
          </div>
          <button type="button" className="profile-parent-code-copy" onClick={() => void copyCode()}>
            {copied ? 'Đã sao chép' : 'Sao chép mã'}
          </button>
          <small>Hết hạn: {new Date(linkCode.expiresAt).toLocaleString('vi-VN')}</small>
        </div>
      )}
    </div>
  );
};
