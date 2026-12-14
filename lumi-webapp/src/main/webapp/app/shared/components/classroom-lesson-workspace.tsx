import { getLessonActivity, saveLessonActivity, type LessonActivity } from 'app/shared/util/class-activity-api';
import React, { useEffect, useRef, useState } from 'react';
import axios from 'axios';
import { getDocument, GlobalWorkerOptions, type PDFDocumentProxy } from 'pdfjs-dist';
import workerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import { classroomError, getClassMaterialAccess, summarizeClassMaterial, type ClassroomMaterial } from 'app/shared/util/classroom-api';
import type { ExamResult, ExamSummary } from 'app/shared/util/class-exam-api';

GlobalWorkerOptions.workerSrc = workerUrl;

interface ClassroomLessonWorkspaceProps {
  classId: number;
  lessons: ClassroomMaterial[];
  lessonPractices: ExamSummary[];
  practiceError?: string | null;
  mode: 'student' | 'instructor';
  practiceResults?: Record<number, ExamResult[] | null>;
  onStartPractice?: (examId: number) => void;
  onViewPracticeResult?: (examId: number, attemptId: number) => void;
  onCreatePractice?: (materialId: number) => void;
  onMoveLesson?: (index: number, offset: number) => void;
  onEditLesson?: (lesson: ClassroomMaterial) => void;
  onDeleteLesson?: (lesson: ClassroomMaterial) => void;
  savingOrder?: boolean;
}

const formatPracticeStatus = (exam: ExamSummary) => {
  if (exam.inProgressAttemptId != null) return 'Đang làm';
  return (
    {
      AVAILABLE: 'Có thể làm',
      ACTIVE: 'Có thể làm',
      UPCOMING: 'Sắp mở',
      COMPLETED: 'Đã hết lượt',
      CLOSED: 'Đã đóng',
      ARCHIVED: 'Đã lưu trữ',
    }[exam.status] ?? exam.status
  );
};

