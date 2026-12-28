import React from 'react';
import { useSetAtom } from 'jotai';
import { MergedEdge, MergedNode } from '@pinpoint-fe/server-map';
import {
  serverMapDataAtom,
  currentServerAtom,
  serverMapCurrentTargetAtom,
} from '@pinpoint-fe/ui/src/atoms';
import {
  useExperimentals,
  useGetServerMapDataV2,
  useServerMapSearchParameters,
} from '@pinpoint-fe/ui/src/hooks';
import {
  useClearHiddenTarget,
  useMapNodeFilter,
  useSyncMergedTarget,
} from '@pinpoint-fe/ui/src/hooks/serverMap';
import { useTranslation } from 'react-i18next';
import { getBaseNodeId, getServerImagePath, parseBaseNodeId } from '@pinpoint-fe/ui/src/utils';
import { ServerMapCore, ServerMapCoreProps } from './ServerMapCore';

export interface ServerMapFetcherProps extends Pick<
  ServerMapCoreProps,
  'onClickMenuItem' | 'onApplyChangedOption' | 'queryOption'
> {
  shouldPoll?: boolean;
}

export const ServerMapFetcher = ({ shouldPoll, ...props }: ServerMapFetcherProps) => {
  const setDataAtom = useSetAtom(serverMapDataAtom);
  const setCurrentServer = useSetAtom(currentServerAtom);
  const setServerMapCurrentTarget = useSetAtom(serverMapCurrentTargetAtom);
  const { application, dateRange, queryOption } = useServerMapSearchParameters();
  const experimentalOption = useExperimentals();
  const useStatisticsAgentState = experimentalOption.statisticsAgentState.value || true;

  const { data, isLoading, error } = useGetServerMapDataV2({
    shouldPoll: !!shouldPoll,
    useStatisticsAgentState,
    application,
    dateRange,
    queryOption,
  });
  const { t } = useTranslation();
  const baseNodeId = getBaseNodeId({
    application,
    applicationMapData: data?.applicationMapData,
  });
  // 노드 필터(servicemap과 같다). 기준 application을 바꾸면 다른 map이라 숨긴 상태도 초기화된다.
  const [nodeFilter, setNodeFilter] = useMapNodeFilter();
  useClearHiddenTarget(nodeFilter, baseNodeId);
  const syncMergedTarget = useSyncMergedTarget();

  React.useEffect(() => {
    setDataAtom(data);
  }, [data, setDataAtom]);

  const handleClickNode: ServerMapCoreProps['onClickNode'] = ({ data, eventType }) => {
    const { label, type, imgPath, id, nodes } = data as MergedNode;
    if (eventType === 'left' || eventType === 'programmatic') {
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

  const handleClickEdge: ServerMapCoreProps['onClickEdge'] = ({ data, eventType }) => {
    const { id, source, target, edges } = data as MergedEdge;
    if (eventType === 'left') {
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

  const handleMergeStateChange = () => {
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
      data={data || {}}
      isLoading={isLoading}
      error={error}
      forceLayoutUpdate={!shouldPoll}
      onClickNode={handleClickNode}
      onClickEdge={handleClickEdge}
      onMergeStateChange={handleMergeStateChange}
      onMergedChange={shouldPoll ? syncMergedTarget : undefined}
      baseNodeId={baseNodeId}
      inputPlaceHolder={t('COMMON.SEARCH_INPUT')}
      nodeFilter={nodeFilter}
      onChangeNodeFilter={setNodeFilter}
      {...props}
    />
  );
};
