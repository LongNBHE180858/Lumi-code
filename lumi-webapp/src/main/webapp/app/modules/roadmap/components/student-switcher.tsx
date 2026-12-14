import React from 'react';
import { Link } from 'react-router';
import type { StudentOption } from '../roadmap.model';

interface StudentSwitcherProps {
  linkedStudents: StudentOption[];
  selectedStudentId: number | null;
  onSelectStudent: (studentId: number) => void;
}

export const StudentSwitcher: React.FC<StudentSwitcherProps> = ({ linkedStudents, selectedStudentId, onSelectStudent }) => {
  if (linkedStudents.length === 0) {
    return (
      <div className="roadmap-parent-empty">
        <div className="empty-icon">👨‍👩‍👧</div>
        <div className="empty-body">
          <h4>Tài khoản Phụ huynh chưa liên kết với Học sinh</h4>
          <p>
            Hãy liên kết mã tài khoản của con trong trang Hồ sơ cá nhân để theo dõi tiến độ nắm vững kiến thức Lớp 1 – Lớp 9 và nhận tư vấn
            lộ trình từ AI.
          </p>
          <Link to="/profile" className="roadmap-btn is-primary">
            Đi tới Hồ sơ để liên kết tài khoản con →
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="roadmap-student-switcher" role="region" aria-label="Chọn học sinh theo dõi">
      <div className="switcher-label">
        <span>👨‍👩‍👧 Đang theo dõi lộ trình của con:</span>
      </div>
      <div className="switcher-pills">
        {linkedStudents.map(child => {
          const active = child.studentId === selectedStudentId;
          return (
            <button
              key={child.studentId}
              type="button"
              className={`student-pill ${active ? 'is-active' : ''}`}
              onClick={() => onSelectStudent(child.studentId)}
            >
              <span className="student-avatar">{(child.displayName || child.login || 'H').charAt(0).toUpperCase()}</span>
              <span className="student-meta">
                <strong>{child.displayName}</strong>
                <small>@{child.login}</small>
              </span>
            </button>
          );
        })}
      </div>
    </div>
  );
};

export default StudentSwitcher;
