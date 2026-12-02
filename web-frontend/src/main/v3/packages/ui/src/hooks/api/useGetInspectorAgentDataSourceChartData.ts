import { useSuspenseQuery } from '@tanstack/react-query';
import { END_POINTS, InspectorAgentDataSourceChart } from '@pinpoint-fe/ui/src/constants';
import { convertParamsToQueryString, toBasicISOString } from '@pinpoint-fe/ui/src/utils';
import { queryFn } from './reactQueryHelper';

const getQueryString = (queryParams: Partial<InspectorAgentDataSourceChart.Parameters>) => {
  if (queryParams.agentId && queryParams.from && queryParams.to && queryParams.metricDefinitionId) {
    return '?' + convertParamsToQueryString(queryParams);
  }
  return '';
};

type DataSourceMetricDefinitionId = 'dataSource';

export interface UseGetInspectorAgentDataSourceChartDataProps {
  application?: { applicationName?: string; serviceType?: string } | null;
  dateRange: { from: Date; to: Date };
  agentId?: string;
  version?: string;
  metricDefinitionId: DataSourceMetricDefinitionId;
}

export const useGetInspectorAgentDataSourceChartData = ({
  application,
  dateRange,
  agentId,
  version,
  metricDefinitionId,
}: UseGetInspectorAgentDataSourceChartDataProps) => {
  const applicationName = application?.applicationName;
  const serviceTypeName = application?.serviceType;
  const from = toBasicISOString(dateRange.from);
  const to = toBasicISOString(dateRange.to);
  const queryParams = {
    applicationName,
    serviceTypeName,
    agentId,
    from,
    to,
    metricDefinitionId,
    version,
  };

  const queryString = getQueryString(queryParams);

  return useSuspenseQuery<InspectorAgentDataSourceChart.Response | null>({
    queryKey: [END_POINTS.INSPECTOR_AGENT_DATA_SOURCE_CHART, queryString],
    queryFn: queryString
      ? queryFn(`${END_POINTS.INSPECTOR_AGENT_DATA_SOURCE_CHART}${queryString}`)
      : () => null,
  });
};
