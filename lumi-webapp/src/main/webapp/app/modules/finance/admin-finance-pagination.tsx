import React from 'react';
import { ChevronLeft, ChevronRight, ChevronsLeft, ChevronsRight } from 'lucide-react';

const PAGE_SIZE = 10;

interface AdminFinancePaginationProps {
  page: number;
  total: number;
  label: string;
  itemName?: string;
  loading: boolean;
  onPageChange: (page: number) => void;
}

const AdminFinancePagination = ({ page, total, label, itemName = 'yêu cầu', loading, onPageChange }: AdminFinancePaginationProps) => {
  if (total === 0) return null;

  const totalPages = Math.ceil(total / PAGE_SIZE);
  const pageCount = Math.min(5, totalPages);
  const firstPage = Math.max(1, Math.min(page - 2, totalPages - pageCount + 1));
  const visiblePages = Array.from({ length: pageCount }, (_, index) => firstPage + index);

  return (
    <div className="admin-finance-pagination-footer">
      <div className="admin-finance-item-count">
        Hiển thị {(page - 1) * PAGE_SIZE + 1}–{Math.min(page * PAGE_SIZE, total)} trong tổng số {total} {itemName}.
      </div>
      <nav className="admin-finance-pagination" aria-label={`Phân trang ${label}`}>
        <button type="button" aria-label={`${label}: Trang đầu`} disabled={page === 1 || loading} onClick={() => onPageChange(1)}>
          <ChevronsLeft size={16} aria-hidden="true" />
        </button>
        <button type="button" aria-label={`${label}: Trang trước`} disabled={page === 1 || loading} onClick={() => onPageChange(page - 1)}>
          <ChevronLeft size={16} aria-hidden="true" />
        </button>
        {visiblePages.map(visiblePage => (
          <button
            key={visiblePage}
            type="button"
            className={visiblePage === page ? 'active' : undefined}
            aria-label={`${label}: Trang ${visiblePage}`}
            aria-current={visiblePage === page ? 'page' : undefined}
            disabled={loading}
            onClick={() => onPageChange(visiblePage)}
          >
            {visiblePage}
          </button>
        ))}
        <button
          type="button"
          aria-label={`${label}: Trang sau`}
          disabled={page === totalPages || loading}
          onClick={() => onPageChange(page + 1)}
        >
          <ChevronRight size={16} aria-hidden="true" />
        </button>
        <button
          type="button"
          aria-label={`${label}: Trang cuối`}
          disabled={page === totalPages || loading}
          onClick={() => onPageChange(totalPages)}
        >
          <ChevronsRight size={16} aria-hidden="true" />
        </button>
      </nav>
    </div>
  );
};

export { PAGE_SIZE };
export default AdminFinancePagination;
