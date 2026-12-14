import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor, act } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { ApplicationType } from '@pinpoint-fe/ui/src/constants';
import { toBasicISOStringMs } from '@pinpoint-fe/ui/src/utils';

// queryFn을 fetch 기반의 같은 구현으로 바꿔, 훅의 이어서 조회하기(역방향 페이징)만 본다.
const mockQueryFn = vi.fn();
vi.mock('./reactQueryHelper', () => ({
  queryFn: (url: string, options?: { serviceName?: string }) => mockQueryFn(url, options),
}));

import { useGetScatterRealtimeData } from './useGetScatterRealtimeData';

const createWrapper = () => {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return ({ children }: { children: React.ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
};

const application = {
  applicationName: 'TestApp',
  serviceType: 'SPRING_BOOT',
} as ApplicationType;

const dateRange = {
  isRealtime: true,
  from: new Date('2023-11-10T14:30:00Z'),
  to: new Date('2023-11-10T15:00:00Z'),
};

const toParamOf = (url: string) => new URL(url, 'http://localhost').searchParams.get('to');

describe('useGetScatterRealtimeData', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    // afterEach의 resetAllMocks가 구현까지 지우므로 매번 다시 심는다.
    mockQueryFn.mockImplementation((url: string) => async () => {
      const response = await fetch(url);
      return response.json();
    });
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  const renderWithGroupUnits = () => {
    const rendered = renderHook(() => useGetScatterRealtimeData(application, dateRange), {
      wrapper: createWrapper(),
    });
    act(() => {
      rendered.result.current.setQueryParams((prev) => ({
        ...prev,
        xGroupUnit: 10,
        yGroupUnit: 100,
      }));
    });
    return rendered;
  };

  test('continues from just before resultFrom when the response is incomplete', async () => {
    const resultFrom = dateRange.to.getTime() - 60_000;
    (global.fetch as Mock)
      .mockResolvedValueOnce({ ok: true, json: async () => ({ complete: false, resultFrom }) })
      .mockResolvedValue({ ok: true, json: async () => ({ complete: true }) });

    renderWithGroupUnits();

    await waitFor(() => expect(global.fetch).toHaveBeenCalledTimes(2));

    const [firstUrl] = (global.fetch as Mock).mock.calls[0];
    const [secondUrl] = (global.fetch as Mock).mock.calls[1];
    expect(toParamOf(firstUrl)).toBe(toBasicISOStringMs(dateRange.to));
    expect(toParamOf(secondUrl)).toBe(toBasicISOStringMs(new Date(resultFrom - 1)));
  });

  test('stops once the response is complete', async () => {
    (global.fetch as Mock).mockResolvedValue({
      ok: true,
      json: async () => ({ complete: true, resultFrom: dateRange.from.getTime() }),
    });

    const { result } = renderWithGroupUnits();

    await waitFor(() => expect(result.current.data).toBeDefined());
    // 이어서 조회가 생기면 이 사이에 두 번째 요청이 나간다.
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 50));
    });

    expect(global.fetch).toHaveBeenCalledTimes(1);
  });
});
