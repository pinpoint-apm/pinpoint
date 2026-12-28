import { GetServerMap } from '@pinpoint-fe/ui/src/constants';
import { getExpandedServiceGroupId, ServiceMapView } from './serviceMap';

/**
 * map 노드 필터(servermap, servicemap)의 상태. 숨긴 노드의 application 단위 key를 담는다.
 *
 * 사용자가 숨긴 노드와, 그것을 따라 숨겨진 USER 노드가 함께 들어 있다. USER는 직접 숨기거나 보이게 할
 * 수 없고, 이어진 노드가 모두 숨겨졌을 때만 숨겨진다. `hideNodes`, `showNodes`가 바꿀 때마다, 그리고
 * map이 다시 와서 연결 관계가 바뀔 때마다(`syncUserNodes`) 다시 정한다.
 *
 * 지금 map에 없는 key도 남겨 둔다. 그 노드가 다시 오면 숨겨진 채 그려진다. 다만 필터 중인지는
 * 지금 map의 노드로만 정한다(`hasHiddenNodeInGraph`).
 *
 * service group은 key를 담지 않는다. group의 체크 여부는 소속 application에서 나온다
 * (하나라도 보이면 체크) — group을 따로 담으면 둘이 어긋날 수 있다.
 */
export interface NodeFilterState {
  hidden: ReadonlySet<string>;
}

export const EMPTY_NODE_FILTER_STATE: NodeFilterState = {
  hidden: new Set(),
};

/**
 * 숨김을 정하는 데 쓰는 map의 모양.
 *
 * - `adjacency`: application 단위 노드 key → 링크로 이어진 노드 key
 * - `userKeys`: USER 노드의 key
 */
export interface NodeGraph {
  adjacency: ReadonlyMap<string, ReadonlySet<string>>;
  userKeys: ReadonlySet<string>;
}

export const isNodeHidden = (state: NodeFilterState, key: string) => state.hidden.has(key);

/**
 * 응답을 application 단위의 연결 관계로 편다.
 *
 * 접힌 service group은 그래프에 노드 하나로 그려지지만 숨김은 소속 application 단위로 정한다. 그래서
 * group 노드는 `subNodes`로, group 링크는 `subLinks`로 바꿔 넣는다(group 안쪽끼리의 링크도
 * group 링크의 `subLinks`에 있다). 어느 group이 펼쳐져 있는지와 무관하게 같은 결과가 나온다.
 */
export const getNodeGraph = (
  nodes: GetServerMap.NodeData[] = [],
  links: GetServerMap.LinkData[] = [],
): NodeGraph => {
  const adjacency = new Map<string, Set<string>>();
  const userKeys = new Set<string>();
  const addNode = (key: string) => {
    if (!adjacency.has(key)) {
      adjacency.set(key, new Set());
    }
  };

  nodes
    .flatMap((node) => (Array.isArray(node.subNodes) ? node.subNodes : [node]))
    .forEach((node) => {
      addNode(node.key);
      if (node.serviceType === 'USER') {
        userKeys.add(node.key);
      }
    });

  links
    .flatMap((link) => (Array.isArray(link.subLinks) ? link.subLinks : [link]))
    .forEach(({ from, to }) => {
      addNode(from);
      addNode(to);
      adjacency.get(from)!.add(to);
      adjacency.get(to)!.add(from);
    });

  return { adjacency, userKeys };
};

/** USER 노드는 이어진 노드가 모두 숨겨졌을 때만 숨긴다. 사용자가 고른 숨김(USER 아닌 노드)으로 다시 정한다. */
const withUserNodes = (hidden: Set<string>, { adjacency, userKeys }: NodeGraph) => {
  userKeys.forEach((key) => hidden.delete(key));
  userKeys.forEach((key) => {
    const neighbors = [...(adjacency.get(key) ?? [])].filter((neighbor) => neighbor !== key);
    if (neighbors.length > 0 && neighbors.every((neighbor) => hidden.has(neighbor))) {
      hidden.add(key);
    }
  });
  return hidden;
};

/**
 * 지금 map의 연결 관계로 USER 노드의 숨김을 다시 정한다. map이 다시 올 때(실시간 갱신, 시간 범위 변경)
 * 부른다 — 숨길 때의 연결만 보고 정해 두면, 그 뒤 USER가 보이는 노드를 새로 호출해도 숨겨진 채 남는다.
 * USER 노드는 체크박스로 바꿀 수 없어 사용자가 직접 되돌릴 방법도 없다.
 *
 * 바뀐 것이 없으면 받은 상태를 그대로 돌려준다(부르는 쪽이 같은 값으로 다시 저장하지 않게).
 */
