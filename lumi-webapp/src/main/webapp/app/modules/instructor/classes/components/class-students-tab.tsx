import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { getLessonCounts, inviteToClass, type LessonCount } from 'app/shared/util/class-activity-api';
import {
  approveClassMember,
  classroomError,
  getClassLearningProgress,
  getInstructorClassMembers,
  rejectClassMember,
  removeClassMember,
  type ClassLearningProgress,
  type ClassroomMember,
} from 'app/shared/util/classroom-api';
import { getClassProgress, saveStudentProgressRemark, type ClassProgress } from 'app/shared/util/class-exam-api';
import InstructorPagination from './instructor-pagination';
import './class-students-tab.scss';

const PAGE_SIZE = 10;

interface Props {
  classId: number;
  joinCode?: string | null;
  onChanged?: () => void;
  onAssignPersonalExam?: (studentId: number) => void;
}

const initialsOf = (name: string): string => {
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'HS';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
};

const statusLabel: Record<ClassroomMember['status'], string> = {
  ACTIVE: 'Đang học',
  PENDING: 'Chờ duyệt',
  INVITED: 'Đã mời',
};

const statusOrder: Record<ClassroomMember['status'], number> = {
  PENDING: 0,
  INVITED: 1,
  ACTIVE: 2,
};

