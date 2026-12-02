import { useSuspenseQuery } from '@tanstack/react-query';
import { END_POINTS, UrlStatSummary } from '@pinpoint-fe/ui/src/constants';
import { convertParamsToQueryString, toBasicISOString } from '@pinpoint-fe/ui/src/utils';
import { queryFn } from './reactQueryHelper';

const getQueryString = (queryParams: Partial<UrlStatSummary.Parameters>) => {
  if (queryParams.applicationName && queryParams.from && queryParams.to) {
    return '?' + convertParamsToQueryString(queryParams);
  }
  return '';
};

export interface UseGetUrlStatSummaryDataProps {
  applicationName?: string;
  dateRange: { from: Date; to: Date };
  agentId?: string;
  orderBy?: string;
  isDesc?: boolean;
  count?: number;
  type?: UrlStatSummary.Parameters['type'];
}

export const useGetUrlStatSummaryData = ({
  applicationName,
  dateRange,
  agentId,
  orderBy,
  isDesc,
  count,
  type,
}: UseGetUrlStatSummaryDataProps) => {
  const from = toBasicISOString(dateRange.from);
  const to = toBasicISOString(dateRange.to);
  const queryParams = {
    applicationName,
    from,
    to,
    agentId,
    isDesc: isDesc ?? true,
    count: count || 50,
    type,
    orderby: orderBy || 'totalCount', // * url 통계 쪽 api에선 파라미터를 orderby로 쓰고있음
  };
  const queryString = getQueryString(queryParams);

  const { data, isLoading, isFetching } = useSuspenseQuery<UrlStatSummary.Response | null>({
    queryKey: [END_POINTS.URL_STATISTIC_SUMMARY, queryString],
    queryFn: queryString
      ? queryFn(`${END_POINTS.URL_STATISTIC_SUMMARY}${queryString}`)
      : () => null,
  });

  return { data, isLoading, isValidating: isFetching };
};
