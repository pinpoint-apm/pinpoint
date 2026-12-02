import { useSuspenseQuery } from '@tanstack/react-query';
import {
  END_POINTS,
  InspectorAgentStatusTimelineType as InspectorAgentStatusTimeline,
  MAX_DATE_RANGE,
} from '@pinpoint-fe/ui/src/constants';
import { queryFn } from './reactQueryHelper';
import { convertParamsToQueryString } from '@pinpoint-fe/ui/src/utils';

const getQueryString = (queryParams: Partial<InspectorAgentStatusTimeline.Parameters>) => {
  if (queryParams.agentId && queryParams.from && queryParams.to) {
    return `?${convertParamsToQueryString(queryParams)}`;
  }
  return '';
};

export const useGetInspectorAgentStatusTimeline = ({
  applicationName,
  agentId,
  dateRange,
}: {
  applicationName?: string;
  agentId?: string;
  dateRange: { from: Date; to: Date };
}) => {
  const from = dateRange.from.getTime();
  const to = dateRange.to.getTime();
  const queryParams = {
    applicationName,
    agentId,
    from: calcFrom(from, to),
    to,
    exclude: '10199', // it's derived from the legacy
  };
  const queryString = getQueryString(queryParams);

  const { data } = useSuspenseQuery<InspectorAgentStatusTimeline.Response | null>({
    queryKey: [END_POINTS.INSPECTOR_AGENT_STATUS_TIMELINE, queryString],
    queryFn: queryString
      ? queryFn(`${END_POINTS.INSPECTOR_AGENT_STATUS_TIMELINE}${queryString}`)
      : () => null,
  });

  return {
    data,
    totalRange: [queryParams.from, queryParams.to] as [number, number],
    activeRange: [from, to] as [number, number],
  };
};

const calcFrom = (from: number, to: number) => {
  const rangeDiff = to - from;
  const adjustedRangeDiff = rangeDiff * 3;

  return adjustedRangeDiff < MAX_DATE_RANGE.INSPECTOR
    ? to - adjustedRangeDiff
    : to - MAX_DATE_RANGE.INSPECTOR;
};
