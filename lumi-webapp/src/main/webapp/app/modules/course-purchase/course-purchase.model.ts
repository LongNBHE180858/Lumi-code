export type AccessDurationUnit = 'DAY' | 'MONTH' | 'YEAR';
export type CourseOrderStatus = 'PENDING' | 'PAID' | 'EXPIRED' | 'CANCELLED' | 'REFUNDED';

export interface CourseCheckout {
  courseId: number;
  studentId: number;
  title: string;
  thumbnailUrl: string | null;
  subjectName: string | null;
  gradeName: string | null;
  gradeLevel: number | null;
  accessDurationValue: number | null;
  accessDurationUnit: AccessDurationUnit | null;
  originalPrice: number | null;
  taxAmount: number | null;
  finalPrice: number | null;
  canPurchase: boolean;
  purchaseBlockReason: string | null;
}

export interface CreateCourseOrderRequest {
  courseId: number;
  studentId: number;
}

export interface CreatedCourseOrder extends CreateCourseOrderRequest {
  orderId: number;
  buyerId: number;
  status: CourseOrderStatus;
  originalPrice: number;
  taxAmount: number;
  finalPrice: number;
  accessDurationValue: number;
  accessDurationUnit: AccessDurationUnit;
  paymentRequired: boolean;
  createdAt: string;
  expiresAt: string;
  serverTime: string;
}

export interface CourseOrderDetail extends CreatedCourseOrder {
  paidAt: string | null;
}

export interface BankTransferInfo {
  bankCode: string;
  bankName: string;
  accountNumber: string;
  accountName: string;
  amount: number;
  currency: string;
  transferContent: string;
  qrImageUrl: string;
}

export interface CourseOrderPaymentInfo {
  orderId: number;
  status: CourseOrderStatus;
  paymentRequired: boolean;
  expiresAt: string;
  serverTime: string;
  paymentInfo: BankTransferInfo | null;
}

/** Biên nhận thanh toán (không phải hóa đơn GTGT). */
export interface PaymentReceipt {
  orderId: number;
  orderCode: string;
  courseTitle: string;
  studentName: string;
  parentName: string;
  originalPrice: number;
  taxAmount: number;
  finalPrice: number;
  finalPriceInWords: string;
  paidAt: string;
  gateway: string | null;
  paymentReference: string | null;
  transactionNo: string | null;
  accessStartsAt: string | null;
  accessExpiresAt: string | null;
}

export interface CourseOrderHistoryItem {
  orderId: number;
  orderCode: string;
  courseId: number;
  courseTitle: string;
  studentName: string;
  finalPrice: number;
  // Lịch sử chỉ gồm đơn đã có tiền đi qua.
  status: Extract<CourseOrderStatus, 'PAID' | 'REFUNDED'>;
  paidAt: string | null;
  refundable: boolean;
}

// Một trang lịch sử mua hàng (GB-32: 20 đơn/trang).
export interface CourseOrderHistoryPage {
  content: CourseOrderHistoryItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
