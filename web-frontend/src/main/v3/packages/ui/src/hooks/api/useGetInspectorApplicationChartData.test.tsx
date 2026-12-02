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

import { useGetInspectorApplicationChartData } from './useGetInspectorApplicationChartData';

const application = { applicationName: 'TestApp', serviceType: 'SPRING_BOOT' };
const dateRange = TEST_DATE_RANGE;

describe('useGetInspectorApplicationChartData', () => {
  setupFetchMock({});

  test('fetches the application chart with the given parameters', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorApplicationChartData({
          application,
          dateRange,
          version: 'v2',
          metricDefinitionId: 'heap',
        }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.INSPECTOR_APPLICATION_CHART}?applicationName=TestApp&serviceTypeName=SPRING_BOOT&from=${ENCODED_FROM}&to=${ENCODED_TO}&metricDefinitionId=heap&version=v2`,
    );
  });

  test('does not fetch without an application', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorApplicationChartData({
          application: null,
          dateRange,
          metricDefinitionId: 'heap',
        }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await expectNoFetch(result);
  });
});
