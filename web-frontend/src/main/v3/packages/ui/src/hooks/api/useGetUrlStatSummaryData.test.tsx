import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  TEST_DATE_RANGE,
  ENCODED_FROM,
  ENCODED_TO,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetUrlStatSummaryData } from './useGetUrlStatSummaryData';

const dateRange = TEST_DATE_RANGE;

describe('useGetUrlStatSummaryData', () => {
  setupFetchMock([]);

  test('fetches the summary with default sort and count when they are not given', async () => {
    const { result } = renderHook(
      () => useGetUrlStatSummaryData({ applicationName: 'TestApp', dateRange }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual([]));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.URL_STATISTIC_SUMMARY}?applicationName=TestApp&from=${ENCODED_FROM}&to=${ENCODED_TO}&isDesc=true&count=50&orderby=totalCount`,
    );
  });

  test('passes agentId, sort, count and type through to the query', async () => {
    const { result } = renderHook(
      () =>
        useGetUrlStatSummaryData({
          applicationName: 'TestApp',
          dateRange,
          agentId: 'agent-1',
          orderBy: 'apdex',
          isDesc: false,
          count: 100,
          type: 'apdex',
        }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual([]));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.URL_STATISTIC_SUMMARY}?applicationName=TestApp&from=${ENCODED_FROM}&to=${ENCODED_TO}&agentId=agent-1&isDesc=false&count=100&type=apdex&orderby=apdex`,
    );
  });

  test('does not fetch without an application name', async () => {
    const { result } = renderHook(() => useGetUrlStatSummaryData({ dateRange }), {
      wrapper: createSuspenseWrapper(),
    });

    await expectNoFetch(result);
  });
});
