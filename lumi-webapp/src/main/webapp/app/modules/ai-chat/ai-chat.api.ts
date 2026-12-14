import axios from 'axios';

/** Khớp @Size trên ChatRequest.question ở backend. */
export const MAX_QUESTION_CHARACTERS = 20000;

export interface Citation {
  sourceNumber: number;
  documentId: number;
  chunkId: number;
  documentTitle: string;
  pageNumber?: number;
  printedPageNumber?: number;
}

/** Ưu tiên số trang in trên sách; lịch sử cũ chỉ có số trang PDF. */
export const citationPage = (source: Citation) =>
  source.printedPageNumber != null
    ? ` · Trang ${source.printedPageNumber}`
    : source.pageNumber != null
      ? ` · Trang PDF ${source.pageNumber}`
      : '';
export interface ChatMessage {
  id: number;
  senderRole: string;
  content: string;
  generationStatus?: GenerationStatus;
  citations: Citation[];
  createdAt?: string;
}
export type GenerationStatus = 'NOT_APPLICABLE' | 'ANSWERED' | 'SOCIAL' | 'CLARIFICATION' | 'INSUFFICIENT_CONTEXT';
interface SentMessage {
  conversationId: number;
  userMessageId: number;
  assistantMessageId: number;
  result: { status: GenerationStatus; answer: string; citations: Citation[] };
}
export const createConversation = async (lessonId?: number) =>
  (await axios.post<{ conversationId: number }>('api/ai/conversations', lessonId == null ? {} : { lessonId })).data;
export const getHistory = async (id: number, signal?: AbortSignal) =>
  (await axios.get<ChatMessage[]>(`api/ai/conversations/${id}/messages`, { signal })).data;
export const getLatestLessonConversation = async (lessonId: number, signal?: AbortSignal) => {
  const response = await axios.get<{ conversationId: number }>('api/ai/conversations/latest', { params: { lessonId }, signal });
  return response.status === 204 ? null : response.data;
};
export const sendQuestion = async (id: number, question: string) =>
  (await axios.post<SentMessage>(`api/ai/conversations/${id}/messages`, { question })).data;
