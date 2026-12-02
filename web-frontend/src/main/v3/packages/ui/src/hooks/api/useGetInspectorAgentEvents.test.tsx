import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import { toBasicISOString } from '@pinpoint-fe/ui/src/utils';

import { useGetInspectorAgentEvents } from './useGetInspectorAgentEvents';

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
const from = encodeURIComponent(toBasicISOString(dateRange.from));
const to = encodeURIComponent(toBasicISOString(dateRange.to));

describe('useGetInspectorAgentEvents', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => ({}) });
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches events of the agent in the given range', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorAgentEvents({
          agentId: 'agent-1',
          range: [dateRange.from.getTime(), dateRange.to.getTime()],
        }),
      {
        wrapper: createWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect((global.fetch as Mock).mock.calls[0][0]).toBe(
      `${END_POINTS.INSPECTOR_AGENT_EVENTS}?agentId=agent-1&from=${from}&to=${to}&exclude=10199`,
    );
  });

  test('does not fetch without an agent id', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorAgentEvents({ range: [dateRange.from.getTime(), dateRange.to.getTime()] }),
      {
        wrapper: createWrapper(),
      },
    );

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
