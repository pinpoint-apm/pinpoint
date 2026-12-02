import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';

import { useGetTransactionTraceServerMap } from './useGetTransactionTraceServerMap';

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

describe('useGetTransactionTraceServerMap', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    (global.fetch as Mock).mockResolvedValue({
      ok: true,
      json: async () => ({ applicationMapData: {} }),
    });
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches the trace server map with the given parameters', async () => {
    const { result } = renderHook(
      () =>
        useGetTransactionTraceServerMap({
          agentId: 'agent-1',
          spanId: '123',
          traceId: 't1',
          focusTimestamp: 1699626600000,
          useStatisticsAgentState: true,
        }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({ applicationMapData: {} }));
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(
      `${END_POINTS.TRANSACTION_TRACE_SERVER_MAP}?agentId=agent-1&spanId=123&traceId=t1&focusTimestamp=1699626600000&useStatisticsAgentState=true`,
    );
  });

  test('uses the link endpoint when link ids are given', async () => {
    const { result } = renderHook(
      () =>
        useGetTransactionTraceServerMap({
          spanId: '123',
          traceId: 't1',
          linkTraceId: 'lt1',
          linkSpanId: 'ls1',
        }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({ applicationMapData: {} }));
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(
      `${END_POINTS.TRANSACTION_TRACE_SERVER_MAP_LINK}?spanId=123&traceId=t1&linkTraceId=lt1&linkSpanId=ls1`,
    );
  });
});
