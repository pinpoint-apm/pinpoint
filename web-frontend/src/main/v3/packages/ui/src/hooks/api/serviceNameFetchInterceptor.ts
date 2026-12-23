import { getDefaultStore } from 'jotai';
import { configurationAtom, selectedServiceAtom } from '@pinpoint-fe/ui/src/atoms';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  getCurrentRouterPath,
  getEnableServiceMap,
  pickServiceName,
} from '@pinpoint-fe/ui/src/utils';

/**
 * 백엔드(service-module)의 `ServiceConstants.QUERY_PARAM_KEY`와 동일한 쿼리 파라미터 이름.
 * `@ServiceParam`이 이 파라미터(`QueryParamServiceNameExtractor`)를 가장 먼저 읽어 현재 선택된
 * service로 해석한다.
 */
export const SERVICE_NAME_QUERY_KEY = 'serviceName';

const API_PATH_PREFIX = '/api';

/**
 * service와 무관하게 항상 같은 응답을 주는 엔드포인트. 요청에 `serviceName`을 붙이지 않고(아래 fetch
 * 인터셉터), 쿼리 캐시도 service별로 나누지 않는다(`serviceScopedQueryKeyHashFn`).
 * 두 곳이 같은 목록을 봐야 요청과 캐시 키의 규칙이 어긋나지 않는다.
 */
export const SERVICE_AGNOSTIC_ENDPOINTS: string[] = [
  END_POINTS.CONFIGURATION,
  END_POINTS.SERVICES,
  END_POINTS.SERVER_TIME,
];

/**
 * 렌더 밖에서 읽는 "이 요청이 나갈 service". 규칙은 `pickServiceName` 하나뿐이다
 * (enableServiceMap → 경로의 serviceName → 전역 선택값 → DEFAULT).
 *
 * 아래 fetch 인터셉터의 쿼리 파라미터, 캐시 키(`serviceScopedQueryKeyHashFn`), 라우트 로더가
 * 모두 이 함수를 쓴다. 서로 다른 규칙을 쓰면 요청은 A service로 나가는데 캐시는 B service 키에
 * 쌓여 다른 service의 데이터가 섞인다.
 *
 * 경로는 주소창(`window.location`)이 아니라 **라우터가 렌더한 경로**(`getCurrentRouterPath`)에서
 * 읽는다. 뒤로/앞으로 가기에서 주소창이 라우터보다 앞서가면 조회 파라미터는 이전 경로의 것인데
 * service만 새 경로의 것이 되어 같은 조회가 두 번 나간다. (이슈 #10587)
 *
 * configuration과 localStorage는 부트스트랩 이후에도 바뀌므로 값을 캡처하지 않고 부를 때마다
 * 최신값을 읽는다. 화면용 갈래는 `useRequestService`다.
 *
 * @param pathname 판정할 경로. 생략하면 라우터가 렌더한 경로다. 경로 모양만으로는 serviceName인지
 *                 알 수 없는 로더(`systemMetricRouteLoader`)가 serviceName을 싣지 않은 경로를 넘겨
 *                 전역 선택값을 받는 용도다 — 첫 로드에서는 렌더한 경로가 없어 `window.location`,
 *                 즉 그 로더가 판정 중인 경로 자체로 폴백하기 때문이다.
 */
export const getRequestService = (pathname = getCurrentRouterPath()): string | undefined => {
  const store = getDefaultStore();

  return pickServiceName({
    enableServiceMap: getEnableServiceMap(store.get(configurationAtom)),
    pathname,
    selectedService: store.get(selectedServiceAtom),
  });
};

const isRequestObject = (input: RequestInfo | URL): input is Request =>
  typeof Request !== 'undefined' && input instanceof Request;

const getRequestUrl = (input: RequestInfo | URL): string => {
  if (typeof input === 'string') return input;
  if (input instanceof URL) return input.href;
  if (isRequestObject(input)) return input.url;
  return String(input);
};

/** `serviceName`을 붙일 요청인가. 백엔드 API이면서 service에 따라 응답이 달라지는 것만 해당한다. */
const isServiceScopedApiRequest = (input: RequestInfo | URL): boolean => {
  try {
    const { pathname } = new URL(getRequestUrl(input), window.location.origin);
    return pathname.startsWith(API_PATH_PREFIX) && !SERVICE_AGNOSTIC_ENDPOINTS.includes(pathname);
  } catch {
    return false;
  }
};

const splitHash = (url: string): [string, string] => {
  const hashIndex = url.indexOf('#');
  return hashIndex < 0 ? [url, ''] : [url.slice(0, hashIndex), url.slice(hashIndex)];
};

/** URL의 쿼리에 `serviceName`이 이미 실려 있는가. 값이 비어 있어도 실린 것으로 본다. */
export const hasServiceNameQuery = (url: string): boolean => {
  const [withoutHash] = splitHash(url);
  const queryIndex = withoutHash.indexOf('?');
  if (queryIndex < 0) return false;
  return new URLSearchParams(withoutHash.slice(queryIndex + 1)).has(SERVICE_NAME_QUERY_KEY);
};

/**
 * URL에 `?serviceName=`을 붙인다. **이미 실려 있으면 그대로 돌려준다.**
 *
 * 같은 이름이 두 번 붙으면(`?serviceName=A&serviceName=A`) Spring이 `String` 파라미터에
 * `"A,A"`로 합쳐 받기 때문이다. 호출자가 직접 실은 값이 항상 이긴다.
 *
 * 기존 쿼리 문자열은 다시 직렬화하지 않고 뒤에 이어 붙인다 — `URLSearchParams`로 다시 만들면
 * 다른 파라미터의 인코딩(`%20` → `+` 등)이 바뀐다.
 */
