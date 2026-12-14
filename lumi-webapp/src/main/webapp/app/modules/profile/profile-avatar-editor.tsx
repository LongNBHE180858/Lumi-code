import React, { useEffect, useRef, useState } from 'react';
import { Button } from 'react-bootstrap';
import { toast } from 'react-toastify';
import axios from 'axios';

import defaultAvatar from '/content/images/profile-avatar.svg';
import { uploadMyAvatar } from './profile.api';

const maxAvatarSize = 5 * 1024 * 1024;

const ProfileAvatarEditor = ({ imageUrl, onSaved }: { imageUrl: string | null; onSaved: (url: string) => void }) => {
  const [currentImage, setCurrentImage] = useState(imageUrl);
  const [selection, setSelection] = useState<{ file: File; preview: string } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);
  const requestRef = useRef<AbortController | null>(null);

  useEffect(() => () => requestRef.current?.abort(), []);
  useEffect(() => {
    if (selection) return () => URL.revokeObjectURL(selection.preview);
  }, [selection]);

  const select = (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.currentTarget.files?.[0];
    event.currentTarget.value = '';
    if (!file) return;
    setSelection(null);
    if (!/\.(jpe?g|png)$/i.test(file.name) || !file.size || file.size > maxAvatarSize) {
      setError('Chọn ảnh JPG hoặc PNG có dung lượng tối đa 5 MB.');
      return;
    }
    setError(null);
    setSelection({ file, preview: URL.createObjectURL(file) });
  };

  const save = async () => {
    if (!selection || requestRef.current) return;
    const controller = new AbortController();
    requestRef.current = controller;
    setSaving(true);
    setError(null);
    try {
      const url = await uploadMyAvatar(selection.file, controller.signal);
      if (controller.signal.aborted) return;
      setCurrentImage(url);
      setSelection(null);
      onSaved(url);
      toast.success('Đã lưu ảnh đại diện.');
    } catch (cause) {
      if (controller.signal.aborted) return;
      const status = axios.isAxiosError(cause) ? cause.response?.status : undefined;
      setError(
        status === 400 || status === 413
          ? 'Ảnh không hợp lệ. Hãy chọn ảnh JPG hoặc PNG khác, tối đa 5 MB.'
          : 'Không lưu được ảnh đại diện. Bạn có thể thử lại.',
      );
    } finally {
      if (!controller.signal.aborted) {
        requestRef.current = null;
        setSaving(false);
      }
    }
  };

  const preview = error ? null : selection?.preview;
  const source = preview ?? (currentImage?.trim() || defaultAvatar);
  return (
    <div className="profile-avatar-editor" aria-busy={saving}>
      <img
        key={source}
        className="profile-avatar-image"
        src={source}
        alt={preview ? 'Xem trước ảnh đại diện' : 'Ảnh đại diện'}
        width={80}
        height={80}
        onError={event => {
          if (preview && !saving) {
            setSelection(null);
            setError('Không đọc được ảnh đã chọn.');
          } else if (!preview && event.currentTarget.getAttribute('src') !== defaultAvatar) {
            event.currentTarget.src = defaultAvatar;
          }
        }}
      />
      <input
        type="file"
        accept=".jpg,.jpeg,.png,image/jpeg,image/png"
        aria-label="Chọn tệp ảnh đại diện"
        ref={inputRef}
        onChange={select}
        disabled={saving}
        hidden
      />
      <div className="profile-avatar-editor-actions">
        <Button type="button" variant="outline-primary" size="sm" onClick={() => inputRef.current?.click()} disabled={saving}>
          {currentImage ? 'Đổi ảnh đại diện' : 'Thêm ảnh đại diện'}
        </Button>
        {selection && (
          <>
            <Button type="button" size="sm" disabled={saving} onClick={() => void save()}>
              {saving ? 'Đang lưu ảnh…' : 'Lưu ảnh'}
            </Button>
            <Button
              type="button"
              variant="outline-secondary"
              size="sm"
              disabled={saving}
              onClick={() => {
                setSelection(null);
                setError(null);
              }}
            >
              Hủy chọn ảnh
            </Button>
          </>
        )}
      </div>
      {error && (
        <p role="alert" className="profile-field-error">
          {error}
        </p>
      )}
    </div>
  );
};

export default ProfileAvatarEditor;
