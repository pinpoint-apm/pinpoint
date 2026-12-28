import { describe, expect, test, vi } from 'vitest';
import React from 'react';
import { act, render, screen } from '@testing-library/react';
import { createStore, Provider } from 'jotai';
import { MemoryRouter, Route, Routes } from 'react-router';
import { activeThreadTargetAtom, serverMapCurrentTargetAtom } from '@pinpoint-fe/ui/src/atoms';
import { getServiceMapPath, getServiceMapRealtimePath } from '@pinpoint-fe/ui/src/utils';
import {
  SERVICE,
  TARGET,
  FakeMapView,
  Probe,
  appNode,
  currentTarget,
  deliver,
  deliverMapWithTarget,
  expectTargetSelected,
  mapOf,
} from './__fixtures__/mapPage';
import { RealtimePage } from './Realtime';

/**
 * 기준 application이 필요 없는 map(비DEFAULT servicemap)의 실시간 보기에 application이 실린 경로로
 * 들어왔을 때(기간 조회에서 노드를 고르고 실시간 버튼을 누른 경우), 화면이 그 application을 경로에서
 * 지우면서도 그 노드를 선택해 두는지 본다. 기간 조회로 돌아갈 때도 고른 노드를 실어 보낸다. (이슈 #11390)
 *
 * map과 우측 패널은 각자 테스트가 있으므로 표지로 바꾸고, 페이지가 세운 선택만 본다.
 */

/** 날짜 선택기가 부르는 onChange. 테스트가 기간 조회로 돌아가는 데 쓴다. */
const datePicker = vi.hoisted(() => ({
  onChange: undefined as ((state: { isRealtime?: boolean }) => void) | undefined,
}));

// 루트 barrel은 패키지 전체(cytoscape, echarts …)를 끌어온다. 이 테스트에는 필요 없다.
vi.mock('@pinpoint-fe/ui', () => ({
  MainHeader: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  DatetimePicker: ({ onChange }: { onChange: typeof datePicker.onChange }) => {
    datePicker.onChange = onChange;
    return null;
  },
  HelpPopover: () => null,
  ApplicationCombinedList: () => null,
  ServerMap: () => null,
  // 실시간 화면의 우측 패널은 빼고 map만 그린다.
  Realtime: ({ MapView }: { MapView: React.ComponentType }) => (
    <div data-testid="map">
      <MapView />
    </div>
  ),
}));

// hooks barrel도 차트 라이브러리까지 끌어온다. 페이지가 쓰는 훅만 그 파일에서 직접 읽는다.
vi.mock('@pinpoint-fe/ui/src/hooks', async () => ({
  useServerMapSearchParameters: (
    await vi.importActual<
      typeof import('@pinpoint-fe/ui/src/hooks/searchParameters/useServerMapSearchParameters')
    >('@pinpoint-fe/ui/src/hooks/searchParameters/useServerMapSearchParameters')
  ).useServerMapSearchParameters,
}));

vi.mock('@pinpoint-fe/ui/src/hooks/serverMap', async () => ({
  ...(await vi.importActual<
    typeof import('@pinpoint-fe/ui/src/hooks/serverMap/useServerMapCurrentTarget')
  >('@pinpoint-fe/ui/src/hooks/serverMap/useServerMapCurrentTarget')),
  ...(await vi.importActual<
    typeof import('@pinpoint-fe/ui/src/hooks/serverMap/useCarrySelectedNode')
  >('@pinpoint-fe/ui/src/hooks/serverMap/useCarrySelectedNode')),
  ...(await vi.importActual<
    typeof import('@pinpoint-fe/ui/src/hooks/serverMap/useSelectPathApplication')
  >('@pinpoint-fe/ui/src/hooks/serverMap/useSelectPathApplication')),
  ...(await vi.importActual<
    typeof import('@pinpoint-fe/ui/src/hooks/serverMap/useSelectedNodeApplication')
  >('@pinpoint-fe/ui/src/hooks/serverMap/useSelectedNodeApplication')),
}));

const renderPage = (
  path: string,
  {
    requiresApplication = false,
    store = createStore(),
  }: { requiresApplication?: boolean; store?: ReturnType<typeof createStore> } = {},
) => {
  render(
    <Provider store={store}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route
            path="/serviceMap/realtime/*"
            element={
              <RealtimePage
                MapView={FakeMapView as never}
                requiresApplication={requiresApplication}
                serviceName={SERVICE}
                getPagePath={(application, queryParams) =>
                  getServiceMapPath(SERVICE, application, queryParams)
                }
                getRealtimePagePath={(application) =>
                  getServiceMapRealtimePath(SERVICE, application)
                }
              />
            }
          />
          {/* 기간 조회는 다른 화면이다. */}
          <Route path="*" element={null} />
        </Routes>
        <Probe />
      </MemoryRouter>
    </Provider>,
  );

  return store;
};

