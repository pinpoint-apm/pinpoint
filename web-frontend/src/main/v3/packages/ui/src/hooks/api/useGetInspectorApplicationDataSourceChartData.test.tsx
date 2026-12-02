import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import { toBasicISOString } from '@pinpoint-fe/ui/src/utils';

import { useGetInspectorApplicationDataSourceChartData } from './useGetInspectorApplicationDataSourceChartData';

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

const application = { applicationName: 'TestApp', serviceType: 'SPRING_BOOT' };
const dateRange = {
  from: new Date(1699626600000),
  to: new Date(1699628400000),
};
const from = encodeURIComponent(toBasicISOString(dateRange.from));
const to = encodeURIComponent(toBasicISOString(dateRange.to));

describe('useGetInspectorApplicationDataSourceChartData', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => ({}) });
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches the application data source chart with the given parameters', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorApplicationDataSourceChartData({
          application,
          dateRange,
          metricDefinitionId: 'dataSource',
        }),
      {
        wrapper: createWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    expect((global.fetch as Mock).mock.calls[0][0]).toBe(
      `${END_POINTS.INSPECTOR_APPLICATION_DATA_SOURCE_CHART}?applicationName=TestApp&serviceTypeName=SPRING_BOOT&from=${from}&to=${to}&metricDefinitionId=dataSource`,
    );
  });

  test('does not fetch without an application', async () => {
    const { result } = renderHook(
      () =>
        useGetInspectorApplicationDataSourceChartData({
          application: null,
          dateRange,
          metricDefinitionId: 'dataSource',
        }),
      {
        wrapper: createWrapper(),
      },
    );

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
