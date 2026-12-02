import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetSystemMetricTagsData } from './useGetSystemMetricTagsData';

describe('useGetSystemMetricTagsData', () => {
  setupFetchMock([]);

  test('fetches tags of the given metric', async () => {
    const { result } = renderHook(
      () =>
        useGetSystemMetricTagsData({
          hostGroupName: 'group-1',
          hostName: 'host-1',
          metricDefinitionId: 'cpu',
        }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual([]));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.SYSTEM_METRIC_TAGS}?hostGroupName=group-1&hostName=host-1&metricDefinitionId=cpu`,
    );
  });

  test('does not fetch when the metric has no tag group (empty metricDefinitionId)', async () => {
    const { result } = renderHook(
      () =>
        useGetSystemMetricTagsData({
          hostGroupName: 'group-1',
          hostName: 'host-1',
          metricDefinitionId: '',
        }),
      { wrapper: createSuspenseWrapper() },
    );

    await expectNoFetch(result);
  });
});
