import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';

import { useGetActiveThreadLightDump } from './useGetActiveThreadLightDump';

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

describe('useGetActiveThreadLightDump', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches the light dump with the given application name and agent id', async () => {
    const response = { code: 0, message: { threadDumpData: [] } };
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => response });

    const { result } = renderHook(
      () => useGetActiveThreadLightDump({ applicationName: 'TestApp', agentId: 'agent-1' }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual(response));
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(
      `${END_POINTS.ACTIVE_THREAD_LIGHT_DUMP}?applicationName=TestApp&agentId=agent-1`,
    );
  });

  test('does not fetch when agentId is missing', async () => {
    const { result } = renderHook(
      () => useGetActiveThreadLightDump({ applicationName: 'TestApp' }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
