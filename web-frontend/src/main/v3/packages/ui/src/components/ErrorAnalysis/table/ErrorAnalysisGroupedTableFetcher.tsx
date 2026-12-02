import { useNavigate } from 'react-router';
import {
  useErrorAnalysisSearchParameters,
  useGetErrorAnalysisGroupedErrorListData,
  useRequestService,
} from '@pinpoint-fe/ui/src/hooks';
import { cn } from '../../../lib';
import { VirtualizedDataTable } from '../../DataTable';
import { errorGroupedTableColumns } from './errorAnalysisGroupedTableColumn';
import {
  getErrorAnalysisPath,
  convertParamsToQueryString,
  getFormattedDateRange,
} from '@pinpoint-fe/ui/src/utils';

export interface ErrorAnalysisGroupedTableFetcherProps {
  className?: string;
}
export const ErrorAnalysisGroupedTableFetcher = ({
  className,
}: ErrorAnalysisGroupedTableFetcherProps) => {
  const navigate = useNavigate();
  const { parsedGroupBy, groupBy, agentId, application, dateRange } =
    useErrorAnalysisSearchParameters();
  const { data } = useGetErrorAnalysisGroupedErrorListData({
    applicationName: application?.applicationName,
    dateRange,
    agentId,
    groupBy,
  });
  const serviceName = useRequestService();

  const columns = errorGroupedTableColumns({
    groupBy: parsedGroupBy,
    onClickGroupBy: (group) => {
      navigate(
        `${getErrorAnalysisPath(application!, undefined, serviceName)}?${convertParamsToQueryString(
          {
            ...getFormattedDateRange(dateRange),
            ...{ agentId, groupBy: parsedGroupBy?.filter((g) => g !== group).join(',') },
          },
        )}`,
      );
    },
  });

  return (
    <div
      className={cn('max-h-[max(calc(100%-23rem),20rem)] rounded-md border bg-white', className)}
    >
      <VirtualizedDataTable
        tableClassName="[&>tbody]:text-xs"
        columns={columns}
        data={data || []}
      />
    </div>
  );
};