export const appendServiceNameQuery = (url: string, serviceName: string): string => {
  if (hasServiceNameQuery(url)) return url;

  const [withoutHash, hash] = splitHash(url);
  const separator = !withoutHash.includes('?')
    ? '?'
    : withoutHash.endsWith('?') || withoutHash.endsWith('&')
      ? ''
      : '&';

  return `${withoutHash}${separator}${SERVICE_NAME_QUERY_KEY}=${encodeURIComponent(serviceName)}${hash}`;
};

/**
 * Request 객체를 URL만 바꿔 다시 만든다. 메서드·헤더·body와 나머지 옵션은 그대로 옮긴다.
 *
 * `new Request(url, request)`로 옮기면 body가 `ReadableStream`으로 넘어간다. 브라우저는
 * `keepalive: true`와 스트림 body를 함께 받지 않아 TypeError를 던지고, 그러면 serviceName 없이
 * 원래 요청으로 폴백해 쓰기 요청이 다른 service로 해석된다. 환경에 따라서는 body가 조용히
 * 비어 버리기도 한다. 그래서 body가 있으면 복제본을 버퍼로 읽어 옮긴다 — 원본 Request는 읽지
 * 않으므로 폴백할 때도 그대로 쓸 수 있다.
 */
const rebuildRequestWithUrl = async (request: Request, url: string): Promise<Request> => {
  const body = request.body === null ? null : await request.clone().arrayBuffer();

  return new Request(url, {
    method: request.method,
    headers: request.headers,
    body,
    mode: request.mode,
    credentials: request.credentials,
    cache: request.cache,
    redirect: request.redirect,
    referrer: request.referrer,
    referrerPolicy: request.referrerPolicy,
    integrity: request.integrity,
    keepalive: request.keepalive,
    signal: request.signal,
  });
};

let installed = false;

/**
 * 전역 `fetch`를 한 번 래핑하여, 백엔드로 가는 `/api` 요청에 `?serviceName=`을 붙인다.
 * 메서드와 상관없이 붙인다 — 쓰기 요청(POST/PUT/PATCH/DELETE)도 백엔드가 `@ServiceParam`으로
 * 같은 파라미터를 읽는다. 단, service와 무관한 엔드포인트(`SERVICE_AGNOSTIC_ENDPOINTS`)에는 붙이지 않는다.
 *
 * **어느 service로 나갈지는 이 순서로 정한다.**
 *
 * 1. URL에 `serviceName`이 이미 실려 있으면 → **건드리지 않고 그대로 보낸다.**
 *    호출자가 직접 실은 값이 항상 이긴다. 인터셉터는 경로와 전역 선택값만 보므로 "고른 노드가
 *    화면과 다른 service 소속"이라는 사실(`useServerMapTargetServiceName`)을 알 수 없다.
 *    이 규칙은 `enableServiceMap`이 꺼져 있어도 그대로다 — 호출자가 실은 값을 지우지는 않는다.
 * 2. 그 외에는 `getRequestService()`가 정한다(enableServiceMap → 경로 → 전역 선택값 → DEFAULT).
 *    설정이 꺼져 있으면 undefined이므로 붙이지 않고, 백엔드가 기본 service로 해석한다.
 *
 * 캐시 키(`serviceScopedQueryKeyHashFn`)도 같은 함수를 지난다 — 다르면 요청은 A service로
 * 나가는데 캐시는 B service 키에 쌓인다.
 *
 * configuration과 localStorage는 모두 부트스트랩 이후 바뀔 수 있으므로, 값을 캡처하지 않고
 * 매 요청 시 최신값을 읽는다(`getRequestService`가 Jotai 기본 store에서 직접 읽으므로
 * 컴포넌트의 `useAtomValue`/`useSetAtom`과 동일한 상태를 참조한다).
 * 앱 부트스트랩(main.tsx)에서 렌더링 전에 한 번 호출한다.
 */
export const installServiceNameFetchInterceptor = () => {
  if (installed) return;
  if (typeof window === 'undefined' || typeof window.fetch !== 'function') return;
  installed = true;

  const originalFetch = window.fetch.bind(window);

  window.fetch = (input: RequestInfo | URL, init?: RequestInit) => {
    try {
      if (!isServiceScopedApiRequest(input)) {
        return originalFetch(input, init);
      }

      const url = getRequestUrl(input);

      // 1) 이미 실려 있으면 그대로 보낸다. 요청을 다시 만들지도 않는다.
      if (hasServiceNameQuery(url)) {
        return originalFetch(input, init);
      }

      // 2) 경로의 serviceName → 3) 전역 선택값 → 4) DEFAULT.
      //    설정이 꺼져 있으면 undefined다 — 그때는 붙이지 않는다.
      const requestService = getRequestService();

      if (!requestService) {
        return originalFetch(input, init);
      }

      const nextUrl = appendServiceNameQuery(url, requestService);

      // Request 객체는 URL만 바꿀 수 없으므로 메서드·헤더·body를 그대로 옮겨 새로 만든다.
      // `init`은 그대로 넘긴다 — fetch가 다시 만든 Request 위에 `init`을 덮어쓴다.
      if (isRequestObject(input)) {
        return rebuildRequestWithUrl(input, nextUrl).then(
          (request) => originalFetch(request, init),
          // 다시 만들지 못하면 원본 fetch로 폴백한다(아래 catch와 같은 이유).
          () => originalFetch(input, init),
        );
      }
      return originalFetch(nextUrl, init);
    } catch {
      // 인터셉터 내부 오류가 요청 자체를 막지 않도록 원본 fetch로 폴백한다.
      return originalFetch(input, init);
    }
  };
};
