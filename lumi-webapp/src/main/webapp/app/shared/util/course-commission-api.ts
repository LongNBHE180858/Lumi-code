import axios from 'axios';

export interface CourseCommission {
  lumiPercent: number;
  instructorPercent: number;
  maxLumiPercent: number;
  taxRates: CourseTaxRates;
}

export interface CourseTaxRates {
  instructorVatPercent: number;
  instructorPitPercent: number;
  lumiVatPercent: number;
}

const url = 'api/settings/course-commission';

export const courseCommissionApi = {
  get: () => axios.get<CourseCommission>(url),
  update: (lumiPercent: number) => axios.put<CourseCommission>(url, { lumiPercent }),
  updateTaxRates: (rates: CourseTaxRates) => axios.put<CourseCommission>(`${url}/tax-rates`, rates),
};
