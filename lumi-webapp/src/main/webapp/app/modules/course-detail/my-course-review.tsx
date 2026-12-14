import React, { useState } from 'react';

import type { MyCourseReview } from './course-detail.model';
import { useMyCourseReview } from './use-my-course-review';

const MAX_CONTENT = 2000;
const ratingLabels = ['Rất tệ', 'Chưa tốt', 'Bình thường', 'Tốt', 'Rất tốt'];

const percentLabel = (value: number) => `${Number(value.toFixed(2))}%`;

// Form tách riêng để khởi tạo lại giá trị mỗi khi đánh giá đã lưu thay đổi.
const ReviewForm = ({
  review,
  saving,
  saveError,
  onSave,
  onEdit,
}: {
  review: MyCourseReview;
  saving: boolean;
  saveError: string | null;
  onSave: (rating: number, content: string | null) => void;
  onEdit: () => void;
}) => {
  const [rating, setRating] = useState<number | null>(review.rating);
  const [content, setContent] = useState(review.content ?? '');
  const hasReview = review.rating !== null;

  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    if (rating === null || saving) return;
    onSave(rating, content.trim() || null);
  };

  return (
    <form className="course-detail-my-review-form" onSubmit={submit}>
      <fieldset>
        <legend>Bạn chấm khóa học này mấy sao?</legend>
        <div className="course-detail-star-picker">
          {[1, 2, 3, 4, 5].map(value => (
            <label key={value} className={rating !== null && value <= rating ? 'is-active' : undefined} title={ratingLabels[value - 1]}>
              <input
                type="radio"
                name="my-course-rating"
                aria-label={`${value} sao`}
                value={value}
                checked={rating === value}
                onChange={() => {
                  setRating(value);
                  onEdit();
                }}
              />
              <span aria-hidden="true">★</span>
            </label>
          ))}
          {rating !== null && <span className="course-detail-star-picker-label">{ratingLabels[rating - 1]}</span>}
        </div>
      </fieldset>
      <label className="course-detail-my-review-content">
        <span>Nhận xét (không bắt buộc)</span>
        <textarea
          value={content}
          maxLength={MAX_CONTENT}
          rows={3}
          placeholder="Chia sẻ điều em thấy hữu ích hoặc cần cải thiện…"
          onChange={event => {
            setContent(event.target.value);
            onEdit();
          }}
        />
        <small>
          {content.length}/{MAX_CONTENT}
        </small>
      </label>
      {saveError && (
        <p className="course-detail-my-review-error" role="alert">
          {saveError}
        </p>
      )}
      <button className="course-detail-my-review-submit" type="submit" disabled={rating === null || saving}>
        {saving ? 'Đang lưu…' : hasReview ? 'Cập nhật đánh giá' : 'Gửi đánh giá'}
      </button>
    </form>
  );
};

const MyCourseReviewBox = ({ courseId, onSaved }: { courseId: number; onSaved: () => void }) => {
  const { data, error, loading, saving, saveError, save, reload } = useMyCourseReview(courseId, true);
  // Nằm ngoài form vì form được dựng lại sau mỗi lần lưu.
  const [justSaved, setJustSaved] = useState(false);

  const onSave = async (rating: number, content: string | null) => {
    setJustSaved(false);
    if (await save({ rating, content })) {
      setJustSaved(true);
      onSaved();
    }
  };

  return (
    <div className="course-detail-my-review" aria-busy={loading}>
      <h3>Đánh giá của bạn</h3>
      {loading && (
        <p className="course-detail-feedback" role="status">
          Đang tải đánh giá của bạn…
        </p>
      )}
      {error && (
        <div className="course-detail-feedback" role="alert">
          <p>{error}</p>
          <button className="course-detail-text-button" type="button" onClick={reload}>
            Thử lại
          </button>
        </div>
      )}
      {data && !data.eligible && (
        <p className="course-detail-my-review-locked">
          {data.reason}
          {data.progressPercent < data.requiredPercent && (
            <span>
              Tiến độ: {percentLabel(data.progressPercent)} / {percentLabel(data.requiredPercent)}
            </span>
          )}
        </p>
      )}
      {data?.eligible && (
        <ReviewForm
          key={data.updatedAt ?? 'new'}
          review={data}
          saving={saving}
          saveError={saveError}
          onSave={(rating, content) => void onSave(rating, content)}
          onEdit={() => setJustSaved(false)}
        />
      )}
      {justSaved && (
        <p className="course-detail-my-review-success" role="status">
          Đã lưu đánh giá của bạn.
        </p>
      )}
    </div>
  );
};

export default MyCourseReviewBox;
