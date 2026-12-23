import { beforeAll, beforeEach, describe, expect, test, vi } from 'vitest';
import { getDefaultStore } from 'jotai';
import { configurationAtom, selectedServiceAtom } from '@pinpoint-fe/ui/src/atoms';
import { Configuration, END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  appendServiceNameQuery,
  getRequestService,
  hasServiceNameQuery,
  installServiceNameFetchInterceptor,
  SERVICE_NAME_QUERY_KEY,
} from './serviceNameFetchInterceptor';

const store = getDefaultStore();
const originalFetch = vi.fn(() => Promise.resolve(undefined as unknown as Response));

const configWithServiceMap = (enable: boolean) =>
  ({ 'experimental.enableServiceMap.value': enable }) as unknown as Configuration;

const lastCall = () => originalFetch.mock.calls[originalFetch.mock.calls.length - 1];

const urlOfLastCall = (): string => {
  const [input] = lastCall() as unknown as [RequestInfo | URL, RequestInit | undefined];
  if (typeof input === 'string') return input;
  if (input instanceof URL) return input.href;
  return input.url;
};

/** 마지막 요청 URL에 실린 serviceName. 없으면 null. */
const serviceOfLastCall = (): string | null =>
  new URL(urlOfLastCall(), window.location.origin).searchParams.get(SERVICE_NAME_QUERY_KEY);

const legacyHeaderOfLastCall = (): string | null => {
  const [input, init] = lastCall() as unknown as [RequestInfo | URL, RequestInit | undefined];
  const headers = new Headers(init?.headers ?? (input instanceof Request ? input.headers : {}));
  return headers.get('pServiceName');
};