export const syncUserNodes = (state: NodeFilterState, graph: NodeGraph): NodeFilterState => {
  if (state.hidden.size === 0) {
    return state;
  }
  const hidden = withUserNodes(new Set(state.hidden), graph);
  const isSame =
    hidden.size === state.hidden.size && [...hidden].every((key) => state.hidden.has(key));
  return isSame ? state : { hidden };
};

/**
 * 노드들을 숨긴다(사용자가 체크를 풂).
 *
 * 숨긴 노드하고만 이어진 USER 노드도 함께 숨긴다. 그 밖의 노드는 건드리지 않는다 — 이어진 선이 모두
 * 숨겨져 혼자 남는 노드가 생겨도 그대로 보인다. USER 노드는 직접 숨길 수 없어 `keys`에 있어도 무시한다.
 * 자동 merge로 묶음 노드 안에 들어간 노드도 다른 노드와 같다. 일부만 숨길 수 있다(`getVisibleMergedKeys`).
 */
export const hideNodes = (
  state: NodeFilterState,
  keys: string[],
  graph: NodeGraph,
): NodeFilterState => {
  const targets = keys.filter((key) => !graph.userKeys.has(key) && !isNodeHidden(state, key));
  if (targets.length === 0) {
    return state;
  }

  const hidden = new Set(state.hidden);
  targets.forEach((key) => hidden.add(key));
  return { hidden: withUserNodes(hidden, graph) };
};

/**
 * 노드들을 다시 보이게 한다(사용자가 체크함).
 *
 * 그 노드를 따라 숨겨졌던 USER 노드도 함께 돌아온다. 그 밖의 노드는 건드리지 않는다.
 * USER 노드는 직접 보이게 할 수 없어 `keys`에 있어도 무시한다.
 */
export const showNodes = (
  state: NodeFilterState,
  keys: string[],
  graph: NodeGraph,
): NodeFilterState => {
  const targets = keys.filter((key) => !graph.userKeys.has(key) && isNodeHidden(state, key));
  if (targets.length === 0) {
    return state;
  }

  const hidden = new Set(state.hidden);
  targets.forEach((key) => hidden.delete(key));
  return { hidden: withUserNodes(hidden, graph) };
};

/**
 * 주어진 노드만 보이게 하고 지금 map의 나머지는 숨긴다. `withNeighbors`면 바로 이어진 노드도 남긴다.
 * 이전에 숨겼던 노드라도 남길 대상이면 다시 보인다.
 *
 * USER 노드는 여기서도 직접 정하지 않는다. 보이는 노드를 호출하는 USER는 함께 보인다. `keys`에 USER가
 * 있는데 이어진 노드가 `keys`에 하나도 없으면 이어진 노드를 남긴다 — USER는 이어진 노드가 보여야만
 * 보이므로, 그러지 않으면 USER만 골랐을 때 map이 텅 빈다. 하나라도 있으면 USER는 이미 보이므로 고르지
 * 않은 노드를 더하지 않는다.
 *
 * 지금 map에 없는 숨긴 key는 그대로 둔다. 결과가 같아도 언제나 새 상태를 돌려준다 — 부르는 쪽이
 * 상태가 바뀔 때 화면을 보이는 노드에 맞추므로, 같은 것을 다시 골라도 맞춰져야 한다.
 */
export const showOnlyNodes = (
  state: NodeFilterState,
  keys: string[],
  graph: NodeGraph,
  { withNeighbors = false }: { withNeighbors?: boolean } = {},
): NodeFilterState => {
  const selected = new Set(keys);
  const visible = new Set(keys);
  const isUserWithoutSelectedNeighbor = (key: string) =>
    graph.userKeys.has(key) &&
    ![...(graph.adjacency.get(key) ?? [])].some((neighbor) => selected.has(neighbor));
  keys
    .filter((key) => withNeighbors || isUserWithoutSelectedNeighbor(key))
    .forEach((key) => graph.adjacency.get(key)?.forEach((neighbor) => visible.add(neighbor)));

  const hidden = new Set(state.hidden);
  graph.adjacency.forEach((_, key) => {
    if (visible.has(key)) {
      hidden.delete(key);
    } else {
      hidden.add(key);
    }
  });
  return { hidden: withUserNodes(hidden, graph) };
};

/**
 * 지금 map에 숨긴 노드가 있는가. 목록의 All 체크와 필터 표시(빨간 점)는 이것으로 정한다.
 *
 * 지금 map에 없는 key는 세지 않는다 — 목록에 없는 노드 때문에 목록이 모두 체크인데도 필터 중으로
 * 보이면 사용자는 무엇이 숨겨졌는지 알 수 없다. 그 key는 `hidden`에 남아 있어 노드가 다시 오면
 * 숨겨진 채 그려지고, 그때 다시 센다. USER는 세지 않는다 — 숨겨진 USER는 이어진 노드가 모두 숨겨진
 * 것이라 그 노드에서 이미 세어진다.
 */
