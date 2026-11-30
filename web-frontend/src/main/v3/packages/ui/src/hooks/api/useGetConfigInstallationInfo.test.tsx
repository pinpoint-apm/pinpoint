import { afterEach, beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import { useGetConfigInstallationInfo } from './useGetConfigInstallationInfo';

const createWrapper = () => {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return ({ children }: { children: React.ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
};

describe('useGetConfigInstallationInfo', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  test('fetches the installation info endpoint and returns the parsed response', async () => {
    (global.fetch as Mock).mockResolvedValueOnce({
      ok: true,
      json: async () => ({ code: 0, message: { version: '3.0.0' } }),
    });

    const { result } = renderHook(() => useGetConfigInstallationInfo(), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(result.current.data).toEqual({ code: 0, message: { version: '3.0.0' } });
    expect((global.fetch as Mock).mock.calls[0][0]).toBe(END_POINTS.CONFIG_INSTALLATION_INFO);
  });

  test('keeps the 403 status even when the error body is not JSON', async () => {
    (global.fetch as Mock).mockResolvedValueOnce({
      ok: false,
      status: 403,
      json: async () => {
        throw new SyntaxError('Unexpected token <');
      },
    });

    const { result } = renderHook(() => useGetConfigInstallationInfo(), {
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current.isError).toBe(true));
    expect(result.current.error).toMatchObject({ status: 403 });
    expect(result.current.error).toBeInstanceOf(Error);
  });
});
