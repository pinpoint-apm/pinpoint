import { describe, expect, test } from 'vitest';
import { GetServerMap } from '@pinpoint-fe/ui/src/constants';
import { expandServiceGroups, getExpandedServiceGroupId } from './serviceMap';
import {
  EMPTY_NODE_FILTER_STATE,
  getHiddenElementIds,
  getMergedLeafKeys,
  getNodeGraph,
  getVisibleLinkStatistics,
  getVisibleMergedKeys,
  hasHiddenNodeInGraph,
  hideNodes,
  isNodeHidden,
  isServiceGroupVisible,
  NodeFilterState,
  showNodes,
  showOnlyNodes,
  syncUserNodes,
} from './mapNodeFilter';

const node = (key: string, subNodes?: GetServerMap.NodeData[], serviceType = 'TOMCAT') =>
  ({ key, applicationName: key, serviceType, subNodes }) as GetServerMap.NodeData;

const user = (key: string) => node(key, undefined, 'USER');

const link = (
  from: string,
  to: string,
  subLinks?: GetServerMap.LinkData[],
  totalCount = 0,
  avg = 0,
) =>
  ({
    key: `${from}~${to}`,
    from,
    to,
    subLinks,
    totalCount,
    responseStatistics: { Avg: avg },
  }) as unknown as GetServerMap.LinkData;

const hiddenKeys = (state: NodeFilterState) => [...state.hidden].sort();

describe('getNodeGraph', () => {
  test('should connect both ends of a link', () => {
    const { adjacency } = getNodeGraph([node('A'), node('B')], [link('A', 'B')]);

    expect([...adjacency.get('A')!]).toEqual(['B']);
    expect([...adjacency.get('B')!]).toEqual(['A']);
  });

  test('should keep nodes without links', () => {
    const { adjacency } = getNodeGraph([node('A')], []);

    expect(adjacency.get('A')?.size).toBe(0);
  });

  test('should use group children and group sub-links instead of the group itself', () => {
    const b1 = node('B^b1');
    const b2 = node('B^b2');
    const { adjacency } = getNodeGraph(
      [node('A'), node('B', [b1, b2])],
      [link('A', 'B', [link('A', 'B^b1')]), link('B', 'B', [link('B^b1', 'B^b2')])],
    );

    expect(adjacency.has('B')).toBe(false);
    expect([...adjacency.get('A')!]).toEqual(['B^b1']);
    expect([...adjacency.get('B^b1')!].sort()).toEqual(['A', 'B^b2']);
  });

  test('should collect USER nodes, also inside a group', () => {
    const { userKeys } = getNodeGraph(
      [user('U1'), node('A'), node('B', [user('U2'), node('B^b1')])],
      [],
    );

    expect([...userKeys].sort()).toEqual(['U1', 'U2']);
  });
});

describe('hideNodes', () => {
  // U1 → A → B → C, U2 → A, U3 → A, U3 → D
  const graph = getNodeGraph(
    [user('U1'), user('U2'), user('U3'), node('A'), node('B'), node('C'), node('D')],
    [
      link('U1', 'A'),
      link('U2', 'A'),
      link('U3', 'A'),
      link('U3', 'D'),
      link('A', 'B'),
      link('B', 'C'),
    ],
  );

  test('should hide the USER nodes linked only to the hidden node', () => {
    const state = hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], graph);

    // U3은 D와도 이어져 있어 남는다.
    expect(hiddenKeys(state)).toEqual(['A', 'U1', 'U2']);
  });

  test('should not hide any other node, even one left alone', () => {
    // B를 숨기면 C는 이어진 선이 없어지지만 그대로 보인다.
    const state = hideNodes(EMPTY_NODE_FILTER_STATE, ['B'], graph);

    expect(hiddenKeys(state)).toEqual(['B']);
  });

  test('should hide a USER node once every node it calls is hidden', () => {
    const state = hideNodes(hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], graph), ['D'], graph);

    expect(hiddenKeys(state)).toEqual(['A', 'D', 'U1', 'U2', 'U3']);
  });

  test('should not let the user hide a USER node', () => {
    expect(hideNodes(EMPTY_NODE_FILTER_STATE, ['U1'], graph)).toBe(EMPTY_NODE_FILTER_STATE);
  });

  test('should return the same state when nothing new is hidden', () => {
    const hiddenA = hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], graph);

    expect(hideNodes(hiddenA, ['A'], graph)).toBe(hiddenA);
  });

  test('should hide only one node of a merged node', () => {
    // A → DB1, A → DB2: 그래프에서는 DB1과 DB2가 묶음 노드 하나로 그려진다.
    const merged = getNodeGraph(
      [node('A'), node('DB1'), node('DB2')],
      [link('A', 'DB1'), link('A', 'DB2')],
    );

    expect(hiddenKeys(hideNodes(EMPTY_NODE_FILTER_STATE, ['DB1'], merged))).toEqual(['DB1']);
  });

  test('should hide every node when hiding all of them (All off)', () => {
    const state = hideNodes(EMPTY_NODE_FILTER_STATE, [...graph.adjacency.keys()], graph);

    expect([...graph.adjacency.keys()].every((key) => isNodeHidden(state, key))).toBe(true);
  });
});

