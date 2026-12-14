import React, { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import ClassroomMediaPreview from 'app/shared/components/classroom-media-preview';
import { updateClassTask, withdrawClassTask } from 'app/shared/util/class-activity-api';
import { classroomError, createClassTask, getInstructorClassroom, type Classroom, type ClassroomTask } from 'app/shared/util/classroom-api';
import 'app/modules/student/classroom.scss';
import ClassAssignmentReview from './components/class-assignment-review';
import './instructor-assignments.scss';

const basePath = (classId: number) => `/instructor/classes/${classId}`;
const listPath = (classId: number) => `${basePath(classId)}?tab=assignments`;
const taskPath = (classId: number, id: number | 'new') => `${basePath(classId)}/assignments/${id}`;
const deadline = (dueAt: string | null) => (dueAt ? new Date(dueAt).toLocaleString('vi-VN') : 'Không có hạn');
const localDateTime = (dueAt?: string | null) => {
  if (!dueAt) return '';
  const date = new Date(dueAt);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
};

export const InstructorAssignmentList: React.FC<{ classId: number; tasks: ClassroomTask[]; onRefresh: () => Promise<void> }> = ({
  classId,
  tasks,
  onRefresh,
}) => {
  const [withdrawingId, setWithdrawingId] = useState<number | null>(null);
  const [error, setError] = useState('');
  const withdraw = async (task: ClassroomTask) => {
    if (!window.confirm(`Thu hồi bài “${task.title}”? Học sinh sẽ không còn thấy bài này trong lớp.`)) return;
    setWithdrawingId(task.id);
    setError('');
    try {
      await withdrawClassTask(classId, task.id);
      await onRefresh();
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setWithdrawingId(null);
    }
  };
  return (
    <section className="classroom-panel assignment-list">
      <header className="assignment-heading">
        <div>
          <h2>Bài đã giao</h2>
          <span className="classroom-count-badge">{tasks.length} bài tập</span>
        </div>
        <Link className="assignment-primary" to={taskPath(classId, 'new')}>
          + Thêm bài tập
        </Link>
      </header>
      {error && (
        <p role="alert" className="classroom-error">
          {error}
        </p>
      )}
      {tasks.length === 0 && <p className="assignment-empty">Lớp chưa có bài tập được giao.</p>}
      {tasks.map(task => (
        <article className="assignment-list-card" key={task.id}>
          <div className="assignment-card-body">
            <h3>
              <Link to={taskPath(classId, task.id)}>{task.title}</Link>
            </h3>
            {task.instructions && <p>{task.instructions}</p>}
            <div className="assignment-meta">
              <span>Hạn nộp · {deadline(task.dueAt)}</span>
              {task.fileName && <span>Đính kèm · {task.fileName}</span>}
              {task.status === 'WITHDRAWN' && <span className="assignment-withdrawn">Đã thu hồi</span>}
            </div>
          </div>
          <div className="assignment-actions">
            <Link className="assignment-primary" to={taskPath(classId, task.id)}>
              Xem bài nộp
            </Link>
            {task.status !== 'WITHDRAWN' && (
              <>
                <Link className="assignment-secondary" to={`${taskPath(classId, task.id)}/edit`}>
                  Sửa
                </Link>
                <button type="button" className="assignment-danger" disabled={withdrawingId != null} onClick={() => void withdraw(task)}>
                  {withdrawingId === task.id ? 'Đang thu hồi…' : 'Thu hồi'}
                </button>
              </>
            )}
          </div>
        </article>
      ))}
    </section>
  );
};

const AssignmentForm: React.FC<{ room: Classroom; task?: ClassroomTask }> = ({ room, task }) => {
  const navigate = useNavigate();
  const [title, setTitle] = useState(task?.title ?? '');
  const [instructions, setInstructions] = useState(task?.instructions ?? '');
  const [dueAt, setDueAt] = useState(localDateTime(task?.dueAt));
  const [file, setFile] = useState<File | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (saving || !title.trim()) return;
    if (file) {
      const limit = /\.pdf$/i.test(file.name) ? 25 : /\.mp4$/i.test(file.name) ? 500 : 0;
      if (!limit || !file.size || file.size > limit * 1024 * 1024) {
        setError('Chọn tệp PDF tối đa 25 MB hoặc MP4 tối đa 500 MB.');
        return;
      }
    }
    setSaving(true);
    setError('');
    try {
      const values = { title: title.trim(), instructions: instructions.trim(), dueAt: dueAt ? new Date(dueAt).toISOString() : null };
      if (task) await updateClassTask(room.id, task.id, values);
      else await createClassTask(room.id, values, file);
      void navigate(listPath(room.id), { replace: true });
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  return (
    <form className="assignment-compose" onSubmit={event => void submit(event)}>
      <div className="assignment-compose-fields">
        <label>
          Tên bài tập
          <input
            value={title}
            maxLength={255}
            required
            placeholder="Ví dụ: Luyện tập phương trình bậc hai"
            onChange={event => setTitle(event.target.value)}
          />
        </label>
        <label>
          Hướng dẫn
          <textarea
            rows={7}
            value={instructions}
            maxLength={5000}
            placeholder="Học sinh cần làm gì và nộp bài như thế nào?"
            onChange={event => setInstructions(event.target.value)}
          />
        </label>
      </div>
      <aside className="assignment-settings">
        <h2>Thiết lập bài tập</h2>
        <label>
          Hạn nộp <small>(tùy chọn)</small>
          <input type="datetime-local" value={dueAt} onChange={event => setDueAt(event.target.value)} />
        </label>
        {!task && (
          <label className="assignment-upload">
            Tệp đính kèm
            <small>PDF tối đa 25 MB · MP4 tối đa 500 MB</small>
            <input type="file" accept=".pdf,.mp4,application/pdf,video/mp4" onChange={event => setFile(event.target.files?.[0] ?? null)} />
          </label>
        )}
        {task?.fileName && <small>Tệp hiện tại · {task.fileName}</small>}
      </aside>
      <footer className="assignment-compose-footer">
        {error && (
          <p className="classroom-error" role="alert">
            {error}
          </p>
        )}
        <div className="assignment-actions">
          <Link className="assignment-secondary" to={listPath(room.id)}>
            Hủy
          </Link>
          <button className="assignment-primary" type="submit" disabled={saving || !title.trim()}>
            {saving ? 'Đang lưu…' : task ? 'Lưu thay đổi' : 'Giao cho cả lớp'}
          </button>
        </div>
      </footer>
    </form>
  );
};

export const InstructorAssignmentPage: React.FC<{ mode: 'new' | 'edit' | 'review' }> = ({ mode }) => {
  const { id, assignmentId } = useParams();
  const classId = Number(id);
  const taskId = Number(assignmentId);
  const validClass = Number.isSafeInteger(classId) && classId > 0;
  const validRoute = validClass && (mode === 'new' || (Number.isSafeInteger(taskId) && taskId > 0));
  const [room, setRoom] = useState<Classroom | null>(null);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!validRoute) return;
    let active = true;
    setError('');
    setRoom(null);
    void getInstructorClassroom(classId)
      .then(data => active && setRoom(data))
      .catch(cause => active && setError(classroomError(cause)));
    return () => {
      active = false;
    };
  }, [classId, validRoute]);

  const task = room?.id === classId ? room.assignments.find(item => item.id === taskId) : undefined;
  const title = mode === 'new' ? 'Thêm bài tập' : mode === 'edit' ? 'Sửa bài tập' : (task?.title ?? 'Bài nộp');
  const pageError = !validRoute
    ? 'Đường dẫn bài tập không hợp lệ.'
    : error ||
      (room && mode !== 'new' && !task
        ? 'Không tìm thấy bài tập trong lớp.'
        : mode === 'edit' && task?.status === 'WITHDRAWN'
          ? 'Bài đã thu hồi không thể chỉnh sửa.'
          : '');

  return (
    <main className="classroom-page assignment-page">
      <Link className="assignment-secondary assignment-back" to={validClass ? listPath(classId) : '/instructor/classes'}>
        ← Bài đã giao
      </Link>
      <header className="assignment-page-header">
        <p>{room?.name}</p>
        <h1>{title}</h1>
        {mode === 'review' && task && <span>Hạn nộp · {deadline(task.dueAt)}</span>}
      </header>
      {pageError ? (
        <p role="alert" className="classroom-error">
          {pageError}
        </p>
      ) : !room ? (
        <p role="status" className="classroom-soft-note">
          Đang tải bài tập…
        </p>
      ) : mode === 'review' && task ? (
        <>
          {(task.instructions || task.fileType) && (
            <details className="assignment-instructions">
              <summary>Hướng dẫn và tài liệu bài tập</summary>
              {task.instructions && <p>{task.instructions}</p>}
              {task.fileType && (
                <ClassroomMediaPreview classId={classId} itemId={task.id} kind="assignment" fileType={task.fileType} title={task.title} />
              )}
            </details>
          )}
          <ClassAssignmentReview key={task.id} classId={classId} assignmentId={task.id} />
        </>
      ) : (
        <AssignmentForm key={`${room.id}:${mode}:${taskId}`} room={room} task={task} />
      )}
    </main>
  );
};
