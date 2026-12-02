import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';

import { useGetHeatmapDrag } from './useGetHeatmapDrag';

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
const dragInfo = { x1: 100, x2: 200, y1: 0, y2: 3000 };

describe('useGetHeatmapDrag', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
    (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => ({ metadata: [] }) });
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches with the drag area and application', async () => {
    const { result } = renderHook(() => useGetHeatmapDrag({ application, dragInfo }), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current?.data).toEqual({ metadata: [] }));
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(
      `${END_POINTS.HEATMAP_DRAG}?x1=100&x2=200&y1=0&y2=3000&application=TestApp&serviceTypeName=SPRING_BOOT`,
    );
  });

  test('uses x2 over dragInfo.x2 and maps agentId and a single dot status', async () => {
    const { result } = renderHook(
      () =>
        useGetHeatmapDrag({
          application,
          dragInfo: { ...dragInfo, agentId: 'agent-1', dotStatus: ['failed'] },
          x2: 150,
        }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({ metadata: [] }));
    const [url] = (global.fetch as Mock).mock.calls[0];
    expect(url).toBe(
      `${END_POINTS.HEATMAP_DRAG}?x1=100&x2=150&y1=0&y2=3000&application=TestApp&serviceTypeName=SPRING_BOOT&agentId=agent-1&dotStatus=false`,
    );
  });

  test('sends no dot status when both statuses are selected', async () => {
    const { result } = renderHook(
      () =>
        useGetHeatmapDrag({
          application,
          dragInfo: { ...dragInfo, dotStatus: ['success', 'failed'] },
        }),
      { wrapper: createWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({ metadata: [] }));
    expect((global.fetch as Mock).mock.calls[0][0]).not.toContain('dotStatus');
  });

  test('does not fetch without an application', async () => {
    const { result } = renderHook(() => useGetHeatmapDrag({ application: null, dragInfo }), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current).not.toBeNull());
    expect(result.current.data).toBeNull();
    expect(global.fetch).not.toHaveBeenCalled();
  });
});
