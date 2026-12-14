import React, { useState, useRef, useEffect, useMemo } from 'react';
import { Modal, Button, Alert, Badge, Table, Spinner, Card, Form } from 'react-bootstrap';
import { FontAwesomeIcon } from '@fortawesome/react-fontawesome';
import {
  faFileExcel,
  faUpload,
  faDownload,
  faCheckCircle,
  faTriangleExclamation,
  faFolderOpen,
  faTags,
  faXmark,
} from '@fortawesome/free-solid-svg-icons';
import * as XLSX from 'xlsx';
import { toast } from 'react-toastify';
import { useAppDispatch, useAppSelector } from 'app/config/store';
import type { IKnowledgeLinkRef } from 'app/shared/model/chapter.model';
import { ICreateQuestionInput, getCourseKnowledgeNodes } from '../../course-builder.reducer';

export interface ImportQuestionModalProps {
  show: boolean;
  courseId?: number;
  lessonKnowledgeNodeId?: number | null;
  lessonKnowledgeNodeTitle?: string | null;
  lessonKnowledgeNodes?: IKnowledgeLinkRef[];
  onClose: () => void;
  onImport: (questions: ICreateQuestionInput[]) => Promise<void>;
}

interface IParsedRow {
  rowNum: number;
  code: string;
  parentCode: string;
  knowledgeTag: string;
  difficulty: number;
  content: string;
  optA: string;
  optB: string;
  optC: string;
  optD: string;
  correct: string;
  explanation: string;
}

