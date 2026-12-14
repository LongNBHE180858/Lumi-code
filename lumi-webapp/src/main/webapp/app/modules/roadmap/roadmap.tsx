import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  analyzeStudentRoadmap,
  getParentPractices,
  getRoadmapAnalysisHistory,
  getRoadmapContext,
  getRoadmapTagDetail,
  getRoadmapTree,
  roadmapErrorMessage,
} from './roadmap.reducer';
import type {
  AiRoadmapAnalysisResponse,
  AnalysisHistoryPeriod,
  AnalysisTagRef,
  KnowledgeTagItem,
  ParentPracticeSummary,
  PracticeFocusType,
  RoadmapContextResponse,
  RoadmapTreeResponse,
  TagDetailResponse,
} from './roadmap.model';
import { formatRoadmapPercent } from './roadmap.model';
import StudentSwitcher from './components/student-switcher';
import KnowledgeTree from './components/knowledge-tree';
import TagDetailDrawer from './components/tag-detail-drawer';
import RoadmapAiPanel from './components/roadmap-ai-panel';
import ParentPracticeSection from './components/parent-practice-section';
import ParentAssignModal from './components/parent-assign-modal';
import ParentPracticeQuizModal from './components/parent-practice-quiz-modal';
import './roadmap.scss';

export const RoadmapPage: React.FC = () => {
  const [contextLoading, setContextLoading] = useState(true);
  const [treeLoading, setTreeLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [context, setContext] = useState<RoadmapContextResponse | null>(null);
  const [selectedStudentId, setSelectedStudentId] = useState<number | null>(null);
  const [selectedSubjectId, setSelectedSubjectId] = useState<number | null>(null);
  const [tree, setTree] = useState<RoadmapTreeResponse | null>(null);

  const [activeGradeLevel, setActiveGradeLevel] = useState<number | null>(null);

  const [drawerOpen, setDrawerOpen] = useState(false);
  const [drawerLoading, setDrawerLoading] = useState(false);
  const [tagDetail, setTagDetail] = useState<TagDetailResponse | null>(null);

  const [analyzing, setAnalyzing] = useState(false);
  const [analysis, setAnalysis] = useState<AiRoadmapAnalysisResponse | null>(null);
  const [analysisSource, setAnalysisSource] = useState<'LIVE' | 'HISTORY' | null>(null);
  const [analysisError, setAnalysisError] = useState<string | null>(null);

  const [historyOpen, setHistoryOpen] = useState(false);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [historyError, setHistoryError] = useState<string | null>(null);
  const [historyItems, setHistoryItems] = useState<AiRoadmapAnalysisResponse[]>([]);
  const [historyPeriod, setHistoryPeriod] = useState<AnalysisHistoryPeriod>('ALL');
  const [historyDate, setHistoryDate] = useState<string>(() => new Date().toISOString().slice(0, 10));

  const [practices, setPractices] = useState<ParentPracticeSummary[]>([]);

  const [assignModalOpen, setAssignModalOpen] = useState(false);
  const [editingExamId, setEditingExamId] = useState<number | null>(null);
  const [assignInitialTags, setAssignInitialTags] = useState<AnalysisTagRef[]>([]);
  const [assignFocusType, setAssignFocusType] = useState<PracticeFocusType>('WEAKNESS');

  const [quizModalExamId, setQuizModalExamId] = useState<number | null>(null);
  const [quizModalMode, setQuizModalMode] = useState<'QUIZ' | 'RESULT'>('QUIZ');

  useEffect(() => {
    const controller = new AbortController();
    setContextLoading(true);
    setError(null);

    getRoadmapContext(null, controller.signal)
      .then(ctx => {
        setContext(ctx);
        setSelectedStudentId(ctx.selectedStudent?.studentId ?? null);
        setSelectedSubjectId(ctx.defaultSubjectId);
      })
      .catch(err => {
        if (!controller.signal.aborted) {
          setError(roadmapErrorMessage(err));
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setContextLoading(false);
        }
      });

    return () => controller.abort();
  }, []);

  const loadTree = useCallback(async (subjectId: number, studentId: number | null, signal?: AbortSignal, silent = false) => {
    if (!silent) setTreeLoading(true);
    try {
      const data = await getRoadmapTree(subjectId, studentId, signal);
      if (!signal?.aborted) {
        setTree(data);
        setActiveGradeLevel(prev =>
          prev != null && data.grades.some(g => g.gradeLevel === prev) ? prev : data.grades.length > 0 ? data.grades[0].gradeLevel : null,
        );
      }
    } catch (err) {
      if (!signal?.aborted && !silent) {
        setError(roadmapErrorMessage(err));
      }
    } finally {
      if (!signal?.aborted && !silent) {
        setTreeLoading(false);
      }
    }
  }, []);

  const loadPractices = useCallback(async (subjectId: number, studentId: number | null, signal?: AbortSignal) => {
    try {
      const list = await getParentPractices(studentId, subjectId, signal);
      if (!signal?.aborted) {
        setPractices(list);
      }
    } catch {
      if (!signal?.aborted) {
        setPractices([]);
      }
    }
  }, []);

  useEffect(() => {
    if (!context || selectedSubjectId == null) return;
    if (context.viewerRole === 'PARENT' && selectedStudentId == null) {
      setTree(null);
      setPractices([]);
      return;
    }

    const controller = new AbortController();
    setError(null);
    setAnalysis(null);
    setAnalysisSource(null);
    setAnalysisError(null);
    setHistoryItems([]);
    setHistoryError(null);

    void loadTree(selectedSubjectId, selectedStudentId, controller.signal);
    void loadPractices(selectedSubjectId, selectedStudentId, controller.signal);

    return () => controller.abort();
  }, [context, selectedSubjectId, selectedStudentId, loadTree, loadPractices]);

  const openTagDetailById = async (nodeId: number, fallbackTag?: KnowledgeTagItem) => {
    setDrawerOpen(true);
    setDrawerLoading(true);
    setTagDetail(null);
    try {
      const detail = await getRoadmapTagDetail(nodeId, selectedStudentId);
      setTagDetail(detail);
    } catch {
      if (fallbackTag) {
        setTagDetail({
          tag: fallbackTag,
          gradeLevel: activeGradeLevel,
          semester: null,
          chapterTitle: null,
          relatedLessons: [],
        });
      }
    } finally {
      setDrawerLoading(false);
    }
  };

  const handleSelectTag = (tag: KnowledgeTagItem) => {
    void openTagDetailById(tag.nodeId, tag);
  };

  const loadAnalysisHistory = useCallback(
    async (period: AnalysisHistoryPeriod, date: string, signal?: AbortSignal) => {
      if (selectedSubjectId == null) return;
      setHistoryLoading(true);
      setHistoryError(null);
      try {
        const rows = await getRoadmapAnalysisHistory(selectedSubjectId, selectedStudentId, period, date, signal);
        if (!signal?.aborted) {
          setHistoryItems(rows);
        }
      } catch (err) {
        if (!signal?.aborted) {
          setHistoryError(roadmapErrorMessage(err));
        }
      } finally {
        if (!signal?.aborted) {
          setHistoryLoading(false);
        }
      }
    },
    [selectedSubjectId, selectedStudentId],
  );

  useEffect(() => {
    if (!historyOpen || selectedSubjectId == null) return;
    const controller = new AbortController();
    void loadAnalysisHistory(historyPeriod, historyDate, controller.signal);
    return () => controller.abort();
  }, [historyOpen, selectedSubjectId, selectedStudentId, historyPeriod, historyDate, loadAnalysisHistory]);

  const handleAnalyze = async (gradeScope: number | null) => {
    if (selectedSubjectId == null) return;
    setAnalyzing(true);
    setAnalysisError(null);
    try {
      const res = await analyzeStudentRoadmap({
        studentId: selectedStudentId,
        subjectId: selectedSubjectId,
        gradeLevel: gradeScope,
      });
      setAnalysis(res);
      setAnalysisSource('LIVE');
      if (historyOpen) {
        void loadAnalysisHistory(historyPeriod, historyDate);
      }
    } catch (err) {
      setAnalysisError(roadmapErrorMessage(err));
    } finally {
      setAnalyzing(false);
    }
  };

  const knownTreeTags = useMemo<AnalysisTagRef[]>(() => {
    if (!tree) return [];
    const list: AnalysisTagRef[] = [];
    tree.grades.forEach(g => {
      g.semesters.forEach(s => {
        s.chapters.forEach(ch => {
          ch.tags.forEach(t => {
            list.push({
              nodeId: t.nodeId,
              nodeTitle: t.title,
              gradeLevel: g.gradeLevel,
              semester: s.semester,
              masteryScore: t.masteryScore,
            });
          });
        });
      });
    });
    return list;
  }, [tree]);

  const strengthPresets = useMemo<AnalysisTagRef[]>(() => {
    if (analysis?.strengthTags?.length) return analysis.strengthTags;
    return knownTreeTags
      .filter(t => t.masteryScore != null && Number(t.masteryScore) >= 80)
      .sort((a, b) => Number(b.masteryScore) - Number(a.masteryScore))
      .slice(0, 6);
  }, [analysis, knownTreeTags]);

  const weaknessPresets = useMemo<AnalysisTagRef[]>(() => {
    if (analysis?.weaknessTags?.length) return analysis.weaknessTags;
    return knownTreeTags
      .filter(t => t.masteryScore != null && Number(t.masteryScore) < 80)
      .sort((a, b) => Number(a.masteryScore) - Number(b.masteryScore))
      .slice(0, 6);
  }, [analysis, knownTreeTags]);

  const openAssignPracticeModal = (tags: AnalysisTagRef[], focus: PracticeFocusType) => {
    setEditingExamId(null);
    setAssignInitialTags(tags);
    setAssignFocusType(focus);
    setAssignModalOpen(true);
  };

  const openEditPracticeModal = (examId: number) => {
    setEditingExamId(examId);
    setAssignModalOpen(true);
  };

  const handlePracticeSubmitted = () => {
    if (selectedSubjectId == null) return;
    void loadPractices(selectedSubjectId, selectedStudentId);
    void loadTree(selectedSubjectId, selectedStudentId, undefined, true);
  };

  if (contextLoading) {
    return (
      <div className="roadmap-page-wrapper">
        <div className="roadmap-loading-card">Đang tải dữ liệu lộ trình kiến thức…</div>
      </div>
    );
  }

  if (error && !context) {
    return (
      <div className="roadmap-page-wrapper">
        <div className="roadmap-error-card" role="alert">
          <p>{error}</p>
          <button type="button" className="roadmap-btn is-primary" onClick={() => window.location.reload()}>
            Thử lại
          </button>
        </div>
      </div>
    );
  }

  const overall = tree?.overallStats;
  const activeStudent =
    tree?.student ?? context?.linkedStudents.find(s => s.studentId === selectedStudentId) ?? context?.selectedStudent ?? null;

  return (
    <div className="roadmap-page-wrapper">
      <div className="roadmap-container">
        <header className="roadmap-hero-banner">
          <div className="hero-text">
            <span className="hero-eyebrow">BẢN ĐỒ NĂNG LỰC CÁ NHÂN HÓA (LỚP 1 – LỚP 9)</span>
            <h1>Lộ trình & Mức độ Nắm vững Kiến thức</h1>
            <p>
              Tổng hợp toàn bộ kết quả câu hỏi luyện tập theo từng đơn vị kiến thức đã học (trọng số{' '}
              <strong>Dễ 50% · Trung bình 35% · Khó 15%</strong>), phân cấp trực quan theo Lớp → Học kỳ → Chủ đề → Bài học.
            </p>
          </div>

          {overall && (
            <div className="hero-kpi-grid">
              <div className="kpi-card">
                <span className="kpi-label">Mức hiểu trung bình</span>
                <strong className="kpi-value is-highlight">
                  {overall.averageMastery != null ? `${formatRoadmapPercent(overall.averageMastery)}%` : '—'}
                </strong>
                <small>Trên các chủ đề đã làm</small>
              </div>
              <div className="kpi-card">
                <span className="kpi-label">Chủ đề đã luyện tập</span>
                <strong className="kpi-value">{overall.practicedTagCount}</strong>
                <small>Đơn vị kiến thức có kết quả</small>
              </div>
              <div className="kpi-card">
                <span className="kpi-label">Chủ đề vững (≥ 80%)</span>
                <strong className="kpi-value is-success">{overall.masteredTagCount}</strong>
                <small>Đơn vị kiến thức thành thạo</small>
              </div>
              <div className="kpi-card">
                <span className="kpi-label">Số câu hỏi tích lũy</span>
                <strong className="kpi-value">{overall.totalEvidenceCount}</strong>
                <small>Cụm câu hỏi đã đánh giá</small>
              </div>
            </div>
          )}
        </header>

        {context?.viewerRole === 'PARENT' && (
          <StudentSwitcher
            linkedStudents={context.linkedStudents}
            selectedStudentId={selectedStudentId}
            onSelectStudent={id => setSelectedStudentId(id)}
          />
        )}

        {context && (context.viewerRole === 'STUDENT' || context.linkedStudents.length > 0) && (
          <>
            <div className="roadmap-toolbar">
              <div className="subject-tabs" role="tablist" aria-label="Chọn môn học">
                {context.subjects.map(subj => {
                  const active = subj.id === selectedSubjectId;
                  return (
                    <button
                      key={subj.id}
                      type="button"
                      role="tab"
                      aria-selected={active}
                      className={`subject-tab-btn ${active ? 'is-active' : ''}`}
                      onClick={() => setSelectedSubjectId(subj.id)}
                    >
                      📘 {subj.name}
                    </button>
                  );
                })}
              </div>
            </div>

            {error && (
              <div className="roadmap-error-card" role="alert">
                <p>{error}</p>
              </div>
            )}

            {treeLoading && <div className="roadmap-loading-card">Đang tổng hợp kết quả luyện tập…</div>}

            {!treeLoading && tree && (
              <>
                {tree.grades.length > 0 && (
                  <RoadmapAiPanel
                    subjectId={tree.subjectId}
                    subjectName={tree.subjectName}
                    activeGradeLevel={activeGradeLevel}
                    viewerRole={context.viewerRole}
                    analyzing={analyzing}
                    analysis={analysis}
                    analysisError={analysisError}
                    onAnalyze={handleAnalyze}
                    historyOpen={historyOpen}
                    historyLoading={historyLoading}
                    historyError={historyError}
                    historyItems={historyItems}
                    historyPeriod={historyPeriod}
                    historyDate={historyDate}
                    onToggleHistory={() => {
                      setHistoryOpen(prev => {
                        const next = !prev;
                        if (!next && analysisSource === 'HISTORY') {
                          setAnalysis(null);
                          setAnalysisSource(null);
                        }
                        return next;
                      });
                    }}
                    onChangeHistoryPeriod={setHistoryPeriod}
                    onChangeHistoryDate={setHistoryDate}
                    onSelectHistoryItem={item => {
                      const isSame =
                        analysis != null &&
                        ((item.analysisId != null && item.analysisId === analysis.analysisId) ||
                          (item.generatedAt != null && item.generatedAt === analysis.generatedAt));
                      if (isSame) {
                        setAnalysis(null);
                        setAnalysisSource(null);
                      } else {
                        setAnalysis(item);
                        setAnalysisSource('HISTORY');
                      }
                    }}
                    knownTags={knownTreeTags}
                    onAssignPractice={openAssignPracticeModal}
                    onOpenTagDetail={nodeId => void openTagDetailById(nodeId)}
                  />
                )}

                <ParentPracticeSection
                  viewerRole={context.viewerRole}
                  studentName={activeStudent?.displayName ?? 'học sinh'}
                  practices={practices}
                  onStartQuiz={examId => {
                    setQuizModalMode('QUIZ');
                    setQuizModalExamId(examId);
                  }}
                  onViewResult={examId => {
                    setQuizModalMode('RESULT');
                    setQuizModalExamId(examId);
                  }}
                  onEditPractice={openEditPracticeModal}
                />

                {tree.grades.length > 0 && (
                  <div className="roadmap-legend">
                    <span className="legend-item">
                      <i className="dot tone-mastered" /> Thành thạo (≥ 80%)
                    </span>
                    <span className="legend-item">
                      <i className="dot tone-developing" /> Đang củng cố (50% – 79%)
                    </span>
                    <span className="legend-item">
                      <i className="dot tone-weak" /> Cần bù lỗ hổng (&lt; 50%)
                    </span>
                  </div>
                )}

                <KnowledgeTree
                  grades={tree.grades}
                  activeGradeLevel={activeGradeLevel}
                  viewerRole={context.viewerRole}
                  onToggleGrade={lvl => setActiveGradeLevel(prev => (prev === lvl ? null : lvl))}
                  onSelectTag={handleSelectTag}
                />
              </>
            )}
          </>
        )}
      </div>

      <TagDetailDrawer
        show={drawerOpen}
        loading={drawerLoading}
        detail={tagDetail}
        viewerRole={context?.viewerRole ?? 'STUDENT'}
        onClose={() => setDrawerOpen(false)}
      />

      {context?.viewerRole === 'PARENT' && activeStudent && selectedSubjectId != null && (
        <ParentAssignModal
          show={assignModalOpen}
          editingExamId={editingExamId}
          studentId={activeStudent.studentId}
          studentName={activeStudent.displayName}
          subjectId={selectedSubjectId}
          subjectName={tree?.subjectName ?? ''}
          initialTags={assignInitialTags}
          initialFocusType={assignFocusType}
          strengthPresets={strengthPresets}
          weaknessPresets={weaknessPresets}
          onClose={() => {
            setAssignModalOpen(false);
            setEditingExamId(null);
          }}
          onCreated={created => setPractices(prev => [created, ...prev])}
          onUpdated={updated => setPractices(prev => prev.map(p => (p.examId === updated.examId ? updated : p)))}
        />
      )}

      <ParentPracticeQuizModal
        show={quizModalExamId != null}
        examId={quizModalExamId}
        mode={quizModalMode}
        viewerRole={context?.viewerRole ?? 'STUDENT'}
        onClose={() => setQuizModalExamId(null)}
        onSubmitted={handlePracticeSubmitted}
      />
    </div>
  );
};

export default RoadmapPage;
