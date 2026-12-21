import React from 'react';
import { useAtom, useAtomValue, useSetAtom } from 'jotai';
import { useLocation } from 'react-router';
import {
  currentServerAtom,
  CurrentTarget,
  mapNodeFilterAtom,
  serverMapCurrentTargetAtom,
} from '@pinpoint-fe/ui/src/atoms';
import { APP_PATH } from '@pinpoint-fe/ui/src/constants';
import { getApplicationTypeAndName } from '@pinpoint-fe/ui/src/utils';
import { useRequestService } from '../utility/useRequestService';
import { useIsDefaultService } from '../utility/useIsDefaultService';
import {
  EMPTY_NODE_FILTER_STATE,
  getMergedLeafKeys,
  isNodeHidden,
  NodeFilterState,
} from '@pinpoint-fe/ui/src/utils/helper/mapNodeFilter';

/**
 * 노드 필터 상태가 속한 map(scope). 지금 경로에서 정한다 — map과 그 옆의 화면(`ServerMapPage`,
 * 우측 패널, 실시간)이 따로 넘기지 않아도 같은 값을 얻는다.
 *
 * - map 종류: servermap과 servicemap은 같은 application이어도 다른 map이다(그리는 API가 다르다).
 *   종류를 빼면 servicemap에서 숨긴 노드가 servermap에서도 숨겨진다. 실시간 보기는 같은 종류다.
 * - service
 * - 기준 application: 그것을 기준으로 그리는 map이면 넣는다 — application을 바꾸면 다른 map이다.
 *   servermap은 언제나, servicemap은 DEFAULT service일 때만 기준 application이 있다.
 */
const useNodeFilterScope = () => {
  const { pathname } = useLocation();
  const serviceName = useRequestService();
  const isDefaultService = useIsDefaultService();
  const isServiceMap =
    pathname === APP_PATH.SERVICE_MAP || pathname.startsWith(`${APP_PATH.SERVICE_MAP}/`);
  const hasBaseApplication = !isServiceMap || isDefaultService;
  const application = hasBaseApplication ? getApplicationTypeAndName(pathname) : null;
  const mapKind = isServiceMap ? 'serviceMap' : 'serverMap';

  return application?.applicationName
    ? `${mapKind}^${serviceName}^${application.applicationName}^${application.serviceType}`
    : `${mapKind}^${serviceName}`;
};

/**
 * 지금 보고 있는 map의 노드 필터 상태(읽기 전용). 바꾸지 않고 숨김 여부만 보는 곳이 쓴다
 * (`ServerMapPage`가 기준 노드를 다시 고를 때, 우측 패널의 목록).
 */
export const useMapNodeFilterState = () => {
  const scope = useNodeFilterScope();
  const stored = useAtomValue(mapNodeFilterAtom);
  return stored && stored.scope === scope ? stored.state : EMPTY_NODE_FILTER_STATE;
};

/**
 * 지금 보고 있는 map의 노드 필터 상태와 그것을 바꾸는 함수. map을 그리는 쪽(`ServerMapFetcher`,
 * `ServiceMapFetcher`)이 쓴다.
 *
 * 상태는 그것을 정한 map(scope, → `useNodeFilterScope`)과 함께 저장한다.
 *
 * - 읽을 때: 저장된 scope가 지금과 다르면 빈 상태로 읽는다. 아래 effect는 한 박자 늦어, 그 사이 이전
 *   map에서 숨긴 key가 새 map에 적용될 수 있다.
 * - scope가 바뀌면 저장된 상태를 지운다. 읽을 때만 걸러 두면 A → B → A로 돌아왔을 때 A에서 숨긴
 *   상태가 되살아난다.
 *
 * 시간 범위를 바꿔 map이 다시 마운트되어도 scope가 같으므로 상태는 유지된다.
 */
export const useMapNodeFilter = () => {
  const scope = useNodeFilterScope();
  const [stored, setStored] = useAtom(mapNodeFilterAtom);
  const state = stored && stored.scope === scope ? stored.state : EMPTY_NODE_FILTER_STATE;

  React.useEffect(() => {
    if (stored && stored.scope !== scope) {
      setStored(undefined);
    }
  }, [scope, stored, setStored]);

  const setState = React.useCallback(
    (next: NodeFilterState) => setStored({ scope, state: next }),
    [scope, setStored],
  );

  return [state, setState] as const;
};

/** 고른 대상이 숨긴 노드인지. `baseNodeId`는 id가 없는 선택(기준 노드)의 key다. */
const isTargetHidden = (state: NodeFilterState, target: CurrentTarget, baseNodeId?: string) => {
  const { type, id, source, target: edgeTarget, nodes, edges } = target;
  // 묶음 노드와 묶음 링크는 끝에 자기 key가 없으므로(그래프가 만든 id) 안의 노드가 모두 숨겨졌을 때다.
  const mergedKeys =
    type === 'node' ? getMergedLeafKeys(nodes) : (edges ?? []).map((edge) => edge.target);
  if (mergedKeys.length > 0 && mergedKeys.every((key) => isNodeHidden(state, key))) {
    return true;
  }
  const keys = type === 'edge' ? [source, edgeTarget] : [id ?? baseNodeId];
  return keys.some((key) => !!key && isNodeHidden(state, key));
};

/**
 * 고른 노드(링크면 양 끝 중 하나)를 숨기면 선택을 푼다. 숨긴 노드의 수치를 우측 패널에 남겨 두지 않는다.
 * id가 없는 선택은 기준 노드다(`ServerMapPage`가 기준 노드로 세운 선택).
 */
export const useClearHiddenTarget = (state: NodeFilterState, baseNodeId?: string) => {
  const serverMapCurrentTarget = useAtomValue(serverMapCurrentTargetAtom);
  const setServerMapCurrentTarget = useSetAtom(serverMapCurrentTargetAtom);
  const setCurrentServer = useSetAtom(currentServerAtom);

  React.useEffect(() => {
    if (serverMapCurrentTarget && isTargetHidden(state, serverMapCurrentTarget, baseNodeId)) {
      setServerMapCurrentTarget(undefined);
      setCurrentServer(undefined);
    }
  }, [state, serverMapCurrentTarget, baseNodeId, setServerMapCurrentTarget, setCurrentServer]);
};
