import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import { toBasicISOString } from '@pinpoint-fe/ui/src/utils';

import { useGetSystemMetricChartData } from './useGetSystemMetricChartData';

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
const base = { hostGroupName: 'group-1', hostName: 'host-1', dateRange, metricDefinitionId: 'cpu' };

describe('useGetSystemMetricChartData', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => ({}) });
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches the chart with the given parameters', async () => {
    const { result } = renderHook(() => useGetSystemMetricChartData(base), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect((global.fetch as Mock).mock.calls[0][0]).toBe(
      `${END_POINTS.SYSTEM_METRIC_CHART}?hostGroupName=group-1&hostName=host-1&metricDefinitionId=cpu&from=${from}&to=${to}`,
    );
  });

  test('includes tags for a tag group metric', async () => {
    const { result } = renderHook(
      () => useGetSystemMetricChartData({ ...base, tagGroup: true, tags: 'cpu=0' }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect((global.fetch as Mock).mock.calls[0][0]).toContain('tags=cpu%3D0');
  });

  test('does not fetch a tag group metric until tags are chosen', async () => {
    const { result } = renderHook(
      () => useGetSystemMetricChartData({ ...base, tagGroup: true, tags: '' }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
