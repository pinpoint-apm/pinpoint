import { describe, expect, test, vi } from 'vitest';
import React from 'react';
import { act, render } from '@testing-library/react';
import { createStore, Provider, useSetAtom } from 'jotai';
import { MemoryRouter, Route, Routes } from 'react-router';
import {
  activeThreadTargetAtom,
  configurationAtom,
  serverMapCarriedNodeAtom,
  serverMapCurrentTargetAtom,
  serverMapDataAtom,
} from '@pinpoint-fe/ui/src/atoms';
import { Configuration, GetServerMap } from '@pinpoint-fe/ui/src/constants';
import { getServiceMapPath, getServiceMapRealtimePath } from '@pinpoint-fe/ui/src/utils';
import {
  SERVICE,
  Probe,
  appNode,
  currentPath,
  currentTarget,
  focusedNodeId,
  mapOf,
} from './__fixtures__/mapPage';
import { ServerMapPage } from './ServerMap';
import { RealtimePage } from './Realtime';

/**
 * 비DEFAULT servicemap에서 **다른 service의 노드**를 고른 채 기간 조회 ↔ 실시간으로 오갈 때 선택이
 * 이어지는지, 두 페이지를 함께 띄워 본다. 그 노드는 경로에 실리지 않아야 한다 — 실리면 사이드 메뉴
 * 링크가 보고 있는 service에 없는 application을 가리킨다.
 */

const datePicker = vi.hoisted(() => ({
  onChange: undefined as ((state: { isRealtime?: boolean }) => void) | undefined,
}));

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (key: string) => key }) }));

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
  Realtime: ({ MapView }: { MapView: React.ComponentType }) => <MapView />,
}));

vi.mock('@pinpoint-fe/ui/src/components/ServerMap/ServerMapChartBoard', () => ({
  ServerMapChartsBoard: () => null,
}));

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
  useMapNodeFilterState: () => ({ hidden: new Set() }),
}));

const nodeOf = (service: string, name: string, category = GetServerMap.NodeCategory.SERVER) => ({
  ...appNode(`${service}^${name}^TOMCAT`, name, 'TOMCAT', category),
  serviceName: service,
});
// 보고 있는 service에도 이름이 같은 application이 있다. 이름으로 찾으면 이쪽이 골라진다.
const own = nodeOf(SERVICE, 'b-1');
const other = nodeOf('B', 'b-1');
const otherDb = nodeOf('B', 'db', GetServerMap.NodeCategory.DATABASE);
const group = {
  key: 'B',
  applicationName: 'B',
  serviceType: 'TOMCAT',
  serviceName: 'B',
  subNodes: [other, otherDb],
} as unknown as GetServerMap.NodeData;

/** 실제 map처럼, 들어오면 떠난 화면의 map을 비우고 제 응답을 기다린다. */
const MapView = () => {
  const setData = useSetAtom(serverMapDataAtom);
  React.useEffect(() => setData(undefined), [setData]);
  return null;
};

const REALTIME = `/serviceMap/realtime/${SERVICE}`;
const PERIOD = `/serviceMap/${SERVICE}`;

const setup = (path: string) => {
  const store = createStore();
  store.set(configurationAtom, {
    'experimental.enableServiceMap.value': true,
  } as unknown as Configuration);
  const pageProps = {
    MapView: MapView as never,
    requiresApplication: false,
    serviceName: SERVICE,
    getPagePath: ((application, params) =>
      getServiceMapPath(
        SERVICE,
        application,
        params,
      )) as typeof import('@pinpoint-fe/ui/src/utils').getServerMapPath,
    getRealtimePagePath: ((application) =>
      getServiceMapRealtimePath(
        SERVICE,
        application,
      )) as typeof import('@pinpoint-fe/ui/src/utils').getRealtimePath,
  };
  render(
    <Provider store={store}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/serviceMap/realtime/*" element={<RealtimePage {...pageProps} />} />
          <Route path="*" element={<ServerMapPage {...pageProps} />} />
        </Routes>
        <Probe />
      </MemoryRouter>
    </Provider>,
  );
  const deliver = (nodes = [own, group]) =>
    act(() => store.set(serverMapDataAtom, mapOf(nodes.map((node) => ({ ...node })))));
  const select = ({ key, applicationName, serviceType }: GetServerMap.NodeData) =>
    act(() =>
      store.set(serverMapCurrentTargetAtom, {
        id: key,
        applicationName,
        serviceType,
        type: 'node',
      }),
    );
  return { store, deliver, select };
};

const switchTo = (isRealtime: boolean) => act(() => datePicker.onChange?.({ isRealtime }));

describe('switching between the period and realtime views', () => {
  test.each([
    { name: 'period -> realtime', from: PERIOD, to: REALTIME, isRealtime: true },
    { name: 'realtime -> period', from: REALTIME, to: PERIOD, isRealtime: false },
  ])('keeps a node of another service selected ($name)', ({ from, to, isRealtime }) => {
    const { store, deliver, select } = setup(from);
    deliver();
    select(other);

    switchTo(isRealtime);

    expect(currentPath()).toBe(to);
    // 새 map이 오기 전에는 고르지 않는다.
    expect(currentTarget()).toBeUndefined();
    deliver();
    expect(currentTarget()).toMatchObject({ id: other.key, type: 'node' });
    expect(focusedNodeId()).toBe(other.key);
    expect(store.get(serverMapCarriedNodeAtom)).toBeUndefined();
  });

  test('keeps it over a round trip, and does not reselect it afterwards', () => {
    const { deliver, select } = setup(PERIOD);
    deliver();
    select(other);
    switchTo(true);
    deliver();
    switchTo(false);
    deliver();
    expect(currentTarget()).toMatchObject({ id: other.key });

    select(own);
    deliver();
    expect(currentTarget()).toMatchObject({ id: own.key });
  });

  test('selects nothing when the new map does not have the node', () => {
    const { deliver, select } = setup(PERIOD);
    deliver();
    select(other);
    switchTo(true);
    deliver([own]);

    expect(currentTarget()).toBeUndefined();
  });

  test('does not carry a non-server node', () => {
    const { deliver, select } = setup(PERIOD);
    deliver();
    select(otherDb);
    switchTo(true);
    deliver();

    expect(currentTarget()).toBeUndefined();
  });

  test('releases the active thread target pinned on an earlier visit', () => {
    const { store, deliver, select } = setup(PERIOD);
    store.set(activeThreadTargetAtom, { path: REALTIME, applicationName: 'a-1' });
    deliver();
    select(other);
    switchTo(true);

    expect(store.get(activeThreadTargetAtom)).toBeUndefined();
  });
});
