import { getLessonCounts, type LessonCount } from 'app/shared/util/class-activity-api';
import React, { useEffect, useState } from 'react';
import { classroomError, getClassLearningProgress, type ClassLearningProgress } from 'app/shared/util/classroom-api';
import { getClassProgress, saveStudentProgressRemark, type ClassProgress as ProgressData } from 'app/shared/util/class-exam-api';
import InstructorPagination from './instructor-pagination';

const STUDENTS_PER_PAGE = 8;
const QUICK_REMARKS = [
  'Em nắm bài tốt và hoàn thành đầy đủ, tiếp tục phát huy!',
  'Em hãy dành thêm thời gian ôn những chủ đề cần củng cố.',
  'Hãy chú ý hoàn thành bài tập được giao đúng hạn để nâng cao điểm số.',
];

type StudentProgress = ProgressData['students'][number];

const WeakTopics: React.FC<{ topics: StudentProgress['weakTopics']; hasCompletedExam: boolean }> = ({ topics, hasCompletedExam }) => (
  <div className="classroom-mistake-review">
    <h3>Chủ đề cần ôn</h3>
    <p className="classroom-soft-note">Chủ đề có tỷ lệ đúng dưới 60% trong lượt nộp gần nhất của mỗi bài.</p>
    {topics.length > 0 ? (
      <ul>
        {topics.map(topic => (
          <li key={topic.topic}>
            <strong>{topic.topic}</strong> · Đúng {topic.correctCount}/{topic.totalCount} câu
          </li>
        ))}
      </ul>
    ) : (
      <p className="classroom-soft-note">
        {hasCompletedExam ? 'Chưa ghi nhận chủ đề cần ôn trong các câu đã phân loại.' : 'Học sinh chưa nộp bài.'}
      </p>
    )}
  </div>
);

