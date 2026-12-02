import { describe, expect, test } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  setupFetchMock,
  getFetchedUrl,
  expectNoFetch,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';

import { useGetOtlpMetricDefUserDefined } from './useGetOtlpMetricDefUserDefined';

describe('useGetOtlpMetricDefUserDefined', () => {
  setupFetchMock({});

  test('fetches with the given application name', async () => {
    const { result } = renderHook(
      () => useGetOtlpMetricDefUserDefined({ applicationName: 'TestApp' }),
      {
        wrapper: createSuspenseWrapper(),
      },
    );

    await waitFor(() => expect(result.current?.data).toEqual({}));
    const url = getFetchedUrl();
    expect(url).toBe(`${END_POINTS.OTLP_METRIC_DEF_USER_DEFINED}?applicationName=TestApp`);
  });

  test('does not fetch without an application name', async () => {
    const { result } = renderHook(() => useGetOtlpMetricDefUserDefined({}), {
      wrapper: createSuspenseWrapper(),
    });

    await expectNoFetch(result);
  });
});
