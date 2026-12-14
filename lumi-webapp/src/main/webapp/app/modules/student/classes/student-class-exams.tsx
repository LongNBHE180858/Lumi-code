import React, { useEffect, useState } from 'react';
import { useNavigate } from 'react-router';
import { classroomError, type ClassroomMaterial } from 'app/shared/util/classroom-api';
import {
  getStudentExams,
  getStudentExamResults,
  getStudentTopicPracticeQuestions,
  type ExamResult,
  type ExamSummary,
} from 'app/shared/util/class-exam-api';
import StudentReviewQuiz, { type ReviewQuestion } from './student-review-quiz';

const EXAM_FILTERS = [
  { value: 'ALL', label: 'Tất cả' },
  { value: 'EXAM', label: 'Bài kiểm tra' },
  { value: 'PRACTICE', label: 'Luyện tập' },
  { value: 'PARENT', label: 'Phụ huynh giao' },
] as const;

const examCategory = (exam: ExamSummary) => {
  if (exam.assignedByParent) return 'PARENT';
  return exam.assessmentType === 'PRACTICE' ? 'PRACTICE' : 'EXAM';
};

const REVIEW_PAGE_SIZE = 5;
const INITIAL_VISIBLE_TOPICS = 6;

const DIFFICULTY_LABELS: Record<number, string> = {
  1: 'Nhận biết',
  2: 'Thông hiểu',
  3: 'Vận dụng',
  4: 'Vận dụng cao',
  5: 'Nâng cao',
};

