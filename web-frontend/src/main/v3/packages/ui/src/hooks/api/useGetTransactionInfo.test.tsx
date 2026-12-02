import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';

import { useGetTransactionInfo } from './useGetTransactionInfo';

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
  agentId: 'agent-1',
  spanId: '123',
  traceId: 'agent-1^1699626600000^1',
  focusTimestamp: 1699626600000,
};

describe('useGetTransactionInfo', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches the transaction and builds the call tree', async () => {
    const response = {
      callStackIndex: { id: 0, parentId: 1, title: 2 },
      callStack: [
        ['1', null, 'root'],
        ['2', '1', 'child'],
      ],
    };
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => response });

    const { result } = renderHook(() => useGetTransactionInfo(params), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current?.data).toEqual(response));
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(
      `${END_POINTS.TRANSACTION_INFO}?agentId=agent-1&spanId=123&traceId=agent-1%5E1699626600000%5E1&focusTimestamp=1699626600000`,
    );
    expect(result.current.tableData).toHaveLength(1);
    expect(result.current.tableData[0].subRows?.[0].title).toBe('child');
  });

  test('uses the link endpoint when link ids are given, even without agentId', async () => {
    (global.fetch as Mock).mockResolvedValue({
      ok: true,
      json: async () => ({ callStackIndex: {}, callStack: [] }),
    });

    const { result } = renderHook(
      () =>
        useGetTransactionInfo({
          spanId: '123',
          traceId: 't1',
          linkTraceId: 'lt1',
          linkSpanId: 'ls1',
        }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current?.data).not.toBeNull());
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(
      `${END_POINTS.TRANSACTION_INFO_LINK}?spanId=123&traceId=t1&linkTraceId=lt1&linkSpanId=ls1`,
    );
  });

  test('does not fetch without agentId when there are no link ids', async () => {
    const { result } = renderHook(() => useGetTransactionInfo({ spanId: '123', traceId: 't1' }), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
