import React, { useState } from 'react';
import { Link } from 'react-router';
import type { ChapterNode, GradeNode, KnowledgeTagItem, SemesterNode, TreeStats } from '../roadmap.model';
import { formatRoadmapPercent, getConfidenceLabel, getMasteryTone } from '../roadmap.model';

interface KnowledgeTreeProps {
  grades: GradeNode[];
  activeGradeLevel: number | null;
  viewerRole: 'STUDENT' | 'PARENT';
  onToggleGrade: (gradeLevel: number) => void;
  onSelectTag: (tag: KnowledgeTagItem) => void;
}

const StatsPillGroup: React.FC<{ stats: TreeStats; unitLabel?: string }> = ({ stats, unitLabel = 'chủ đề' }) => {
  const tone = getMasteryTone(stats.averageMastery);

  return (
    <div className="tree-stats-summary">
      <span className={`mastery-pill tone-${tone}`}>Hiểu: {formatRoadmapPercent(stats.averageMastery)}%</span>
      <span className="coverage-pill">
        Đã luyện {stats.practicedTagCount} {unitLabel}
      </span>
    </div>
  );
};

const TagRow: React.FC<{
  tag: KnowledgeTagItem;
  onSelect: (tag: KnowledgeTagItem) => void;
}> = ({ tag, onSelect }) => {
  const tone = getMasteryTone(tag.masteryScore);
  const confLabel = getConfidenceLabel(tag.confidenceLevel, tag.evidenceCount);

  const tierParts: string[] = [];
  if (tag.easyCount && tag.easyCount > 0) tierParts.push(`Dễ ${tag.easyCount}`);
  if (tag.mediumCount && tag.mediumCount > 0) tierParts.push(`TB ${tag.mediumCount}`);
  if (tag.hardCount && tag.hardCount > 0) tierParts.push(`Khó ${tag.hardCount}`);

  return (
    <button type="button" className={`roadmap-tag-row tone-${tone}`} onClick={() => onSelect(tag)}>
      <div className="tag-main-info">
        <div className="tag-title-line">
          <span className={`tag-status-dot tone-${tone}`} />
          <span className="tag-title">{tag.title}</span>
        </div>
        <div className="tag-sub-meta">
          <span className={`tag-conf-badge tone-${tone}`}>{confLabel}</span>
          {tierParts.length > 0 && <span className="tag-tier-breakdown">{tierParts.join(' · ')}</span>}
          {tag.prerequisiteTitles && tag.prerequisiteTitles.length > 0 && (
            <span className="tag-prereq-hint" title={`Cần nắm trước: ${tag.prerequisiteTitles.join(', ')}`}>
              🔗 {tag.prerequisiteTitles.length} kiến thức nền
            </span>
          )}
        </div>
      </div>

      <div className="tag-score-col">
        <div className="tag-score-numbers">
          <strong className={`score-val tone-${tone}`}>{formatRoadmapPercent(tag.masteryScore)}%</strong>
          {tag.deficitPercentage != null && tag.deficitPercentage > 0 ? (
            <small className="deficit-val">Thiếu {formatRoadmapPercent(tag.deficitPercentage)}%</small>
          ) : (
            <small className="mastered-val">✓ Vững</small>
          )}
        </div>
        <div className="mini-progress-track">
          <div
            className={`mini-progress-fill tone-${tone}`}
            style={{
              width: `${Math.min(100, Math.max(0, Number(tag.masteryScore ?? 0)))}%`,
            }}
          />
        </div>
      </div>
    </button>
  );
};

const ChapterAccordion: React.FC<{
  chapter: ChapterNode;
  defaultOpen: boolean;
  onSelectTag: (tag: KnowledgeTagItem) => void;
}> = ({ chapter, defaultOpen, onSelectTag }) => {
  const [open, setOpen] = useState(defaultOpen);
  const tone = getMasteryTone(chapter.stats.averageMastery);

  return (
    <div className={`roadmap-chapter-block ${open ? 'is-open' : ''}`}>
      <button type="button" className="chapter-header-btn" onClick={() => setOpen(prev => !prev)} aria-expanded={open}>
        <div className="chapter-title-wrap">
          <span className="chevron-icon">{open ? '▾' : '▸'}</span>
          <span className="chapter-title">{chapter.title}</span>
        </div>
        <div className="chapter-right">
          <span className={`chapter-avg tone-${tone}`}>{formatRoadmapPercent(chapter.stats.averageMastery)}%</span>
          <span className="chapter-count">{chapter.stats.practicedTagCount} bài</span>
        </div>
      </button>

      {open && (
        <div className="chapter-tags-list">
          {chapter.tags.map(tag => (
            <TagRow key={tag.nodeId} tag={tag} onSelect={onSelectTag} />
          ))}
        </div>
      )}
    </div>
  );
};

