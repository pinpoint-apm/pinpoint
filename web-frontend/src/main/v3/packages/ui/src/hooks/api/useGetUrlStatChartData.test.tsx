import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  TEST_DATE_RANGE,
  ENCODED_FROM,
  ENCODED_TO,
  mockFetchResponse,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetUrlStatChartData } from './useGetUrlStatChartData';

const dateRange = TEST_DATE_RANGE;

describe('useGetUrlStatChartData', () => {
  setupFetchMock();

  test('fetches the chart with the given parameters', async () => {
    const response = { timestamp: [], metricValueGroups: [] };
    mockFetchResponse(response);

    const { result } = renderHook(
      () =>
        useGetUrlStatChartData({
          applicationName: 'TestApp',
          dateRange,
          agentId: 'agent-1',
          type: 'total',
          uri: '/api/users',
        }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual(response));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.URL_STATISTIC_CHART}?applicationName=TestApp&from=${ENCODED_FROM}&to=${ENCODED_TO}&type=total&uri=%2Fapi%2Fusers&agentId=agent-1`,
    );
  });

  test('does not fetch until a uri is selected', async () => {
    const { result } = renderHook(
      () => useGetUrlStatChartData({ applicationName: 'TestApp', dateRange, type: 'total' }),
      { wrapper: createSuspenseWrapper() },
    );

    await expectNoFetch(result);
  });
});
