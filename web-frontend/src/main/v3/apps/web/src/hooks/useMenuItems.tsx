import { useAtomValue } from 'jotai';
import { APP_PATH, MenuItemType as MenuItem } from '@pinpoint-fe/ui/src/constants';
import { configurationAtom, searchParametersAtom } from '@pinpoint-fe/ui/src/atoms';
import {
  useEnableServiceMap,
  useIsDefaultService,
  useRequestService,
  useSearchParameters,
  useSelectedNodeApplication,
} from '@pinpoint-fe/ui/src/hooks';
import {
  PiBugBeetle,
  PiChartBar,
  PiChartLine,
  PiHardDrives,
  PiTreeStructure,
} from 'react-icons/pi';
import { SiOpentelemetry } from 'react-icons/si';
import {
  getServerMapPath,
  getServiceMapPath,
  getInspectorPath,
  getUrlStatPath,
  getSystemMetricPath,
  getErrorAnalysisPath,
  getOpenTelemetryPath,
} from '@pinpoint-fe/ui/src/utils';

export const useMenuItems = () => {
  const configuration = useAtomValue(configurationAtom);
  const { application, searchParameters } = useAtomValue(searchParametersAtom);
  // servicemap과 application 단위 화면들의 링크는 어떤 service를 볼지 경로에 담아야 한다. 지금 보고
  // 있는 화면의 service를 그대로 이어받는다. (serviceName이 실린 경로면 그 값, 아니면 전역 선택값.
  // enableServiceMap이 꺼져 있으면 undefined라 세그먼트가 붙지 않는다.)
  const serviceName = useRequestService();
  const enableServiceMap = useEnableServiceMap();
  const isDefaultService = useIsDefaultService();

  // map에서 고른 노드. application 단위 화면(inspector 등)으로 넘어갈 때 그 노드를 이어받는다
  // (이슈 #11390). 위 `application`은 경로에 실렸던 마지막 application이라, 기준 application이 없는
  // 비DEFAULT servicemap에서는 고른 노드와 무관하고 DEFAULT에서도 고른 노드가 아니라 map의 기준이다.
  // 지금 경로에서 고른, 보고 있는 service의 서버 노드만 이어받는다(`useSelectedNodeApplication`).
  // 다른 화면으로 옮기면 null이라 위 값으로 돌아간다(#10587).
  // 기간은 우측 서버 목록 → inspector 링크(`ServerListFetcher`)처럼 지금 화면의 것을 싣는다.
  const selectedNodeApplication = useSelectedNodeApplication();
  const { searchParameters: currentSearchParameters } = useSearchParameters();
  const applicationPageLink = selectedNodeApplication
    ? { application: selectedNodeApplication, searchParameters: currentSearchParameters }
    : { application, searchParameters };

  const menuItems: MenuItem[] = [
    {
      icon: <PiTreeStructure />,
      name: 'Servermap',
      path: APP_PATH.SERVER_MAP,
      href: getServerMapPath(application, searchParameters),
      // servicemap이 servermap 자리를 대체하는 로드맵이라, 켜져 있으면 servermap은 감춘다.
      // 둘을 함께 노출하면 같은 자리에 이름만 다른 map 메뉴가 두 개 보인다.
      hide: enableServiceMap,
    },
    {
      icon: <PiTreeStructure />,
      name: 'Servicemap',
      path: APP_PATH.SERVICE_MAP,
      // DEFAULT가 아닌 service도 application을 싣는다. 기준 application으로 쓰이지는 않지만(화면이
      // 경로에서 지운다) 지우기 전에 읽어 그 노드를 골라 둔다(`ServerMapPage`, 이슈 #11280). inspector
      // 같은 application 단위 화면에서 넘어올 때 보던 application이 선택된 채로 열린다(이슈 #11390).
      // servicemap에서 노드를 골라 둔 채 누르면 그 노드가 다시 선택된다. DEFAULT는 실린 application이
      // map의 기준이 되므로 고른 노드로 바꾸지 않는다(누르면 map의 기준이 바뀐다).
      href: getServiceMapPath(
        serviceName,
        isDefaultService ? application : (selectedNodeApplication ?? application),
        searchParameters,
      ),
      // service 기능(experimental.enableServiceMap)이 켜져 있을 때만 노출한다.
      hide: !enableServiceMap,
    },
    {
      icon: <PiChartLine />,
      name: 'Inspector',
      path: APP_PATH.INSPECTOR,
      href: getInspectorPath(
        applicationPageLink.application,
        applicationPageLink.searchParameters,
        serviceName,
      ),
      hide: !configuration?.showInspector,
    },
    {
      icon: <PiChartBar />,
      name: 'URL Statistic',
      path: APP_PATH.URL_STATISTIC,
      href: getUrlStatPath(
        applicationPageLink.application,
        applicationPageLink.searchParameters,
        serviceName,
      ),
      hide: !configuration?.showUrlStat,
    },
    {
      icon: <PiBugBeetle />,
      name: 'Error Analysis',
      path: APP_PATH.ERROR_ANALYSIS,
      href: getErrorAnalysisPath(
        applicationPageLink.application,
        applicationPageLink.searchParameters,
        serviceName,
      ),
      hide: !configuration?.showExceptionTrace,
    },
    {
      icon: <SiOpentelemetry />,
      name: 'OpenTelemetry Metric',
      path: APP_PATH.OPEN_TELEMETRY_METRIC,
      href: getOpenTelemetryPath(
        applicationPageLink.application,
        applicationPageLink.searchParameters,
        serviceName,
      ),
      hide: !configuration?.showOtlpMetric,
    },
    {
      icon: <PiHardDrives />,
      name: 'Infrastructure',
      path: APP_PATH.SYSTEM_METRIC,
      // hostGroup은 이 화면 밖에서 이어받을 값이 없어 싣지 않는다. service는 다른 메뉴처럼 싣는다.
      href: getSystemMetricPath(undefined, undefined, serviceName),
      hide: !configuration?.showSystemMetric,
    },
  ];

  return { menuItems };
};
