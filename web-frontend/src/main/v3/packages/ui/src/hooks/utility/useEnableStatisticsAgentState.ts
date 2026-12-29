import { EXPERIMENTAL_CONFIG_KEYS } from '@pinpoint-fe/ui/src/constants';
import { pickUseStatisticsAgentState } from '@pinpoint-fe/ui/src/utils';
import { useConfiguration } from './useConfiguration';
import { useLocalStorage } from './useLocalStorage';

/**
 * 통계 기반 agent 상태를 쓸지. 조회 파라미터 `useStatisticsAgentState`에 싣는 값은 이 훅으로만 읽는다.
 *
 * 초기값을 `null`로 두는 이유는 `useEnableServiceMap`과 같다. boolean을 주면 사용자가 고른 적 없는
 * 값이 localStorage에 기록되어 서버 기본값을 덮어쓴다.
 */
export const useEnableStatisticsAgentState = () => {
  const configuration = useConfiguration();
  const [storedStatisticsAgentState] = useLocalStorage<boolean | null>(
    EXPERIMENTAL_CONFIG_KEYS.USE_STATISTICS_AGENT_STATE,
    null,
  );

  return pickUseStatisticsAgentState(storedStatisticsAgentState, configuration);
};
