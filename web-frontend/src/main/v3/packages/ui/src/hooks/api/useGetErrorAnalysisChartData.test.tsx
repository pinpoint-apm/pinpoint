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

import { useGetErrorAnalysisChartData } from './useGetErrorAnalysisChartData';

const dateRange = TEST_DATE_RANGE;

describe('useGetErrorAnalysisChartData', () => {
  setupFetchMock({});

  test('fetches the chart with the given parameters', async () => {
    const { result } = renderHook(
      () =>
        useGetErrorAnalysisChartData({
          applicationName: 'TestApp',
          dateRange,
          agentId: 'agent-1',
          groupBy: 'uriTemplate',
        }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.ERROR_ANALYSIS_CHART}?applicationName=TestApp&from=${ENCODED_FROM}&to=${ENCODED_TO}&agentId=agent-1&groupBy=uriTemplate`,
    );
  });

  test('does not fetch without an application name', async () => {
    const { result } = renderHook(() => useGetErrorAnalysisChartData({ dateRange }), {
      wrapper: createSuspenseWrapper(),
    });

    await expectNoFetch(result);
  });
});
