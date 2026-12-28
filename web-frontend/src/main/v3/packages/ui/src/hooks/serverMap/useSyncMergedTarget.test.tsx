import { beforeEach, describe, expect, test } from 'vitest';
import { act, renderHook } from '@testing-library/react';
import { getDefaultStore } from 'jotai';
import { MergeInfo } from '@pinpoint-fe/server-map';
import { CurrentTarget, serverMapCurrentTargetAtom } from '@pinpoint-fe/ui/src/atoms';
import { useSyncMergedTarget } from './useSyncMergedTarget';

const store = getDefaultStore();
const nodesOf = (...ids: string[]) => ids.map((id) => ({ id, label: id }));
const edgesOf = (...ids: string[]) =>
  ids.map((id) => ({ id: `app~${id}`, source: 'app', target: id }));

const mergeInfo: MergeInfo = {
  types: ['UNKNOWN'],
  nodes: [{ id: 'merged', label: 'total: 2', nodes: nodesOf('x', 'y') }],
  edges: [{ id: 'app~merged', source: 'app', target: 'merged', edges: edgesOf('x', 'y') }],
};

/** 선택을 세우고 map이 갱신된 뒤의 선택. */
const sync = (target: CurrentTarget) => {
  store.set(serverMapCurrentTargetAtom, target);
  const { result } = renderHook(() => useSyncMergedTarget());
  act(() => result.current(mergeInfo));
  return store.get(serverMapCurrentTargetAtom);
};

describe('useSyncMergedTarget', () => {
  beforeEach(() => {
    store.set(serverMapCurrentTargetAtom, undefined);
  });

  test('should follow the members of the selected merged node', () => {
    const target = sync({
      id: 'merged',
      type: 'node',
      applicationName: 'total: 3',
      nodes: nodesOf('x', 'y', 'z'),
    });

    expect(target?.nodes?.map(({ id }) => id)).toEqual(['x', 'y']);
    expect(target?.applicationName).toBe('total: 2');
  });

  test('should keep the name of a node picked from the merged list', () => {
    const target = sync({ id: 'x', type: 'node', applicationName: 'x', nodes: nodesOf('x') });

    expect(target?.nodes?.map(({ id }) => id)).toEqual(['x', 'y']);
    expect(target?.applicationName).toBe('x');
  });

  test('should follow the members of the selected merged link', () => {
    const target = sync({ id: 'app~merged', type: 'edge', edges: edgesOf('x') });

    expect(target?.edges?.map((edge) => edge.target)).toEqual(['x', 'y']);
  });

  test.each<CurrentTarget>([
    { id: 'x', type: 'node' },
    { id: 'merged', type: 'node', nodes: nodesOf('y', 'x') },
    { id: 'gone', type: 'node', nodes: nodesOf('p', 'q') },
  ])('should keep the same target when there is nothing to change (%#)', (target) => {
    expect(sync(target)).toBe(target);
  });
});
