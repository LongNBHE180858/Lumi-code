import React, { useEffect, useRef, useState } from 'react';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import remarkMath from 'remark-math';
import rehypeKatex from 'rehype-katex';
import 'katex/dist/katex.min.css';
import { createConversation, getHistory, sendQuestion } from 'app/modules/ai-chat/ai-chat.api';
import type { ChatMessage } from 'app/modules/ai-chat/ai-chat.api';
import { learningError } from '../course-learning.api';
export default function LessonAi({ lessonId, title, lessonNumber }: { lessonId: number; title: string; lessonNumber: number }) {
  const conversationRef = useRef<number | null>(null);
  const mountedRef = useRef(true);
  const lockedRef = useRef(false);
  const feedRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);
  const [draft, setDraft] = useState('');
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [uncertain, setUncertain] = useState(false);
  const tooLong = draft.trim().split(/\s+/u).filter(Boolean).length > 3000;
  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);
  useEffect(() => {
    feedRef.current?.scrollTo({ top: feedRef.current.scrollHeight, behavior: 'smooth' });
  }, [messages, pending]);
  useEffect(() => {
    if (inputRef.current) {
      inputRef.current.style.height = 'auto';
      inputRef.current.style.height = `${Math.min(inputRef.current.scrollHeight, 115)}px`;
    }
  }, [draft]);

  const send = async () => {
    if (lockedRef.current || !draft.trim() || tooLong || uncertain) return;
    lockedRef.current = true;
    setPending(true);
    setError(null);
    const question = draft.trim();
    let sending = false;
    try {
      if (conversationRef.current == null) {
        const result = await createConversation(lessonId);
        if (!mountedRef.current) return;
        conversationRef.current = result.conversationId;
      }
      sending = true;
      const result = await sendQuestion(conversationRef.current, question);
      if (!mountedRef.current) return;
      setMessages(previous => [
        ...previous,
        { id: result.userMessageId, senderRole: 'USER', content: question, citations: [] },
        {
          id: result.assistantMessageId,
          senderRole: 'ASSISTANT',
          content: result.result.answer,
          generationStatus: result.result.status,
          citations: result.result.citations ?? [],
        },
      ]);
      setDraft('');
    } catch (cause) {
      if (mountedRef.current) {
        setError(learningError(cause));
        // A timed-out send might have reached the server; read history before allowing another send.
        setUncertain(sending);
      }
    } finally {
      lockedRef.current = false;
      if (mountedRef.current) setPending(false);
    }
  };
  const reload = async () => {
    if (conversationRef.current == null || lockedRef.current) return;
    lockedRef.current = true;
    setPending(true);
    try {
      const history = await getHistory(conversationRef.current);
      if (mountedRef.current) {
        setMessages(history);
        setUncertain(false);
        setError(null);
      }
    } catch (cause) {
      if (mountedRef.current) setError(learningError(cause));
    } finally {
      lockedRef.current = false;
      if (mountedRef.current) setPending(false);
    }
  };

  return (
    <div className="lesson-ai">
      <div className="lesson-ai-context">
        <p>Ngữ cảnh: Bài {lessonNumber}</p>
        <strong>{title}</strong>
      </div>
      <div ref={feedRef} className="lesson-ai-feed" aria-label="Hội thoại AI theo bài" aria-busy={pending} tabIndex={0}>
        {!messages.length && !pending && <p>Bạn muốn tìm hiểu thêm phần nào trong bài này?</p>}
        {messages.map(message => (
          <article key={message.id} className={message.senderRole === 'USER' ? 'lesson-ai-question' : 'lesson-ai-answer'}>
            <strong>{message.senderRole === 'USER' ? 'Bạn' : 'LUMI AI'}</strong>
            {message.generationStatus === 'INSUFFICIENT_CONTEXT' ? (
              <p>Chưa có đủ nguồn để trả lời. Bạn thử hỏi cụ thể hơn nhé.</p>
            ) : (
              <ReactMarkdown
                remarkPlugins={[remarkGfm, remarkMath]}
                rehypePlugins={[rehypeKatex]}
                skipHtml
                components={{ a: ({ children }) => <span>{children}</span>, img: () => null }}
              >
                {message.content}
              </ReactMarkdown>
            )}
            {message.citations?.length > 0 && (
              <div className="lesson-ai-sources">
                <strong>Nguồn tham khảo</strong>
                {message.citations.map(source => (
                  <p key={`${source.sourceNumber}:${source.chunkId}`}>
                    [{source.sourceNumber}] {source.documentTitle}
                    {source.pageNumber != null && ` · Trang ${source.pageNumber}`}
                  </p>
                ))}
              </div>
            )}
          </article>
        ))}
        {pending && <p role="status">Đang xử lý…</p>}
      </div>
      {error && (
        <div className="lesson-ai-error" role="alert">
          <p>{error}</p>
          {uncertain && (
            <button
              type="button"
              className="learning-button"
              disabled={pending}
              onClick={() => {
                void reload();
              }}
            >
              Kiểm tra lại hội thoại
            </button>
          )}
        </div>
      )}
      <form
        className="lesson-ai-form"
        onSubmit={event => {
          event.preventDefault();
          void send();
        }}
      >
        <textarea
          ref={inputRef}
          aria-label="Câu hỏi về bài học"
          placeholder="Nhập câu hỏi về bài này…"
          value={draft}
          disabled={pending}
          onChange={event => setDraft(event.target.value)}
          onKeyDown={event => {
            if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
              event.preventDefault();
              void send();
            }
          }}
        />
        <button type="submit" aria-label="Gửi câu hỏi" disabled={pending || !draft.trim() || tooLong || uncertain}>
          ↑
        </button>
      </form>
      {tooLong && (
        <p className="lesson-ai-error" role="alert">
          Câu hỏi không được vượt quá 3.000 từ.
        </p>
      )}
      <p className="lesson-ai-disclaimer">AI có thể mắc sai sót. Hãy đối chiếu với nguồn tham khảo.</p>
    </div>
  );
}
