import React from 'react';
import { useSuspenseQuery } from '@tanstack/react-query';
import { END_POINTS, ErrorAnalysisGroupedErrorList } from '@pinpoint-fe/ui/src/constants';
import { convertParamsToQueryString, toBasicISOString } from '@pinpoint-fe/ui/src/utils';
import { queryFn } from './reactQueryHelper';

const getQueryString = (queryParams: Partial<ErrorAnalysisGroupedErrorList.Parameters>) => {
  if (queryParams.applicationName && queryParams.from && queryParams.to && queryParams.groupBy) {
    return '?' + convertParamsToQueryString(queryParams);
  }
  return '';
};

export interface UseGetErrorAnalysisGroupedErrorListDataProps {
  applicationName?: string;
  dateRange: { from: Date; to: Date };
  agentId?: string;
  groupBy?: string;
}

export const useGetErrorAnalysisGroupedErrorListData = ({
  applicationName,
  dateRange,
  agentId,
  groupBy,
}: UseGetErrorAnalysisGroupedErrorListDataProps) => {
  const from = toBasicISOString(dateRange.from);
  const to = toBasicISOString(dateRange.to);
  const [queryParams, setQueryParams] = React.useState<
    Partial<ErrorAnalysisGroupedErrorList.Parameters>
  >({
    applicationName,
    from,
    to,
    agentId,
    groupBy,
  });

  const queryString = getQueryString(queryParams);

  React.useEffect(() => {
    setQueryParams((prev) => ({
      ...prev,
      applicationName,
      from,
      to,
      agentId,
      groupBy,
    }));
  }, [applicationName, from, to, agentId, groupBy]);

  const { data, isLoading, isFetching } =
    useSuspenseQuery<ErrorAnalysisGroupedErrorList.Response | null>({
      queryKey: [END_POINTS.ERROR_ANALYSIS_GROUPED_ERROR_LIST, queryString],
      queryFn: queryString
        ? queryFn(`${END_POINTS.ERROR_ANALYSIS_GROUPED_ERROR_LIST}${queryString}`)
        : () => null,
    });

  return { data, isLoading, isValidating: isFetching };
};
