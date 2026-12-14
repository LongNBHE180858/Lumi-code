import React, { useEffect, useState } from 'react';
import { Button } from 'react-bootstrap';
import { Link } from 'react-router';

import searchIcon from '/content/images/courses/search.svg';
import filterIcon from '/content/images/courses/filter.svg';
import lessonBook from '/content/images/courses/lesson-book.svg';
import { useCourseFilterOptions } from 'app/modules/courses/use-courses';
import { defaultMyCourseFilters, learningStatusLabels } from './my-courses.model';
import type { LearningStatus, MyCourse, MyCourseFilters } from './my-courses.model';
import { useMyCourses } from './use-my-courses';

import './my-courses.scss';

const dateFormat = new Intl.DateTimeFormat('vi-VN', {
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  timeZone: 'Asia/Ho_Chi_Minh',
});
const accessLabels = { EXPIRED: 'Hết quyền truy cập', REVOKED: 'Quyền học đã bị thu hồi', UNAVAILABLE: 'Khóa học không còn khả dụng' };

export const MyCourseCard = ({ course }: { course: MyCourse }) => {
  const [failedThumbnail, setFailedThumbnail] = useState<string | null>(null);
  const completed = course.learningStatus === 'COMPLETED';
  const percent = Math.max(0, Math.min(100, Number(course.progressPercent) || 0));
  const expiry = course.expiresAt ? new Date(course.expiresAt) : null;
  const expiryLabel = expiry && !Number.isNaN(expiry.getTime()) ? dateFormat.format(expiry) : null;
  const action = !course.canLearn
    ? 'Xem chi tiết'
    : completed
      ? 'Ôn lại khóa học'
      : course.learningStatus === 'IN_PROGRESS'
        ? 'Tiếp tục học'
        : 'Bắt đầu học';
  const hint = !course.canLearn
    ? 'Tiến độ đã lưu vẫn được giữ lại.'
    : completed
      ? 'Chọn một bài trong nội dung khóa học để ôn lại.'
      : course.lastAccessedLessonTitle
        ? `Học gần nhất: ${course.lastAccessedLessonTitle}`
        : course.totalLessons === 0
          ? 'Khóa học chưa có bài học được công bố.'
          : 'Khóa học đã sẵn sàng để bạn bắt đầu.';

  return (
    <article className={`my-course-card${completed ? ' is-completed' : ''}`}>
      <div className="my-course-cover">
        {course.thumbnailUrl && failedThumbnail !== course.thumbnailUrl ? (
          <img src={course.thumbnailUrl} alt="" loading="lazy" onError={() => setFailedThumbnail(course.thumbnailUrl)} />
        ) : (
          <div className="my-course-cover-placeholder" aria-label="Chưa có ảnh bìa">
            <img src={lessonBook} alt="" width={32} height={32} />
          </div>
        )}
      </div>
      <div className="my-course-body">
        <div className="my-course-info">
          <p className="my-course-category">
            {[course.subjectName, course.gradeLevel != null ? `Lớp ${course.gradeLevel}` : course.gradeName].filter(Boolean).join(' · ')}
          </p>
          {/* Khóa đã ngừng công khai thì trang chi tiết trả 404, nên tên chỉ để chữ. */}
          <h2>
            {course.accessStatus === 'UNAVAILABLE' ? (
              course.title
            ) : (
              <Link className="my-course-title-link" to={`/courses/${course.courseId}`}>
                {course.title}
              </Link>
            )}
          </h2>
          <p className="my-course-author">{course.authorDisplayName}</p>
        </div>
        <div className="my-course-badges">
          <span className={`my-course-badge status-${course.learningStatus.toLowerCase()}`}>
            {learningStatusLabels[course.learningStatus]}
          </span>
          {course.accessStatus !== 'ACTIVE' && <span className="my-course-badge is-unavailable">{accessLabels[course.accessStatus]}</span>}
          {/* GB-45: chỉ mời đánh giá khi còn quyền học và đã học ít nhất 20% bài. */}
          {course.canLearn && percent >= 20 && (
            <Link className="my-course-review-link" to={`/courses/${course.courseId}#course-reviews`}>
              <span className="my-course-review-star" aria-hidden="true">
                ★
              </span>
              Đánh giá
              <span className="my-course-review-arrow" aria-hidden="true">
                ›
              </span>
            </Link>
          )}
        </div>
        <div className="my-course-progress">
          <div>
            <span>
              {course.completedLessons}/{course.totalLessons} bài đã hoàn thành
            </span>
            <strong>{Math.round(percent)}%</strong>
          </div>
          <div role="progressbar" aria-label={`Tiến độ ${course.title}`} aria-valuemin={0} aria-valuemax={100} aria-valuenow={percent}>
            <span style={{ width: `${percent}%` }} />
          </div>
        </div>
        <p className="my-course-hint">{hint}</p>
        <p className={`my-course-expiry${course.accessStatus === 'EXPIRED' ? ' is-expired' : ''}`}>
          {expiryLabel && `${course.accessStatus === 'EXPIRED' ? 'Hết quyền từ' : 'Truy cập đến'} ${expiryLabel}`}
        </p>
        <Link
          className={`btn my-course-button ${!course.canLearn || completed ? 'btn-outline-primary' : 'btn-primary'}`}
          to={course.canLearn ? `/student/courses/${course.courseId}/learning` : `/courses/${course.courseId}`}
        >
          {action}
        </Link>
      </div>
    </article>
  );
};

