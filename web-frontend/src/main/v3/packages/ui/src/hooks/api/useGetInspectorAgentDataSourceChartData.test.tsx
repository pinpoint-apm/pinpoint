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

import { useGetInspectorAgentDataSourceChartData } from './useGetInspectorAgentDataSourceChartData';

const application = { applicationName: 'TestApp', serviceType: 'SPRING_BOOT' };
const dateRange = TEST_DATE_RANGE;

describe('useGetInspectorAgentDataSourceChartData', () => {
  setupFetchMock({});

  test('fetches the agent data source chart with the given parameters', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorAgentDataSourceChartData({
          application,
          dateRange,
          agentId: 'agent-1',
          metricDefinitionId: 'dataSource',
        }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.INSPECTOR_AGENT_DATA_SOURCE_CHART}?applicationName=TestApp&serviceTypeName=SPRING_BOOT&agentId=agent-1&from=${ENCODED_FROM}&to=${ENCODED_TO}&metricDefinitionId=dataSource`,
    );
  });

  test('does not fetch without an agent id', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorAgentDataSourceChartData({
          application,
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
