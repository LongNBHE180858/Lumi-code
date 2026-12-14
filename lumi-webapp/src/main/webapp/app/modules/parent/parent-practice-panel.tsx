import React, { useEffect, useState } from 'react';
import { Link } from 'react-router';
import {
  createParentPracticeAssignment,
  getChildClass,
  getParentPracticeAssignments,
  getParentPracticeSuggestions,
  type ParentPracticeAssignment,
  type PracticeSuggestionsView,
} from 'app/shared/util/class-activity-api';
import { classroomError } from 'app/shared/util/classroom-api';

const STATUS = { NOT_STARTED: 'Chưa làm', IN_PROGRESS: 'Đang làm', COMPLETED: 'Đã hoàn thành' };
const MAX_QUESTIONS = 30;
const EMPTY_TOPIC = { key: '', count: 0 };

export const ParentPracticePanel: React.FC<{ studentId: number; studentName: string; classId: number }> = ({
  studentId,
  studentName,
  classId,
}) => {
  const [className, setClassName] = useState('');
  const [suggestions, setSuggestions] = useState<PracticeSuggestionsView | null>(null);
  const [selectedBankId, setSelectedBankId] = useState<number | null>(null);
  const [assignments, setAssignments] = useState<ParentPracticeAssignment[]>([]);
  const [view, setView] = useState<'compose' | 'history'>('compose');
  const [rows, setRows] = useState([EMPTY_TOPIC]);
  const [title, setTitle] = useState('');
  const [duration, setDuration] = useState('30');
  const [dueAt, setDueAt] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  useEffect(() => {
    let active = true;
    void Promise.all([
      getChildClass(studentId, classId),
      getParentPracticeSuggestions(studentId, classId),
      getParentPracticeAssignments(studentId, classId),
    ])
      .then(([detail, data, history]) => {
        if (!active) return;
        setClassName(detail.classroom.name);
        setSuggestions(data);
        setAssignments(history);
      })
      .catch(cause => active && setError(classroomError(cause)));
    return () => {
      active = false;
    };
  }, [studentId, classId]);

  const handleBankFilterChange = async (nextBankId: number | null) => {
    setSelectedBankId(nextBankId);
    setRows([EMPTY_TOPIC]);
    setError('');
    try {
      const data = await getParentPracticeSuggestions(studentId, classId, nextBankId);
      setSuggestions(data);
    } catch (cause) {
      setError(classroomError(cause));
    }
  };

  const useServerTopics = Boolean(suggestions?.topics && suggestions.topics.length > 0);
  const groups = new Map<string, { name: string; availableCount: number; ids: number[] }>();
  if (useServerTopics) {
    for (const topic of suggestions?.topics ?? []) {
      groups.set(topic.topicKey, {
        name: topic.topicName,
        availableCount: topic.availableCount,
        ids: [],
      });
    }
  } else {
    for (const question of suggestions?.questions ?? []) {
      const key = question.topicKey ?? question.knowledgeNodeId?.toString() ?? 'unclassified';
      const group = groups.get(key) ?? { name: question.knowledgeNodeName, availableCount: 0, ids: [] };
      group.ids.push(question.questionId);
      group.availableCount = group.ids.length;
      groups.set(key, group);
    }
  }
  const total = rows.reduce((sum, row) => sum + row.count, 0);
  const availableCount = Array.from(groups.values()).reduce((sum, group) => sum + group.availableCount, 0);
  const limit = Math.min(MAX_QUESTIONS, availableCount);
  const firstGroup = groups.get(rows[0].key);
  const defaultTitle = rows.length === 1 && firstGroup ? `Ôn tập ${firstGroup.name}`.slice(0, 255) : 'Bài luyện tổng hợp';
  const complete = rows.every(row => row.key && row.count > 0);
  const canAdd = complete && rows.length < groups.size && total < limit;

  const maxForRow = (index: number, key: string) => {
    const otherRows = rows.filter((_, position) => position !== index);
    const reserved = otherRows.reduce((sum, row) => sum + Math.max(1, row.count), 0);
    return Math.max(0, Math.min(groups.get(key)?.availableCount ?? 0, limit - reserved));
  };

  const updateRow = (index: number, key: string, requestedCount: number) => {
    if (rows.some((row, position) => position !== index && row.key === key && key !== '')) return;
    const max = maxForRow(index, key);
    const count = Number.isInteger(requestedCount) ? Math.max(0, Math.min(requestedCount, max)) : 0;
    setRows(items => items.map((row, position) => (position === index ? { key, count } : row)));
  };

  const assign = async (event: React.FormEvent) => {
    event.preventDefault();
    if (busy || !complete || total < 1 || total > limit) return;
    const payload = useServerTopics
      ? {
          title: title.trim() || defaultTitle,
          topicSelections: rows.map(row => ({ topicKey: row.key, count: row.count })),
          bankId: selectedBankId,
          durationMinutes: Number(duration),
          dueAt: dueAt ? new Date(dueAt).toISOString() : null,
        }
      : (() => {
          const selectedIds = rows.flatMap(row => groups.get(row.key)?.ids.slice(0, row.count) ?? []);
          if (selectedIds.length !== total || new Set(selectedIds).size !== total) return null;
          return {
            title: title.trim() || defaultTitle,
            questionIds: selectedIds,
            durationMinutes: Number(duration),
            dueAt: dueAt ? new Date(dueAt).toISOString() : null,
          };
        })();
    if (!payload) return;
    setBusy(true);
    setError('');
    try {
      const created = await createParentPracticeAssignment(studentId, classId, payload);
      setAssignments(items => [created, ...items]);
      setNotice(`Đã giao bài “${created.title}” (${created.questionCount} câu) cho ${studentName}.`);
      setRows([EMPTY_TOPIC]);
      setTitle('');
      setDuration('30');
      setDueAt('');
      setView('history');
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="parent-panel">
      <Link className="parent-back" to={`/parent?studentId=${studentId}&classId=${classId}`}>
        ← Quay lại lớp
      </Link>
      <h2>Giao bài luyện cho {studentName}</h2>
      {className && <p>{className}</p>}
      {error && (
        <p role="alert" className="parent-error">
          {error}
        </p>
      )}
      {notice && (
        <p role="status" className="parent-practice-notice">
          {notice}
        </p>
      )}
      {!suggestions && !error && <p role="status">Đang tải các dạng bài trong lớp…</p>}

      {suggestions && (
        <>
          <div className="parent-tags" aria-label="Màn hình giao bài">
            <button
              type="button"
              className="parent-secondary"
              aria-pressed={view !== 'history'}
              disabled={busy}
              onClick={() => {
                setView('compose');
                setError('');
              }}
            >
              Chọn bài luyện
            </button>
            <button
              type="button"
              className="parent-secondary"
              aria-pressed={view === 'history'}
              disabled={busy}
              onClick={() => {
                setView('history');
                setError('');
              }}
            >
              Bài đã giao ({assignments.length})
            </button>
          </div>

          {view === 'compose' && (
            <form className="parent-practice-form" onSubmit={event => void assign(event)}>
              <h3>Chọn chủ đề và số câu</h3>
              {suggestions.banks && suggestions.banks.length > 1 && (
                <div className="parent-practice-fields">
                  <label>
                    Lọc theo kho luyện tập
                    <select
                      value={selectedBankId ?? ''}
                      disabled={busy}
                      onChange={event => void handleBankFilterChange(event.target.value ? Number(event.target.value) : null)}
                    >
                      <option value="">Tất cả kho luyện tập ({suggestions.banks.length} kho)</option>
                      {suggestions.banks.map(bank => (
                        <option key={bank.bankId} value={bank.bankId}>
                          {bank.name} ({bank.questionCount} câu)
                        </option>
                      ))}
                    </select>
                  </label>
                </div>
              )}
              {groups.size === 0 ? (
                <p>Lớp này chưa có câu hỏi luyện tập nào được giáo viên mở cho phụ huynh.</p>
              ) : (
                <>
                  {rows.map((row, index) => {
                    const max = maxForRow(index, row.key);
                    return (
                      <div className="parent-practice-fields" key={index}>
                        <label>
                          Chủ đề {index + 1}
                          <select value={row.key} disabled={busy} onChange={event => updateRow(index, event.target.value, row.count || 1)}>
                            <option value="">Chọn chủ đề</option>
                            {Array.from(groups, ([key, group]) => (
                              <option
                                key={key}
                                value={key}
                                disabled={rows.some((item, position) => position !== index && item.key === key)}
                              >
                                {group.name} ({group.availableCount} câu có sẵn)
                              </option>
                            ))}
                          </select>
                        </label>
                        <label>
                          Số câu dòng {index + 1}
                          <select
                            value={row.count}
                            disabled={busy || !row.key}
                            onChange={event => updateRow(index, row.key, Number(event.target.value))}
                          >
                            {!row.key && <option value={0}>0</option>}
                            {Array.from({ length: max }, (_, value) => (
                              <option key={value + 1} value={value + 1}>
                                {value + 1}
                              </option>
                            ))}
                          </select>
                        </label>
                        {rows.length > 1 && (
                          <div>
                            <button
                              type="button"
                              className="parent-secondary"
                              aria-label={`Xóa dòng ${index + 1}`}
                              disabled={busy}
                              onClick={() => setRows(items => items.filter((_, position) => position !== index))}
                            >
                              Xóa dòng
                            </button>
                          </div>
                        )}
                      </div>
                    );
                  })}
                  <div className="parent-row">
                    <button
                      type="button"
                      className="parent-secondary"
                      disabled={busy || !canAdd}
                      onClick={() => setRows(items => [...items, EMPTY_TOPIC])}
                    >
                      Thêm chủ đề
                    </button>
                    <strong aria-live="polite">
                      Tổng số câu {total}/{limit}
                    </strong>
                  </div>
                </>
              )}
              <div className="parent-practice-fields">
                <label>
                  Tên bài luyện tập
                  <input maxLength={255} placeholder={defaultTitle} value={title} onChange={event => setTitle(event.target.value)} />
                </label>
                <label>
                  Thời lượng (phút)
                  <input required type="number" min={1} max={180} value={duration} onChange={event => setDuration(event.target.value)} />
                </label>
                <label>
                  Hạn nộp (tùy chọn)
                  <input type="datetime-local" value={dueAt} onChange={event => setDueAt(event.target.value)} />
                </label>
              </div>
              <div className="parent-practice-submit">
                <button type="submit" className="parent-primary-btn" disabled={busy || !complete || total === 0}>
                  {busy ? 'Đang giao bài…' : `Giao bài (${total} câu)`}
                </button>
              </div>
            </form>
          )}

          {view === 'history' && (
            <section className="parent-assigned-list">
              <h3>Bài luyện đã giao</h3>
              {assignments.length === 0 && <p>Bạn chưa giao bài luyện nào trong lớp này.</p>}
              {assignments.map(item => (
                <div className="parent-class-row" key={item.assignmentId}>
                  <div className="parent-row">
                    <strong>{item.title}</strong>
                    <span className="parent-tag">
                      {STATUS[item.status]}
                      {item.score != null ? ` · ${item.score}%` : ''}
                    </span>
                  </div>
                  <small>
                    {item.questionCount} câu · {item.durationMinutes} phút
                    {item.dueAt ? ` · Hạn: ${new Date(item.dueAt).toLocaleString('vi-VN')}` : ''}
                  </small>
                </div>
              ))}
            </section>
          )}
        </>
      )}
    </section>
  );
};