describe('serviceNameFetchInterceptor', () => {
  beforeAll(() => {
    // 패치 대상이 될 원본 fetch를 먼저 심어두고, 인터셉터를 한 번 설치한다.
    // 인터셉터는 매 요청 시 configurationAtom에서 최신값을 직접 읽으므로 주입할 것이 없다.
    window.fetch = originalFetch as typeof window.fetch;
    installServiceNameFetchInterceptor();
  });

  beforeEach(() => {
    originalFetch.mockClear();
    store.set(configurationAtom, undefined);
    store.set(selectedServiceAtom, 'DEFAULT');
    window.history.replaceState({}, '', '/serviceMap');
  });

  test('does not add serviceName when enableServiceMap is off', async () => {
    store.set(configurationAtom, configWithServiceMap(false));
    store.set(selectedServiceAtom, 'my-service');

    await window.fetch('/api/serverMap');

    expect(originalFetch).toHaveBeenCalledTimes(1);
    expect(serviceOfLastCall()).toBeNull();
  });

  test('adds the selected service as serviceName on /api requests when enableServiceMap is on', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');

    await window.fetch('/api/serverMap');

    expect(serviceOfLastCall()).toBe('my-service');
  });

  test('sends DEFAULT when the selected service is the default value', async () => {
    store.set(configurationAtom, configWithServiceMap(true));

    await window.fetch('/api/serverMap');

    expect(serviceOfLastCall()).toBe('DEFAULT');
  });

  test.each([END_POINTS.CONFIGURATION, END_POINTS.SERVICES, END_POINTS.SERVER_TIME])(
    'does not add serviceName to %s, which does not depend on the service',
    async (endPoint) => {
      store.set(configurationAtom, configWithServiceMap(true));
      store.set(selectedServiceAtom, 'my-service');

      await window.fetch(endPoint);

      expect(urlOfLastCall()).toBe(endPoint);
    },
  );

  // 경로가 정확히 같을 때만 뺀다. 앞부분만 같은 하위 경로는 그대로 붙인다.
  test('still adds serviceName to a sub path of a service-agnostic endpoint', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');

    await window.fetch(`${END_POINTS.SERVICE}?targetServiceName=x`);

    expect(serviceOfLastCall()).toBe('my-service');
  });

  test('does not add serviceName to non-/api requests', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');

    await window.fetch('/static/logo.png');

    expect(serviceOfLastCall()).toBeNull();
  });

  test('keeps the existing query, method, headers and body while adding serviceName', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');

    const init = {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({}),
    };
    await window.fetch('/api/alarm/rule?applicationName=app&applicationType=TOMCAT', init);

    const [, sentInit] = lastCall() as unknown as [RequestInfo | URL, RequestInit | undefined];
    expect(urlOfLastCall()).toBe(
      '/api/alarm/rule?applicationName=app&applicationType=TOMCAT&serviceName=my-service',
    );
    expect(sentInit).toBe(init);
  });

  // 쓰기 요청도 백엔드가 @ServiceParam으로 같은 파라미터를 읽는다.
  test.each(['POST', 'PUT', 'PATCH', 'DELETE'])(
    'adds serviceName to %s requests',
    async (method) => {
      store.set(configurationAtom, configWithServiceMap(true));
      store.set(selectedServiceAtom, 'my-service');

      await window.fetch('/api/alarm/rule/1', { method });

      expect(serviceOfLastCall()).toBe('my-service');
    },
  );

  test('no longer sends the pServiceName header', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');

    await window.fetch('/api/serverMap');

    expect(legacyHeaderOfLastCall()).toBeNull();
  });

  // 서비스 이름은 백엔드가 형식을 검증하지 않아 `/`·`@`·공백이 들어올 수 있다.
  test('encodes the service name', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'a/b @c&d');

    await window.fetch('/api/serverMap');

    expect(urlOfLastCall()).toBe('/api/serverMap?serviceName=a%2Fb%20%40c%26d');
    expect(serviceOfLastCall()).toBe('a/b @c&d');
  });

  test('rebuilds a Request object with the new URL and keeps its method and headers', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');

    await window.fetch(
      new Request(`${window.location.origin}/api/userGroup?x=1`, {
        method: 'DELETE',
        headers: { 'X-Test': 'yes' },
      }),
    );

    const [input] = lastCall() as unknown as [Request];
    expect(input).toBeInstanceOf(Request);
    expect(input.url).toBe(`${window.location.origin}/api/userGroup?x=1&serviceName=my-service`);
    expect(input.method).toBe('DELETE');
    expect(input.headers.get('X-Test')).toBe('yes');
  });

  // body를 스트림 그대로 옮기면 keepalive 요청은 TypeError로 serviceName 없이 폴백하고,
  // 환경에 따라서는 body가 빈 채로 나간다. 둘 다 쓰기 요청이 엉뚱하게 처리된다.
  test.each([false, true])(
    'keeps the body of a POST Request while adding serviceName (keepalive: %s)',
    async (keepalive) => {
      store.set(configurationAtom, configWithServiceMap(true));
      store.set(selectedServiceAtom, 'my-service');

      await window.fetch(
        new Request(`${window.location.origin}/api/alarm/rule`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ ruleId: 1 }),
          keepalive,
        }),
      );

      const [input] = lastCall() as unknown as [Request];
      expect(input.url).toBe(`${window.location.origin}/api/alarm/rule?serviceName=my-service`);
      expect(input.method).toBe('POST');
      expect(input.headers.get('Content-Type')).toBe('application/json');
      expect(input.keepalive).toBe(keepalive);
      expect(await input.text()).toBe(JSON.stringify({ ruleId: 1 }));
    },
  );

  test('passes init through when rebuilding a Request', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');

    const init = { headers: { 'X-Override': 'yes' } };
    await window.fetch(
      new Request(`${window.location.origin}/api/alarm/rule`, { method: 'POST', body: 'a' }),
      init,
    );

    const [, sentInit] = lastCall() as unknown as [Request, RequestInit];
    expect(sentInit).toBe(init);
    expect(serviceOfLastCall()).toBe('my-service');
  });

  test('accepts a URL object', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');

    await window.fetch(new URL('/api/serverMap', window.location.origin));

    expect(urlOfLastCall()).toBe(`${window.location.origin}/api/serverMap?serviceName=my-service`);
  });

  // 조회 대상이 화면과 다른 service에 속할 때 호출자가 직접 싣는다.
  // 인터셉터는 경로/전역 선택값만 보므로 그 사실을 알 수 없어, 실린 값을 덮어쓰면 안 된다.
  // 같은 이름을 한 번 더 붙여도 안 된다 — Spring이 `"A,B"`로 합쳐 받는다.
  test('keeps the serviceName the caller already set and does not add another', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');

    await window.fetch('/api/getApdexScore?serviceName=other-service');

    expect(urlOfLastCall()).toBe('/api/getApdexScore?serviceName=other-service');
  });

  // serviceName을 정하는 순서: 1) 이미 실린 값 → 2) 경로의 serviceName → 3) 전역 선택값
  describe('serviceName 우선순위', () => {
    beforeEach(() => {
      store.set(configurationAtom, configWithServiceMap(true));
      store.set(selectedServiceAtom, 'global-service');
      window.history.replaceState({}, '', '/transactionList/path-service/app-name@TOMCAT');
    });

    test('1) 이미 실린 값이 경로·전역 선택값을 모두 이긴다', async () => {
      await window.fetch('/api/transactionmetadata?serviceName=caller-service');

      expect(serviceOfLastCall()).toBe('caller-service');
    });

    // "건드리지 않고 그대로 보낸다" — 요청을 다시 만들어 넘기지도 않는다.
    test('1) 이미 실려 있으면 요청을 그대로 넘긴다', async () => {
      const request = new Request(
        `${window.location.origin}/api/transactionmetadata?serviceName=caller-service`,
      );
      const init = { method: 'GET' };

      await window.fetch(request, init);

      const [sentInput, sentInit] = lastCall() as unknown as [RequestInfo | URL, RequestInit];
      expect(sentInput).toBe(request);
      expect(sentInit).toBe(init);
    });

    test('2) 실린 값이 없으면 경로의 serviceName이 전역 선택값을 이긴다', async () => {
      await window.fetch('/api/transactionmetadata');

      expect(serviceOfLastCall()).toBe('path-service');
    });

    test('3) 경로에도 없으면 전역 선택값으로 나간다', async () => {
      window.history.replaceState({}, '', '/serverMap/app-name@TOMCAT');

      await window.fetch('/api/transactionmetadata');

      expect(serviceOfLastCall()).toBe('global-service');
    });

    // 설정이 꺼져 있으면 인터셉터는 아무 것도 하지 않는다. 실린 값을 지우지도 않는다.
    test('설정이 꺼져 있어도 이미 실린 값은 그대로 나간다', async () => {
      store.set(configurationAtom, configWithServiceMap(false));

      await window.fetch('/api/transactionmetadata?serviceName=caller-service');

      expect(serviceOfLastCall()).toBe('caller-service');
    });
  });

  test.each([
    ['/serverMap/app-name@TOMCAT?from=1&to=2'],
    ['/serverMap/realtime/app-name@TOMCAT'],
    ['/serviceMap/app-name@TOMCAT?from=1&to=2'],
    ['/inspector/app-name@TOMCAT'],
    ['/config/general'],
  ])('adds serviceName on every page when enableServiceMap is on: %s', async (pathname) => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');
    window.history.replaceState({}, '', pathname);

    await window.fetch('/api/agents/search-application');

    expect(serviceOfLastCall()).toBe('my-service');
  });

  test('sends the service name carried by the transactionList path, not the selected one', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');
    window.history.replaceState({}, '', '/transactionList/url-service/app-name@TOMCAT?from=1&to=2');

    await window.fetch('/api/transactionmetadata');

    expect(serviceOfLastCall()).toBe('url-service');
  });

  test('falls back to the selected service on a legacy transactionList path', async () => {
    store.set(configurationAtom, configWithServiceMap(true));
    store.set(selectedServiceAtom, 'my-service');
    window.history.replaceState({}, '', '/transactionList/app-name@TOMCAT?from=1&to=2');

    await window.fetch('/api/transactionmetadata');

    expect(serviceOfLastCall()).toBe('my-service');
  });

  describe('getRequestService', () => {
    beforeEach(() => {
      store.set(configurationAtom, configWithServiceMap(true));
      store.set(selectedServiceAtom, 'my-service');
    });

    // 규칙의 2·3단계. 경로에 serviceName이 실려 있으면 그것이 전역 선택값을 이기고(URL이 진실의
    // 원천이다), 아직 싣지 않는 화면에서는 전역 선택값으로 폴백한다. ServerMap도 예외가 아니다 —
    // 요청이 전역 선택값으로 나가므로 캐시 키도 같은 값에서 파생돼야 한다.
    test.each([
      ['/serviceMap/app-name@TOMCAT', 'my-service'],
      ['/transactionList/url-service/app-name@TOMCAT', 'url-service'],
      // 첫 세그먼트가 `{app}@{type}`으로 파싱되면 serviceName이 아니다.
      ['/inspector/svc@app-name@TOMCAT', 'my-service'],
      ['/serverMap/app-name@TOMCAT', 'my-service'],
    ])('resolves the service of %s to %s', (pathname, expected) => {
      window.history.replaceState({}, '', pathname);

      expect(getRequestService()).toBe(expected);
    });

    test('falls back to DEFAULT when nothing carries a service', () => {
      store.set(selectedServiceAtom, '');
      window.history.replaceState({}, '', '/serverMap/app-name@TOMCAT');

      expect(getRequestService()).toBe('DEFAULT');
    });

    // 설정이 꺼져 있으면 service 개념 자체가 없다. serviceName도, 캐시 키의 service 차원도 없어야 한다.
    test('is undefined when enableServiceMap is off', () => {
      store.set(configurationAtom, configWithServiceMap(false));
      window.history.replaceState({}, '', '/serviceMap/blogService/app-name@TOMCAT');

      expect(getRequestService()).toBeUndefined();
    });
  });

  describe('appendServiceNameQuery', () => {
    test.each([
      ['/api/a', '/api/a?serviceName=svc'],
      ['/api/a?x=1', '/api/a?x=1&serviceName=svc'],
      ['/api/a?', '/api/a?serviceName=svc'],
      ['/api/a?x=1&', '/api/a?x=1&serviceName=svc'],
      ['/api/a?x=1#frag', '/api/a?x=1&serviceName=svc#frag'],
      // 다른 파라미터의 인코딩은 그대로 둔다.
      ['/api/a?q=a%20b&r=%40', '/api/a?q=a%20b&r=%40&serviceName=svc'],
      // 이미 실려 있으면 그대로 돌려준다. 값이 비어 있어도 실린 것으로 본다.
      ['/api/a?serviceName=other', '/api/a?serviceName=other'],
      ['/api/a?serviceName=', '/api/a?serviceName='],
    ])('%s -> %s', (url, expected) => {
      expect(appendServiceNameQuery(url, 'svc')).toBe(expected);
    });

    // 이름이 비슷한 다른 파라미터는 serviceName이 아니다.
    test.each([
      ['/api/a?targetServiceName=x'],
      ['/api/a?fromServiceName=x'],
      ['/api/a#serviceName=x'],
    ])('does not treat %s as carrying serviceName', (url) => {
      expect(hasServiceNameQuery(url)).toBe(false);
    });
  });
});
