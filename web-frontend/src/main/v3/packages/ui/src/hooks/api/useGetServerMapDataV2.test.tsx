import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor, act } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';

import { toBasicISOString } from '@pinpoint-fe/ui/src/utils';
import { useGetServerMapDataV2 } from './useGetServerMapDataV2';

const createWrapper = () => {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return ({ children }: { children: React.ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
};

const baseParams = {
  dateRange: { from: new Date('2023-11-10T14:30:00Z'), to: new Date('2023-11-10T15:00:00Z') },
  application: { applicationName: 'TestApp', serviceType: 'SPRING_BOOT' },
  queryOption: { inbound: 1, outbound: 1, wasOnly: false, bidirectional: false },
};

describe('useGetServerMapDataV2', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches the server map with the application and time range in the query', async () => {
    (global.fetch as Mock).mockResolvedValue({
      ok: true,
      json: async () => ({ applicationMapData: {} }),
    });

    const { result } = renderHook(
      () =>
        useGetServerMapDataV2({ ...baseParams, shouldPoll: false, useStatisticsAgentState: true }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(global.fetch).toHaveBeenCalled());

    const calledUrl = (global.fetch as Mock).mock.calls[0][0] as string;
    const from = encodeURIComponent(toBasicISOString(baseParams.dateRange.from));
    const to = encodeURIComponent(toBasicISOString(baseParams.dateRange.to));
    expect(calledUrl).toBe(
      `${END_POINTS.SERVER_MAP_DATA_V2}?from=${from}&to=${to}&calleeRange=1&callerRange=1&wasOnly=false&bidirectional=false&useStatisticsAgentState=true&serviceTypeName=SPRING_BOOT&applicationName=TestApp`,
    );
    await waitFor(() => expect(result.current.data).toEqual({ applicationMapData: {} }));
  });

  test('does not fetch when useStatisticsAgentState is undefined', async () => {
    const { result } = renderHook(
      () => useGetServerMapDataV2({ ...baseParams, shouldPoll: false }),
      { wrapper: createWrapper() },
    );

    await act(async () => {
      await Promise.resolve();
    });

    expect(global.fetch).not.toHaveBeenCalled();
    expect(result.current.data).toBeUndefined();
  });

  test('does not fetch when no application is selected', async () => {
    renderHook(
      () =>
        useGetServerMapDataV2({
          ...baseParams,
          application: null,
          shouldPoll: false,
          useStatisticsAgentState: true,
        }),
      { wrapper: createWrapper() },
    );

    await act(async () => {
      await Promise.resolve();
    });

    expect(global.fetch).not.toHaveBeenCalled();
  });

  test('refetches when the query option changes', async () => {
    (global.fetch as Mock).mockResolvedValue({
      ok: true,
      json: async () => ({ applicationMapData: {} }),
    });

    const { rerender } = renderHook(
      ({ inbound }: { inbound: number }) =>
        useGetServerMapDataV2({
          ...baseParams,
          queryOption: { ...baseParams.queryOption, inbound },
          shouldPoll: false,
          useStatisticsAgentState: true,
        }),
      { wrapper: createWrapper(), initialProps: { inbound: 1 } },
    );

    await waitFor(() => expect(global.fetch).toHaveBeenCalledTimes(1));
    rerender({ inbound: 2 });

    await waitFor(() => expect(global.fetch).toHaveBeenCalledTimes(2));
    expect((global.fetch as Mock).mock.calls[1][0]).toContain('calleeRange=2');
  });
});
