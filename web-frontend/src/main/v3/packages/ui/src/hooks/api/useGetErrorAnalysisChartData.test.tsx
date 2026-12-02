import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import { toBasicISOString } from '@pinpoint-fe/ui/src/utils';

import { useGetErrorAnalysisChartData } from './useGetErrorAnalysisChartData';

const createWrapper = () => {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return ({ children }: { children: React.ReactNode }) => (
    <QueryClientProvider client={client}>
      <React.Suspense fallback={null}>{children}</React.Suspense>
    </QueryClientProvider>
  );
};

const dateRange = {
  from: new Date(1699626600000),
  to: new Date(1699628400000),
};
const from = encodeURIComponent(toBasicISOString(dateRange.from));
const to = encodeURIComponent(toBasicISOString(dateRange.to));

describe('useGetErrorAnalysisChartData', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => ({}) });
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches the chart with the given parameters', async () => {
    const { result } = renderHook(
      () =>
        useGetErrorAnalysisChartData({
          applicationName: 'TestApp',
          dateRange,
          agentId: 'agent-1',
          groupBy: 'uriTemplate',
        }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(
      `${END_POINTS.ERROR_ANALYSIS_CHART}?applicationName=TestApp&from=${from}&to=${to}&agentId=agent-1&groupBy=uriTemplate`,
    );
  });

  test('does not fetch without an application name', async () => {
    const { result } = renderHook(() => useGetErrorAnalysisChartData({ dateRange }), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
