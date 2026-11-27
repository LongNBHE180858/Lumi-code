import './tickets.scss';

import React, { useEffect, useState, type FormEvent } from 'react';
import { ChevronLeft, ChevronRight, ChevronsLeft, ChevronsRight, Plus, RefreshCw } from 'lucide-react';
import { Link, useNavigate } from 'react-router';

import AdminLayout from 'app/modules/administration/layout/admin-layout';
import { ticketApi, type Ticket, type TicketStatus } from './ticket-api';
import TicketImagePicker from './ticket-image-picker';
import { statusLabel, ticketDate, ticketError, ticketTypes, typeLabel } from './ticket-format';

const pageSize = 10;

const TicketList = ({ admin = false }: { admin?: boolean }) => {
  const navigate = useNavigate();
  const [tickets, setTickets] = useState<Ticket[]>([]);
  const [page, setPage] = useState(0);
  const [total, setTotal] = useState(0);
  const [statusFilter, setStatusFilter] = useState<TicketStatus | ''>('');
  const [typeFilter, setTypeFilter] = useState('');
  const [query, setQuery] = useState('');
  const [search, setSearch] = useState('');
  const [refreshKey, setRefreshKey] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [showCreate, setShowCreate] = useState(false);
  const [type, setType] = useState<string>(ticketTypes[0].value);
  const [subject, setSubject] = useState('');
  const [content, setContent] = useState('');
  const [images, setImages] = useState<File[]>([]);
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState('');

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setSearch(query.trim());
      setPage(0);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [query]);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setLoadError('');
    const request = admin
      ? ticketApi.listAdmin(page, pageSize, statusFilter || undefined, typeFilter || undefined, search || undefined)
      : ticketApi.listMine(page, pageSize);
    request
      .then(response => {
        if (!active) return;
        setTickets(response.data);
        setTotal(Number(response.headers['x-total-count'] ?? response.data.length));
      })
      .catch(error => {
        if (!active) return;
        setTickets([]);
        setTotal(0);
        setLoadError(ticketError(error));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [admin, page, statusFilter, typeFilter, search, refreshKey]);

  const createTicket = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const trimmedSubject = subject.trim();
    const trimmedContent = content.trim();
    if (!trimmedSubject || !trimmedContent) {
      setCreateError('Vui lòng nhập tiêu đề và nội dung yêu cầu.');
      return;
    }
    setCreating(true);
    setCreateError('');
    try {
      const input = { type, subject: trimmedSubject, content: trimmedContent };
      const response = images.length ? await ticketApi.create(input, images) : await ticketApi.create(input);
      navigate(`/support-tickets/${response.data.id}`);
    } catch (error) {
      setCreateError(ticketError(error));
    } finally {
      setCreating(false);
    }
  };

  const detailBase = admin ? '/admin/support-tickets' : '/support-tickets';
  const pageCount = Math.max(1, Math.ceil(total / pageSize));
  const visiblePageCount = Math.min(5, pageCount);
  const firstVisiblePage = Math.max(0, Math.min(page - 2, pageCount - visiblePageCount));
  const visiblePages = Array.from({ length: visiblePageCount }, (_, index) => firstVisiblePage + index);
  const main = (
    <main className={`ticket-page${admin ? ' ticket-page-admin admin-page-content' : ' ticket-page-user'}`}>
      <div className="ticket-panel">
        <div className="ticket-heading">
          <div>
            <h1>{admin ? 'Quản lý yêu cầu hỗ trợ' : 'Yêu cầu hỗ trợ của tôi'}</h1>
            {!admin && <p>Gửi câu hỏi và trao đổi trực tiếp với đội ngũ LUMI.</p>}
          </div>
          <div className="ticket-heading-actions">
            <button
              type="button"
              className="ticket-button ticket-button-outline"
              onClick={() => setRefreshKey(value => value + 1)}
              disabled={loading}
            >
              <RefreshCw size={16} aria-hidden="true" /> Làm mới
            </button>
            {!admin && (
              <button type="button" className="ticket-button ticket-button-primary" onClick={() => setShowCreate(value => !value)}>
                <Plus size={16} aria-hidden="true" /> Tạo yêu cầu
              </button>
            )}
          </div>
        </div>

        {!admin && showCreate && (
          <form className="ticket-create-form" onSubmit={createTicket}>
            <h2>Tạo yêu cầu mới</h2>
            <div className="ticket-form-grid">
              <label>
                <span>Loại yêu cầu</span>
                <select value={type} onChange={event => setType(event.target.value)}>
                  {ticketTypes.map(item => (
                    <option key={item.value} value={item.value}>
                      {item.label}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                <span>Tiêu đề</span>
                <input
                  value={subject}
                  onChange={event => setSubject(event.target.value)}
                  maxLength={255}
                  required
                  placeholder="Bạn cần hỗ trợ điều gì?"
                />
              </label>
            </div>
            <label>
              <span>Nội dung</span>
              <textarea
                value={content}
                onChange={event => setContent(event.target.value)}
                maxLength={5000}
                rows={5}
                required
                placeholder="Mô tả vấn đề hoặc câu hỏi của bạn..."
              />
            </label>
            <TicketImagePicker images={images} onChange={setImages} onError={setCreateError} disabled={creating} />
            {createError && (
              <p className="ticket-error" role="alert">
                {createError}
              </p>
            )}
            <div className="ticket-form-actions">
              <button
                type="button"
                className="ticket-button ticket-button-outline"
                onClick={() => setShowCreate(false)}
                disabled={creating}
              >
                Hủy
              </button>
              <button type="submit" className="ticket-button ticket-button-primary" disabled={creating}>
                {creating ? 'Đang gửi...' : 'Gửi yêu cầu'}
              </button>
            </div>
          </form>
        )}

        {loadError && (
          <p className="ticket-error" role="alert">
            {loadError}
          </p>
        )}
        {loading && !admin ? (
          <p className="ticket-muted" role="status">
            Đang tải danh sách yêu cầu...
          </p>
        ) : tickets.length === 0 && !admin ? (
          <div className="ticket-empty">
            <h2>Chưa có yêu cầu nào</h2>
            <p>Khi cần hỗ trợ, bạn có thể tạo yêu cầu mới tại đây.</p>
          </div>
        ) : (
          <div className="ticket-table-wrap">
            <table className="ticket-table">
              <thead>
                <tr>
                  <th>Mã</th>
                  <th>Tiêu đề</th>
                  <th>
                    {admin ? (
                      <div className="ticket-table-filter">
                        <label htmlFor="ticket-type-filter">Loại</label>
                        <select
                          id="ticket-type-filter"
                          value={typeFilter}
                          onChange={event => {
                            setTypeFilter(event.target.value);
                            setPage(0);
                          }}
                        >
                          <option value="">Tất cả</option>
                          {ticketTypes.map(item => (
                            <option key={item.value} value={item.value}>
                              {item.label}
                            </option>
                          ))}
                        </select>
                      </div>
                    ) : (
                      'Loại'
                    )}
                  </th>
                  {admin && <th>Người tạo</th>}
                  <th>
                    {admin ? (
                      <div className="ticket-table-filter">
                        <label htmlFor="ticket-status-filter">Trạng thái</label>
                        <select
                          id="ticket-status-filter"
                          value={statusFilter}
                          onChange={event => {
                            setStatusFilter(event.target.value as TicketStatus | '');
                            setPage(0);
                          }}
                        >
                          <option value="">Tất cả</option>
                          <option value="OPEN">Mới</option>
                          <option value="IN_PROGRESS">Đang xử lý</option>
                          <option value="RESOLVED">Đã giải quyết</option>
                        </select>
                      </div>
                    ) : (
                      'Trạng thái'
                    )}
                  </th>
                  <th>Ngày tạo</th>
                </tr>
              </thead>
              <tbody>
                {admin && loading && (
                  <tr>
                    <td colSpan={6} className="ticket-table-empty">
                      Đang tải danh sách yêu cầu...
                    </td>
                  </tr>
                )}
                {admin && !loading && tickets.length === 0 && (
                  <tr>
                    <td colSpan={6} className="ticket-table-empty">
                      {statusFilter || typeFilter || search
                        ? 'Không có yêu cầu phù hợp. Hãy thay đổi bộ lọc hoặc tìm kiếm.'
                        : 'Chưa có yêu cầu nào.'}
                    </td>
                  </tr>
                )}
                {!loading &&
                  tickets.map(ticket => (
                    <tr key={ticket.id}>
                      <td>#{ticket.id}</td>
                      <td>
                        <Link className="ticket-subject-link" to={`${detailBase}/${ticket.id}`}>
                          {ticket.subject}
                        </Link>
                      </td>
                      <td>{typeLabel(ticket.type)}</td>
                      {admin && <td>{ticket.userLogin}</td>}
                      <td>
                        <span className={`ticket-status ticket-status-${ticket.status.toLowerCase()}`}>{statusLabel(ticket.status)}</span>
                      </td>
                      <td>{ticketDate(ticket.createdAt)}</td>
                    </tr>
                  ))}
              </tbody>
            </table>
          </div>
        )}

        {!loading &&
          (admin ? total > 0 : total > pageSize) &&
          (admin ? (
            <div className="ticket-admin-pagination">
              <div className="ticket-admin-item-count">
                Hiển thị {page * pageSize + 1}–{Math.min((page + 1) * pageSize, total)} trong tổng số {total} yêu cầu.
              </div>
              <nav className="ticket-admin-pagination-nav" aria-label="Phân trang yêu cầu hỗ trợ">
                <button type="button" aria-label="Trang đầu" disabled={page === 0} onClick={() => setPage(0)}>
                  <ChevronsLeft size={16} aria-hidden="true" />
                </button>
                <button type="button" aria-label="Trang trước" disabled={page === 0} onClick={() => setPage(page - 1)}>
                  <ChevronLeft size={16} aria-hidden="true" />
                </button>
                {visiblePages.map(visiblePage => (
                  <button
                    key={visiblePage}
                    type="button"
                    className={visiblePage === page ? 'active' : undefined}
                    aria-label={`Trang ${visiblePage + 1}`}
                    aria-current={visiblePage === page ? 'page' : undefined}
                    onClick={() => setPage(visiblePage)}
                  >
                    {visiblePage + 1}
                  </button>
                ))}
                <button type="button" aria-label="Trang sau" disabled={page + 1 >= pageCount} onClick={() => setPage(page + 1)}>
                  <ChevronRight size={16} aria-hidden="true" />
                </button>
                <button type="button" aria-label="Trang cuối" disabled={page + 1 >= pageCount} onClick={() => setPage(pageCount - 1)}>
                  <ChevronsRight size={16} aria-hidden="true" />
                </button>
              </nav>
            </div>
          ) : (
            <div className="ticket-pagination">
              <span>
                Trang {page + 1}/{pageCount} · {total} yêu cầu
              </span>
              <div>
                <button
                  type="button"
                  className="ticket-button ticket-button-outline"
                  disabled={page === 0}
                  onClick={() => setPage(value => value - 1)}
                >
                  Trước
                </button>
                <button
                  type="button"
                  className="ticket-button ticket-button-outline"
                  disabled={page + 1 >= pageCount}
                  onClick={() => setPage(value => value + 1)}
                >
                  Sau
                </button>
              </div>
            </div>
          ))}
      </div>
    </main>
  );

  return admin ? (
    <AdminLayout searchValue={query} onSearchChange={setQuery} searchLabel="Tìm theo tiêu đề hoặc người tạo">
      {main}
    </AdminLayout>
  ) : (
    main
  );
};

export default TicketList;
