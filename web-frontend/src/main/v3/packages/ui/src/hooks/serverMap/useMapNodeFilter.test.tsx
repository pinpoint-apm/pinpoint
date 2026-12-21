import { beforeEach, describe, expect, test, vi } from 'vitest';
import { act, renderHook } from '@testing-library/react';
import { getDefaultStore } from 'jotai';
import { AgentOverview } from '@pinpoint-fe/ui/src/constants';
import {
  currentServerAtom,
  CurrentTarget,
  mapNodeFilterAtom,
  serverMapCurrentTargetAtom,
} from '@pinpoint-fe/ui/src/atoms';
import {
  EMPTY_NODE_FILTER_STATE,
  NodeFilterState,
} from '@pinpoint-fe/ui/src/utils/helper/mapNodeFilter';
import { useClearHiddenTarget, useMapNodeFilter, useMapNodeFilterState } from './useMapNodeFilter';

const mockService = vi.hoisted(() => ({ current: 'aService' }));
const mockLocation = vi.hoisted(() => ({ pathname: '/serviceMap/aService' }));

vi.mock('../utility/useRequestService', () => ({
  useRequestService: () => mockService.current,
}));

vi.mock('react-router', async (importOriginal) => ({
  ...(await importOriginal<typeof import('react-router')>()),
  useLocation: () => ({ pathname: mockLocation.pathname, search: '' }),
}));

const store = getDefaultStore();
const hiddenA: NodeFilterState = { hidden: new Set(['A']) };

const SERVICE_MAP_APP_1 = '/serviceMap/DEFAULT/app-1@SPRING_BOOT';
const SERVICE_MAP_APP_2 = '/serviceMap/DEFAULT/app-2@SPRING_BOOT';
const SERVER_MAP_APP_1 = '/serverMap/app-1@SPRING_BOOT';
const SERVER_MAP_APP_2 = '/serverMap/app-2@SPRING_BOOT';

/** 경로를 바꾼 뒤 다시 렌더한다. */
const renderNodeFilter = (pathname: string) => {
  mockLocation.pathname = pathname;
  const rendered = renderHook(() => useMapNodeFilter());
  return {
    ...rendered,
    moveTo: (next: string) => {
      mockLocation.pathname = next;
      rendered.rerender();
    },
  };
};

describe('useMapNodeFilter', () => {
  beforeEach(() => {
    mockService.current = 'aService';
    store.set(mapNodeFilterAtom, undefined);
  });

  test('should start with nothing hidden', () => {
    const { result } = renderNodeFilter('/serviceMap/aService');

    expect(result.current[0]).toBe(EMPTY_NODE_FILTER_STATE);
  });

  test('should keep the state for the same map across remounts', () => {
    mockService.current = 'DEFAULT';
    const { result, unmount } = renderNodeFilter(SERVICE_MAP_APP_1);
    act(() => {
      result.current[1](hiddenA);
    });
    unmount();

    // 시간 범위를 바꾸면 map이 다시 마운트된다. 숨긴 상태는 남아야 한다.
    const { result: remounted } = renderNodeFilter(SERVICE_MAP_APP_1);
    expect(remounted.current[0]).toBe(hiddenA);
  });

  test('should keep the state when moving to the realtime view of the same map', () => {
    mockService.current = 'DEFAULT';
    const { result, moveTo } = renderNodeFilter(SERVICE_MAP_APP_1);
    act(() => {
      result.current[1](hiddenA);
    });

    moveTo('/serviceMap/realtime/DEFAULT/app-1@SPRING_BOOT');

    expect(result.current[0]).toBe(hiddenA);
  });

  test('should reset when the service changes', () => {
    const { result, rerender } = renderNodeFilter('/serviceMap/aService');
    act(() => {
      result.current[1](hiddenA);
    });

    mockService.current = 'bService';
    rerender();

    expect(result.current[0]).toBe(EMPTY_NODE_FILTER_STATE);
    expect(store.get(mapNodeFilterAtom)).toBeUndefined();
  });

  test('should reset when the base application changes in the DEFAULT service', () => {
    mockService.current = 'DEFAULT';
    const { result, moveTo } = renderNodeFilter(SERVICE_MAP_APP_1);
    act(() => {
      result.current[1](hiddenA);
    });

    moveTo(SERVICE_MAP_APP_2);

    expect(result.current[0]).toBe(EMPTY_NODE_FILTER_STATE);
  });

  test('should not bring back the state when returning to the previous application', () => {
    mockService.current = 'DEFAULT';
    const { result, moveTo } = renderNodeFilter(SERVICE_MAP_APP_1);
    act(() => {
      result.current[1](hiddenA);
    });

    moveTo(SERVICE_MAP_APP_2);
    moveTo(SERVICE_MAP_APP_1);

    expect(result.current[0]).toBe(EMPTY_NODE_FILTER_STATE);
  });

  test('should reset when the base application changes in the servermap', () => {
    const { result, moveTo } = renderNodeFilter(SERVER_MAP_APP_1);
    act(() => {
      result.current[1](hiddenA);
    });

    moveTo(SERVER_MAP_APP_2);

    expect(result.current[0]).toBe(EMPTY_NODE_FILTER_STATE);
  });

  test('should not share the state between the servicemap and the servermap', () => {
    // /serverMap 경로에는 service가 없어 DEFAULT로 읽힌다. 같은 application이어도 다른 map이다.
    mockService.current = 'DEFAULT';
    const { result, moveTo } = renderNodeFilter(SERVICE_MAP_APP_1);
    act(() => {
      result.current[1](hiddenA);
    });

    moveTo(SERVER_MAP_APP_1);

    expect(result.current[0]).toBe(EMPTY_NODE_FILTER_STATE);
  });
});

