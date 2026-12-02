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

import { useGetActiveThreadDump } from './useGetActiveThreadDump';

const params = {
  applicationName: 'TestApp',
  agentId: 'agent-1',
  threadName: 'http-nio-8080-exec-1',
  localTraceId: 42,
};

describe('useGetActiveThreadDump', () => {
  setupFetchMock();

  test('fetches the thread dump with the given parameters', async () => {
    const response = { code: 0, message: { threadDumpData: [] } };
    mockFetchResponse(response);

    const { result } = renderHook(() => useGetActiveThreadDump(params), {
      wrapper: createSuspenseWrapper(),
    });

    await waitFor(() => expect(result.current?.data).toEqual(response));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.ACTIVE_THREAD_DUMP}?applicationName=TestApp&agentId=agent-1&threadName=http-nio-8080-exec-1&localTraceId=42`,
    );
  });

  test('does not fetch until a thread is selected', async () => {
    const { result } = renderHook(
      () => useGetActiveThreadDump({ applicationName: 'TestApp', agentId: 'agent-1' }),
      { wrapper: createSuspenseWrapper() },
    );

    await expectNoFetch(result);
  });
});
