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

import { useGetErrorAnalysisErrorListData } from './useGetErrorAnalysisErrorListData';

const dateRange = TEST_DATE_RANGE;

describe('useGetErrorAnalysisErrorListData', () => {
  setupFetchMock([]);

  test('fetches the error list with default sort and count when they are not given', async () => {
    const { result } = renderHook(
      () => useGetErrorAnalysisErrorListData({ applicationName: 'TestApp', dateRange }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual([]));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.ERROR_ANALYSIS_ERROR_LIST}?applicationName=TestApp&from=${ENCODED_FROM}&to=${ENCODED_TO}&isDesc=true&count=50&orderBy=timestamp`,
    );
  });

  test('passes agentId, sort and count through to the query', async () => {
    const { result } = renderHook(
      () =>
        useGetErrorAnalysisErrorListData({
          applicationName: 'TestApp',
          dateRange,
          agentId: 'agent-1',
          orderBy: 'errorClassName',
          isDesc: false,
          count: 100,
        }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual([]));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.ERROR_ANALYSIS_ERROR_LIST}?applicationName=TestApp&from=${ENCODED_FROM}&to=${ENCODED_TO}&agentId=agent-1&isDesc=false&count=100&orderBy=errorClassName`,
    );
  });

  test('does not fetch without an application name', async () => {
    const { result } = renderHook(() => useGetErrorAnalysisErrorListData({ dateRange }), {
      wrapper: createSuspenseWrapper(),
    });

    await expectNoFetch(result);
  });
});
