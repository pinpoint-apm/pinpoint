import React from 'react';
import { useSetAtom } from 'jotai';
import { serverMapCarriedNodeAtom } from '@pinpoint-fe/ui/src/atoms';
import { getSelectedNodeApplication } from '@pinpoint-fe/ui/src/utils';
import {
  useServerMapCurrentTarget,
  useServerMapCurrentTargetData,
} from './useServerMapCurrentTarget';
import { useSelectedNodeApplication } from './useSelectedNodeApplication';

/**
 * 기간 조회 ↔ 실시간 전환에서 **다른 service의** 고른 노드를 건너편 화면에 맡기는 함수를 돌려준다.
 * 이동하기 직전에 목적지 경로로 부른다. 건너편은 `useSelectPathApplication`이 받아 다시 고른다.
 *
 * 보고 있는 service의 노드는 경로에 실린다(`useSelectedNodeApplication`). 다른 service의 노드는 경로에
 * 실으면 사이드 메뉴 링크가 그 service에 없는 application을 가리키므로 아톰으로 넘긴다. 경로에 실을 수
 * 있거나 서버 노드가 아니면 맡기지 않고, 남아 있던 것을 비운다.
 */
export const useCarrySelectedNode = () => {
  const currentTarget = useServerMapCurrentTarget();
  const currentTargetData = useServerMapCurrentTargetData();
  const selectedNodeApplication = useSelectedNodeApplication();
  const setCarriedNode = useSetAtom(serverMapCarriedNodeAtom);

  const nodeKey =
    !selectedNodeApplication && getSelectedNodeApplication(currentTarget, currentTargetData)
      ? currentTargetData?.key
      : undefined;

  return React.useCallback(
    (path: string) => setCarriedNode(nodeKey ? { path, nodeKey } : undefined),
    [nodeKey, setCarriedNode],
  );
};
