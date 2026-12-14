import React from 'react';
import { useAtomValue, useSetAtom } from 'jotai';
import { useTranslation } from 'react-i18next';
import {
  ChartsBoard,
  ChartsBoardHeader,
  ServerMap,
  ApdexScore,
  Separator,
  InstanceCount,
  MergedServerSearchListProps,
  MergedServerSearchList,
  ScatterChart,
  useLayoutWithHorizontalResizable,
  AgentActiveThreadFetcher,
  ResizableHandle,
  ResizablePanel,
  ResizablePanelGroup,
  ErrorBoundary,
  Heatmap,
  ChartTypeButtons,
} from '..';
import {
  useServerMapSearchParameters,
  useServerMapCurrentTarget,
  useServerMapCurrentTargetData,
  useServerMapTargetServiceName,
  useTabFocus,
} from '@pinpoint-fe/ui/src/hooks';
import {
  CurrentTarget,
  serverMapCurrentTargetAtom,
  serverMapDataAtom,
  serverMapChartTypeAtom,
} from '@pinpoint-fe/ui/src/atoms';
import { APP_SETTING_KEYS, ApplicationType, GetServerMap } from '@pinpoint-fe/ui/src/constants';
import { getServerImagePath, isNodeHidden } from '@pinpoint-fe/ui/src/utils';
import { useMapNodeFilterState } from '@pinpoint-fe/ui/src/hooks/serverMap/useMapNodeFilter';
import { cn } from '@pinpoint-fe/ui/src/lib';

export interface RealtimeProps {
  /**
   * map 영역에 그릴 컴포넌트(기본값 ServerMap).
   * servicemap 실시간 보기는 ServiceMap을 넘긴다. 화면은 그대로 두고 map을 그리는 API만 갈린다.
   */
  MapView?: typeof ServerMap;
  /**
   * map이 기준 application을 필요로 하는지 여부(기본값 true).
   *
   * false면 경로에 application이 없어도 map을 그린다. servicemap에서 DEFAULT가 아닌 service를
   * 볼 때가 여기에 해당하고, 그때는 map에서 노드를 클릭해야 우측 패널의 조회 대상이 정해진다.
   */
  requiresApplication?: boolean;
}

