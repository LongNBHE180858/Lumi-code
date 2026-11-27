import type { IBuilderAggregate } from './course-builder.reducer';

export const isBuilderReadOnly = (data: IBuilderAggregate | null, isSystemMode = false) => {
  if (!data) return false;
  if (isSystemMode || Boolean(data.course.isSystemCourse)) {
    return data.course.status === 'BLOCKED' || data.course.status === 'ARCHIVED';
  }
  return Boolean(data.course.status !== 'DRAFT' || data.review?.request?.status === 'PENDING');
};

export const courseLifecycle = (data: IBuilderAggregate | null) => {
  const status = data?.course.status;
  if (data?.review?.request?.status === 'PENDING' || status === 'PENDING')
    return { label: 'Đang chờ duyệt', description: 'Đã gửi duyệt • Chưa xuất bản' };
  if (status === 'ACTIVE') return { label: 'Đã xuất bản', description: 'Khóa học đang hoạt động' };
  if (status === 'HIDDEN') return { label: 'Đã tạm ẩn', description: 'Khóa học tạm ẩn khỏi danh mục công khai' };
  if (status && status !== 'DRAFT') return { label: status, description: 'Khóa học hiện không thể chỉnh sửa' };
  return {
    label: 'Bản nháp',
    description:
      data?.review?.request?.status === 'REJECTED'
        ? 'Cần bổ sung theo phản hồi duyệt'
        : data?.review?.request?.status === 'WITHDRAWN'
          ? 'Đã rút duyệt • Có thể chỉnh sửa và gửi lại'
          : 'Chưa xuất bản • Chưa gửi duyệt',
  };
};