describe('RealtimePage without a base application', () => {
  test('selects the application the path carried, after removing it from the path', () => {
    renderPage(`/serviceMap/realtime/${SERVICE}/b-1@TOMCAT`);

    // 우측 패널의 조회 대상이 경로에서 정해지지 않도록 지운다. 지우기 전에는 대상으로 세우지 않는다.
    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/realtime/${SERVICE}`);
    expect(currentTarget()).toBeUndefined();

    deliverMapWithTarget();

    expectTargetSelected();
  });

  test('selects the child, not the collapsed service group that holds it', () => {
    renderPage(`/serviceMap/realtime/${SERVICE}/b-1@TOMCAT`);

    const child = appNode('B^b-1^TOMCAT', 'b-1');
    act(() =>
      deliver(
        mapOf([
          appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1'),
          { key: 'B', applicationName: 'B', serviceType: 'SERVICE', subNodes: [child] } as never,
        ]),
      ),
    );

    expect(currentTarget()).toMatchObject({ id: 'B^b-1^TOMCAT', ...TARGET, type: 'node' });
  });

  // 실시간 map은 2초마다 다시 온다. 그 사이 다른 노드를 골랐으면 경로의 application으로 되돌리지 않는다.
  test('selects it only once', () => {
    const store = renderPage(`/serviceMap/realtime/${SERVICE}/b-1@TOMCAT`);
    const a1 = appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1');
    const b1 = appNode(`${SERVICE}^b-1^TOMCAT`, 'b-1');
    act(() => deliver(mapOf([a1, b1])));

    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: a1.key,
        applicationName: 'a-1',
        serviceType: 'TOMCAT',
        type: 'node',
      }),
    );
    act(() => deliver(mapOf([a1, b1])));

    expect(currentTarget()).toMatchObject({ id: a1.key });
  });

  test('leaves nothing selected when the map does not have the application', () => {
    renderPage(`/serviceMap/realtime/${SERVICE}/b-1@TOMCAT`);

    act(() => deliver(mapOf([appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1')])));

    expect(currentTarget()).toBeUndefined();
    expect(screen.getByTestId('focus').textContent).toBe('');
  });

  test('carries the clicked node back to the period view', () => {
    const store = renderPage(`/serviceMap/realtime/${SERVICE}`);
    const b1 = appNode(`${SERVICE}^b-1^TOMCAT`, 'b-1');
    act(() => deliver(mapOf([b1])));
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: b1.key,
        applicationName: 'b-1',
        serviceType: 'TOMCAT',
        type: 'node',
      }),
    );

    act(() => datePicker.onChange?.({ isRealtime: false }));

    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/${SERVICE}/b-1@TOMCAT`);
  });

  test('carries nothing back to the period view when no node is selected', () => {
    renderPage(`/serviceMap/realtime/${SERVICE}`);
    act(() => deliver(mapOf([appNode(`${SERVICE}^b-1^TOMCAT`, 'b-1')])));

    act(() => datePicker.onChange?.({ isRealtime: false }));

    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/${SERVICE}`);
  });
});

describe('RealtimePage and the pinned active thread target', () => {
  const pinned = { path: `/serviceMap/realtime/${SERVICE}`, applicationName: 'a-1' };

  // application을 지운 경로는 들어올 때마다 같아, 남겨 두면 패널이 이전 노드를 계속 조회한다.
  test('releases the target pinned on an earlier visit when the path carries an application', () => {
    const store = createStore();
    store.set(activeThreadTargetAtom, pinned);
    renderPage(`/serviceMap/realtime/${SERVICE}/b-1@TOMCAT`, { store });

    expect(store.get(activeThreadTargetAtom)).toBeUndefined();
  });

  test('keeps the pinned target when the path carries no application', () => {
    const store = createStore();
    store.set(activeThreadTargetAtom, pinned);
    renderPage(`/serviceMap/realtime/${SERVICE}`, { store });

    expect(store.get(activeThreadTargetAtom)).toEqual(pinned);
  });
});

describe('RealtimePage with a base application', () => {
  // 남겨 두면 사이드 메뉴의 링크가 떠난 화면에서 고른 노드에 머문다.
  test('clears the selection when leaving the page', () => {
    const store = renderPage(`/serviceMap/realtime/${SERVICE}/a-1@TOMCAT`, {
      requiresApplication: true,
    });
    expect(store.get(serverMapCurrentTargetAtom)).toBeDefined();

    act(() => datePicker.onChange?.({ isRealtime: false }));

    expect(store.get(serverMapCurrentTargetAtom)).toBeUndefined();
  });

  // DEFAULT는 경로의 application이 곧 조회 대상이다. 지우지 않는다.
  test('keeps the application in the path and targets it', () => {
    renderPage(`/serviceMap/realtime/${SERVICE}/a-1@TOMCAT`, { requiresApplication: true });

    expect(screen.getByTestId('path').textContent).toBe(
      `/serviceMap/realtime/${SERVICE}/a-1@TOMCAT`,
    );
    expect(currentTarget()).toMatchObject({
      applicationName: 'a-1',
      serviceType: 'TOMCAT',
      type: 'node',
    });
  });

  test('goes back to the period view with the base application', () => {
    const store = renderPage(`/serviceMap/realtime/${SERVICE}/a-1@TOMCAT`, {
      requiresApplication: true,
    });
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: `${SERVICE}^b-1^TOMCAT`,
        applicationName: 'b-1',
        serviceType: 'TOMCAT',
        type: 'node',
      }),
    );

    act(() => datePicker.onChange?.({ isRealtime: false }));

    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/${SERVICE}/a-1@TOMCAT`);
  });

  // 노드 필터로 기준 노드를 숨기면 선택이 풀린다(`useClearHiddenTarget`). 그래도 map은 남아야 다른 노드를
  // 고르거나 숨긴 것을 되돌릴 수 있다.
  test('keeps the map when the selection is cleared', () => {
    const store = renderPage(`/serviceMap/realtime/${SERVICE}/a-1@TOMCAT`, {
      requiresApplication: true,
    });

    act(() => store.set(serverMapCurrentTargetAtom, undefined));

    expect(screen.queryByTestId('map')).not.toBeNull();
  });
});
