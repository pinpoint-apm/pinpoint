import { expect } from 'vitest';
import { act, screen } from '@testing-library/react';
import { useAtomValue, useSetAtom } from 'jotai';
import { useLocation } from 'react-router';
import {
  serverMapCurrentTargetAtom,
  serverMapDataAtom,
  serverMapFocusNodeIdAtom,
} from '@pinpoint-fe/ui/src/atoms';
import { GetServerMap } from '@pinpoint-fe/ui/src/constants';

/**
 * map 페이지(`ServerMapPage`, `RealtimePage`) 테스트가 함께 쓰는 표지들.
 * map과 우측 패널은 각자 테스트가 있으므로 표지로 바꾸고, 페이지가 세운 선택과 경로만 본다.
 */

export const SERVICE = 'blogService';
export const TARGET = { applicationName: 'b-1', serviceType: 'TOMCAT' };

export const appNode = (
  key: string,
  applicationName: string,
  serviceType = 'TOMCAT',
  nodeCategory = GetServerMap.NodeCategory.SERVER,
) => ({ key, applicationName, serviceType, nodeCategory }) as GetServerMap.NodeData;

export const mapOf = (nodeDataArray: GetServerMap.NodeData[]) =>
  ({
    applicationMapData: { nodeDataArray, linkDataArray: [] },
  }) as unknown as GetServerMap.Response;

let setMapData: (data: GetServerMap.Response | undefined) => void = () => {};

/** map이 도착하는 것을 흉내 낸다. 테스트가 원하는 때에 응답을 넣는다. */
export const deliver = (data: GetServerMap.Response | undefined) => setMapData(data);

/** 페이지의 `MapView` 자리에 넣는다. `deliver`가 이 표지를 통해 map 응답을 넣는다. */
export const FakeMapView = () => {
  setMapData = useSetAtom(serverMapDataAtom);
  return null;
};

/** 지금 경로와 선택, 옮겨 보여줄 노드를 화면에 적는다. 페이지와 같은 라우터·store 안에 둔다. */
export const Probe = () => {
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

export const currentPath = () => screen.getByTestId('path').textContent;

export const currentTarget = () => {
  const text = screen.getByTestId('target').textContent;
  return text ? JSON.parse(text) : undefined;
};

export const focusedNodeId = () => screen.getByTestId('focus').textContent;

/** 경로에 실려 올 b-1과 다른 노드 하나가 있는 map을 넣는다. */
export const deliverMapWithTarget = () =>
  act(() =>
    deliver(
      mapOf([appNode(`${SERVICE}^a-1^TOMCAT`, 'a-1'), appNode(`${SERVICE}^b-1^TOMCAT`, 'b-1')]),
    ),
  );

/** b-1을 클릭한 것과 같은 선택이 섰고, map이 그 노드로 옮겨 달라고 요청했는지. */
export const expectTargetSelected = () => {
  expect(currentTarget()).toEqual({
    id: `${SERVICE}^b-1^TOMCAT`,
    ...TARGET,
    imgPath: expect.stringContaining('TOMCAT'),
    type: 'node',
  });
  // 기준 노드가 없는 map은 전체를 기준으로 센터링하므로 그 노드로 옮겨 달라고 요청한다.
  expect(focusedNodeId()).toBe(`${SERVICE}^b-1^TOMCAT`);
};
