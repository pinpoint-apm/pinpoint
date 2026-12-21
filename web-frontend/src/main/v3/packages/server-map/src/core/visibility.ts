import cytoscape from 'cytoscape';
import { MergedNode, Node } from '../types';
import { ServerMapProps } from '../ui';
import { getNodeSVGString } from '../ui/template/node';

/**
 * 숨긴 요소에 붙이는 클래스. 스타일은 `visibility: hidden`이다(`theme-helper`).
 *
 * `display: none`이 아닌 이유: display가 none인 노드는 배치(dagre)에서 크기가 1x1로 계산되어 다른 노드가
 * 움직인다. `visibility: hidden`은 크기를 그대로 둔 채 그리지도, 클릭되지도 않는다.
 */
export const HIDDEN_CLASS = 'hidden';

// 묶음 노드 안의 노드 id. 묶음이 다시 묶일 수 있어(단일 → 다중 merge) 가장 안쪽까지 내려간다.
const getMergedLeafIds = (nodes?: MergedNode[]): string[] =>
  Array.isArray(nodes)
    ? nodes.flatMap((node) => (node.nodes?.length ? getMergedLeafIds(node.nodes) : [node.id]))
    : [];

/**
 * 주어진 id의 노드·링크를 숨기고 나머지는 다시 보이게 한다. 숨긴 노드에 닿는 링크는 목록에 없어도
 * 숨긴다 — 남겨 두면 허공을 가리키는 선이 된다. 자동 merge로 묶인 노드는 안의 노드가 모두 목록에 있을
 * 때 숨긴다.
 *
 * 요소를 지우지 않고 클래스만 바꾸므로 그래프와 배치는 그대로다. 데이터가 올 때마다 새로 그려진 요소가
 * 생기므로 그때마다 다시 부른다.
 */
export const applyHiddenElements = (cy: cytoscape.Core, hiddenIds: string[] = []) => {
  cy.elements(`.${HIDDEN_CLASS}`).removeClass(HIDDEN_CLASS);
  if (hiddenIds.length === 0) {
    return;
  }
  const ids = new Set(hiddenIds);
  const hiddenNodes = cy.nodes().filter((node) => {
    if (ids.has(node.id())) {
      return true;
    }
    // 묶음 노드는 그것을 그린 쪽이 모르는 id다. 안의 노드가 모두 목록에 있으면 숨긴다.
    const memberIds = getMergedLeafIds(node.data('nodes'));
    return memberIds.length > 0 && memberIds.every((id) => ids.has(id));
  });
  hiddenNodes.addClass(HIDDEN_CLASS);
  hiddenNodes.connectedEdges().addClass(HIDDEN_CLASS);
  cy.edges()
    .filter((edge) => ids.has(edge.id()))
    .addClass(HIDDEN_CLASS);
};

/**
 * service group 노드(`subNodesCount`를 가진 노드)의 그림을 지금 데이터로 다시 입힌다. 숨긴 자식이 있으면
 * 개수에서 빼고 그린다. 개수는 그림(SVG) 안에 있어 데이터로 다시 넘기면 배치가 다시 돌아 보던 자리를
 * 잃는다 — 그래서 여기서 그림만 바꾼다.
 *
 * 그림은 `cy.data`에 둔 `imgArr`/`imgArrHighlight`이고, group 노드는 인라인 스타일로 입혀진다
 * (`ServerMap`의 `resetNodeImages`). 인라인 스타일은 스타일시트보다 우선하므로, 데이터가 와서 `cy.data`가
 * 바뀌어도 누군가 다시 입히기 전까지는 옛 그림(개수·상태)이 남는다. 그래서 개수가 그대로여도 매번 입힌다.
 *
 * 하이라이트된 노드(하이라이트된 링크라면 그 양 끝)는 하이라이트 그림으로 입힌다.
 */
export const applyHiddenMemberCounts = (
  cy: cytoscape.Core,
  hiddenIds: string[] = [],
  renderNode?: ServerMapProps['renderNode'],
  highlightedId?: string,
) => {
  const ids = new Set(hiddenIds);
  const highlightedNodeIds = new Set<string>();
  if (highlightedId) {
    const highlighted = cy.getElementById(highlightedId);
    (highlighted.isEdge() ? highlighted.connectedNodes() : highlighted).forEach((node) => {
      highlightedNodeIds.add(node.id());
    });
  }

  cy.nodes().forEach((node) => {
    const entry = cy.data(node.id());
    const data = entry?.data as
      | (Node & { imgArr?: string[]; imgArrHighlight?: string[]; visibleSubNodesCount?: number })
      | undefined;
    if (!data || data.subNodesCount === undefined) {
      return;
    }
    const count = Array.isArray(data.memberIds)
      ? data.memberIds.filter((id) => !ids.has(id)).length
      : data.subNodesCount;
    // 지금 그림에 그려진 개수. 다시 그린 적이 없으면 데이터의 개수다.
    if (count !== (data.visibleSubNodesCount ?? data.subNodesCount)) {
      const shown = { ...data, subNodesCount: count };
      const withImage = (svg: string) => (data.imgPath ? [data.imgPath, svg] : [svg]);
      entry.data = {
        ...data,
        imgArr: withImage(getNodeSVGString(shown, renderNode)),
        imgArrHighlight: withImage(getNodeSVGString(shown, renderNode, true)),
        visibleSubNodesCount: count,
      };
    }
    const { imgArr, imgArrHighlight } = entry.data;
    const image = highlightedNodeIds.has(node.id()) ? (imgArrHighlight ?? imgArr) : imgArr;
    if (image) {
      node.style('background-image', image);
    }
  });
};
