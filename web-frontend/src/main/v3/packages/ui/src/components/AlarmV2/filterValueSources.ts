import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import { UrlStatSummary } from '@pinpoint-fe/ui/src/constants/types';
import { AgentList } from '@pinpoint-fe/ui/src/constants/types/AgentList';
import { queryFn } from '@pinpoint-fe/ui/src/hooks/api/reactQueryHelper';
import { convertParamsToQueryString, toBasicISOString } from '@pinpoint-fe/ui/src/utils';

const URI_CANDIDATE_COUNT = 50;

export interface FilterValueContext {
  applicationName: string;
  applicationType?: string;
  from: Date;
  to: Date;
}

export interface FilterValueSource {
  /** The operators that take a whole value. Other operators keep a text field. */
  ops: readonly string[];
  fetchValues: (context: FilterValueContext) => Promise<string[]>;
}

const filterValueSources = new Map<string, FilterValueSource>();
const sourceKey = (dataSource: string, filterKey: string) => `${dataSource}:${filterKey}`;

/** Offers a list of values for one filter key of one data source. */
export const registerFilterValueSource = (
  dataSource: string,
  filterKey: string,
  source: FilterValueSource,
) => {
  filterValueSources.set(sourceKey(dataSource, filterKey), source);
};

export const getFilterValueSource = (dataSource: string, filterKey: string) =>
  filterValueSources.get(sourceKey(dataSource, filterKey));

registerFilterValueSource('URI_STAT', 'uri', {
  ops: ['EQ', 'NEQ'],
  fetchValues: async ({ applicationName, from, to }) => {
    const query = convertParamsToQueryString({
      applicationName,
      from: toBasicISOString(from),
      to: toBasicISOString(to),
      orderby: 'totalCount',
      isDesc: true,
      count: URI_CANDIDATE_COUNT,
    });
    const data: UrlStatSummary.Response = await queryFn(
      `${END_POINTS.URL_STATISTIC_SUMMARY}?${query}`,
    )();
    // The summary groups by URI and histogram version, so one URI can come back twice.
    return [...new Set(data.map((summary) => summary.uri))];
  },
});

registerFilterValueSource('URI_STAT', 'agentId', {
  ops: ['EQ', 'NEQ'],
  fetchValues: async ({ applicationName, applicationType, from, to }) => {
    if (!applicationType) {
      return [];
    }
    const query = convertParamsToQueryString({
      applicationName,
      serviceTypeName: applicationType,
      from: toBasicISOString(from),
      to: toBasicISOString(to),
    });
    const data: AgentList.Response = await queryFn(`${END_POINTS.AGENT_LIST}?${query}`)();
    return data.map((agent) => agent.agentId).sort((a, b) => a.localeCompare(b));
  },
});
