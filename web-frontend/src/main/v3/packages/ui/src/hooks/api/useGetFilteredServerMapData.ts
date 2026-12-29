import React from 'react';
import { useEnableStatisticsAgentState } from '../utility/useEnableStatisticsAgentState';
import { useUpdateEffect } from '../utility/useUpdateEffect';
import { END_POINTS, FilteredMapType as FilteredMap } from '@pinpoint-fe/ui/src/constants';
import { convertParamsToQueryString, toBasicISOStringMs } from '@pinpoint-fe/ui/src/utils';
import { useFilteredMapParameters } from '../searchParameters';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { queryFn } from './reactQueryHelper';

const getQueryString = (queryParams: Partial<FilteredMap.Parameters>) => {
  if (
    queryParams.applicationName &&
    queryParams.serviceTypeName &&
    queryParams.from &&
    queryParams.to &&
    queryParams.filter
  ) {
    return '?' + convertParamsToQueryString(queryParams);
  }
  return '';
};

export const useGetFilteredServerMapData = (isPaused: boolean) => {
  const { dateRange, application, search, searchParameters } = useFilteredMapParameters();
  const useStatisticsAgentState = useEnableStatisticsAgentState();
  const from = toBasicISOStringMs(dateRange.from);
  const to = toBasicISOStringMs(dateRange.to);
  const defaultPartialOptions = {
    applicationName: application?.applicationName,
    serviceTypeName: application?.serviceType,
    from,
    to,
    originTo: to,
    calleeRange: 1,
    callerRange: 1,
    limit: 5000,
    xGroupUnit: 987,
    yGroupUnit: 57,
    useStatisticsAgentState,
  };
  const [queryParams, setQueryParams] = React.useState<Partial<FilteredMap.Parameters>>({
    ...defaultPartialOptions,
    filter: searchParameters.filter,
    hint: searchParameters.hint,
  });
  const queryString = getQueryString(queryParams);
  const { data, isLoading, error } = useQuery<FilteredMap.Response>({
    queryKey: [END_POINTS.FILTERED_SERVER_MAP_DATA, queryString],
    queryFn: queryString
      ? queryFn(`${END_POINTS.FILTERED_SERVER_MAP_DATA}${queryString}`)
      : async () => undefined as unknown as FilteredMap.Response,
    placeholderData: keepPreviousData,
    enabled: !!queryString && !isPaused,
  });

  useUpdateEffect(() => {
    setQueryParams({
      ...defaultPartialOptions,
      filter: searchParameters.filter,
      hint: searchParameters.hint,
    });
  }, [search]);

  return { data, error, isLoading, setQueryParams };
};
