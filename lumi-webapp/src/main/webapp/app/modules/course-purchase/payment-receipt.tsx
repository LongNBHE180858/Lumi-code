import React from 'react';
import { Link, useParams } from 'react-router';
import dayjs from 'dayjs';

import { useAppSelector } from 'app/config/store';
import { Authority } from 'app/shared/jhipster/constants';
import { usePaymentReceipt } from './use-payment-receipt';
import type { PaymentReceipt as Receipt } from './course-purchase.model';
import { amountLabel } from './purchase-shared';

import './course-purchase.scss';

const dateLabel = (value: string | null | undefined) => (value ? dayjs(value).format('DD/MM/YYYY') : '—');
const timeLabel = (value: string | null | undefined) => (value ? dayjs(value).format('DD/MM/YYYY HH:mm') : '—');

// Cùng bố cục với email biên nhận (paymentReceiptEmail.html) để bản in và email giống nhau.
const ReceiptPaper = ({ receipt }: { receipt: Receipt }) => (
  <article className="receipt-paper" aria-label={`Biên nhận ${receipt.orderCode}`}>
    <header className="receipt-paper-head">
      <div>
        <strong>LUMI EDUCATION</strong>
        <span>Nền tảng học tập trực tuyến</span>
      </div>
      <dl>
        <dt>Số:</dt>
        <dd>{receipt.orderCode}</dd>
        <dt>Ngày:</dt>
        <dd>{dateLabel(receipt.paidAt)}</dd>
      </dl>
    </header>

    <h2 className="receipt-title">BIÊN NHẬN THANH TOÁN</h2>

    <dl className="receipt-parties">
      <dt>Người thanh toán</dt>
      <dd>{receipt.parentName}</dd>
      <dt>Học sinh</dt>
      <dd>{receipt.studentName}</dd>
      <dt>Hình thức</dt>
      <dd>Chuyển khoản – SePay</dd>
      {receipt.paymentReference && (
        <>
          <dt>Mã giao dịch</dt>
          <dd>{receipt.paymentReference}</dd>
        </>
      )}
    </dl>

    <table className="receipt-items">
      <thead>
        <tr>
          <th scope="col" className="receipt-number">
            STT
          </th>
          <th scope="col">Nội dung</th>
          <th scope="col" className="receipt-money">
            Số tiền
          </th>
        </tr>
      </thead>
      <tbody>
        <tr>
          <td className="receipt-number">1</td>
          <td>
            Khóa học <strong>{receipt.courseTitle}</strong>
            {receipt.accessExpiresAt && (
              <small>
                Thời hạn học: {dateLabel(receipt.accessStartsAt)} – {dateLabel(receipt.accessExpiresAt)}
              </small>
            )}
          </td>
          <td className="receipt-money">{amountLabel(receipt.originalPrice)}</td>
        </tr>
      </tbody>
    </table>

    <dl className="receipt-totals">
      <dt>Học phí</dt>
      <dd>{amountLabel(receipt.originalPrice)}</dd>
      <dt>Thuế</dt>
      <dd>{amountLabel(receipt.taxAmount)}</dd>
      <dt className="receipt-grand">TỔNG CỘNG</dt>
      <dd className="receipt-grand">{amountLabel(receipt.finalPrice)}</dd>
    </dl>

    <p className="receipt-words">
      Số tiền bằng chữ: <em>{receipt.finalPriceInWords}</em>
    </p>

    <div className="receipt-stamp">
      ĐÃ THANH TOÁN
      <small>{timeLabel(receipt.paidAt)}</small>
    </div>

    <p className="receipt-note">Biên nhận này xác nhận Lumi đã nhận thanh toán, không phải hóa đơn giá trị gia tăng.</p>
  </article>
);

const PaymentReceipt = () => {
  const { orderId: routeId } = useParams<{ orderId: string }>();
  const parsed = Number(routeId);
  const orderId = routeId && /^\d+$/.test(routeId) && Number.isSafeInteger(parsed) && parsed > 0 ? parsed : null;
  const isParent = useAppSelector(
    state => state.authentication.isAuthenticated && (state.authentication.account.authorities ?? []).includes(Authority.PARENT),
  );
  const { data: receipt, error, loading, reload } = usePaymentReceipt(orderId, isParent);

  if (!isParent)
    return (
      <main className="lumi-course-purchase">
        <p className="purchase-feedback">Chỉ phụ huynh được xem biên nhận thanh toán.</p>
      </main>
    );

  return (
    <main className="lumi-course-purchase lumi-payment-receipt">
      <div className="purchase-content">
        <div className="receipt-toolbar">
          <Link className="purchase-back" to="/purchase-history">
            ‹ Lịch sử mua hàng
          </Link>
          {receipt && !loading && (
            <button className="payment-secondary-button" type="button" onClick={() => window.print()}>
              In biên nhận
            </button>
          )}
        </div>
        {orderId === null && (
          <p className="purchase-feedback" role="alert">
            Mã đơn hàng không hợp lệ.
          </p>
        )}
        {loading && (
          <p className="purchase-feedback" role="status">
            Đang tải biên nhận…
          </p>
        )}
        {error && (
          <div className="purchase-feedback" role="alert">
            <p>{error}</p>
            <button className="purchase-text-button" type="button" onClick={reload}>
              Thử lại
            </button>
          </div>
        )}
        {receipt && !loading && <ReceiptPaper receipt={receipt} />}
      </div>
    </main>
  );
};

export default PaymentReceipt;
