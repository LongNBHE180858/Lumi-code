import axios from 'axios';

export type PremiumOrderStatus = 'PENDING' | 'PAID' | 'EXPIRED' | 'CANCELLED';
export type PremiumPackageType = 'PARENT_PERSONAL' | 'PARENT_FAMILY' | 'INSTRUCTOR_PERSONAL' | 'INSTRUCTOR_CLASS';

export const premiumPackageLabel = (type: PremiumPackageType) =>
  ({
    PARENT_PERSONAL: 'Cá nhân (phụ huynh)',
    PARENT_FAMILY: 'Gia đình',
    INSTRUCTOR_PERSONAL: 'Cá nhân (giảng viên)',
    INSTRUCTOR_CLASS: 'Lớp và giảng viên',
  })[type];

export interface PremiumPlan {
  id: number;
  name: string;
  packageType: PremiumPackageType;
  price: number;
  durationDays: number;
  coveredPeople: number | null;
  paymentReady: boolean;
}

export interface PremiumOrder {
  orderId: number;
  buyerId: number;
  planId: number;
  packageKey: string | null;
  planName: string;
  packageType: PremiumPackageType;
  amount: number;
  status: PremiumOrderStatus;
  createdAt: string;
  expiresAt: string;
  paidAt: string | null;
  entitlementStartsAt: string | null;
  entitlementExpiresAt: string | null;
  paymentRequired: boolean;
  serverTime: string;
}

export interface PremiumBankInfo {
  bankCode: string;
  bankName: string;
  accountNumber: string;
  accountName: string;
  amount: number;
  currency: string;
  transferContent: string;
  qrImageUrl: string;
}

export interface PremiumPaymentInfo {
  orderId: number;
  status: PremiumOrderStatus;
  paymentRequired: boolean;
  expiresAt: string;
  serverTime: string;
  paymentInfo: PremiumBankInfo | null;
}

export interface AdminPremiumOrder {
  order: PremiumOrder;
  buyerLogin: string;
  paymentReference: string | null;
  paymentStatus: string | null;
  reviewReason: string | null;
}

export interface PremiumOrderPage {
  content: AdminPremiumOrder[];
  totalElements: number;
  totalPages: number;
  number: number;
}

export const premiumOrdersPageSize = 10;

export const premiumApi = {
  plans: async (): Promise<PremiumPlan[]> => (await axios.get<PremiumPlan[]>('/api/premium-packages')).data,
  create: async (planId: number, key: string): Promise<PremiumOrder> =>
    (await axios.post<PremiumOrder>('/api/premium-orders', { planId }, { headers: { 'Idempotency-Key': key } })).data,
  order: async (id: number): Promise<PremiumOrder> => (await axios.get<PremiumOrder>(`/api/premium-orders/${id}`)).data,
  payment: async (id: number): Promise<PremiumPaymentInfo> =>
    (await axios.get<PremiumPaymentInfo>(`/api/premium-orders/${id}/payment-info`)).data,
  mine: async (): Promise<PremiumOrder[]> => (await axios.get<PremiumOrder[]>('/api/premium-orders/my')).data,
  adminOrders: async (page: number): Promise<PremiumOrderPage> =>
    (await axios.get<PremiumOrderPage>('/api/admin/premium-orders', { params: { page, size: premiumOrdersPageSize } })).data,
};

export const premiumMoney = (amount: number) =>
  new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND', maximumFractionDigits: 0 }).format(amount);

export const premiumDate = (value: string | null) =>
  value ? new Intl.DateTimeFormat('vi-VN', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value)) : '—';
