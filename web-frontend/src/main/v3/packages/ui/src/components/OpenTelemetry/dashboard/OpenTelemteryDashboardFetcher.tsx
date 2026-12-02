import 'react-grid-layout/css/styles.css';
import 'react-resizable/css/styles.css';
import React from 'react';
import { useBlocker } from 'react-router';
import { useTranslation } from 'react-i18next';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  Button,
  Card,
  CardContent,
  CardFooter,
  CardHeader,
  CardTitle,
} from '../../../components/ui';
import {
  useGetOtlpMetricDefUserDefined,
  useOpenTelemetrySearchParameters,
  usePatchOtlpMetricDefUserDefined,
} from '@pinpoint-fe/ui/src/hooks';
import { BiSolidSave } from 'react-icons/bi';
import { RxPlusCircled } from 'react-icons/rx';
import { useReactToastifyToast } from '../../../components/Toast';
import { LoadingButton } from '../../../components/Button';
import { OtlpMetricDefUserDefined } from '@pinpoint-fe/ui/src/constants';
import { DashBoard } from '../../Dashboard/DashBoard';
import { MetricDefinitionSheet } from '../definition/MetricDefinitionSheet';
import { OpenTelemetryAlertDialog } from './OpenTelemetryAlertDialog';
import isEqual from 'lodash/isEqual';
import sortBy from 'lodash/sortBy';
import { cn } from '../../../lib/utils';
import { OpenTelemetryMetric } from '../charts/OpenTelemetryMetric';
import type { Layout, ResponsiveLayouts } from 'react-grid-layout';

export interface OpenTelemetryDashboardFetcherProps {}

