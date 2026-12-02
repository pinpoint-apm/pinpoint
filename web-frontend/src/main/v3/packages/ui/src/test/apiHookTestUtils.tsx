import { afterEach, beforeEach, expect, vi, type Mock } from 'vitest';
import React from 'react';
import { waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { toBasicISOString } from '@pinpoint-fe/ui/src/utils';

// API 훅 테스트가 함께 쓰는 준비 코드. 훅마다 같은 wrapper/fetch mock/날짜를 반복하지 않도록 모았다.

/** useSuspenseQuery 훅을 렌더링할 수 있도록 QueryClient 와 Suspense 로 감싼다. 테스트마다 새 캐시를 쓴다. */
export const createSuspenseWrapper = () => {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return ({ children }: { children: React.ReactNode }) => (
    <QueryClientProvider client={client}>
      <React.Suspense fallback={null}>{children}</React.Suspense>
    </QueryClientProvider>
  );
};

export const TEST_DATE_RANGE = {
  from: new Date(1699626600000),
  to: new Date(1699628400000),
};

/** 쿼리 문자열에 실리는 모양(ISO 8601 Basic, URL 인코딩)의 from/to. */
export const ENCODED_FROM = encodeURIComponent(toBasicISOString(TEST_DATE_RANGE.from));
export const ENCODED_TO = encodeURIComponent(toBasicISOString(TEST_DATE_RANGE.to));

/** 다음 fetch 호출들이 body 를 JSON 응답으로 돌려주게 한다. */
export const mockFetchResponse = (body: unknown) => {
  (global.fetch as Mock).mockResolvedValue({ ok: true, json: async () => body });
};

/** describe 안에서 부른다. 테스트마다 fetch 를 mock 으로 바꾸고, body 가 있으면 그 응답을 기본값으로 둔다. */
export const setupFetchMock = (body?: unknown) => {
  beforeEach(() => {
    global.fetch = vi.fn();
    if (body !== undefined) {
      mockFetchResponse(body);
    }
  });

  afterEach(() => {
    vi.resetAllMocks();
  });
};

/** index 번째 fetch 호출의 URL. */
export const getFetchedUrl = (index = 0) => (global.fetch as Mock).mock.calls[index][0] as string;

/** 쿼리 조건이 모자라 요청 없이 null 로 끝났는지 확인한다. */
export const expectNoFetch = async (result: { current: { data: unknown } | null }) => {
  await waitFor(() => expect(result.current).not.toBeNull());
  expect(result.current?.data).toBeNull();
  expect(global.fetch).not.toHaveBeenCalled();
};
