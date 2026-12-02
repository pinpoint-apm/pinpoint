import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  TEST_DATE_RANGE,
  ENCODED_TO,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetInspectorAgentInfoData } from './useGetInspectorAgentInfoData';

const dateRange = TEST_DATE_RANGE;

describe('useGetInspectorAgentInfoData', () => {
  setupFetchMock({});

  test('fetches agent info at the end of the date range', async () => {
    const { result } = renderHook(
      () => useGetInspectorAgentInfoData({ agentId: 'agent-1', dateRange }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.INSPECTOR_AGENT_INFO}?agentId=agent-1&timestamp=${ENCODED_TO}`,
    );
  });

  test('does not fetch without an agent id', async () => {
    const { result } = renderHook(() => useGetInspectorAgentInfoData({ dateRange }), {
      wrapper: createSuspenseWrapper(),
    });

    await expectNoFetch(result);
  });
});
