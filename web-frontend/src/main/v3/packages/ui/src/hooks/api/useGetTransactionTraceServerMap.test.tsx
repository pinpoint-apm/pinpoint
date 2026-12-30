import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  setupFetchMock,
  getFetchedUrl,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetTransactionTraceServerMap } from './useGetTransactionTraceServerMap';

describe('useGetTransactionTraceServerMap', () => {
  setupFetchMock({ applicationMapData: {} });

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
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({ applicationMapData: {} }));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.TRANSACTION_TRACE_SERVER_MAP}?agentId=agent-1&spanId=123&traceId=t1&focusTimestamp=1699626600000&useStatisticsAgentState=true`,
    );
  });

  test('fetches without agentId', async () => {
    const { result } = renderHook(
      () => useGetTransactionTraceServerMap({ spanId: '-1', traceId: 't1', focusTimestamp: 0 }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({ applicationMapData: {} }));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.TRANSACTION_TRACE_SERVER_MAP}?spanId=-1&traceId=t1&focusTimestamp=0`,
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
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({ applicationMapData: {} }));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.TRANSACTION_TRACE_SERVER_MAP_LINK}?spanId=123&traceId=t1&linkTraceId=lt1&linkSpanId=ls1`,
    );
  });
});
