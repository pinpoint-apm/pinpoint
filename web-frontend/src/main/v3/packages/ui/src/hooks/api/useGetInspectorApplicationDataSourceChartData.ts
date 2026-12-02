import { useSuspenseQuery } from '@tanstack/react-query';
import { END_POINTS, InspectorApplicationDataSourceChart } from '@pinpoint-fe/ui/src/constants';
import { queryFn } from './reactQueryHelper';
import { convertParamsToQueryString, toBasicISOString } from '@pinpoint-fe/ui/src/utils';

const getQueryString = (queryParams: Partial<InspectorApplicationDataSourceChart.Parameters>) => {
  if (
    queryParams.applicationName &&
    queryParams.from &&
    queryParams.to &&
    queryParams.metricDefinitionId
  ) {
    return `?${convertParamsToQueryString(queryParams)}`;
  }
  return '';
};

type DataSourceMetricDefinitionId = 'dataSource';

export interface UseGetInspectorApplicationDataSourceChartDataProps {
  application?: { applicationName?: string; serviceType?: string } | null;
  dateRange: { from: Date; to: Date };
  version?: string;
  metricDefinitionId: DataSourceMetricDefinitionId;
}

export const useGetInspectorApplicationDataSourceChartData = ({
  application,
  dateRange,
  version,
  metricDefinitionId,
}: UseGetInspectorApplicationDataSourceChartDataProps) => {
  const from = toBasicISOString(dateRange.from);
  const to = toBasicISOString(dateRange.to);
  const applicationName = application?.applicationName;
  const serviceTypeName = application?.serviceType;
  const queryParams = {
    applicationName,
    serviceTypeName,
    from,
    to,
    metricDefinitionId,
    version,
  };

  const queryString = getQueryString(queryParams);

  return useSuspenseQuery<InspectorApplicationDataSourceChart.Response | null>({
    queryKey: [END_POINTS.INSPECTOR_APPLICATION_DATA_SOURCE_CHART, queryString],
    queryFn: queryString
      ? queryFn(`${END_POINTS.INSPECTOR_APPLICATION_DATA_SOURCE_CHART}${queryString}`)
      : () => null,
  });
};
