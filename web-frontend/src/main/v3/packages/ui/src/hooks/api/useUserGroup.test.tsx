import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';

vi.mock('./reactQueryHelper', () => {
  const parseResponseError = vi.fn(async () => {
    throw new Error('parsed error');
  });
  const request = async (url: string, init?: RequestInit) => {
    const response = await fetch(url, init);
    if (!response.ok) {
      await parseResponseError();
    }
    return response;
  };
  return {
    queryFn: (url: string) => async () => {
      const response = await fetch(url);
      return response.json();
    },
    parseResponseError,
    request,
    requestJson: async (url: string, init?: RequestInit) => (await request(url, init)).json(),
  };
});

import { usePostUserGroup, useDeleteUserGroup } from './useUserGroup';

const createWrapper = () => {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return ({ children }: { children: React.ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
};

describe('useUserGroup mutations', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  test('usePostUserGroup POSTs and invokes onCompleteSubmit with the group id', async () => {
    (global.fetch as Mock).mockResolvedValueOnce({ ok: true, json: async () => ({}) });
    const onCompleteSubmit = vi.fn();
    const onError = vi.fn();

    const { result } = renderHook(() => usePostUserGroup({ onCompleteSubmit, onError }), {
      wrapper: createWrapper(),
    });

    await result.current.onSubmit({ id: 'group-1' } as never);

    expect(global.fetch).toHaveBeenCalledWith(
      END_POINTS.CONFIG_USER_GROUP,
      expect.objectContaining({ method: 'POST' }),
    );
    expect(onCompleteSubmit).toHaveBeenCalledWith('group-1');
    expect(onError).not.toHaveBeenCalled();
  });

  test('usePostUserGroup invokes onError when the request fails', async () => {
    (global.fetch as Mock).mockResolvedValueOnce({ ok: false, json: async () => ({}) });
    const onCompleteSubmit = vi.fn();
    const onError = vi.fn();

    const { result } = renderHook(() => usePostUserGroup({ onCompleteSubmit, onError }), {
      wrapper: createWrapper(),
    });

    await result.current.onSubmit({ id: 'group-1' } as never);

    await waitFor(() => expect(onError).toHaveBeenCalled());
    expect(onCompleteSubmit).not.toHaveBeenCalled();
  });

  test('useDeleteUserGroup DELETEs and invokes onCompleteRemove', async () => {
    (global.fetch as Mock).mockResolvedValueOnce({ ok: true, json: async () => ({}) });
    const onCompleteRemove = vi.fn();

    const { result } = renderHook(() => useDeleteUserGroup({ onCompleteRemove }), {
      wrapper: createWrapper(),
    });

    await result.current.onRemove({ id: 'group-1' } as never);

    expect(global.fetch).toHaveBeenCalledWith(
      END_POINTS.CONFIG_USER_GROUP,
      expect.objectContaining({ method: 'DELETE' }),
    );
    expect(onCompleteRemove).toHaveBeenCalled();
  });
});
