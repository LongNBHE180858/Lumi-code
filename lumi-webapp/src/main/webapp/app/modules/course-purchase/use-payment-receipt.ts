import { useCallback, useEffect, useState } from 'react';
import axios from 'axios';

import { getCourseOrderReceipt } from './course-purchase.api';
import type { PaymentReceipt } from './course-purchase.model';

const errorMessage = (error: unknown, fallback: string) => {
  const message = axios.isAxiosError<{ message?: string }>(error) ? error.response?.data?.message : null;
  return typeof message === 'string' && message.trim() ? message : fallback;
};

interface ReceiptState {
  data: PaymentReceipt | null;
  error: string | null;
  loading: boolean;
}

// Biên nhận không đổi sau khi đơn đã thanh toán nên chỉ tải một lần, không polling như trang thanh toán.
export const usePaymentReceipt = (orderId: number | null, enabled: boolean) => {
  const [revision, setRevision] = useState(0);
  const [state, setState] = useState<ReceiptState>({ data: null, error: null, loading: false });
  const reload = useCallback(() => setRevision(value => value + 1), []);

  useEffect(() => {
    if (!enabled || orderId === null) return;
    const controller = new AbortController();
    setState({ data: null, error: null, loading: true });
    const load = async () => {
      try {
        const data = await getCourseOrderReceipt(orderId, controller.signal);
        if (!controller.signal.aborted) setState({ data, error: null, loading: false });
      } catch (error: unknown) {
        if (!controller.signal.aborted) {
          setState({ data: null, error: errorMessage(error, 'Không tải được biên nhận. Vui lòng thử lại.'), loading: false });
        }
      }
    };
    void load();
    return () => controller.abort();
  }, [orderId, enabled, revision]);

  return { ...state, reload };
};
