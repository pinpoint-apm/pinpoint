import { useSuspenseQuery } from '@tanstack/react-query';
import { END_POINTS, ErrorAnalysisErrorList } from '@pinpoint-fe/ui/src/constants';
import { convertParamsToQueryString, toBasicISOString } from '@pinpoint-fe/ui/src/utils';
import { queryFn } from './reactQueryHelper';

const getQueryString = (queryParams: Partial<ErrorAnalysisErrorList.Parameters>) => {
  if (queryParams.applicationName && queryParams.from && queryParams.to) {
    return '?' + convertParamsToQueryString(queryParams);
  }
  return '';
};

export interface UseGetErrorAnalysisErrorListDataProps {
  applicationName?: string;
  dateRange: { from: Date; to: Date };
  agentId?: string;
  orderBy?: string;
  isDesc?: boolean;
  count?: number;
}

export const useGetErrorAnalysisErrorListData = ({
  applicationName,
  dateRange,
  agentId,
  orderBy,
  isDesc,
  count,
}: UseGetErrorAnalysisErrorListDataProps) => {
  const from = toBasicISOString(dateRange.from);
  const to = toBasicISOString(dateRange.to);
  const queryParams = {
    applicationName,
    from,
    to,
    agentId,
    isDesc: isDesc ?? true,
    count: count || 50,
    orderBy: orderBy || 'timestamp',
  };
  const queryString = getQueryString(queryParams);

  const { data, isLoading, isFetching } = useSuspenseQuery<ErrorAnalysisErrorList.Response | null>({
    queryKey: [END_POINTS.ERROR_ANALYSIS_ERROR_LIST, queryString],
    queryFn: queryString
      ? queryFn(`${END_POINTS.ERROR_ANALYSIS_ERROR_LIST}${queryString}`)
      : () => null,
  });

  return { data, isLoading, isValidating: isFetching };
};
