import { beforeEach, describe, expect, test, vi } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { getDefaultStore } from 'jotai';
import {
  configurationAtom,
  selectedServiceAtom,
  serverMapCurrentTargetAtom,
  serverMapDataAtom,
} from '@pinpoint-fe/ui/src/atoms';
import { Configuration, GetServerMap } from '@pinpoint-fe/ui/src/constants';
import { useSelectedNodeApplication } from './useSelectedNodeApplication';

// 화면의 service는 경로에서 읽으므로(`useRequestService`) 위치를 고정한다.
vi.mock('react-router', async (importOriginal) => ({
  ...(await importOriginal<typeof import('react-router')>()),
  useLocation: () => ({ pathname: '/serviceMap/aService' }),
}));

const store = getDefaultStore();

const setEnableServiceMap = (enable: boolean) =>
  act(() => {
    store.set(configurationAtom, {
      'experimental.enableServiceMap.value': enable,
    } as unknown as Configuration);
  });

const serverNode = (serviceName: string, applicationName: string) =>
  ({
    key: `${serviceName}^${applicationName}^TOMCAT`,
    serviceName,
    applicationName,
    serviceType: 'TOMCAT',
    nodeCategory: GetServerMap.NodeCategory.SERVER,
  }) as GetServerMap.NodeData;

const a1 = serverNode('aService', 'a-1');
// 다른 service는 접힌 service group의 자식으로 온다.
const b1 = serverNode('bService', 'b-1');
const bGroup = {
  key: 'bService',
  applicationName: 'bService',
  serviceType: 'SERVICE',
  subNodes: [b1],
} as unknown as GetServerMap.NodeData;

const select = (node: GetServerMap.NodeData) =>
  act(() => {
    store.set(serverMapDataAtom, {
      applicationMapData: { nodeDataArray: [a1, bGroup], linkDataArray: [] },
    } as unknown as GetServerMap.Response);
    store.set(serverMapCurrentTargetAtom, {
      id: node.key,
      applicationName: node.applicationName,
      serviceType: node.serviceType,
      type: 'node',
    });
  });

const render = () => renderHook(() => useSelectedNodeApplication()).result.current;

describe('useSelectedNodeApplication', () => {
  beforeEach(() => {
    act(() => {
      store.set(selectedServiceAtom, 'aService');
    });
    setEnableServiceMap(true);
  });

  test('is the selected server node of the service on screen', () => {
    select(a1);

    expect(render()).toEqual({ applicationName: 'a-1', serviceType: 'TOMCAT' });
  });

  // `/{page}/aService/b-1@TOMCAT`은 aService에 없는 application을 가리킨다. 사이드 메뉴의 inspector
  // 링크도 그 값으로 만들어져 빈 화면이 열린다.
  test('is null when the selected node belongs to another service', () => {
    select(b1);

    expect(render()).toBeNull();
  });

  test('is null when nothing is selected', () => {
    act(() => {
      store.set(serverMapCurrentTargetAtom, undefined);
    });

    expect(render()).toBeNull();
  });

  // 설정이 꺼져 있으면 service 개념이 없다. 노드의 serviceName을 보지 않는다.
  test('is the selected server node when the service map is turned off', () => {
    setEnableServiceMap(false);
    select(b1);

    expect(render()).toEqual({ applicationName: 'b-1', serviceType: 'TOMCAT' });
  });
});
