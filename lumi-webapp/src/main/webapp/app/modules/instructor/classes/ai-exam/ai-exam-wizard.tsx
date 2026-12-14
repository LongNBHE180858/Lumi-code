import React from 'react';
import type { ClassroomMaterial, ClassroomMember } from 'app/shared/util/classroom-api';
import type { AiExamReview } from './ai-exam.model';
import { AI_EXAM_LEVELS as levels, AI_EXAM_MAX_UNITS as MAX_UNITS } from './ai-exam.model';
import { useAiExamWizard } from './use-ai-exam-wizard';
import './ai-exam.scss';

interface Props {
  classId: number;
  lessons: ClassroomMaterial[];
  students: ClassroomMember[];
  onCreated: (review: AiExamReview) => void;
  onCancel: () => void;
}

export const AiExamWizard: React.FC<Props> = ({ classId, lessons, students, onCreated, onCancel }) => {
  const {
    sources,
    error,
    generating,
    sourceType,
    setSourceType,
    documentId,
    setDocumentId,
    unitKeys,
    setUnitKeys,
    setFile,
    counts,
    setCounts,
    title,
    setTitle,
    materialId,
    setMaterialId,
    assignedStudentId,
    setAssignedStudentId,
    durationMinutes,
    setDurationMinutes,
    passScore,
    setPassScore,
    assessmentType,
    setAssessmentType,
    maxAttempt,
    setMaxAttempt,
    resultReleaseMode,
    setResultReleaseMode,
    answerReleaseMode,
    setAnswerReleaseMode,
    shuffleQuestions,
    setShuffleQuestions,
    openAt,
    setOpenAt,
    closesAt,
    setClosesAt,
    book,
    total,
    maxQuestions,
    toggleUnit,
    submit,
  } = useAiExamWizard(classId, onCreated);

  return (
    <form className="ai-exam" noValidate onSubmit={event => void submit(event)}>
      <header className="ai-exam__header">
        <div>
          <h3>Tạo đề bằng AI</h3>
          <p>Đề được lưu nháp. Học sinh chỉ thấy đề sau khi bạn xác nhận từng câu và duyệt đề.</p>
        </div>
        {sources && <span className="ai-exam__badge">Còn {sources.remainingToday} lượt hôm nay</span>}
      </header>

      <p className="ai-exam__note">
        AI hiện hỗ trợ câu hỏi <strong>trắc nghiệm 4 đáp án, 1 đáp án đúng</strong> cho môn <strong>Toán và Lịch sử</strong>. Chưa hỗ trợ
        câu tự luận và câu cần hình vẽ, bản đồ, biểu đồ hoặc bảng số liệu đi kèm.
      </p>

      {error && (
        <div className="classroom-error" role="alert">
          {error}
        </div>
      )}

      <fieldset disabled={generating || !sources}>
        <legend>1. Nguồn nội dung</legend>
        <div className="ai-exam__choices">
          <label>
            <input type="radio" name="ai-source" checked={sourceType === 'BOOK'} onChange={() => setSourceType('BOOK')} />
            Sách trong hệ thống
          </label>
          <label>
            <input type="radio" name="ai-source" checked={sourceType === 'UPLOAD'} onChange={() => setSourceType('UPLOAD')} />
            Tài liệu của tôi
          </label>
        </div>

        {sourceType === 'BOOK' ? (
          <>
            <label className="ai-exam__field">
              Sách
              <select
                value={documentId ?? ''}
                onChange={event => {
                  setDocumentId(Number(event.target.value));
                  setUnitKeys([]);
                }}
              >
                {sources?.books.map(item => (
                  <option key={item.documentId} value={item.documentId}>
                    {item.title}
                  </option>
                ))}
              </select>
            </label>
            {sources?.books.length === 0 && <p>Chưa có sách nào được phép dùng để ra đề.</p>}
            {/* {book && !book.fullyReviewed && (
              <p className="ai-exam__warning">
                Sách này chưa được đối chiếu hết với bản gốc. Hãy kiểm lại số liệu, năm và tên riêng với sách giấy.
              </p>
            )} */}
            <div className="ai-exam__units" role="group" aria-label="Chọn bài">
              {book?.units.map(unit => (
                <label key={unit.unitKey} className={unit.available ? '' : 'is-disabled'}>
                  <input
                    type="checkbox"
                    checked={unitKeys.includes(unit.unitKey)}
                    disabled={!unit.available || (unitKeys.length >= MAX_UNITS && !unitKeys.includes(unit.unitKey))}
                    onChange={() => toggleUnit(unit.unitKey)}
                  />
                  <span>
                    {unit.title}
                    {!unit.available && <small> (chủ yếu là hình, chưa hỗ trợ)</small>}
                  </span>
                </label>
              ))}
            </div>
            <small>Chọn tối đa {MAX_UNITS} bài.</small>
          </>
        ) : (
          <>
            <label className="ai-exam__field">
              Tài liệu
              <input type="file" accept=".pdf,.docx,.pptx" onChange={event => setFile(event.target.files?.[0] ?? null)} />
            </label>
            <p className="ai-exam__note">
              Hỗ trợ file <strong>PDF, DOCX, PPTX</strong> có nội dung dạng chữ, tối đa <strong>10 MB</strong>. Chưa hỗ trợ PDF dạng ảnh
              scan. Hình ảnh và công thức chèn dạng đối tượng trong file có thể không đọc được.
            </p>
          </>
        )}
      </fieldset>

      <fieldset disabled={generating}>
        <legend>2. Ma trận đề</legend>
        <div className="ai-exam__grid">
          {levels.map(level => (
            <label className="ai-exam__field" key={level.difficulty}>
              {level.label}
              <input
                type="number"
                min={0}
                max={maxQuestions}
                value={counts[level.difficulty]}
                onChange={event =>
                  setCounts(current => ({ ...current, [level.difficulty]: Math.max(0, Math.floor(Number(event.target.value) || 0)) }))
                }
              />
            </label>
          ))}
        </div>
        <p>
          Tổng: <strong>{total}</strong>/{maxQuestions} câu
        </p>
      </fieldset>

      <fieldset disabled={generating}>
        <legend>3. Cài đặt bài kiểm tra</legend>
        <div className="ai-exam__grid">
          <label className="ai-exam__field ai-exam__field--wide">
            Tên bài kiểm tra
            <input type="text" maxLength={255} value={title} onChange={event => setTitle(event.target.value)} />
          </label>
          <label className="ai-exam__field">
            Loại bài
            <select value={assessmentType} onChange={event => setAssessmentType(event.target.value as 'EXAM' | 'PRACTICE')}>
              <option value="EXAM">Bài kiểm tra</option>
              <option value="PRACTICE">Bài luyện tập</option>
            </select>
          </label>
          <label className="ai-exam__field">
            Gắn với bài học
            <select value={materialId ?? ''} onChange={event => setMaterialId(event.target.value ? Number(event.target.value) : null)}>
              <option value="">Bài kiểm tra chung của lớp</option>
              {lessons.map(lesson => (
                <option key={lesson.id} value={lesson.id}>
                  {lesson.title}
                </option>
              ))}
            </select>
          </label>
          <label className="ai-exam__field">
            Giao cho
            <select
              value={assignedStudentId ?? ''}
              onChange={event => setAssignedStudentId(event.target.value ? Number(event.target.value) : null)}
            >
              <option value="">Cả lớp</option>
              {students.map(student => (
                <option key={student.studentId} value={student.studentId}>
                  {student.name}
                </option>
              ))}
            </select>
          </label>
          <label className="ai-exam__field">
            Thời gian (phút)
            <input
              type="number"
              min={5}
              max={180}
              value={durationMinutes}
              onChange={event => setDurationMinutes(Number(event.target.value))}
            />
          </label>
          <label className="ai-exam__field">
            Điểm đạt (%)
            <input type="number" min={50} max={100} value={passScore} onChange={event => setPassScore(Number(event.target.value))} />
          </label>
          {assessmentType === 'EXAM' && (
            <label className="ai-exam__field">
              Số lượt làm
              <input type="number" min={1} max={10} value={maxAttempt} onChange={event => setMaxAttempt(Number(event.target.value))} />
            </label>
          )}
          <label className="ai-exam__field">
            Công bố điểm
            <select value={resultReleaseMode} onChange={event => setResultReleaseMode(event.target.value as 'IMMEDIATE' | 'AFTER_CLOSE')}>
              <option value="IMMEDIATE">Ngay sau khi nộp</option>
              <option value="AFTER_CLOSE">Sau khi đóng đề</option>
            </select>
          </label>
          <label className="ai-exam__field">
            Công bố đáp án
            <select
              value={answerReleaseMode}
              onChange={event => setAnswerReleaseMode(event.target.value as 'AFTER_SUBMIT' | 'AFTER_CLOSE' | 'NEVER')}
            >
              <option value="AFTER_SUBMIT">Sau khi nộp</option>
              <option value="AFTER_CLOSE">Sau khi đóng đề</option>
              <option value="NEVER">Không công bố</option>
            </select>
          </label>
          <label className="ai-exam__field">
            Mở đề
            <input type="datetime-local" value={openAt} onChange={event => setOpenAt(event.target.value)} />
          </label>
          <label className="ai-exam__field">
            Đóng đề
            <input type="datetime-local" value={closesAt} onChange={event => setClosesAt(event.target.value)} />
          </label>
        </div>
        <label className="ai-exam__check">
          <input type="checkbox" checked={shuffleQuestions} onChange={event => setShuffleQuestions(event.target.checked)} />
          Trộn câu hỏi giữa các lượt làm
        </label>
      </fieldset>

      <footer className="ai-exam__actions">
        <button type="button" className="classroom-secondary-action" disabled={generating} onClick={onCancel}>
          Hủy
        </button>
        <button type="submit" className="btn-pill-primary" disabled={generating || !sources || sources.remainingToday < 1}>
          {generating ? 'AI đang soạn và kiểm câu hỏi...' : 'Tạo đề nháp'}
        </button>
      </footer>
      {generating && <p role="status">Việc này có thể mất tới 3 phút. Vui lòng không đóng trang.</p>}
    </form>
  );
};

export default AiExamWizard;
