import { useTranslation } from 'react-i18next';
import { colors, OtlpMetricDefUserDefined } from '@pinpoint-fe/ui/src/constants';
import { useOpenTelemetrySearchParameters, usePostOtlpMetricData } from '@pinpoint-fe/ui/src/hooks';
import { toBasicISOString } from '@pinpoint-fe/ui/src/utils';
import React from 'react';
import assign from 'lodash/assign';
import { OpenTelemetryMetricChart } from './OpenTelemetryMetricChart';
import { useInView } from 'react-intersection-observer';
import { Button, Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from '../../ui';
import { ErrorDetailDialog } from '../../Error/ErrorDetailDialog';
import { Widget } from '../../Dashboard/Widget';
import { HiMiniExclamationCircle } from 'react-icons/hi2';
import * as TooltipPrimitive from '@radix-ui/react-tooltip';
import { ChartSkeleton } from '../../Chart';

export interface OpenTelemetryMetricFetcherProps {
  metricDefinition: OtlpMetricDefUserDefined.Metric;
  dashboardId?: string;
  onDeleted?: (metric: OtlpMetricDefUserDefined.Metric) => void;
  onEdit?: (metric: OtlpMetricDefUserDefined.Metric) => void;
}

export const OpenTelemetryMetricFetcher = ({
  metricDefinition,
  dashboardId,
  onDeleted,
  onEdit,
}: OpenTelemetryMetricFetcherProps) => {
  const { t } = useTranslation();
  const { mutate, data, error, isPending } = usePostOtlpMetricData({
    meta: { ignoreGlobalError: true },
  });
  const { dateRange, agentId } = useOpenTelemetrySearchParameters();
  const prevDateRange = React.useRef<{ from: Date; to: Date } | undefined>(undefined);
  const prevAgentId = React.useRef<string | undefined>(undefined);
  const { ref, inView } = useInView({
    initialInView: false,
    threshold: 0.1,
  });

  function getMetricData() {
    const {
      applicationName,
      metricGroupName,
      metricName,
      tagGroupList,
      chartType,
      aggregationFunction,
      fieldNameList,
      primaryForFieldAndTagRelation,
      samplingInterval,
    } = metricDefinition;
    mutate(
      assign(
        {
          applicationName,
          metricGroupName,
          metricName,
          tagGroupList,
          chartType,
          aggregationFunction,
          fieldNameList,
          primaryForFieldAndTagRelation,
          samplingInterval,
          from: toBasicISOString(dateRange?.from),
          to: toBasicISOString(dateRange?.to),
        },
        agentId ? { agentId } : {},
      ),
    );
  }

  // getMetricData는 렌더마다 새로 만들어지므로 effect event로 부른다. 트리거는 아래 deps 그대로다.
  const fetchMetricData = React.useEffectEvent(() => {
    getMetricData();
  });

  React.useEffect(() => {
    if (!inView) {
      return;
    }

    // Even if inView changes, if dateRange and agentId are the same value, no new call is made.
    if (
      prevDateRange?.current?.from === dateRange?.from &&
      prevDateRange?.current?.to === dateRange?.to &&
      prevAgentId?.current === agentId
    ) {
      return;
    }

    prevDateRange.current = dateRange;
    prevAgentId.current = agentId;

    fetchMetricData();
  }, [inView, dateRange, agentId, metricDefinition]);

  const { stack, stackDetails } = metricDefinition;

  function renderWidgetContent() {
    if (error) {
      return (
        <div className="flex flex-col items-center justify-center w-full h-full text-center">
          {error.message}
          <ErrorDetailDialog error={error} />
          <Button className="text-xs" variant="outline" onClick={() => getMetricData()}>
            {t('COMMON.TRY_AGAIN')}
          </Button>
        </div>
      );
    }

    if (isPending) {
      return <ChartSkeleton />;
    }

    return (
      <OpenTelemetryMetricChart
        syncId={dashboardId}
        chartData={{
          title: '',
          timestamp: data?.timestamp || [],
          metricValueGroups: [
            {
              groupName: '',
              chartType: data?.chartType || '',
              unit: data?.unit || '',
              metricValues: (data?.metricValues || [])?.map((mv) => {
                return {
                  fieldName: mv?.legendName,
                  values: mv?.values,
                };
              }),
            },
          ],
        }}
        isAnimationActive={false}
        unit={data?.unit}
        tooltipConfig={{
          showTotal: stack && stackDetails?.showTotal,
        }}
      />
    );
  }

  return (
    <Widget
      title={
        <div className="flex flex-row gap-1">
          {metricDefinition.title}
          {data?.message && (
            <TooltipProvider delayDuration={0}>
              <Tooltip>
                <TooltipTrigger asChild>
                  <div>
                    <HiMiniExclamationCircle color={colors.gray[400]} size={16} />
                  </div>
                </TooltipTrigger>
                <TooltipPrimitive.Portal>
                  <TooltipContent>
                    {data?.message?.split('\n').map((m, i) => (
                      <p key={i}>{m}</p>
                    ))}
                  </TooltipContent>
                </TooltipPrimitive.Portal>
              </Tooltip>
            </TooltipProvider>
          )}
        </div>
      }
      onClickDelete={() => {
        onDeleted?.(metricDefinition);
      }}
      onClickEdit={() => {
        onEdit?.(metricDefinition);
      }}
    >
      <div ref={ref} className="w-full h-full">
        {renderWidgetContent()}
      </div>
    </Widget>
  );
};
