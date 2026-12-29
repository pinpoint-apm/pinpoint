import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor, act } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { getDefaultStore } from 'jotai';
import { configurationAtom } from '@pinpoint-fe/ui/src/atoms';
import { Configuration, END_POINTS, EXPERIMENTAL_CONFIG_KEYS } from '@pinpoint-fe/ui/src/constants';

vi.mock('../searchParameters', () => ({
  useFilteredMapParameters: vi.fn(),
}));

import { useFilteredMapParameters } from '../searchParameters';
import { useGetFilteredServerMapData } from './useGetFilteredServerMapData';

const createWrapper = () => {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return ({ children }: { children: React.ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
};

const baseParams = {
  search: '',
  dateRange: { from: new Date('2023-11-10T14:30:00Z'), to: new Date('2023-11-10T15:00:00Z') },
  searchParameters: { filter: '[{"a":"b"}]', hint: '' },
  application: { applicationName: 'TestApp', serviceType: 'SPRING_BOOT' },
  parsedFilters: [],
  parsedHint: {},
};

describe('useGetFilteredServerMapData', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    (useFilteredMapParameters as Mock).mockReturnValue(baseParams);
  });

  afterEach(() => {
    vi.resetAllMocks();
    window.localStorage.clear();
    getDefaultStore().set(configurationAtom, undefined);
  });

  test('fetches the filtered server map with application and filter in the query', async () => {
    (global.fetch as Mock).mockResolvedValue({
      ok: true,
      json: async () => ({ applicationMapData: {} }),
    });

    const { result } = renderHook(() => useGetFilteredServerMapData(false), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(global.fetch).toHaveBeenCalled());

    const calledUrl = (global.fetch as Mock).mock.calls[0][0] as string;
    expect(calledUrl).toContain(END_POINTS.FILTERED_SERVER_MAP_DATA);
    expect(calledUrl).toContain('applicationName=TestApp');
    expect(calledUrl).toContain('serviceTypeName=SPRING_BOOT');
    await waitFor(() => expect(result.current.data).toEqual({ applicationMapData: {} }));
  });

  test.each([
    { stored: null, server: true, expected: true },
    { stored: null, server: false, expected: false },
    { stored: false, server: true, expected: false },
    { stored: true, server: false, expected: true },
  ])(
    'sends useStatisticsAgentState=$expected when the user picked $stored and the server says $server',
    async ({ stored, server, expected }) => {
      if (stored !== null) {
        window.localStorage.setItem(
          EXPERIMENTAL_CONFIG_KEYS.USE_STATISTICS_AGENT_STATE,
          String(stored),
        );
      }
      getDefaultStore().set(configurationAtom, {
        'experimental.useStatisticsAgentState.value': server,
      } as unknown as Configuration);
      (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => ({}) });

      renderHook(() => useGetFilteredServerMapData(false), { wrapper: createWrapper() });

      await waitFor(() => expect(global.fetch).toHaveBeenCalled());
      expect((global.fetch as Mock).mock.calls[0][0]).toContain(
        `useStatisticsAgentState=${expected}`,
      );
    },
  );

  test('does not fetch while paused', async () => {
    renderHook(() => useGetFilteredServerMapData(true), { wrapper: createWrapper() });

    await act(async () => {
      await Promise.resolve();
    });

    expect(global.fetch).not.toHaveBeenCalled();
  });

  test('does not fetch when the filter is missing', async () => {
    (useFilteredMapParameters as Mock).mockReturnValue({
      ...baseParams,
      searchParameters: { filter: undefined, hint: '' },
    });

    renderHook(() => useGetFilteredServerMapData(false), { wrapper: createWrapper() });

    await act(async () => {
      await Promise.resolve();
    });

    expect(global.fetch).not.toHaveBeenCalled();
  });
});
