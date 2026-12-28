import { afterEach, describe, expect, test, vi } from 'vitest';
import React from 'react';
import { act, render, screen, waitFor } from '@testing-library/react';
import { createStore, Provider } from 'jotai';
import { createMemoryRouter, MemoryRouter, Route, RouterProvider, Routes } from 'react-router';
import { serverMapCurrentTargetAtom, serverMapDataAtom } from '@pinpoint-fe/ui/src/atoms';
import { GetServerMap } from '@pinpoint-fe/ui/src/constants';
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
import { ServerMapPage } from './ServerMap';

/**
 * 기준 application이 필요 없는 map(비DEFAULT servicemap)에 application이 실린 링크로 들어왔을 때,
 * 화면이 그 application을 경로에서 지우면서도 그 노드를 선택해 두는지 본다. (이슈 #11280)
 *
 * map과 우측 패널은 각자 테스트가 있으므로 표지로 바꾸고, 페이지가 세운 선택만 본다.
 */

/** 날짜 선택기가 부르는 onChange. 테스트가 조회 구간을 바꾸는 데 쓴다. */
const datePicker = vi.hoisted(() => ({
  onChange: undefined as
    | ((state: { formattedDates?: { from: string; to: string }; isRealtime?: boolean }) => void)
    | undefined,
}));

/** 우측 패널이 마지막으로 받은, 곧 고를 application. */
const chartsBoard = vi.hoisted(() => ({ pendingApplication: undefined as unknown }));

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key }),
}));

// 루트 barrel은 패키지 전체(cytoscape, echarts …)를 끌어온다. 이 테스트에는 필요 없다.
vi.mock('@pinpoint-fe/ui', () => ({
  MainHeader: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  DatetimePicker: ({ onChange }: { onChange: typeof datePicker.onChange }) => {
    datePicker.onChange = onChange;
    return null;
  },
  FilterWizard: () => null,
  HelpPopover: () => null,
  ApplicationCombinedList: () => null,
  ServerMap: () => null,
  LayoutWithHorizontalResizable: ({
    children,
  }: {
    children: [React.ReactNode, (sizes: object) => React.ReactNode];
  }) => (
    <div>
      {children[0]}
      {children[1]({})}
    </div>
  ),
}));

vi.mock('@pinpoint-fe/ui/src/components/ServerMap/ServerMapChartBoard', () => ({
  ServerMapChartsBoard: ({ pendingApplication }: { pendingApplication?: unknown }) => {
    chartsBoard.pendingApplication = pendingApplication;
    return null;
  },
}));

// hooks barrel도 차트 라이브러리까지 끌어온다. 페이지가 쓰는 훅만 그 파일에서 직접 읽는다.
vi.mock('@pinpoint-fe/ui/src/hooks', async () => ({
  useConfiguration: () => ({}),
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
  useFilterWizardOnClickApply: () => vi.fn(),
  useServerMapOnClickMenuItem: () => vi.fn(),
  useMapNodeFilterState: () => mockNodeFilter.current,
}));

// 노드 필터의 scope 계산(service·application)은 훅의 테스트가 본다. 여기서는 숨긴 상태만 넣는다.
const mockNodeFilter = vi.hoisted(() => ({
  current: { hidden: new Set<string>() } as { hidden: ReadonlySet<string> },
}));

const PERIOD = 'from=2026-11-26-10-00-00&to=2026-11-26-10-05-00';

