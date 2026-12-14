import React, { useEffect, useState } from 'react';
import { getAnnouncements, publishAnnouncement, type ClassAnnouncement } from 'app/shared/util/class-activity-api';
import { classroomError } from 'app/shared/util/classroom-api';

export const AnnouncementList: React.FC<{ items: ClassAnnouncement[] }> = ({ items }) => (
  <div>
    {items.length === 0 && <p>Chưa có thông báo.</p>}
    {items.map(item => (
      <article className="classroom-row" key={item.id}>
        <div>
          <strong>{item.title}</strong>
          <small>{new Date(item.createdAt).toLocaleString('vi-VN')}</small>
          <p style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{item.content}</p>
        </div>
      </article>
    ))}
  </div>
);

export const ClassAnnouncements: React.FC<{ classId: number; instructor?: boolean }> = ({ classId, instructor }) => {
  const [items, setItems] = useState<ClassAnnouncement[] | null>(null);
  const [title, setTitle] = useState('');
  const [content, setContent] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    void getAnnouncements(classId)
      .then(data => active && setItems(data))
      .catch(cause => active && setError(classroomError(cause)));
    return () => {
      active = false;
    };
  }, [classId]);

  const publish = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!title.trim() || !content.trim()) return;
    setError(null);
    setSaving(true);
    try {
      await publishAnnouncement(classId, title.trim(), content.trim());
      setTitle('');
      setContent('');
      setItems(await getAnnouncements(classId));
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  return (
    <section className="classroom-panel">
      <h2>Thông báo lớp</h2>
      {instructor && (
        <form className="classroom-task-form" onSubmit={event => void publish(event)}>
          <label>
            Tiêu đề
            <input value={title} maxLength={150} required onChange={event => setTitle(event.target.value)} />
          </label>
          <label>
            Nội dung
            <textarea value={content} maxLength={3000} required onChange={event => setContent(event.target.value)} />
          </label>
          <button type="submit" disabled={saving}>
            Đăng thông báo
          </button>
        </form>
      )}
      {error && (
        <p className="classroom-error" role="alert">
          {error}
        </p>
      )}
      {items && <AnnouncementList items={items} />}
      {!items && !error && <p>Đang tải thông báo…</p>}
    </section>
  );
};