export const StudentClassExams: React.FC<{ classId: number; lessons: ClassroomMaterial[] }> = ({ classId, lessons }) => {
  const navigate = useNavigate();
  const [exams, setExams] = useState<ExamSummary[]>([]);
  const [history, setHistory] = useState<Record<number, ExamResult[]>>({});
  const [loadedHistory, setLoadedHistory] = useState<Record<number, boolean>>({});
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [view, setView] = useState<'exams' | 'review' | 'history'>('exams');
  const [now, setNow] = useState(() => Date.now());
  const [reviewPage, setReviewPage] = useState(0);
  const [reviewQuizOpen, setReviewQuizOpen] = useState(false);
  const [practiceQuizQuestions, setPracticeQuizQuestions] = useState<ReviewQuestion[]>([]);
  const [practiceQuizTitle, setPracticeQuizTitle] = useState<string>('');
  const [loadingTopicPractice, setLoadingTopicPractice] = useState(false);
  const [selectedWeakTopic, setSelectedWeakTopic] = useState<string | null>(null);
  const [examFilter, setExamFilter] = useState<(typeof EXAM_FILTERS)[number]['value']>('ALL');
  const [topicSearch, setTopicSearch] = useState('');
  const [topicLevelFilter, setTopicLevelFilter] = useState<'ALL' | 'WEAK' | 'CRITICAL'>('ALL');
  const [showAllTopics, setShowAllTopics] = useState(false);
  const [mistakeTypeFilter, setMistakeTypeFilter] = useState<'ALL' | 'WRONG' | 'SKIPPED'>('ALL');

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    setExams([]);
    setHistory({});
    setLoadedHistory({});
    void getStudentExams(classId)
      .then(async data => {
        if (!active) return;
        setExams(data);
        setLoading(false);
        const results = await Promise.allSettled(data.map(exam => getStudentExamResults(classId, exam.id)));
        if (!active) return;
        setHistory(
          Object.fromEntries(
            results.map((entry, index) => [data[index].id, entry.status === 'fulfilled' && Array.isArray(entry.value) ? entry.value : []]),
          ),
        );
        setLoadedHistory(
          Object.fromEntries(results.map((entry, index) => [data[index].id, entry.status === 'fulfilled' && Array.isArray(entry.value)])),
        );
      })
      .catch(cause => active && setError(classroomError(cause)))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [classId]);

  const showResult = async (examId: number, selectedAttemptId?: number) => {
    setBusy(true);
    setError(null);
    try {
      const results = await getStudentExamResults(classId, examId);
      if (results.length === 0) throw new Error('Bạn chưa nộp bài kiểm tra này.');
      setHistory(current => ({ ...current, [examId]: results }));
      setLoadedHistory(current => ({ ...current, [examId]: true }));
      const selectedResult = results.find(item => item.attemptId === selectedAttemptId) ?? results[0];
      navigate(`/student/classes/${classId}/exams/${examId}/attempts/${selectedResult.attemptId}/result`);
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setBusy(false);
    }
  };

  const completedExams = exams.filter(exam => (history[exam.id] ?? []).length > 0).length;
  const totalAttempts = Object.values(history).reduce((sum, items) => sum + items.length, 0);

  const allFeedbackEntries = exams.flatMap(exam =>
    (history[exam.id] ?? []).flatMap(item =>
      item.feedback.map(feedback => ({
        ...feedback,
        examTitle: exam.title,
        topicLabel: feedback.topic?.trim() || exam.title,
      })),
    ),
  );

  const totalAnsweredFeedback = allFeedbackEntries.length;
  const totalCorrectFeedback = allFeedbackEntries.filter(item => item.isCorrect).length;
  const overallAccuracy = totalAnsweredFeedback > 0 ? Math.round((totalCorrectFeedback / totalAnsweredFeedback) * 100) : null;

  const wrongCountByQuestion = new Map<number, number>();
  allFeedbackEntries.forEach(item => {
    if (!item.isCorrect) {
      wrongCountByQuestion.set(item.questionId, (wrongCountByQuestion.get(item.questionId) ?? 0) + 1);
    }
  });

  const reviewQuestions = Array.from(
    new Map(
      allFeedbackEntries
        .filter(feedback => !feedback.isCorrect)
        .map(
          feedback =>
            [
              feedback.questionId,
              {
                ...feedback,
                missCount: wrongCountByQuestion.get(feedback.questionId) ?? 1,
              },
            ] as const,
        ),
    ).values(),
  ).sort((left, right) => right.missCount - left.missCount);

  const wrongOnlyCount = reviewQuestions.filter(item => item.selected != null).length;
  const skippedOnlyCount = reviewQuestions.filter(item => item.selected == null).length;

  const topicStatsMap = new Map<string, { topic: string; total: number; wrong: number; skipped: number }>();
  allFeedbackEntries.forEach(item => {
    const entry = topicStatsMap.get(item.topicLabel) ?? { topic: item.topicLabel, total: 0, wrong: 0, skipped: 0 };
    entry.total += 1;
    if (!item.isCorrect) {
      entry.wrong += 1;
      if (item.selected == null) entry.skipped += 1;
    }
    topicStatsMap.set(item.topicLabel, entry);
  });

  const topicBreakdown = Array.from(topicStatsMap.values())
    .map(entry => ({
      ...entry,
      correct: entry.total - entry.wrong,
      accuracy: entry.total > 0 ? Math.round(((entry.total - entry.wrong) / entry.total) * 100) : 0,
    }))
    .sort((left, right) => left.accuracy - right.accuracy || right.wrong - left.wrong);

  const weakestTopic = topicBreakdown.find(item => item.wrong > 0) ?? null;
  const activePracticeTopic = selectedWeakTopic ?? weakestTopic?.topic ?? null;

  const filteredTopics = topicBreakdown.filter(item => {
    if (topicLevelFilter === 'CRITICAL' && item.accuracy >= 50) return false;
    if (topicLevelFilter === 'WEAK' && item.accuracy >= 75) return false;
    if (topicSearch.trim()) {
      return item.topic.toLocaleLowerCase('vi-VN').includes(topicSearch.trim().toLocaleLowerCase('vi-VN'));
    }
    return true;
  });

  const visibleTopics = showAllTopics || topicSearch.trim().length > 0 ? filteredTopics : filteredTopics.slice(0, INITIAL_VISIBLE_TOPICS);
  const hiddenTopicCount = Math.max(0, filteredTopics.length - visibleTopics.length);

  const startTopicPractice = async (topicName?: string | null) => {
    const targetTopic = topicName ?? activePracticeTopic;
    setLoadingTopicPractice(true);
    setError(null);
    try {
      const bankQuestions =
        typeof getStudentTopicPracticeQuestions === 'function'
          ? await getStudentTopicPracticeQuestions(classId, targetTopic ?? undefined)
          : [];
      if (Array.isArray(bankQuestions) && bankQuestions.length > 0) {
        setPracticeQuizQuestions(
          bankQuestions.map(item => ({
            questionId: item.questionId,
            question: item.question,
            selected: null,
            correct: item.correct,
            isCorrect: false,
            explanation: item.explanation,
            options: item.options,
            topic: item.topic,
            difficulty: item.difficulty,
            examTitle: item.bankName ? `${item.topic} · ${item.bankName}` : item.topic,
          })),
        );
        setPracticeQuizTitle(targetTopic ? `Luyện tập chủ đề: ${targetTopic}` : 'Luyện tập tổng hợp theo chủ đề');
      } else {
        const fallback = targetTopic ? reviewQuestions.filter(item => item.topicLabel === targetTopic) : filteredReviewQuestions;
        const chosen = fallback.length > 0 ? fallback : filteredReviewQuestions;
        setPracticeQuizQuestions(chosen);
        setPracticeQuizTitle(targetTopic ? `Luyện tập chủ đề: ${targetTopic}` : 'Làm lại các câu cần ôn');
      }
      setReviewQuizOpen(true);
    } catch {
      const fallback = targetTopic ? reviewQuestions.filter(item => item.topicLabel === targetTopic) : filteredReviewQuestions;
      setPracticeQuizQuestions(fallback.length > 0 ? fallback : filteredReviewQuestions);
      setPracticeQuizTitle(targetTopic ? `Luyện tập chủ đề: ${targetTopic}` : 'Làm lại các câu cần ôn');
      setReviewQuizOpen(true);
    } finally {
      setLoadingTopicPractice(false);
    }
  };

  const difficultyMistakes = [1, 2, 3, 4, 5]
    .map(level => ({
      level,
      label: DIFFICULTY_LABELS[level],
      count: reviewQuestions.filter(item => item.difficulty === level).length,
    }))
    .filter(item => item.count > 0);

  const filteredReviewQuestions = reviewQuestions.filter(item => {
    if (selectedWeakTopic && item.topicLabel !== selectedWeakTopic) return false;
    if (mistakeTypeFilter === 'WRONG' && item.selected == null) return false;
    if (mistakeTypeFilter === 'SKIPPED' && item.selected != null) return false;
    return true;
  });

  const reviewPageCount = Math.ceil(filteredReviewQuestions.length / REVIEW_PAGE_SIZE);
  const currentReviewPage = Math.min(reviewPage, Math.max(0, reviewPageCount - 1));
  const visibleReviewQuestions = filteredReviewQuestions.slice(
    currentReviewPage * REVIEW_PAGE_SIZE,
    (currentReviewPage + 1) * REVIEW_PAGE_SIZE,
  );
  const visibleExams = examFilter === 'ALL' ? exams : exams.filter(exam => examCategory(exam) === examFilter);
  const recentResults = visibleExams
    .flatMap(exam => (history[exam.id] ?? []).map(item => ({ ...item, examTitle: exam.title })))
    .sort((left, right) => Date.parse(right.submittedAt) - Date.parse(left.submittedAt))
    .slice(0, 2);

  return (
    <>
      <div className="exam-space-stats" aria-label="Tổng quan bài kiểm tra">
        <div>
          <span>Bài trong lớp</span>
          <strong>{exams.length}</strong>
          <small>Bài kiểm tra và bài luyện</small>
        </div>
        <div>
          <span>Đã hoàn thành</span>
          <strong>{completedExams}</strong>
          <small>Bài đã có lượt nộp</small>
        </div>
        <div>
          <span>Tổng lượt làm</span>
          <strong>{totalAttempts}</strong>
          <small>Có thể xem lại kết quả</small>
        </div>
      </div>
      <nav className="classroom-tabs classroom-sub-tabs exam-space-tabs" aria-label="Bài kiểm tra và ôn tập">
        <button type="button" className={view === 'exams' ? 'active' : ''} onClick={() => setView('exams')}>
          Bài kiểm tra <span>{exams.length}</span>
        </button>
        <button type="button" className={view === 'review' ? 'active' : ''} onClick={() => setView('review')}>
          Gợi ý ôn tập <span>{reviewQuestions.length}</span>
        </button>
        <button type="button" className={view === 'history' ? 'active' : ''} onClick={() => setView('history')}>
          Lịch sử học tập
        </button>
      </nav>
      {view === 'exams' && (
        <section className="classroom-panel">
          <div className="classroom-section-heading">
            <div>
              <h2>Bài kiểm tra</h2>
              <p>Chọn bài để bắt đầu hoặc xem kết quả.</p>
            </div>
            <span className="classroom-count-badge">{visibleExams.length} bài</span>
          </div>
          {error && (
            <p className="classroom-error" role="alert">
              {error}
            </p>
          )}
          <div className="weakness-filter-pills" role="group" aria-label="Lọc theo loại bài">
            {EXAM_FILTERS.map(({ value, label }) => (
              <button
                key={value}
                type="button"
                className={examFilter === value ? 'is-active' : ''}
                aria-pressed={examFilter === value}
                onClick={() => setExamFilter(value)}
              >
                {label}
              </button>
            ))}
          </div>
          {loading && <p>Đang tải danh sách bài...</p>}
          {!loading && !error && visibleExams.length === 0 && <p>Chưa có bài trong mục này.</p>}
          {recentResults.length > 0 && (
            <div className="classroom-results-feed">
              <strong>Kết quả gần đây</strong>
              {recentResults.map(item => (
                <span key={item.attemptId}>
                  {item.examTitle}: <b>{item.score === null ? 'Chưa công bố' : `${item.score}%`}</b> ·{' '}
                  {new Date(item.submittedAt).toLocaleDateString('vi-VN')}
                </span>
              ))}
            </div>
          )}
          <div className="exam-list-grid">
            {visibleExams.map(exam => {
              const category = examCategory(exam);
              const lesson = lessons.find(item => item.id === exam.materialId);
              const attempts = history[exam.id] ?? [];
              const hasSubmitted = attempts.length > 0;
              const showDeadlineWarning = loadedHistory[exam.id] === true && !hasSubmitted;
              const opensAtTime = exam.opensAt ? Date.parse(exam.opensAt) : NaN;
              const closesAtTime = exam.closesAt ? Date.parse(exam.closesAt) : NaN;
              const expired = Number.isFinite(closesAtTime) && closesAtTime <= now;
              const closingSoon =
                !expired &&
                Number.isFinite(closesAtTime) &&
                closesAtTime - now <= 24 * 60 * 60 * 1000 &&
                exam.status !== 'CLOSED' &&
                exam.status !== 'ARCHIVED';
              const warnExpired = expired && showDeadlineWarning;
              const warnClosingSoon = closingSoon && showDeadlineWarning;
              const canStart =
                (exam.status === 'ACTIVE' || exam.status === 'AVAILABLE') &&
                !expired &&
                (!Number.isFinite(opensAtTime) || opensAtTime <= now);
              const isResuming = exam.inProgressAttemptId != null;
              const statusLabel: Record<string, string> = {
                ACTIVE: 'Có thể làm',
                AVAILABLE: 'Có thể làm',
                UPCOMING: 'Sắp mở',
                COMPLETED: 'Đã hết lượt',
                CLOSED: 'Đã đóng',
                ARCHIVED: 'Đã lưu trữ',
              };
              return (
                <article className="exam-list-card" key={exam.id}>
                  <div className="exam-list-card-head">
                    <span className="exam-list-symbol" aria-hidden="true">
                      <svg
                        width="20"
                        height="20"
                        viewBox="0 0 24 24"
                        fill="none"
                        stroke="currentColor"
                        strokeWidth="2.2"
                        strokeLinecap="round"
                        strokeLinejoin="round"
                      >
                        <path d="M9 5H7a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-2" />
                        <rect x="9" y="3" width="6" height="4" rx="1" />
                        <path d="m9 14 2 2 4-4" />
                      </svg>
                    </span>
                    <span
                      className={`exam-list-status${warnExpired ? ' is-expired' : warnClosingSoon ? ' is-urgent' : hasSubmitted ? ' is-submitted' : canStart ? ' is-open' : ''}`}
                    >
                      {isResuming
                        ? 'Đang làm'
                        : hasSubmitted
                          ? 'Đã nộp'
                          : warnExpired
                            ? 'Đã hết hạn'
                            : warnClosingSoon
                              ? 'Sắp hết hạn'
                              : (statusLabel[exam.status] ?? exam.status)}
                    </span>
                  </div>
                  <div className="exam-list-card-body">
                    <small>
                      {category === 'PARENT'
                        ? 'PHỤ HUYNH GIAO'
                        : category === 'PRACTICE'
                          ? 'LUYỆN TẬP'
                          : lesson
                            ? 'BÀI HỌC'
                            : 'KIỂM TRA CHUNG'}
                      {lesson && ` · ${lesson.title}`}
                    </small>
                    <h3>{exam.title}</h3>
                    <div className="exam-list-metadata">
                      <span>{exam.questionCount} câu hỏi</span>
                      <span>{exam.durationMinutes} phút</span>
                      <span>Đạt từ {exam.passScore}%</span>
                      <span>Số lượt: {exam.maxAttempts == null ? 'Không giới hạn' : exam.maxAttempts}</span>
                    </div>
                    <div className="exam-list-schedule">
                      <span>Mở: {exam.opensAt ? new Date(exam.opensAt).toLocaleString('vi-VN') : 'Chưa quy định'}</span>
                      <span className={warnExpired ? 'is-expired' : warnClosingSoon ? 'is-urgent' : ''}>
                        Đóng: {exam.closesAt ? new Date(exam.closesAt).toLocaleString('vi-VN') : 'Chưa quy định'}
                        {warnExpired ? ' · Quá hạn' : warnClosingSoon ? ' · Sắp hết hạn' : ''}
                      </span>
                    </div>
                    <p>
                      {isResuming ? 'Bạn có một lượt đang làm · ' : ''}
                      {attempts.length} lượt đã nộp
                      {exam.remainingAttempts != null ? ` · còn ${exam.remainingAttempts} lượt` : ' · không giới hạn lượt còn lại'}
                    </p>
                  </div>
                  <div className="exam-list-actions">
                    <button
                      type="button"
                      disabled={busy || !canStart}
                      onClick={() => navigate(`/student/classes/${classId}/exams/${exam.id}/take`)}
                    >
                      {isResuming ? 'Tiếp tục làm' : 'Làm bài'}
                    </button>
                    {attempts.length > 0 && (
                      <button type="button" className="classroom-secondary-action" disabled={busy} onClick={() => void showResult(exam.id)}>
                        Xem kết quả
                      </button>
                    )}
                  </div>
                </article>
              );
            })}
          </div>
        </section>
      )}

      {view === 'review' && (
        <section className="classroom-panel">
          {reviewQuizOpen && practiceQuizQuestions.length > 0 ? (
            <StudentReviewQuiz
              questions={practiceQuizQuestions}
              title={practiceQuizTitle}
              exitLabel="← Quay lại phân tích điểm yếu"
              onExit={() => setReviewQuizOpen(false)}
            />
          ) : (
            <>
              <div className="classroom-section-heading">
                <div>
                  <h2>Phân tích điểm yếu & Gợi ý ôn tập</h2>
                  <p>Tổng hợp các chủ đề yếu, mức độ câu hay sai và bộ câu hỏi cần luyện lại từ bài kiểm tra đã nộp.</p>
                </div>
                <span className="classroom-count-badge">{reviewQuestions.length} câu cần ôn</span>
              </div>

              {reviewQuestions.length === 0 ? (
                <p>Chưa có câu sai để ôn. Hãy làm bài kiểm tra để hệ thống phân tích điểm yếu và gợi ý ôn tập phù hợp.</p>
              ) : (
                <>
                  <div className="weakness-summary-grid" aria-label="Tổng quan điểm yếu">
                    <div className="weakness-summary-card">
                      <span>Độ chính xác chung</span>
                      <strong>{overallAccuracy != null ? `${overallAccuracy}%` : '—'}</strong>
                      <small>
                        {totalCorrectFeedback}/{totalAnsweredFeedback} câu trả lời đúng
                      </small>
                    </div>
                    <div className="weakness-summary-card is-danger">
                      <span>Chọn sai</span>
                      <strong>{wrongOnlyCount}</strong>
                      <small>Câu đã chọn nhầm đáp án</small>
                    </div>
                    <div className="weakness-summary-card is-warning">
                      <span>Bỏ trống</span>
                      <strong>{skippedOnlyCount}</strong>
                      <small>Câu chưa kịp trả lời</small>
                    </div>
                    <div className="weakness-summary-card is-focus">
                      <span>Chủ đề cần ưu tiên</span>
                      <strong>{weakestTopic ? weakestTopic.topic : 'Chưa có'}</strong>
                      <small>
                        {weakestTopic ? `Đúng ${weakestTopic.accuracy}% · ${weakestTopic.wrong} câu sai` : 'Không có chủ đề yếu'}
                      </small>
                    </div>
                  </div>

                  {topicBreakdown.length > 0 && (
                    <div className="weakness-topics-box">
                      <div className="weakness-topics-head">
                        <h3>
                          Điểm yếu theo chủ đề <small>({topicBreakdown.length} chủ đề)</small>
                        </h3>
                        <div className="weakness-topics-head-actions">
                          {selectedWeakTopic && (
                            <button
                              type="button"
                              className="classroom-outline-button"
                              onClick={() => {
                                setSelectedWeakTopic(null);
                                setReviewPage(0);
                              }}
                            >
                              Bỏ chọn chủ đề
                            </button>
                          )}
                        </div>
                      </div>

                      {topicBreakdown.length > 4 && (
                        <div className="weakness-topics-controls">
                          <input
                            type="search"
                            className="weakness-topic-search"
                            aria-label="Tìm chủ đề"
                            placeholder="Tìm chủ đề..."
                            value={topicSearch}
                            onChange={e => setTopicSearch(e.target.value)}
                          />
                          <div className="weakness-filter-pills" role="group" aria-label="Lọc mức độ chủ đề">
                            <button
                              type="button"
                              className={topicLevelFilter === 'ALL' ? 'is-active' : ''}
                              onClick={() => setTopicLevelFilter('ALL')}
                            >
                              Tất cả ({topicBreakdown.length})
                            </button>
                            <button
                              type="button"
                              className={topicLevelFilter === 'WEAK' ? 'is-active' : ''}
                              onClick={() => setTopicLevelFilter('WEAK')}
                            >
                              Cần ôn (&lt;75%)
                            </button>
                            <button
                              type="button"
                              className={topicLevelFilter === 'CRITICAL' ? 'is-active' : ''}
                              onClick={() => setTopicLevelFilter('CRITICAL')}
                            >
                              Rất yếu (&lt;50%)
                            </button>
                          </div>
                        </div>
                      )}

                      {filteredTopics.length === 0 ? (
                        <p className="classroom-soft-note">Không tìm thấy chủ đề nào phù hợp.</p>
                      ) : (
                        <>
                          <div className="weakness-topics-grid">
                            {visibleTopics.map(item => {
                              const levelClass = item.accuracy < 50 ? 'is-critical' : item.accuracy < 75 ? 'is-medium' : 'is-good';
                              const levelText = item.accuracy < 50 ? 'Rất yếu' : item.accuracy < 75 ? 'Cần củng cố' : 'Khá tốt';
                              const isSelected = selectedWeakTopic === item.topic;
                              return (
                                <button
                                  type="button"
                                  key={item.topic}
                                  title={item.topic}
                                  className={`weakness-topic-card ${levelClass}${isSelected ? ' is-selected' : ''}`}
                                  onClick={() => {
                                    const next = selectedWeakTopic === item.topic ? null : item.topic;
                                    setSelectedWeakTopic(next);
                                    setReviewPage(0);
                                  }}
                                >
                                  <div className="weakness-topic-top">
                                    <strong>{item.topic}</strong>
                                    <span className={`weakness-level-pill ${levelClass}`}>{levelText}</span>
                                  </div>
                                  <div
                                    className="weakness-topic-bar"
                                    role="progressbar"
                                    aria-valuenow={item.accuracy}
                                    aria-valuemin={0}
                                    aria-valuemax={100}
                                  >
                                    <span style={{ width: `${item.accuracy}%` }} />
                                  </div>
                                  <div className="weakness-topic-meta">
                                    <span>Đúng {item.accuracy}%</span>
                                    <span>
                                      {item.wrong} câu sai / {item.total} câu
                                    </span>
                                  </div>
                                </button>
                              );
                            })}
                          </div>

                          {(hiddenTopicCount > 0 || (showAllTopics && filteredTopics.length > INITIAL_VISIBLE_TOPICS)) && (
                            <div className="weakness-topics-more">
                              <button
                                type="button"
                                className="classroom-outline-button"
                                onClick={() => setShowAllTopics(current => !current)}
                              >
                                {showAllTopics ? 'Thu gọn danh sách chủ đề' : `Xem thêm ${hiddenTopicCount} chủ đề`}
                              </button>
                            </div>
                          )}
                        </>
                      )}
                    </div>
                  )}

                  {difficultyMistakes.length > 0 && (
                    <div className="weakness-difficulty-row">
                      <span>Mức độ hay sai:</span>
                      {difficultyMistakes.map(item => (
                        <span className="weakness-difficulty-chip" key={item.level}>
                          {item.label}: <b>{item.count}</b> câu
                        </span>
                      ))}
                    </div>
                  )}

                  <div className="weakness-toolbar">
                    <div className="weakness-toolbar-left">
                      <div className="weakness-filter-pills" role="group" aria-label="Lọc theo loại lỗi">
                        <button
                          type="button"
                          className={mistakeTypeFilter === 'ALL' ? 'is-active' : ''}
                          onClick={() => {
                            setMistakeTypeFilter('ALL');
                            setReviewPage(0);
                          }}
                        >
                          Tất cả ({reviewQuestions.length})
                        </button>
                        <button
                          type="button"
                          className={mistakeTypeFilter === 'WRONG' ? 'is-active' : ''}
                          onClick={() => {
                            setMistakeTypeFilter('WRONG');
                            setReviewPage(0);
                          }}
                        >
                          Chọn sai ({wrongOnlyCount})
                        </button>
                        <button
                          type="button"
                          className={mistakeTypeFilter === 'SKIPPED' ? 'is-active' : ''}
                          onClick={() => {
                            setMistakeTypeFilter('SKIPPED');
                            setReviewPage(0);
                          }}
                        >
                          Bỏ trống ({skippedOnlyCount})
                        </button>
                      </div>
                    </div>
                    <div className="review-list-intro">
                      <button
                        type="button"
                        disabled={loadingTopicPractice || (!activePracticeTopic && filteredReviewQuestions.length === 0)}
                        onClick={() => void startTopicPractice(activePracticeTopic)}
                      >
                        {loadingTopicPractice
                          ? 'Đang tải bộ câu hỏi...'
                          : activePracticeTopic
                            ? `Luyện cả chủ đề "${activePracticeTopic}" →`
                            : 'Luyện tập theo chủ đề →'}
                      </button>
                    </div>
                  </div>

                  {filteredReviewQuestions.length === 0 && (
                    <p className="classroom-soft-note">Không có câu hỏi nào khớp với bộ lọc hiện tại.</p>
                  )}

                  {visibleReviewQuestions.map((question, index) => (
                    <div className="classroom-practice-card" key={question.questionId}>
                      <div className="classroom-practice-top">
                        <span>
                          Câu {currentReviewPage * REVIEW_PAGE_SIZE + index + 1} · {question.examTitle}
                        </span>
                        <div className="weakness-card-badges">
                          <span className="weakness-badge is-topic">{question.topicLabel}</span>
                          {question.difficulty != null && DIFFICULTY_LABELS[question.difficulty] && (
                            <span className="weakness-badge is-difficulty">{DIFFICULTY_LABELS[question.difficulty]}</span>
                          )}
                          <span className={`weakness-badge ${question.selected == null ? 'is-skipped' : 'is-wrong'}`}>
                            {question.missCount > 1 ? `Sai ${question.missCount} lần` : question.selected == null ? 'Bỏ trống' : 'Chọn sai'}
                          </span>
                        </div>
                      </div>
                      <strong>{question.question}</strong>
                      <p>{question.selected ? `Bạn đã chọn: ${question.selected}` : 'Bạn đã bỏ trống câu này trong bài kiểm tra.'}</p>
                    </div>
                  ))}
                  {reviewPageCount > 1 && (
                    <nav className="review-pagination" aria-label="Phân trang câu cần ôn">
                      <button type="button" disabled={currentReviewPage === 0} onClick={() => setReviewPage(currentReviewPage - 1)}>
                        Trước
                      </button>
                      <span>
                        Trang {currentReviewPage + 1}/{reviewPageCount}
                      </span>
                      <button
                        type="button"
                        disabled={currentReviewPage + 1 >= reviewPageCount}
                        onClick={() => setReviewPage(currentReviewPage + 1)}
                      >
                        Sau
                      </button>
                    </nav>
                  )}
                </>
              )}
            </>
          )}
        </section>
      )}
      {view === 'history' && (
        <section className="classroom-panel">
          <div className="classroom-section-heading">
            <div>
              <h2>Lịch sử học tập</h2>
              <p>Điểm và các lượt nộp bài kiểm tra trong lớp.</p>
            </div>
          </div>
          <div className="classroom-history-stats">
            <span>
              {completedExams}/{exams.length} bài kiểm tra đã làm
            </span>
            <span>{totalAttempts} lần nộp bài</span>
          </div>
          {exams.flatMap(exam =>
            (history[exam.id] ?? []).map((item, index) => (
              <div className="classroom-row" key={`${exam.id}-${item.attemptId}`}>
                <div>
                  <strong>
                    {exam.title} · Lần {(history[exam.id] ?? []).length - index}
                  </strong>
                  <small>Nộp lúc {new Date(item.submittedAt).toLocaleString('vi-VN')}</small>
                </div>
                <div className="classroom-member-actions">
                  <span className={`classroom-status${item.passed ? ' is-complete' : ''}`}>
                    {item.score === null ? 'Chưa công bố' : `${item.score}%`}
                  </span>
                  <button type="button" className="classroom-secondary-action" onClick={() => void showResult(exam.id, item.attemptId)}>
                    Xem bài
                  </button>
                </div>
              </div>
            )),
          )}
        </section>
      )}
    </>
  );
};

export default StudentClassExams;
