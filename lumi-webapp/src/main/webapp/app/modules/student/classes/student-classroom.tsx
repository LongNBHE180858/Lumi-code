import React, { useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router';
import {
  classroomError,
  getStudentClassroom,
  getMyClassAssignmentSubmission,
  submitClassAssignment,
  type Classroom,
  type ClassAssignmentSubmission,
} from 'app/shared/util/classroom-api';
import '../classroom.scss';
import { useAppSelector } from 'app/config/store';
import { getStudentExams, getStudentExamResults, type ExamResult, type ExamSummary } from 'app/shared/util/class-exam-api';
import ClassroomMediaPreview from 'app/shared/components/classroom-media-preview';
// import { ClassAnnouncements } from 'app/shared/components/class-announcements';
import ClassroomLessonWorkspace from 'app/shared/components/classroom-lesson-workspace';

export const StudentClassroom: React.FC = () => {
  const navigate = useNavigate();
  const { id } = useParams();
  const [room, setRoom] = useState<Classroom | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [taskDrafts, setTaskDrafts] = useState<Record<number, string>>({});
  const [taskSubmissions, setTaskSubmissions] = useState<Record<number, ClassAssignmentSubmission>>({});
  const [loadingTaskSubmissions, setLoadingTaskSubmissions] = useState(true);
  const [submittingTask, setSubmittingTask] = useState(false);
  const [selectedTaskId, setSelectedTaskId] = useState<number | null>(null);
  const [draftNotice, setDraftNotice] = useState<string | null>(null);
  const [taskFile, setTaskFile] = useState<File | null>(null);
  const [fileInputKey, setFileInputKey] = useState(0);
  // const [resultUpdates, setResultUpdates] = useState<{ id: string; title: string; score: number; date: string }[]>([]);
  const [inProgressExams, setInProgressExams] = useState<ExamSummary[]>([]);
  const [lessonPractices, setLessonPractices] = useState<ExamSummary[]>([]);
  const [practiceResults, setPracticeResults] = useState<Record<number, ExamResult[] | null>>({});
  const [practiceError, setPracticeError] = useState<string | null>(null);
  // const [readUpdateIds, setReadUpdateIds] = useState<string[]>([]);
  const [tab, setTab] = useState<'overview' | 'lessons' | 'assignments'>('overview');
  const [now, setNow] = useState(() => Date.now());
  const accountId = useAppSelector(state => state.authentication.account.id);
  const taskKey = `classroom-task-drafts:${accountId}:${id}`;
  // const readUpdatesKey = `classroom-read-updates:${accountId}:${id}`;

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);

  useEffect(() => {
    try {
      const drafts = JSON.parse(window.localStorage.getItem(taskKey) ?? '{}');
      // const read = JSON.parse(window.localStorage.getItem(readUpdatesKey) ?? '[]');
      setTaskDrafts(drafts && typeof drafts === 'object' && !Array.isArray(drafts) ? drafts : {});
      // setReadUpdateIds(Array.isArray(read) ? read.filter((value): value is string => typeof value === 'string') : []);
    } catch {
      setTaskDrafts({});
      // setReadUpdateIds([]);
    }
  }, [taskKey]);

  useEffect(() => {
    if (!room) return;
    let active = true;
    void getStudentExams(room.id)
      .then(async exams => {
        if (active) {
          setInProgressExams(exams.filter(exam => exam.inProgressAttemptId != null && exam.status === 'AVAILABLE'));
          setLessonPractices(exams.filter(exam => exam.assessmentType === 'PRACTICE' && exam.materialId != null));
          setPracticeError(null);
        }
        const results = await Promise.allSettled(exams.map(exam => getStudentExamResults(room.id, exam.id)));
        if (!active) return;
        const nextPracticeResults: Record<number, ExamResult[] | null> = {};
        exams.forEach((exam, index) => {
          if (exam.assessmentType === 'PRACTICE' && exam.materialId != null) {
            nextPracticeResults[exam.id] = results[index].status === 'fulfilled' ? results[index].value : null;
          }
        });
        setPracticeResults(nextPracticeResults);
        /*
        setResultUpdates(
          results
            .flatMap((entry, index) =>
              entry.status === 'fulfilled'
                ? entry.value.flatMap(item =>
                    item.score === null
                      ? []
                      : [{ id: `result-${item.attemptId}`, title: exams[index].title, score: item.score, date: item.submittedAt }],
                  )
                : [],
            )
            .sort((left, right) => Date.parse(right.date) - Date.parse(left.date))
            .slice(0, 5),
        );
  */
      })
      .catch(() => {
        if (active) {
          // setResultUpdates([]);
          setInProgressExams([]);
          setLessonPractices([]);
          setPracticeError('Không tải được bài tập sau bài học. Vui lòng thử tải lại trang.');
        }
      });
    return () => {
      active = false;
    };
  }, [room?.id]);

  const saveTaskDraft = (taskId: number) => {
    window.localStorage.setItem(taskKey, JSON.stringify(taskDrafts));
    setDraftNotice(`Đã lưu bản nháp cho bài số ${taskId} trên trình duyệt này.`);
  };

  useEffect(() => {
    if (!room) return;
    let active = true;
    setLoadingTaskSubmissions(true);
    const textAssignments = room.assignments.filter(task => task.examId == null);
    void Promise.all(textAssignments.map(task => getMyClassAssignmentSubmission(room.id, task.id)))
      .then(results => {
        if (!active) return;
        const found: Record<number, ClassAssignmentSubmission> = {};
        results.forEach((result, index) => {
          if (result) found[textAssignments[index].id] = result;
        });
        setTaskSubmissions(found);
      })
      .catch(cause => active && setError(classroomError(cause)))
      .finally(() => active && setLoadingTaskSubmissions(false));
    return () => {
      active = false;
    };
  }, [room?.id]);

  const submitTask = async (taskId: number) => {
    if (!room) return;
    const content = (taskDrafts[taskId] ?? (taskSubmissions[taskId]?.status === 'RETURNED' ? taskSubmissions[taskId].content : '')).trim();
    if (!content && !taskFile) {
      setDraftNotice('Hãy nhập câu trả lời hoặc chọn tệp bài làm trước khi nộp.');
      return;
    }
    if (taskFile) {
      const name = taskFile.name.toLowerCase();
      const maxBytes = 25 * 1024 * 1024;
      if (!['.pdf', '.docx'].some(extension => name.endsWith(extension)) || taskFile.size > maxBytes) {
        setDraftNotice('Chỉ hỗ trợ tệp PDF hoặc DOCX tối đa 25 MB.');
        return;
      }
    }
    setSubmittingTask(true);
    try {
      const saved = taskFile
        ? await submitClassAssignment(room.id, taskId, content, taskFile)
        : await submitClassAssignment(room.id, taskId, content);
      setTaskSubmissions(current => ({ ...current, [taskId]: saved }));
      setTaskFile(null);
      setFileInputKey(value => value + 1);
      setDraftNotice('Đã nộp bài cho giáo viên.');
    } catch (cause) {
      setDraftNotice(classroomError(cause));
    } finally {
      setSubmittingTask(false);
    }
  };

  /*
  const markUpdateRead = (updateId: string) => {
    if (readUpdateIds.includes(updateId)) return;
    const updated = [...readUpdateIds, updateId];
    setReadUpdateIds(updated);
    window.localStorage.setItem(readUpdatesKey, JSON.stringify(updated));
  };
  */

  useEffect(() => {
    const classId = Number(id);
    if (!Number.isSafeInteger(classId) || classId <= 0) {
      setError('Mã lớp không hợp lệ.');
      return;
    }
    void getStudentClassroom(classId)
      .then(setRoom)
      .catch(cause => setError(classroomError(cause)));
  }, [id]);

  const upcoming = (room?.assignments ?? [])
    .filter(task => task.dueAt && new Date(task.dueAt).getTime() >= now)
    .sort((left, right) => new Date(left.dueAt ?? 0).getTime() - new Date(right.dueAt ?? 0).getTime())
    .slice(0, 4);
  const undatedTasks = (room?.assignments ?? []).filter(task => !task.dueAt).slice(0, 4);
  const newLessons = (room?.lessons ?? []).filter(lesson => lesson.uploadedAt && now - new Date(lesson.uploadedAt).getTime() < 604800000);
  const activeCompletedTaskIds = (room?.assignments ?? [])
    .filter(task => Boolean(taskSubmissions[task.id] && taskSubmissions[task.id].status !== 'RETURNED'))
    .map(task => task.id);
  const taskProgress = room?.assignments.length ? Math.round((activeCompletedTaskIds.length / room.assignments.length) * 100) : 0;
  const selectedTask = room?.assignments.find(task => task.id === selectedTaskId);
  const selectedSubmission = selectedTask ? taskSubmissions[selectedTask.id] : undefined;
  const canEditTask = !selectedSubmission || selectedSubmission.status === 'RETURNED';
  const upcomingAssignments = [
    ...upcoming.map(task => ({
      key: `task-${task.id}`,
      isNew: false,
      title: task.title,
      subtitle: `Hạn nộp ${new Date(task.dueAt ?? '').toLocaleString('vi-VN')}`,
      timestamp: Date.parse(task.dueAt ?? '1970-01-01'),
    })),
    ...undatedTasks.map(task => ({
      key: `task-${task.id}`,
      isNew: false,
      title: `Bài được giao: ${task.title}`,
      subtitle: 'Không có hạn nộp',
      timestamp: 0,
    })),
    /*
    ...[...newLessons]
      .sort((left, right) => Date.parse(right.uploadedAt ?? '1970-01-01') - Date.parse(left.uploadedAt ?? '1970-01-01'))
      .map(lesson => ({
        key: `lesson-${lesson.id}`,
        isNew: true,
        title: `Bài học mới: ${lesson.title}`,
        subtitle: lesson.uploadedAt ? new Date(lesson.uploadedAt).toLocaleDateString('vi-VN') : '',
        timestamp: Date.parse(lesson.uploadedAt ?? '1970-01-01'),
      })),
    */
  ]
    .sort((left, right) => right.timestamp - left.timestamp)
    .slice(0, 4);
  const recentLessons = [...(room?.lessons ?? [])]
    .sort((left, right) => Date.parse(right.uploadedAt ?? '1970-01-01') - Date.parse(left.uploadedAt ?? '1970-01-01'))
    .slice(0, 4);
  /*
  const updates = [
    ...(room?.assignments ?? []).map(task => ({
      id: `task-${task.id}`,
      title: task.title,
      detail: task.dueAt ? `Hạn nộp ${new Date(task.dueAt).toLocaleString('vi-VN')}` : 'Bài được giao trong lớp',
      date: task.dueAt ?? '',
      target: 'assignments' as const,
    })),
    ...newLessons.map(lesson => ({
      id: `lesson-${lesson.id}`,
      title: lesson.title,
      detail: 'Tài liệu bài học mới',
      date: lesson.uploadedAt ?? '',
      target: 'lessons' as const,
    })),
    ...resultUpdates.map(item => ({
      id: item.id,
      title: item.title,
      detail: `Kết quả kiểm tra: ${item.score}%`,
      date: item.date,
      target: 'exams' as const,
    })),
  ].sort((left, right) => Date.parse(right.date || '1970-01-01') - Date.parse(left.date || '1970-01-01'));
  const unreadCount = updates.filter(item => !readUpdateIds.includes(item.id)).length;
  */

  return (
    <main className="classroom-page">
      <button type="button" className="classroom-back" onClick={() => navigate('/student/classes')}>
        ← Lớp học của tôi
      </button>
      {error && (
        <p className="classroom-error" role="alert">
          {error}
        </p>
      )}
      {!room && !error && <p>Đang tải lớp học...</p>}
      {room && (
        <>
          <header className="classroom-header classroom-hero">
            <div>
              <span className="classroom-eyebrow">KHÔNG GIAN HỌC TẬP</span>
              <h1>{room.name}</h1>
              <p>{room.description || 'Chưa có mô tả.'}</p>
            </div>
            <div className="classroom-hero-progress">
              <strong>{taskProgress}%</strong>
              <span>Bài được giao đã nộp</span>
            </div>
          </header>
          <nav className="classroom-tabs classroom-main-tabs" aria-label="Các mục trong lớp">
            <button type="button" className={tab === 'overview' ? 'active' : ''} onClick={() => setTab('overview')}>
              Tổng quan
            </button>
            <button type="button" className={tab === 'lessons' ? 'active' : ''} onClick={() => setTab('lessons')}>
              Bài học <span>{room.lessons.length}</span>
            </button>
            <button type="button" className={tab === 'assignments' ? 'active' : ''} onClick={() => setTab('assignments')}>
              Bài được giao <span>{room.assignments.length}</span>
            </button>
            {/*
            <button type="button" className={tab === 'updates' ? 'active' : ''} onClick={() => setTab('updates')}>
              Cập nhật lớp
            </button>
            */}
            <button type="button" onClick={() => navigate(`/student/classes/${room.id}/exams`)}>
              Kiểm tra & ôn tập ↗
            </button>
          </nav>
          {tab === 'overview' && (
            <>
              <div className="classroom-metric-grid">
                <div className="classroom-metric-card">
                  <span>Bài học</span>
                  <strong>{room.lessons.length}</strong>
                  <small>Tài liệu trong lớp</small>
                </div>
                <div className="classroom-metric-card">
                  <span>Bài được giao</span>
                  <strong>{room.assignments.length}</strong>
                  <small>
                    {activeCompletedTaskIds.length} đã nộp · {upcoming.length} sắp đến hạn
                  </small>
                </div>
                <div className="classroom-metric-card">
                  <span>Tài liệu mới</span>
                  <strong>{newLessons.length}</strong>
                  <small>Được thêm trong 7 ngày qua</small>
                </div>
              </div>
              {room.instructorRemark && (
                <section className="classroom-student-remark-banner" aria-label="Nhận xét từ giáo viên">
                  <div className="classroom-student-remark-head">
                    <strong>💬 Nhận xét từ giáo viên</strong>
                    {room.remarkUpdatedAt && <small>Cập nhật lúc {new Date(room.remarkUpdatedAt).toLocaleString('vi-VN')}</small>}
                  </div>
                  <p>{room.instructorRemark}</p>
                </section>
              )}
              {inProgressExams.length > 0 && (
                <section className="classroom-panel" aria-label="Bài kiểm tra đang làm">
                  <div className="classroom-section-heading">
                    <div>
                      <h2>Tiếp tục bài đang làm</h2>
                      <p>Lượt làm đang mở của bạn.</p>
                    </div>
                  </div>
                  {inProgressExams.map(exam => (
                    <div className="classroom-row" key={exam.id}>
                      <div>
                        <strong>{exam.title}</strong>
                        <small>
                          {exam.assessmentType === 'PRACTICE' ? 'Luyện tập' : 'Kiểm tra'} · {exam.questionCount} câu hỏi
                        </small>
                      </div>
                      <button type="button" onClick={() => navigate(`/student/classes/${room.id}/exams/${exam.id}/take`)}>
                        {exam.assessmentType === 'PRACTICE' ? 'Tiếp tục luyện tập' : 'Tiếp tục kiểm tra'}
                      </button>
                    </div>
                  ))}
                </section>
              )}
              <div className="classroom-overview-grid">
                <section className="classroom-panel">
                  <div className="classroom-section-heading">
                    <div>
                      <h2>Học tiếp từ đây</h2>
                      <p>Bài học được sắp theo thứ tự của giáo viên.</p>
                    </div>
                  </div>
                  {room.lessons.length === 0 && <p>Giáo viên chưa thêm bài học.</p>}
                  {recentLessons.map(lesson => (
                    <div className="classroom-row" key={lesson.id}>
                      <div>
                        <strong>{lesson.title}</strong>
                        <small>{lesson.fileType}</small>
                      </div>
                      <button type="button" onClick={() => setTab('lessons')}>
                        Xem bài
                      </button>
                    </div>
                  ))}
                  <button type="button" className="classroom-text-button" onClick={() => setTab('lessons')}>
                    Xem tất cả bài học →
                  </button>
                </section>
                <section className="classroom-panel">
                  <div className="classroom-section-heading">
                    <h2>Hạn nộp bài</h2>
                  </div>
                  {upcomingAssignments.length === 0 && <p>Chưa có bài được giao.</p>}
                  {upcomingAssignments.map(item => (
                    <div className="classroom-update-item" key={item.key}>
                      <span className={`classroom-update-dot${item.isNew ? ' is-new' : ''}`} />
                      <div>
                        <strong>{item.title}</strong>
                        <small>{item.subtitle}</small>
                      </div>
                    </div>
                  ))}
                </section>
              </div>
              <section className="classroom-panel">
                <div className="classroom-section-heading">
                  <div>
                    <h2>Mọi nội dung trong lớp</h2>
                    <p>Truy cập nhanh bài học, bài được giao và bài kiểm tra.</p>
                  </div>
                </div>
                <div className="classroom-shortcuts">
                  <button type="button" onClick={() => setTab('lessons')}>
                    <span>01</span>
                    <strong>Bài học & tài liệu</strong>
                    <small>{room.lessons.length} nội dung</small>
                  </button>
                  <button type="button" onClick={() => setTab('assignments')}>
                    <span>02</span>
                    <strong>Bài được giao</strong>
                    <small>{room.assignments.length} bài</small>
                  </button>
                  <button type="button" onClick={() => navigate(`/student/classes/${room.id}/exams`)}>
                    <span>03</span>
                    <strong>Kiểm tra & ôn tập</strong>
                    <small>Xem đề và kết quả</small>
                  </button>
                </div>
              </section>
            </>
          )}
          {tab === 'assignments' && (
            <section className="classroom-panel">
              <div className="classroom-section-heading">
                <div>
                  <h2>Bài được giao</h2>
                  <p>Xem yêu cầu, soạn câu trả lời, đính kèm tệp và xem lại bài đã nộp cho giáo viên.</p>
                </div>
                <span className="classroom-count-badge">{room.assignments.length} bài</span>
              </div>
              {room.assignments.length === 0 && <p className="classroom-empty-hint">Giáo viên chưa giao bài tập nào cho lớp.</p>}
              <div className="classroom-assignment-list">
                {room.assignments.map(task => {
                  const isExamTask = task.examId != null;
                  const submission = taskSubmissions[task.id];
                  const dueTime = task.dueAt ? Date.parse(task.dueAt) : NaN;
                  const pending = isExamTask ? task.examStatus !== 'COMPLETED' : !submission || submission.status === 'RETURNED';
                  const overdue = pending && Number.isFinite(dueTime) && dueTime <= now;
                  const dueSoon = pending && Number.isFinite(dueTime) && dueTime > now && dueTime - now <= 24 * 60 * 60 * 1000;
                  const isActive = !isExamTask && selectedTaskId === task.id;
                  const statusTone = isExamTask
                    ? task.examStatus === 'COMPLETED'
                      ? 'is-graded'
                      : task.examStatus === 'IN_PROGRESS'
                        ? 'is-draft'
                        : 'is-pending'
                    : submission
                      ? submission.status === 'GRADED'
                        ? 'is-graded'
                        : 'is-submitted'
                      : taskDrafts[task.id]
                        ? 'is-draft'
                        : 'is-pending';
                  const statusText = isExamTask
                    ? task.examStatus === 'COMPLETED'
                      ? `Đã hoàn thành: ${task.examScore ?? 0}%`
                      : task.examStatus === 'IN_PROGRESS'
                        ? 'Đang làm dở'
                        : 'Chưa làm'
                    : submission
                      ? submission.status === 'RETURNED'
                        ? 'Cần nộp lại'
                        : submission.status === 'GRADED'
                          ? `Đã chấm: ${submission.score}/100 điểm`
                          : 'Đã nộp, chờ chấm'
                      : taskDrafts[task.id]
                        ? 'Có bản nháp trên thiết bị'
                        : 'Chưa bắt đầu';
                  return (
                    <div
                      className={`classroom-row classroom-assignment-card${overdue ? ' is-overdue' : dueSoon ? ' is-due-soon' : ''}${isActive ? ' is-active' : ''}`}
                      key={task.id}
                    >
                      <div className="classroom-assignment-card-main">
                        <div className="classroom-assignment-card-title">
                          <strong>{task.title}</strong>
                          {task.assignedByParent && <span className="classroom-status-pill is-submitted">Phụ huynh giao</span>}
                          <span className={`classroom-status-pill ${statusTone}`}>{statusText}</span>
                        </div>
                        <small className="classroom-assignment-desc">{task.instructions || 'Không có hướng dẫn thêm.'}</small>
                        <div className="classroom-assignment-chips">
                          {task.fileName && <span className="classroom-file-chip">📎 Đề bài: {task.fileName}</span>}
                          {!isExamTask && submission?.attachments && submission.attachments.length > 0 && (
                            <span className="classroom-file-chip is-submitted">📄 Đã nộp {submission.attachments.length} tệp</span>
                          )}
                        </div>
                      </div>
                      <div className="classroom-member-actions classroom-assignment-card-actions">
                        <span className={`classroom-due-label${overdue ? ' is-overdue' : dueSoon ? ' is-due-soon' : ''}`}>
                          {task.dueAt
                            ? `${overdue ? 'Quá hạn' : dueSoon ? 'Sắp hết hạn' : 'Hạn'}: ${new Date(task.dueAt).toLocaleString('vi-VN')}`
                            : 'Không có hạn'}
                        </span>
                        {isExamTask ? (
                          task.examStatus === 'COMPLETED' && task.latestAttemptId != null ? (
                            <button
                              type="button"
                              className="classroom-secondary-action"
                              onClick={() =>
                                navigate(`/student/classes/${room.id}/exams/${task.examId}/attempts/${task.latestAttemptId}/result`)
                              }
                            >
                              Xem kết quả
                            </button>
                          ) : (
                            <button
                              type="button"
                              className="btn-pill-primary"
                              disabled={overdue}
                              onClick={() => navigate(`/student/classes/${room.id}/exams/${task.examId}/take`)}
                            >
                              {task.examStatus === 'IN_PROGRESS' ? 'Tiếp tục làm' : 'Làm bài'}
                            </button>
                          )
                        ) : (
                          <button
                            type="button"
                            className="classroom-secondary-action"
                            onClick={() => {
                              setSelectedTaskId(task.id);
                              setDraftNotice(null);
                              setTaskFile(null);
                              setFileInputKey(value => value + 1);
                            }}
                          >
                            Soạn bài
                          </button>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
              {selectedTask && (
                <div className="classroom-task-workspace">
                  <div className="classroom-section-heading classroom-task-header">
                    <div>
                      <div className="classroom-assignment-card-title">
                        <h3>{selectedTask.title}</h3>
                        {taskSubmissions[selectedTask.id] && (
                          <span
                            className={`classroom-status-pill ${
                              taskSubmissions[selectedTask.id].status === 'GRADED' ? 'is-graded' : 'is-submitted'
                            }`}
                          >
                            {selectedSubmission?.status === 'RETURNED'
                              ? 'Cần nộp lại'
                              : taskSubmissions[selectedTask.id].status === 'GRADED'
                                ? `Đã chấm · ${taskSubmissions[selectedTask.id].score}/100`
                                : 'Đã nộp, chờ chấm'}
                          </span>
                        )}
                      </div>
                      <p className="classroom-task-instructions">{selectedTask.instructions || 'Giáo viên chưa thêm hướng dẫn.'}</p>
                    </div>
                    <button type="button" className="classroom-outline-button" onClick={() => setSelectedTaskId(null)}>
                      Đóng
                    </button>
                  </div>

                  {(selectedTask.fileName || selectedTask.fileType) && (
                    <div className="classroom-task-attachment-box">
                      <div className="classroom-task-attachment-meta">
                        <span className="classroom-task-attachment-icon">📄</span>
                        <div>
                          <strong>Tài liệu đề bài</strong>
                          {selectedTask.fileName && <p>Tệp đính kèm: {selectedTask.fileName}</p>}
                        </div>
                      </div>
                      {selectedTask.fileType && (
                        <ClassroomMediaPreview
                          classId={room.id}
                          itemId={selectedTask.id}
                          kind="assignment"
                          fileType={selectedTask.fileType}
                          title={selectedTask.fileName || selectedTask.title}
                        />
                      )}
                    </div>
                  )}

                  {taskSubmissions[selectedTask.id] && (
                    <div
                      className={`classroom-submission-result-card${
                        taskSubmissions[selectedTask.id].status === 'GRADED' ? ' is-graded' : ''
                      }`}
                    >
                      <div className="classroom-submission-result-head">
                        <strong>Bài đã nộp của bạn</strong>
                        {taskSubmissions[selectedTask.id].submittedAt && (
                          <small>Nộp lúc {new Date(taskSubmissions[selectedTask.id].submittedAt).toLocaleString('vi-VN')}</small>
                        )}
                      </div>
                      <p className="classroom-notice">
                        {taskSubmissions[selectedTask.id].status === 'RETURNED'
                          ? 'Giáo viên yêu cầu nộp lại: ' + (selectedSubmission?.feedback ?? '')
                          : taskSubmissions[selectedTask.id].status === 'GRADED'
                            ? `Điểm: ${taskSubmissions[selectedTask.id].score}/100. Nhận xét: ${taskSubmissions[selectedTask.id].feedback || 'Không có'}`
                            : 'Bài đã nộp, đang chờ giáo viên chấm.'}
                      </p>
                      {taskSubmissions[selectedTask.id].attachments && taskSubmissions[selectedTask.id].attachments!.length > 0 && (
                        <div className="classroom-submission-files">
                          {taskSubmissions[selectedTask.id].attachments!.map(file => (
                            <div className="classroom-task-attachment-box is-submitted" key={file.fileName}>
                              <div className="classroom-task-attachment-meta">
                                <span className="classroom-task-attachment-icon">📎</span>
                                <div>
                                  <small>Tệp đã nộp: {file.fileName}</small>
                                  {file.sizeBytes > 0 && (
                                    <span className="classroom-file-size">{(file.sizeBytes / 1024).toFixed(1)} KB</span>
                                  )}
                                </div>
                              </div>
                              <ClassroomMediaPreview
                                classId={room.id}
                                assignmentId={selectedTask.id}
                                itemId={taskSubmissions[selectedTask.id].id}
                                kind="submission"
                                fileType={file.fileType}
                                title={file.fileName}
                              />
                            </div>
                          ))}
                        </div>
                      )}
                    </div>
                  )}

                  <div className="classroom-task-editor">
                    <label htmlFor="classroom-task-answer">Câu trả lời hoặc ghi chú của bạn</label>
                    <textarea
                      id="classroom-task-answer"
                      value={
                        canEditTask
                          ? (taskDrafts[selectedTask.id] ?? selectedSubmission?.content ?? '')
                          : (selectedSubmission?.content ?? '')
                      }
                      disabled={!canEditTask}
                      onChange={event => {
                        setTaskDrafts(current => ({ ...current, [selectedTask.id]: event.target.value }));
                        setDraftNotice(null);
                      }}
                      placeholder="Viết câu trả lời của bạn ở đây..."
                    />
                    <div className="classroom-task-upload-box">
                      <label htmlFor="classroom-task-file">Tệp bài làm (tùy chọn)</label>
                      <input
                        key={`${selectedTask.id}-${fileInputKey}`}
                        id="classroom-task-file"
                        type="file"
                        accept=".pdf,.docx"
                        disabled={!canEditTask || submittingTask}
                        onChange={event => {
                          setTaskFile(event.target.files?.[0] ?? null);
                          setDraftNotice(null);
                        }}
                      />
                      <small>PDF hoặc DOCX tối đa 25 MB. Tệp chỉ được tải lên khi bạn nộp bài.</small>
                      {taskFile && (
                        <div className="classroom-selected-file-row">
                          <span>📎 {taskFile.name}</span>
                          <button
                            type="button"
                            className="classroom-outline-button"
                            onClick={() => {
                              setTaskFile(null);
                              setFileInputKey(value => value + 1);
                            }}
                          >
                            Bỏ tệp đã chọn: {taskFile.name}
                          </button>
                        </div>
                      )}
                    </div>
                    <div className="classroom-member-actions classroom-task-submit-bar">
                      <button type="button" disabled={!canEditTask} onClick={() => saveTaskDraft(selectedTask.id)}>
                        Lưu bản nháp
                      </button>
                      <button
                        type="button"
                        className="classroom-secondary-action"
                        disabled={loadingTaskSubmissions || submittingTask || !canEditTask}
                        onClick={() => void submitTask(selectedTask.id)}
                      >
                        {submittingTask
                          ? 'Đang nộp...'
                          : selectedSubmission?.status === 'RETURNED'
                            ? 'Nộp lại cho giáo viên'
                            : 'Nộp cho giáo viên'}
                      </button>
                    </div>
                  </div>

                  {draftNotice && (
                    <p className="classroom-notice" role="status">
                      {draftNotice}
                    </p>
                  )}
                  <p className="classroom-soft-note">Bản nháp chỉ lưu trên trình duyệt này. Bài đã nộp và điểm được lưu trên máy chủ.</p>
                </div>
              )}
              {!selectedTask && room.assignments.length > 0 && (
                <p className="classroom-soft-note">
                  Chọn &ldquo;Soạn bài&rdquo; ở bất kỳ bài tập nào để xem đề, nộp tệp và theo dõi kết quả chấm.
                </p>
              )}
            </section>
          )}
          {/*
          {tab === 'updates' && <ClassAnnouncements classId={room.id} />}
          {tab === 'updates' && (
            <section className="classroom-panel">
              <div className="classroom-section-heading">
                <div>
                  <h2>Thông báo của lớp</h2>
                  <p>Bài được giao, tài liệu mới và kết quả kiểm tra tổng hợp từ dữ liệu hiện có.</p>
                </div>
                <span className="classroom-count-badge">{unreadCount} chưa đọc</span>
              </div>
              {updates.length === 0 && <p>Chưa có cập nhật trong lớp.</p>}
              {updates.map(item => (
                <button
                  type="button"
                  className={`classroom-notification${readUpdateIds.includes(item.id) ? ' is-read' : ''}`}
                  key={item.id}
                  onClick={() => {
                    markUpdateRead(item.id);
                    if (item.target === 'exams') navigate(`/student/classes/${room.id}/exams`);
                    else setTab(item.target);
                  }}
                >
                  <span className="classroom-update-dot" />
                  <span>
                    <strong>{item.title}</strong>
                    <small>
                      {item.detail}
                      {item.date ? ` · ${new Date(item.date).toLocaleDateString('vi-VN')}` : ''}
                    </small>
                  </span>
                  <span className="classroom-notification-arrow">→</span>
                </button>
              ))}
              <p className="classroom-soft-note">Thông báo được tổng hợp khi mở lớp; trạng thái đã đọc chỉ lưu trên trình duyệt này.</p>
            </section>
          )}
          */}
          {tab === 'lessons' && (
            <section className="classroom-panel">
              <div className="classroom-section-heading">
                <div>
                  <h2>Bài học & tài liệu</h2>
                </div>
                <span className="classroom-count-badge">{room.lessons.length} bài học</span>
              </div>
              <ClassroomLessonWorkspace
                classId={room.id}
                lessons={room.lessons}
                lessonPractices={lessonPractices}
                practiceError={practiceError}
                mode="student"
                practiceResults={practiceResults}
                onStartPractice={examId => navigate(`/student/classes/${room.id}/exams/${examId}/take`)}
                onViewPracticeResult={(examId, attemptId) =>
                  navigate(`/student/classes/${room.id}/exams/${examId}/attempts/${attemptId}/result`)
                }
              />
            </section>
          )}
        </>
      )}
    </main>
  );
};

export default StudentClassroom;
