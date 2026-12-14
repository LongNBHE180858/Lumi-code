import axios from 'axios';

const baseUrl = 'api/admin/instructor-applications';

export type InstructorApplicationStatus = 'PENDING' | 'ACTIVE' | 'REJECTED';

export interface InstructorApplication {
  userId: number;
  login: string;
  firstName: string | null;
  lastName: string | null;
  email: string | null;
  phoneNumber: string | null;
  schoolName: string | null;
  gradeLevel: number | null;
  activated: boolean;
  status: InstructorApplicationStatus;
  submittedAt: string | null;
  reviewedAt: string | null;
  rejectionReason: string | null;
}

export const instructorApplicationsApi = {
  list: (status: InstructorApplicationStatus, page: number, size: number) =>
    axios.get<InstructorApplication[]>(baseUrl, { params: { status, page, size, sort: 'id,desc' } }),
  get: (userId: number) => axios.get<InstructorApplication>(`${baseUrl}/${userId}`),
  approve: (userId: number) => axios.post<InstructorApplication>(`${baseUrl}/${userId}/approve`),
  reject: (userId: number, reason: string) => axios.post<InstructorApplication>(`${baseUrl}/${userId}/reject`, { reason }),
};

const taxBaseUrl = 'api/admin/teacher-tax-verifications';

export type TaxVerificationStatusFilter = 'PENDING' | 'APPROVED' | 'REJECTED';

export interface AdminTaxVerificationItem {
  id: number;
  userId: number;
  login: string;
  fullName: string;
  email: string | null;
  phoneNumber: string | null;
  status: string;
  maskedNationalId: string | null;
  maskedTaxId: string | null;
  bankCode: string | null;
  bankName: string | null;
  maskedBankAccount: string | null;
  accountHolderName: string | null;
  consentAcceptedAt: string | null;
  consentPolicyVersion: string | null;
  submittedAt: string | null;
  reviewedAt: string | null;
  approvedAt: string | null;
  reviewedByLogin: string | null;
  rejectionReason: string | null;
}

export interface AdminRevealedTaxVerification {
  id: number;
  nationalId: string;
  taxId: string;
  bankCode: string | null;
  bankName: string | null;
  bankAccount: string;
  accountHolderName: string | null;
  vietQrImageUrl: string | null;
  taxPortalLookupUrl: string | null;
}

export const teacherTaxVerificationsApi = {
  list: (status: TaxVerificationStatusFilter, page: number, size: number) =>
    axios.get<AdminTaxVerificationItem[]>(taxBaseUrl, { params: { status, page, size } }),
  get: (id: number) => axios.get<AdminTaxVerificationItem>(`${taxBaseUrl}/${id}`),
  reveal: (id: number) => axios.post<AdminRevealedTaxVerification>(`${taxBaseUrl}/${id}/reveal`),
  approve: (id: number) => axios.post<AdminTaxVerificationItem>(`${taxBaseUrl}/${id}/approve`),
  reject: (id: number, reason: string) => axios.post<AdminTaxVerificationItem>(`${taxBaseUrl}/${id}/reject`, { reason }),
};