describe('showNodes', () => {
  // U → A → B → C, B → D, B → E
  const graph = getNodeGraph(
    [user('U'), node('A'), node('B'), node('C'), node('D'), node('E')],
    [link('U', 'A'), link('A', 'B'), link('B', 'C'), link('B', 'D'), link('B', 'E')],
  );

  test('should bring back the USER nodes hidden with it', () => {
    const hiddenA = hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], graph);

    expect(hiddenKeys(showNodes(hiddenA, ['A'], graph))).toEqual([]);
  });

  test('should not bring back any other node', () => {
    const hidden = hideNodes(EMPTY_NODE_FILTER_STATE, ['A', 'B', 'C'], graph);

    expect(hiddenKeys(showNodes(hidden, ['B'], graph))).toEqual(['A', 'C', 'U']);
  });

  test('should not let the user show a USER node', () => {
    const hiddenA = hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], graph);

    expect(showNodes(hiddenA, ['U'], graph)).toBe(hiddenA);
  });

  test('should return the same state when nothing is hidden', () => {
    expect(showNodes(EMPTY_NODE_FILTER_STATE, ['A'], graph)).toBe(EMPTY_NODE_FILTER_STATE);
  });
});

describe('showOnlyNodes', () => {
  // U1 → A → B → C, U2 → C, D
  const graph = getNodeGraph(
    [user('U1'), user('U2'), node('A'), node('B'), node('C'), node('D')],
    [link('U1', 'A'), link('A', 'B'), link('B', 'C'), link('U2', 'C')],
  );

  test('should keep only the given nodes and the USER nodes calling them', () => {
    const state = showOnlyNodes(EMPTY_NODE_FILTER_STATE, ['A'], graph);

    expect(hiddenKeys(state)).toEqual(['B', 'C', 'D', 'U2']);
  });

  test('should also keep the directly connected nodes withNeighbors', () => {
    const state = showOnlyNodes(EMPTY_NODE_FILTER_STATE, ['A'], graph, { withNeighbors: true });

    expect(hiddenKeys(state)).toEqual(['C', 'D', 'U2']);
  });

  test('should show the kept nodes again when they were hidden', () => {
    const state = showOnlyNodes({ hidden: new Set(['A', 'B', 'U1']) }, ['A'], graph, {
      withNeighbors: true,
    });

    expect(hiddenKeys(state)).toEqual(['C', 'D', 'U2']);
  });

  test('should keep the node a USER node calls so that the USER node is visible', () => {
    const state = showOnlyNodes(EMPTY_NODE_FILTER_STATE, ['U1'], graph);

    expect(hiddenKeys(state)).toEqual(['B', 'C', 'D', 'U2']);
  });

  test('should not add other nodes a USER node calls when one of them is given', () => {
    const shared = getNodeGraph(
      [user('U'), node('A'), node('B')],
      [link('U', 'A'), link('U', 'B')],
    );

    expect(hiddenKeys(showOnlyNodes(EMPTY_NODE_FILTER_STATE, ['A', 'U'], shared))).toEqual(['B']);
    expect(hiddenKeys(showOnlyNodes(EMPTY_NODE_FILTER_STATE, ['U'], shared))).toEqual([]);
  });

  test('should leave hidden keys missing from the map as they are', () => {
    const state = showOnlyNodes({ hidden: new Set(['gone']) }, ['A', 'B', 'C', 'D'], graph);

    expect(hiddenKeys(state)).toEqual(['gone']);
  });

  test('should not be changed by syncUserNodes', () => {
    const state = showOnlyNodes(EMPTY_NODE_FILTER_STATE, ['B'], graph, { withNeighbors: true });

    expect(syncUserNodes(state, graph)).toBe(state);
  });
});