describe('useMapNodeFilterState', () => {
  beforeEach(() => {
    mockService.current = 'DEFAULT';
    store.set(mapNodeFilterAtom, undefined);
  });

  test('should read the state of the map on the same path', () => {
    const { result } = renderNodeFilter(SERVER_MAP_APP_1);
    act(() => {
      result.current[1](hiddenA);
    });

    const { result: state } = renderHook(() => useMapNodeFilterState());

    expect(state.current).toBe(hiddenA);
  });

  test('should read nothing on another kind of map', () => {
    const { result } = renderNodeFilter(SERVICE_MAP_APP_1);
    act(() => {
      result.current[1](hiddenA);
    });

    mockLocation.pathname = SERVER_MAP_APP_1;
    const { result: state } = renderHook(() => useMapNodeFilterState());

    expect(state.current).toBe(EMPTY_NODE_FILTER_STATE);
  });
});

describe('useClearHiddenTarget', () => {
  const select = (target: CurrentTarget) => {
    store.set(serverMapCurrentTargetAtom, target);
    store.set(currentServerAtom, { agentId: 'agent-1' } as AgentOverview.Instance);
  };
  const renderClear = (state: NodeFilterState, baseNodeId?: string) =>
    renderHook(() => useClearHiddenTarget(state, baseNodeId));

  beforeEach(() => {
    store.set(serverMapCurrentTargetAtom, undefined);
    store.set(currentServerAtom, undefined);
  });

  test('should clear the selection when the selected node is hidden', () => {
    select({ id: 'A', type: 'node' });

    renderClear(hiddenA);

    expect(store.get(serverMapCurrentTargetAtom)).toBeUndefined();
    expect(store.get(currentServerAtom)).toBeUndefined();
  });

  test('should clear the base node selection (no id) when the base node is hidden', () => {
    select({ applicationName: 'A', type: 'node' });

    renderClear(hiddenA, 'A');

    expect(store.get(serverMapCurrentTargetAtom)).toBeUndefined();
  });

  test('should clear the selection when an end of the selected link is hidden', () => {
    select({ id: 'B~A', source: 'B', target: 'A', type: 'edge' });

    renderClear(hiddenA);

    expect(store.get(serverMapCurrentTargetAtom)).toBeUndefined();
  });

  test('should keep the selection of a visible node', () => {
    const target: CurrentTarget = { id: 'B', type: 'node' };
    select(target);

    renderClear(hiddenA, 'A');

    expect(store.get(serverMapCurrentTargetAtom)).toBe(target);
  });
});
