import React from 'react';
import { useAtom, useAtomValue, useSetAtom } from 'jotai';
import { useNavigate } from 'react-router';
import {
  serverMapCarriedNodeAtom,
  serverMapCurrentTargetAtom,
  serverMapDataAtom,
  serverMapFocusNodeIdAtom,
} from '@pinpoint-fe/ui/src/atoms';
import { ApplicationType, GetServerMap } from '@pinpoint-fe/ui/src/constants';
import {
  findNodeOrSubNodeOfApplication,
  getServerImagePath,
  withServiceGroupChildren,
} from '@pinpoint-fe/ui/src/utils';

export interface UseSelectPathApplicationParams {
  /** 기준 application이 필요 없는 map(비DEFAULT servicemap)인지. 아니면 아무것도 하지 않는다. */
  enabled: boolean;
  /** 지금 경로에 실린 application. */
  application?: ApplicationType | null;
  /** 지금 경로. 경로가 바뀌면 선택을 다시 판단한다. */
  pathname: string;
  /** application 세그먼트를 지운 목적지(기간 조회는 query string까지, 실시간 보기는 경로만). */
  cleanedPath: string;
}

/**
 * 기준 application이 필요 없는 map의 경로에 실려 들어온 application을 경로에서 지우고, map이
 * 도착하면 그 노드를 **클릭한 것과 같은 선택**으로 한 번 세운다. 기간 조회(`ServerMapPage`, 이슈
 * #11280)와 실시간 보기(`RealtimePage`, 이슈 #11390)가 같은 규칙을 쓴다.
 *
 * - 경로의 application 세그먼트는 기준이 될 수 없으므로 지운다. 그대로 두면 노드를 클릭했을 때 통계
 *   조회의 기준이 그 값으로 잡혀 클릭한 노드와 다른 데이터를 보여준다. 다만 그 application은 "이
 *   노드를 보러 왔다"는 뜻이라(알람의 View Details, 기간 조회 ↔ 실시간 전환) 지우기 전에 기억해 둔다.
 *   통계 조회의 기준은 경로가 아니라 고른 노드에서 나오므로 위 문제가 없다.
 * - 경로가 아직 그 application을 싣고 있으면(지우는 이동 전) 기다린다. 지금 세우면 그 경로로 도장이
 *   찍혀, 지운 뒤의 경로에서는 남의 선택이 된다.
 * - **호출 위치가 중요하다.** 선택을 비우거나 덮어쓰는 페이지의 effect들보다 뒤에서 부른다. 같은
 *   commit에서 그것들이 비운 다음에 세워야 남는다.
 * - map에 그 application이 없으면 아무것도 고르지 않는다(노드를 고르라는 안내가 그대로 뜬다).
 * - 접힌 service group 안의 application이면 group이 아니라 그 자식을 고른다 — 팝업에서 그
 *   application을 고른 것(`ServiceMapFetcher#handleClickSubNode`)과 같은 선택이다.
 * - 한 번 쓰면 비운다. 실시간 map은 2초마다 다시 오는데, 그 사이 다른 노드를 골랐으면 되돌리지 않는다.
 * - 기간 조회 ↔ 실시간 전환에서 고른 **다른 service의 노드**는 경로 대신 아톰으로 온다
 *   (`useCarrySelectedNode`). 같은 규칙으로 고르되 노드 key로 찾는다 — 이름이 같은 application이
 *   여러 service에 있을 수 있다.
 */
export const useSelectPathApplication = ({
  enabled,
  application,
  pathname,
  cleanedPath,
}: UseSelectPathApplicationParams) => {
  const navigate = useNavigate();
  const serverMapData = useAtomValue(serverMapDataAtom);
  const setServerMapCurrentTarget = useSetAtom(serverMapCurrentTargetAtom);
  const setServerMapFocusNodeId = useSetAtom(serverMapFocusNodeIdAtom);
  const [pendingApplication, setPendingApplication] = React.useState<ApplicationType>();
  const [carriedNode, setCarriedNode] = useAtom(serverMapCarriedNodeAtom);
  // carriedNode를 effect에서 바로 쓰지 않고 state로 옮기는 이유: 들어온 직후의 effect는 떠난 화면의
  // map(`serverMapDataAtom`)을 본다. 그 map에서 고르면 새 map을 기다리는 동안 페이지가 선택을 비우고,
  // 다시 고를 값은 이미 쓰고 없다. state로 두면 map 컴포넌트가 아톰을 제 데이터로 바꾼 다음 렌더에서 찾는다.
  const [pendingNodeKey, setPendingNodeKey] = React.useState<string>();

  // 들어올 때 한 번만 받는다. 떠나는 화면이 이동 직전에 맡긴 것을 스스로 비우면 안 된다.
  const receiveCarriedNode = React.useEffectEvent(() => {
    if (!carriedNode) {
      return;
    }
    setCarriedNode(undefined);
    if (enabled && !application && carriedNode.path === cleanedPath.split('?')[0]) {
      setPendingNodeKey(carriedNode.nodeKey);
    }
  });
  React.useEffect(() => {
    receiveCarriedNode();
  }, []);

  // application은 렌더마다 새 객체이므로 effect event로 읽는다. 이름/타입이 바뀔 때만 effect를 깨운다.
  const readApplication = React.useEffectEvent(() => application);
  const hasApplication = !!application;
  const applicationName = application?.applicationName;
  const applicationServiceType = application?.serviceType;

  // cleanedPath는 servicemap에서 serviceName을 담으므로 service가 바뀌면 바뀐다. 빠뜨리면 이전
  // service의 경로로 보낼 수 있다.
  React.useEffect(() => {
    const currentApplication = readApplication();
    if (enabled && currentApplication) {
      setPendingApplication(currentApplication);
      navigate(cleanedPath, { replace: true });
    }
  }, [enabled, applicationName, applicationServiceType, cleanedPath, navigate]);

  React.useEffect(() => {
    const nodeDataArray = serverMapData?.applicationMapData?.nodeDataArray as
      GetServerMap.NodeData[] | undefined;

    if ((!pendingApplication && !pendingNodeKey) || hasApplication || !nodeDataArray?.length) {
      return;
    }

    setPendingApplication(undefined);
    setPendingNodeKey(undefined);
    // 둘 다 있으면 나중에 들어온 경로의 application이 이긴다.
    const node = pendingApplication
      ? findNodeOrSubNodeOfApplication(nodeDataArray, pendingApplication)
      : withServiceGroupChildren(nodeDataArray).find(({ key }) => key === pendingNodeKey);

    if (node) {
      setServerMapCurrentTarget({
        id: node.key,
        applicationName: node.applicationName,
        serviceType: node.serviceType,
        imgPath: getServerImagePath(node),
        type: 'node',
      });
      // 기준 노드가 없는 map은 전체 노드 기준으로 센터링되어, 고른 노드가 화면 밖에 있을 수 있다.
      setServerMapFocusNodeId(node.key);
    }
  }, [
    serverMapData,
    hasApplication,
    applicationName,
    applicationServiceType,
    pathname,
    pendingApplication,
    pendingNodeKey,
    setServerMapCurrentTarget,
    setServerMapFocusNodeId,
  ]);

  // 곧 고를 application. 경로에서 지운 뒤 고르기까지의 틈에 우측 패널이 "노드를 고르라"는 안내로 바뀌었다
  // 돌아오며 깜빡이지 않도록, 페이지가 그동안 패널에 넘긴다. map이 비어 있으면 고를 것이 없다.
  return serverMapData?.applicationMapData?.nodeDataArray?.length === 0
    ? undefined
    : pendingApplication;
};
