import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetSystemMetricMetricInfoData } from './useGetSystemMetricMetricInfoData';

describe('useGetSystemMetricMetricInfoData', () => {
  setupFetchMock([]);

  test('fetches metric info of the given host', async () => {
    const { result } = renderHook(
      () => useGetSystemMetricMetricInfoData({ hostGroupName: 'group-1', hostName: 'host-1' }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual([]));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.SYSTEM_METRIC_METRIC_INFO}?hostGroupName=group-1&hostName=host-1`,
    );
  });

  test('does not fetch until a host is selected', async () => {
    const { result } = renderHook(
      () => useGetSystemMetricMetricInfoData({ hostGroupName: 'group-1' }),
      { wrapper: createSuspenseWrapper() },
    );

    await expectNoFetch(result);
  });
});