export const OpenTelemetryDashboardFetcher = () => {
  const toast = useReactToastifyToast();
  const { application } = useOpenTelemetrySearchParameters();
  const applicationName = application?.applicationName || '';
  const { t } = useTranslation();
  const { data, refetch } = useGetOtlpMetricDefUserDefined({
    applicationName: application?.applicationName,
  });
  const metrics = React.useMemo(
    () => sortBy(data?.appMetricDefinitionList, ['layout.y', 'layout.x']),
    [data],
  );
  const { mutateAsync: updateMetrics, isPending } = usePatchOtlpMetricDefUserDefined({
    // 모든 호출이 `updateMetricsWithToastMessage`를 지나 자체 실패 토스트를 띄우므로 글로벌 토스트는 끈다.
    meta: { ignoreGlobalError: true },
    onSuccess: (res) => {
      if (res.result === 'SUCCESS') {
        refetch();
        setCurrentDeletingTarget(undefined);
        setCurrentEditingTarget(undefined);
      }
    },
  });
  const [currentDeletingTarget, setCurrentDeletingTarget] =
    React.useState<OtlpMetricDefUserDefined.Metric>();
  const [currentEditingTarget, setCurrentEditingTarget] =
    React.useState<OtlpMetricDefUserDefined.Metric>();

  const [state, setState] = React.useState<{
    layouts: ResponsiveLayouts;
  }>({
    layouts: { sm: [], xxs: [] },
  });
  const prevLayouts = React.useRef<ResponsiveLayouts | undefined>(undefined);
  const [isChanged, setIsChanged] = React.useState(false);

  const updateMetricsWithToastMessage = (
    props: Parameters<typeof updateMetrics>[0],
    {
      successMessage,
      errorMessage,
    }: {
      successMessage: string;
      errorMessage: string;
    },
  ) => {
    // `mutate`의 호출별 콜백은 겹친 호출 중 마지막 것에만 불린다. 글로벌 토스트를 껐으므로
    // 앞선 호출의 실패가 조용히 사라지지 않도록 호출마다 결과를 직접 받는다.
    updateMetrics(props)
      .then(() => {
        toast.success(successMessage);
      })
      .catch(() => {
        toast.error(errorMessage);
      });
  };

  // grid-layout 변경 시 사용
  const onLayoutChange = (_currentLayout: Layout, allLayouts: ResponsiveLayouts) => {
    setState((prev) => ({
      ...prev,
      layouts: allLayouts,
    }));
  };

  const blocker = useBlocker(
    ({ currentLocation, nextLocation }) =>
      isChanged && currentLocation.pathname !== nextLocation.pathname,
  );

  React.useEffect(() => {
    const layoutForCompare = state?.layouts?.sm?.map((l) => {
      return {
        i: l?.i,
        x: l?.x,
        y: l?.y,
        w: l?.w,
        h: l?.h,
      };
    });
    setIsChanged(
      !!prevLayouts?.current?.sm && !isEqual(layoutForCompare, prevLayouts?.current?.sm),
    );
  }, [state]);

  React.useEffect(() => {
    const handleBeforeUnload = (event: Event) => {
      event.preventDefault();
      event.returnValue = false; // Chrome requires returnValue to be set.
    };
    const onPreventLeave = () => {
      window.addEventListener('beforeunload', handleBeforeUnload);
    };
    const offPreventLeave = () => {
      window.removeEventListener('beforeunload', handleBeforeUnload);
    };
    const fn = isChanged ? onPreventLeave : offPreventLeave;
    fn();
    return () => {
      offPreventLeave();
    };
  }, [isChanged]);

  React.useEffect(() => {
    if (metrics && metrics?.length > 0) {
      const newLayouts = {
        sm: metrics?.map((metric) => {
          const metricLayout = metric.layout;
          return {
            i: metric.id || '',
            x: metricLayout.x,
            y: metricLayout.y,
            w: metricLayout.w,
            h: metricLayout.h,
          };
        }),
      };

      prevLayouts.current = newLayouts;

      setState({
        layouts: newLayouts,
      });
    }
  }, [metrics]);

  const handleClickSaveMetric = () => {
    const gridLayouts = state.layouts.sm;
    if (gridLayouts && metrics) {
      const newMetics = metrics.map((metric) => {
        const newLayout = gridLayouts.find((gl) => gl.i === metric.id);

        return {
          ...metric,
          layout: {
            x: newLayout?.x,
            y: newLayout?.y,
            w: newLayout?.w,
            h: newLayout?.h,
          },
        };
      });
      updateMetricsWithToastMessage(
        {
          applicationName,
          appMetricDefinitionList: newMetics as OtlpMetricDefUserDefined.Metric[],
        },
        {
          successMessage: t('OPEN_TELEMETRY.SAVE_DASHBOARD_SUCCESS'),
          errorMessage: t('OPEN_TELEMETRY.SAVE_DASHBOARD_FAIL'),
        },
      );
    }
  };

  return (
    <div className="flex items-center justify-center flex-1">
      {metrics &&
        (metrics.length > 0 ? (
          <div className="w-full h-full">
            <div className="flex justify-between mb-1">
              <div className="flex gap-2 ml-auto">
                <Button
                  variant="default"
                  className="gap-2 px-2 py-1 h-7"
                  onClick={() => {
                    setCurrentEditingTarget({} as OtlpMetricDefUserDefined.Metric);
                  }}
                >
                  <RxPlusCircled />{' '}
                  <span className="text-xs">{t('OPEN_TELEMETRY.CREATE_METRIC_BUTTON')}</span>
                </Button>
                <LoadingButton
                  pending={isPending}
                  variant={'outline'}
                  className={cn('gap-2 px-2 py-1 bg-white h-7', {
                    'animate-blinkWithBgColor': isChanged,
                  })}
                  onClick={handleClickSaveMetric}
                >
                  <div>
                    <BiSolidSave />{' '}
                    <span className="text-xs">{t('OPEN_TELEMETRY.SAVE_DASHBOARD')}</span>
                  </div>
                </LoadingButton>
              </div>
            </div>
            <DashBoard layouts={state.layouts} onLayoutChange={onLayoutChange}>
              {(state.layouts.sm?.length ?? 0) > 0 &&
                metrics.map((metric) => {
                  return (
                    <div key={metric?.id}>
                      <OpenTelemetryMetric
                        metricDefinition={metric}
                        dashboardId={applicationName}
                        onDeleted={(deleteMetric) => {
                          setCurrentDeletingTarget(deleteMetric);
                        }}
                        onEdit={(editMetric) => {
                          setCurrentEditingTarget(editMetric);
                        }}
                      />
                    </div>
                  );
                })}
            </DashBoard>
          </div>
        ) : (
          <Card className="rounded-sm w-96">
            <CardHeader>
              <CardTitle>OpenTelemetry</CardTitle>
              {/* <CardDescription>Card Description</CardDescription> */}
            </CardHeader>
            <CardContent>
              <p className="text-sm">{t('OPEN_TELEMETRY.CREATE_METRIC_DESC')}</p>
            </CardContent>
            <CardFooter>
              <Button
                className="text-xs"
                onClick={() => {
                  setCurrentEditingTarget({} as OtlpMetricDefUserDefined.Metric);
                }}
              >
                {t('OPEN_TELEMETRY.CREATE_METRIC_BUTTON')}
              </Button>
            </CardFooter>
          </Card>
        ))}
      <AlertDialog
        open={!!currentDeletingTarget}
        onOpenChange={(open) => {
          if (!open) {
            setCurrentDeletingTarget(undefined);
          }
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>
              {t('COMMON.DELETE_CONFIRM_QUESTION', {
                target: `${currentDeletingTarget?.title} (${currentDeletingTarget?.id})`,
              })}
            </AlertDialogTitle>
            <AlertDialogDescription>
              {t('COMMON.DELETE_CONFIRM_DESCRIPTION', { target: t('OPEN_TELEMETRY.METRIC') })}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t('COMMON.CANCEL')}</AlertDialogCancel>
            <AlertDialogAction
              // disabled={!permissionContext.delete}
              buttonVariant={{ variant: 'destructive' }}
              onClick={() => {
                if (currentDeletingTarget && metrics) {
                  const targetExceptedMetrics = metrics
                    .filter((m) => m.id !== currentDeletingTarget.id)
                    ?.map((m) => {
                      const layoutByMetric = state?.layouts?.sm?.find(
                        (layout) => layout?.i === m?.id,
                      );

                      return {
                        ...m,
                        layout: layoutByMetric
                          ? {
                              w: layoutByMetric?.w,
                              h: layoutByMetric?.h,
                              x: layoutByMetric?.x,
                              y: layoutByMetric?.y,
                            }
                          : m?.layout,
                      };
                    });
                  updateMetricsWithToastMessage(
                    {
                      applicationName,
                      appMetricDefinitionList: targetExceptedMetrics,
                    },
                    {
                      successMessage: t('COMMON.TARGET_REMOVE_SUCCESS', {
                        target: `${currentDeletingTarget.title}`,
                      }),
                      errorMessage: t('COMMON.REMOVE_FAIL'),
                    },
                  );
                }
              }}
            >
              {t('COMMON.CONTINUE')}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
      <MetricDefinitionSheet
        layouts={state?.layouts}
        metric={currentEditingTarget}
        open={!!currentEditingTarget}
        onOpenChange={(open) => {
          if (!open) {
            setCurrentEditingTarget(undefined);
          }
        }}
        onCancel={() => {
          setCurrentEditingTarget(undefined);
        }}
      />
      <OpenTelemetryAlertDialog
        open={isChanged && blocker?.state === 'blocked'}
        onCancel={() => blocker?.reset?.()}
        onContinue={() => blocker?.proceed?.()}
      />
    </div>
  );
};
