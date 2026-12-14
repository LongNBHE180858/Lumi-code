import React, { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { classroomError } from 'app/shared/util/classroom-api';
import {
  getParentMonitoring,
  updateMonitoringConsent,
  type MonitoringConsent,
  type ParentChildAttemptView,
  type ParentChildOverview,
} from 'app/shared/util/class-exam-api';
import { createParentClassLinkCode } from 'app/shared/util/class-activity-api';
import { ChildClassPanel } from './child-class-panel';
import { ParentPracticePanel } from './parent-practice-panel';
import './parent-dashboard.scss';

const SECTIONS = [
  { id: 'classes', label: 'Lớp học' },
  { id: 'results', label: 'Kết quả kiểm tra' },
  { id: 'monitoring', label: 'Đồng ý giám sát' },
  { id: 'link', label: 'Liên kết con' },
] as const;

const VIOLATION_LABELS: Record<string, string> = {
  TAB_SWITCH: 'Chuyển tab trình duyệt',
  WINDOW_BLUR: 'Rời khỏi cửa sổ thi',
  FULLSCREEN_EXIT: 'Thoát toàn màn hình',
  FORBIDDEN_SHORTCUT: 'Dùng phím tắt bị cấm',
  CONTEXT_MENU: 'Mở menu chuột phải',
};

const REVIEW_LABELS: Record<string, string> = {
  PENDING: 'Chờ giáo viên xem xét',
  CONFIRMED: 'Đã xác nhận',
  DISMISSED: 'Đã bỏ qua',
};

const formatDate = (value: string) => new Date(value).toLocaleString('vi-VN');

const ParentLinkSection = () => {
  const [linkCode, setLinkCode] = useState<{ code: string; expiresAt: string } | null>(null);
  const [error, setError] = useState('');
  const [generating, setGenerating] = useState(false);
  const [copied, setCopied] = useState(false);

  const generateCode = async () => {
    setGenerating(true);
    setError('');
    setCopied(false);
    try {
      setLinkCode(await createParentClassLinkCode());
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setGenerating(false);
    }
  };

  const copyCode = async () => {
    if (!linkCode) return;
    try {
      await navigator.clipboard.writeText(linkCode.code);
      setCopied(true);
      setError('');
    } catch {
      setError('Không sao chép được. Bạn có thể chọn và sao chép mã bên dưới.');
    }
  };

  return (
    <section className="parent-panel">
      <h2>Liên kết với tài khoản của con</h2>
      <p>
        Tạo mã và gửi cho con. Trong tài khoản của con, mở <strong>Hồ sơ cá nhân → Liên kết phụ huynh</strong> để nhập mã.
      </p>
      <button type="button" className="parent-primary" disabled={generating} onClick={() => void generateCode()}>
        {generating ? 'Đang tạo mã…' : linkCode ? 'Tạo mã mới' : 'Tạo mã liên kết'}
      </button>
      {error && (
        <p className="parent-error" role="alert">
          {error}
        </p>
      )}
      {linkCode && (
        <div className="parent-code">
          <div>
            <label htmlFor="parent-generated-link-code">Mã liên kết</label>
            <input id="parent-generated-link-code" value={linkCode.code} readOnly onFocus={event => event.currentTarget.select()} />
            <small>Hết hạn lúc {formatDate(linkCode.expiresAt)}</small>
          </div>
          <button className="parent-secondary" type="button" onClick={() => void copyCode()}>
            {copied ? 'Đã sao chép' : 'Sao chép'}
          </button>
        </div>
      )}
    </section>
  );
};

const AttemptCard: React.FC<{ attempt: ParentChildAttemptView }> = ({ attempt }) => {
  const scoreText =
    attempt.status === 'IN_PROGRESS' ? 'Đang làm bài' : attempt.score != null ? 'Điểm: ' + attempt.score + '%' : 'Chưa công bố điểm';

  return (
    <article className="parent-attempt">
      <div className="parent-row">
        <div>
          <h3>{attempt.examTitle}</h3>
          <small>
            {attempt.className} · {attempt.assessmentType === 'PRACTICE' ? 'Luyện tập' : 'Kiểm tra'}
          </small>
        </div>
        <div className="parent-tags">
          <span className="parent-tag">{scoreText}</span>
          {attempt.monitoringStatus === 'LOCKED' && <span className="parent-tag parent-tag-alert">Đã khóa bài</span>}
        </div>
      </div>
      <p className="parent-attempt-time">
        {attempt.submittedAt
          ? 'Nộp lúc ' + formatDate(attempt.submittedAt)
          : attempt.startTime
            ? 'Bắt đầu lúc ' + formatDate(attempt.startTime)
            : ''}
      </p>
      {(attempt.instructorFeedback || attempt.events.length > 0) && (
        <details className="parent-attempt-details">
          <summary>
            {attempt.instructorFeedback ? 'Nhận xét' : 'Nhật ký vi phạm'}
            {attempt.instructorFeedback && attempt.events.length > 0 ? ' và nhật ký vi phạm' : ''}
            {attempt.violationCount > 0 ? ' · ' + attempt.violationCount + ' vi phạm' : ''}
          </summary>
          {attempt.instructorFeedback && <p>{attempt.instructorFeedback}</p>}
          {attempt.events.map(event => (
            <div className="parent-event" key={event.id}>
              <strong>{VIOLATION_LABELS[event.violationType] ?? event.violationType}</strong>
              <small>
                {REVIEW_LABELS[event.reviewStatus] ?? event.reviewStatus}
                {event.occurredAt ? ' · ' + formatDate(event.occurredAt) : ''}
              </small>
              {event.reviewNote && <p>{event.reviewNote}</p>}
            </div>
          ))}
        </details>
      )}
    </article>
  );
};

const ParentResults: React.FC<{ child: ParentChildOverview }> = ({ child }) => {
  const [classId, setClassId] = useState<number | null>(null);
  const [onlyViolations, setOnlyViolations] = useState(false);
  const classes = new Map(child.attempts.flatMap(item => (item.classId == null ? [] : [[item.classId, item.className] as const])));
  const attempts = child.attempts.filter(item => classId == null || item.classId === classId);
  const canSeeMonitoring = child.monitoringConsent?.granted ?? false;
  const filterViolations = canSeeMonitoring && onlyViolations;
  const visible = attempts.filter(item => !filterViolations || item.violationCount > 0);
  const scored = attempts.flatMap(item => (item.score == null ? [] : [Number(item.score)]));
  const average = scored.length ? Math.round((scored.reduce((total, score) => total + score, 0) / scored.length) * 10) / 10 : null;
  const violations = attempts.reduce((total, item) => total + item.violationCount, 0);
  const locked = attempts.filter(item => item.monitoringStatus === 'LOCKED').length;

  return (
    <section className="parent-panel">
      <div className="parent-row parent-results-header">
        <h2>Kết quả kiểm tra</h2>
        {classes.size > 0 && (
          <label className="parent-inline-field">
            Lớp
            <select value={classId ?? ''} onChange={event => setClassId(event.target.value ? Number(event.target.value) : null)}>
              <option value="">Tất cả lớp</option>
              {Array.from(classes, ([id, name]) => (
                <option key={id} value={id}>
                  {name}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>
      <dl className="parent-metrics">
        <div>
          <dt>Lượt làm bài</dt>
          <dd>{attempts.length}</dd>
        </div>
        <div>
          <dt>Điểm trung bình</dt>
          <dd>{average == null ? '—' : average + '%'}</dd>
        </div>
        {canSeeMonitoring && (
          <>
            <div>
              <dt>Vi phạm</dt>
              <dd>{violations}</dd>
            </div>
            <div>
              <dt>Bài bị khóa</dt>
              <dd>{locked}</dd>
            </div>
          </>
        )}
      </dl>
      {canSeeMonitoring ? (
        <label className="parent-check">
          <input type="checkbox" checked={onlyViolations} onChange={event => setOnlyViolations(event.target.checked)} />
          Chỉ xem bài có vi phạm
        </label>
      ) : (
        <Link to="/parent?tab=monitoring">Xem trạng thái đồng ý giám sát</Link>
      )}
      {visible.length === 0 ? (
        <p className="parent-empty">{filterViolations ? 'Không có bài nào ghi nhận vi phạm.' : 'Chưa có lượt làm bài trong mục này.'}</p>
      ) : (
        <div className="parent-list">
          {visible.map(attempt => (
            <AttemptCard key={attempt.attemptId} attempt={attempt} />
          ))}
        </div>
      )}
    </section>
  );
};

const ParentMonitoringConsent: React.FC<{ child: ParentChildOverview; onChange: (consent: MonitoringConsent) => void }> = ({
  child,
  onChange,
}) => {
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const consent = child.monitoringConsent;
  if (!consent) return null;

  const change = async () => {
    setSaving(true);
    setError('');
    try {
      onChange(await updateMonitoringConsent(consent, !consent.granted));
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  return (
    <section className="parent-panel">
      <h2>Đồng ý giám sát bài kiểm tra của {child.studentName}</h2>
      <p>{consent.notice}</p>
      <p>Con vẫn có thể làm bài kiểm tra khi giám sát đang tắt.</p>
      <p role="status">{consent.granted ? 'Đã đồng ý giám sát' : 'Chưa đồng ý giám sát'}</p>
      {!consent.canGrant && <p>Cần xác minh quan hệ giám hộ trước khi đồng ý.</p>}
      {error && <p role="alert">{error}</p>}
      <button className="parent-primary" type="button" disabled={saving || !consent.canGrant} onClick={() => void change()}>
        {saving ? 'Đang lưu…' : consent.granted ? 'Thu hồi đồng ý' : 'Đồng ý giám sát'}
      </button>
    </section>
  );
};

export const ParentDashboard: React.FC = () => {
  const [params, setParams] = useSearchParams();
  const tab = params.get('tab');
  const section = tab === 'practice' ? 'practice' : (SECTIONS.find(item => item.id === tab)?.id ?? 'classes');
  const [children, setChildren] = useState<ParentChildOverview[]>([]);
  const [selectedStudentId, setSelectedStudentId] = useState<number | null>(null);
  const classId = Number(params.get('classId'));
  const selectedClassId = Number.isSafeInteger(classId) && classId > 0 ? classId : null;
  const requestedStudentId = params.has('studentId') ? Number(params.get('studentId')) : selectedStudentId;

  const [refresh, setRefresh] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;
    let pending = false;
    const load = async () => {
      if (pending) return;
      pending = true;
      try {
        const result = await getParentMonitoring();
        if (active) {
          setChildren(result.children);
          setError('');
        }
      } catch (cause) {
        if (active) setError(classroomError(cause));
      } finally {
        pending = false;
        if (active) setLoading(false);
      }
    };

    void load();
    const timer = section === 'results' ? window.setInterval(() => void load(), 10_000) : undefined;
    return () => {
      active = false;
      window.clearInterval(timer);
    };
  }, [refresh, section]);

  const matchingChild = children.find(item => item.studentId === requestedStudentId);
  const child = section === 'practice' ? matchingChild : (matchingChild ?? children[0]);

  return (
    <main className="parent-dashboard">
      <header className="parent-heading parent-row">
        <div>
          <h1>Theo dõi học tập của con</h1>
          <p>Xem lớp học, bài được giao và kết quả kiểm tra.</p>
        </div>
      </header>

      <div className="parent-layout">
        <aside className="parent-sidebar">
          {child && (
            <label className="parent-child-label">
              Học sinh đang theo dõi
              <select
                value={child.studentId}
                disabled={section === 'practice'}
                onChange={event => {
                  setSelectedStudentId(Number(event.target.value));
                  if (section === 'classes') setParams({});
                }}
              >
                {children.map(item => (
                  <option key={item.studentId} value={item.studentId}>
                    {item.studentName}
                  </option>
                ))}
              </select>
            </label>
          )}
          <nav aria-label="Mục theo dõi của phụ huynh">
            {SECTIONS.map(item => (
              <Link
                key={item.id}
                to={item.id === 'classes' ? '/parent' : '/parent?tab=' + item.id}
                aria-current={section === item.id ? 'page' : undefined}
              >
                {item.label}
              </Link>
            ))}
          </nav>
        </aside>

        <div className="parent-main">
          <div hidden={section !== 'link'}>
            <ParentLinkSection />
          </div>
          {section !== 'link' && (
            <>
              {error && (
                <p className="parent-error" role="alert">
                  {error}
                </p>
              )}
              {loading && !child && (
                <p role="status" className="parent-empty">
                  Đang tải danh sách học sinh…
                </p>
              )}
              {!child && !error && !loading && section !== 'practice' && (
                <section className="parent-panel">
                  <h2>Chưa liên kết với con</h2>
                  <p>Liên kết tài khoản của con để theo dõi lớp học và kết quả.</p>
                  <Link className="parent-primary" to="/parent?tab=link">
                    Liên kết con
                  </Link>
                </section>
              )}
              {child && section === 'classes' && (
                <ChildClassPanel
                  key={child.studentId + ':' + refresh}
                  studentId={child.studentId}
                  selectedClassId={matchingChild ? selectedClassId : null}
                  onSelect={id => {
                    setSelectedStudentId(child.studentId);
                    setParams(id == null ? {} : { studentId: String(child.studentId), classId: String(id) });
                  }}
                  onOpenPractice={id => setParams({ tab: 'practice', studentId: String(child.studentId), classId: String(id) })}
                />
              )}
              {section === 'practice' && child && selectedClassId != null && (
                <ParentPracticePanel
                  key={`${child.studentId}:${selectedClassId}:${refresh}`}
                  studentId={child.studentId}
                  studentName={child.studentName}
                  classId={selectedClassId}
                />
              )}
              {section === 'practice' && !loading && (!child || selectedClassId == null) && (
                <section className="parent-panel">
                  <p>Chọn lớp của con để giao bài luyện.</p>
                  <Link to="/parent" className="parent-secondary">
                    Về danh sách lớp
                  </Link>
                </section>
              )}
              {child && section === 'results' && <ParentResults key={child.studentId} child={child} />}
              {child && section === 'monitoring' && (
                <ParentMonitoringConsent
                  key={child.studentId}
                  child={child}
                  onChange={consent => {
                    setChildren(items =>
                      items.map(item => {
                        if (item.studentId !== child.studentId) return item;
                        if (consent.granted) return { ...item, monitoringConsent: consent };
                        const attempts = item.attempts
                          .filter(attempt => attempt.status !== 'IN_PROGRESS' || attempt.assessmentType === 'PRACTICE')
                          .map(attempt => ({ ...attempt, monitoringStatus: null, startTime: null, violationCount: 0, events: [] }));
                        return {
                          ...item,
                          monitoringConsent: consent,
                          attempts,
                          totalAttempts: attempts.length,
                          totalViolations: 0,
                          lockedAttempts: 0,
                        };
                      }),
                    );
                    setRefresh(value => value + 1);
                  }}
                />
              )}
            </>
          )}
        </div>
      </div>
    </main>
  );
};

export default ParentDashboard;