export const ClassroomLessonWorkspace: React.FC<ClassroomLessonWorkspaceProps> = ({
  classId,
  lessons,
  lessonPractices,
  practiceError,
  mode,
  practiceResults = {},
  onStartPractice,
  onViewPracticeResult,
  onCreatePractice,
  onMoveLesson,
  onEditLesson,
  onDeleteLesson,
  savingOrder = false,
}) => {
  const [selectedLessonId, setSelectedLessonId] = useState<number | null>(() => lessons[0]?.id ?? null);
  const [activeTab, setActiveTab] = useState<'PDF' | 'VIDEO' | 'PRACTICE'>('PDF');
  const [sourceUrl, setSourceUrl] = useState<string | null>(null);
  const [loadingMedia, setLoadingMedia] = useState(false);
  const [mediaError, setMediaError] = useState<string | null>(null);
  const [reloadTick, setReloadTick] = useState(0);

  // PDF viewer state (matching course-learning LessonPdf)
  const pdfRootRef = useRef<HTMLDivElement>(null);
  const pdfViewportRef = useRef<HTMLDivElement>(null);
  const pdfCanvasRef = useRef<HTMLCanvasElement>(null);
  const [pdfDoc, setPdfDoc] = useState<PDFDocumentProxy | null>(null);
  const [pdfPage, setPdfPage] = useState(1);
  const [pageInput, setPageInput] = useState('1');
  const [zoom, setZoom] = useState(1);
  const [viewportWidth, setViewportWidth] = useState(720);
  const [renderingPdf, setRenderingPdf] = useState(false);
  const [pdfFallbackIframe, setPdfFallbackIframe] = useState(false);
  const [fullscreenError, setFullscreenError] = useState(false);
  const [aiSummaryText, setAiSummaryText] = useState<string | null>(null);
  const [showAiSummary, setShowAiSummary] = useState(false);
  const [loadingAiSummary, setLoadingAiSummary] = useState(false);
  const [aiSummaryError, setAiSummaryError] = useState<string | null>(null);

  useEffect(() => {
    if (!lessons.length) {
      setSelectedLessonId(null);
      return;
    }
    if (!selectedLessonId || !lessons.some(item => item.id === selectedLessonId)) {
      setSelectedLessonId(lessons[0].id);
    }
  }, [lessons, selectedLessonId]);

  const [activity, setActivity] = useState<Record<number, LessonActivity>>({});
  const [activityError, setActivityError] = useState<string | null>(null);
  const [activityReady, setActivityReady] = useState(false);
  const activityRef = useRef<Record<number, LessonActivity>>({});
  const writeQueue = useRef(Promise.resolve());
  const lastVideoSave = useRef(0);
  const videoRef = useRef<HTMLVideoElement>(null);

  useEffect(() => {
    if (mode !== 'student') return;
    let active = true;
    setActivityReady(false);
    void getLessonActivity(classId)
      .then(items => {
        if (!active) return;
        activityRef.current = Object.fromEntries(items.map(item => [item.materialId, item]));
        setActivity(activityRef.current);
        setActivityReady(true);
      })
      .catch(cause => active && setActivityError(classroomError(cause)));
    return () => {
      active = false;
    };
  }, [classId, mode]);

  const currentIndex = lessons.findIndex(item => item.id === selectedLessonId);
  const currentLesson = currentIndex >= 0 ? lessons[currentIndex] : (lessons[0] ?? null);
  const hasPdf = currentLesson ? currentLesson.fileType === 'PDF' || currentLesson.fileType === 'BOTH' : false;
  const hasVideo = currentLesson
    ? currentLesson.fileType === 'VIDEO' || currentLesson.fileType === 'BOTH' || Boolean(currentLesson.videoUrl)
    : false;
  const linkedPractices = currentLesson ? lessonPractices.filter(exam => exam.materialId === currentLesson.id) : [];

  useEffect(() => {
    setActiveTab(hasPdf ? 'PDF' : hasVideo ? 'VIDEO' : 'PRACTICE');
    setPdfPage(currentLesson ? (activityRef.current[currentLesson.id]?.pdfPage ?? 1) : 1);
    lastVideoSave.current = 0;
    setPageInput('1');
    setZoom(1);
    setPdfFallbackIframe(false);
    setFullscreenError(false);
    setAiSummaryText(currentLesson?.aiSummary ?? null);
    setShowAiSummary(false);
    setAiSummaryError(null);
  }, [currentLesson?.id, currentLesson?.aiSummary, hasPdf, hasVideo]);

  // Load material access URL whenever currentLesson or active media tab changes
  useEffect(() => {
    if (!currentLesson || activeTab === 'PRACTICE') {
      setSourceUrl(null);
      setMediaError(null);
      return;
    }
    let active = true;
    let createdBlobUrl: string | null = null;
    setLoadingMedia(true);
    setMediaError(null);
    setSourceUrl(null);
    setPdfDoc(null);
    setPdfFallbackIframe(false);

    const mediaQuery = activeTab === 'VIDEO' && hasPdf ? 'VIDEO' : undefined;
    const accessPromise = mediaQuery
      ? getClassMaterialAccess(classId, currentLesson.id, mediaQuery)
      : getClassMaterialAccess(classId, currentLesson.id);
    void accessPromise
      .then(async access => {
        if (!active) return;
        if (access.url.startsWith('/api/')) {
          const blob = (await axios.get<Blob>(access.url, { responseType: 'blob' })).data;
          if (!active) return;
          createdBlobUrl = URL.createObjectURL(blob);
          setSourceUrl(createdBlobUrl);
        } else {
          setSourceUrl(access.url);
        }
      })
      .catch(cause => {
        if (active) setMediaError(classroomError(cause));
      })
      .finally(() => {
        if (active) setLoadingMedia(false);
      });

    return () => {
      active = false;
      if (createdBlobUrl) URL.revokeObjectURL(createdBlobUrl);
    };
  }, [classId, currentLesson?.id, activeTab, hasPdf, reloadTick]);

  // Observe PDF viewport width
  useEffect(() => {
    const el = pdfViewportRef.current;
    if (!el) return;
    setViewportWidth(Math.max(240, el.clientWidth - 52));
    if (typeof ResizeObserver === 'undefined') return;
    const observer = new ResizeObserver(entries => setViewportWidth(Math.max(240, entries[0].contentRect.width - 52)));
    observer.observe(el);
    return () => observer.disconnect();
  }, [currentLesson?.id, activeTab, loadingMedia, sourceUrl]);

  // Load PDF document via pdfjs-dist
  useEffect(() => {
    if (!sourceUrl || activeTab !== 'PDF') {
      setPdfDoc(null);
      return;
    }
    if (sourceUrl === 'about:blank') {
      setPdfFallbackIframe(true);
      setPdfDoc(null);
      return;
    }
    let active = true;
    setRenderingPdf(true);
    const task = getDocument({
      url: sourceUrl,
      cMapUrl: new URL('pdfjs/cmaps/', document.baseURI).href,
      cMapPacked: true,
      standardFontDataUrl: new URL('pdfjs/standard_fonts/', document.baseURI).href,
      wasmUrl: new URL('pdfjs/wasm/', document.baseURI).href,
    });
    void task.promise
      .then(doc => {
        if (!active) return;
        setPdfPage(prev => Math.min(Math.max(1, prev), doc.numPages));
        setPdfDoc(doc);
        setPdfFallbackIframe(false);
      })
      .catch(() => {
        if (active) {
          setPdfFallbackIframe(true);
          setRenderingPdf(false);
        }
      });
    return () => {
      active = false;
      void task.destroy();
    };
  }, [sourceUrl, activeTab]);

  // Render current PDF page onto canvas
  useEffect(() => {
    setPageInput(String(pdfPage));
    if (!pdfDoc || !pdfCanvasRef.current || activeTab !== 'PDF') return;
    let active = true;
    let renderTask: ReturnType<Awaited<ReturnType<PDFDocumentProxy['getPage']>>['render']> | null = null;
    setRenderingPdf(true);
    const draw = async () => {
      const pageObj = await pdfDoc.getPage(pdfPage);
      if (!active || !pdfCanvasRef.current) return;
      const baseScale = viewportWidth / pageObj.getViewport({ scale: 1 }).width;
      const scale = Math.max(0.5, baseScale) * zoom;
      const view = pageObj.getViewport({ scale });
      const canvas = pdfCanvasRef.current;
      const pixelRatio = Math.min(window.devicePixelRatio || 1, 2);
      canvas.width = Math.floor(view.width * pixelRatio);
      canvas.height = Math.floor(view.height * pixelRatio);
      canvas.style.width = `${Math.floor(view.width)}px`;
      canvas.style.height = `${Math.floor(view.height)}px`;
      renderTask = pageObj.render({
        canvas,
        viewport: view,
        transform: pixelRatio === 1 ? undefined : [pixelRatio, 0, 0, pixelRatio, 0, 0],
      });
      await renderTask.promise;
      if (active) setRenderingPdf(false);
    };
    void draw().catch(cause => {
      if (active && cause?.name !== 'RenderingCancelledException') {
        setPdfFallbackIframe(true);
        setRenderingPdf(false);
      }
    });
    return () => {
      active = false;
      renderTask?.cancel();
    };
  }, [pdfDoc, pdfPage, zoom, viewportWidth, activeTab]);

  useEffect(() => {
    if (!currentLesson || !activityReady) return;
    const restored = activityRef.current[currentLesson.id]?.pdfPage ?? 1;
    setPdfPage(pdfDoc ? Math.min(restored, pdfDoc.numPages) : restored);
    const player = videoRef.current;
    const position = activityRef.current[currentLesson.id]?.videoSecond ?? 0;
    if (player && player.paused && !player.currentTime && position > 0 && position < player.duration - 2) player.currentTime = position;
  }, [activityReady, currentLesson?.id]);

  const recordActivity = (media: 'PDF' | 'VIDEO', position: number, completed = false) => {
    if (!currentLesson || mode !== 'student' || !activityReady) return;
    const materialId = currentLesson.id;
    writeQueue.current = writeQueue.current.then(async () => {
      try {
        await saveLessonActivity(classId, materialId, media, position, completed);
        const previous = activityRef.current[materialId] ?? {
          materialId,
          pdfPage: null,
          videoSecond: null,
          pdfCompleted: false,
          videoCompleted: false,
        };
        const next =
          media === 'PDF'
            ? { ...previous, pdfPage: position, pdfCompleted: previous.pdfCompleted || completed }
            : { ...previous, videoSecond: position, videoCompleted: previous.videoCompleted || completed };
        activityRef.current = { ...activityRef.current, [materialId]: next };
        setActivity(activityRef.current);
        setActivityError(null);
      } catch (cause) {
        setActivityError(classroomError(cause));
      }
    });
  };

  const recordVideo = (video: HTMLVideoElement, completed = false) => {
    if (!Number.isFinite(video.currentTime)) return;
    lastVideoSave.current = Date.now();
    recordActivity('VIDEO', Math.floor(video.currentTime), completed);
  };

  const changePage = (next: number) => {
    if (!pdfDoc || !Number.isFinite(next)) return;
    const page = Math.max(1, Math.min(pdfDoc.numPages, Math.trunc(next)));
    setPdfPage(page);
    if (page !== pdfPage) recordActivity('PDF', page);
  };

  const toggleFullscreen = async () => {
    try {
      if (document.fullscreenElement) await document.exitFullscreen();
      else await pdfRootRef.current?.requestFullscreen();
    } catch {
      setFullscreenError(true);
    }
  };

  // const handleSummarizeAi = async () => {
  //   if (!currentLesson) return;
  //   setShowAiSummary(true);
  //   if (aiSummaryText && !aiSummaryError) return;
  //   setLoadingAiSummary(true);
  //   setAiSummaryError(null);
  //   try {
  //     const summary = await summarizeClassMaterial(classId, currentLesson.id);
  //     setAiSummaryText(summary);
  //   } catch (cause) {
  //     setAiSummaryError(classroomError(cause));
  //   } finally {
  //     setLoadingAiSummary(false);
  //   }
  // };

  if (!currentLesson) {
    return (
      <div className="classroom-lesson-empty">
        <p>
          {mode === 'instructor'
            ? 'Chưa có bài học nào trong lớp. Hãy đăng bài học đầu tiên ở khung bên trên.'
            : 'Giáo viên chưa đăng bài học nào trong lớp.'}
        </p>
      </div>
    );
  }

  return (
    <div className="classroom-learning-workspace">
      <div className="classroom-learning-main">
        <header className="classroom-learning-header">
          <div className="classroom-learning-header-top">
            <div className="classroom-learning-meta">
              <span className={`classroom-learning-badge${hasVideo && !hasPdf ? ' is-video' : ' is-pdf'}`}>
                {hasPdf && hasVideo ? 'PDF / Slide + Video' : hasVideo ? 'Video bài giảng' : 'Tài liệu / Slide PDF'}
              </span>
              <span className="classroom-learning-step">
                Bài {currentIndex + 1} trên {lessons.length}
              </span>
            </div>
            {mode === 'instructor' && (onEditLesson || onDeleteLesson) && (
              <div className="classroom-learning-header-actions">
                {onEditLesson && (
                  <button type="button" className="classroom-secondary-action" onClick={() => onEditLesson(currentLesson)}>
                    Sửa bài học
                  </button>
                )}
                {onDeleteLesson && (
                  <button type="button" className="classroom-outline-button" onClick={() => onDeleteLesson(currentLesson)}>
                    Xóa bài học
                  </button>
                )}
              </div>
            )}
          </div>
          <h3>{currentLesson.title}</h3>
          {currentLesson.description && <p className="classroom-lesson-description">{currentLesson.description}</p>}
        </header>

        <div className="classroom-learning-tabs" role="tablist" aria-label="Nội dung bài học">
          {hasPdf && (
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'PDF'}
              className={activeTab === 'PDF' ? 'is-active' : ''}
              onClick={() => setActiveTab('PDF')}
            >
              Lý thuyết (PDF / Slide)
            </button>
          )}
          {hasVideo && (
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'VIDEO'}
              className={activeTab === 'VIDEO' ? 'is-active' : ''}
              onClick={() => setActiveTab('VIDEO')}
            >
              Video bài giảng
            </button>
          )}
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'PRACTICE'}
            className={activeTab === 'PRACTICE' ? 'is-active' : ''}
            onClick={() => setActiveTab('PRACTICE')}
          >
            Bài tập đi cùng ({linkedPractices.length})
          </button>
        </div>

        <div className="classroom-learning-stage" role="tabpanel">
          {activeTab !== 'PRACTICE' ? (
            mediaError ? (
              <div className="classroom-learning-feedback" role="alert">
                <p>{mediaError}</p>
                {mode === 'student' && (
                  <button type="button" className="classroom-secondary-action" onClick={() => setReloadTick(v => v + 1)}>
                    Tải lại nội dung
                  </button>
                )}
              </div>
            ) : loadingMedia ? (
              <div className="classroom-learning-feedback" role="status">
                <p>Đang tải nội dung bài học...</p>
              </div>
            ) : activeTab === 'VIDEO' ? (
              <div className="classroom-lesson-video-box">
                {activity[currentLesson.id]?.videoCompleted && <p className="classroom-soft-note">Đã xem hết video</p>}
                {activityError && (
                  <p className="classroom-error" role="alert">
                    {activityError}
                  </p>
                )}
                {sourceUrl && (
                  <video
                    ref={videoRef}
                    key={sourceUrl}
                    src={sourceUrl}
                    controls
                    playsInline
                    preload="metadata"
                    onLoadedMetadata={event => {
                      const player = event.currentTarget;
                      const position = activityRef.current[currentLesson.id]?.videoSecond ?? 0;
                      if (position > 0 && position < player.duration - 2) player.currentTime = position;
                    }}
                    onTimeUpdate={event => {
                      if (!event.currentTarget.paused && Date.now() - lastVideoSave.current >= 10_000) recordVideo(event.currentTarget);
                    }}
                    onPause={event => recordVideo(event.currentTarget)}
                    onEnded={event => recordVideo(event.currentTarget, true)}
                    aria-label={currentLesson.title}
                    onError={() => setMediaError('Không phát được video. Hãy thử tải lại nội dung.')}
                  />
                )}
              </div>
            ) : (
              <div className="classroom-lesson-pdf" ref={pdfRootRef}>
                {activityError && (
                  <p className="classroom-error" role="alert">
                    {activityError}
                  </p>
                )}
                <div className="classroom-lesson-pdf-toolbar">
                  <div className="classroom-lesson-pdf-title">
                    <span>Tài liệu bài học</span>
                    <strong>{currentLesson.title}</strong>
                  </div>
                  {!pdfFallbackIframe && (
                    <>
                      <div className="classroom-lesson-page-controls">
                        <button
                          type="button"
                          aria-label="Trang PDF trước"
                          disabled={!pdfDoc || pdfPage <= 1}
                          onClick={() => changePage(pdfPage - 1)}
                        >
                          ‹
                        </button>
                        <input
                          aria-label="Trang PDF"
                          type="number"
                          min={1}
                          max={pdfDoc?.numPages ?? 1}
                          value={pageInput}
                          disabled={!pdfDoc}
                          onChange={e => setPageInput(e.target.value)}
                          onBlur={() => {
                            changePage(Number(pageInput));
                            setPageInput(String(Math.max(1, Math.min(pdfDoc?.numPages ?? 1, Number(pageInput) || 1))));
                          }}
                          onKeyDown={e => {
                            if (e.key === 'Enter') e.currentTarget.blur();
                          }}
                        />
                        <span>/ {pdfDoc?.numPages ?? '…'} trang</span>
                        <button
                          type="button"
                          aria-label="Trang PDF sau"
                          disabled={!pdfDoc || pdfPage >= pdfDoc.numPages}
                          onClick={() => changePage(pdfPage + 1)}
                        >
                          ›
                        </button>
                      </div>
                      <div className="classroom-lesson-zoom-controls">
                        <button
                          type="button"
                          aria-label="Thu nhỏ PDF"
                          disabled={zoom <= 0.5}
                          onClick={() => setZoom(v => Math.max(0.5, v - 0.25))}
                        >
                          −
                        </button>
                        <span>{Math.round(zoom * 100)}%</span>
                        <button
                          type="button"
                          aria-label="Phóng to PDF"
                          disabled={zoom >= 2}
                          onClick={() => setZoom(v => Math.min(2, v + 0.25))}
                        >
                          +
                        </button>
                      </div>
                    </>
                  )}
                  <div className="classroom-lesson-pdf-actions">
                    {mode === 'student' && activityReady && (
                      <button
                        type="button"
                        className="classroom-secondary-action"
                        disabled={(!pdfDoc && !pdfFallbackIframe) || activity[currentLesson.id]?.pdfCompleted}
                        onClick={() => recordActivity('PDF', pdfPage, true)}
                      >
                        {activity[currentLesson.id]?.pdfCompleted ? 'Đã đọc PDF' : 'Đánh dấu đã đọc'}
                      </button>
                    )}
                    {/* Tạm ẩn Tóm tắt AI và Tải lại ở màn quản lý lớp của giảng viên. */}
                    {mode === 'student' && (
                      <>
                        {/* <button
                          type="button"
                          className="btn-pill-primary"
                          disabled={loadingAiSummary}
                          onClick={() => void handleSummarizeAi()}
                        >
                          {loadingAiSummary ? 'Đang tóm tắt...' : showAiSummary ? 'Tóm tắt AI' : '✨ Tóm tắt AI'}
                        </button> */}
                        <button type="button" className="classroom-secondary-action" onClick={() => setReloadTick(v => v + 1)}>
                          Tải lại
                        </button>
                      </>
                    )}
                    <button type="button" className="classroom-secondary-action" onClick={() => void toggleFullscreen()}>
                      Toàn màn hình
                    </button>
                  </div>
                </div>
                {showAiSummary && (
                  <div className="classroom-lesson-ai-summary">
                    <div className="classroom-lesson-ai-summary-head">
                      <strong>✨ Tóm tắt bài học bằng AI</strong>
                      <div className="classroom-member-actions">
                        <button
                          type="button"
                          className="classroom-secondary-action"
                          disabled={loadingAiSummary}
                          onClick={() => {
                            setAiSummaryText(null);
                            setAiSummaryError(null);
                            setLoadingAiSummary(true);
                            void summarizeClassMaterial(classId, currentLesson.id)
                              .then(summary => setAiSummaryText(summary))
                              .catch(cause => setAiSummaryError(classroomError(cause)))
                              .finally(() => setLoadingAiSummary(false));
                          }}
                        >
                          Tạo lại
                        </button>
                        <button type="button" className="classroom-outline-button" onClick={() => setShowAiSummary(false)}>
                          Ẩn
                        </button>
                      </div>
                    </div>
                    {loadingAiSummary && <p className="classroom-soft-note">AI đang đọc và tóm tắt tài liệu PDF...</p>}
                    {aiSummaryError && (
                      <p className="classroom-error" role="alert">
                        {aiSummaryError}
                      </p>
                    )}
                    {!loadingAiSummary && !aiSummaryError && aiSummaryText && (
                      <div className="classroom-lesson-ai-summary-body">{aiSummaryText}</div>
                    )}
                  </div>
                )}
                <div className="classroom-lesson-pdf-viewport" ref={pdfViewportRef} aria-busy={renderingPdf}>
                  {pdfFallbackIframe && sourceUrl ? (
                    <iframe
                      key={sourceUrl}
                      src={sourceUrl}
                      title={currentLesson.title}
                      onError={() => setMediaError('Không mở được PDF. Hãy tải lại nội dung.')}
                    />
                  ) : (
                    <>
                      {renderingPdf && <p role="status">Đang hiển thị PDF…</p>}
                      <canvas ref={pdfCanvasRef} role="img" aria-label={`Trang ${pdfPage}: ${currentLesson.title}`} hidden={!pdfDoc} />
                    </>
                  )}
                </div>
                {fullscreenError && (
                  <p className="classroom-soft-note" role="alert">
                    Trình duyệt chưa cho phép toàn màn hình.
                  </p>
                )}
              </div>
            )
          ) : (
            <div className="classroom-lesson-practice-panel">
              {practiceError && (
                <p className="classroom-error" role="alert">
                  {practiceError}
                </p>
              )}
              <div className="classroom-lesson-practice-heading">
                <div className="classroom-lesson-practice-title">
                  <strong>Bài tập sau bài học</strong>
                  <small>Củng cố kiến thức trực tiếp cho bài "{currentLesson.title}"</small>
                </div>
                {mode === 'instructor' && onCreatePractice && (
                  <button type="button" className="btn-pill-primary" onClick={() => onCreatePractice(currentLesson.id)}>
                    + Tạo bài luyện
                  </button>
                )}
              </div>
              {linkedPractices.length === 0 ? (
                <p className="classroom-soft-note">Chưa có bài tập nào gắn với bài học này.</p>
              ) : (
                <div className="classroom-lesson-practice-list">
                  {linkedPractices.map(exam => {
                    const results = practiceResults[exam.id];
                    const latestResult = results?.reduce<ExamResult | null>(
                      (latest, item) => (!latest || Date.parse(item.submittedAt) > Date.parse(latest.submittedAt) ? item : latest),
                      null,
                    );
                    const canStart = exam.status === 'AVAILABLE' || exam.status === 'ACTIVE';
                    return (
                      <div className="classroom-lesson-practice-item" key={exam.id}>
                        <div className="classroom-lesson-practice-meta">
                          <strong>{exam.title}</strong>
                          <div className="classroom-lesson-practice-chips">
                            <span className="is-questions">{exam.questionCount} câu</span>
                            <span className="is-duration">
                              {exam.durationMinutes ? `${exam.durationMinutes} phút` : 'Không giới hạn giờ'}
                            </span>
                            <span
                              className={`is-status${exam.inProgressAttemptId != null ? ' is-in-progress' : canStart ? ' is-open' : ''}`}
                            >
                              {mode === 'instructor' ? (exam.status === 'ACTIVE' ? 'Đang mở' : 'Đã lưu trữ') : formatPracticeStatus(exam)}
                            </span>
                            {latestResult && latestResult.score != null && (
                              <span className="is-score">Điểm gần nhất: {latestResult.score}/100</span>
                            )}
                          </div>
                        </div>
                        {mode === 'student' && (
                          <div className="classroom-lesson-practice-actions">
                            {latestResult && onViewPracticeResult && (
                              <button
                                type="button"
                                className="classroom-secondary-action"
                                onClick={() => onViewPracticeResult(exam.id, latestResult.attemptId)}
                              >
                                Xem kết quả
                              </button>
                            )}
                            {onStartPractice && (
                              <button
                                type="button"
                                className="btn-pill-primary"
                                disabled={!canStart}
                                onClick={() => onStartPractice(exam.id)}
                              >
                                {exam.inProgressAttemptId != null ? 'Tiếp tục làm' : 'Bắt đầu làm'}
                              </button>
                            )}
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          )}
        </div>

        <div className="classroom-learning-nav">
          <button
            type="button"
            className="classroom-outline-button"
            disabled={currentIndex <= 0}
            onClick={() => currentIndex > 0 && setSelectedLessonId(lessons[currentIndex - 1].id)}
          >
            ← Bài trước
          </button>
          <button
            type="button"
            className="classroom-outline-button"
            disabled={currentIndex < 0 || currentIndex >= lessons.length - 1}
            onClick={() => currentIndex < lessons.length - 1 && setSelectedLessonId(lessons[currentIndex + 1].id)}
          >
            Bài tiếp theo →
          </button>
        </div>
      </div>

      <aside className="classroom-learning-sidebar" aria-label="Danh sách bài học trong lớp">
        <div className="classroom-learning-sidebar-head">
          <strong>Nội dung lớp học</strong>
          <span>{lessons.length} bài học</span>
        </div>
        <div className="classroom-learning-list">
          {lessons.map((lesson, index) => {
            const practiceCount = lessonPractices.filter(exam => exam.materialId === lesson.id).length;
            const state = activity[lesson.id];
            const completed =
              state &&
              (lesson.fileType === 'BOTH'
                ? state.pdfCompleted && state.videoCompleted
                : lesson.fileType === 'VIDEO'
                  ? state.videoCompleted
                  : state.pdfCompleted);
            const isCurrent = lesson.id === currentLesson.id;
            return (
              <div key={lesson.id} className={`classroom-learning-item${isCurrent ? ' is-current' : ''}`}>
                <button
                  type="button"
                  className="classroom-learning-item-btn"
                  aria-current={isCurrent ? 'page' : undefined}
                  onClick={() => setSelectedLessonId(lesson.id)}
                >
                  <span className="classroom-lesson-number">{String(index + 1).padStart(2, '0')}</span>
                  <span className="classroom-learning-item-text">
                    <strong>{lesson.title}</strong>
                    <small>
                      {lesson.fileType === 'BOTH' ? 'PDF + Video' : lesson.fileType === 'VIDEO' ? 'Video MP4' : 'PDF / Slide'}
                      {practiceCount > 0 ? ' · ' + practiceCount + ' bài luyện' : ''}
                      {completed ? ' · Đã hoàn thành' : ''}
                    </small>
                  </span>
                </button>
                {mode === 'instructor' && onMoveLesson && (
                  <div className="classroom-learning-item-order">
                    <button type="button" title="Đưa lên" disabled={savingOrder || index === 0} onClick={() => onMoveLesson(index, -1)}>
                      ↑
                    </button>
                    <button
                      type="button"
                      title="Đưa xuống"
                      disabled={savingOrder || index + 1 === lessons.length}
                      onClick={() => onMoveLesson(index, 1)}
                    >
                      ↓
                    </button>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </aside>
    </div>
  );
};

export default ClassroomLessonWorkspace;