export const ClassStudentsTab: React.FC<Props> = ({ classId, joinCode, onChanged, onAssignPersonalExam }) => {
  const [allMembers, setAllMembers] = useState<ClassroomMember[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'ACTIVE' | 'PENDING' | 'INVITED'>('ALL');
  const [page, setPage] = useState(0);
  const [inviteUsername, setInviteUsername] = useState('');
  const [copiedCode, setCopiedCode] = useState(false);

  const [progress, setProgress] = useState<ClassProgress | null>(null);
  const [learning, setLearning] = useState<ClassLearningProgress | null>(null);
  const [lessonCounts, setLessonCounts] = useState<LessonCount[]>([]);

  const [selectedMember, setSelectedMember] = useState<ClassroomMember | null>(null);
  const [remarkDraft, setRemarkDraft] = useState('');
  const [savingRemark, setSavingRemark] = useState(false);
  const [remarkSaved, setRemarkSaved] = useState(false);
  const [confirmRemoveId, setConfirmRemoveId] = useState<number | null>(null);

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const firstPage = await getInstructorClassMembers(classId, 0);
      const restPages = await Promise.all(
        Array.from({ length: Math.max(0, firstPage.totalPages - 1) }, (_, idx) => getInstructorClassMembers(classId, idx + 1)),
      );
      const combined = [firstPage, ...restPages].flatMap(item => item.items);
      setAllMembers(combined);

      const [progResult, learnResult, lessonResult] = await Promise.allSettled([
        getClassProgress(classId),
        getClassLearningProgress(classId),
        getLessonCounts(classId),
      ]);
      if (progResult.status === 'fulfilled') setProgress(progResult.value);
      if (learnResult.status === 'fulfilled') setLearning(learnResult.value);
      if (lessonResult.status === 'fulfilled') setLessonCounts(lessonResult.value);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setLoading(false);
    }
  }, [classId]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  useEffect(() => {
    if (!selectedMember) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setSelectedMember(null);
        setConfirmRemoveId(null);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [selectedMember]);

  const progressByStudent = useMemo(() => new Map((progress?.students ?? []).map(item => [item.studentId, item])), [progress]);
  const learningByStudent = useMemo(() => new Map((learning?.students ?? []).map(item => [item.studentId, item])), [learning]);
  const lessonsByStudent = useMemo(() => new Map(lessonCounts.map(item => [item.studentId, item])), [lessonCounts]);

  const activeCount = useMemo(() => allMembers.filter(m => m.status === 'ACTIVE').length, [allMembers]);
  const pendingCount = useMemo(() => allMembers.filter(m => m.status === 'PENDING').length, [allMembers]);
  const invitedCount = useMemo(() => allMembers.filter(m => m.status === 'INVITED').length, [allMembers]);

  const filteredMembers = useMemo(() => {
    const query = search.trim().toLocaleLowerCase('vi-VN');
    return allMembers
      .filter(member => {
        if (statusFilter !== 'ALL' && member.status !== statusFilter) return false;
        if (query) {
          const hay = `${member.name} ${member.email}`.toLocaleLowerCase('vi-VN');
          return hay.includes(query);
        }
        return true;
      })
      .sort((a, b) => statusOrder[a.status] - statusOrder[b.status] || a.name.localeCompare(b.name, 'vi'));
  }, [allMembers, search, statusFilter]);

  const totalPages = Math.max(1, Math.ceil(filteredMembers.length / PAGE_SIZE));
  const safePage = Math.min(page, totalPages - 1);
  const visibleMembers = filteredMembers.slice(safePage * PAGE_SIZE, (safePage + 1) * PAGE_SIZE);

  const openDrawer = (member: ClassroomMember) => {
    setSelectedMember(member);
    setConfirmRemoveId(null);
    setRemarkSaved(false);
    setRemarkDraft(progressByStudent.get(member.studentId)?.instructorRemark ?? '');
  };

  const handleCopyCode = async () => {
    if (!joinCode) return;
    try {
      await navigator.clipboard.writeText(joinCode);
      setCopiedCode(true);
      window.setTimeout(() => setCopiedCode(false), 2000);
    } catch {
      setNotice(`Mã tham gia lớp: ${joinCode}`);
    }
  };

  const handleInvite = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!inviteUsername.trim()) return;
    setSaving(true);
    setError(null);
    setNotice(null);
    try {
      await inviteToClass(classId, inviteUsername.trim());
      setNotice(`Đã gửi lời mời tới "${inviteUsername.trim()}".`);
      setInviteUsername('');
      await loadAll();
      onChanged?.();
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  const handleApprove = async (member: ClassroomMember) => {
    setSaving(true);
    setError(null);
    try {
      await approveClassMember(classId, member.id);
      setNotice(`Đã duyệt "${member.name}" vào lớp.`);
      if (selectedMember?.id === member.id) setSelectedMember({ ...member, status: 'ACTIVE' });
      await loadAll();
      onChanged?.();
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  const handleRemove = async (member: ClassroomMember, isPending: boolean) => {
    setSaving(true);
    setError(null);
    try {
      if (isPending) await rejectClassMember(classId, member.id);
      else await removeClassMember(classId, member.id);
      setConfirmRemoveId(null);
      if (selectedMember?.id === member.id) setSelectedMember(null);
      setNotice(isPending ? `Đã từ chối yêu cầu của "${member.name}".` : `Đã đưa "${member.name}" ra khỏi lớp.`);
      await loadAll();
      onChanged?.();
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  const handleSaveRemark = async () => {
    if (!selectedMember) return;
    setSavingRemark(true);
    setRemarkSaved(false);
    setError(null);
    try {
      const saved = await saveStudentProgressRemark(classId, selectedMember.studentId, remarkDraft.trim());
      setProgress(current =>
        current
          ? {
              ...current,
              students: current.students.map(s =>
                s.studentId === selectedMember.studentId ? { ...s, instructorRemark: saved.remark, remarkUpdatedAt: saved.updatedAt } : s,
              ),
            }
          : current,
      );
      setRemarkSaved(true);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSavingRemark(false);
    }
  };

  const selectedProgress = selectedMember ? progressByStudent.get(selectedMember.studentId) : undefined;
  const selectedLearning = selectedMember ? learningByStudent.get(selectedMember.studentId) : undefined;
  const selectedLessons = selectedMember ? lessonsByStudent.get(selectedMember.studentId) : undefined;

  return (
    <section className="classroom-panel class-students-panel">
      <div className="class-students-head">
        <div>
          <h2>Học sinh trong lớp</h2>
          <p>
            {activeCount} đang học · {pendingCount} chờ duyệt{invitedCount > 0 ? ` · ${invitedCount} đã mời` : ''} · Bấm vào từng học sinh
            để xem chi tiết và ghi nhận xét.
          </p>
        </div>
        {joinCode && (
          <button type="button" className="class-students-join-chip" onClick={() => void handleCopyCode()}>
            <span>Mã lớp:</span>
            <strong>{joinCode}</strong>
            <span>{copiedCode ? '✓ Đã sao chép' : 'Sao chép'}</span>
          </button>
        )}
      </div>

      {error && (
        <p className="classroom-error" role="alert">
          {error}
        </p>
      )}
      {notice && (
        <p className="classroom-notice" role="status">
          {notice}
        </p>
      )}

      <div className="class-students-toolbar">
        <div className="class-students-filters">
          <input
            type="search"
            className="class-students-search"
            aria-label="Tìm học sinh"
            placeholder="Tìm theo tên hoặc email..."
            value={search}
            onChange={event => {
              setSearch(event.target.value);
              setPage(0);
            }}
          />
          <div className="class-students-pills" role="group" aria-label="Lọc trạng thái học sinh">
            <button
              type="button"
              className={statusFilter === 'ALL' ? 'is-active' : ''}
              onClick={() => {
                setStatusFilter('ALL');
                setPage(0);
              }}
            >
              Tất cả ({allMembers.length})
            </button>
            <button
              type="button"
              className={statusFilter === 'ACTIVE' ? 'is-active' : ''}
              onClick={() => {
                setStatusFilter('ACTIVE');
                setPage(0);
              }}
            >
              Đang học ({activeCount})
            </button>
            {pendingCount > 0 && (
              <button
                type="button"
                className={statusFilter === 'PENDING' ? 'is-active' : ''}
                onClick={() => {
                  setStatusFilter('PENDING');
                  setPage(0);
                }}
              >
                Chờ duyệt ({pendingCount})
              </button>
            )}
            {invitedCount > 0 && (
              <button
                type="button"
                className={statusFilter === 'INVITED' ? 'is-active' : ''}
                onClick={() => {
                  setStatusFilter('INVITED');
                  setPage(0);
                }}
              >
                Đã mời ({invitedCount})
              </button>
            )}
          </div>
        </div>

        <form className="class-students-invite" onSubmit={event => void handleInvite(event)}>
          <input
            id="invite-class-student"
            aria-label="Tên đăng nhập học sinh"
            placeholder="Tên đăng nhập học sinh"
            value={inviteUsername}
            maxLength={50}
            required
            onChange={event => setInviteUsername(event.target.value)}
          />
          <button type="submit" disabled={saving}>
            + Mời vào lớp
          </button>
        </form>
      </div>

      {loading ? (
        <p className="classroom-soft-note">Đang tải danh sách học sinh...</p>
      ) : filteredMembers.length === 0 ? (
        <p className="classroom-soft-note">
          {allMembers.length === 0 ? 'Chưa có học sinh nào trong lớp.' : 'Không tìm thấy học sinh phù hợp.'}
        </p>
      ) : (
        <div className="class-students-list">
          {visibleMembers.map(member => {
            const studProg = progressByStudent.get(member.studentId);
            const isSelected = selectedMember?.id === member.id;
            return (
              <div className={`class-student-row${isSelected ? ' is-selected' : ''}`} key={member.id}>
                <button type="button" className="class-student-main" onClick={() => openDrawer(member)}>
                  <span className="class-student-avatar" aria-hidden="true">
                    {initialsOf(member.name)}
                  </span>
                  <span className="class-student-identity">
                    <strong>{member.name}</strong>
                    <small>
                      {member.email}
                      {member.joinedAt ? ` · Tham gia ${new Date(member.joinedAt).toLocaleDateString('vi-VN')}` : ''}
                    </small>
                  </span>
                </button>

                {member.status === 'ACTIVE' && studProg && (
                  <div className="class-student-metrics">
                    <span>
                      Đề: {studProg.completedExams}/{studProg.totalExams}
                    </span>
                    {studProg.completedExams > 0 && <span>TB {Math.round(studProg.averageScore)}%</span>}
                  </div>
                )}

                <div className="class-student-right">
                  <span className={`class-student-status is-${member.status.toLowerCase()}`}>{statusLabel[member.status]}</span>
                  {member.status === 'PENDING' && (
                    <>
                      <button
                        type="button"
                        className="class-student-approve-btn"
                        disabled={saving}
                        onClick={() => void handleApprove(member)}
                      >
                        Duyệt
                      </button>
                      {confirmRemoveId === member.id ? (
                        <>
                          <button
                            type="button"
                            className="classroom-danger-action"
                            disabled={saving}
                            onClick={() => void handleRemove(member, true)}
                          >
                            Xác nhận từ chối
                          </button>
                          <button
                            type="button"
                            className="classroom-secondary-action"
                            disabled={saving}
                            onClick={() => setConfirmRemoveId(null)}
                          >
                            Hủy
                          </button>
                        </>
                      ) : (
                        <button
                          type="button"
                          className="class-student-ghost-danger"
                          disabled={saving}
                          onClick={() => setConfirmRemoveId(member.id)}
                        >
                          Từ chối
                        </button>
                      )}
                    </>
                  )}
                  {member.status === 'INVITED' && (
                    <button
                      type="button"
                      className="class-student-ghost-danger"
                      disabled={saving}
                      onClick={() => void handleRemove(member, false)}
                    >
                      Hủy lời mời
                    </button>
                  )}
                  {member.status === 'ACTIVE' && (
                    <button type="button" className="class-student-detail-btn" onClick={() => openDrawer(member)}>
                      Chi tiết →
                    </button>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}

      {filteredMembers.length > PAGE_SIZE && (
        <InstructorPagination
          page={safePage}
          totalPages={totalPages}
          totalItems={filteredMembers.length}
          itemLabel="học sinh"
          label="Phân trang học sinh"
          disabled={loading || saving}
          onPageChange={next => setPage(next)}
        />
      )}

      {selectedMember && (
        <div
          className="class-student-drawer-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label={`Hồ sơ ${selectedMember.name}`}
          onClick={event => {
            if (event.target === event.currentTarget) {
              setSelectedMember(null);
              setConfirmRemoveId(null);
            }
          }}
        >
          <aside className="class-student-drawer">
            <header className="class-student-drawer-header">
              <div style={{ display: 'flex', alignItems: 'center', gap: '12px', minWidth: 0 }}>
                <span className="class-student-avatar" aria-hidden="true">
                  {initialsOf(selectedMember.name)}
                </span>
                <div style={{ minWidth: 0 }}>
                  <h3>{selectedMember.name}</h3>
                  <p>{selectedMember.email}</p>
                </div>
              </div>
              <button
                type="button"
                className="class-student-drawer-close"
                aria-label="Đóng chi tiết học sinh"
                onClick={() => {
                  setSelectedMember(null);
                  setConfirmRemoveId(null);
                }}
              >
                ×
              </button>
            </header>

            <div className="class-student-drawer-body">
              <div className="class-student-drawer-meta">
                <span className={`class-student-status is-${selectedMember.status.toLowerCase()}`}>
                  {statusLabel[selectedMember.status]}
                </span>
                {selectedMember.joinedAt && <span>Tham gia ngày {new Date(selectedMember.joinedAt).toLocaleDateString('vi-VN')}</span>}
              </div>

              {selectedMember.status === 'ACTIVE' && (
                <>
                  <div className="class-student-stat-grid">
                    <div className="class-student-stat-card">
                      <span>Bài giảng đã học</span>
                      <strong>{selectedLessons ? `${selectedLessons.completedLessons}/${selectedLessons.totalLessons}` : '—'}</strong>
                    </div>
                    <div className="class-student-stat-card">
                      <span>Bài tập đã nộp</span>
                      <strong>
                        {selectedLearning ? `${selectedLearning.submittedAssignments}/${selectedLearning.totalAssignments}` : '—'}
                      </strong>
                    </div>
                    <div className="class-student-stat-card">
                      <span>Đề kiểm tra đã làm</span>
                      <strong>{selectedProgress ? `${selectedProgress.completedExams}/${selectedProgress.totalExams}` : '—'}</strong>
                    </div>
                    <div className="class-student-stat-card">
                      <span>Điểm kiểm tra TB</span>
                      <strong>
                        {selectedProgress && selectedProgress.completedExams > 0 ? `${Math.round(selectedProgress.averageScore)}%` : '—'}
                      </strong>
                    </div>
                  </div>

                  {selectedProgress && selectedProgress.weakTopics && selectedProgress.weakTopics.length > 0 && (
                    <div className="class-student-drawer-section">
                      <h4>Chủ đề cần củng cố</h4>
                      <ul className="class-student-weak-list">
                        {selectedProgress.weakTopics.slice(0, 4).map(topic => (
                          <li key={topic.topic}>
                            <strong>{topic.topic}</strong>
                            <span>
                              Đúng {topic.correctCount}/{topic.totalCount}
                            </span>
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}

                  <div className="class-student-drawer-section">
                    <h4>Nhận xét của giáo viên (gửi phụ huynh)</h4>
                    <textarea
                      aria-label="Nhận xét của giáo viên"
                      placeholder="Nhập nhận xét ngắn về tình hình học tập của em..."
                      maxLength={2000}
                      value={remarkDraft}
                      onChange={event => {
                        setRemarkDraft(event.target.value);
                        setRemarkSaved(false);
                      }}
                    />
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '8px' }}>
                      <span style={{ fontSize: '12.5px', color: '#15803d', fontWeight: 600 }}>
                        {remarkSaved ? '✓ Đã lưu nhận xét' : ''}
                      </span>
                      <button
                        type="button"
                        className="class-student-approve-btn"
                        disabled={savingRemark}
                        onClick={() => void handleSaveRemark()}
                      >
                        {savingRemark ? 'Đang lưu...' : 'Lưu nhận xét'}
                      </button>
                    </div>
                  </div>
                </>
              )}
            </div>

            <footer className="class-student-drawer-footer">
              {selectedMember.status === 'ACTIVE' && onAssignPersonalExam && (
                <button
                  type="button"
                  className="class-student-detail-btn"
                  onClick={() => {
                    const id = selectedMember.studentId;
                    setSelectedMember(null);
                    onAssignPersonalExam(id);
                  }}
                >
                  + Giao bài kiểm tra riêng
                </button>
              )}

              {selectedMember.status === 'ACTIVE' &&
                (confirmRemoveId === selectedMember.id ? (
                  <div style={{ display: 'flex', gap: '6px' }}>
                    <button
                      type="button"
                      className="classroom-danger-action"
                      disabled={saving}
                      onClick={() => void handleRemove(selectedMember, false)}
                    >
                      Xác nhận đưa ra
                    </button>
                    <button type="button" className="classroom-secondary-action" disabled={saving} onClick={() => setConfirmRemoveId(null)}>
                      Hủy
                    </button>
                  </div>
                ) : (
                  <button
                    type="button"
                    className="class-student-ghost-danger"
                    disabled={saving}
                    onClick={() => setConfirmRemoveId(selectedMember.id)}
                  >
                    Đưa ra khỏi lớp
                  </button>
                ))}
            </footer>
          </aside>
        </div>
      )}
    </section>
  );
};

export default ClassStudentsTab;
