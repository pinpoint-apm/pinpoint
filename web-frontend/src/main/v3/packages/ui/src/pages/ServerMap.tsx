import React from 'react';
import { useAtomValue, useSetAtom } from 'jotai';
import { useNavigate } from 'react-router';
import { useTranslation } from 'react-i18next';
import {
  getServerMapPath,
  convertParamsToQueryString,
  getServerImagePath,
  findNodeOfApplication,
  findNodeOrSubNodeOfApplication,
  getFormattedDateRange,
  getRealtimePath,
  isNodeHidden,
  withServiceGroupChildren,
} from '@pinpoint-fe/ui/src/utils';
import { useConfiguration, useServerMapSearchParameters } from '@pinpoint-fe/ui/src/hooks';
import {
  useServerMapCurrentTarget,
  useMapNodeFilterState,
} from '@pinpoint-fe/ui/src/hooks/serverMap';
import {
  serverMapDataAtom,
  serverMapCurrentTargetAtom,
  serverMapFocusNodeIdAtom,
  currentServerAtom,
  CurrentTarget,
} from '@pinpoint-fe/ui/src/atoms';
import {
  ApplicationType,
  FilteredMapType as FilteredMap,
  GetServerMap,
} from '@pinpoint-fe/ui/src/constants';
import { IoMdClose } from 'react-icons/io';
import {
  DatetimePicker,
  DatetimePickerChangeHandler,
  FilterWizard,
  MainHeader,
  ServerMap,
  LayoutWithHorizontalResizable,
  ApplicationCombinedList,
  HelpPopover,
  ApplicationCombinedListProps,
} from '@pinpoint-fe/ui';
import { PiTreeStructureDuotone } from 'react-icons/pi';
import {
  useFilterWizardOnClickApply,
  useServerMapOnClickMenuItem,
} from '@pinpoint-fe/ui/src/hooks/serverMap';
import { ServerMapChartsBoard } from '@pinpoint-fe/ui/src/components/ServerMap/ServerMapChartBoard';

export interface ServermapPageProps {
  authorizationGuideUrl?: string;
  ApplicationList?: (props: ApplicationCombinedListProps) => React.ReactElement;
  MapView?: typeof ServerMap;
  title?: 'Servermap' | 'Servicemap';
  /**
   * 헤더 물음표 버튼에 띄울 안내문의 i18n 키(기본값 servermap 안내문).
   *
   * servicemap은 노드 종류(application/service group)와 화살표의 동작이 servermap과 달라
   * 안내문을 따로 둔다. 문구만 갈아 끼우면 되므로 화면을 복제하지 않는다.
   */
  helpKey?: string;
  /** 페이지 내부 이동(애플리케이션 선택, 기간 변경 등)에 사용할 경로 생성 함수 */
  getPagePath?: typeof getServerMapPath;
  /** 실시간 보기로 이동할 때 사용할 경로 생성 함수 */
  getRealtimePagePath?: typeof getRealtimePath;
  /**
   * map이 기준 application을 필요로 하는지 여부(기본값 true).
   *
   * false면 application을 고르지 않아도 map을 그리므로 선택 박스 대신 service 이름을 보여준다.
   * servicemap에서 DEFAULT가 아닌 service를 볼 때가 여기에 해당한다.
   * (그 service에 소속된 application을 모두 모아 그리므로 고를 대상이 없다.)
   */
  requiresApplication?: boolean;
  /** 헤더에 표시할 service 이름. application 선택 박스를 대신한다. */
  serviceName?: string;
  /**
   * 기준 application이 실시간 보기를 지원하지 않으면 그 이유를 돌려준다(실시간 버튼 툴팁).
   * undefined를 돌려주면 실시간 버튼을 그대로 쓸 수 있다.
   */
  getRealtimeDisabledReason?: (application?: ApplicationType | null) => string | undefined;
}

const SERVERMAP_CONTAINER_ID = 'server-map-main-container';

