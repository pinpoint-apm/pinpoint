import { beforeEach, describe, expect, test } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { getDefaultStore } from 'jotai';
import { configurationAtom } from '@pinpoint-fe/ui/src/atoms';
import { Configuration, EXPERIMENTAL_CONFIG_KEYS } from '@pinpoint-fe/ui/src/constants';
import { useEnableStatisticsAgentState } from './useEnableStatisticsAgentState';
import { useExperimentals } from './useExperimentals';

const KEY = EXPERIMENTAL_CONFIG_KEYS.USE_STATISTICS_AGENT_STATE;
const store = getDefaultStore();

const configWithAgentState = (enable: boolean) =>
  ({ 'experimental.useStatisticsAgentState.value': enable }) as unknown as Configuration;

describe('useEnableStatisticsAgentState', () => {
  beforeEach(() => {
    window.localStorage.clear();
    act(() => {
      store.set(configurationAtom, undefined);
    });
  });

  // configuration이 늦게 도착해도 고른 적 없는 `false`가 저장되어 서버 기본값을 덮으면 안 된다.
  test('a configuration that arrives after mount is used and nothing is stored', () => {
    const experimentals = renderHook(({ configuration }) => useExperimentals(configuration), {
      initialProps: { configuration: undefined as Configuration | undefined },
    });
    const reader = renderHook(() => useEnableStatisticsAgentState());

    act(() => {
      store.set(configurationAtom, configWithAgentState(false));
    });
    experimentals.rerender({ configuration: configWithAgentState(false) });
    expect(reader.result.current).toBe(false);
    expect(experimentals.result.current[KEY].value).toBe(false);

    act(() => {
      store.set(configurationAtom, configWithAgentState(true));
    });
    experimentals.rerender({ configuration: configWithAgentState(true) });
    expect(reader.result.current).toBe(true);
    expect(experimentals.result.current[KEY].value).toBe(true);
    expect(window.localStorage.getItem(KEY)).toBeNull();
  });

  test('ignores the value left under the old key', () => {
    window.localStorage.setItem('statisticsAgentState', 'false');
    act(() => {
      store.set(configurationAtom, configWithAgentState(true));
    });

    expect(renderHook(() => useEnableStatisticsAgentState()).result.current).toBe(true);
  });

  test('turning it off in the Experimental page reaches readers without a reload', () => {
    act(() => {
      store.set(configurationAtom, configWithAgentState(true));
    });
    const reader = renderHook(() => useEnableStatisticsAgentState());
    const experimentals = renderHook(() => useExperimentals(configWithAgentState(true)));

    act(() => {
      experimentals.result.current[KEY].setter(false);
    });

    expect(reader.result.current).toBe(false);
    expect(window.localStorage.getItem(KEY)).toBe('false');
  });
});
