import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetSystemMetricHostData } from './useGetSystemMetricHostData';

describe('useGetSystemMetricHostData', () => {
  setupFetchMock([]);

  test('fetches hosts of the given host group', async () => {
    const { result } = renderHook(() => useGetSystemMetricHostData({ hostGroupName: 'group-1' }), {
      wrapper: createSuspenseWrapper(),
    });

    await waitFor(() => expect(result.current?.data).toEqual([]));
    expect(getFetchedUrl()).toBe(`${END_POINTS.SYSTEM_METRIC_HOST}?hostGroupName=group-1`);
  });

  test('does not fetch without a host group', async () => {
    const { result } = renderHook(() => useGetSystemMetricHostData({}), {
      wrapper: createSuspenseWrapper(),
    });

    await expectNoFetch(result);
  });
});
