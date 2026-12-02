import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import { toBasicISOString } from '@pinpoint-fe/ui/src/utils';

import { useGetUrlStatChartData } from './useGetUrlStatChartData';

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

describe('useGetUrlStatChartData', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches the chart with the given parameters', async () => {
    const response = { timestamp: [], metricValueGroups: [] };
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => response });

    const { result } = renderHook(
      () =>
        useGetUrlStatChartData({
          applicationName: 'TestApp',
          dateRange,
          agentId: 'agent-1',
          type: 'total',
          uri: '/api/users',
        }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual(response));
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(
      `${END_POINTS.URL_STATISTIC_CHART}?applicationName=TestApp&from=${from}&to=${to}&type=total&uri=%2Fapi%2Fusers&agentId=agent-1`,
    );
  });

  test('does not fetch until a uri is selected', async () => {
    const { result } = renderHook(
      () => useGetUrlStatChartData({ applicationName: 'TestApp', dateRange, type: 'total' }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