const renderPage = (
  path: string,
  initialData?: GetServerMap.Response,
  { requiresApplication = false }: { requiresApplication?: boolean } = {},
) => {
  const store = createStore();
  store.set(serverMapDataAtom, initialData);

  render(
    <Provider store={store}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          {/* 실시간 보기는 다른 화면이다. 이 페이지가 그 경로에 남아 있으면 경로를 제 것처럼 다룬다. */}
          <Route path="/serviceMap/realtime/*" element={null} />
          <Route
            path="*"
            element={
              <ServerMapPage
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
        </Routes>
        <Probe />
      </MemoryRouter>
    </Provider>,
  );

  return store;
};

describe('ServerMapPage without a base application', () => {
  test('selects the application the link carried, after removing it from the path', () => {
    renderPage(`/serviceMap/${SERVICE}/b-1@TOMCAT?${PERIOD}`);

    // 통계 조회의 기준이 되지 않도록 경로에서는 지운다.
    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/${SERVICE}`);
    expect(currentTarget()).toBeUndefined();

    deliverMapWithTarget();

    expectTargetSelected();
  });

  // map이 이미 캐시에 있어 경로를 지우기 전에 도착한 경우. 그때 세우면 지우기 전 경로로 도장이
  // 찍혀 곧 남의 선택이 된다.
  test('selects the application when the map was there before the path was cleaned', () => {
    renderPage(
      `/serviceMap/${SERVICE}/b-1@TOMCAT?${PERIOD}`,
      mapOf([appNode(`${SERVICE}^b-1^TOMCAT`, 'b-1')]),
    );

    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/${SERVICE}`);
    expect(currentTarget()).toMatchObject({ id: `${SERVICE}^b-1^TOMCAT`, ...TARGET });
  });

  // 다른 service의 application은 접힌 service group의 자식으로 온다. group은 선택 대상이 아니므로
  // 팝업에서 그 자식을 고른 것과 같은 선택이어야 한다.
  test('selects the child, not the collapsed service group that holds it', () => {
    renderPage(`/serviceMap/${SERVICE}/b-1@TOMCAT?${PERIOD}`);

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
    expect(screen.getByTestId('focus').textContent).toBe('B^b-1^TOMCAT');
  });

  // 실제 라우터는 로더를 기다리느라 경로를 한 박자 늦게 지운다. 그 사이 map이 다시 와도 임시 선택을 세우지
  // 않아야 한다. 세우면 경로를 지울 때 풀렸다가 다시 서며 map과 우측 패널이 흔들린다.
  test('selects nothing until the path is cleaned, and keeps the panel on the application', async () => {
    let finishLoader = () => {};
    let isFirst = true;
    const store = createStore();
    const router = createMemoryRouter(
      [
        {
          path: '*',
          loader: () => {
            if (isFirst) {
              isFirst = false;
              return null;
            }
            return new Promise((resolve) => (finishLoader = () => resolve(null)));
          },
          element: (
            <>
              <ServerMapPage
                MapView={FakeMapView as never}
                requiresApplication={false}
                serviceName={SERVICE}
                getPagePath={(application, queryParams) =>
                  getServiceMapPath(SERVICE, application, queryParams)
                }
              />
              <Probe />
            </>
          ),
        },
      ],
      { initialEntries: [`/serviceMap/${SERVICE}/b-1@TOMCAT?${PERIOD}`] },
    );
    render(
      <Provider store={store}>
        <RouterProvider router={router} />
      </Provider>,
    );
    // 경로가 그려진 뒤에도 effect는 아직 돌지 않았을 수 있다(느린 CI). 그 전에 map을 넣으면 화면이 그것을
    // 받지 못하므로, 경로의 application을 기억할 때까지 기다린다.
    await waitFor(() => expect(chartsBoard.pendingApplication).toEqual(TARGET));

    deliverMapWithTarget();
    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/${SERVICE}/b-1@TOMCAT`);
    expect(currentTarget()).toBeUndefined();
    expect(chartsBoard.pendingApplication).toEqual(TARGET);

    await act(async () => finishLoader());
    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/${SERVICE}`);
    expectTargetSelected();
    expect(chartsBoard.pendingApplication).toBeUndefined();
  });

  test('keeps the panel on the application while the map is still loading', () => {
    renderPage(`/serviceMap/${SERVICE}/b-1@TOMCAT?${PERIOD}`);
    expect(chartsBoard.pendingApplication).toEqual(TARGET);

    act(() => deliver(mapOf([appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1')])));
    expect(chartsBoard.pendingApplication).toBeUndefined();
  });

  test('selects it only once', () => {
    renderPage(`/serviceMap/${SERVICE}/b-1@TOMCAT?${PERIOD}`);
    const map = mapOf([appNode(`${SERVICE}^b-1^TOMCAT`, 'b-1')]);

    act(() => deliver(map));
    expect(currentTarget()).toMatchObject(TARGET);

    // 다른 노드로 옮겨 고른 뒤 map이 다시 와도(새 객체) 링크의 application으로 되돌리지 않는다.
    act(() => deliver(mapOf([appNode(`${SERVICE}^b-1^TOMCAT`, 'b-1')])));
    expect(currentTarget()).toMatchObject(TARGET);
  });

  test('leaves nothing selected when the map does not have the application', () => {
    renderPage(`/serviceMap/${SERVICE}/b-1@TOMCAT?${PERIOD}`);

    act(() => deliver(mapOf([appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1')])));

    expect(currentTarget()).toBeUndefined();
    expect(screen.getByTestId('focus').textContent).toBe('');
  });

  test('selects nothing when the link carried no application', () => {
    renderPage(`/serviceMap/${SERVICE}?${PERIOD}`);

    act(() => deliver(mapOf([appNode(`${SERVICE}^b-1^TOMCAT`, 'b-1')])));

    expect(currentTarget()).toBeUndefined();
  });
});

/**
 * 조회 구간을 바꾸면 map이 다시 오는데, 고른 노드가 새 map에 없을 수 있다. 그 선택을 남겨 두면
 * 응답에 없는 노드를 표시용 필드로 조회해 `/histogram/statistics`가 400을 받는다. (이슈 #11316)
 */
describe('ServerMapPage when the base node is hidden', () => {
  const a1 = appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1');

  afterEach(() => {
    mockNodeFilter.current = { hidden: new Set() };
  });

  test('does not select the hidden base node when a new map arrives', () => {
    mockNodeFilter.current = { hidden: new Set([a1.key]) };
    renderPage(`/serviceMap/${SERVICE}/a-1@TOMCAT?${PERIOD}`, undefined, {
      requiresApplication: true,
    });

    act(() => deliver(mapOf([a1])));

    expect(currentTarget()).toBeUndefined();
  });

  test('does not select the hidden base node when the search period changes', () => {
    const s3 = appNode(`${SERVICE}^S3^S3`, 'S3', 'S3');
    mockNodeFilter.current = { hidden: new Set([a1.key]) };
    const store = renderPage(`/serviceMap/${SERVICE}/a-1@TOMCAT?${PERIOD}`, undefined, {
      requiresApplication: true,
    });
    act(() => deliver(mapOf([a1, s3])));
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: s3.key,
        applicationName: 'S3',
        serviceType: 'S3',
        type: 'node',
      }),
    );

    act(() =>
      datePicker.onChange?.({
        formattedDates: { from: '2026-11-25-10-00-00', to: '2026-11-26-10-00-00' },
      }),
    );

    expect(currentTarget()).toBeUndefined();
  });
});

describe('ServerMapPage when a new map arrives', () => {
  const a1 = appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1');
  const s3 = appNode(`${SERVICE}^S3^S3`, 'S3', 'S3');
  const clickNode = (store: ReturnType<typeof createStore>, node: GetServerMap.NodeData) =>
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: node.key,
        applicationName: node.applicationName,
        serviceType: node.serviceType,
        type: 'node',
      }),
    );

  test('selects the base node again when the clicked node is gone', () => {
    const store = renderPage(`/serviceMap/${SERVICE}/a-1@TOMCAT?${PERIOD}`, undefined, {
      requiresApplication: true,
    });
    act(() => deliver(mapOf([a1, s3])));
    clickNode(store, s3);

    act(() => deliver(mapOf([a1])));

    expect(currentTarget()).toMatchObject({
      applicationName: 'a-1',
      serviceType: 'TOMCAT',
      type: 'node',
    });
  });

  test('clears the selection when the clicked node is gone and the map has no base node', () => {
    const store = renderPage(`/serviceMap/${SERVICE}?${PERIOD}`);
    act(() => deliver(mapOf([a1, s3])));
    clickNode(store, s3);

    act(() => deliver(mapOf([a1])));

    expect(currentTarget()).toBeUndefined();
  });

  test('keeps the clicked node when it is still there', () => {
    const store = renderPage(`/serviceMap/${SERVICE}?${PERIOD}`);
    act(() => deliver(mapOf([a1, s3])));
    clickNode(store, s3);

    act(() => deliver(mapOf([a1, s3])));

    expect(currentTarget()).toMatchObject({ id: s3.key, applicationName: 'S3' });
  });

  // 팝업에서 고른 service group의 자식도 선택이다. 최상위 노드만 보면 사라진 것으로 잘못 판단한다.
  test('keeps a child of a service group when it is still there', () => {
    const child = appNode('B^b-1^TOMCAT', 'b-1');
    const group = { key: 'B', applicationName: 'B', serviceType: 'SERVICE', subNodes: [child] };
    const store = renderPage(`/serviceMap/${SERVICE}/a-1@TOMCAT?${PERIOD}`, undefined, {
      requiresApplication: true,
    });
    act(() => deliver(mapOf([a1, group as never])));
    clickNode(store, child);

    act(() => deliver(mapOf([a1, { ...group } as never])));

    expect(currentTarget()).toMatchObject({ id: child.key, applicationName: 'b-1' });
  });

  test('selects the base node again when a node of the merged group is gone', () => {
    const mysql1 = appNode(`${SERVICE}^db1^MYSQL`, 'db1', 'MYSQL');
    const mysql2 = appNode(`${SERVICE}^db2^MYSQL`, 'db2', 'MYSQL');
    const store = renderPage(`/serviceMap/${SERVICE}/a-1@TOMCAT?${PERIOD}`, undefined, {
      requiresApplication: true,
    });
    act(() => deliver(mapOf([a1, mysql1, mysql2])));
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: `${a1.key}_MergeSingleNodesByServerMap^MYSQL`,
        type: 'node',
        nodes: [mysql1, mysql2].map(({ key, applicationName }) => ({
          id: key,
          label: applicationName,
        })),
      }),
    );

    act(() => deliver(mapOf([a1, mysql1, mysql2])));
    expect(currentTarget()).toMatchObject({ id: `${a1.key}_MergeSingleNodesByServerMap^MYSQL` });

    act(() => deliver(mapOf([a1, mysql1])));
    expect(currentTarget()).toMatchObject({ applicationName: 'a-1', serviceType: 'TOMCAT' });
  });
});

