import { Configuration, EXPERIMENTAL_CONFIG_KEYS } from '@pinpoint-fe/ui/src/constants';
import { pickEnableServiceMap, pickUseStatisticsAgentState } from '@pinpoint-fe/ui/src/utils';
import { useLocalStorage } from './useLocalStorage';

export const useExperimentals = (initialValue?: Configuration) => {
  // 초기값은 모두 `null`이다. configuration이 도착하기 전에 이 훅이 먼저 마운트되므로,
  // boolean을 기본값으로 주면 사용자가 고른 적 없는 `false`가 localStorage에 박혀 서버 기본값을
  // 영구히 덮어쓴다. "저장된 값 없음"을 null로 남겨 두고, 실제 판단은 읽는 시점에
  // `pickUseStatisticsAgentState`·`pickEnableServiceMap`이 한다.
  const [useStatisticsAgentState, setUseStatisticsAgentState] = useLocalStorage<boolean | null>(
    EXPERIMENTAL_CONFIG_KEYS.USE_STATISTICS_AGENT_STATE,
    null,
  );
  const [enableServiceMap, setEnableServiceMap] = useLocalStorage<boolean | null>(
    EXPERIMENTAL_CONFIG_KEYS.ENABLE_SERVICE_MAP,
    null,
  );

  const experimentalMap = {
    [EXPERIMENTAL_CONFIG_KEYS.USE_STATISTICS_AGENT_STATE]: {
      description: initialValue?.['experimental.useStatisticsAgentState.description'],
      value: pickUseStatisticsAgentState(useStatisticsAgentState, initialValue),
      setter: setUseStatisticsAgentState,
    },
    [EXPERIMENTAL_CONFIG_KEYS.ENABLE_SERVICE_MAP]: {
      description: initialValue?.['experimental.enableServiceMap.description'],
      // 체크박스에 보이는 값도 화면·헤더와 같은 규칙에서 나와야 한다.
      value: pickEnableServiceMap(enableServiceMap, initialValue),
      setter: setEnableServiceMap,
    },
  };

  return experimentalMap;
};
