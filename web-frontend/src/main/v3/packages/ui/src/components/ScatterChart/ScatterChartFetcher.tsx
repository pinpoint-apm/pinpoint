import React from 'react';
import { SCATTER_DATA_TOTAL_KEY, BASE_PATH } from '@pinpoint-fe/ui/src/constants';
import { CurrentTarget } from '@pinpoint-fe/ui/src/atoms';
import {
  convertParamsToQueryString,
  getScatterFullScreenPath,
  getTransactionListPath,
  getTransactionListQueryString,
} from '@pinpoint-fe/ui/src/utils';
import {
  useGetScatterData,
  useServerMapSearchParameters,
  useRequestService,
} from '@pinpoint-fe/ui/src/hooks';
import { scatterDataAtom } from '@pinpoint-fe/ui/src/atoms';
import { useAtom } from 'jotai';
import { ScatterChartCore, ScatterChartCoreProps, ScatterChartHandle } from './core';
import { useStoragedAxisY } from './core/useStoragedAxisY';

export interface ScatterChartFetcherProps {
  node: CurrentTarget;
  agentId?: string;
  toolbarOption?: ScatterChartCoreProps['toolbarOption'];
  /**
   * 조회 대상이 소속된 service. 화면의 service와 다를 때만 넘긴다(map에서 다른 service의 노드를
   * 고른 경우). 넘기지 않으면 화면의 service로 조회한다.
   */
  serviceName?: string;
}

export const ScatterChartFetcher = ({
  node,
  agentId = SCATTER_DATA_TOTAL_KEY,
  toolbarOption,
  serviceName,
}: ScatterChartFetcherProps) => {
  const scatterRef = React.useRef<ScatterChartHandle>(null);
  const { dateRange, searchParameters } = useServerMapSearchParameters();
  // 넘어온 값이 없으면 화면의 service로 조회한다(map 밖에서 쓰이는 경우).
  const screenServiceName = useRequestService();
  const requestServiceName = serviceName ?? screenServiceName;
  const from = dateRange.from.getTime();
  const to = dateRange.to.getTime();
  const currentNode = `${node.applicationName}^${node.serviceType}`;
  const [x, setX] = React.useState<[number, number]>([from, to]);
  const [y, setY] = useStoragedAxisY();
  const isScatterMounted = scatterRef.current?.isMounted();
  const { data, isLoading, setQueryParams } = useGetScatterData(
    node,
    dateRange,
    requestServiceName,
  );
  const [scatterData, setScatterData] = useAtom(scatterDataAtom);

  React.useEffect(() => {
    if (isScatterMounted) {
      scatterRef.current?.clear();
      setScatterData(undefined);
      setX([from, to]);
    }
  }, [currentNode, isScatterMounted, from, to, setScatterData]);

  React.useEffect(() => {
    const sc = scatterRef.current;
    if (sc?.getChartSize()) {
      const { width, height } = sc.getChartSize();
      setQueryParams((prev) => ({
        ...prev,
        from,
        to,
        xGroupUnit: Math.round((x[1] - x[0]) / width),
        yGroupUnit: Math.round((y[1] - y[0]) / height) || 1,
        timestamp: new Date().getTime(),
      }));
    }
  }, [isScatterMounted, from, to, x, y, setQueryParams]);

  // scatterData/agentId 는 응답이 왔을 때의 값만 읽는다(바뀌어도 다시 그리지 않는다).
  // setScatterData 가 이전 scatterData 객체의 curr 를 새 값으로 바꿔 두므로 여기서 새 curr 가 읽힌다.
  const renderCurrentScatter = React.useEffectEvent(() => {
    scatterRef?.current?.render(scatterData.curr[agentId] || []);
  });

  React.useEffect(() => {
    if (!isLoading && data) {
      setScatterData(data);
      renderCurrentScatter();
    }
  }, [data, isLoading, setScatterData]);

  const handleApplyAxisSetting = ({ yMin, yMax }: { yMin: number; yMax: number }) => {
    setY([yMin, yMax]);
  };

  return (
    <ScatterChartCore
      x={x}
      y={y}
      ref={scatterRef}
      resizable={true}
      className="relative"
      toolbarOption={{
        captureImage: {
          fileName: `Pinpoint_Scatter_Chart__${currentNode || ''}`,
        },
        axisSetting: {
          onApply: handleApplyAxisSetting,
        },
        expand: {
          onClick: () => {
            window.open(
              `${BASE_PATH}${getScatterFullScreenPath(
                node,
                undefined,
                requestServiceName,
              )}?${convertParamsToQueryString({
                from: searchParameters.from,
                to: searchParameters.to,
              })}`,
              '_blank',
            );
          },
        },
        ...toolbarOption,
      }}
      onDragEnd={(data, checkedLegends) => {
        window.open(
          `${BASE_PATH}${getTransactionListPath(
            node,
            searchParameters,
            requestServiceName,
          )}&${getTransactionListQueryString({
            ...data,
            checkedLegends,
            agentId: agentId === SCATTER_DATA_TOTAL_KEY ? '' : agentId,
          })}`,
        );
      }}
    />
  );
};
