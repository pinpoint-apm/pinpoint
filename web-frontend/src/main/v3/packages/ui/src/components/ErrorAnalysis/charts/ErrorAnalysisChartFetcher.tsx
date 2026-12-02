import {
  useErrorAnalysisSearchParameters,
  useGetErrorAnalysisChartData,
} from '@pinpoint-fe/ui/src/hooks';
import { ErrorAnalysisChartCore, ErrorAnalysisChartCoreProps } from './ErrorAnalysisChartCore';

export interface ErrorAnalysisChartFetcherProps extends Omit<ErrorAnalysisChartCoreProps, 'data'> {}

export const ErrorAnalysisChartFetcher = (props: ErrorAnalysisChartFetcherProps) => {
  const { application, dateRange, agentId, groupBy } = useErrorAnalysisSearchParameters();
  const { data } = useGetErrorAnalysisChartData({
    applicationName: application?.applicationName,
    dateRange,
    agentId,
    groupBy,
  });

  return <ErrorAnalysisChartCore data={data} {...props} />;
};
