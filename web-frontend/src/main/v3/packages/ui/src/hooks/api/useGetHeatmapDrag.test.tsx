import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetHeatmapDrag } from './useGetHeatmapDrag';

const application = { applicationName: 'TestApp', serviceType: 'SPRING_BOOT' };
const dragInfo = { x1: 100, x2: 200, y1: 0, y2: 3000 };

describe('useGetHeatmapDrag', () => {
  setupFetchMock({ metadata: [] });

  test('fetches with the drag area and application', async () => {
    const { result } = renderHook(() => useGetHeatmapDrag({ application, dragInfo }), {
      wrapper: createSuspenseWrapper(),
    });

    await waitFor(() => expect(result.current?.data).toEqual({ metadata: [] }));
    const url = getFetchedUrl();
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
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({ metadata: [] }));
    const url = getFetchedUrl();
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
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual({ metadata: [] }));
    expect(getFetchedUrl()).not.toContain('dotStatus');
  });

  test('does not fetch without an application', async () => {
    const { result } = renderHook(() => useGetHeatmapDrag({ application: null, dragInfo }), {
      wrapper: createSuspenseWrapper(),
    });

    await expectNoFetch(result);
  });
});
