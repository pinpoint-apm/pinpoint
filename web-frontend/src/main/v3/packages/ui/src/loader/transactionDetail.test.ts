import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';
import { makeArgs } from './__fixtures__/loaderArgs';
import { transactionDetailRouteLoader } from './transactionDetail';
import { APP_PATH } from '@pinpoint-fe/ui/src/constants';

vi.mock('react-router', async (importOriginal) => ({
  // 경로에서 serviceName을 읽을 때 라우트 매칭(`matchRoutes`)을 쓰므로 실제 모듈을 둔다.
  ...(await importOriginal<typeof import('react-router')>()),
  redirect: (url: string) => ({ __isRedirect: true, url }),
}));

describe('transactionDetailRouteLoader', () => {
  beforeEach(() => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  test('returns null when no application param is provided', () => {
    const result = transactionDetailRouteLoader(
      makeArgs('http://localhost/transactionDetail', { application: '' }),
    );
    expect(result).toBeNull();
  });

  test('redirects to serverMap when application is present but query params are empty', () => {
    const result = transactionDetailRouteLoader(
      makeArgs('http://localhost/transactionDetail/TestApp@SPRING_BOOT', {
        application: 'TestApp@SPRING_BOOT',
      }),
    );
    expect(result).toEqual({ __isRedirect: true, url: APP_PATH.SERVER_MAP });
  });

  test('redirects to serverMap when transactionInfo param is missing', () => {
    const result = transactionDetailRouteLoader(
      makeArgs('http://localhost/transactionDetail/TestApp@SPRING_BOOT?agentId=myAgent', {
        application: 'TestApp@SPRING_BOOT',
      }),
    );
    expect(result).toEqual({ __isRedirect: true, url: APP_PATH.SERVER_MAP });
  });

  test('returns application object when transactionInfo param is present', () => {
    const result = transactionDetailRouteLoader(
      makeArgs('http://localhost/transactionDetail/TestApp@SPRING_BOOT?transactionInfo=abc123', {
        application: 'TestApp@SPRING_BOOT',
      }),
    );
    expect(result).toEqual({ applicationName: 'TestApp', serviceType: 'SPRING_BOOT' });
  });

  test('returns null when an exception is thrown', () => {
    const result = transactionDetailRouteLoader(
      makeArgs('not-a-valid-url', { application: 'TestApp@SPRING_BOOT' }),
    );
    expect(result).toBeNull();
  });
});
