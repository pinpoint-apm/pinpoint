import React from 'react';
import { useAtom, useAtomValue, useSetAtom } from 'jotai';
import { useNavigate } from 'react-router';
import { getServerMapPath, getServerImagePath, getRealtimePath } from '@pinpoint-fe/ui/src/utils';
import {
  activeThreadTargetAtom,
  serverMapCarriedNodeAtom,
  serverMapCurrentTargetAtom,
  serverMapFocusNodeIdAtom,
} from '@pinpoint-fe/ui/src/atoms';
import { useServerMapSearchParameters } from '@pinpoint-fe/ui/src/hooks';
import {
  useCarrySelectedNode,
  useSelectPathApplication,
  useSelectedNodeApplication,
} from '@pinpoint-fe/ui/src/hooks/serverMap';
import {
  ApplicationCombinedList,
  ApplicationCombinedListProps,
  DatetimePicker,
  DatetimePickerChangeHandler,
  HelpPopover,
  MainHeader,
  Realtime,
  ServerMap,
} from '@pinpoint-fe/ui';
import { PiTreeStructureDuotone } from 'react-icons/pi';

export interface RealtimePageProps {
  ApplicationList?: (props: ApplicationCombinedListProps) => React.ReactElement;
  /**
   * map 영역에 그릴 컴포넌트(기본값 ServerMap).
   * servicemap 실시간 보기는 ServiceMap을 넘긴다. 화면은 그대로 두고 map을 그리는 API만 갈린다.
   */
  MapView?: typeof ServerMap;
  title?: 'Servermap' | 'Servicemap';
  /**
   * 헤더 물음표 버튼에 띄울 안내문의 i18n 키(기본값 servermap 안내문).
   *
   * servicemap 실시간 보기도 map은 servicemap이므로 servicemap 안내문을 띄운다.
   */
  helpKey?: string;
  /** 실시간 보기를 벗어날 때(기간 선택, application 선택) 쓸 경로 생성 함수 */
  getPagePath?: typeof getServerMapPath;
  /** 실시간 보기 안에서 이동할 때 쓸 경로 생성 함수 */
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
}

