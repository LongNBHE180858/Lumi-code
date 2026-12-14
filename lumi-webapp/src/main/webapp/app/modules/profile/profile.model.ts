export type { ApiResponse } from 'app/shared/model/api-response.model';

export interface AccountProfile {
  id: number;
  login: string | null;
  firstName: string | null;
  lastName: string | null;
  fullName: string | null;
  email: string | null;
  birthDate: string | null;
  imageUrl: string | null;
  authorities: string[] | null;

  bio: string | null;
  phoneNumber: string | null;
  schoolName: string | null;
  gradeLevel: number | null;
  verificationStatus: string | null;
  taxVerificationStatus?: string | null;
  taxRejectionReason?: string | null;
}

export interface TaxVerificationView {
  id: number | null;
  status: string;
  hasExistingProfile: boolean;
  maskedNationalId: string | null;
  maskedTaxId: string | null;
  bankCode: string | null;
  bankName: string | null;
  maskedBankAccount: string | null;
  accountHolderName: string | null;
  registeredFullName: string;
  bankLookupEnabled: boolean;
  consentAcceptedAt: string | null;
  consentPolicyVersion: string | null;
  submittedAt: string | null;
  reviewedAt: string | null;
  approvedAt: string | null;
  rejectionReason: string | null;
}

export interface RevealedTaxVerification {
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

export interface UpsertTaxVerificationPayload {
  nationalId: string;
  taxId: string;
  bankCode: string;
  bankName: string;
  bankAccount: string;
  accountHolderName: string;
  consentAccepted: boolean;
  policyVersion: string;
  otpCode?: string;
}

export interface BankLookupResult {
  accountHolderName: string;
  verifiedViaProvider: boolean;
}

export type ProfileUpdate = Pick<
  AccountProfile,
  'firstName' | 'lastName' | 'birthDate' | 'phoneNumber' | 'schoolName' | 'gradeLevel' | 'bio'
>;

export interface ProfileStatistics {
  enrolledCourseCount: number;
  currentStreak: number;
  longestStreak: number;
  gemsBalance: number;
}

export interface LinkedStudent {
  linkId: number;
  studentId: number;
  fullName: string | null;
  status: string | null;
}
