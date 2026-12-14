import React, { useEffect, useState } from 'react';
import { getChildClass, getChildClasses, type ChildClass, type ChildClassView } from 'app/shared/util/class-activity-api';
import { classroomError } from 'app/shared/util/classroom-api';

const ASSIGNMENT_STATUS: Record<string, string> = {
  NOT_SUBMITTED: 'Chưa nộp',
  SUBMITTED: 'Đã nộp',
  GRADED: 'Đã chấm',
  RETURNED: 'Cần nộp lại',
};

export const ChildClassPanel: React.FC<{
  studentId: number;
  selectedClassId: number | null;
  onSelect: (classId: number | null) => void;
  onOpenPractice: (classId: number) => void;
}> = ({ studentId, selectedClassId, onSelect, onOpenPractice }) => {
  const [classes, setClasses] = useState<ChildClass[] | null>(null);
  const [detail, setDetail] = useState<ChildClassView | null>(null);
  const [listError, setListError] = useState<string | null>(null);
  const [detailError, setDetailError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    void getChildClasses(studentId)
      .then(data => active && setClasses(data))
      .catch(cause => active && setListError(classroomError(cause)));
    return () => {
      active = false;
    };
  }, [studentId]);

  useEffect(() => {
    let active = true;
    setDetail(null);
    setDetailError(null);
    if (selectedClassId != null) {
      void getChildClass(studentId, selectedClassId)
        .then(data => active && setDetail(data))
        .catch(cause => active && setDetailError(classroomError(cause)));
    }
    return () => {
      active = false;
    };
  }, [studentId, selectedClassId]);

  return (
    <section className={selectedClassId == null ? 'parent-panel' : 'parent-panel parent-class-panel'}>
      {selectedClassId == null ? (
        <>
          <h2>Lớp học của con</h2>
          {listError && (
            <p role="alert" className="parent-error">
              {listError}
            </p>
          )}
          {!classes && !listError && (
            <p role="status" className="parent-empty">
              Đang tải lớp học…
            </p>
          )}
          {classes?.length === 0 && <p className="parent-empty">Con chưa tham gia lớp học nào.</p>}
          <div className="parent-list">
            {classes?.map(item => (
              <article className="parent-row parent-class-row" key={item.id}>
                <div>
                  <h3>{item.name}</h3>
                  <small>Giáo viên: {item.instructorName}</small>
                </div>
                <div className="parent-tags">
                  {item.membershipStatus !== 'ACTIVE' ? (
                    <span className="parent-tag">{item.membershipStatus === 'INVITED' ? 'Có lời mời' : 'Chờ duyệt'}</span>
                  ) : (
                    <>
                      {item.status === 'ARCHIVED' && <span className="parent-tag">Đã lưu trữ</span>}
                      <button
                        type="button"
                        className="parent-secondary"
                        onClick={() => onSelect(item.id)}
                        aria-label={'Xem lớp ' + item.name}
                      >
                        Xem lớp →
                      </button>
                    </>
                  )}
                </div>
              </article>
            ))}
          </div>
        </>
      ) : (
        <>
          <button type="button" className="parent-back" onClick={() => onSelect(null)}>
            ← Danh sách lớp
          </button>
          {detailError && (
            <p role="alert" className="parent-error">
              {detailError}
            </p>
          )}
          {!detail && !detailError && (
            <p role="status" className="parent-empty">
              Đang tải chi tiết lớp…
            </p>
          )}
          {detail?.classroom.id === selectedClassId && (
            <>
              <header>
                <h2>{detail.classroom.name}</h2>
                <p>Giáo viên: {detail.classroom.instructorName}</p>
                {detail.classroom.status === 'ACTIVE' && (
                  <button type="button" className="parent-primary" onClick={() => onOpenPractice(selectedClassId)}>
                    Giao bài luyện cho con
                  </button>
                )}
              </header>
              {detail.instructorRemark && (
                <aside className="parent-remark">
                  <h3>Nhận xét của giáo viên</h3>
                  <p>{detail.instructorRemark}</p>
                </aside>
              )}
              <div className="parent-class-detail">
                <section>
                  <h3>Bài được giao</h3>
                  {detail.assignments.length === 0 && <p className="parent-empty">Chưa có bài được giao.</p>}
                  {detail.assignments.map(item => (
                    <div className="parent-class-row" key={item.id}>
                      <div className="parent-row">
                        <strong>{item.title}</strong>
                        <span className="parent-tag">
                          {ASSIGNMENT_STATUS[item.status] ?? item.status}
                          {item.score != null ? ' · ' + item.score + '/100' : ''}
                        </span>
                      </div>
                      {item.dueAt && <small>Hạn nộp: {new Date(item.dueAt).toLocaleString('vi-VN')}</small>}
                      {item.feedback && <p>{item.feedback}</p>}
                    </div>
                  ))}
                </section>
              </div>
            </>
          )}
        </>
      )}
    </section>
  );
};