export const ClassProgress: React.FC<{ classId: number }> = ({ classId }) => {
  const [lessonCounts, setLessonCounts] = useState<LessonCount[]>([]);
  const [lessonError, setLessonError] = useState<string | null>(null);
  useEffect(() => {
    let active = true;
    setLessonCounts([]);
    setLessonError(null);
    void getLessonCounts(classId)
      .then(data => {
        if (active) setLessonCounts(data);
      })
      .catch(cause => {
        if (active) setLessonError(classroomError(cause));
      });
    return () => {
      active = false;
    };
  }, [classId]);

  const [progress, setProgress] = useState<ProgressData | null>(null);
  const [learning, setLearning] = useState<ClassLearningProgress | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notes, setNotes] = useState<Record<number, string>>({});
  const [savingStudentId, setSavingStudentId] = useState<number | null>(null);
  const [savedStudentId, setSavedStudentId] = useState<number | null>(null);
  const [remarkFilter, setRemarkFilter] = useState<'ALL' | 'REMARKED' | 'UNREMARKED'>('ALL');
  const [search, setSearch] = useState('');
  const [onlyNeedsSupport, setOnlyNeedsSupport] = useState(false);
  const [studentPage, setStudentPage] = useState(1);

  useEffect(() => {
    let active = true;
    void getClassProgress(classId)
      .then(data => {
        if (!active) return;
        setProgress(data);
        setNotes(current => {
          const next = { ...current };
          data.students.forEach(student => {
            next[student.studentId] = student.instructorRemark ?? '';
          });
          return next;
        });
      })
      .catch(cause => active && setError(classroomError(cause)));
    void getClassLearningProgress(classId)
      .then(data => active && setLearning(data))
      .catch(cause => active && setError(classroomError(cause)));
    return () => {
      active = false;
    };
  }, [classId]);

  const completionFor = (student: StudentProgress): number => {
    const extra = learning?.students.find(item => item.studentId === student.studentId);
    const lessons = lessonCounts.find(item => item.studentId === student.studentId);
    const total = student.totalExams + (extra?.totalAssignments ?? 0) + (lessons?.totalLessons ?? 0);
    const done = student.completedExams + (extra?.submittedAssignments ?? 0) + (lessons?.completedLessons ?? 0);
    return total ? done / total : 0;
  };

  const completionRate = progress?.students.length
    ? Math.round((progress.students.reduce((sum, student) => sum + completionFor(student), 0) / progress.students.length) * 100)
    : 0;

  const supportReasons = (student: StudentProgress): string[] => {
    const extra = learning?.students.find(item => item.studentId === student.studentId);
    const assigned = student.totalExams + (extra?.totalAssignments ?? 0);
    const reasons: string[] = [];
    if (student.completedExams > 0 && student.averageScore < 60) reasons.push('Điểm kiểm tra trung bình dưới 60%');
    if (assigned > 0 && completionFor(student) < 0.5) reasons.push('Hoàn thành dưới 50% bài được giao');
    if (student.weakTopics.length > 0) reasons.push('Có chủ đề cần ôn');
    return reasons;
  };

  const handleSaveRemark = async (studentId: number) => {
    setSavingStudentId(studentId);
    setSavedStudentId(null);
    setError(null);
    try {
      const saved = await saveStudentProgressRemark(classId, studentId, notes[studentId] ?? '');
      setProgress(current =>
        current
          ? {
              ...current,
              students: current.students.map(student =>
                student.studentId === studentId
                  ? { ...student, instructorRemark: saved.remark, remarkUpdatedAt: saved.updatedAt }
                  : student,
              ),
            }
          : current,
      );
      setNotes(current => ({ ...current, [studentId]: saved.remark ?? '' }));
      setSavedStudentId(studentId);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSavingStudentId(null);
    }
  };

  const allStudents = progress?.students ?? [];
  const needsSupport = allStudents.filter(student => supportReasons(student).length > 0);
  const remarkedCount = allStudents.filter(student => Boolean(student.instructorRemark?.trim())).length;

  const visibleStudents = allStudents.filter(student => {
    const matchesSearch = student.name.toLocaleLowerCase('vi-VN').includes(search.trim().toLocaleLowerCase('vi-VN'));
    const matchesSupport = !onlyNeedsSupport || needsSupport.some(item => item.studentId === student.studentId);
    const hasRemark = Boolean(student.instructorRemark?.trim());
    const matchesRemark = remarkFilter === 'ALL' || (remarkFilter === 'REMARKED' ? hasRemark : !hasRemark);
    return matchesSearch && matchesSupport && matchesRemark;
  });

  const studentPages = Math.max(1, Math.ceil(visibleStudents.length / STUDENTS_PER_PAGE));
  const currentStudentPage = Math.min(studentPage, studentPages);
  const firstStudentIndex = (currentStudentPage - 1) * STUDENTS_PER_PAGE;
  const pagedStudents = visibleStudents.slice(firstStudentIndex, firstStudentIndex + STUDENTS_PER_PAGE);

  const scoreTone = (score: number, completed: number): string => {
    if (completed === 0) return 'is-pending';
    if (score >= 80) return 'is-graded';
    if (score >= 60) return 'is-draft';
    return 'is-overdue';
  };

  return (
    <section className="classroom-panel">
      <div className="classroom-section-heading">
        <div>
          <h2>Tiến độ học tập &amp; Nhận xét học sinh</h2>
          <p>Theo dõi kết quả làm bài, phát hiện học sinh cần hỗ trợ và gửi nhận xét trực tiếp tới học sinh.</p>
        </div>
        {learning && (
          <span className="classroom-count-badge">
            Bài tập đã nộp: {learning.students.reduce((sum, student) => sum + student.submittedAssignments, 0)}/
            {learning.students.reduce((sum, student) => sum + student.totalAssignments, 0)}
          </span>
        )}
      </div>

      {lessonError && <p role="alert">Không tải được tiến độ PDF/video: {lessonError}</p>}
      {error && (
        <p className="classroom-error" role="alert">
          {error}
        </p>
      )}
      {!progress && !error && <p>Đang tải tiến độ...</p>}

      {progress && (
        <>
          <div className="classroom-metric-grid">
            <div className="classroom-metric-card">
              <span>Điểm trung bình</span>
              <strong>{progress.classAverageScore}%</strong>
              <small>Các bài kiểm tra đã nộp</small>
            </div>
            <div className="classroom-metric-card">
              <span>Tỷ lệ hoàn thành</span>
              <strong>{completionRate}%</strong>
              <small>{lessonError ? 'Bài tập và bài kiểm tra' : 'Bài học, bài tập và bài kiểm tra'}</small>
            </div>
            <div className="classroom-metric-card">
              <span>Cần hỗ trợ</span>
              <strong style={{ color: needsSupport.length > 0 ? '#dc2626' : undefined }}>{needsSupport.length}</strong>
              <small>Điểm &lt; 60%, hoàn thành &lt; 50% hoặc có chủ đề cần ôn</small>
            </div>
            <div className="classroom-metric-card">
              <span>Đã gửi nhận xét</span>
              <strong>
                {remarkedCount}/{allStudents.length}
              </strong>
              <small>Học sinh thấy trực tiếp trong lớp</small>
            </div>
          </div>

          <div className="classroom-progress-toolbar">
            <div className="classroom-progress-filters">
              <label htmlFor="progress-search">Tìm học sinh</label>
              <input
                id="progress-search"
                value={search}
                onChange={event => {
                  setSearch(event.target.value);
                  setStudentPage(1);
                }}
                placeholder="Nhập tên học sinh..."
              />
              <label className="classroom-filter-check">
                <input
                  type="checkbox"
                  checked={onlyNeedsSupport}
                  onChange={event => {
                    setOnlyNeedsSupport(event.target.checked);
                    setStudentPage(1);
                  }}
                />{' '}
                Chỉ xem học sinh cần hỗ trợ
              </label>
            </div>
            <div className="classroom-member-actions">
              <button
                type="button"
                className={remarkFilter === 'ALL' ? 'btn-pill-primary' : 'classroom-outline-button'}
                onClick={() => {
                  setRemarkFilter('ALL');
                  setStudentPage(1);
                }}
              >
                Tất cả ({allStudents.length})
              </button>
              <button
                type="button"
                className={remarkFilter === 'UNREMARKED' ? 'btn-pill-primary' : 'classroom-outline-button'}
                onClick={() => {
                  setRemarkFilter('UNREMARKED');
                  setStudentPage(1);
                }}
              >
                Chưa nhận xét ({allStudents.length - remarkedCount})
              </button>
              <button
                type="button"
                className={remarkFilter === 'REMARKED' ? 'btn-pill-primary' : 'classroom-outline-button'}
                onClick={() => {
                  setRemarkFilter('REMARKED');
                  setStudentPage(1);
                }}
              >
                Đã nhận xét ({remarkedCount})
              </button>
            </div>
          </div>

          {allStudents.length === 0 && <p className="classroom-soft-note">Chưa có học sinh trong lớp.</p>}
          {allStudents.length > 0 && visibleStudents.length === 0 && (
            <p className="classroom-soft-note">Không tìm thấy học sinh phù hợp với bộ lọc.</p>
          )}
          {visibleStudents.length > 0 && (
            <p className="classroom-progress-count">
              Hiển thị {firstStudentIndex + 1}–{Math.min(firstStudentIndex + STUDENTS_PER_PAGE, visibleStudents.length)} /{' '}
              {visibleStudents.length} học sinh
            </p>
          )}

          <div className="classroom-progress-cards">
            {pagedStudents.map(student => {
              const extra = learning?.students.find(item => item.studentId === student.studentId);
              const completionPct = Math.round(completionFor(student) * 100);
              const reasons = supportReasons(student);
              const hasRemark = Boolean(student.instructorRemark?.trim());
              const initials = student.name.trim().slice(0, 1).toUpperCase() || 'H';

              return (
                <div className={`classroom-progress-student${reasons.length > 0 ? ' needs-support' : ''}`} key={student.studentId}>
                  <div className="classroom-progress-student-header">
                    <div className="classroom-progress-student-identity">
                      <span className="classroom-student-avatar" aria-hidden="true">
                        {initials}
                      </span>
                      <div>
                        <div className="classroom-assignment-card-title">
                          <strong>{student.name}</strong>
                          <span className={`classroom-status-pill ${hasRemark ? 'is-graded' : 'is-pending'}`}>
                            {hasRemark ? '✓ Đã gửi nhận xét' : 'Chưa nhận xét'}
                          </span>
                          {reasons.length > 0 && <span className="classroom-status-pill is-overdue">⚠ Cần hỗ trợ</span>}
                        </div>
                        <div className="classroom-progress-student-stats">
                          <span>
                            Kiểm tra:{' '}
                            <b>
                              {student.completedExams}/{student.totalExams}
                            </b>{' '}
                            bài
                          </span>
                          {extra && (
                            <span>
                              Bài tập:{' '}
                              <b>
                                {extra.submittedAssignments}/{extra.totalAssignments}
                              </b>{' '}
                              bài
                            </span>
                          )}
                          <span>
                            Tiến độ: <b>{completionPct}%</b>
                          </span>
                        </div>
                        <div className="classroom-progress-track">
                          <span style={{ width: `${completionPct}%` }} />
                        </div>
                      </div>
                    </div>
                    <div className="classroom-progress-score-box">
                      <span className={`classroom-status-pill ${scoreTone(student.averageScore, student.completedExams)}`}>
                        {student.averageScore}%
                      </span>
                      <small>{student.weakTopics.length} chủ đề cần ôn</small>
                    </div>
                  </div>

                  {hasRemark && (
                    <details className="classroom-progress-remark-preview">
                      <summary className="classroom-review-section-label">💬 Nhận xét đã gửi</summary>
                      <p>{student.instructorRemark}</p>
                      {student.remarkUpdatedAt && <small>Cập nhật lúc {new Date(student.remarkUpdatedAt).toLocaleString('vi-VN')}</small>}
                    </details>
                  )}

                  <details className="classroom-progress-details">
                    <summary>Xem chủ đề cần ôn và ghi nhận xét</summary>
                    <WeakTopics topics={student.weakTopics} hasCompletedExam={student.completedExams > 0} />
                    <div className="classroom-note-editor">
                      <label htmlFor={`progress-note-${student.studentId}`}>Nhận xét về kết quả học tập</label>
                      <div className="classroom-quick-remarks">
                        {QUICK_REMARKS.map(template => (
                          <button
                            key={template}
                            type="button"
                            className="classroom-quick-remark-chip"
                            onClick={() => {
                              setNotes(current => ({ ...current, [student.studentId]: template }));
                              setSavedStudentId(null);
                            }}
                          >
                            + {template}
                          </button>
                        ))}
                      </div>
                      <textarea
                        id={`progress-note-${student.studentId}`}
                        maxLength={2000}
                        value={notes[student.studentId] ?? ''}
                        onChange={event => {
                          setNotes(current => ({ ...current, [student.studentId]: event.target.value }));
                          setSavedStudentId(null);
                        }}
                        placeholder="Ví dụ: Em làm bài rất tốt, cần ôn lại các câu về phương trình bậc hai..."
                      />
                      <div className="classroom-member-actions">
                        <small>Nhận xét sẽ được lưu trên hệ thống và gửi thông báo trực tiếp cho học sinh.</small>
                        <button
                          type="button"
                          className="btn-pill-primary"
                          disabled={savingStudentId === student.studentId}
                          onClick={() => void handleSaveRemark(student.studentId)}
                        >
                          {savingStudentId === student.studentId ? 'Đang lưu...' : 'Lưu nhận xét'}
                        </button>
                      </div>
                      {savedStudentId === student.studentId && (
                        <p className="classroom-notice" role="status">
                          Đã lưu và gửi nhận xét tới học sinh.
                        </p>
                      )}
                    </div>
                  </details>
                </div>
              );
            })}
          </div>

          <InstructorPagination
            page={currentStudentPage - 1}
            totalPages={studentPages}
            totalItems={visibleStudents.length}
            itemLabel="học sinh"
            label="Trang học sinh"
            onPageChange={next => setStudentPage(next + 1)}
          />
        </>
      )}
    </section>
  );
};

export default ClassProgress;
