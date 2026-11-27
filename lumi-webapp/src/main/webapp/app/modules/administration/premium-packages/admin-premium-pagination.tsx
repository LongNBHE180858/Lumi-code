import React from 'react';
import { ChevronLeft, ChevronRight, ChevronsLeft, ChevronsRight } from 'lucide-react';

interface AdminPremiumPaginationProps {
  page: number;
  pageSize: number;
  total: number;
  itemCount: number;
  itemLabel: string;
  ariaLabel: string;
  loading: boolean;
  onPageChange: (page: number) => void;
}

const AdminPremiumPagination = ({
  page,
  pageSize,
  total,
  itemCount,
  itemLabel,
  ariaLabel,
  loading,
  onPageChange,
}: AdminPremiumPaginationProps) => {
  if (total <= 0 || itemCount <= 0) return null;

  const totalPages = Math.ceil(total / pageSize);
  const activePage = page + 1;
  const pageCount = Math.min(5, totalPages);
  const firstVisiblePage = Math.max(1, Math.min(activePage - 2, totalPages - pageCount + 1));
  const visiblePages = Array.from({ length: pageCount }, (_, index) => firstVisiblePage + index);

  return (
    <div className="admin-premium-pagination-footer">
      <div className="admin-premium-item-count">
        Hiển thị {page * pageSize + 1}–{Math.min((page + 1) * pageSize, total)} trong tổng số {total} {itemLabel}.
      </div>
      <nav className="admin-premium-pagination" aria-label={ariaLabel}>
        <button type="button" aria-label="Trang đầu" disabled={loading || page === 0} onClick={() => onPageChange(0)}>
          <ChevronsLeft size={16} aria-hidden="true" />
        </button>
        <button type="button" aria-label="Trang trước" disabled={loading || page === 0} onClick={() => onPageChange(page - 1)}>
          <ChevronLeft size={16} aria-hidden="true" />
        </button>
        {visiblePages.map(visiblePage => (
          <button
            key={visiblePage}
            type="button"
            className={visiblePage === activePage ? 'active' : undefined}
            aria-label={`Trang ${visiblePage}`}
            aria-current={visiblePage === activePage ? 'page' : undefined}
            disabled={loading}
            onClick={() => onPageChange(visiblePage - 1)}
          >
            {visiblePage}
          </button>
        ))}
        <button type="button" aria-label="Trang sau" disabled={loading || activePage === totalPages} onClick={() => onPageChange(page + 1)}>
          <ChevronRight size={16} aria-hidden="true" />
        </button>
        <button
          type="button"
          aria-label="Trang cuối"
          disabled={loading || activePage === totalPages}
          onClick={() => onPageChange(totalPages - 1)}
        >
          <ChevronsRight size={16} aria-hidden="true" />
        </button>
      </nav>
    </div>
  );
};

export default AdminPremiumPagination;
