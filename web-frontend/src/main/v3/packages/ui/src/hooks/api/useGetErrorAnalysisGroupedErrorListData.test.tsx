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

import { useGetErrorAnalysisGroupedErrorListData } from './useGetErrorAnalysisGroupedErrorListData';

const dateRange = TEST_DATE_RANGE;

describe('useGetErrorAnalysisGroupedErrorListData', () => {
  setupFetchMock([]);

  test('fetches the grouped list with the given parameters', async () => {
    const { result } = renderHook(
      () =>
        useGetErrorAnalysisGroupedErrorListData({
          applicationName: 'TestApp',
          dateRange,
          agentId: 'agent-1',
          groupBy: 'uriTemplate,errorClassName',
        }),
      { wrapper: createSuspenseWrapper() },
    );

    await waitFor(() => expect(result.current?.data).toEqual([]));
    const url = getFetchedUrl();
    expect(url).toBe(
      `${END_POINTS.ERROR_ANALYSIS_GROUPED_ERROR_LIST}?applicationName=TestApp&from=${ENCODED_FROM}&to=${ENCODED_TO}&agentId=agent-1&groupBy=uriTemplate%2CerrorClassName`,
    );
  });

  test('refetches when groupBy changes', async () => {
    const { result, rerender } = renderHook(
      ({ groupBy }: { groupBy: string }) =>
        useGetErrorAnalysisGroupedErrorListData({ applicationName: 'TestApp', dateRange, groupBy }),
      { wrapper: createSuspenseWrapper(), initialProps: { groupBy: 'uriTemplate' } },
    );

    await waitFor(() => expect(result.current?.data).toEqual([]));
    rerender({ groupBy: 'errorClassName' });

    await waitFor(() => expect(global.fetch).toHaveBeenCalledTimes(2));
    expect(getFetchedUrl(1)).toContain('groupBy=errorClassName');
  });

  test('does not fetch without groupBy', async () => {
    const { result } = renderHook(
      () => useGetErrorAnalysisGroupedErrorListData({ applicationName: 'TestApp', dateRange }),
      { wrapper: createSuspenseWrapper() },
    );

    await expectNoFetch(result);
  });
});
