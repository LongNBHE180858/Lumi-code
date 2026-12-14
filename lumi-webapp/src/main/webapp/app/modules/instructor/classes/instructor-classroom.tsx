// import { ClassAnnouncements } from 'app/shared/components/class-announcements';
import React, { useCallback, useEffect, useState } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router';
import {
  classroomError,
  deleteClassMaterial,
  getInstructorClassMembers,
  getInstructorClassroom,
  reorderClassMaterials,
  updateClassMaterial,
  uploadClassMaterial,
  type Classroom,
  type ClassroomMaterial,
  type ClassroomMemberPage,
} from 'app/shared/util/classroom-api';
import 'app/modules/student/classroom.scss';
import ClassExams from './components/class-exams';
import ClassProgress from './components/class-progress';
import ClassStudentsTab from './components/class-students-tab';
import { InstructorAssignmentList } from './instructor-assignments';
import QuestionBankView from './components/question-bank';
import ClassroomLessonWorkspace from 'app/shared/components/classroom-lesson-workspace';
import { getInstructorExams, type ExamSummary } from 'app/shared/util/class-exam-api';

type Tab = 'overview' | 'students' | 'lessons' | 'assignments' | 'exams' | 'banks' | 'progress';

export const InstructorClassroom: React.FC = () => {
  const { id } = useParams();
  const classId = Number(id);
  const navigate = useNavigate();
  const [room, setRoom] = useState<Classroom | null>(null);
  const [members, setMembers] = useState<ClassroomMemberPage | null>(null);
  const [memberPage, setMemberPage] = useState(0);
  const [params, setParams] = useSearchParams();
  const requestedTab = params.get('tab');
  const tab: Tab =
    requestedTab === 'students' ||
    requestedTab === 'lessons' ||
    requestedTab === 'assignments' ||
    requestedTab === 'exams' ||
    requestedTab === 'banks' ||
    requestedTab === 'progress'
      ? requestedTab
      : 'overview';
  const setTab = (next: Tab) => setParams(next === 'overview' ? {} : { tab: next });
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [lessonTitle, setLessonTitle] = useState('');
  const [lessonDescription, setLessonDescription] = useState('');
  const [lessonPdfFile, setLessonPdfFile] = useState<File | null>(null);
  const [lessonVideoFile, setLessonVideoFile] = useState<File | null>(null);
  const [lessonFileInputKey, setLessonFileInputKey] = useState(0);
  const [showCreateLessonModal, setShowCreateLessonModal] = useState(false);
  const [editingLesson, setEditingLesson] = useState<ClassroomMaterial | null>(null);
  const [editLessonTitle, setEditLessonTitle] = useState('');
  const [editLessonDescription, setEditLessonDescription] = useState('');
  const [editLessonPdfFile, setEditLessonPdfFile] = useState<File | null>(null);
  const [editLessonVideoFile, setEditLessonVideoFile] = useState<File | null>(null);
  const [removeEditPdf, setRemoveEditPdf] = useState(false);
  const [removeEditVideo, setRemoveEditVideo] = useState(false);
  const [practiceMaterialId, setPracticeMaterialId] = useState<number | null>(null);
  const [personalExamStudentId, setPersonalExamStudentId] = useState<number | null>(null);
  const [lessonPractices, setLessonPractices] = useState<ExamSummary[]>([]);
  const [practiceError, setPracticeError] = useState<string | null>(null);

  const load = useCallback(
    async (requestedPage: number) => {
      if (!Number.isSafeInteger(classId) || classId <= 0) {
        setError('Mã lớp không hợp lệ.');
        setLoading(false);
        return;
      }
      setLoading(true);
      try {
        const [classroom, memberResult] = await Promise.all([
          getInstructorClassroom(classId),
          getInstructorClassMembers(classId, requestedPage),
        ]);
        setRoom(classroom);
        if (requestedPage > 0 && memberResult.items.length === 0) {
          const previous = await getInstructorClassMembers(classId, requestedPage - 1);
          setMembers(previous);
          setMemberPage(previous.page);
        } else {
          setMembers(memberResult);
          setMemberPage(memberResult.page);
        }
        setError(null);
      } catch (cause) {
        setError(classroomError(cause));
      } finally {
        setLoading(false);
      }
    },
    [classId],
  );

  useEffect(() => {
    void load(0);
  }, [load]);

  useEffect(() => {
    if (tab !== 'lessons' || !Number.isSafeInteger(classId) || classId <= 0) return;
    let active = true;
    void getInstructorExams(classId)
      .then(exams => {
        if (active) {
          setLessonPractices(exams.filter(exam => exam.assessmentType === 'PRACTICE' && exam.materialId != null));
          setPracticeError(null);
        }
      })
      .catch(cause => active && setPracticeError(classroomError(cause)));
    return () => {
      active = false;
    };
  }, [classId, tab]);

  const validateLessonMedia = (pdfFile: File | null, videoFile: File | null) => {
    if (pdfFile && (!/\.pdf$/i.test(pdfFile.name) || !pdfFile.size || pdfFile.size > 25 * 1024 * 1024)) {
      return 'Tệp tài liệu phải là PDF tối đa 25 MB.';
    }
    if (videoFile && (!/\.mp4$/i.test(videoFile.name) || !videoFile.size || videoFile.size > 500 * 1024 * 1024)) {
      return 'Tệp video phải là MP4 tối đa 500 MB.';
    }
    return null;
  };

  const uploadLesson = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!lessonTitle.trim() || (!lessonPdfFile && !lessonVideoFile)) return;
    const validationError = validateLessonMedia(lessonPdfFile, lessonVideoFile);
    if (validationError) {
      setError(validationError);
      return;
    }
    setSaving(true);
    try {
      await uploadClassMaterial(classId, lessonTitle.trim(), {
        description: lessonDescription.trim() || undefined,
        pdfFile: lessonPdfFile,
        videoFile: lessonVideoFile,
      });
      setLessonTitle('');
      setLessonDescription('');
      setLessonPdfFile(null);
      setLessonVideoFile(null);
      setLessonFileInputKey(v => v + 1);
      setShowCreateLessonModal(false);
      await load(memberPage);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  const startEditLesson = (lesson: ClassroomMaterial) => {
    setShowCreateLessonModal(false);
    setEditingLesson(lesson);
    setEditLessonTitle(lesson.title);
    setEditLessonDescription(lesson.description ?? '');
    setEditLessonPdfFile(null);
    setEditLessonVideoFile(null);
    setRemoveEditPdf(false);
    setRemoveEditVideo(false);
  };

  const saveEditLesson = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!editingLesson || !editLessonTitle.trim()) return;
    const validationError = validateLessonMedia(editLessonPdfFile, editLessonVideoFile);
    if (validationError) {
      setError(validationError);
      return;
    }
    setSaving(true);
    try {
      await updateClassMaterial(classId, editingLesson.id, {
        title: editLessonTitle.trim(),
        description: editLessonDescription.trim(),
        pdfFile: editLessonPdfFile,
        videoFile: editLessonVideoFile,
        removePdf: removeEditPdf,
        removeVideo: removeEditVideo,
      });
      setEditingLesson(null);
      await load(memberPage);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  const removeLesson = async (lesson: ClassroomMaterial) => {
    if (!window.confirm(`Bạn có chắc chắn muốn xóa bài học "${lesson.title}" không?`)) return;
    setSaving(true);
    try {
      await deleteClassMaterial(classId, lesson.id);
      if (editingLesson?.id === lesson.id) setEditingLesson(null);
      await load(memberPage);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  const moveLesson = async (index: number, offset: number) => {
    if (!room) return;
    const ids = room.lessons.map(item => item.id);
    [ids[index], ids[index + offset]] = [ids[index + offset], ids[index]];
    setSaving(true);
    try {
      await reorderClassMaterials(classId, ids);
      await load(memberPage);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setSaving(false);
    }
  };

  return (
    <main className="classroom-page">
      <button type="button" className="classroom-back" onClick={() => navigate('/instructor/classes')}>
        ← Danh sách lớp
      </button>
      {loading && <p>Đang tải lớp học...</p>}
      {error && (
        <p className="classroom-error" role="alert">
          {error}
        </p>
      )}
      {room && (
        <>
          <header className="classroom-header classroom-hero">
            <div>
              <span className="classroom-eyebrow">KHÔNG GIAN GIẢNG DẠY</span>
              <h1>{room.name}</h1>
              <p>{room.description || 'Chưa có mô tả.'}</p>
            </div>
            <div className="classroom-hero-code">
              <span>MÃ THAM GIA</span>
              <strong>{room.joinCode || 'Chưa có mã'}</strong>
            </div>
          </header>
          <nav className="classroom-tabs classroom-main-tabs" aria-label="Nội dung lớp">
            <button type="button" className={tab === 'overview' ? 'active' : ''} onClick={() => setTab('overview')}>
              Tổng quan
            </button>
            <button type="button" className={tab === 'students' ? 'active' : ''} onClick={() => setTab('students')}>
              Học sinh ({members?.activeCount ?? 0})
            </button>
            <button type="button" className={tab === 'lessons' ? 'active' : ''} onClick={() => setTab('lessons')}>
              Danh sách bài ({room.lessons.length})
            </button>
            <button type="button" className={tab === 'assignments' ? 'active' : ''} onClick={() => setTab('assignments')}>
              Giao việc ({room.assignments.length})
            </button>
            <button
              type="button"
              className={tab === 'exams' ? 'active' : ''}
              onClick={() => {
                setPracticeMaterialId(null);
                setTab('exams');
              }}
            >
              Bài kiểm tra
            </button>
            <button type="button" className={tab === 'banks' ? 'active' : ''} onClick={() => setTab('banks')}>
              Ngân hàng câu hỏi
            </button>
            <button type="button" className={tab === 'progress' ? 'active' : ''} onClick={() => setTab('progress')}>
              Tiến độ
            </button>
            {/*
            <button type="button" className={tab === 'announcements' ? 'active' : ''} onClick={() => setTab('announcements')}>
              Thông báo
            </button>
            */}
          </nav>
          {/* {tab === 'announcements' && <ClassAnnouncements classId={classId} instructor />} */}
          {tab === 'overview' && (
            <>
              <div className="classroom-metric-grid">
                <div className="classroom-metric-card">
                  <span>Học sinh</span>
                  <strong>{members?.activeCount ?? 0}</strong>
                  <small>{members?.pendingCount ?? 0} đang chờ duyệt</small>
                </div>
                <div className="classroom-metric-card">
                  <span>Bài học</span>
                  <strong>{room.lessons.length}</strong>
                  <small>Video và tài liệu PDF</small>
                </div>
                <div className="classroom-metric-card">
                  <span>Bài được giao</span>
                  <strong>{room.assignments.length}</strong>
                  <small>Trong lớp học này</small>
                </div>
              </div>
              <section className="classroom-panel">
                <div className="classroom-section-heading">
                  <div>
                    <h2>Quản lý lớp nhanh</h2>
                    <p>Chọn nội dung bạn muốn cập nhật hôm nay.</p>
                  </div>
                </div>
                <div className="classroom-shortcuts">
                  <button type="button" onClick={() => setTab('students')}>
                    <span>01</span>
                    <strong>Học sinh</strong>
                    <small>Duyệt và quản lý thành viên</small>
                  </button>
                  <button type="button" onClick={() => setTab('lessons')}>
                    <span>02</span>
                    <strong>Bài học</strong>
                    <small>Tải lên và sắp xếp tài liệu</small>
                  </button>
                  <button type="button" onClick={() => setTab('assignments')}>
                    <span>03</span>
                    <strong>Bài tập</strong>
                    <small>Giao việc và đặt hạn nộp</small>
                  </button>
                  <button type="button" onClick={() => setTab('progress')}>
                    <span>04</span>
                    <strong>Tiến độ</strong>
                    <small>Xem điểm và học sinh cần hỗ trợ</small>
                  </button>
                </div>
              </section>
              <div className="classroom-overview-grid">
                <section className="classroom-panel">
                  <h2>Bài học gần đây</h2>
                  {room.lessons.length === 0 && <p>Chưa có bài học.</p>}
                  {room.lessons
                    .slice(-3)
                    .reverse()
                    .map(lesson => (
                      <div className="classroom-row" key={lesson.id}>
                        <div>
                          <strong>{lesson.title}</strong>
                          <small>{lesson.fileType}</small>
                        </div>
                      </div>
                    ))}
                </section>
                <section className="classroom-panel">
                  <h2>Bài tập đã giao</h2>
                  {room.assignments.length === 0 && <p>Chưa có bài tập.</p>}
                  {room.assignments.slice(0, 3).map(task => (
                    <div className="classroom-row" key={task.id}>
                      <div>
                        <strong>{task.title}</strong>
                        <small>{task.dueAt ? `Hạn ${new Date(task.dueAt).toLocaleString('vi-VN')}` : 'Không có hạn'}</small>
                      </div>
                    </div>
                  ))}
                </section>
              </div>
            </>
          )}
          {tab === 'students' && (
            <ClassStudentsTab
              classId={classId}
              joinCode={room.joinCode}
              onChanged={() => void load(memberPage)}
              onAssignPersonalExam={studentId => {
                setPracticeMaterialId(null);
                setPersonalExamStudentId(studentId);
                setTab('exams');
              }}
            />
          )}
          {tab === 'lessons' && (
            <section className="classroom-panel">
              <div className="classroom-section-heading">
                <div>
                  <h2>Giao & quản lý bài học</h2>
                  <p>Đăng bài giảng PDF/Slide hoặc Video MP4 cho lớp và gắn bài tập luyện tập đi cùng.</p>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
                  <span className="classroom-count-badge">{room.lessons.length} bài học</span>
                  <button
                    type="button"
                    className="btn-pill-primary"
                    onClick={() => {
                      setEditingLesson(null);
                      setError(null);
                      setShowCreateLessonModal(true);
                    }}
                  >
                    + Đăng bài học mới
                  </button>
                </div>
              </div>
              {(showCreateLessonModal || editingLesson) && (
                <div
                  role="dialog"
                  aria-modal="true"
                  aria-label={editingLesson ? `Chỉnh sửa bài học: ${editingLesson.title}` : 'Đăng bài học mới'}
                  style={{
                    position: 'fixed',
                    inset: 0,
                    background: 'rgba(15, 23, 42, 0.45)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    padding: '1rem',
                    zIndex: 1050,
                  }}
                  onClick={event => {
                    if (event.target === event.currentTarget && !saving) {
                      setShowCreateLessonModal(false);
                      setEditingLesson(null);
                    }
                  }}
                >
                  <div
                    style={{
                      background: '#fff',
                      borderRadius: '14px',
                      width: '680px',
                      maxWidth: '96vw',
                      maxHeight: '90vh',
                      overflowY: 'auto',
                      boxShadow: '0 20px 50px rgba(15, 23, 42, 0.22)',
                    }}
                  >
                    <div
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: '12px',
                        padding: '16px 20px',
                        borderBottom: '1px solid #e2e8f0',
                      }}
                    >
                      <h3 style={{ margin: 0, fontSize: '1.1rem', color: '#102b59' }}>
                        {editingLesson ? `Chỉnh sửa bài học: ${editingLesson.title}` : 'Đăng bài học mới cho lớp'}
                      </h3>
                      <button
                        type="button"
                        aria-label="Đóng hộp thoại bài học"
                        disabled={saving}
                        onClick={() => {
                          setShowCreateLessonModal(false);
                          setEditingLesson(null);
                        }}
                        style={{
                          width: '32px',
                          height: '32px',
                          borderRadius: '50%',
                          border: '1px solid #cbd5e1',
                          background: '#fff',
                          color: '#475569',
                          fontSize: '18px',
                          lineHeight: 1,
                          cursor: 'pointer',
                        }}
                      >
                        ×
                      </button>
                    </div>
                    {editingLesson ? (
                      <form
                        className="classroom-lesson-publish-card"
                        style={{ margin: 0, border: 0, borderRadius: 0, boxShadow: 'none' }}
                        onSubmit={event => void saveEditLesson(event)}
                      >
                        <div className="classroom-lesson-publish-fields">
                          <label className="classroom-lesson-field-full">
                            Tên bài học
                            <input
                              value={editLessonTitle}
                              maxLength={255}
                              required
                              onChange={event => setEditLessonTitle(event.target.value)}
                            />
                          </label>
                          <label className="classroom-lesson-field-full">
                            Nội dung / mô tả bài học
                            <textarea
                              rows={3}
                              maxLength={2000}
                              value={editLessonDescription}
                              onChange={event => setEditLessonDescription(event.target.value)}
                            />
                          </label>
                          <label>
                            Thay / thêm PDF (tùy chọn)
                            <input
                              type="file"
                              accept="application/pdf,.pdf"
                              onChange={event => setEditLessonPdfFile(event.target.files?.[0] ?? null)}
                            />
                          </label>
                          <label>
                            Thay / thêm Video MP4 (tùy chọn)
                            <input
                              type="file"
                              accept="video/mp4,.mp4"
                              onChange={event => setEditLessonVideoFile(event.target.files?.[0] ?? null)}
                            />
                          </label>
                        </div>
                        {editingLesson.fileType === 'BOTH' && (
                          <div className="classroom-lesson-remove-row">
                            <label>
                              <input type="checkbox" checked={removeEditPdf} onChange={e => setRemoveEditPdf(e.target.checked)} />
                              Gỡ tệp PDF hiện tại
                            </label>
                            <label>
                              <input type="checkbox" checked={removeEditVideo} onChange={e => setRemoveEditVideo(e.target.checked)} />
                              Gỡ tệp Video hiện tại
                            </label>
                          </div>
                        )}
                        <div className="classroom-lesson-publish-footer">
                          <button
                            type="button"
                            className="classroom-outline-button"
                            disabled={saving}
                            onClick={() => setEditingLesson(null)}
                          >
                            Hủy
                          </button>
                          <button type="submit" className="btn-pill-primary" disabled={saving || !editLessonTitle.trim()}>
                            {saving ? 'Đang lưu...' : 'Lưu thay đổi'}
                          </button>
                        </div>
                      </form>
                    ) : (
                      <form
                        className="classroom-lesson-publish-card"
                        style={{ margin: 0, border: 0, borderRadius: 0, boxShadow: 'none' }}
                        onSubmit={event => void uploadLesson(event)}
                      >
                        <div className="classroom-lesson-publish-fields">
                          <label className="classroom-lesson-field-full">
                            Tên bài học
                            <input
                              value={lessonTitle}
                              maxLength={255}
                              required
                              placeholder="VD: Bài 1 - Phương trình bậc nhất một ẩn"
                              onChange={event => setLessonTitle(event.target.value)}
                            />
                          </label>
                          <label className="classroom-lesson-field-full">
                            Nội dung / mô tả bài học (tùy chọn)
                            <textarea
                              rows={3}
                              maxLength={2000}
                              placeholder="Tóm tắt mục tiêu bài học, ghi chú cho học sinh..."
                              value={lessonDescription}
                              onChange={event => setLessonDescription(event.target.value)}
                            />
                          </label>
                          <label>
                            Tài liệu / Slide PDF (tối đa 25 MB)
                            <input
                              key={`lesson-pdf-${lessonFileInputKey}`}
                              type="file"
                              accept="application/pdf,.pdf"
                              onChange={event => setLessonPdfFile(event.target.files?.[0] ?? null)}
                            />
                          </label>
                          <label>
                            Video bài giảng MP4 (tối đa 500 MB)
                            <input
                              key={`lesson-video-${lessonFileInputKey}`}
                              type="file"
                              accept="video/mp4,.mp4"
                              onChange={event => setLessonVideoFile(event.target.files?.[0] ?? null)}
                            />
                          </label>
                        </div>
                        <div className="classroom-lesson-publish-footer">
                          <span className="classroom-soft-note">
                            {lessonPdfFile || lessonVideoFile
                              ? [
                                  lessonPdfFile ? `PDF: ${lessonPdfFile.name}` : null,
                                  lessonVideoFile ? `Video: ${lessonVideoFile.name}` : null,
                                ]
                                  .filter(Boolean)
                                  .join(' · ')
                              : 'Có thể tải lên chỉ PDF, chỉ Video MP4 hoặc cả hai cùng lúc.'}
                          </span>
                          <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
                            <button
                              type="button"
                              className="classroom-outline-button"
                              disabled={saving}
                              onClick={() => setShowCreateLessonModal(false)}
                            >
                              Hủy
                            </button>
                            <button
                              type="submit"
                              className="btn-pill-primary"
                              disabled={saving || (!lessonPdfFile && !lessonVideoFile) || !lessonTitle.trim()}
                            >
                              {saving ? 'Đang tải lên...' : 'Giao bài học cho lớp'}
                            </button>
                          </div>
                        </div>
                      </form>
                    )}
                  </div>
                </div>
              )}
              <ClassroomLessonWorkspace
                classId={classId}
                lessons={room.lessons}
                lessonPractices={lessonPractices}
                practiceError={practiceError}
                mode="instructor"
                savingOrder={saving}
                onMoveLesson={(index, offset) => void moveLesson(index, offset)}
                onEditLesson={startEditLesson}
                onDeleteLesson={lesson => void removeLesson(lesson)}
                onCreatePractice={materialId => {
                  setPersonalExamStudentId(null);
                  setPracticeMaterialId(materialId);
                  setTab('exams');
                }}
              />
            </section>
          )}
          {tab === 'assignments' && (
            <InstructorAssignmentList classId={classId} tasks={room.assignments} onRefresh={() => load(memberPage)} />
          )}
          {tab === 'exams' && (
            <ClassExams
              classId={classId}
              lessons={room.lessons}
              initialPracticeMaterialId={practiceMaterialId}
              initialAssignedStudentId={personalExamStudentId}
            />
          )}
          {tab === 'banks' && <QuestionBankView classId={classId} />}
          {tab === 'progress' && <ClassProgress classId={classId} />}
        </>
      )}
    </main>
  );
};

export default InstructorClassroom;
