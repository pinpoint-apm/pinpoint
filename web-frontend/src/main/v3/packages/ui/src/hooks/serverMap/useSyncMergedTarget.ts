import { useAtom } from 'jotai';
import { MergeInfo } from '@pinpoint-fe/server-map';
import { CurrentTarget, serverMapCurrentTargetAtom } from '@pinpoint-fe/ui/src/atoms';

const isSameMembers = (prev: { id: string }[] = [], next: { id: string }[] = []) =>
  prev.length === next.length && next.every(({ id }) => prev.some((member) => member.id === id));

/**
 * 고른 묶음(자동 merge)의 구성원을 지금 map의 것으로 바꾼 선택. 바꿀 것이 없으면 undefined다.
 * 묶음의 목록에서 노드 하나를 고른 상태면(id가 그 노드의 것) 그 노드가 들어 있는 묶음을 찾는다.
 */
const getSyncedTarget = (
  target: CurrentTarget | undefined,
  { nodes: mergedNodes, edges: mergedEdges }: MergeInfo,
): CurrentTarget | undefined => {
  if (target?.nodes) {
    const merged = mergedNodes.find(
      ({ id, nodes }) => id === target.id || nodes?.some((node) => node.id === target.id),
    );
    if (!merged || isSameMembers(target.nodes, merged.nodes)) {
      return undefined;
    }
    return {
      ...target,
      nodes: merged.nodes,
      applicationName: merged.id === target.id ? merged.label : target.applicationName,
    };
  }
  if (target?.edges) {
    const merged = mergedEdges.find(
      ({ id, edges }) => id === target.id || edges?.some((edge) => edge.target === target.id),
    );
    return !merged || isSameMembers(target.edges, merged.edges)
      ? undefined
      : { ...target, edges: merged.edges };
  }
  return undefined;
};

/**
 * 실시간 보기에서 map이 갱신되면 고른 묶음의 구성원도 따라 바꾸는 함수. 선택은 클릭한 순간의 구성원을
 * 담고 있어, 그대로 두면 우측 패널의 개수와 목록이 map의 묶음 노드와 달라진다.
 */
export const useSyncMergedTarget = () => {
  const [target, setTarget] = useAtom(serverMapCurrentTargetAtom);

  return (mergeInfo: MergeInfo) => {
    const synced = getSyncedTarget(target, mergeInfo);
    if (synced) {
      setTarget(synced);
    }
  };
};