/**
 * 조회 구간을 바꾸면 고른 노드를 놓고 처음 들어온 상태로 돌린다 — DEFAULT는 기준 노드, 그 밖의
 * service는 선택 없음. 새 map이 오기 전에 이전 노드로 새 구간을 조회하지 않도록 이동하기 전에
 * 바꾼다. (이슈 #11316)
 */
describe('ServerMapPage when the search period changes', () => {
  const a1 = appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1');
  const s3 = appNode(`${SERVICE}^S3^S3`, 'S3', 'S3');
  const NEW_PERIOD = { from: '2026-11-25-10-00-00', to: '2026-11-26-10-00-00' };
  const clickS3 = (store: ReturnType<typeof createStore>) =>
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: s3.key,
        applicationName: 'S3',
        serviceType: 'S3',
        type: 'node',
      }),
    );

  test('selects the base node before the new map arrives on the DEFAULT service', () => {
    const store = renderPage(`/serviceMap/${SERVICE}/a-1@TOMCAT?${PERIOD}`, undefined, {
      requiresApplication: true,
    });
    act(() => deliver(mapOf([a1, s3])));
    clickS3(store);

    act(() => datePicker.onChange?.({ formattedDates: NEW_PERIOD }));

    expect(currentTarget()).toMatchObject({ applicationName: 'a-1', serviceType: 'TOMCAT' });
    expect(currentTarget().id).toBeUndefined();
  });

  // 기준 노드로 세운 선택에는 id가 없다. nodeKey가 없는 노드와 undefined끼리 같다고 보면 기준
  // 노드가 사라져도 그 선택이 남는다.
  test('clears the base node selection when the new map no longer has the base node', () => {
    const store = renderPage(`/serviceMap/${SERVICE}/a-1@TOMCAT?${PERIOD}`, undefined, {
      requiresApplication: true,
    });
    act(() => deliver(mapOf([a1, s3])));
    clickS3(store);
    act(() => datePicker.onChange?.({ formattedDates: NEW_PERIOD }));
    expect(currentTarget()).toMatchObject({ applicationName: 'a-1' });

    act(() => deliver(mapOf([s3])));

    expect(currentTarget()).toBeUndefined();
  });

  test('selects nothing on a service without a base application', () => {
    const store = renderPage(`/serviceMap/${SERVICE}?${PERIOD}`);
    act(() => deliver(mapOf([a1, s3])));
    clickS3(store);

    act(() => datePicker.onChange?.({ formattedDates: NEW_PERIOD }));

    expect(currentTarget()).toBeUndefined();
  });

  test('keeps the clicked node when the same period is chosen again', () => {
    const store = renderPage(`/serviceMap/${SERVICE}?${PERIOD}`);
    act(() => deliver(mapOf([a1, s3])));
    clickS3(store);

    act(() =>
      datePicker.onChange?.({
        formattedDates: { from: '2026-11-26-10-00-00', to: '2026-11-26-10-05-00' },
      }),
    );

    expect(currentTarget()).toMatchObject({ id: s3.key });
  });
});

