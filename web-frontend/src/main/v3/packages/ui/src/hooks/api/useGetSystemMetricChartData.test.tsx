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

import { useGetSystemMetricChartData } from './useGetSystemMetricChartData';

const dateRange = TEST_DATE_RANGE;
const base = { hostGroupName: 'group-1', hostName: 'host-1', dateRange, metricDefinitionId: 'cpu' };

describe('useGetSystemMetricChartData', () => {
  setupFetchMock({});

  test('fetches the chart with the given parameters', async () => {
    const { result } = renderHook(() => useGetSystemMetricChartData(base), {
      wrapper: createSuspenseWrapper(),
    });

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.SYSTEM_METRIC_CHART}?hostGroupName=group-1&hostName=host-1&metricDefinitionId=cpu&from=${ENCODED_FROM}&to=${ENCODED_TO}`,
    );
  });

  test('includes tags for a tag group metric', async () => {
    const { result } = renderHook(
      () => useGetSystemMetricChartData({ ...base, tagGroup: true, tags: 'cpu=0' }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect(getFetchedUrl()).toContain('tags=cpu%3D0');
  });

  test('does not fetch a tag group metric until tags are chosen', async () => {
    const { result } = renderHook(
      () => useGetSystemMetricChartData({ ...base, tagGroup: true, tags: '' }),
      { wrapper: createSuspenseWrapper() },
    );

    await expectNoFetch(result);
  });
});
