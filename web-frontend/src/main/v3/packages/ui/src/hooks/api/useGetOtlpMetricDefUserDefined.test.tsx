import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';

import { useGetOtlpMetricDefUserDefined } from './useGetOtlpMetricDefUserDefined';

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

describe('useGetOtlpMetricDefUserDefined', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => ({}) });
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches with the given application name', async () => {
    const { result } = renderHook(
      () => useGetOtlpMetricDefUserDefined({ applicationName: 'TestApp' }),
      {
        wrapper: createWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(`${END_POINTS.OTLP_METRIC_DEF_USER_DEFINED}?applicationName=TestApp`);
  });

  test('does not fetch without an application name', async () => {
    const { result } = renderHook(() => useGetOtlpMetricDefUserDefined({}), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