const SemesterPanel: React.FC<{
  semesterNode: SemesterNode;
  isExpanded: boolean;
  onToggle: () => void;
  onSelectTag: (tag: KnowledgeTagItem) => void;
}> = ({ semesterNode, isExpanded, onToggle, onSelectTag }) => {
  const tone = getMasteryTone(semesterNode.stats.averageMastery);
  const avg = semesterNode.stats.averageMastery;

  return (
    <div className={`roadmap-semester-card ${isExpanded ? 'is-expanded' : ''}`}>
      <button type="button" className="semester-header-btn" onClick={onToggle} aria-expanded={isExpanded}>
        <div className="semester-left">
          <span className="semester-badge">HK{semesterNode.semester}</span>
          <div>
            <h4>{semesterNode.label}</h4>
            <p>
              {semesterNode.chapters.length} chủ đề · {semesterNode.stats.practicedTagCount} đơn vị kiến thức đã luyện
            </p>
          </div>
        </div>

        <div className="semester-right">
          <StatsPillGroup stats={semesterNode.stats} />
          <span className="expand-indicator">{isExpanded ? 'Thu gọn ▴' : 'Mở chi tiết ▾'}</span>
        </div>
      </button>

      {avg != null && (
        <div className="semester-progress-bar">
          <div className={`semester-progress-fill tone-${tone}`} style={{ width: `${Math.min(100, Math.max(0, Number(avg)))}%` }} />
        </div>
      )}

      {isExpanded && (
        <div className="semester-body">
          {semesterNode.chapters.map((ch, idx) => (
            <ChapterAccordion
              key={ch.chapterNodeId ?? `${semesterNode.semester}-${idx}`}
              chapter={ch}
              defaultOpen
              onSelectTag={onSelectTag}
            />
          ))}
        </div>
      )}
    </div>
  );
};

export const KnowledgeTree: React.FC<KnowledgeTreeProps> = ({ grades, activeGradeLevel, viewerRole, onToggleGrade, onSelectTag }) => {
  const [openSemesters, setOpenSemesters] = useState<Record<string, boolean>>({});

  const isSemesterOpen = (gradeLevel: number, semester: number): boolean => {
    const key = `${gradeLevel}-${semester}`;
    return key in openSemesters ? openSemesters[key] : true;
  };

  const toggleSemester = (gradeLevel: number, semester: number, currentOpen: boolean) => {
    const key = `${gradeLevel}-${semester}`;
    setOpenSemesters(prev => ({ ...prev, [key]: !currentOpen }));
  };

  if (grades.length === 0) {
    return (
      <div className="roadmap-empty-filter">
        <h4>Chưa có dữ liệu luyện tập cho môn học này</h4>
        <p>
          Hệ thống chỉ hiển thị các đơn vị kiến thức mà học sinh đã thực hiện câu hỏi luyện tập. Hãy bắt đầu luyện tập trong khóa học để ghi
          nhận tiến độ!
        </p>
        <Link to={viewerRole === 'STUDENT' ? '/student/courses' : '/courses'} className="roadmap-btn is-primary">
          {viewerRole === 'STUDENT' ? 'Đi tới Khóa học của tôi →' : 'Khám phá khóa học →'}
        </Link>
      </div>
    );
  }

  return (
    <div className="roadmap-grades-list">
      {grades.map(grade => {
        const isOpen = activeGradeLevel === grade.gradeLevel;
        const tone = getMasteryTone(grade.stats.averageMastery);
        const avg = grade.stats.averageMastery;

        return (
          <section key={grade.gradeLevel} className={`roadmap-grade-card tone-${tone} ${isOpen ? 'is-open' : ''}`}>
            <button type="button" className="grade-card-header" onClick={() => onToggleGrade(grade.gradeLevel)} aria-expanded={isOpen}>
              <div className="grade-identity">
                <div className={`grade-number-badge tone-${tone}`}>{grade.gradeLevel}</div>
                <div className="grade-titles">
                  <h3>{grade.gradeName || `Lớp ${grade.gradeLevel}`}</h3>
                  <span>
                    {grade.semesters.length} học kỳ · {grade.stats.practicedTagCount} đơn vị kiến thức đã luyện
                  </span>
                </div>
              </div>

              <div className="grade-metrics">
                <div className="grade-progress-col">
                  <StatsPillGroup stats={grade.stats} />
                  <div className="grade-bar-track">
                    <div
                      className={`grade-bar-fill tone-${tone}`}
                      style={{
                        width: `${avg != null ? Math.min(100, Math.max(0, Number(avg))) : 0}%`,
                      }}
                    />
                  </div>
                </div>
                <span className="grade-chevron">{isOpen ? '▴' : '▾'}</span>
              </div>
            </button>

            {isOpen && (
              <div className="grade-semesters-container">
                {grade.semesters.map(sem => {
                  const semOpen = isSemesterOpen(grade.gradeLevel, sem.semester);
                  return (
                    <SemesterPanel
                      key={sem.semester}
                      semesterNode={sem}
                      isExpanded={semOpen}
                      onToggle={() => toggleSemester(grade.gradeLevel, sem.semester, semOpen)}
                      onSelectTag={onSelectTag}
                    />
                  );
                })}
              </div>
            )}
          </section>
        );
      })}
    </div>
  );
};

export default KnowledgeTree;
