import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';

import { useGetInspectorAgentStatusTimeline } from './useGetInspectorAgentStatusTimeline';

const createWrapper = () => {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return ({ children }: { children: React.ReactNode }) => (
    <QueryClientProvider client={client}>
      <React.Suspense fallback={null}>{children}</React.Suspense>
    </QueryClientProvider>
  );
};

const dateRange = {
  from: new Date(1699626600000),
  to: new Date(1699628400000),
};
// 30분 범위의 3배(90분)를 앞으로 넓혀 조회한다.
const totalFrom = dateRange.to.getTime() - 3 * (dateRange.to.getTime() - dateRange.from.getTime());

describe('useGetInspectorAgentStatusTimeline', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => ({}) });
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches three times the selected range and returns both ranges', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorAgentStatusTimeline({
          applicationName: 'TestApp',
          agentId: 'agent-1',
          dateRange,
        }),
      {
        wrapper: createWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect((global.fetch as Mock).mock.calls[0][0]).toBe(
      `${END_POINTS.INSPECTOR_AGENT_STATUS_TIMELINE}?applicationName=TestApp&agentId=agent-1&from=${totalFrom}&to=${dateRange.to.getTime()}&exclude=10199`,
    );
    expect(result.current.totalRange).toEqual([totalFrom, dateRange.to.getTime()]);
    expect(result.current.activeRange).toEqual([dateRange.from.getTime(), dateRange.to.getTime()]);
  });

  test('does not fetch without an agent id', async () => {
    const { result } = renderHook(
      () => useGetInspectorAgentStatusTimeline({ applicationName: 'TestApp', dateRange }),
      {
        wrapper: createWrapper(),
      },
    );

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
