import cytoscape from 'cytoscape';
import partition from 'lodash/partition';
import { Node, Edge, MergedNode, MergedEdge, MergeInfo } from '../types';
import { getNodeSVGString } from '../ui/template/node';
import { ServerMapProps } from '../ui';
type GroupBySource = { [key: string]: string[] };

export const getMergedData = (
  data: { nodes: Node[]; edges: Edge[] },
  renderNode?: ServerMapProps['renderNode'],
) => {
  const { edges, nodes } = data;
  const mergedTypes = new Set<string>();
  const targetNodeIds = edges.map((edge) => edge.target);

  // [ t1, t1, t1, t2, t2, t3, t3, t3, t3, t4, t5 ]
  const leafNodesIds = targetNodeIds.filter((id) => {
    return !edges.some((edge) => edge.source === id);
  });

  // 부모(compound) 안의 노드는 합치지 않는다. 합친 노드는 부모 하나에 속할 수 없어 상자 밖으로 빠진다.
  const shouldMergeNodeIds = leafNodesIds.filter((id) => {
    const node = nodes.find((node) => id === node.id);
    return !node?.parent && !node?.shouldNotMerge?.();
  });

  // { t1: 3, t2: 2, t3: 4, t4: 1, t5: 1 }
  const targetIdAndCount = shouldMergeNodeIds.reduce<{ [key: string]: number }>((prev, curr) => {
    if (prev[curr]) {
      return { ...prev, [curr]: prev[curr] + 1 };
    } else {
      return { ...prev, [curr]: 1 };
    }
  }, {});

  // { single: [t4, t5], multi: [t1, t2, t3] }
  const groupByTargetCount = Object.entries(targetIdAndCount).reduce<{
    single: string[];
    multi: string[];
  }>(
    (prev, [key, count]) => {
      const arr = { ...prev };
      if (count > 1) {
        arr.multi.push(key);
      } else {
        arr.single.push(key);
      }
      return arr;
    },
    { single: [], multi: [] },
  );

  // { source1: [t4, t5], source2: [t1, t2], source: [t3]}
  const groupBySourceOnSingle = groupByTargetCount.single.reduce<{ [key: string]: string[] }>(
    (prev, curr) => {
      const { source } = edges.find((edge) => edge.target === curr)!;

      if (prev[source]) {
        prev[source].push(curr);
      } else {
        prev[source] = [curr];
      }
      return prev;
    },
    {},
  );

  // { source1: [t4, t5], source2: [t1, t2], source: [t3]}
  const groupBySourceOnMulti = groupByTargetCount.multi.reduce<{ [key: string]: string[] }>(
    (prev, curr) => {
      const sourcesKey = edges
        .filter((edge) => edge.target === curr)
        .map((edge) => edge.source)
        .sort()
        .toString();

      if (prev[sourcesKey]) {
        prev[sourcesKey].push(curr);
      } else {
        prev[sourcesKey] = [curr];
      }
      return prev;
    },
    {},
  );

  // { source1: { type1: [t4, t5] }, source2: { type:2 [t1]} ...}
  const getGroupByType = (groupBySource: GroupBySource) =>
    Object.entries(groupBySource).reduce<{ [key: string]: { [key: string]: string[] } }>(
      (prev, [source, targetIds]) => {
        const result = { ...prev };

        targetIds.forEach((id) => {
          const node = nodes.find((node) => node.id === id);

          if (result[source]) {
            if (node?.type && result[source][node.type]) {
              result[source][node.type].push(id);
            } else if (node?.type) {
              result[source][node.type] = [id];
            }
          } else {
            if (node?.type) {
              result[source] = {};
              result[source][node.type] = [id];
            }
          }
        });
        return result;
      },
      {},
    );

  const groupByTypeOnSingle = getGroupByType(groupBySourceOnSingle);
  const groupByTypeOnMulti = getGroupByType(groupBySourceOnMulti);

  const mergeSingleNodes = () => {
    // Node edges
    let mergedNodes: MergedNode[] = [...nodes];
    let mergedEdges: MergedEdge[] = [...edges];

    Object.entries(groupByTypeOnSingle).forEach(([source, typeAndTargetIds]) => {
      Object.entries(typeAndTargetIds).forEach(([type, targetIds]) => {
        if (targetIds.length > 1) {
          mergedTypes.add(type);

          const id = `${source}_MergeSingleNodesByServerMap^${type}`;
          const imgPath = mergedNodes.find((node) => node.id === targetIds[0])?.imgPath;

          const [notToMergeNodes, toMergeNodes] = partition(
            mergedNodes,
            (node) => !targetIds.includes(node.id),
          );

          mergedNodes = [
            ...notToMergeNodes,
            {
              id,
              imgPath,
              type,
              label: `total: ${targetIds.length}`,
              nodes: toMergeNodes,
            },
          ];

          const [notToMergeEdge, toMergeEdge] = partition(
            mergedEdges,
            (edge) => !targetIds.includes(edge.target),
          );
          mergedEdges = [
            ...notToMergeEdge,
            {
              source,
              target: id,
              id: `${source}~${id}`,
              edges: toMergeEdge,
            },
          ];
        }
      });
    });

    return {
      nodes: mergedNodes,
      edges: mergedEdges,
    };
  };

  const mergedData = mergeSingleNodes();

  const mergeMultieNodes = () => {
    // Node edges
    let mergedNodes: MergedNode[] = [...mergedData.nodes];
    let mergedEdges: MergedEdge[] = [...mergedData.edges];

    Object.entries(groupByTypeOnMulti).forEach(([source, typeAndTargetIds]) => {
      Object.entries(typeAndTargetIds).forEach(([type, targetIds]) => {
        if (targetIds.length > 1) {
          mergedTypes.add(type);

          const id = `${source}_MergeMultiNodesByServerMap^${type}`;
          const imgPath = mergedNodes.find((node) => node.id === targetIds[0])?.imgPath;
          const [notToMergeNodes, toMergeNodes] = partition(
            mergedNodes,
            (node) => !targetIds.includes(node.id),
          );
          mergedNodes = [
            ...notToMergeNodes,
            {
              id,
              imgPath,
              type,
              label: `total: ${targetIds.length}`,
              nodes: toMergeNodes,
            },
          ];

          const sources = source.split(',');
          //[
          //   e1,e2,e3, => e10 (same source)
          //   e4,e5,e6, => e11 (same source)
          //   e7,e8,e9 => e12 (same source)
          // ]
          const [notToMergeEdge, toMergeEdge] = partition(
            mergedEdges,
            (edge) => !(sources.includes(edge.source) && targetIds.includes(edge.target)),
          );
          const newEdges = toMergeEdge.reduce<{ [key: string]: MergedEdge }>((prev, curr, _i) => {
            if (prev[curr.source]) {
              prev[curr.source].edges!.push(curr);
            } else {
              prev[curr.source] = {
                target: id,
                source: curr.source,
                id: `${curr.source}~${id}`,
                edges: [curr],
              };
            }
            return { ...prev };
          }, {});

          mergedEdges = [...notToMergeEdge, ...Object.values(newEdges)];
        }
      });
    });

    return {
      nodes: mergedNodes,
      edges: mergedEdges,
    };
  };

  const finalData = mergeMultieNodes();

  return {
    nodes: [
      ...finalData.nodes.map((node) => {
        const nodeSVGString = getNodeSVGString(node, renderNode);
        const imgArr = node?.imgPath ? [node.imgPath, nodeSVGString] : [nodeSVGString];
        // 선택 시 하이라이트 이미지는 서비스 그룹 노드(subNodesCount)에만 필요하다.
        // 일반 노드는 생성하지 않아(undefined) 불필요한 메모리 사용과 이미지 교체를 막는다.
        const imgArrHighlight =
          node?.subNodesCount !== undefined
            ? node?.imgPath
              ? [node.imgPath, getNodeSVGString(node, renderNode, true)]
              : [getNodeSVGString(node, renderNode, true)]
            : undefined;
        return {
          data: {
            ...node,
            imgArr,
            imgArrHighlight,
          },
        };
      }),
    ],
    edges: [
      ...finalData.edges.map((edge) => ({
        data: {
          ...edge,
        },
      })),
    ],
    mergeInfo: {
      types: Array.from(mergedTypes),
      nodes: finalData.nodes.filter((node) => node.nodes),
      edges: finalData.edges.filter((edge) => edge.edges),
    },
  };
};

/**
 * 이미 그려진 묶음 노드·링크의 구성원을 새 데이터로 바꾼다.
 *
 * 묶음의 id는 구성원이 바뀌어도 같아서 요소가 새로 만들어지지 않는다. 그대로 두면 클릭할 때 넘기는
 * 목록과, 구성원이 모두 숨겨졌는지 보는 것(`applyHiddenElements`)이 처음 그릴 때의 구성원을 본다.
 */
export const syncMergedMembers = (cy: cytoscape.Core, { nodes, edges }: MergeInfo) => {
  nodes.forEach(({ id, label, nodes: members }) => {
    cy.getElementById(id).data({ label, nodes: members });
  });
  edges.forEach(({ id, edges: members }) => {
    cy.getElementById(id).data({ edges: members });
  });
};