const MyCourses = () => {
  const [filters, setFilters] = useState<MyCourseFilters>(defaultMyCourseFilters);
  const [keyword, setKeyword] = useState('');
  const [filtersOpen, setFiltersOpen] = useState(false);
  const courses = useMyCourses(filters);
  const options = useCourseFilterOptions();

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setFilters(previous => (previous.keyword === keyword.trim() ? previous : { ...previous, keyword: keyword.trim(), page: 0 }));
    }, 350);
    return () => window.clearTimeout(timer);
  }, [keyword]);

  const updateFilters = (changes: Partial<MyCourseFilters>) => setFilters(previous => ({ ...previous, ...changes, page: 0 }));
  const resetFilters = () => {
    setKeyword('');
    setFilters(defaultMyCourseFilters);
  };
  const hasFilters = Boolean(filters.keyword || filters.subjectId !== null || filters.gradeId !== null || filters.learningStatus);
  const data = courses.data;
  const pages: number[] = [];
  for (let page = Math.max(0, filters.page - 2); page <= Math.min((data?.totalPages ?? 0) - 1, filters.page + 2); page++) pages.push(page);
  const firstResult = data?.items.length ? data.page * data.size + 1 : 0;
  const lastResult = data?.items.length ? data.page * data.size + data.items.length : 0;

  return (
    <main className="lumi-my-courses">
      <div className="my-courses-content">
        <div className="my-courses-heading">
          <div>
            <h1>Khóa học của tôi</h1>
            <p>Tiếp tục học và theo dõi tiến độ của bạn</p>
          </div>
          <Link to="/courses" className="btn btn-outline-primary my-course-button">
            Khám phá khóa học
          </Link>
        </div>
        <div className="my-courses-filters">
          <div className="my-courses-search-row">
            <label className="my-courses-search" htmlFor="my-courses-keyword">
              <span>Tìm khóa học</span>
              <div>
                <img src={searchIcon} alt="" width={20} height={20} />
                <input
                  id="my-courses-keyword"
                  aria-label="Tìm khóa học"
                  type="search"
                  placeholder="Nhập tên khóa học…"
                  maxLength={255}
                  value={keyword}
                  onChange={event => setKeyword(event.target.value)}
                />
              </div>
            </label>
            <Button
              variant="outline-primary"
              className="my-courses-toggle"
              aria-expanded={filtersOpen}
              aria-controls="my-courses-filter-fields"
              onClick={() => setFiltersOpen(open => !open)}
            >
              <img src={filterIcon} alt="" width={18} height={18} /> Bộ lọc
            </Button>
          </div>
          <div id="my-courses-filter-fields" className={`my-courses-filter-fields${filtersOpen ? ' is-open' : ''}`}>
            <label htmlFor="my-courses-subject">
              <span id="my-courses-subject-label">Môn học</span>
              <select
                id="my-courses-subject"
                aria-labelledby="my-courses-subject-label"
                value={filters.subjectId ?? ''}
                disabled={options.loading || Boolean(options.error)}
                onChange={event => updateFilters({ subjectId: event.target.value ? Number(event.target.value) : null })}
              >
                <option value="">Tất cả môn học</option>
                {options.data?.subjects.map(subject => (
                  <option key={subject.id} value={subject.id}>
                    {subject.name}
                  </option>
                ))}
              </select>
            </label>
            <label htmlFor="my-courses-grade">
              <span id="my-courses-grade-label">Lớp học</span>
              <select
                id="my-courses-grade"
                aria-labelledby="my-courses-grade-label"
                value={filters.gradeId ?? ''}
                disabled={options.loading || Boolean(options.error)}
                onChange={event => updateFilters({ gradeId: event.target.value ? Number(event.target.value) : null })}
              >
                <option value="">Tất cả các lớp</option>
                {options.data?.grades.map(grade => (
                  <option key={grade.id} value={grade.id}>
                    Lớp {grade.level}
                  </option>
                ))}
              </select>
            </label>
            <label htmlFor="my-courses-status">
              <span id="my-courses-status-label">Trạng thái</span>
              <select
                id="my-courses-status"
                aria-labelledby="my-courses-status-label"
                value={filters.learningStatus ?? ''}
                onChange={event => updateFilters({ learningStatus: (event.target.value || null) as LearningStatus | null })}
              >
                <option value="">Tất cả trạng thái</option>
                {Object.entries(learningStatusLabels).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </label>
          </div>
          {options.loading && (
            <p className="my-courses-filter-message" role="status">
              Đang tải bộ lọc…
            </p>
          )}
          {options.error && (
            <div className="my-courses-filter-message" role="alert">
              {options.error}{' '}
              <button type="button" onClick={options.reload}>
                Thử lại
              </button>
            </div>
          )}
          {hasFilters && (
            <button type="button" className="my-courses-reset" onClick={resetFilters}>
              Xóa bộ lọc
            </button>
          )}
        </div>
        <section aria-label="Danh sách khóa học của tôi" aria-busy={courses.loading}>
          {courses.loading ? (
            <div role="status">
              <p className="my-courses-count">Đang tải khóa học…</p>
              <div className="my-courses-grid" aria-hidden="true">
                {[0, 1, 2].map(id => (
                  <div key={id} className="my-course-skeleton">
                    <div />
                    <span />
                    <span />
                    <span />
                  </div>
                ))}
              </div>
            </div>
          ) : courses.error ? (
            <div className="my-courses-feedback" role="alert">
              <h2>{courses.forbidden ? 'Chưa thể truy cập khóa học' : 'Chưa tải được khóa học'}</h2>
              <p>{courses.error}</p>
              <Button variant="outline-primary" onClick={courses.reload}>
                Thử lại
              </Button>
            </div>
          ) : data ? (
            <>
              <p className="my-courses-count" aria-live="polite">
                {data.totalElements} khóa học
              </p>
              {data.items.length ? (
                <div className="my-courses-grid">
                  {data.items.map(course => (
                    <MyCourseCard key={course.enrollmentId} course={course} />
                  ))}
                </div>
              ) : (
                <div className="my-courses-feedback">
                  <img src={lessonBook} alt="" width={32} height={32} />
                  <h2>
                    {hasFilters
                      ? 'Không tìm thấy khóa học phù hợp'
                      : filters.page > 0
                        ? 'Trang này không có khóa học'
                        : 'Bạn chưa có khóa học nào'}
                  </h2>
                  <p>
                    {hasFilters
                      ? 'Thử thay đổi từ khóa hoặc bộ lọc để tìm khóa học của bạn.'
                      : 'Khám phá khóa học để bắt đầu hành trình học tập.'}
                  </p>
                  {hasFilters ? (
                    <Button variant="outline-primary" onClick={resetFilters}>
                      Xóa bộ lọc
                    </Button>
                  ) : filters.page > 0 ? (
                    <Button variant="outline-primary" onClick={() => updateFilters({})}>
                      Về trang đầu
                    </Button>
                  ) : (
                    <Link className="btn btn-primary my-course-button" to="/courses">
                      Khám phá khóa học
                    </Link>
                  )}
                </div>
              )}
              <div className="my-courses-pagination">
                <p>
                  Hiển thị {firstResult}–{lastResult} trên {data.totalElements} khóa học
                </p>
                {data.totalPages > 0 && (
                  <nav aria-label="Phân trang khóa học">
                    <button
                      type="button"
                      aria-label="Trang trước"
                      disabled={data.first}
                      onClick={() => setFilters(previous => ({ ...previous, page: previous.page - 1 }))}
                    >
                      ‹
                    </button>
                    {pages.map(page => (
                      <button
                        key={page}
                        type="button"
                        aria-label={`Trang ${page + 1}`}
                        aria-current={page === data.page ? 'page' : undefined}
                        onClick={() => setFilters(previous => ({ ...previous, page }))}
                      >
                        {page + 1}
                      </button>
                    ))}
                    <button
                      type="button"
                      aria-label="Trang sau"
                      disabled={data.last}
                      onClick={() => setFilters(previous => ({ ...previous, page: previous.page + 1 }))}
                    >
                      ›
                    </button>
                  </nav>
                )}
              </div>
            </>
          ) : null}
        </section>
      </div>
    </main>
  );
};

export default MyCourses;
