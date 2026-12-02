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

import { useGetInspectorApplicationDataSourceChartData } from './useGetInspectorApplicationDataSourceChartData';

const application = { applicationName: 'TestApp', serviceType: 'SPRING_BOOT' };
const dateRange = TEST_DATE_RANGE;

describe('useGetInspectorApplicationDataSourceChartData', () => {
  setupFetchMock({});

  test('fetches the application data source chart with the given parameters', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorApplicationDataSourceChartData({
          application,
          dateRange,
          metricDefinitionId: 'dataSource',
        }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.INSPECTOR_APPLICATION_DATA_SOURCE_CHART}?applicationName=TestApp&serviceTypeName=SPRING_BOOT&from=${ENCODED_FROM}&to=${ENCODED_TO}&metricDefinitionId=dataSource`,
    );
  });

  test('does not fetch without an application', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorApplicationDataSourceChartData({
          application: null,
          dateRange,
          metricDefinitionId: 'dataSource',
        }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await expectNoFetch(result);
  });
});
