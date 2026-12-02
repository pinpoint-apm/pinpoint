import { useSuspenseQuery } from '@tanstack/react-query';
import {
  END_POINTS,
  ErrorAnalysisChartType as ErrorAnalysisChart,
} from '@pinpoint-fe/ui/src/constants';
import { convertParamsToQueryString, toBasicISOString } from '@pinpoint-fe/ui/src/utils';
import { queryFn } from './reactQueryHelper';

const getQueryString = (queryParams: Partial<ErrorAnalysisChart.Parameters>) => {
  if (queryParams.applicationName && queryParams.from && queryParams.to) {
    return '?' + convertParamsToQueryString(queryParams);
  }
  return '';
};

export interface UseGetErrorAnalysisChartDataProps {
  applicationName?: string;
  dateRange: { from: Date; to: Date };
  agentId?: string;
  groupBy?: string;
}

export const useGetErrorAnalysisChartData = ({
  applicationName,
  dateRange,
  agentId,
  groupBy,
}: UseGetErrorAnalysisChartDataProps) => {
  const from = toBasicISOString(dateRange.from);
  const to = toBasicISOString(dateRange.to);
  const queryParams = {
    applicationName,
    from,
    to,
    agentId,
    groupBy,
  };

  const queryString = getQueryString(queryParams);

  const { data, isLoading, isFetching } = useSuspenseQuery<ErrorAnalysisChart.Response | null>({
    queryKey: [END_POINTS.ERROR_ANALYSIS_CHART, queryString],
    queryFn: queryString ? queryFn(`${END_POINTS.ERROR_ANALYSIS_CHART}${queryString}`) : () => null,
  });

  return { data, isLoading, isValidating: isFetching };
};