export const RealtimePage = ({
  ApplicationList = ApplicationCombinedList,
  MapView = ServerMap,
  title = 'Servermap',
  helpKey = 'HELP_VIEWER.SERVER_MAP',
  getPagePath = getServerMapPath,
  getRealtimePagePath = getRealtimePath,
  requiresApplication = true,
  serviceName,
}: RealtimePageProps) => {
  const navigate = useNavigate();
  const { application, searchParameters, pathname } = useServerMapSearchParameters();
  const [serverMapCurrentTarget, setServerMapCurrentTarget] = useAtom(serverMapCurrentTargetAtom);
  // 기간 조회로 돌아갈 때 실어 보낼 고른 노드(보고 있는 service의 서버 노드만).
  const selectedNodeApplication = useSelectedNodeApplication();
  const carrySelectedNode = useCarrySelectedNode();
  const carriedNode = useAtomValue(serverMapCarriedNodeAtom);
  const setServerMapFocusNodeId = useSetAtom(serverMapFocusNodeIdAtom);
  const setActiveThreadTarget = useSetAtom(activeThreadTargetAtom);
  // 기준 application이 필요 없는 map은 고를 대상이 없으므로 곧바로 그린다.
  const showMap = !requiresApplication || !!application;
  // const [setCurrentServer] = useAtom(curr entServerAtom);
  // const sizes = useAtomValue(chartsBoardSizesAtom);

  // application은 렌더마다 새 객체이므로 effect event로 읽는다. 이름/타입이 바뀔 때만 effect를 깨운다.
  const syncCurrentTargetWithApplication = React.useEffectEvent(() => {
    // 기준 application이 없는 map의 경로에 실린 application은 곧 지워진다(아래 `useSelectPathApplication`). 그것을 조회
    // 대상으로 세우면 지우기 전 한 박자 동안 그 application으로 우측 패널의 조회가 나간다.
    if (requiresApplication && application) {
      setServerMapCurrentTarget({
        ...application,
        imgPath: getServerImagePath(application),
        type: 'node',
      });
    } else {
      setServerMapCurrentTarget(undefined);
      // 노드를 실어 들어왔으면 지난번에 고정해 둔 Active Thread 대상을 놓는다. application을 지운 경로는
      // 들어올 때마다 같아 그 대상이 이 화면의 것으로 판정되고, map은 실려 온 노드를 고르는데 패널만
      // 이전 노드를 계속 조회한다.
      if (application || carriedNode) {
        setActiveThreadTarget(undefined);
      }
    }
  });
  const applicationName = application?.applicationName;
  const applicationServiceType = application?.serviceType;
  React.useEffect(() => {
    syncCurrentTargetWithApplication();
  }, [requiresApplication, applicationName, applicationServiceType]);

  // 경로에 실린 application을 지우고 그 노드를 고른다(이슈 #11390). 로더는 지우지 않는다 — 로더의
  // 리다이렉트로 지우면 화면이 그 application을 읽을 기회가 없다. 위 effect가 비운 다음에 세워야
  // 남으므로 그보다 뒤에서 부른다. 실시간 보기에는 query string이 없다(로더가 지운다).
  useSelectPathApplication({
    enabled: !requiresApplication,
    application,
    pathname,
    cleanedPath: getRealtimePagePath(null),
  });

  // 화면을 떠나면 선택을 남기지 않는다(`ServerMapPage`와 같다). 사이드 메뉴는 라우터 경로가 갱신되기
  // 전에 렌더되어 떠난 화면의 선택을 지금 것으로 읽는데, 아톰이 바뀌지 않으면 다시 렌더되지 않아 링크가
  // 그 노드에 머문다. 옮겨 보여주지 못한 채 남은 focus 요청도 다른 map에서 실행되지 않도록 비운다.
  React.useEffect(() => {
    return () => {
      setServerMapCurrentTarget(undefined);
      setServerMapFocusNodeId(undefined);
    };
  }, [setServerMapCurrentTarget, setServerMapFocusNodeId]);

  // const handleClickNode = ({ label, type, imgPath }: MergedNode) => {
  //   setServerMapCurrentTarget({
  //     applicationName: label,
  //     serviceType: type,
  //     imgPath: imgPath!,
  //   });
  //   setCurrentServer(undefined);
  //   setScatterData(undefined);
  // };

  const handleChangeDateRagePicker = React.useCallback(
    (({ isRealtime }) => {
      if (isRealtime) {
        navigate(`${getRealtimePagePath(application!)}`);
      } else {
        // 기준 application이 없는 map은 고른 노드를 실어 보낸다. 기간 조회 화면이 경로에서 지우기
        // 전에 읽어 그 노드를 다시 고른다(`ServerMapPage`, 이슈 #11280·#11390).
        // 다른 service의 노드는 경로에 실을 수 없어 따로 맡긴다(`useCarrySelectedNode`).
        if (!requiresApplication) {
          carrySelectedNode(getPagePath(null));
        }
        navigate(`${getPagePath(requiresApplication ? application! : selectedNodeApplication)}`);
      }
    }) as DatetimePickerChangeHandler,
    [
      application,
      getPagePath,
      getRealtimePagePath,
      requiresApplication,
      selectedNodeApplication,
      carrySelectedNode,
      navigate,
    ],
  );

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
            selectedApplication={application}
            onClickApplication={(application) => navigate(getPagePath(application))}
          />
        ) : (
          <div className="text-sm font-medium truncate">{serviceName}</div>
        )}
        <div className="ml-auto">
          {showMap && (
            <DatetimePicker
              isRealtime
              enableRealtimeButton
              from={searchParameters.from}
              to={searchParameters.to}
              onChange={handleChangeDateRagePicker}
            />
          )}
        </div>
      </MainHeader>
      {/* 기준 application이 있는 map은 그 application이 곧 조회 대상이라 정해지기를 기다린다.
          기준이 없는 map은 노드를 고르기 전에도 map 자체는 그려야 고를 수 있다. */}
      {(!requiresApplication || serverMapCurrentTarget) && (
        <Realtime MapView={MapView} requiresApplication={requiresApplication} />
      )}
    </div>
  );
};
