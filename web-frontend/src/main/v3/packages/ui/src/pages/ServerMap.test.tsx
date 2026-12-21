import { afterEach, describe, expect, test, vi } from 'vitest';
import React from 'react';
import { act, render, screen } from '@testing-library/react';
import { createStore, Provider, useAtomValue, useSetAtom } from 'jotai';
import { MemoryRouter, useLocation } from 'react-router';
import {
  serverMapCurrentTargetAtom,
  serverMapDataAtom,
  serverMapFocusNodeIdAtom,
} from '@pinpoint-fe/ui/src/atoms';
import { GetServerMap } from '@pinpoint-fe/ui/src/constants';
import { getServiceMapPath } from '@pinpoint-fe/ui/src/utils';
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
  LayoutWithHorizontalResizable: ({ children }: { children: React.ReactNode[] }) => (
    <div>{children[0]}</div>
  ),
}));

vi.mock('@pinpoint-fe/ui/src/components/ServerMap/ServerMapChartBoard', () => ({
  ServerMapChartsBoard: () => null,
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
  useServerMapCurrentTarget: (
    await vi.importActual<
      typeof import('@pinpoint-fe/ui/src/hooks/serverMap/useServerMapCurrentTarget')
    >('@pinpoint-fe/ui/src/hooks/serverMap/useServerMapCurrentTarget')
  ).useServerMapCurrentTarget,
  useFilterWizardOnClickApply: () => vi.fn(),
  useServerMapOnClickMenuItem: () => vi.fn(),
  useMapNodeFilterState: () => mockNodeFilter.current,
}));

// 노드 필터의 scope 계산(service·application)은 훅의 테스트가 본다. 여기서는 숨긴 상태만 넣는다.
const mockNodeFilter = vi.hoisted(() => ({
  current: { hidden: new Set<string>() } as { hidden: ReadonlySet<string> },
}));

const SERVICE = 'blogService';
const PERIOD = 'from=2026-11-26-10-00-00&to=2026-11-26-10-05-00';
const TARGET = { applicationName: 'b-1', serviceType: 'TOMCAT' };

const appNode = (key: string, applicationName: string, serviceType = 'TOMCAT') =>
  ({ key, applicationName, serviceType }) as GetServerMap.NodeData;

const mapOf = (nodeDataArray: GetServerMap.NodeData[]) =>
  ({
    applicationMapData: { nodeDataArray, linkDataArray: [] },
  }) as unknown as GetServerMap.Response;

/** map이 도착하는 것을 흉내 낸다. 테스트가 `deliver`로 원하는 때에 응답을 넣는다. */
let deliver: (data: GetServerMap.Response | undefined) => void = () => {};
const FakeMapView = () => {
  const setData = useSetAtom(serverMapDataAtom);
  deliver = (data) => setData(data);
  return null;
};

const Probe = () => {
  const target = useAtomValue(serverMapCurrentTargetAtom);
  const focusNodeId = useAtomValue(serverMapFocusNodeIdAtom);
  const { pathname } = useLocation();
  return (
    <>
      <div data-testid="path">{pathname}</div>
      <div data-testid="focus">{focusNodeId ?? ''}</div>
      <div data-testid="target">{target ? JSON.stringify(target) : ''}</div>
    </>
  );
};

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
        <ServerMapPage
          MapView={FakeMapView as never}
          requiresApplication={requiresApplication}
          serviceName={SERVICE}
          getPagePath={(application, queryParams) =>
            getServiceMapPath(SERVICE, application, queryParams)
          }
        />
        <Probe />
      </MemoryRouter>
    </Provider>,
  );

  return store;
};

const currentTarget = () => {
  const text = screen.getByTestId('target').textContent;
  return text ? JSON.parse(text) : undefined;
};

describe('ServerMapPage without a base application', () => {
  test('selects the application the link carried, after removing it from the path', () => {
    renderPage(`/serviceMap/${SERVICE}/b-1@TOMCAT?${PERIOD}`);

    // 통계 조회의 기준이 되지 않도록 경로에서는 지운다.
    expect(screen.getByTestId('path').textContent).toBe(`/serviceMap/${SERVICE}`);
    expect(currentTarget()).toBeUndefined();

    act(() =>
      deliver(
        mapOf([appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1'), appNode(`${SERVICE}^b-1^TOMCAT`, 'b-1')]),
      ),
    );

    expect(currentTarget()).toEqual({
      id: `${SERVICE}^b-1^TOMCAT`,
      ...TARGET,
      imgPath: expect.stringContaining('TOMCAT'),
      type: 'node',
    });
    // 기준 노드가 없는 map은 전체를 기준으로 센터링하므로 그 노드로 옮겨 달라고 요청한다.
    expect(screen.getByTestId('focus').textContent).toBe(`${SERVICE}^b-1^TOMCAT`);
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