export const hasHiddenNodeInGraph = (state: NodeFilterState, graph: NodeGraph) =>
  state.hidden.size > 0 &&
  [...graph.adjacency.keys()].some((key) => !graph.userKeys.has(key) && isNodeHidden(state, key));

/** service group의 체크 여부. 소속 application 중 하나라도 보이면 체크다. */
export const isServiceGroupVisible = (state: NodeFilterState, group: GetServerMap.NodeData) =>
  (group.subNodes ?? []).some((subNode) => !isNodeHidden(state, subNode.key));

/**
 * 지금 그려진 그래프(`expandServiceGroups`의 결과)에서 숨길 요소의 id.
 *
 * - 숨긴 application의 key는 모두 넘긴다. 그래프에 그려진 노드면 숨기고, 그려지지 않은 것(접힌 group의
 *   자식, 자동 merge로 묶음 노드 안에 들어간 노드)은 그래프가 묶음 노드의 개수·숨김을 정하는 데 쓴다
 *   (`ServerMap`의 `hiddenIds`).
 * - 접힌 group 노드, 펼친 group 상자: 소속 application이 모두 숨겨졌을 때만 숨긴다.
 * - group 링크(`subLinks` 보유): 안의 링크가 모두 숨긴 노드에 닿을 때만 숨긴다. 일부만 닿으면
 *   다른 링크가 아직 보이는 것이므로 남긴다.
 * - 평범한 링크는 끝이 숨겨지면 그래프가 알아서 숨긴다.
 */
export const getHiddenElementIds = (state: NodeFilterState, mapView: ServiceMapView): string[] => {
  const isHidden = (key: string) => isNodeHidden(state, key);
  if (state.hidden.size === 0) {
    return [];
  }
  const isGroupHidden = (group: GetServerMap.NodeData) =>
    (group.subNodes?.length ?? 0) > 0 && !isServiceGroupVisible(state, group);

  const groupIds = mapView.nodes
    .filter((node) => Array.isArray(node.subNodes) && isGroupHidden(node))
    .map(({ key }) => key);
  const boxIds = mapView.expandedGroups
    .filter(({ group }) => isGroupHidden(group))
    .map(({ group }) => getExpandedServiceGroupId(group.key));
  const linkIds = mapView.links
    .filter(
      (link) =>
        Array.isArray(link.subLinks) &&
        link.subLinks.length > 0 &&
        link.subLinks.every(({ from, to }) => isHidden(from) || isHidden(to)),
    )
    .map(({ key }) => key);

  return [...state.hidden, ...groupIds, ...boxIds, ...linkIds];
};

/**
 * group 링크(`subLinks` 보유)에서 숨긴 application에 닿는 안쪽 링크를 뺀 호출 수와 평균 응답시간.
 * 뺄 것이 없으면 undefined — 응답의 값을 그대로 쓴다. 평균은 남은 링크의 호출 수로 가중한다.
 */
export const getVisibleLinkStatistics = (
  state: NodeFilterState,
  link: GetServerMap.LinkData,
): { totalCount: number; avgResponseTime: number } | undefined => {
  const subLinks = link.subLinks ?? [];
  const visible = subLinks.filter(
    ({ from, to }) => !isNodeHidden(state, from) && !isNodeHidden(state, to),
  );
  if (visible.length === subLinks.length) {
    return undefined;
  }
  const totalCount = visible.reduce((sum, { totalCount }) => sum + totalCount, 0);
  const weightedSum = visible.reduce(
    (sum, sub) => sum + sub.totalCount * (sub.responseStatistics?.Avg ?? 0),
    0,
  );
  return {
    totalCount,
    avgResponseTime: totalCount > 0 ? Math.round(weightedSum / totalCount) : 0,
  };
};

/** 자동 merge로 묶음 노드 안에 들어간 노드. `@pinpoint-fe/server-map`의 `MergedNode`와 같은 모양이다. */
interface MergedMember {
  id: string;
  nodes?: MergedMember[];
}

/** 묶음 노드 안의 노드 key. 묶음이 다시 묶일 수 있어(단일 → 다중 merge) 가장 안쪽까지 내려간다. */
export const getMergedLeafKeys = (nodes: MergedMember[] = []): string[] =>
  nodes.flatMap((node) => (node.nodes?.length ? getMergedLeafKeys(node.nodes) : [node.id]));

/**
 * 묶음 노드 안에서 보이는 노드의 key. 묶음 노드는 일부만 숨길 수 있다 — 그래프는 묶음 노드를 그 자리에
 * 그대로 두고(다시 묶으면 다른 노드의 위치가 바뀐다) 개수·합계·목록에서만 숨긴 노드를 뺀다.
 */
export const getVisibleMergedKeys = (state: NodeFilterState, nodes: MergedMember[] = []) =>
  getMergedLeafKeys(nodes).filter((key) => !isNodeHidden(state, key));
