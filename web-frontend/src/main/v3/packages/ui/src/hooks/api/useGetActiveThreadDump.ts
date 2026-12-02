import { useSuspenseQuery } from '@tanstack/react-query';
import { END_POINTS, ActiveThreadDump } from '@pinpoint-fe/ui/src/constants';
import { convertParamsToQueryString } from '@pinpoint-fe/ui/src/utils';
import { queryFn } from './reactQueryHelper';

const getQueryString = (queryParams: Partial<ActiveThreadDump.Parameters>) => {
  if (
    queryParams?.agentId &&
    queryParams?.applicationName &&
    queryParams?.threadName &&
    queryParams?.localTraceId
  ) {
    return '?' + convertParamsToQueryString(queryParams);
  }

  return '';
};

export const useGetActiveThreadDump = ({
  applicationName,
  agentId,
  threadName,
  localTraceId,
}: Partial<ActiveThreadDump.Parameters>) => {
  const queryString = getQueryString({
    applicationName,
    agentId,
    threadName,
    localTraceId,
  });

  const { data, isLoading } = useSuspenseQuery<ActiveThreadDump.Response | null>({
    queryKey: [END_POINTS.ACTIVE_THREAD_DUMP, queryString],
    queryFn: !!queryString ? queryFn(`${END_POINTS.ACTIVE_THREAD_DUMP}${queryString}`) : () => null,
  });

  return { data, isLoading };
};
