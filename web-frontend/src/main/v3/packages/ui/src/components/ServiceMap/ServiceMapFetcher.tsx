import React from 'react';
import { useAtom, useAtomValue, useSetAtom } from 'jotai';
import { MergedEdge, MergedNode } from '@pinpoint-fe/server-map';
import {
  serverMapDataAtom,
  currentServerAtom,
  serverMapCarriedNodeAtom,
  serverMapCurrentTargetAtom,
  serverMapFocusNodeIdAtom,
} from '@pinpoint-fe/ui/src/atoms';
import { EXPERIMENTAL_CONFIG_KEYS, GetServerMap } from '@pinpoint-fe/ui/src/constants';
import {
  useExperimentals,
  useGetServiceMap,
  useIsDefaultService,
  useServerMapSearchParameters,
} from '@pinpoint-fe/ui/src/hooks';
import {
  useClearHiddenTarget,
  useMapNodeFilter,
  useServerMapCurrentTarget,
  useSyncMergedTarget,
} from '@pinpoint-fe/ui/src/hooks/serverMap';
import { useTranslation } from 'react-i18next';
import {
  findNodeOrSubNodeOfApplication,
  findServiceGroupLink,
  findServiceGroupNode,
  flattenServiceMapResponse,
  getBaseNodeId,
  getServerImagePath,
  isNodeHidden,
  parseBaseNodeId,
  toBasicISOString,
  withServiceGroupChildren,
} from '@pinpoint-fe/ui/src/utils';
import { ServerMapCore, ServerMapCoreProps } from '../ServerMap/ServerMapCore';

export interface ServiceMapFetcherProps extends Pick<
  ServerMapCoreProps,
  'onClickMenuItem' | 'onApplyChangedOption' | 'queryOption'
> {
  shouldPoll?: boolean;
}

