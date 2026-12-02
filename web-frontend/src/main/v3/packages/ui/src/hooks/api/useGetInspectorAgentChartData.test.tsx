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

import { useGetInspectorAgentChartData } from './useGetInspectorAgentChartData';

const application = { applicationName: 'TestApp', serviceType: 'SPRING_BOOT' };
const dateRange = TEST_DATE_RANGE;

describe('useGetInspectorAgentChartData', () => {
  setupFetchMock({});

  test('fetches the agent chart with the given parameters', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorAgentChartData({
          application,
          dateRange,
          agentId: 'agent-1',
          version: 'v2',
          metricDefinitionId: 'heap',
        }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.INSPECTOR_AGENT_CHART}?applicationName=TestApp&serviceTypeName=SPRING_BOOT&agentId=agent-1&from=${ENCODED_FROM}&to=${ENCODED_TO}&metricDefinitionId=heap&version=v2`,
    );
  });

  test('does not fetch without an agent id', async () => {
    const { result } = renderHook(
      () => useGetInspectorAgentChartData({ application, dateRange, metricDefinitionId: 'heap' }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await expectNoFetch(result);
  });
});
