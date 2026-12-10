import { TraceViewerData } from '@pinpoint-fe/ui/src/constants';
import { FlameNodeType } from './FlameNode';

export interface FlameNodeFlows {
  prev: string[];
  selected?: string;
  next: string[];
}

export interface FlameArrowNodes<T> {
  prev: FlameNodeType<T>[];
  selected?: FlameNodeType<T>;
  next: FlameNodeType<T>[];
}

/**
 * 선택한 노드와, 그 노드로 들어오는(prev) / 나가는(next) 비동기 화살표의 반대편 노드를 찾는다.
 * 화면 없이 단위 테스트할 수 있도록 FlameGraph 컴포넌트에서 분리한 순수 계산 로직이다.
 *
 * - 모든 그룹의 모든 노드를 끝까지 훑는다. 화살표의 반대편 노드가 어느 깊이, 몇 번째 자식에 있어도 찾는다.
 * - 선택한 노드가 그려져 있지 않으면 화살표의 시작점을 정할 수 없으므로 아무것도 그리지 않는다.
 */
export const findFlameArrowNodes = <T>(
  groups: FlameNodeType<T>[][],
  nodeFlows?: FlameNodeFlows,
): FlameArrowNodes<T> => {
  const empty: FlameArrowNodes<T> = { prev: [], selected: undefined, next: [] };
  if (!nodeFlows?.selected || (nodeFlows.prev.length === 0 && nodeFlows.next.length === 0)) {
    return empty;
  }

  const prevIds = new Set(nodeFlows.prev);
  const nextIds = new Set(nodeFlows.next);
  const result: FlameArrowNodes<T> = { prev: [], selected: undefined, next: [] };

  const visit = (node: FlameNodeType<T>) => {
    const id = (node.detail as TraceViewerData.TraceEvent | undefined)?.args?.id;

    if (id) {
      if (id === nodeFlows.selected) {
        result.selected = node;
      } else if (prevIds.has(id)) {
        result.prev.push(node);
      } else if (nextIds.has(id)) {
        result.next.push(node);
      }
    }

    (node.children || []).forEach(visit);
  };

  groups.forEach((group) => group.forEach(visit));

  return result.selected ? result : empty;
};
