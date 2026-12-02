import React from 'react';
import { ErrorBoundary, ServerMapCore, ServerMapSkeleton } from '../../../components';
import { getBaseNodeId } from '@pinpoint-fe/ui/src/utils';
import {
  useExperimentals,
  useGetTransactionTraceServerMap,
  useTransactionSearchParameters,
} from '@pinpoint-fe/ui/src/hooks';

export interface TraceServerMapProps extends TraceServerMapFetcherProps {}

export const TraceServerMap = (props: TraceServerMapProps) => {
  return (
    <ErrorBoundary>
      <React.Suspense fallback={<ServerMapSkeleton className="w-full h-full" />}>
        <TraceServerMapFetcher {...props} />
      </React.Suspense>
    </ErrorBoundary>
  );
};

export interface TraceServerMapFetcherProps {}

export const TraceServerMapFetcher = (_props: TraceServerMapFetcherProps) => {
  const { application, transactionInfo } = useTransactionSearchParameters();
  const { statisticsAgentState } = useExperimentals();
  const { data } = useGetTransactionTraceServerMap({
    agentId: transactionInfo?.agentId,
    spanId: transactionInfo?.spanId,
    traceId: transactionInfo?.traceId,
    focusTimestamp: transactionInfo?.focusTimestamp,
    useStatisticsAgentState: statisticsAgentState.value,
    linkTraceId: transactionInfo?.linkTraceId,
    linkSpanId: transactionInfo?.linkSpanId,
  });

  return (
    <ServerMapCore
      // eslint-disable-next-line @typescript-eslint/ban-ts-comment
      // @ts-ignore
      data={data}
      baseNodeId={getBaseNodeId({
        application: application,
        // eslint-disable-next-line @typescript-eslint/ban-ts-comment
        // @ts-ignore
        applicationMapData: data.applicationMapData,
      })}
      disableMenu
    />
  );
};
