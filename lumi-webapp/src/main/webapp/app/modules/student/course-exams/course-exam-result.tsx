import React, { useEffect, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';
import { courseExamError, getCourseExamResult } from './course-exam.api';
import { courseExamBackPath, courseExamPath, examNumber, validExamId, type CourseExamResult } from './course-exam.model';
import './course-exams.scss';

export default function CourseExamResultPage() {
  const { courseId, examId, attemptId } = useParams();
  const [search] = useSearchParams();
  const lessonId = validExamId(search.get('lessonId')) ? Number(search.get('lessonId')) : undefined;
  const [result, setResult] = useState<CourseExamResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const valid = validExamId(courseId) && validExamId(examId) && validExamId(attemptId);
  useEffect(() => {
    if (!valid) return;
    const controller = new AbortController();
    setResult(null);
    setError(null);
    void getCourseExamResult(Number(courseId), Number(examId), Number(attemptId), controller.signal)
      .then(data => {
        if (!controller.signal.aborted) setResult(data);
      })
      .catch(cause => {
        if (!controller.signal.aborted) setError(courseExamError(cause));
      });
    return () => controller.abort();
  }, [valid, courseId, examId, attemptId, revision]);
  return (
    <main className="lumi-course-exams">
      {!valid ? (
        <p role="alert">Đường dẫn kết quả không hợp lệ.</p>
      ) : (
        <>
          <Link className="course-exam-back" to={courseExamBackPath(Number(courseId), lessonId)}>
            ← Quay lại khóa học
          </Link>
          {error && (
            <div className="course-exam-alert" role="alert">
              <p>{error}</p>
              <button type="button" onClick={() => setRevision(value => value + 1)}>
                Tải lại kết quả
              </button>
            </div>
          )}
          {!result && !error && <p role="status">Đang tải kết quả…</p>}
          {result && (
            <>
              <header className="course-exam-hero course-exam-result-hero">
                <div>
                  <span className="course-exam-kicker">KẾT QUẢ BÀI LÀM</span>
                  <h1>{result.title}</h1>
                  <p>
                    Nộp lúc {new Date(result.submittedAt).toLocaleString('vi-VN')}
                    {result.status === 'AUTO_SUBMITTED' ? ' · Tự động nộp khi hết giờ' : ''}
                  </p>
                  <span className="course-exam-badge">
                    {result.resultAvailable ? (result.passed ? '✓ Lượt này: Đạt' : 'Lượt này: Chưa đạt') : 'Đang xử lý kết quả'}
                  </span>
                </div>
                <div className="course-exam-score">
                  <strong>{result.resultAvailable ? `${examNumber(result.earnedScore)}/${examNumber(result.totalScore)}` : '—'}</strong>
                  <span>
                    {result.resultAvailable
                      ? `${examNumber(result.scorePercent)}% · Cần từ ${examNumber(result.passPercent)}%`
                      : 'Chưa có điểm'}
                  </span>
                </div>
              </header>
              <section className="course-exam-panel">
                <h2>{result.hasPassed ? '✓ Bạn đã đạt bài kiểm tra này' : 'Bạn có thể làm lại để đạt bài kiểm tra'}</h2>
                {result.hasPassed && !result.passed && <p>Kết quả chưa đạt của lượt này không thay đổi trạng thái đã đạt trước đó.</p>}
                {result.bestAttempt && (
                  <p>
                    Điểm cao nhất: {examNumber(result.bestAttempt.earnedScore)}/{examNumber(result.bestAttempt.totalScore)} (
                    {examNumber(result.bestAttempt.scorePercent)}%).
                  </p>
                )}
                <div className="course-exam-actions">
                  {!result.hasPassed && (
                    <Link className="course-exam-primary" to={courseExamPath(Number(courseId), Number(examId), '', lessonId)}>
                      Làm lại bài kiểm tra
                    </Link>
                  )}
                  <Link
                    className={result.hasPassed ? 'course-exam-primary' : undefined}
                    to={courseExamBackPath(Number(courseId), lessonId)}
                  >
                    Trở về học tiếp
                  </Link>
                </div>
              </section>
              <section className="course-exam-feedback" aria-label="Đáp án và lời giải">
                <h2>Đáp án & lời giải</h2>
                {result.answersAvailable ? (
                  <>
                    <p>
                      {result.feedback.filter(item => item.isCorrect).length} câu đúng ·{' '}
                      {result.feedback.filter(item => item.selectedOptionId !== null && !item.isCorrect).length} câu sai ·{' '}
                      {result.feedback.filter(item => item.selectedOptionId === null).length} câu bỏ trống
                    </p>
                    {result.feedback.map((item, index) => (
                      <article className={`course-exam-panel ${item.isCorrect ? 'is-correct' : 'is-incorrect'}`} key={item.questionId}>
                        <div className="course-exam-feedback-heading">
                          <span className="course-exam-kicker">CÂU {index + 1}</span>
                          <strong>
                            {item.isCorrect ? '✓ Chính xác' : item.selectedOptionId === null ? '○ Bỏ trống' : '× Chưa đúng'} ·{' '}
                            {examNumber(item.earnedScore)}/{examNumber(item.maxScore)} điểm
                          </strong>
                        </div>
                        <h3>{item.content}</h3>
                        <div className="course-exam-answer-comparison">
                          <div>
                            <small>Bạn đã chọn</small>
                            <p>{item.options.find(option => option.id === item.selectedOptionId)?.content ?? 'Chưa trả lời'}</p>
                          </div>
                          <div>
                            <small>Đáp án đúng</small>
                            <p>{item.options.find(option => option.id === item.correctOptionId)?.content ?? 'Chưa có đáp án'}</p>
                          </div>
                        </div>
                        {item.explanation && (
                          <p className="course-exam-explanation">
                            <strong>Giải thích: </strong>
                            {item.explanation}
                          </p>
                        )}
                      </article>
                    ))}
                  </>
                ) : (
                  <p role="status">Chưa tải được đáp án. Hãy tải lại kết quả.</p>
                )}
              </section>
            </>
          )}
        </>
      )}
    </main>
  );
}