export const ImportQuestionModal = ({
  show,
  courseId,
  lessonKnowledgeNodeId,
  lessonKnowledgeNodeTitle,
  lessonKnowledgeNodes = [],
  onClose,
  onImport,
}: ImportQuestionModalProps) => {
  const dispatch = useAppDispatch();
  const storeCourseId = useAppSelector(state => state.courseBuilder.data?.course.id);
  const activeCourseId = courseId ?? storeCourseId;
  const knowledgeNodes = useAppSelector(state => state.courseBuilder.knowledgeNodes) || [];

  const [showAllTags, setShowAllTags] = useState(false);

  const effectiveLessonNodeIds = useMemo(() => {
    const ids = lessonKnowledgeNodes.map(n => n.id);
    if (ids.length === 0 && lessonKnowledgeNodeId != null && lessonKnowledgeNodeId > 0) {
      return [lessonKnowledgeNodeId];
    }
    return ids;
  }, [lessonKnowledgeNodes, lessonKnowledgeNodeId]);

  const effectiveLessonTitleSummary = useMemo(() => {
    if (lessonKnowledgeNodes.length > 0) return lessonKnowledgeNodes.map(n => n.title).join(', ');
    return lessonKnowledgeNodeTitle || '';
  }, [lessonKnowledgeNodes, lessonKnowledgeNodeTitle]);

  const contextNodes = useMemo(() => {
    if (effectiveLessonNodeIds.length === 0) return knowledgeNodes;
    const idSet = new Set(effectiveLessonNodeIds);
    const matched = knowledgeNodes.filter(n => idSet.has(n.id) || (n.parentNodeIds ?? []).some(pid => idSet.has(pid)));
    return matched.length > 0 ? matched : knowledgeNodes;
  }, [knowledgeNodes, effectiveLessonNodeIds]);

  const displayedKnowledgeNodes = useMemo(() => {
    if (showAllTags || effectiveLessonNodeIds.length === 0) return knowledgeNodes;
    return contextNodes;
  }, [showAllTags, effectiveLessonNodeIds, knowledgeNodes, contextNodes]);

  const [file, setFile] = useState<File | null>(null);
  const [parsing, setParsing] = useState(false);
  const [importing, setImporting] = useState(false);
  const [errors, setErrors] = useState<string[]>([]);
  const [parsedQuestions, setParsedQuestions] = useState<ICreateQuestionInput[]>([]);
  const [stats, setStats] = useState<{ totalMain: number; totalSimilar: number } | null>(null);
  const [bulkKnowledgeNodeId, setBulkKnowledgeNodeId] = useState<number | ''>('');

  const fileInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (show && activeCourseId && (!knowledgeNodes || knowledgeNodes.length === 0)) {
      dispatch(getCourseKnowledgeNodes(activeCourseId));
    }
  }, [show, activeCourseId, dispatch, knowledgeNodes.length]);

  const handleApplyBulkKnowledgeNode = (nodeId: number | '') => {
    setBulkKnowledgeNodeId(nodeId);
    if (nodeId) {
      const targetId = Number(nodeId);
      setParsedQuestions(prev =>
        prev.map(q => {
          const existing = q.knowledgeNodeIds ?? (q.knowledgeNodeId ? [q.knowledgeNodeId] : []);
          const merged = existing.includes(targetId) ? existing : [...existing, targetId];
          return {
            ...q,
            knowledgeNodeId: merged[0],
            knowledgeNodeIds: merged,
          };
        }),
      );
      toast.info(`Đã gán thêm tag kiến thức cho ${parsedQuestions.length} câu hỏi.`);
    }
  };

  const handleToggleQuestionKnowledgeNode = (qIdx: number, nodeId: number) => {
    setParsedQuestions(prev =>
      prev.map((q, idx) => {
        if (idx !== qIdx) return q;
        const current = q.knowledgeNodeIds ?? (q.knowledgeNodeId ? [q.knowledgeNodeId] : []);
        const next = current.includes(nodeId) ? current.filter(id => id !== nodeId) : [...current, nodeId];
        return {
          ...q,
          knowledgeNodeId: next[0],
          knowledgeNodeIds: next,
        };
      }),
    );
  };

  const handleDownloadTemplate = () => {
    const templateData = [
      {
        'Mã câu': 'C1',
        'Thuộc câu gốc': '',
        'Mã kiến thức': 'PT_BAC_1',
        'Độ khó (1-5)': 2,
        'Nội dung câu hỏi': 'Phương trình $2x - 6 = 0$ có nghiệm là:',
        'Phương án A': '$x = 3$',
        'Phương án B': '$x = -3$',
        'Phương án C': '$x = 6$',
        'Phương án D': '$x = 0$',
        'Đáp án đúng (A/B/C/D)': 'A',
        'Giải thích chi tiết': 'Ta có $2x = 6 \\Leftrightarrow x = 3$. Chọn đáp án A.',
      },
      {
        'Mã câu': 'C1_SIM1',
        'Thuộc câu gốc': 'C1',
        'Mã kiến thức': 'PT_BAC_1',
        'Độ khó (1-5)': 2,
        'Nội dung câu hỏi': 'Phương trình $3x - 12 = 0$ có nghiệm là:',
        'Phương án A': '$x = 4$',
        'Phương án B': '$x = -4$',
        'Phương án C': '$x = 3$',
        'Phương án D': '$x = 12$',
        'Đáp án đúng (A/B/C/D)': 'A',
        'Giải thích chi tiết': 'Ta có $3x = 12 \\Leftrightarrow x = 4$. Chọn đáp án A.',
      },
      {
        'Mã câu': 'C1_SIM2',
        'Thuộc câu gốc': 'C1',
        'Mã kiến thức': 'PT_BAC_1',
        'Độ khó (1-5)': 2,
        'Nội dung câu hỏi': 'Phương trình $5x + 10 = 0$ có nghiệm là:',
        'Phương án A': '$x = 2$',
        'Phương án B': '$x = -2$',
        'Phương án C': '$x = 5$',
        'Phương án D': '$x = -10$',
        'Đáp án đúng (A/B/C/D)': 'B',
        'Giải thích chi tiết': 'Ta có $5x = -10 \\Leftrightarrow x = -2$. Chọn đáp án B.',
      },
      {
        'Mã câu': 'C2',
        'Thuộc câu gốc': '',
        'Mã kiến thức': 'PT_BAC_2',
        'Độ khó (1-5)': 3,
        'Nội dung câu hỏi': 'Số nghiệm thực của phương trình $x^2 - 4 = 0$ là:',
        'Phương án A': '1',
        'Phương án B': '2',
        'Phương án C': '0',
        'Phương án D': 'Vô số',
        'Đáp án đúng (A/B/C/D)': 'B',
        'Giải thích chi tiết': '$x^2 = 4 \\Leftrightarrow x = 2$ hoặc $x = -2$. Có 2 nghiệm thực phân biệt.',
      },
    ];

    const worksheet = XLSX.utils.json_to_sheet(templateData);

    // Set column widths
    worksheet['!cols'] = [
      { wch: 10 }, // Mã câu
      { wch: 14 }, // Thuộc câu gốc
      { wch: 14 }, // Mã kiến thức
      { wch: 12 }, // Độ khó
      { wch: 45 }, // Nội dung câu hỏi
      { wch: 18 }, // Phương án A
      { wch: 18 }, // Phương án B
      { wch: 18 }, // Phương án C
      { wch: 18 }, // Phương án D
      { wch: 20 }, // Đáp án đúng
      { wch: 40 }, // Giải thích
    ];

    const workbook = XLSX.utils.book_new();
    XLSX.utils.book_append_sheet(workbook, worksheet, 'CauHoiLuyenTap');
    XLSX.writeFile(workbook, 'Lumi_Template_Cau_Hoi_Luyen_Tap.xlsx');
  };

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const selectedFile = e.target.files?.[0];
    if (!selectedFile) return;
    setFile(selectedFile);
    parseExcel(selectedFile);
  };

  const parseExcel = async (fileToParse: File) => {
    setParsing(true);
    setErrors([]);
    setParsedQuestions([]);
    setStats(null);

    try {
      const buffer = await fileToParse.arrayBuffer();
      const workbook = XLSX.read(buffer, { type: 'array' });
      const firstSheetName = workbook.SheetNames[0];
      const sheet = workbook.Sheets[firstSheetName];
      const rawRows: any[] = XLSX.utils.sheet_to_json(sheet, { defval: '' });

      if (!rawRows || rawRows.length === 0) {
        setErrors(['File tải lên không có dữ liệu hoặc sheet đầu tiên rỗng.']);
        setParsing(false);
        return;
      }

      const parseErrors: string[] = [];
      const parsedRows: IParsedRow[] = [];

      rawRows.forEach((row, idx) => {
        const rowNum = idx + 2; // Header is row 1
        const code = String(row['Mã câu'] || row['Ma cau'] || row['Code'] || '').trim();
        const parentCode = String(row['Thuộc câu gốc'] || row['Thuoc cau goc'] || row['Parent'] || '').trim();
        const knowledgeTag = String(row['Mã kiến thức'] || row['Ma kien thuc'] || row['Tag'] || '').trim();
        const diffRaw = parseInt(row['Độ khó (1-5)'] || row['Do kho'] || row['Difficulty'] || '3', 10);
        const difficulty = isNaN(diffRaw) || diffRaw < 1 || diffRaw > 5 ? 3 : diffRaw;
        const content = String(row['Nội dung câu hỏi'] || row['Noi dung cau hoi'] || row['Question'] || '').trim();
        const optA = String(row['Phương án A'] || row['Phuong an A'] || row['Option A'] || row['A'] || '').trim();
        const optB = String(row['Phương án B'] || row['Phuong an B'] || row['Option B'] || row['B'] || '').trim();
        const optC = String(row['Phương án C'] || row['Phuong an C'] || row['Option C'] || row['C'] || '').trim();
        const optD = String(row['Phương án D'] || row['Phuong an D'] || row['Option D'] || row['D'] || '').trim();
        const correct = String(row['Đáp án đúng (A/B/C/D)'] || row['Dap an dung'] || row['Correct'] || '')
          .trim()
          .toUpperCase();
        const explanation = String(row['Giải thích chi tiết'] || row['Giai thich'] || row['Explanation'] || '').trim();

        if (!code) {
          parseErrors.push(`Dòng ${rowNum}: Thiếu "Mã câu".`);
          return;
        }
        if (!content) {
          parseErrors.push(`Dòng ${rowNum} (${code}): Thiếu "Nội dung câu hỏi".`);
          return;
        }
        if (!optA || !optB) {
          parseErrors.push(`Dòng ${rowNum} (${code}): Cần tối thiểu 2 phương án A và B.`);
          return;
        }
        if (!['A', 'B', 'C', 'D'].includes(correct)) {
          parseErrors.push(`Dòng ${rowNum} (${code}): Đáp án đúng "${correct}" không hợp lệ (phải là A, B, C hoặc D).`);
          return;
        }

        parsedRows.push({
          rowNum,
          code,
          parentCode,
          knowledgeTag,
          difficulty,
          content,
          optA,
          optB,
          optC,
          optD,
          correct,
          explanation,
        });
      });

      if (parseErrors.length > 0) {
        setErrors(parseErrors);
        setParsing(false);
        return;
      }

      // Grouping: Identify Main Questions and Similar Questions
      const mainQuestionsMap = new Map<string, { row: IParsedRow; similarRows: IParsedRow[] }>();

      // 1. Separate main vs similar
      const mainRows = parsedRows.filter(r => !r.parentCode || r.parentCode === r.code);
      const similarRows = parsedRows.filter(r => Boolean(r.parentCode) && r.parentCode !== r.code);

      if (mainRows.length === 0) {
        setErrors(['Không tìm thấy câu hỏi chính nào trong file (tất cả các dòng đều đánh dấu thuộc câu gốc khác).']);
        setParsing(false);
        return;
      }

      mainRows.forEach(mr => {
        if (mainQuestionsMap.has(mr.code)) {
          parseErrors.push(`Dòng ${mr.rowNum}: Trùng lặp mã câu hỏi chính "${mr.code}".`);
        }
        mainQuestionsMap.set(mr.code, { row: mr, similarRows: [] });
      });

      similarRows.forEach(sr => {
        const parentEntry = mainQuestionsMap.get(sr.parentCode);
        if (!parentEntry) {
          parseErrors.push(`Dòng ${sr.rowNum} (${sr.code}): Mã câu gốc "${sr.parentCode}" không tồn tại trong danh sách câu hỏi chính.`);
        } else {
          parentEntry.similarRows.push(sr);
        }
      });

      if (parseErrors.length > 0) {
        setErrors(parseErrors);
        setParsing(false);
        return;
      }

      // 2. Convert to ICreateQuestionInput structures
      const resultQuestions: ICreateQuestionInput[] = [];
      let totalSimilarCount = 0;

      const buildOptions = (r: IParsedRow) => {
        const list: { content: string; isCorrect: boolean; orderIndex: number }[] = [];
        if (r.optA) list.push({ content: r.optA, isCorrect: r.correct === 'A', orderIndex: 0 });
        if (r.optB) list.push({ content: r.optB, isCorrect: r.correct === 'B', orderIndex: 1 });
        if (r.optC) list.push({ content: r.optC, isCorrect: r.correct === 'C', orderIndex: 2 });
        if (r.optD) list.push({ content: r.optD, isCorrect: r.correct === 'D', orderIndex: 3 });
        return list;
      };

      const mapDiff = (diffNum: number) => {
        if (diffNum <= 2) return 'EASY';
        if (diffNum >= 4) return 'HARD';
        return 'MEDIUM';
      };

      mainQuestionsMap.forEach(entry => {
        const mr = entry.row;
        const mainOpts = buildOptions(mr);

        const matchedNodeIds: number[] = [];
        if (mr.knowledgeTag && knowledgeNodes.length > 0) {
          const parts = mr.knowledgeTag
            .split(/[,;|]/)
            .map(s => s.trim())
            .filter(Boolean);
          for (const part of parts) {
            const tagLower = part.toLowerCase();
            const matched = knowledgeNodes.find(
              kn => String(kn.id) === part || kn.title.toLowerCase() === tagLower || kn.title.toLowerCase().includes(tagLower),
            );
            if (matched && !matchedNodeIds.includes(matched.id)) {
              matchedNodeIds.push(matched.id);
            }
          }
        }
        const initialKnIds = matchedNodeIds.length > 0 ? matchedNodeIds : effectiveLessonNodeIds.slice(0, 3);

        const sims: ICreateQuestionInput[] = entry.similarRows.map((sr, sIdx) => ({
          content: sr.content,
          difficulty: mapDiff(sr.difficulty),
          explanation: sr.explanation,
          score: 1,
          orderIndex: sIdx,
          options: buildOptions(sr),
        }));

        totalSimilarCount += sims.length;

        resultQuestions.push({
          content: mr.content,
          difficulty: mapDiff(mr.difficulty),
          explanation: mr.explanation,
          score: 1,
          orderIndex: resultQuestions.length,
          options: mainOpts,
          similarQuestions: sims,
          knowledgeNodeId: initialKnIds[0],
          knowledgeNodeIds: initialKnIds,
        });
      });

      setParsedQuestions(resultQuestions);
      setStats({
        totalMain: resultQuestions.length,
        totalSimilar: totalSimilarCount,
      });
    } catch (err: any) {
      setErrors([`Lỗi khi đọc file: ${err.message || 'File không đúng định dạng Excel/CSV'}`]);
    } finally {
      setParsing(false);
    }
  };

  const handleConfirmImport = async () => {
    if (parsedQuestions.length === 0) return;
    setImporting(true);
    try {
      await onImport(parsedQuestions);
      toast.success(`Đã import thành công ${parsedQuestions.length} câu hỏi luyện tập!`);
      handleReset();
      onClose();
    } catch (err: any) {
      toast.error(err?.response?.data?.message || 'Có lỗi xảy ra khi lưu câu hỏi vào bài học.');
    } finally {
      setImporting(false);
    }
  };

  const handleReset = () => {
    setFile(null);
    setErrors([]);
    setParsedQuestions([]);
    setStats(null);
    setBulkKnowledgeNodeId('');
  };

  return (
    <Modal show={show} onHide={onClose} size="lg" centered backdrop="static" scrollable>
      <Modal.Header closeButton={!importing && !parsing}>
        <Modal.Title className="fw-bold fs-5 text-dark">
          <FontAwesomeIcon icon={faFileExcel} className="text-success me-2" />
          Import câu hỏi luyện tập từ file
        </Modal.Title>
      </Modal.Header>

      <Modal.Body className="p-4">
        {/* BẮT BUỘC THEO TEMPLATE NOTE */}
        <Alert variant="warning" className="d-flex align-items-start gap-3 border-warning">
          <FontAwesomeIcon icon={faTriangleExclamation} className="fs-4 text-warning mt-1" />
          <div className="small">
            <strong>Lưu ý bắt buộc:</strong> Để hệ thống tự động nhận diện chính xác các câu hỏi chính và các câu hỏi tương tự đi kèm, file
            tải lên <strong>bắt buộc phải tuân theo đúng mẫu template chuẩn</strong> của hệ thống.
          </div>
        </Alert>

        {/* NÚT TẢI TEMPLATE */}
        <Card className="p-3 mb-4 border rounded-3 bg-light d-flex flex-row justify-content-between align-items-center">
          <div>
            <div className="fw-semibold text-dark">File mẫu chuẩn (Excel .xlsx)</div>
            <div className="text-muted small">Mẫu có sẵn cấu trúc cột cho câu hỏi chính và câu hỏi tương tự</div>
          </div>
          <Button variant="outline-success" size="sm" className="rounded-pill fw-semibold" onClick={handleDownloadTemplate}>
            <FontAwesomeIcon icon={faDownload} className="me-1" /> Tải template mẫu
          </Button>
        </Card>

        {/* KHUNG DUYỆT TỪ MÁY */}
        <div
          className="p-4 border-2 border-dashed rounded-4 text-center bg-white mb-4"
          style={{ borderStyle: 'dashed', borderColor: '#cbd5e1' }}
        >
          <input type="file" ref={fileInputRef} style={{ display: 'none' }} accept=".xlsx, .xls, .csv" onChange={handleFileChange} />

          <FontAwesomeIcon icon={faUpload} className="fs-1 text-primary mb-3 opacity-75" />
          <h6 className="fw-bold text-dark mb-1">{file ? file.name : 'Chọn file Excel (.xlsx, .xls) hoặc CSV để import'}</h6>
          <p className="text-muted small mb-3">Hỗ trợ kéo thả hoặc bấm nút bên dưới để chọn file từ máy tính của bạn</p>

          <Button
            variant="primary"
            className="rounded-pill px-4 fw-semibold"
            disabled={parsing || importing}
            onClick={() => fileInputRef.current?.click()}
          >
            <FontAwesomeIcon icon={faFolderOpen} className="me-2" />
            Duyệt từ máy
          </Button>
        </div>

        {/* ĐANG XỬ LÝ PARSE */}
        {parsing && (
          <div className="text-center py-3">
            <Spinner animation="border" variant="primary" />
            <div className="text-muted small mt-2">Đang phân tích cú pháp file...</div>
          </div>
        )}

        {/* CẢNH BÁO LỖI NẾU CÓ */}
        {errors.length > 0 && (
          <Alert variant="danger" className="mt-3">
            <div className="fw-bold mb-2 d-flex align-items-center gap-2">
              <FontAwesomeIcon icon={faTriangleExclamation} />
              Phát hiện {errors.length} lỗi trong file:
            </div>
            <ul className="mb-0 small ps-3">
              {errors.slice(0, 10).map((err, i) => (
                <li key={i}>{err}</li>
              ))}
              {errors.length > 10 && <li>...và {errors.length - 10} lỗi khác.</li>}
            </ul>
          </Alert>
        )}

        {/* KẾT QUẢ PREVIEW XÁC THỰC */}
        {stats && errors.length === 0 && (
          <div className="mt-3">
            <Alert variant="success" className="d-flex align-items-center justify-content-between mb-3 py-2">
              <div className="d-flex align-items-center gap-2">
                <FontAwesomeIcon icon={faCheckCircle} className="text-success fs-5" />
                <span className="fw-semibold">File hợp lệ! Sẵn sàng import vào bài học.</span>
              </div>
              <div className="d-flex gap-2">
                <Badge bg="primary" className="px-3 py-2">
                  {stats.totalMain} câu hỏi chính
                </Badge>
                <Badge bg="warning" className="text-dark px-3 py-2">
                  {stats.totalSimilar} câu hỏi tương tự
                </Badge>
              </div>
            </Alert>

            {/* GÁN TAG KIẾN THỨC ĐỒNG LOẠT */}
            <div className="d-flex flex-wrap align-items-center justify-content-between p-3 bg-light rounded-3 mb-3 border gap-2">
              <div>
                <div className="fw-semibold small text-dark d-flex align-items-center gap-2">
                  <FontAwesomeIcon icon={faTags} className="text-primary" />
                  Gán thêm tag kiến thức chuẩn SGK đồng loạt:
                </div>
                <div className="text-muted" style={{ fontSize: '0.8rem' }}>
                  {effectiveLessonTitleSummary && !showAllTags
                    ? `Đang lọc theo bài SGK: ${effectiveLessonTitleSummary}`
                    : 'Chọn để gán thêm tag kiến thức chuẩn SGK cho tất cả câu hỏi vừa import'}
                </div>
                {effectiveLessonNodeIds.length > 0 && knowledgeNodes.length > contextNodes.length && (
                  <Form.Check
                    type="switch"
                    id="import-toggle-all-kg-tags"
                    className="small mt-1 mb-0"
                    label={`Hiển thị tất cả tag (${knowledgeNodes.length})`}
                    checked={showAllTags}
                    onChange={e => setShowAllTags(e.target.checked)}
                  />
                )}
              </div>
              <div style={{ minWidth: '320px' }}>
                <Form.Select
                  size="sm"
                  value={bulkKnowledgeNodeId}
                  onChange={e => {
                    const val = e.target.value ? Number(e.target.value) : '';
                    handleApplyBulkKnowledgeNode(val);
                    setBulkKnowledgeNodeId('');
                  }}
                  className="rounded-3"
                >
                  <option value="">-- + Gán thêm tag SGK cho toàn bộ câu --</option>
                  {displayedKnowledgeNodes.map(kn => (
                    <option key={kn.id} value={kn.id}>
                      {kn.type ? `[${kn.type}] ` : ''}
                      {kn.title}
                    </option>
                  ))}
                </Form.Select>
              </div>
            </div>

            {/* BẢNG XEM TRƯỚC */}
            <div className="border rounded-3 overflow-hidden shadow-sm">
              <div className="p-2 px-3 bg-light border-bottom fw-bold small text-muted">
                Xem trước danh sách câu hỏi ({parsedQuestions.length} câu chính):
              </div>
              <Table hover responsive className="mb-0 small align-middle">
                <thead className="table-light">
                  <tr>
                    <th style={{ width: '45px' }}>STT</th>
                    <th>Nội dung câu hỏi</th>
                    <th style={{ width: '90px' }}>Đáp án đúng</th>
                    <th style={{ width: '120px' }}>Câu tương tự</th>
                    <th style={{ width: '220px' }}>Tag kiến thức chuẩn SGK</th>
                  </tr>
                </thead>
                <tbody>
                  {parsedQuestions.map((q, idx) => {
                    const correctOpt = q.options.find(o => o.isCorrect)?.content;
                    return (
                      <tr key={idx}>
                        <td className="fw-bold text-muted">{idx + 1}</td>
                        <td className="text-truncate" style={{ maxWidth: '280px' }} title={q.content}>
                          {q.content}
                        </td>
                        <td>
                          <Badge bg="success-subtle" className="text-success border border-success">
                            {correctOpt || 'Chưa có'}
                          </Badge>
                        </td>
                        <td>
                          {q.similarQuestions && q.similarQuestions.length > 0 ? (
                            <Badge bg="warning-subtle" className="text-warning-emphasis">
                              {q.similarQuestions.length} câu tương tự
                            </Badge>
                          ) : (
                            <span className="text-muted">Không có</span>
                          )}
                        </td>
                        <td>
                          <div className="d-flex flex-wrap gap-1 mb-1">
                            {(q.knowledgeNodeIds ?? (q.knowledgeNodeId ? [q.knowledgeNodeId] : [])).map(knId => {
                              const knObj = knowledgeNodes.find(n => n.id === knId);
                              return (
                                <Badge
                                  key={knId}
                                  bg="info-subtle"
                                  className="text-info-emphasis border border-info-subtle fw-normal d-inline-flex align-items-center gap-1"
                                  style={{ fontSize: '0.72rem' }}
                                >
                                  <span className="text-truncate" style={{ maxWidth: '150px' }}>
                                    {knObj ? knObj.title : `#${knId}`}
                                  </span>
                                  <button
                                    type="button"
                                    className="btn btn-link p-0 text-info-emphasis lh-1"
                                    style={{ fontSize: '0.72rem' }}
                                    onClick={() => handleToggleQuestionKnowledgeNode(idx, knId)}
                                  >
                                    <FontAwesomeIcon icon={faXmark} />
                                  </button>
                                </Badge>
                              );
                            })}
                          </div>
                          <Form.Select
                            size="sm"
                            value=""
                            onChange={e => {
                              if (e.target.value) handleToggleQuestionKnowledgeNode(idx, Number(e.target.value));
                            }}
                            className="rounded-2"
                            style={{ fontSize: '0.78rem' }}
                          >
                            <option value="">+ Thêm tag SGK...</option>
                            {displayedKnowledgeNodes
                              .filter(kn => !(q.knowledgeNodeIds ?? (q.knowledgeNodeId ? [q.knowledgeNodeId] : [])).includes(kn.id))
                              .map(kn => (
                                <option key={kn.id} value={kn.id}>
                                  {kn.type ? `[${kn.type}] ` : ''}
                                  {kn.title}
                                </option>
                              ))}
                          </Form.Select>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </Table>
            </div>
          </div>
        )}
      </Modal.Body>

      <Modal.Footer className="d-flex justify-content-between">
        <Button variant="secondary" onClick={onClose} disabled={importing || parsing} className="rounded-3">
          Hủy
        </Button>
        <Button
          variant="success"
          onClick={handleConfirmImport}
          disabled={importing || parsing || parsedQuestions.length === 0 || errors.length > 0}
          className="rounded-3 fw-semibold px-4"
        >
          {importing ? (
            <>
              <Spinner animation="border" size="sm" className="me-2" />
              Đang import...
            </>
          ) : (
            `Xác nhận Import (${parsedQuestions.length} câu)`
          )}
        </Button>
      </Modal.Footer>
    </Modal>
  );
};

export default ImportQuestionModal;