/**
 * 실시간 버튼을 누르면 고른 노드가 실시간 보기에서도 선택된 채로 열려야 한다. 기준 application이 없는
 * map은 고른 노드를 경로에 실어 보내고, 실시간 보기가 지우기 전에 읽어 다시 고른다. (이슈 #11390)
 */
describe('ServerMapPage when switching to the realtime view', () => {
  const a1 = appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1');
  const b1 = appNode(`${SERVICE}^b-1^TOMCAT`, 'b-1');
  const switchToRealtime = () => act(() => datePicker.onChange?.({ isRealtime: true }));

  test('carries the clicked node on a service without a base application', () => {
    const store = renderPage(`/serviceMap/${SERVICE}?${PERIOD}`);
    act(() => deliver(mapOf([a1, b1])));
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: b1.key,
        applicationName: 'b-1',
        serviceType: 'TOMCAT',
        type: 'node',
      }),
    );

    switchToRealtime();

    expect(screen.getByTestId('path').textContent).toBe(
      `/serviceMap/realtime/${SERVICE}/b-1@TOMCAT`,
    );
  });

  // 다른 service의 노드는 그 service group의 자식이다. 실시간 보기도 같은 자식을 찾아 고른다.
  test('carries a child of a service group', () => {
    const child = appNode('B^b-2^TOMCAT', 'b-2');
    const store = renderPage(`/serviceMap/${SERVICE}?${PERIOD}`);
    act(() =>
      deliver(
        mapOf([
          a1,
          { key: 'B', applicationName: 'B', serviceType: 'SERVICE', subNodes: [child] } as never,
        ]),
      ),
    );
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: child.key,
        applicationName: 'b-2',
        serviceType: 'TOMCAT',
        type: 'node',
      }),
    );

    switchToRealtime();

    expect(screen.getByTestId('path').textContent).toBe(
      `/serviceMap/realtime/${SERVICE}/b-2@TOMCAT`,
    );
  });

  // 서버가 아닌 노드(DB·USER 등)는 싣지 않는다. 실린 application은 사이드 메뉴 링크에도 쓰인다.
  test('carries nothing when a non-server node is selected', () => {
    const db = appNode(`${SERVICE}^db1^MYSQL`, 'db1', 'MYSQL', GetServerMap.NodeCategory.DATABASE);
    const store = renderPage(`/serviceMap/${SERVICE}?${PERIOD}`);
    act(() => deliver(mapOf([a1, db])));
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: db.key,
        applicationName: 'db1',
        serviceType: 'MYSQL',
        type: 'node',
      }),
    );

    switchToRealtime();

    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/realtime/${SERVICE}`);
  });

  // 링크의 출발지를 실으면 고르지 않은 노드가 선택된다.
  test('carries nothing when a link is selected', () => {
    const store = renderPage(`/serviceMap/${SERVICE}?${PERIOD}`);
    act(() => deliver(mapOf([a1, b1])));
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: `${a1.key}~${b1.key}`,
        source: a1.key,
        target: b1.key,
        type: 'edge',
      }),
    );

    switchToRealtime();

    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/realtime/${SERVICE}`);
  });

  test('carries nothing when no node is selected', () => {
    renderPage(`/serviceMap/${SERVICE}?${PERIOD}`);
    act(() => deliver(mapOf([a1, b1])));

    switchToRealtime();

    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/realtime/${SERVICE}`);
  });

  // 기준 application이 있는 map은 그것이 곧 실시간 보기의 조회 대상이다. 고른 노드로 바꾸지 않는다.
  test('carries the base application on the DEFAULT service', () => {
    const store = renderPage(`/serviceMap/${SERVICE}/a-1@TOMCAT?${PERIOD}`, undefined, {
      requiresApplication: true,
    });
    act(() => deliver(mapOf([a1, b1])));
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: b1.key,
        applicationName: 'b-1',
        serviceType: 'TOMCAT',
        type: 'node',
      }),
    );

    switchToRealtime();

    expect(screen.getByTestId('path').textContent).toBe(
      `/serviceMap/realtime/${SERVICE}/a-1@TOMCAT`,
    );
  });
});