describe('syncUserNodes', () => {
  // U1 → A, U1 → C (C는 map이 다시 왔을 때 새로 생긴 호출)
  const before = getNodeGraph([user('U1'), node('A')], [link('U1', 'A')]);
  const after = getNodeGraph(
    [user('U1'), node('A'), node('C')],
    [link('U1', 'A'), link('U1', 'C')],
  );

  test('should show a USER node again when it now calls a visible node', () => {
    const hiddenA = hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], before);
    expect(hiddenKeys(hiddenA)).toEqual(['A', 'U1']);

    expect(hiddenKeys(syncUserNodes(hiddenA, after))).toEqual(['A']);
  });

  test('should hide a USER node when every node it calls is now hidden', () => {
    // U1이 부르는 노드(A)가 모두 숨겨진 map이 오면 U1도 숨긴다.
    const hiddenA = { hidden: new Set(['A']) };

    expect(hiddenKeys(syncUserNodes(hiddenA, before))).toEqual(['A', 'U1']);
  });

  test('should return the same state when nothing changes', () => {
    const hiddenA = hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], before);

    expect(syncUserNodes(hiddenA, before)).toBe(hiddenA);
    expect(syncUserNodes(EMPTY_NODE_FILTER_STATE, after)).toBe(EMPTY_NODE_FILTER_STATE);
  });

  test('should keep the state while the map is loading (empty graph)', () => {
    const hiddenA = hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], before);

    expect(syncUserNodes(hiddenA, getNodeGraph())).toBe(hiddenA);
  });
});

describe('hasHiddenNodeInGraph', () => {
  // U1 → A
  const withU1 = getNodeGraph([user('U1'), node('A')], [link('U1', 'A')]);
  const withoutU1 = getNodeGraph([node('A')], []);
  const withoutA = getNodeGraph([node('B')], []);

  test('should be false when nothing is hidden', () => {
    expect(hasHiddenNodeInGraph(EMPTY_NODE_FILTER_STATE, withU1)).toBe(false);
  });

  test('should be true while a node of the map is hidden', () => {
    const hiddenA = hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], withU1);

    expect(hasHiddenNodeInGraph(hiddenA, withU1)).toBe(true);
    expect(hasHiddenNodeInGraph(hiddenA, withoutU1)).toBe(true);
  });

  test('should not count a hidden USER node that is no longer in the map', () => {
    // A를 숨기면 U1도 숨겨진다 → U1이 없는 map이 온다 → A를 다시 보이게 한다.
    const hiddenA = hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], withU1);
    const shownA = showNodes(syncUserNodes(hiddenA, withoutU1), ['A'], withoutU1);

    expect(hiddenKeys(shownA)).toEqual(['U1']);
    expect(hasHiddenNodeInGraph(shownA, withoutU1)).toBe(false);
  });

  test('should not count a hidden node that is no longer in the map, and count it when it comes back', () => {
    const hiddenA = hideNodes(EMPTY_NODE_FILTER_STATE, ['A'], withoutU1);

    expect(hasHiddenNodeInGraph(hiddenA, withoutA)).toBe(false);
    // 다시 오면 숨겨진 채로 그려지고 필터 중으로 센다.
    expect(isNodeHidden(hiddenA, 'A')).toBe(true);
    expect(hasHiddenNodeInGraph(hiddenA, withoutU1)).toBe(true);
  });
});

