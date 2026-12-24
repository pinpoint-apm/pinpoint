import React from 'react';
import { useLocation } from 'react-router';
import { getApplicationTypeAndName } from '@pinpoint-fe/ui/src/utils';
import { getDateRange, getSearchParameters } from './utils';

export const useInspectorSearchParameters = () => {
  const { search, pathname } = useLocation();
  // 경로에서 매 렌더 새로 만들지 않고 경로가 바뀔 때만 만든다(콜백 deps가 매번 바뀌지 않도록).
  const application = React.useMemo(() => getApplicationTypeAndName(pathname), [pathname]);
  const searchParameters = getSearchParameters(search);
  const dateRange = getDateRange(search, false);
  const agentId = searchParameters?.agentId;
  const version = searchParameters?.version;

  return { application, dateRange, agentId, version, searchParameters };
};
