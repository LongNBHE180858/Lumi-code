import React from 'react';
import { useNavigate, useParams } from 'react-router';
import ClassExamMonitoring from './components/class-exam-monitoring';
import 'app/modules/student/classroom.scss';

export const InstructorExamMonitoringPage: React.FC = () => {
  const { id, examId } = useParams();
  const navigate = useNavigate();
  const classId = Number(id);
  const parsedExamId = Number(examId);

  if (!Number.isSafeInteger(classId) || classId <= 0 || !Number.isSafeInteger(parsedExamId) || parsedExamId <= 0) {
    return (
      <main className="classroom-page">
        <p className="classroom-error" role="alert">
          Thông tin lớp học hoặc bài kiểm tra không hợp lệ.
        </p>
        <button type="button" className="classroom-back" onClick={() => navigate('/instructor/classes')}>
          ← Quay lại danh sách lớp
        </button>
      </main>
    );
  }

  return (
    <main className="classroom-page">
      <button type="button" className="classroom-back" onClick={() => navigate(`/instructor/classes/${classId}`)}>
        ← Quay lại lớp học
      </button>
      <ClassExamMonitoring classId={classId} examId={parsedExamId} />
    </main>
  );
};

export default InstructorExamMonitoringPage;
