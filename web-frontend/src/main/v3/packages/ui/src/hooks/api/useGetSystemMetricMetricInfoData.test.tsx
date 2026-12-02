import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';

import { useGetSystemMetricMetricInfoData } from './useGetSystemMetricMetricInfoData';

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

describe('useGetSystemMetricMetricInfoData', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => [] });
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches metric info of the given host', async () => {
    const { result } = renderHook(
      () => useGetSystemMetricMetricInfoData({ hostGroupName: 'group-1', hostName: 'host-1' }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual([]));
    expect((global.fetch as Mock).mock.calls[0][0]).toBe(
      `${END_POINTS.SYSTEM_METRIC_METRIC_INFO}?hostGroupName=group-1&hostName=host-1`,
    );
  });

  test('does not fetch until a host is selected', async () => {
    const { result } = renderHook(
      () => useGetSystemMetricMetricInfoData({ hostGroupName: 'group-1' }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
