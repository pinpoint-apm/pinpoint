import { ApplicationType } from '@pinpoint-fe/ui/src/constants';
import { getSelectedNodeApplication } from '@pinpoint-fe/ui/src/utils';
import { useRequestService } from '../utility/useRequestService';
import {
  useServerMapCurrentTarget,
  useServerMapCurrentTargetData,
} from './useServerMapCurrentTarget';
import { useServerMapTargetServiceName } from './useServerMapTargetServiceName';

/**
 * map에서 고른 노드를 다른 화면으로 이어 보낼 때 경로에 실을 application. 실을 것이 없으면 null이다.
 * 기간 조회 ↔ 실시간 전환(`ServerMapPage`, `RealtimePage`)과 사이드 메뉴 링크(`useMenuItems`)가 쓴다.
 * (이슈 #11390)
 *
 * - 지금 경로에서 고른 것만 읽는다. 다른 화면으로 옮기면 null이다(이슈 #10587).
 * - 서버 노드만 싣는다(`getSelectedNodeApplication`).
 * - **보고 있는 service의 노드만 싣는다.** 펼친 service group의 자식은 다른 service 소속인데, 경로의
 *   service는 그대로라 `/{page}/{보고 있는 service}/{그 노드}`가 된다 — 그 service에는 없는
 *   application이다. 실린 application은 사이드 메뉴의 "지금 application"(`searchParametersAtom`)으로도
 *   저장되어 inspector 같은 화면이 빈 채로 열린다. 경로의 service를 그 노드의 service로 바꾸면 전역
 *   선택값도 따라 바뀌므로(`useSyncSelectedServiceWithPath`) 그렇게 하지도 않는다. 그런 노드는 USER처럼
 *   고르지 않은 것으로 본다.
 */
export const useSelectedNodeApplication = (): ApplicationType | null => {
  const currentTarget = useServerMapCurrentTarget();
  const currentTargetData = useServerMapCurrentTargetData();
  const targetServiceName = useServerMapTargetServiceName();
  const serviceName = useRequestService();

  return targetServiceName === serviceName
    ? getSelectedNodeApplication(currentTarget, currentTargetData)
    : null;
};
