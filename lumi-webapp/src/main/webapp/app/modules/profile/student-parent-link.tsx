import React, { useState } from 'react';
import { Button, Form } from 'react-bootstrap';
import SettingsLayout from 'app/modules/account/settings-layout/settings-layout';
import { linkToParent } from 'app/shared/util/class-activity-api';
import { classroomError } from 'app/shared/util/classroom-api';

const StudentParentLink: React.FC = () => {
  const [code, setCode] = useState('');
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');

  const submit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (saving || !code.trim()) return;
    setSaving(true);
    setMessage('');
    setError('');
    try {
      await linkToParent(code.trim());
      setCode('');
      setMessage('Đã liên kết với phụ huynh.');
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  return (
    <SettingsLayout
      activeTab="parent-link"
      pageTitle="Cài đặt tài khoản"
      pageSubtitle="Quản lý thông tin cá nhân và các liên kết của tài khoản."
      currentBreadcrumb="Liên kết phụ huynh"
    >
      <section className="settings-card">
        <div className="settings-card-head">
          <h2 className="settings-card-title">Liên kết phụ huynh</h2>
          <p className="settings-card-subtitle">
            Nhập mã mà phụ huynh gửi cho bạn. Sau khi liên kết, phụ huynh có thể xem lớp học, tiến độ, kết quả đã công bố và cảnh báo thi
            của bạn.
          </p>
        </div>
        <Form onSubmit={submit}>
          <Form.Group className="mb-3" controlId="guardian-profile-link-code">
            <Form.Label>Mã phụ huynh</Form.Label>
            <Form.Control value={code} onChange={event => setCode(event.target.value)} maxLength={36} required autoComplete="off" />
          </Form.Group>
          <Button type="submit" disabled={saving || !code.trim()}>
            {saving ? 'Đang liên kết…' : 'Liên kết'}
          </Button>
        </Form>
        {message && (
          <p className="mb-0 text-success" role="status">
            {message}
          </p>
        )}
        {error && (
          <p className="mb-0 text-danger" role="alert">
            {error}
          </p>
        )}
      </section>
    </SettingsLayout>
  );
};

export default StudentParentLink;
