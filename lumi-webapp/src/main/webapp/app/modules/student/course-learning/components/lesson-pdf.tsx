import React, { useEffect, useRef, useState } from 'react';
import { getDocument, GlobalWorkerOptions } from 'pdfjs-dist';
import type { PDFDocumentProxy } from 'pdfjs-dist';
import workerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import { useLessonMedia } from '../use-lesson-media';
import type { PositionUpdate, TheoryMaterial } from '../course-learning.model';
GlobalWorkerOptions.workerSrc = workerUrl;

interface Props {
  courseId: number;
  lessonId: number;
  material: TheoryMaterial;
  initialPage: number;
  onPosition: (position: PositionUpdate) => void;
  materials: TheoryMaterial[];
  onMaterialChange: (id: number) => void;
  disabled: boolean;
}

export default function LessonPdf({ courseId, lessonId, material, initialPage, onPosition, materials, onMaterialChange, disabled }: Props) {
  const media = useLessonMedia(courseId, lessonId, 'MATERIAL', material.id);
  const rootRef = useRef<HTMLDivElement>(null);
  const viewportRef = useRef<HTMLDivElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const reportRef = useRef(onPosition);
  reportRef.current = onPosition;
  const reportedRef = useRef('');
  const [pdf, setPdf] = useState<PDFDocumentProxy | null>(null);
  const [page, setPage] = useState(Math.max(1, initialPage));
  const [pageInput, setPageInput] = useState(String(Math.max(1, initialPage)));
  const [zoom, setZoom] = useState(1);
  const [width, setWidth] = useState(720);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [text, setText] = useState('');
  const [fullscreenError, setFullscreenError] = useState(false);

  useEffect(() => {
    if (!viewportRef.current) return;
    const observer = new ResizeObserver(entries => setWidth(Math.max(200, entries[0].contentRect.width - 32)));
    observer.observe(viewportRef.current);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    if (!media.data) {
      setPdf(null);
      return;
    }
    if (media.data.contentRevision !== material.contentRevision) {
      setError('Tài liệu đã thay đổi. Hãy tải lại bài học.');
      setPdf(null);
      return;
    }
    setLoading(true);
    setError(null);
    setPdf(null);
    let active = true;
    const task = getDocument({
      url: media.data.url,
      cMapUrl: new URL('pdfjs/cmaps/', document.baseURI).href,
      cMapPacked: true,
      standardFontDataUrl: new URL('pdfjs/standard_fonts/', document.baseURI).href,
      wasmUrl: new URL('pdfjs/wasm/', document.baseURI).href,
    });
    void task.promise
      .then(document => {
        if (!active) return;
        setPage(previous => Math.min(previous, document.numPages));
        setPdf(document);
      })
      .catch(() => {
        if (active) {
          setError('Chưa mở được PDF. Vui lòng thử tải lại tài liệu.');
          setLoading(false);
        }
      });
    return () => {
      active = false;
      void task.destroy();
    };
  }, [media.data?.url, material.contentRevision]);

  useEffect(() => {
    setPageInput(String(page));
    if (!pdf || !canvasRef.current) return;
    let active = true;
    let render: ReturnType<Awaited<ReturnType<PDFDocumentProxy['getPage']>>['render']> | null = null;
    setLoading(true);
    const draw = async () => {
      const pdfPage = await pdf.getPage(page);
      if (!active || !canvasRef.current) return;
      const scale = Math.min(1.4, width / pdfPage.getViewport({ scale: 1 }).width) * zoom;
      const view = pdfPage.getViewport({ scale });
      const target = canvasRef.current;
      const pixelRatio = Math.min(window.devicePixelRatio || 1, 2);
      target.width = Math.floor(view.width * pixelRatio);
      target.height = Math.floor(view.height * pixelRatio);
      target.style.width = `${Math.floor(view.width)}px`;
      target.style.height = `${Math.floor(view.height)}px`;
      render = pdfPage.render({
        canvas: target,
        viewport: view,
        transform: pixelRatio === 1 ? undefined : [pixelRatio, 0, 0, pixelRatio, 0, 0],
      });
      await render.promise;
      const content = await pdfPage.getTextContent();
      if (!active) return;
      setText(content.items.map(item => ('str' in item ? item.str : '')).join(' '));
      setLoading(false);
      setError(null);
      const positionKey = `${material.contentRevision}:${page}`;
      if (material.canSavePosition && reportedRef.current !== positionKey) {
        reportedRef.current = positionKey;
        reportRef.current({ contentType: 'PDF', materialId: material.id, pageNumber: page, contentRevision: material.contentRevision });
      }
    };
    void draw().catch(cause => {
      if (active && cause?.name !== 'RenderingCancelledException') {
        setError('Chưa hiển thị được trang PDF. Hãy thử tải lại.');
        setLoading(false);
      }
    });
    return () => {
      active = false;
      render?.cancel();
    };
  }, [pdf, page, zoom, width, material]);

  const changePage = (next: number) => {
    if (!pdf || !Number.isFinite(next)) return;
    setPage(Math.max(1, Math.min(pdf.numPages, Math.trunc(next))));
  };
  const fullscreen = async () => {
    try {
      if (document.fullscreenElement) await document.exitFullscreen();
      else await rootRef.current?.requestFullscreen();
    } catch {
      setFullscreenError(true);
    }
  };

  return (
    <div className="lesson-pdf" ref={rootRef}>
      <div className="lesson-pdf-toolbar">
        <div className="learning-material-select">
          <label htmlFor="lesson-material">Tài liệu lý thuyết</label>
          <select
            id="lesson-material"
            value={material.id}
            disabled={disabled}
            onChange={event => onMaterialChange(Number(event.target.value))}
          >
            {materials.map(item => (
              <option key={item.id} value={item.id}>
                {item.title}
              </option>
            ))}
          </select>
        </div>
        <div className="lesson-page-controls">
          <button type="button" aria-label="Trang PDF trước" disabled={!pdf || page <= 1} onClick={() => changePage(page - 1)}>
            ‹
          </button>
          <input
            aria-label="Trang PDF"
            type="number"
            min={1}
            max={pdf?.numPages ?? 1}
            value={pageInput}
            disabled={!pdf}
            onChange={event => setPageInput(event.target.value)}
            onBlur={() => {
              changePage(Number(pageInput));
              setPageInput(String(Math.max(1, Math.min(pdf?.numPages ?? 1, Number(pageInput) || 1))));
            }}
            onKeyDown={event => {
              if (event.key === 'Enter') event.currentTarget.blur();
            }}
          />
          <span>/ {pdf?.numPages ?? material.pageCount ?? '…'} trang</span>
          <button type="button" aria-label="Trang PDF sau" disabled={!pdf || page >= pdf.numPages} onClick={() => changePage(page + 1)}>
            ›
          </button>
        </div>
        <div className="lesson-zoom-controls">
          <button
            type="button"
            aria-label="Thu nhỏ PDF"
            disabled={zoom <= 0.5}
            onClick={() => setZoom(value => Math.max(0.5, value - 0.25))}
          >
            −
          </button>
          <span>{Math.round(zoom * 100)}%</span>
          <button type="button" aria-label="Phóng to PDF" disabled={zoom >= 2} onClick={() => setZoom(value => Math.min(2, value + 0.25))}>
            +
          </button>
        </div>
        <button
          type="button"
          className="learning-button"
          onClick={() => {
            void fullscreen();
          }}
        >
          Toàn màn hình
        </button>
      </div>
      <div className="lesson-pdf-viewport" ref={viewportRef} aria-busy={loading}>
        {media.error || error ? (
          <div className="learning-feedback" role="alert">
            <p>{media.error || error}</p>
            <button type="button" className="learning-button" onClick={media.renew}>
              Tải lại PDF
            </button>
          </div>
        ) : (
          <>
            {loading && <p role="status">Đang tải PDF…</p>}
            <canvas ref={canvasRef} role="img" aria-label={`Trang ${page}: ${material.title}`} hidden={!pdf} />
            <p className="visually-hidden">{text}</p>
          </>
        )}
      </div>
      <p className="lesson-media-caption" aria-live="polite">
        {pdf && `Trang ${page} / ${pdf.numPages}${initialPage > 1 ? ` · Vị trí đọc đã lưu: trang ${initialPage}` : ''}`}
      </p>
      {fullscreenError && (
        <p className="lesson-media-caption" role="alert">
          Trình duyệt chưa cho phép toàn màn hình.
        </p>
      )}
    </div>
  );
}
