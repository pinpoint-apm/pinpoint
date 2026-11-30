import { describe, expect, test, vi } from 'vitest';
import { renderHook } from '@testing-library/react';

const goTo = (pathname: string) => window.history.pushState({}, '', pathname);

/**
 * 모듈 레벨 값(`renderedRouterPath`)을 다루므로 테스트마다 모듈을 새로 읽는다.
 * "아직 한 번도 동기화되지 않은" 상태를 만들 방법이 그것뿐이다.
 */
const load = async () => {
  // vi.resetModules 는 소스 모듈만 다시 읽고 node_modules 의 패키지(React 등)는 그대로 둔다.
  // 그래서 renderHook 과 훅이 같은 React 를 쓴다.
  vi.resetModules();
  const route = await import('@pinpoint-fe/ui/src/utils/helper/route');
  const sync = await import('./useSyncRenderedRouterPath');
  return { getCurrentRouterPath: route.getCurrentRouterPath, ...sync };
};

vi.mock('react-router', async (importOriginal) => ({
  ...(await importOriginal<typeof import('react-router')>()),
  useLocation: () => ({ pathname: globalThis.location.pathname }),
}));

describe('useSyncRenderedRouterPath', () => {
  // 부트스트랩과 라우트 로더는 렌더 전에 돌아간다. 그때는 라우터도 같은 주소를 보고 있다.
  test('falls back to window.location before anything has rendered', async () => {
    goTo('/serviceMap/aService');
    const { getCurrentRouterPath } = await load();

    expect(getCurrentRouterPath()).toBe('/serviceMap/aService');
  });

  test('reports the path the router rendered', async () => {
    goTo('/serviceMap/aService');
    const { getCurrentRouterPath, useSyncRenderedRouterPath } = await load();
    renderHook(() => useSyncRenderedRouterPath());

    expect(getCurrentRouterPath()).toBe('/serviceMap/aService');
  });

  // popstate에서는 브라우저가 주소를 먼저 바꾸고 라우터의 location은 다음 렌더에 반영된다.
  // 그 사이 service만 새 경로의 것이 되면 (이전 파라미터, 새 service) 짝의 캐시 키가 만들어져
  // 조회가 한 번 더 나간다. 그래서 렌더될 때까지 이전 경로를 유지해야 한다. (이슈 #10587)
  test('keeps the previous path until the router renders the new one', async () => {
    goTo('/serviceMap/aService');
    const { getCurrentRouterPath, useSyncRenderedRouterPath } = await load();
    const { rerender } = renderHook(() => useSyncRenderedRouterPath());

    // 브라우저 주소만 먼저 바뀐 상태 (라우터는 아직 렌더하지 않았다)
    goTo('/serviceMap/bService');
    expect(getCurrentRouterPath()).toBe('/serviceMap/aService');

    // 라우터가 새 경로로 렌더하면 그때 따라간다
    rerender();
    expect(getCurrentRouterPath()).toBe('/serviceMap/bService');
  });

  // `/apiCheck`처럼 이 훅을 부르는 레이아웃 밖으로 나가면 경로를 알려 줄 곳이 없다. 떠난 화면의
  // 경로를 남기면 그 화면의 요청이 떠난 화면의 것으로 판정된다(403 도장이 떠난 화면에 찍혔다).
  test('falls back to window.location once the layout that calls it unmounts', async () => {
    goTo('/inspector/app-name@TOMCAT');
    const { getCurrentRouterPath, useSyncRenderedRouterPath } = await load();
    const { unmount } = renderHook(() => useSyncRenderedRouterPath());

    goTo('/apiCheck');
    expect(getCurrentRouterPath()).toBe('/inspector/app-name@TOMCAT');

    unmount();
    expect(getCurrentRouterPath()).toBe('/apiCheck');
  });
});
