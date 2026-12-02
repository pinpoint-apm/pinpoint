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

import { useGetInspectorAgentEvents } from './useGetInspectorAgentEvents';

const dateRange = TEST_DATE_RANGE;

describe('useGetInspectorAgentEvents', () => {
  setupFetchMock({});

  test('fetches events of the agent in the given range', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorAgentEvents({
          agentId: 'agent-1',
          range: [dateRange.from.getTime(), dateRange.to.getTime()],
        }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect(getFetchedUrl()).toBe(
      `${END_POINTS.INSPECTOR_AGENT_EVENTS}?agentId=agent-1&from=${ENCODED_FROM}&to=${ENCODED_TO}&exclude=10199`,
    );
  });

  test('does not fetch without an agent id', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorAgentEvents({ range: [dateRange.from.getTime(), dateRange.to.getTime()] }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await expectNoFetch(result);
  });
});