describe('isServiceGroupVisible', () => {
  const group = node('B', [node('B^b1'), node('B^b2')]);

  test('should be visible while at least one child is visible', () => {
    const state: NodeFilterState = { hidden: new Set(['B^b1']) };

    expect(isServiceGroupVisible(state, group)).toBe(true);
  });

  test('should be hidden when every child is hidden', () => {
    const state: NodeFilterState = { hidden: new Set(['B^b1', 'B^b2']) };

    expect(isServiceGroupVisible(state, group)).toBe(false);
  });
});

describe('getHiddenElementIds', () => {
  const b1 = node('B^b1');
  const b2 = node('B^b2');
  const nodes = [node('A'), node('C'), node('B', [b1, b2])];
  const links = [
    link('A', 'C'),
    link('A', 'B', [link('A', 'B^b1'), link('A', 'B^b2')]),
    link('C', 'B', [link('C', 'B^b1')]),
  ];

  test('should return nothing when nothing is hidden', () => {
    const view = expandServiceGroups(nodes, links, new Set());

    expect(getHiddenElementIds(EMPTY_NODE_FILTER_STATE, view)).toEqual([]);
  });

  test('should keep a collapsed group while one of its children is visible', () => {
    const view = expandServiceGroups(nodes, links, new Set());
    const state: NodeFilterState = { hidden: new Set(['B^b1']) };

    // C→B에는 C→b1뿐이라 숨기고, A→B에는 A→b2가 남아 있어 그대로 둔다. group 노드 B도 남는다.
    // 숨긴 자식의 key는 그래프가 group의 개수를 세도록 그대로 넘긴다.
    expect(getHiddenElementIds(state, view).sort()).toEqual(['B^b1', 'C~B']);
  });

  test('should hide a collapsed group when every child is hidden', () => {
    const view = expandServiceGroups(nodes, links, new Set());
    const state: NodeFilterState = { hidden: new Set(['B^b1', 'B^b2']) };

    expect(getHiddenElementIds(state, view).sort()).toEqual(['A~B', 'B', 'B^b1', 'B^b2', 'C~B']);
  });

  test('should hide the children and the box of an expanded group', () => {
    const view = expandServiceGroups(nodes, links, new Set(['B']));
    const state: NodeFilterState = { hidden: new Set(['B^b1', 'B^b2']) };

    expect(getHiddenElementIds(state, view).sort()).toEqual(
      ['B^b1', 'B^b2', getExpandedServiceGroupId('B')].sort(),
    );
  });

  test('should pass node keys through so the graph can hide the merged node', () => {
    const view = expandServiceGroups(nodes, links, new Set());
    const state: NodeFilterState = { hidden: new Set(['C']) };

    expect(getHiddenElementIds(state, view)).toContain('C');
  });
});

describe('getMergedLeafKeys / getVisibleMergedKeys', () => {
  // 단일 → 다중 merge처럼 묶음 안에 또 묶음이 들어갈 수 있다.
  const members = [{ id: 'DB1' }, { id: 'inner', nodes: [{ id: 'DB2' }, { id: 'DB3' }] }];

  test('should list the innermost nodes of a merged node', () => {
    expect(getMergedLeafKeys(members)).toEqual(['DB1', 'DB2', 'DB3']);
  });

  test('should leave out hidden nodes', () => {
    const state: NodeFilterState = { hidden: new Set(['DB2']) };

    expect(getVisibleMergedKeys(state, members)).toEqual(['DB1', 'DB3']);
  });
});

describe('getVisibleLinkStatistics', () => {
  const groupLink = link(
    'A',
    'B',
    [link('A', 'B^b1', undefined, 30, 100), link('A', 'B^b2', undefined, 10, 200)],
    40,
    125,
  );

  test('should keep the response values when nothing inside is hidden', () => {
    expect(getVisibleLinkStatistics(EMPTY_NODE_FILTER_STATE, groupLink)).toBeUndefined();
  });

  test('should leave out the links to hidden nodes', () => {
    const state: NodeFilterState = { hidden: new Set(['B^b2']) };

    expect(getVisibleLinkStatistics(state, groupLink)).toEqual({
      totalCount: 30,
      avgResponseTime: 100,
    });
  });
});
