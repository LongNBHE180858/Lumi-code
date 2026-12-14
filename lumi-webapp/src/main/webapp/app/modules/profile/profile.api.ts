import axios from 'axios';

import type {
  AccountProfile,
  ApiResponse,
  BankLookupResult,
  LinkedStudent,
  ProfileStatistics,
  ProfileUpdate,
  RevealedTaxVerification,
  TaxVerificationView,
  UpsertTaxVerificationPayload,
} from './profile.model';

const getProfileData = async <T>(url: string, signal?: AbortSignal): Promise<T> => {
  const response = await axios.get<ApiResponse<T>>(url, { signal });

  const body = response.data;

  if (body?.code !== 1000 || body.status !== 200 || body.data == null) {
    throw new Error('Không lấy được thông tin hồ sơ.');
  }

  return body.data;
};

export const getMyProfile = (signal?: AbortSignal) => getProfileData<AccountProfile>('api/profile', signal);

export const uploadMyAvatar = async (file: File, signal: AbortSignal): Promise<string> => {
  const form = new FormData();
  form.append('file', file);
  const { data: body } = await axios.post<ApiResponse<{ imageUrl: string }>>('api/profile/avatar', form, { signal });
  const url = body?.data?.imageUrl;
  if (body?.code !== 1000 || body.status !== 200 || typeof url !== 'string' || !/^https?:\/\//i.test(url)) {
    throw new Error('Không nhận được ảnh đại diện mới.');
  }
  return url;
};

export const updateMyProfile = async (profile: ProfileUpdate, signal?: AbortSignal): Promise<AccountProfile> => {
  const { data: body } = await axios.put<ApiResponse<AccountProfile>>('api/profile', profile, { signal });
  if (body?.code !== 1000 || body.status !== 200 || body.data == null) {
    throw new Error('Không lưu được hồ sơ. Vui lòng thử lại.');
  }
  return body.data;
};

export const getMyStatistics = (signal?: AbortSignal) => getProfileData<ProfileStatistics>('api/profile/statistics', signal);

export const getMyLinkedStudents = (signal?: AbortSignal) => getProfileData<LinkedStudent[]>('api/profile/linked-students', signal);

export const getMyTaxVerification = (signal?: AbortSignal) => getProfileData<TaxVerificationView>('api/profile/tax-verification', signal);

export const revealMyTaxVerification = async (): Promise<RevealedTaxVerification> => {
  const { data: body } = await axios.post<ApiResponse<RevealedTaxVerification>>('api/profile/tax-verification/reveal');
  if (body?.code !== 1000 || body.status !== 200 || body.data == null) {
    throw new Error(body?.message || 'Không thể hiển thị thông tin gốc lúc này.');
  }
  return body.data;
};

export const lookupInstructorBankAccount = async (bankCode: string, bankAccount: string): Promise<BankLookupResult> => {
  const { data: body } = await axios.post<ApiResponse<BankLookupResult>>('api/profile/tax-verification/lookup-bank', {
    bankCode,
    bankAccount,
  });
  if (body?.code !== 1000 || body.status !== 200 || body.data == null) {
    throw new Error('Không tra cứu được thông tin tài khoản ngân hàng.');
  }
  return body.data;
};

export const sendTaxVerificationOtp = async (): Promise<{ message: string; cooldownSeconds?: number }> => {
  const { data: body } = await axios.post<ApiResponse<{ message: string; cooldownSeconds?: number }>>('api/profile/tax-verification/otp');
  return {
    message: body?.message || 'Mã OTP xác thực đã được gửi về email của bạn.',
    cooldownSeconds: body?.data?.cooldownSeconds ?? 60,
  };
};

export const upsertMyTaxVerification = async (payload: UpsertTaxVerificationPayload): Promise<TaxVerificationView> => {
  const { data: body } = await axios.put<ApiResponse<TaxVerificationView>>('api/profile/tax-verification', payload);
  if (body?.code !== 1000 || body.status !== 200 || body.data == null) {
    throw new Error(body?.message || 'Không lưu được hồ sơ thuế & ngân hàng.');
  }
  return body.data;
};
