import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  mockFetchResponse,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetTransactionInfo } from './useGetTransactionInfo';

const params = {
  agentId: 'agent-1',
  spanId: '123',
  traceId: 'agent-1^1699626600000^1',
  focusTimestamp: 1699626600000,
};

describe('useGetTransactionInfo', () => {
  setupFetchMock();

  test('fetches the transaction and builds the call tree', async () => {
    const response = {
      callStackIndex: { id: 0, parentId: 1, title: 2 },
      callStack: [
        ['1', null, 'root'],
        ['2', '1', 'child'],
      ],
    };
    mockFetchResponse(response);

    const { result } = renderHook(() => useGetTransactionInfo(params), {
      wrapper: createSuspenseWrapper(),
    });

    await waitFor(() => expect(result.current?.data).toEqual(response));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.TRANSACTION_INFO}?agentId=agent-1&spanId=123&traceId=agent-1%5E1699626600000%5E1&focusTimestamp=1699626600000`,
    );
    expect(result.current.tableData).toHaveLength(1);
    expect(result.current.tableData[0].subRows?.[0].title).toBe('child');
  });

  test('uses the link endpoint when link ids are given, even without agentId', async () => {
    mockFetchResponse({ callStackIndex: {}, callStack: [] });

    const { result } = renderHook(
      () =>
        useGetTransactionInfo({
          spanId: '123',
          traceId: 't1',
          linkTraceId: 'lt1',
          linkSpanId: 'ls1',
        }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).not.toBeNull());
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.TRANSACTION_INFO_LINK}?spanId=123&traceId=t1&linkTraceId=lt1&linkSpanId=ls1`,
    );
  });

  test('fetches without agentId when searching by transaction id', async () => {
    mockFetchResponse({ callStackIndex: {}, callStack: [] });

    const { result } = renderHook(
      () => useGetTransactionInfo({ spanId: '-1', traceId: 't1', focusTimestamp: 0 }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).not.toBeNull());
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.TRANSACTION_INFO}?spanId=-1&traceId=t1&focusTimestamp=0`,
    );
  });

  test('does not fetch without traceId', async () => {
    const { result } = renderHook(
      () => useGetTransactionInfo({ agentId: 'agent-1', spanId: '123' }),
      { wrapper: createSuspenseWrapper() },
    );

    await expectNoFetch(result);
  });
});
