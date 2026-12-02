import React from 'react';
import { GetServerMap, END_POINTS } from '@pinpoint-fe/ui/src/constants';
import { convertParamsToQueryString, toBasicISOString } from '@pinpoint-fe/ui/src/utils';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { queryFn } from './reactQueryHelper';

const getQueryString = (queryParams: Partial<GetServerMap.Parameters>) => {
  if (
    queryParams.useStatisticsAgentState !== null &&
    queryParams.useStatisticsAgentState !== undefined &&
    queryParams.applicationName &&
    queryParams.serviceTypeName &&
    queryParams.from &&
    queryParams.to
  ) {
    return '?' + convertParamsToQueryString(queryParams);
  }
  return '';
};

export interface UseGetServerMapDataV2Props {
  shouldPoll: boolean;
  useStatisticsAgentState?: boolean;
  application?: { applicationName?: string; serviceType?: string } | null;
  dateRange: { from: Date; to: Date };
  queryOption: {
    inbound: number;
    outbound: number;
    wasOnly?: boolean;
    bidirectional?: boolean;
  };
}

export const useGetServerMapDataV2 = ({
  shouldPoll = false,
  useStatisticsAgentState,
  application,
  dateRange,
  queryOption,
}: UseGetServerMapDataV2Props) => {
  const from = toBasicISOString(dateRange.from);
  const to = toBasicISOString(dateRange.to);

  const [queryParams, setQueryParams] = React.useState<Partial<GetServerMap.Parameters>>({
    from,
    to,
    calleeRange: queryOption.inbound,
    callerRange: queryOption.outbound,
    wasOnly: !!queryOption.wasOnly,
    bidirectional: !!queryOption.bidirectional,
    useStatisticsAgentState,
    serviceTypeName: application?.serviceType,
    applicationName: application?.applicationName,
  });
  const queryString = getQueryString(queryParams);

  React.useEffect(() => {
    setQueryParams((prev) => ({
      ...prev,
      applicationName: application?.applicationName,
      serviceTypeName: application?.serviceType,
      calleeRange: queryOption.inbound,
      callerRange: queryOption.outbound,
      wasOnly: !!queryOption.wasOnly,
      bidirectional: !!queryOption.bidirectional,
      useStatisticsAgentState,
      from,
      to,
    }));
  }, [
    application?.applicationName,
    application?.serviceType,
    from,
    to,
    queryOption.inbound,
    queryOption.outbound,
    queryOption.wasOnly,
    queryOption.bidirectional,
    useStatisticsAgentState,
  ]);

  const { data, isLoading, error } = useQuery({
    queryKey: [END_POINTS.SERVER_MAP_DATA_V2, queryString],
    queryFn: !!queryString ? queryFn(`${END_POINTS.SERVER_MAP_DATA_V2}${queryString}`) : () => null,
    gcTime: shouldPoll ? 0 : 30000,
    placeholderData: shouldPoll ? keepPreviousData : undefined,
    enabled: !!queryString,
  });

  return { data, isLoading, error };
};
