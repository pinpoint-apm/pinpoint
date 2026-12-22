import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { getDefaultStore } from 'jotai';
import { configurationAtom, selectedServiceAtom } from '@pinpoint-fe/ui/src/atoms';
import { Configuration, EXPERIMENTAL_CONFIG_KEYS } from '@pinpoint-fe/ui/src/constants';
import { createHiddenPagePairRule } from '@pinpoint-fe/ui/src/loader/hiddenPageRedirect';
import { useHiddenPageRedirect } from './useHiddenPageRedirect';

const mockLocation = { pathname: '/serverMap', search: '' };
vi.mock('react-router', async (importOriginal) => ({
  ...(await importOriginal<typeof import('react-router')>()),
  useLocation: () => mockLocation,
}));

const store = getDefaultStore();

const APP = 'TestApp@SPRING_BOOT';
const PERIOD = 'from=2023-11-10-14-30-00&to=2023-11-10-15-00-00';

const configWithServiceMap = (enable: boolean) =>
  ({ 'experimental.enableServiceMap.value': enable }) as unknown as Configuration;

const renderRedirect = (
  url: string,
  enableServiceMap: boolean,
  extraRules?: ReturnType<typeof createHiddenPagePairRule>[],
) => {
  const [pathname, search] = url.split('?');
  mockLocation.pathname = pathname;
  mockLocation.search = search ? `?${search}` : '';
  act(() => {
    store.set(configurationAtom, configWithServiceMap(enableServiceMap));
  });
  return renderHook(() => useHiddenPageRedirect(extraRules)).result.current;
};

describe('useHiddenPageRedirect', () => {
  beforeEach(() => {
    window.localStorage.clear();
    act(() => {
      store.set(selectedServiceAtom, 'DEFAULT');
      store.set(configurationAtom, undefined);
    });
  });

  afterEach(() => {
    window.localStorage.clear();
  });

  // 다른 탭에서 켠 경우. 보고 있던 servermap 화면을 servicemap으로 옮긴다.
  describe('serviceMap turned on', () => {
    test('moves the servermap page, keeping the application and the period', () => {
      expect(renderRedirect(`/serverMap/${APP}?${PERIOD}`, true)).toBe(
        `/serviceMap/DEFAULT/${APP}?${PERIOD}`,
      );
    });

    test('moves the servermap realtime page', () => {
      expect(renderRedirect(`/serverMap/realtime/${APP}`, true)).toBe(
        `/serviceMap/realtime/DEFAULT/${APP}`,
      );
    });

    // 전역 선택값이 DEFAULT가 아니면 기준 application은 없지만, 화면이 그 노드를 선택해 두도록
    // application을 싣는다. 실시간 보기도 같다. (이슈 #11280, #11390)
    test('keeps the application for a non-DEFAULT service, in the realtime view too', () => {
      act(() => {
        store.set(selectedServiceAtom, 'blogService');
      });

      expect(renderRedirect(`/serverMap/${APP}?${PERIOD}`, true)).toBe(
        `/serviceMap/blogService/${APP}?${PERIOD}`,
      );
      expect(renderRedirect(`/serverMap/realtime/${APP}`, true)).toBe(
        `/serviceMap/realtime/blogService/${APP}`,
      );
    });

    test('leaves the servicemap page alone', () => {
      expect(renderRedirect(`/serviceMap/DEFAULT/${APP}?${PERIOD}`, true)).toBeUndefined();
    });
  });

  // 다른 탭에서 끈 경우. 보고 있던 servicemap 화면을 servermap으로 옮긴다.
  describe('serviceMap turned off', () => {
    test('moves the servicemap page, dropping the service segment', () => {
      expect(renderRedirect(`/serviceMap/DEFAULT/${APP}?${PERIOD}`, false)).toBe(
        `/serverMap/${APP}?${PERIOD}`,
      );
    });

    test('moves the servicemap realtime page', () => {
      expect(renderRedirect(`/serviceMap/realtime/DEFAULT/${APP}`, false)).toBe(
        `/serverMap/realtime/${APP}`,
      );
    });

    test('leaves the servermap page alone', () => {
      expect(renderRedirect(`/serverMap/${APP}?${PERIOD}`, false)).toBeUndefined();
    });
  });

  // 사용자가 Experimental 설정에서 고른 값이 configuration 기본값을 덮는다. 화면·헤더·메뉴가
  // 모두 `pickEnableServiceMap` 하나를 지나므로 여기도 같은 값을 봐야 한다.
  test('follows the stored value over the configured default', () => {
    window.localStorage.setItem(EXPERIMENTAL_CONFIG_KEYS.ENABLE_SERVICE_MAP, 'false');

    expect(renderRedirect(`/serviceMap/DEFAULT/${APP}`, true)).toBe(`/serverMap/${APP}`);
  });

  // map 화면이 아니면 설정이 어느 쪽이든 옮기지 않는다. filteredMap은 두 모드에 모두 남는다.
  test('never moves other pages', () => {
    expect(renderRedirect(`/filteredMap/DEFAULT/${APP}`, true)).toBeUndefined();
    expect(renderRedirect(`/filteredMap/${APP}`, false)).toBeUndefined();
    expect(renderRedirect('/config/experimental', true)).toBeUndefined();
    expect(renderRedirect('/config/experimental', false)).toBeUndefined();
    expect(renderRedirect(`/inspector/${APP}`, true)).toBeUndefined();
  });
  // 로더에 넘기는 것과 같은 목록을 받는다. 두 갈래의 판단이 갈리면 로더는 옮기는데 화면은
  // 안 옮기거나(또는 그 반대로) 서로 되돌리는 왕복이 생긴다.
  describe('extra rules from the consuming app', () => {
    const PAIR = [createHiddenPagePairRule('/config/legacyOnly', '/config/service/legacyOnly')];

    test('moves the servermap-era page when serviceMap is on', () => {
      expect(renderRedirect('/config/legacyOnly', true, PAIR)).toBe('/config/service/legacyOnly');
      expect(renderRedirect('/config/service/legacyOnly', true, PAIR)).toBeUndefined();
    });

    test('moves the service page back when serviceMap is off', () => {
      expect(renderRedirect('/config/service/legacyOnly', false, PAIR)).toBe('/config/legacyOnly');
      expect(renderRedirect('/config/legacyOnly', false, PAIR)).toBeUndefined();
    });

    test('leaves the page alone without the rule', () => {
      expect(renderRedirect('/config/legacyOnly', true)).toBeUndefined();
    });

    // 끝의 '/'가 붙은 링크·북마크로 열어 둔 탭도 같이 옮긴다(로더와 같은 판정).
    test('moves the hidden page with a trailing slash', () => {
      expect(renderRedirect('/config/legacyOnly/', true, PAIR)).toBe('/config/service/legacyOnly');
    });

    test('leaves a deeper path alone', () => {
      expect(renderRedirect('/config/legacyOnly/detail', true, PAIR)).toBeUndefined();
    });
  });
});
