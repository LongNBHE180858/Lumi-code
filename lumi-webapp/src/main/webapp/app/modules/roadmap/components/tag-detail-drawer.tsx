import React from 'react';
import { Link } from 'react-router';
import { Offcanvas } from 'react-bootstrap';
import type { TagDetailResponse } from '../roadmap.model';
import { formatRoadmapPercent, getConfidenceLabel, getMasteryTone } from '../roadmap.model';

interface TagDetailDrawerProps {
  show: boolean;
  loading: boolean;
  detail: TagDetailResponse | null;
  viewerRole: 'STUDENT' | 'PARENT';
  onClose: () => void;
}

export const TagDetailDrawer: React.FC<TagDetailDrawerProps> = ({ show, loading, detail, viewerRole, onClose }) => {
  const tag = detail?.tag;
  const tone = getMasteryTone(tag?.masteryScore);

  return (
    <Offcanvas show={show} onHide={onClose} placement="end" className="roadmap-tag-drawer">
      <Offcanvas.Header closeButton>
        <Offcanvas.Title>📌 Chi tiết đơn vị kiến thức</Offcanvas.Title>
      </Offcanvas.Header>
      <Offcanvas.Body>
        {loading && <div className="drawer-loading">Đang tải thông tin chi tiết…</div>}

        {!loading && tag && (
          <div className="drawer-content-stack">
            <div className="drawer-tag-hero">
              <div className="drawer-crumbs">
                {detail.gradeLevel != null && <span>Lớp {detail.gradeLevel}</span>}
                {detail.semester != null && <span>Học kỳ {detail.semester}</span>}
                {detail.chapterTitle && <span>{detail.chapterTitle}</span>}
              </div>
              <h4>{tag.title}</h4>
              {tag.description && <p className="drawer-desc">{tag.description}</p>}
            </div>

            <div className={`drawer-score-card tone-${tone}`}>
              <div className="score-row">
                <div>
                  <div className="score-caption">Mức độ hiểu kiến thức</div>
                  <div className="score-big">
                    {tag.masteryScore != null ? `${formatRoadmapPercent(tag.masteryScore)}%` : 'Chưa luyện tập'}
                  </div>
                </div>
                <span className="conf-chip">{getConfidenceLabel(tag.confidenceLevel, tag.evidenceCount)}</span>
              </div>

              {tag.masteryScore != null && (
                <>
                  <div className="drawer-bar-track">
                    <div
                      className={`drawer-bar-fill tone-${tone}`}
                      style={{ width: `${Math.min(100, Math.max(0, Number(tag.masteryScore)))}%` }}
                    />
                  </div>
                  <div className="score-footnotes">
                    <span>Đã đánh giá trên {tag.evidenceCount} cụm câu hỏi</span>
                    {tag.deficitPercentage != null && tag.deficitPercentage > 0 ? (
                      <strong className="text-deficit">Cần củng cố thêm {formatRoadmapPercent(tag.deficitPercentage)}%</strong>
                    ) : (
                      <strong className="text-mastered">✓ Đã đạt 100%</strong>
                    )}
                  </div>
                </>
              )}
            </div>

            <div className="drawer-section">
              <h5>Phân bố câu hỏi theo trọng số độ khó (50 / 35 / 15)</h5>
              <div className="tier-grid">
                <div className="tier-box is-easy">
                  <div className="tier-name">Dễ (50%)</div>
                  <div className="tier-val">{tag.easyCount ?? 0} câu</div>
                  {tag.easyCredit != null && <small>Điểm quy đổi: {formatRoadmapPercent(tag.easyCredit)}</small>}
                </div>
                <div className="tier-box is-medium">
                  <div className="tier-name">Trung bình (35%)</div>
                  <div className="tier-val">{tag.mediumCount ?? 0} câu</div>
                  {tag.mediumCredit != null && <small>Điểm quy đổi: {formatRoadmapPercent(tag.mediumCredit)}</small>}
                </div>
                <div className="tier-box is-hard">
                  <div className="tier-name">Khó (15%)</div>
                  <div className="tier-val">{tag.hardCount ?? 0} câu</div>
                  {tag.hardCredit != null && <small>Điểm quy đổi: {formatRoadmapPercent(tag.hardCredit)}</small>}
                </div>
              </div>
            </div>

            {tag.prerequisiteTitles && tag.prerequisiteTitles.length > 0 && (
              <div className="drawer-section">
                <h5>🔗 Kiến thức nền tảng cần nắm trước</h5>
                <ul className="prereq-list">
                  {tag.prerequisiteTitles.map((title, idx) => (
                    <li key={tag.prerequisiteNodeIds[idx] ?? idx}>{title}</li>
                  ))}
                </ul>
              </div>
            )}

            <div className="drawer-section">
              <h5>📚 Bài học & Luyện tập liên quan</h5>
              {!detail.relatedLessons || detail.relatedLessons.length === 0 ? (
                <p className="empty-lessons-text">Hiện chưa có bài học đã xuất bản nào gắn trực tiếp với đơn vị kiến thức này.</p>
              ) : (
                <div className="related-lessons-list">
                  {detail.relatedLessons.map(item => {
                    const targetLink =
                      viewerRole === 'STUDENT' && item.enrolled
                        ? `/student/courses/${item.courseId}/learning/${item.lessonId}`
                        : `/courses/${item.courseId}`;
                    const actionText =
                      viewerRole === 'STUDENT'
                        ? item.enrolled
                          ? 'Vào học & luyện tập →'
                          : 'Xem khóa học →'
                        : item.enrolled
                          ? 'Con đã đăng ký · Xem khóa học →'
                          : 'Xem & đăng ký cho con →';

                    return (
                      <div key={`${item.courseId}-${item.lessonId}`} className="related-lesson-card">
                        <div className="lesson-info">
                          <span className="course-badge">{item.systemCourse ? 'Khóa học LUMI' : 'Khóa học Giáo viên'}</span>
                          <strong>{item.lessonTitle}</strong>
                          <small>{item.courseTitle}</small>
                        </div>
                        <Link to={targetLink} className="roadmap-btn is-primary is-sm" onClick={onClose}>
                          {actionText}
                        </Link>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          </div>
        )}
      </Offcanvas.Body>
    </Offcanvas>
  );
};

export default TagDetailDrawer;
