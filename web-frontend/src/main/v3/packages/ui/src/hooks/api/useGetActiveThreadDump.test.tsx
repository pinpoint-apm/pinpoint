import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';

import { useGetActiveThreadDump } from './useGetActiveThreadDump';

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

const params = {
  applicationName: 'TestApp',
  agentId: 'agent-1',
  threadName: 'http-nio-8080-exec-1',
  localTraceId: 42,
};

describe('useGetActiveThreadDump', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches the thread dump with the given parameters', async () => {
    const response = { code: 0, message: { threadDumpData: [] } };
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => response });

    const { result } = renderHook(() => useGetActiveThreadDump(params), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current?.data).toEqual(response));
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(
      `${END_POINTS.ACTIVE_THREAD_DUMP}?applicationName=TestApp&agentId=agent-1&threadName=http-nio-8080-exec-1&localTraceId=42`,
    );
  });

  test('does not fetch until a thread is selected', async () => {
    const { result } = renderHook(
      () => useGetActiveThreadDump({ applicationName: 'TestApp', agentId: 'agent-1' }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
