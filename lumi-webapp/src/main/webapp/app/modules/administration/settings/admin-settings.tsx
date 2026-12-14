import './admin-settings.scss';

import React, { useEffect, useState } from 'react';
import { RefreshCw, Save } from 'lucide-react';
import AdminLayout from '../layout/admin-layout';
import { courseCommissionApi, type CourseCommission, type CourseTaxRates } from 'app/shared/util/course-commission-api';

const decimalPercent = (value: string) =>
  /^(?:\d|[1-9]\d|100)(?:[.,]\d{1,2})?$/.test(value.trim()) && Number(value.replace(',', '.')) <= 100;

const taxFields: { key: keyof CourseTaxRates; label: string }[] = [
  { key: 'instructorVatPercent', label: 'GTGT giảng viên (%)' },
  { key: 'instructorPitPercent', label: 'TNCN giảng viên (%)' },
  { key: 'lumiVatPercent', label: 'VAT trong phí LUMI (%)' },
];

const AdminSettings = () => {
  const [commission, setCommission] = useState<CourseCommission | null>(null);
  const [input, setInput] = useState('');
  const [taxInput, setTaxInput] = useState<Record<keyof CourseTaxRates, string>>({
    instructorVatPercent: '',
    instructorPitPercent: '',
    lumiVatPercent: '',
  });
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');

  const load = async () => {
    setLoading(true);
    setError('');
    try {
      const response = await courseCommissionApi.get();
      setCommission(response.data);
      setInput(String(response.data.lumiPercent));
      setTaxInput({
        instructorVatPercent: String(response.data.taxRates.instructorVatPercent),
        instructorPitPercent: String(response.data.taxRates.instructorPitPercent),
        lumiVatPercent: String(response.data.taxRates.lumiVatPercent),
      });
    } catch {
      setError('Không tải được cấu hình. Vui lòng thử lại.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void load();
  }, []);

  const valid = decimalPercent(input) && Number(input.replace(',', '.')) <= (commission?.maxLumiPercent ?? 0);
  const proposedLumi = valid ? Number(input.replace(',', '.')) : null;
  const validTaxes = taxFields.every(field => decimalPercent(taxInput[field.key]));
  const proposedTaxes = validTaxes
    ? {
        instructorVatPercent: Number(taxInput.instructorVatPercent.replace(',', '.')),
        instructorPitPercent: Number(taxInput.instructorPitPercent.replace(',', '.')),
        lumiVatPercent: Number(taxInput.lumiVatPercent.replace(',', '.')),
      }
    : null;
  const taxLimit = proposedTaxes ? 100 - proposedTaxes.instructorVatPercent - proposedTaxes.instructorPitPercent : null;
  const taxValid = proposedTaxes !== null && taxLimit !== null && taxLimit >= (commission?.lumiPercent ?? 0);
  const taxChanged =
    commission !== null && proposedTaxes !== null && taxFields.some(field => proposedTaxes[field.key] !== commission.taxRates[field.key]);

  const save = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!valid || proposedLumi === null || saving) return;
    setSaving(true);
    setError('');
    setMessage('');
    try {
      const response = await courseCommissionApi.update(proposedLumi);
      setCommission(response.data);
      setInput(String(response.data.lumiPercent));
      setMessage('Đã lưu tỷ lệ hoa hồng.');
    } catch {
      setError('Không lưu được tỷ lệ hoa hồng. Vui lòng thử lại.');
    } finally {
      setSaving(false);
    }
  };

  const saveTaxes = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!taxValid || !taxChanged || !proposedTaxes || saving) return;
    setSaving(true);
    setError('');
    setMessage('');
    try {
      const response = await courseCommissionApi.updateTaxRates(proposedTaxes);
      setCommission(response.data);
      setTaxInput({
        instructorVatPercent: String(response.data.taxRates.instructorVatPercent),
        instructorPitPercent: String(response.data.taxRates.instructorPitPercent),
        lumiVatPercent: String(response.data.taxRates.lumiVatPercent),
      });
      setMessage('Đã lưu mức thuế cho đơn khóa học mới.');
    } catch {
      setError('Không lưu được mức thuế. Vui lòng kiểm tra tỷ lệ hoa hồng và thử lại.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <AdminLayout>
      <main className="admin-page-content admin-settings">
        <header className="admin-settings-heading">
          <h1>Cài đặt hệ thống</h1>
          <p>Quản lý cấu hình áp dụng cho toàn hệ thống.</p>
        </header>
        {error && (
          <div className="admin-settings-error" role="alert">
            {error}
          </div>
        )}
        {message && (
          <div className="admin-settings-success" role="status">
            {message}
          </div>
        )}
        <section className="admin-settings-card">
          <div className="admin-settings-card-heading">
            <div>
              <h2>Hoa hồng khóa học</h2>
              <p>Tỷ lệ LUMI áp dụng khi tạo đơn mua khóa học mới.</p>
            </div>
            <button type="button" className="admin-settings-button" onClick={() => void load()} disabled={loading || saving}>
              <RefreshCw size={17} aria-hidden="true" /> Làm mới
            </button>
          </div>
          {loading ? (
            <p>Đang tải cấu hình...</p>
          ) : (
            commission && (
              <form onSubmit={event => void save(event)}>
                <label htmlFor="lumi-commission">Tỷ lệ LUMI (%)</label>
                <div className="admin-settings-input-row">
                  <input
                    id="lumi-commission"
                    type="text"
                    inputMode="decimal"
                    value={input}
                    onChange={event => setInput(event.target.value)}
                    aria-invalid={!valid}
                  />
                  <span>%</span>
                </div>
                {!valid && (
                  <p className="admin-settings-error">Nhập tỷ lệ từ 0 đến {commission.maxLumiPercent}%, tối đa 2 chữ số thập phân.</p>
                )}
                <p>
                  Giảng viên: <strong>{proposedLumi === null ? '—' : (100 - proposedLumi).toLocaleString('vi-VN')}%</strong>
                </p>
                <button
                  type="submit"
                  className="admin-settings-button primary"
                  disabled={!valid || saving || proposedLumi === commission.lumiPercent}
                >
                  <Save size={17} aria-hidden="true" /> {saving ? 'Đang lưu...' : 'Lưu tỷ lệ'}
                </button>
              </form>
            )
          )}
        </section>
        <section className="admin-settings-card">
          <div className="admin-settings-card-heading">
            <div>
              <h2>Thuế khóa học</h2>
              <p>Mức thuế áp dụng khi tạo đơn mua khóa học mới.</p>
            </div>
          </div>
          {!loading && commission && (
            <form onSubmit={event => void saveTaxes(event)}>
              {taxFields.map(field => (
                <div key={field.key} className="admin-settings-tax-field">
                  <label htmlFor={field.key}>{field.label}</label>
                  <div className="admin-settings-input-row">
                    <input
                      id={field.key}
                      type="text"
                      inputMode="decimal"
                      value={taxInput[field.key]}
                      onChange={event => setTaxInput(previous => ({ ...previous, [field.key]: event.target.value }))}
                      aria-invalid={!decimalPercent(taxInput[field.key])}
                    />
                    <span>%</span>
                  </div>
                </div>
              ))}
              {!taxValid && (
                <p className="admin-settings-error">
                  Nhập mỗi mức thuế từ 0 đến 100%, tối đa 2 chữ số thập phân. Tổng thuế giảng viên và hoa hồng LUMI không được vượt 100%.
                </p>
              )}
              <button type="submit" className="admin-settings-button primary" disabled={!taxValid || !taxChanged || saving}>
                <Save size={17} aria-hidden="true" /> {saving ? 'Đang lưu...' : 'Lưu mức thuế'}
              </button>
            </form>
          )}
        </section>
      </main>
    </AdminLayout>
  );
};

export default AdminSettings;