export const ServerMapPage = ({
  authorizationGuideUrl,
  ApplicationList = ApplicationCombinedList,
  MapView = ServerMap,
  title = 'Servermap',
  helpKey = 'HELP_VIEWER.SERVER_MAP',
  getPagePath = getServerMapPath,
  getRealtimePagePath = getRealtimePath,
  requiresApplication = true,
  serviceName,
  getRealtimeDisabledReason,
}: ServermapPageProps) => {
  const configuration = useConfiguration();
  const periodMax = configuration?.[`periodMax.serverMap`];
  const periodInterval = configuration?.[`periodInterval.serverMap`];
  const containerRef = React.useRef<HTMLDivElement>(null);
  const navigate = useNavigate();
  const { dateRange, application, search, searchParameters, queryOption, pathname } =
    useServerMapSearchParameters();
  const setServerMapCurrentTarget = useSetAtom(serverMapCurrentTargetAtom);
  const setServerMapFocusNodeId = useSetAtom(serverMapFocusNodeIdAtom);
  const setCurrentServer = useSetAtom(currentServerAtom);
  // 이전 경로에서 고른 선택은 이 map에서 살려 두지 않는다. 아톰을 그대로 읽으면 (merged 노드처럼
  // `nodes`를 들고 있는 선택은) 아래 effect가 그것을 그대로 유지하며 지금 경로로 도장을 다시
  // 찍어, 이 map에 없는 노드가 선택된 상태가 된다. 그러면 조회 대상이 없는데도 우측 패널이
  // 그려져 `applicationName` 없는 요청이 나간다(`/heatmap/applicationData` 400). (이슈 #10587)
  const serverMapCurrentTarget = useServerMapCurrentTarget();
  const serverMapData = useAtomValue(serverMapDataAtom);
  // 노드 필터. map(`ServerMapFetcher`, `ServiceMapFetcher`)과 같은 scope로 읽는다(→ `useMapNodeFilter`).
  const nodeFilter = useMapNodeFilterState();
  const [showFilter, setShowFilter] = React.useState(false);
  const [filter, setFilter] = React.useState<FilteredMap.FilterState>();
  const { t } = useTranslation();
  // 기준 application이 필요 없는 map은 고를 대상이 없으므로 곧바로 그린다.
  const showMap = !requiresApplication || !!application;
  // 기준 application이 필요 없는 map의 경로에 실려 들어온 application. 경로에서는 지우되,
  // map이 도착하면 그 노드를 한 번 선택한다. 한 번 쓰면 비운다.
  const pendingTargetApplicationRef = React.useRef<ApplicationType | null>(null);

  // 기준 application이 필요 없는 map에서는 경로의 application 세그먼트가 아무 의미를 갖지 않는다.
  // 다른 화면에서 고른 application이 링크를 타고 실려 들어올 수 있는데, 그대로 두면 노드를
  // 클릭했을 때 통계 조회의 기준 application이 그 값으로 잡혀 클릭한 노드와 다른 데이터를
  // 보여준다. 그래서 경로에서 지운다. (기간은 유지해야 하므로 query string은 그대로 넘긴다.)
  //
  // 다만 그 application은 "이 노드를 보러 왔다"는 뜻이기도 하다(알람의 View Details 링크 등).
  // 지우기 전에 기억해 두었다가, map이 도착하면 그 노드를 **클릭한 것과 같은 선택**으로 한 번
  // 세운다(아래 effect). 통계 조회의 기준은 경로가 아니라 고른 노드에서 나오므로 위 문제가 없다.
  React.useEffect(() => {
    if (!requiresApplication && application) {
      pendingTargetApplicationRef.current = application;
      navigate(`${getPagePath(null)}${search}`, { replace: true });
    }
    // getPagePath는 servicemap에서 serviceName을 캡처하므로(useCallback) service가 바뀌면 바뀐다.
    // 빠뜨리면 이전 service의 경로로 보낼 수 있다.
  }, [
    requiresApplication,
    application?.applicationName,
    application?.serviceType,
    search,
    getPagePath,
    navigate,
  ]);

  React.useEffect(() => {
    initPage();
  }, [pathname]);

  // 다른 메뉴에 다녀오면 선택을 남기지 않는다. 아톰은 전역이라 화면을 떠나도 남고, 메뉴로 돌아오면
  // 경로가 떠나기 전과 같아 도장이 다시 맞는다. 그러면 첫 렌더가 이전 선택을 읽고, 아래
  // serverMapData effect가 (아직 남아 있는 이전 map에 그 노드가 있으므로) 위 initPage가 비운 직후
  // 그 선택을 되살린다. 경로 비교로는 "같은 경로에 다시 들어온 것"을 가릴 수 없어 떠날 때 비운다.
  React.useEffect(() => {
    return () => {
      setServerMapCurrentTarget(undefined);
      setServerMapFocusNodeId(undefined);
    };
  }, []);

  /**
   * 처음 들어왔을 때의 선택. 기준 application이 있는 map(DEFAULT)은 그 노드, 없는 map(비DEFAULT
   * servicemap)이나 map에 그 노드가 없으면 아무것도 고르지 않는다(우측 패널은 노드를 고르라는 안내).
   */
  const getBaseNodeTarget = (mapData: typeof serverMapData): CurrentTarget | undefined => {
    // key 형식이 map API마다 다르므로(servermap 2단, servicemap 3단) 형식에 무관한 매처를 쓴다.
    const applicationInfo = findNodeOfApplication(
      mapData?.applicationMapData?.nodeDataArray as GetServerMap.NodeData[] | undefined,
      application,
    );

    // 숨긴 기준 노드는 고르지 않는다. map은 숨긴 노드가 선택되면 선택을 푸는데(`useClearHiddenTarget`),
    // 여기서 다시 고르면 map이 다시 올 때마다 골랐다 풀기를 되풀이하고, 그 사이 우측 패널이 숨긴 노드를
    // 조회한다.
    if (!applicationInfo || isNodeHidden(nodeFilter, applicationInfo.key)) {
      return undefined;
    }

    const { applicationName, serviceType } = applicationInfo;
    return {
      applicationName,
      serviceType,
      imgPath: getServerImagePath({ applicationName, serviceType }),
      type: 'node',
    };
  };

  React.useEffect(() => {
    setShowFilter(false);

    if (
      serverMapData &&
      serverMapData?.applicationMapData?.nodeDataArray &&
      serverMapData?.applicationMapData?.nodeDataArray.length
    ) {
      // service group의 자식(팝업에서 고른 노드, 펼친 group 안에서 클릭한 노드)도 선택 대상이므로
      // 자식까지 펼쳐서 찾는다. 최상위만 보면 그대로 있는 자식 선택도 사라진 것으로 판단한다.
      const nodes = withServiceGroupChildren(
        serverMapData.applicationMapData.nodeDataArray as GetServerMap.NodeData[],
      );
      const links = withServiceGroupChildren(
        serverMapData.applicationMapData.linkDataArray as GetServerMap.LinkData[],
      );
      // id가 없는 선택(기준 노드로 세운 선택)은 찾지 않는다. `nodeKey`/`linkKey`가 없는 항목과
      // undefined끼리 같다고 판정되어, 기준 노드가 사라져도 남은 것으로 보인다. 그런 선택은 아래에서
      // 기준 노드를 다시 찾는다.
      const hasNode = (id?: string) =>
        !!id && nodes.some((node) => node.key === id || node.nodeKey === id);
      const hasLink = (id?: string) =>
        !!id && links.some((link) => link.key === id || link.linkKey === id);
      // merged 묶음의 id는 그래프가 만든 합성값이라 응답에 없다. 묶인 노드/링크가 모두 남아 있을
      // 때만 유지한다 — 하나라도 사라졌으면 그것을 조회하는 요청이 나간다.
      const isMergedTargetIncluded =
        !!(serverMapCurrentTarget?.nodes || serverMapCurrentTarget?.edges) &&
        (serverMapCurrentTarget.nodes ?? []).every((node) => hasNode(node.id)) &&
        (serverMapCurrentTarget.edges ?? []).every((edge) => hasLink(edge.id));
      const isTargetIncluded =
        !!serverMapCurrentTarget &&
        (hasNode(serverMapCurrentTarget.id) ||
          hasLink(serverMapCurrentTarget.id) ||
          isMergedTargetIncluded);

      if (isTargetIncluded) {
        setServerMapCurrentTarget(serverMapCurrentTarget);
      } else {
        // 고른 노드가 이 map에 없으면(조회 구간을 바꿔 사라진 경우 등) 기준 노드로 되돌린다.
        // 이전 선택을 남겨 두면 응답에 없는 노드의 표시용 필드로 통계를 조회해 400이 난다(이슈 #11316).
        setServerMapCurrentTarget(getBaseNodeTarget(serverMapData));
      }
    } else {
      setServerMapCurrentTarget(undefined);
    }
  }, [serverMapData]);

  // 경로에서 지운 application을 선택으로 세운다(위 "경로에서 지운다" effect 참고).
  // - 경로가 아직 그 application을 싣고 있으면(지우는 이동 전) 기다린다. 지금 세우면 그 경로로
  //   도장이 찍혀, 지운 뒤의 경로에서는 남의 선택이 되고 initPage가 곧 비운다.
  // - 위 effect들보다 뒤에 둔다. 같은 commit에서 initPage·serverMapData effect가 비우거나
  //   덮어쓴 다음에 세워야 남는다.
  // - map이 와도 그 application이 없으면(다른 service의 application이 실려 온 링크) 아무것도
  //   고르지 않은 상태로 둔다. 비DEFAULT map의 원래 동작이다.
  // 접힌 service group 안의 application이면 group이 아니라 그 자식을 고른다 — 팝업에서 그
  // application을 고른 것(`ServiceMapFetcher#handleClickSubNode`)과 같은 선택이다.
  React.useEffect(() => {
    const pendingApplication = pendingTargetApplicationRef.current;
    const nodeDataArray = serverMapData?.applicationMapData?.nodeDataArray as
      GetServerMap.NodeData[] | undefined;

    if (!pendingApplication || application || !nodeDataArray?.length) {
      return;
    }

    pendingTargetApplicationRef.current = null;
    const node = findNodeOrSubNodeOfApplication(nodeDataArray, pendingApplication);

    if (node) {
      setServerMapCurrentTarget({
        id: node.key,
        applicationName: node.applicationName,
        serviceType: node.serviceType,
        imgPath: getServerImagePath(node),
        type: 'node',
      });
      // 기준 노드가 없는 map은 전체 노드 기준으로 센터링되어, 고른 노드가 화면 밖에 있을 수 있다.
      setServerMapFocusNodeId(node.key);
    }
  }, [serverMapData, application?.applicationName, application?.serviceType, pathname]);

  const handleChangeDateRagePicker = React.useCallback(
    (({ formattedDates: formattedDate, isRealtime }) => {
      if (isRealtime) {
        navigate(`${getRealtimePagePath(application!)}`);
      } else {
        // 조회 구간을 바꾸면 고른 노드를 놓고 처음 들어온 상태(기준 노드 / 선택 없음)로 돌린다.
        // 새 구간의 map에는 그 노드가 없을 수 있는데, 남겨 두면 새 map이 오기 전에 우측 패널이 그
        // 노드로 새 구간을 조회한다(이슈 #11316). URL을 보는 effect에서 바꾸면 한 박자 늦어
        // 패널(자식)의 조회가 먼저 나가므로, 이동하기 전에 바꿔 같은 렌더에 반영되게 한다.
        if (
          formattedDate?.from !== searchParameters.from ||
          formattedDate?.to !== searchParameters.to
        ) {
          setServerMapCurrentTarget(getBaseNodeTarget(serverMapData));
          setCurrentServer(undefined);
        }

        navigate(
          `${getPagePath(application!)}?${convertParamsToQueryString({
            ...formattedDate,
            ...queryOption,
          })}`,
        );
      }
    }) as DatetimePickerChangeHandler,
    [
      application?.applicationName,
      application?.serviceType,
      queryOption,
      getPagePath,
      getRealtimePagePath,
      searchParameters.from,
      searchParameters.to,
      serverMapData,
    ],
  );

  const initPage = () => {
    setServerMapCurrentTarget(undefined);
    // 옮겨 보여주지 못한 채 남은 요청(그 노드가 끝내 그려지지 않음)이 다른 map에서 실행되지 않도록.
    // 이 effect는 아래 선택 effect보다 앞이라, 같은 commit에서 세운 요청은 지우지 않는다.
    setServerMapFocusNodeId(undefined);
    setShowFilter(false);
  };

  // FilterWizard
  // filteredMap은 새 탭으로 열리므로, servicemap에서 열었다면 그 service를 경로에 실어야 한다.
  // (servermap에서는 serviceName prop이 없어 예전과 같은 경로가 된다.)
  const handleClickApply = useFilterWizardOnClickApply<GetServerMap.LinkData>({
    from: searchParameters.from,
    to: searchParameters.to,
    serviceName,
  });

  const handleClickMenuItem = useServerMapOnClickMenuItem<
    GetServerMap.NodeData,
    GetServerMap.LinkData
  >({
    from: searchParameters.from,
    to: searchParameters.to,
    setFilter,
    setShowFilter,
    serviceName,
  });

  return (
    <div className="flex flex-col flex-1 h-full">
      <MainHeader
        title={
          <div className="flex items-center gap-2">
            <PiTreeStructureDuotone />
            <div className="flex items-center gap-1">
              {title}
              <HelpPopover helpKey={helpKey} />
            </div>
          </div>
        }
      >
        {requiresApplication ? (
          <ApplicationList
            open={!application}
            selectedApplication={application}
            onClickApplication={(application) => navigate(getPagePath(application))}
          />
        ) : (
          // 기준 application 선택 박스가 없는 자리라 이 이름이 곧 화면이 무엇을 보여주는지를
          // 알려 주는 유일한 단서다. 제목보다 한 단계 작고 가늘게 두어 제목과 겨루지 않게 한다.
          // ('/'로 잇지 않는다. 그 표기는 `Servermap / Filtered`처럼 하위 화면을 뜻한다.)
          // 앞의 점은 '지금 보고 있는 service'임을 드러내는 표시다.
          <div className="flex items-center min-w-0 gap-2" title={serviceName}>
            <span className="flex-none w-2 h-2 rounded-full bg-primary" />
            <span className="text-lg font-medium truncate">{serviceName}</span>
          </div>
        )}
        {showMap && (
          <div className="flex gap-1 ml-auto">
            <DatetimePicker
              enableRealtimeButton
              realtimeDisabledReason={getRealtimeDisabledReason?.(application)}
              from={searchParameters.from}
              to={searchParameters.to}
              onChange={handleChangeDateRagePicker}
              maxDateRangeDays={periodMax}
              outOfDateRangeMessage={t('DATE_RANGE_PICKER.MAX_SEARCH_PERIOD', {
                maxSearchPeriod: periodMax,
              })}
              timeUnits={periodInterval}
            />
            <HelpPopover helpKey="HELP_VIEWER.NAVBAR" />
          </div>
        )}
      </MainHeader>
      {showMap && (
        <div
          id={SERVERMAP_CONTAINER_ID}
          className="relative flex-1 h-full overflow-x-hidden"
          ref={containerRef}
        >
          <LayoutWithHorizontalResizable disabled={!serverMapCurrentTarget}>
            <div className="relative w-full h-full">
              {showFilter && (
                <div className="absolute top-3 left-3 z-1 bg-background rounded-lg shadow-lg border">
                  <button
                    className="absolute text-xl top-3 right-3 text-muted-foreground"
                    onClick={() => setShowFilter(false)}
                  >
                    <IoMdClose />
                  </button>
                  <FilterWizard
                    hideStatus={true}
                    tempFilter={filter}
                    openConfigures={true}
                    onClickApply={handleClickApply}
                  />
                </div>
              )}
              <MapView
                queryOption={requiresApplication ? queryOption : undefined}
                // 조회 조건(inbound/outbound/APP ONLY/양방향)은 기준 application에서 몇 단계까지
                // 뻗어 나갈지를 정하는 값이다. 기준 application이 없는 map에서는 정할 대상이
                // 없으므로 조회 조건 박스를 띄우지 않는다(`ServerMapCore`는 이 핸들러가 없으면
                // 박스를 그리지 않는다). DEFAULT가 아닌 service의 servicemap이 여기에 해당한다.
                onApplyChangedOption={
                  requiresApplication
                    ? (option) => {
                        navigate(
                          `${getPagePath(application)}?${convertParamsToQueryString({
                            ...getFormattedDateRange(dateRange),
                            ...option,
                          })}`,
                        );
                      }
                    : undefined
                }
                onClickMenuItem={handleClickMenuItem}
              />
            </div>
            {({ currentPanelWidth, SERVER_LIST_WIDTH, resizeHandleWidth }) => (
              <ServerMapChartsBoard
                authorizationGuideUrl={authorizationGuideUrl}
                currentPanelWidth={currentPanelWidth}
                SERVER_LIST_WIDTH={SERVER_LIST_WIDTH}
                resizeHandleWidth={resizeHandleWidth}
                SERVERMAP_CONTAINER_ID={SERVERMAP_CONTAINER_ID}
              />
            )}
          </LayoutWithHorizontalResizable>
        </div>
      )}
    </div>
  );
};