export const Realtime = ({ MapView = ServerMap, requiresApplication = true }: RealtimeProps) => {
  const chartType = useAtomValue(serverMapChartTypeAtom);
  const isFocus = useTabFocus();
  const containerRef = React.useRef<HTMLDivElement>(null);
  const { application } = useServerMapSearchParameters();
  // 이전 경로에서 고른 것은 읽지 않는다. 아톰을 그대로 읽으면 application을 바꾼 직후 한 렌더
  // 동안 "새 application + 이전 경로의 노드"로 조회가 나간다. (이슈 #10587)
  const setServerMapCurrentTarget = useSetAtom(serverMapCurrentTargetAtom);
  const serverMapCurrentTarget = useServerMapCurrentTarget();
  const currentTargetData = useServerMapCurrentTargetData() as GetServerMap.NodeData;
  const serverMapData = useAtomValue(serverMapDataAtom);
  // 노드 필터. map과 같은 scope로 읽는다(→ `useMapNodeFilter`).
  const nodeFilter = useMapNodeFilterState();
  const { t } = useTranslation();
  // 기준 application이 필요 없는 map은 고를 대상이 없으므로 곧바로 그린다.
  const showMap = !requiresApplication || !!application;
  /**
   * 권한 없는 노드를 고른 상태. map API는 403을 내지 않고 그런 노드를 `isAuthorized: false`로
   * 내려주므로(`MapController`) map은 그대로 그려진다. 하지만 우측/하단 패널이 부르는 것들
   * (`/getScatterData`, `/heatmap/applicationData`, `/agent/activeThreadLightDump`)은 모두
   * application 단위 권한 검사가 있어 403이 된다. **실시간 화면은 5초 tick마다 다시 물으므로**
   * 조회를 아예 시작하지 않아야 한다 — 정지 화면(`ServerMapChartBoard`)과 같은 처리다.
   */
  const isUnauthorizedTarget = currentTargetData?.isAuthorized === false;

  // application은 렌더마다 새 객체이므로 effect event로 읽는다. 이름/타입이 바뀔 때만 effect를 깨운다.
  const syncCurrentTargetWithApplication = React.useEffectEvent(() => {
    // 기준 application이 없는 map의 경로에 실린 application은 페이지가 곧 지우고, 그 노드를 map에서
    // 찾아 다시 고른다(`RealtimePage`). 여기서 조회 대상으로 세우면 지우기 전 한 박자 동안 조회가 나간다.
    if (requiresApplication && application) {
      setServerMapCurrentTarget({
        ...application,
        imgPath: getServerImagePath(application),
        type: 'node',
      });
    } else {
      setServerMapCurrentTarget(undefined);
    }
  });
  const applicationName = application?.applicationName;
  const applicationServiceType = application?.serviceType;
  React.useEffect(() => {
    syncCurrentTargetWithApplication();
  }, [requiresApplication, applicationName, applicationServiceType]);

  const shouldHideScatter = React.useCallback(() => {
    if (serverMapData && !currentTargetData) {
      return true;
    }
    return (
      serverMapData &&
      !(
        currentTargetData &&
        (currentTargetData as GetServerMap.NodeData)?.nodeCategory ===
          GetServerMap.NodeCategory.SERVER
      )
    );
  }, [serverMapData, currentTargetData]);

  const handleClickMergedItem: MergedServerSearchListProps['onClickItem'] = (nodeData) => {
    const { key, applicationName, serviceType } = nodeData;
    setServerMapCurrentTarget({
      id: key,
      applicationName,
      serviceType,
      imgPath: getServerImagePath(nodeData),
      type: 'node',
      nodes: serverMapCurrentTarget?.nodes,
      edges: serverMapCurrentTarget?.edges,
    });
  };

  const getClickedMergedNodeList = ({ nodes, edges }: CurrentTarget) => {
    const nodeIds = nodes
      ? nodes.map((node) => node.id)
      : edges
        ? edges.map((edge) => edge.target)
        : [];

    // 노드 필터로 숨긴 노드는 목록에서 뺀다(`ServerMapChartBoard`와 같다).
    return serverMapData?.applicationMapData.nodeDataArray
      ?.filter(
        ({ key }: GetServerMap.NodeData) => nodeIds.includes(key) && !isNodeHidden(nodeFilter, key),
      )
      .sort((node1, node2) => node2.totalCount - node1.totalCount);
  };

  const { currentPanelWidth, resizeHandleWidth } = useLayoutWithHorizontalResizable();
  // servicemap 실시간 보기에서는 다른 service의 노드도 고를 수 있다. 우측 패널의 조회는
  // 화면의 service가 아니라 고른 노드의 service로 나가야 한다. 차트들에 prop으로 내려준다.
  const targetServiceName = useServerMapTargetServiceName();

  return (
    <div ref={containerRef} className="relative flex flex-1 h-full overflow-x-hidden">
      <div
        className="relative h-full"
        style={{ width: `calc(100% - ${currentPanelWidth + resizeHandleWidth}px)` }}
      >
        {showMap && (
          <ResizablePanelGroup
            direction="vertical"
            autoSaveId={APP_SETTING_KEYS.REALTIME_ACTIVE_REQUEST_RESIZABLE}
          >
            <ResizablePanel id="map" minSize={10} maxSize={90}>
              {isFocus && <MapView shouldPoll={true} />}
            </ResizablePanel>
            <ResizableHandle withHandle />
            <ResizablePanel id="chart" minSize={10} maxSize={90} className="overflow-auto!">
              {isFocus &&
                (isUnauthorizedTarget ? (
                  <div className="flex items-center justify-center w-full h-full font-semibold text-status-fail">
                    {t('COMMON.DO_NOT_HAVE_PERMISSION')}
                  </div>
                ) : (
                  <ErrorBoundary>
                    <AgentActiveThreadFetcher serviceName={targetServiceName} />
                  </ErrorBoundary>
                ))}
            </ResizablePanel>
          </ResizablePanelGroup>
        )}
      </div>
      <div
        className="min-w-[500px]"
        style={{
          width: currentPanelWidth + resizeHandleWidth,
          borderLeftWidth: resizeHandleWidth,
        }}
      >
        <ChartsBoard
          disabledBreak={true}
          timestamp={
            serverMapData?.applicationMapData
              ?.timestamp as GetServerMap.ApplicationMapData['timestamp']
          }
          nodeData={isUnauthorizedTarget ? undefined : currentTargetData}
          emptyMessage={t('COMMON.NO_DATA')}
          header={
            <ChartsBoardHeader
              // 기준 application이 없는 map에서는 노드를 고르기 전까지 보여줄 대상이 없다.
              // 빈 객체를 넘기면 이름 없는 아이콘만 덩그러니 남는다.
              currentTarget={
                serverMapCurrentTarget ||
                (application
                  ? {
                      ...application,
                      type: 'node',
                    }
                  : null)
              }
            />
          }
        >
          {!serverMapCurrentTarget ? (
            // 고른 대상이 없으면 헤더도 차트도 그릴 것이 없어 패널이 통째로 비어 보인다.
            // 무엇을 해야 하는지 알려준다. (기준 application이 없는 map에서만 생기는 상태)
            <div className="flex justify-center items-center w-full h-full text-muted-foreground">
              {t('SERVER_MAP.SELECT_NODE_FOR_CHART')}
            </div>
          ) : serverMapCurrentTarget?.nodes || serverMapCurrentTarget?.edges ? (
            <MergedServerSearchList
              list={getClickedMergedNodeList(serverMapCurrentTarget)}
              onClickItem={handleClickMergedItem}
            />
          ) : isUnauthorizedTarget ? (
            <div className="flex justify-center pt-24 font-semibold text-status-fail">
              {t('COMMON.DO_NOT_HAVE_PERMISSION')}
            </div>
          ) : (
            <>
              {(currentTargetData as GetServerMap.NodeData)?.instanceCount ? (
                <div className="flex items-center h-12 py-2.5 px-4">
                  <ChartTypeButtons />
                  <InstanceCount className="ml-auto" nodeData={currentTargetData} />
                </div>
              ) : null}
              {!shouldHideScatter() && isFocus && (
                <>
                  <div
                    className={cn('w-full p-5', {
                      'aspect-[1.618] mb-12 ': chartType === 'scatter',
                      'aspect-[1.4]': chartType === 'heatmap',
                    })}
                  >
                    <div className="h-7">
                      <ApdexScore
                        shouldPoll={true}
                        nodeData={currentTargetData || application}
                        serviceName={targetServiceName}
                      ></ApdexScore>
                    </div>
                    {chartType === 'scatter' ? (
                      <ScatterChart
                        node={serverMapCurrentTarget || (application as ApplicationType)}
                        realtime={true}
                        serviceName={targetServiceName}
                      />
                    ) : (
                      // <div className="w-full pl-3 pt-5 pr-10 pb-8 aspect-[1.3]">
                      <Heatmap
                        nodeData={currentTargetData || (application as ApplicationType)}
                        realtime={true}
                        serviceName={targetServiceName}
                      />
                      // </div>
                    )}
                  </div>
                  <Separator />
                </>
              )}
            </>
          )}
        </ChartsBoard>
      </div>
    </div>
  );
};
