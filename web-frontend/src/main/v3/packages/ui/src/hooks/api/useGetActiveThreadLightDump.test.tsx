import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  mockFetchResponse,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetActiveThreadLightDump } from './useGetActiveThreadLightDump';

describe('useGetActiveThreadLightDump', () => {
  setupFetchMock();

  test('fetches the light dump with the given application name and agent id', async () => {
    const response = { code: 0, message: { threadDumpData: [] } };
    mockFetchResponse(response);

    const { result } = renderHook(
      () => useGetActiveThreadLightDump({ applicationName: 'TestApp', agentId: 'agent-1' }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual(response));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.ACTIVE_THREAD_LIGHT_DUMP}?applicationName=TestApp&agentId=agent-1`,
    );
  });

  test('does not fetch when agentId is missing', async () => {
    const { result } = renderHook(
      () => useGetActiveThreadLightDump({ applicationName: 'TestApp' }),
      { wrapper: createSuspenseWrapper() },
    );

    await expectNoFetch(result);
  });
});
