import { Webhook, END_POINTS } from '@pinpoint-fe/ui/src/constants';
import { convertParamsToQueryString } from '@pinpoint-fe/ui/src/utils';
import { useQuery, useSuspenseQuery } from '@tanstack/react-query';
import { queryFn } from './reactQueryHelper';

const getQueryString = (queryParams: Partial<Webhook.Parameters>) => {
  if (queryParams.ruleId || queryParams.applicationName) {
    return '?' + convertParamsToQueryString(queryParams);
  }

  return '';
};

interface UseGetWebhookProps extends Webhook.Parameters {
  disableFetch?: boolean;
  suspense?: boolean;
}

export const useGetWebhook = ({ disableFetch, suspense, ...params }: UseGetWebhookProps) => {
  const queryString = getQueryString(params);
  const enabled = !!queryString && !disableFetch;
  const query = suspense ? useSuspenseQuery : useQuery;

  // `enabled` keeps a disabled observer from caching null under a key that others share;
  // the empty fetcher keeps its refetch() from sending a request without parameters.
  const { data, isLoading, refetch } = query<Webhook.Response | null>({
    queryKey: [END_POINTS.WEBHOOK, queryString],
    queryFn: enabled ? queryFn(`${END_POINTS.WEBHOOK}${queryString}`) : () => null,
    ...(suspense ? {} : { enabled }),
    staleTime: 30000,
  });

  return { data, isLoading, refetch };
};
