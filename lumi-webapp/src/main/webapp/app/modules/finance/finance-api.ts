import axios from 'axios';

export interface WalletView {
  pendingAmount: number;
  availableAmount: number;
  processingPayoutAmount: number;
}

export interface CursorPage<T> {
  items: T[];
  nextCursor: string | null;
}

export interface TransactionView {
  id: number;
  type: string;
  amount: number;
  status: string;
  balanceBucket: string;
  occurredAt: string;
  orderId: number | null;
}

export interface TaxRecordView {
  orderId: number;
  instructorLogin: string;
  paidAt: string;
  paidAmount: number;
  platformFee: number;
  instructorBeforeTax: number | null;
  instructorVat: number;
  instructorPit: number;
  withheldTax: number;
  refundedTax: number;
  remainingTax: number;
  remittedTax: number;
  remittanceStatus: string;
  remittedAt: string | null;
  remittanceReference: string | null;
  remittanceDocument: string | null;
}

export interface PayoutView {
  id: number;
  instructorLogin: string;
  amount: number;
  bankCode: string;
  bankAccount: string;
  accountHolderName: string;
  status: string;
  createdAt: string;
  processedAt: string | null;
  rejectionReason: string | null;
  transferReference: string | null;
  qrImageUrl?: string | null;
  bankVerifiedAt?: string | null;
  bankVerificationStatus?: 'APPROVED' | 'PENDING' | 'UNVERIFIED';
}

export interface RefundView {
  id: number;
  orderId: number;
  buyerLogin: string | null;
  amount: number;
  reason: string;
  bankCode: string;
  bankAccount: string;
  accountHolderName: string;
  status: string;
  createdAt: string;
  processedAt: string | null;
  reviewNote: string | null;
  refundReference: string | null;
  instructorReversal?: number | null;
  platformFeeReversal?: number | null;
  platformVatReversal?: number | null;
  instructorTaxReversal?: number | null;
}

export interface RefundEligibleOrderView {
  orderId: number;
  courseTitle: string;
}

const root = '/api/finance';

export const financeApi = {
  wallet: async () => (await axios.get<WalletView>(`${root}/wallet`)).data,
  transactions: async (params: { cursor?: string; type?: string; bucket?: string; search?: string } = {}) =>
    (await axios.get<CursorPage<TransactionView>>(`${root}/wallet/transactions`, { params })).data,
  taxes: async (params: { cursor?: string; search?: string } = {}) =>
    (await axios.get<CursorPage<TaxRecordView>>(`${root}/wallet/taxes`, { params })).data,
  myPayouts: async (params: { cursor?: string; status?: string } = {}) =>
    (await axios.get<CursorPage<PayoutView>>(`${root}/payouts/my`, { params })).data,
  requestPayout: async (body: { amount: number }) => (await axios.post<PayoutView>(`${root}/payouts`, body)).data,
  myRefunds: async () => (await axios.get<RefundView[]>(`${root}/refunds/my`)).data,
  eligibleRefundOrders: async () => (await axios.get<RefundEligibleOrderView[]>(`${root}/refunds/eligible-orders`)).data,
  requestRefund: async (body: { orderId: number; reason: string; bankCode: string; bankAccount: string; accountHolderName: string }) =>
    (await axios.post<RefundView>(`${root}/refunds`, body)).data,
  async payouts(page: number, size: number) {
    const response = await axios.get<PayoutView[]>(`${root}/admin/payouts`, { params: { page, size } });
    return { items: response.data, total: Number(response.headers['x-total-count'] ?? 0) };
  },
  async refunds(page: number, size: number) {
    const response = await axios.get<RefundView[]>(`${root}/admin/refunds`, { params: { page, size } });
    return { items: response.data, total: Number(response.headers['x-total-count'] ?? 0) };
  },
  async adminTaxes(page: number, size: number) {
    const response = await axios.get<TaxRecordView[]>(`${root}/admin/taxes`, { params: { page, size } });
    return { items: response.data, total: Number(response.headers['x-total-count'] ?? 0) };
  },
  recordTaxRemittance: async (
    orderId: number,
    body: { amount: number; remittedAt: string; reference: string; documentReference: string },
  ) => (await axios.post<TaxRecordView>(`${root}/admin/taxes/${orderId}/remittance`, body)).data,
  decidePayout: async (id: number, action: string, reason?: string) =>
    (await axios.post<PayoutView>(`${root}/admin/payouts/${id}/decision`, { action, reason })).data,
  completePayout: async (id: number, reference: string) =>
    (await axios.post<PayoutView>(`${root}/admin/payouts/${id}/complete`, { reference })).data,
  decideRefund: async (id: number, action: string, reason?: string) =>
    (await axios.post<RefundView>(`${root}/admin/refunds/${id}/decision`, { action, reason })).data,
  completeRefund: async (id: number, reference: string) =>
    (await axios.post<RefundView>(`${root}/admin/refunds/${id}/complete`, { reference })).data,
};

export const moneyLabel = (value: number) => new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 0 }).format(value) + ' ₫';
export const dateLabel = (value: string | null) => (value ? new Date(value).toLocaleString('vi-VN') : '—');
export const statusLabel = (value: string) =>
  ({ PENDING: 'Chờ duyệt', APPROVED: 'Đã duyệt, chờ chuyển khoản', COMPLETED: 'Hoàn tất', REJECTED: 'Từ chối' })[value] ?? value;
export const errorLabel = (error: unknown) => {
  if (axios.isAxiosError(error)) return error.response?.data?.detail ?? error.response?.data?.message ?? 'Không thể xử lý yêu cầu';
  return 'Không thể xử lý yêu cầu';
};