export const ServiceMapFetcher = ({ shouldPoll, ...props }: ServiceMapFetcherProps) => {
  const setDataAtom = useSetAtom(serverMapDataAtom);
  const setCurrentServer = useSetAtom(currentServerAtom);
  const setServerMapCurrentTarget = useSetAtom(serverMapCurrentTargetAtom);
  const serverMapCurrentTarget = useAtomValue(serverMapCurrentTargetAtom);
  const [focusNodeId, setFocusNodeId] = useAtom(serverMapFocusNodeIdAtom);
  const { application, dateRange, queryOption } = useServerMapSearchParameters();
  const isDefaultService = useIsDefaultService();
  const experimentalOption = useExperimentals();
  const useStatisticsAgentState =
    experimentalOption[EXPERIMENTAL_CONFIG_KEYS.USE_STATISTICS_AGENT_STATE].value || true;

  const {
    data: rawData,
    isLoading,
    error,
  } = useGetServiceMap(
    {
      // DEFAULT가 아닌 service는 application 파라미터를 아예 싣지 않는다. 백엔드가 그 service의
      // 전체 application을 source로 쓰므로 값이 무시되는데, 실어 보내면 쿼리 키만 갈라져
      // 같은 map을 여러 벌 캐싱하게 된다.
      applicationName: isDefaultService ? (application?.applicationName ?? '') : undefined,
      serviceTypeName: isDefaultService ? application?.serviceType : undefined,
      from: toBasicISOString(dateRange.from),
      to: toBasicISOString(dateRange.to),
      // 조회 조건(inbound/outbound/APP ONLY/양방향)은 기준 application에서 몇 단계까지 뻗어
      // 나갈지를 정하는 값이다. 기준 application이 없는 DEFAULT 외 service에서는 정할 대상이
      // 없어 화면에도 조회 조건 박스를 띄우지 않으므로(→ `ServerMapPage`), 요청에도 싣지 않는다.
      // 싣지 않으면 백엔드가 지금까지와 같은 고정값으로 map을 그린다.
      calleeRange: isDefaultService ? queryOption.inbound : undefined,
      callerRange: isDefaultService ? queryOption.outbound : undefined,
      wasOnly: isDefaultService ? queryOption.wasOnly : undefined,
      bidirectional: isDefaultService ? queryOption.bidirectional : undefined,
      useStatisticsAgentState,
    },
    { requiresApplication: isDefaultService, shouldPoll: !!shouldPoll },
  );

  const data = React.useMemo(() => flattenServiceMapResponse(rawData), [rawData]);
  // service 전체를 모아 그린 map에는 기준이 되는 application이 없다. 빈 문자열을 넘기면 서버맵이
  // 특정 노드를 중심에 두지 않고 전체 노드를 기준으로 센터링한다.
  const baseNodeId = getBaseNodeId({
    application: isDefaultService ? application : null,
    applicationMapData: data?.applicationMapData,
  });
  const { t } = useTranslation();
  // 노드 필터. DEFAULT service는 고른 application을 기준으로 그리므로 application을 바꾸면 다른 map이고,
  // 숨긴 상태도 그때 초기화된다(→ `useMapNodeFilter`).
  const [nodeFilter, setNodeFilter] = useMapNodeFilter();
  useClearHiddenTarget(nodeFilter, baseNodeId);
  const syncMergedTarget = useSyncMergedTarget();

  // 들어올 때 실려 온 노드(경로의 application, 또는 실시간 전환에서 맡긴 노드). 페이지는 경로를 정리한
  // 다음에야 그것을 고르므로(`useSelectPathApplication`), map이 캐시에 있으면 전체 기준으로 먼저 그려졌다가
  // 그 노드로 옮겨 가며 화면이 흔들린다. 고르기 전에도 map에는 선택으로 알려 처음부터 그 자리에 그린다.
  const carriedNode = useAtomValue(serverMapCarriedNodeAtom);
  const [arrival, setArrival] = React.useState(() =>
    isDefaultService ? undefined : { application, nodeKey: carriedNode?.nodeKey },
  );
  const targetOnPath = useServerMapCurrentTarget();
  React.useEffect(() => {
    // 실제 선택이 섰으면 할 일이 끝났다. 남겨 두면 선택을 풀었을 때 이 노드가 다시 강조된다.
    if (targetOnPath) {
      setArrival(undefined);
    }
  }, [targetOnPath]);
  const arrivalNodeId = React.useMemo(() => {
    const nodes = data?.applicationMapData?.nodeDataArray as GetServerMap.NodeData[] | undefined;
    if (!arrival || !nodes) {
      return undefined;
    }
    const node = arrival.application
      ? findNodeOrSubNodeOfApplication(nodes, arrival.application)
      : withServiceGroupChildren(nodes).find(({ key }) => key === arrival.nodeKey);
    return node && !isNodeHidden(nodeFilter, node.key) ? node.key : undefined;
  }, [arrival, data, nodeFilter]);

  React.useEffect(() => {
    setDataAtom(data);
  }, [data, setDataAtom]);

  const handleClickNode: ServerMapCoreProps['onClickNode'] = ({ data: clickedData, eventType }) => {
    const { label, type, imgPath, id, nodes } = clickedData as MergedNode;
    if (eventType === 'left' || eventType === 'programmatic') {
      // service group(접힌 service) 노드는 그 자체로 조회 대상이 될 수 없다. 좌클릭은 자식
      // application 목록 팝업을 열 뿐이고, 목록에서 b-1 같은 application을 골라야 비로소
      // 선택이다(→ handleClickSubNode). group을 선택으로 만들면 우측 패널이 열리면서
      // 고르지도 않은 service가 선택된 것처럼 보인다(패널에 그릴 것은 없어 비어 있다).
      if (findServiceGroupNode(data?.applicationMapData?.nodeDataArray, id)) {
        return;
      }

      setServerMapCurrentTarget({
        id,
        applicationName: label,
        serviceType: type,
        imgPath: imgPath!,
        nodes,
        type: 'node',
      });
      setCurrentServer(undefined);
    }
  };

  const handleClickEdge: ServerMapCoreProps['onClickEdge'] = ({ data: clickedData, eventType }) => {
    const { id, source, target, edges } = clickedData as MergedEdge;
    if (eventType === 'left') {
      // 한쪽 끝이 service group인 링크도 마찬가지다. 팝업에서 자식 링크를 골라야 선택이다.
      // (→ handleClickSubLink)
      if (findServiceGroupLink(data?.applicationMapData?.linkDataArray, id)) {
        return;
      }

      setServerMapCurrentTarget({
        id,
        source,
        target,
        edges,
        type: 'edge',
      });
      setCurrentServer(undefined);
    }
  };

  // service group 팝업에서 자식 노드를 클릭하면 사이드의 ChartsBoard만 해당 노드로 갱신한다.
  const handleClickSubNode: ServerMapCoreProps['onClickSubNode'] = (subNode) => {
    setServerMapCurrentTarget({
      id: subNode.key,
      applicationName: subNode.applicationName,
      serviceType: subNode.serviceType,
      imgPath: getServerImagePath(subNode),
      type: 'node',
    });
    setCurrentServer(undefined);
  };

  // service group 링크 팝업에서 자식 링크를 클릭하면 사이드의 ChartsBoard만 해당 링크로 갱신한다.
  const handleClickSubLink: ServerMapCoreProps['onClickSubLink'] = (subLink) => {
    setServerMapCurrentTarget({
      id: subLink.key,
      source: subLink.from,
      target: subLink.to,
      type: 'edge',
    });
    setCurrentServer(undefined);
  };

  const handleMergeStateChange = () => {
    // service 전체를 모아 그린 map에는 기준 application이 없으므로,
    // 병합 상태가 바뀌어도 특정 노드를 선택된 상태로 만들지 않는다.
    if (!isDefaultService) {
      return;
    }

    if (data) {
      const { applicationName, serviceType } = parseBaseNodeId(baseNodeId);

      setServerMapCurrentTarget({
        applicationName,
        serviceType,
        imgPath: getServerImagePath({ applicationName, serviceType }),
        type: 'node',
      });
    }
  };

  return (
    <ServerMapCore
      data={data}
      isLoading={isLoading}
      error={error}
      // 실시간에서는 2초마다 데이터가 갱신된다. 매번 레이아웃을 다시 잡으면 노드가 계속 튄다.
      forceLayoutUpdate={!shouldPoll}
      onClickNode={handleClickNode}
      onClickEdge={handleClickEdge}
      onClickSubNode={handleClickSubNode}
      onClickSubLink={handleClickSubLink}
      selectedSubNodeId={serverMapCurrentTarget?.id}
      selectedSubLinkId={serverMapCurrentTarget?.id}
      // 팝업에서 고른 자식처럼 그래프를 클릭하지 않은 선택도 map이 기억해야, 묶고 펼칠 때
      // 그 요소(또는 그것을 대신 그리는 묶음 요소)를 하이라이트할 수 있다.
      selectedId={serverMapCurrentTarget?.id ?? arrivalNodeId}
      onMergeStateChange={handleMergeStateChange}
      onMergedChange={shouldPoll ? syncMergedTarget : undefined}
      // 기준 노드가 없는 map에서 페이지가 대신 고른 노드(링크로 들어온 application)를 보여준다.
      focusNodeId={focusNodeId}
      onFocusNode={() => setFocusNodeId(undefined)}
      baseNodeId={baseNodeId}
      inputPlaceHolder={t('COMMON.SEARCH_INPUT')}
      nodeFilter={nodeFilter}
      onChangeNodeFilter={setNodeFilter}
      {...props}
    />
  );
};
