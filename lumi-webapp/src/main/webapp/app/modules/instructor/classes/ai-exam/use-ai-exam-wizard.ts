import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { classroomError } from 'app/shared/util/classroom-api';
import { generateAiExam, getAiExamSources } from './ai-exam.api';
import { AI_EXAM_LEVELS as levels } from './ai-exam.model';
import type { AiExamReview, AiSources } from './ai-exam.model';

const localDateTime = (date: Date): string => new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);

export const useAiExamWizard = (classId: number, onCreated: (review: AiExamReview) => void) => {
  const [sources, setSources] = useState<AiSources | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [generating, setGenerating] = useState(false);

  const [sourceType, setSourceType] = useState<'BOOK' | 'UPLOAD'>('BOOK');
  const [documentId, setDocumentId] = useState<number | null>(null);
  const [unitKeys, setUnitKeys] = useState<string[]>([]);
  const [file, setFile] = useState<File | null>(null);
  const [counts, setCounts] = useState<Record<number, number>>({ 1: 4, 2: 3, 3: 3, 4: 0 });

  const [title, setTitle] = useState('');
  const [materialId, setMaterialId] = useState<number | null>(null);
  const [assignedStudentId, setAssignedStudentId] = useState<number | null>(null);
  const [durationMinutes, setDurationMinutes] = useState(15);
  const [passScore, setPassScore] = useState(60);
  const [assessmentType, setAssessmentType] = useState<'EXAM' | 'PRACTICE'>('EXAM');
  const [maxAttempt, setMaxAttempt] = useState(1);
  const [resultReleaseMode, setResultReleaseMode] = useState<'IMMEDIATE' | 'AFTER_CLOSE'>('IMMEDIATE');
  const [answerReleaseMode, setAnswerReleaseMode] = useState<'AFTER_SUBMIT' | 'AFTER_CLOSE' | 'NEVER'>('AFTER_SUBMIT');
  const [shuffleQuestions, setShuffleQuestions] = useState(false);
  const [openAt, setOpenAt] = useState(() => localDateTime(new Date()));
  const [closesAt, setClosesAt] = useState(() => localDateTime(new Date(Date.now() + 7 * 24 * 60 * 60 * 1000)));

  useEffect(() => {
    let active = true;
    void getAiExamSources(classId)
      .then(value => {
        if (!active) return;
        setSources(value);
        setDocumentId(value.books[0]?.documentId ?? null);
      })
      .catch((cause: unknown) => active && setError(classroomError(cause)));
    return () => {
      active = false;
    };
  }, [classId]);

  const book = sources?.books.find(item => item.documentId === documentId);
  const total = Object.values(counts).reduce((sum, count) => sum + count, 0);
  const maxQuestions = sources?.maxQuestions ?? 30;

  const toggleUnit = (key: string) =>
    setUnitKeys(current => (current.includes(key) ? current.filter(item => item !== key) : [...current, key]));

  const validate = (): string | null => {
    if (!title.trim()) return 'Vui lòng nhập tên bài kiểm tra.';
    if (sourceType === 'BOOK' && (documentId == null || unitKeys.length === 0)) return 'Vui lòng chọn ít nhất một bài.';
    if (sourceType === 'UPLOAD' && !file) return 'Vui lòng chọn file tài liệu.';
    if (sourceType === 'UPLOAD' && file && file.size > 10 * 1024 * 1024) return 'File không được vượt quá 10 MB.';
    if (total < 1 || total > maxQuestions) return `Tổng số câu phải từ 1 đến ${maxQuestions}.`;
    if (!Number.isInteger(durationMinutes) || durationMinutes < 5 || durationMinutes > 180)
      return 'Thời gian làm bài phải từ 5 đến 180 phút.';
    if (!(passScore >= 50 && passScore <= 100)) return 'Điểm đạt phải từ 50 đến 100%.';
    if (assessmentType === 'EXAM' && (!Number.isInteger(maxAttempt) || maxAttempt < 1 || maxAttempt > 10))
      return 'Số lượt làm phải từ 1 đến 10.';
    const opens = new Date(openAt).getTime();
    const closes = new Date(closesAt).getTime();
    if (!Number.isFinite(opens) || !Number.isFinite(closes) || opens >= closes) return 'Giờ đóng đề phải sau giờ mở đề.';
    if (closes <= Date.now()) return 'Giờ đóng đề phải ở tương lai.';
    return null;
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const invalid = validate();
    setError(invalid);
    if (invalid) return;
    setGenerating(true);
    try {
      onCreated(
        await generateAiExam(
          classId,
          {
            sourceType,
            documentId: sourceType === 'BOOK' ? documentId : null,
            unitKeys: sourceType === 'BOOK' ? unitKeys : [],
            totalQuestions: total,
            blueprint: levels
              .filter(level => counts[level.difficulty] > 0)
              .map(level => ({
                difficulty: level.difficulty,
                count: counts[level.difficulty],
              })),
            title: title.trim(),
            durationMinutes,
            passScore,
            assignedStudentId,
            materialId,
            assessmentType,
            maxAttempt: assessmentType === 'PRACTICE' ? null : maxAttempt,
            resultReleaseMode,
            answerReleaseMode,
            shuffleQuestions,
            openAt: new Date(openAt).toISOString(),
            closesAt: new Date(closesAt).toISOString(),
          },
          sourceType === 'UPLOAD' ? file : null,
        ),
      );
    } catch (cause) {
      setError(classroomError(cause));
    } finally {
      setGenerating(false);
    }
  };

  return {
    sources,
    error,
    generating,
    sourceType,
    setSourceType,
    documentId,
    setDocumentId,
    unitKeys,
    setUnitKeys,
    setFile,
    counts,
    setCounts,
    title,
    setTitle,
    materialId,
    setMaterialId,
    assignedStudentId,
    setAssignedStudentId,
    durationMinutes,
    setDurationMinutes,
    passScore,
    setPassScore,
    assessmentType,
    setAssessmentType,
    maxAttempt,
    setMaxAttempt,
    resultReleaseMode,
    setResultReleaseMode,
    answerReleaseMode,
    setAnswerReleaseMode,
    shuffleQuestions,
    setShuffleQuestions,
    openAt,
    setOpenAt,
    closesAt,
    setClosesAt,
    book,
    total,
    maxQuestions,
    toggleUnit,
    submit,
  };
};
