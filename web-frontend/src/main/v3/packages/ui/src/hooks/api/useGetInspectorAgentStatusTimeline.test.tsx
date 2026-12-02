import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  TEST_DATE_RANGE,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetInspectorAgentStatusTimeline } from './useGetInspectorAgentStatusTimeline';

const dateRange = TEST_DATE_RANGE;
// 30분 범위의 3배(90분)를 앞으로 넓혀 조회한다.
const totalFrom = dateRange.to.getTime() - 3 * (dateRange.to.getTime() - dateRange.from.getTime());

describe('useGetInspectorAgentStatusTimeline', () => {
  setupFetchMock({});

  test('fetches three times the selected range and returns both ranges', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorAgentStatusTimeline({
          applicationName: 'TestApp',
          agentId: 'agent-1',
          dateRange,
        }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.INSPECTOR_AGENT_STATUS_TIMELINE}?applicationName=TestApp&agentId=agent-1&from=${totalFrom}&to=${dateRange.to.getTime()}&exclude=10199`,
    );
    expect(result.current.totalRange).toEqual([totalFrom, dateRange.to.getTime()]);
    expect(result.current.activeRange).toEqual([dateRange.from.getTime(), dateRange.to.getTime()]);
  });

  test('does not fetch without an agent id', async () => {
    const { result } = renderHook(
      () => useGetInspectorAgentStatusTimeline({ applicationName: 'TestApp', dateRange }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await expectNoFetch(result);
  });
});
