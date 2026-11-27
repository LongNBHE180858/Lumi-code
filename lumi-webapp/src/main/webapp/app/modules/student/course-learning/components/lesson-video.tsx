import React, { useEffect, useRef, useState } from 'react';
import { useLessonMedia } from '../use-lesson-media';
import type { LearningLesson, PositionUpdate } from '../course-learning.model';
export default function LessonVideo({
  courseId,
  lesson,
  initialPosition,
  onPosition,
  registerCapture,
}: {
  courseId: number;
  lesson: LearningLesson;
  initialPosition: number;
  onPosition: (position: PositionUpdate) => void;
  registerCapture: (capture: (() => void) | null) => void;
}) {
  const media = useLessonMedia(courseId, lesson.id, 'VIDEO', null);
  const currentTimeRef = useRef(initialPosition);
  const lastSavedAtRef = useRef(0);
  const restoringRef = useRef(true);
  const playerRef = useRef<HTMLVideoElement>(null);
  const [failedUrl, setFailedUrl] = useState<string | null>(null);
  const [restoreError, setRestoreError] = useState(false);
  useEffect(() => {
    if (!media.data) return;
    const timer = setTimeout(() => {
      if (restoringRef.current) setRestoreError(true);
    }, 5000);
    return () => clearTimeout(timer);
  }, [media.data?.url]);
  const changed = media.data && media.data.contentRevision !== lesson.video?.contentRevision;
  const save = (video: HTMLVideoElement) => {
    if (!lesson.video || video.readyState < 1 || changed || restoringRef.current) return;
    currentTimeRef.current = video.currentTime;
    onPosition({
      contentType: 'VIDEO',
      positionSeconds: Number(video.currentTime.toFixed(2)),
      contentRevision: lesson.video.contentRevision,
    });
    lastSavedAtRef.current = Date.now();
  };
  const captureRef = useRef(save);
  captureRef.current = save;
  useEffect(() => {
    const snapshot = () => {
      if (playerRef.current) {
        playerRef.current.pause();
        captureRef.current(playerRef.current);
      }
    };
    registerCapture(snapshot);
    const hide = () => {
      if (document.visibilityState === 'hidden' && playerRef.current) captureRef.current(playerRef.current);
    };
    document.addEventListener('visibilitychange', hide);
    return () => {
      registerCapture(null);
      document.removeEventListener('visibilitychange', hide);
    };
  }, [registerCapture]);
  if (media.error || changed || (media.data && failedUrl === media.data.url))
    return (
      <div className="learning-feedback" role="alert">
        <p>{changed ? 'Video đã thay đổi. Hãy tải lại bài học.' : media.error || 'Chưa phát được video. Vui lòng thử lại.'}</p>
        <button
          type="button"
          className="learning-button"
          onClick={() => {
            setFailedUrl(null);
            media.renew();
          }}
        >
          Tải lại video
        </button>
      </div>
    );
  return (
    <div className="lesson-video">
      {media.data ? (
        <>
          <video
            ref={playerRef}
            controls
            playsInline
            preload="metadata"
            src={media.data.url}
            aria-label={lesson.video?.title || lesson.title}
            onLoadedMetadata={event => {
              const video = event.currentTarget;
              setRestoreError(false);
              restoringRef.current = true;
              const duration = Number.isFinite(video.duration) ? video.duration : lesson.video?.durationSeconds;
              const target = Math.max(0, duration == null ? currentTimeRef.current : Math.min(currentTimeRef.current, duration));
              currentTimeRef.current = target;
              if (target > 0) video.currentTime = target;
              else {
                restoringRef.current = false;
                save(video);
              }
            }}
            onCanPlay={event => {
              if (restoringRef.current && Math.abs(event.currentTarget.currentTime - currentTimeRef.current) > 0.1) {
                event.currentTarget.currentTime = currentTimeRef.current;
              }
            }}
            onTimeUpdate={event => {
              if (restoringRef.current || event.currentTarget.readyState < 1) return;
              currentTimeRef.current = event.currentTarget.currentTime;
              if (Date.now() - lastSavedAtRef.current >= 10000) save(event.currentTarget);
            }}
            onPause={event => save(event.currentTarget)}
            onSeeked={event => {
              if (restoringRef.current && Math.abs(event.currentTarget.currentTime - currentTimeRef.current) > 0.1) return;
              restoringRef.current = false;
              setRestoreError(false);
              save(event.currentTarget);
            }}
            onEnded={event => save(event.currentTarget)}
            onError={() => setFailedUrl(media.data!.url)}
          >
            Trình duyệt của bạn chưa hỗ trợ phát video.
          </video>
          {restoreError && (
            <div className="learning-save-error" role="alert">
              <p>Chưa khôi phục được vị trí video. Bạn có thể thử tải lại hoặc chọn xem từ đầu.</p>
              <button type="button" className="learning-button" onClick={media.renew}>
                Tải lại video
              </button>
              <button
                type="button"
                className="learning-button"
                onClick={() => {
                  restoringRef.current = false;
                  currentTimeRef.current = 0;
                  setRestoreError(false);
                  if (playerRef.current) {
                    playerRef.current.currentTime = 0;
                    save(playerRef.current);
                  }
                }}
              >
                Xem từ đầu
              </button>
            </div>
          )}
          <label className="lesson-video-speed">
            Tốc độ phát
            <select
              aria-label="Tốc độ phát video"
              defaultValue="1"
              onChange={event => {
                const video = event.currentTarget.closest('.lesson-video')?.querySelector('video');
                if (video) video.playbackRate = Number(event.target.value);
              }}
            >
              {[0.5, 0.75, 1, 1.25, 1.5, 2].map(rate => (
                <option key={rate} value={rate}>
                  {rate}×
                </option>
              ))}
            </select>
          </label>
          <p className="lesson-media-caption">Vị trí xem được lưu tự động. Xem hết video không tự hoàn thành bài.</p>
        </>
      ) : (
        <p className="learning-feedback" role="status">
          Đang tải video…
        </p>
      )}
    </div>
  );
}
