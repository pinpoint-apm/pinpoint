import cytoscape from 'cytoscape';
import { MergedNode, Node } from '../types';
import { ServerMapProps } from '../ui';
import { getNodeSVGString } from '../ui/template/node';
import { findDrawnElement } from './selection';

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

/** 숨기지 않은 노드. */
export const getVisibleNodes = (cy: cytoscape.Core) => cy.nodes().not(`.${HIDDEN_CLASS}`);

/** 숨긴 노드가 있는데 기준 노드는 보이지 않는가(숨겼거나, 기준 노드가 없는 map). */
export const isBaseNodeOutOfView = (cy: cytoscape.Core, baseNodeId: string) =>
  cy.nodes(`.${HIDDEN_CLASS}`).nonempty() &&
  cy.getElementById(baseNodeId).not(`.${HIDDEN_CLASS}`).empty();

/**
 * 선택된 요소 중 보이는 것(노드 먼저, 없으면 링크). 숨겨도 cytoscape의 선택은 남아 있어, 그대로 쓰면
 * 숨긴 자리(빈 화면)로 옮겨 간다.
 */
export const getVisibleSelection = (cy: cytoscape.Core) => {
  const selected = cy.$(':selected').not(`.${HIDDEN_CLASS}`);
  const nodes = selected.nodes();
  return nodes.nonempty() ? nodes.first() : selected.edges().first();
};

/** 지금 하이라이트된 요소의 id를 `cy.scratch`에 담아 두는 키. 그래프 밖에서도 읽을 수 있게 한다. */
export const HIGHLIGHTED_ID_KEY = '_highlightedId';

/**
 * 지금 대상인 요소 중 보이는 것. 바깥에서 정한 선택(`selectedId`), cytoscape의 선택, 하이라이트된 요소
 * 순으로 찾는다.
 *
 * cytoscape의 선택만 보면 안 된다 — 빈 곳을 클릭하면 풀리는데, 조회 대상과 하이라이트는 그대로다.
 */
export const getVisibleTarget = (
  cy: cytoscape.Core,
  selectedId = '',
): cytoscape.CollectionReturnValue => {
  const isVisible = (element: cytoscape.CollectionReturnValue) =>
    element.nonempty() && !element.hasClass(HIDDEN_CLASS);
  const drawn = findDrawnElement(cy, selectedId);
  if (isVisible(drawn)) {
    return drawn;
  }
  const selection = getVisibleSelection(cy) as cytoscape.CollectionReturnValue;
  if (selection.nonempty()) {
    return selection;
  }
  const highlighted = cy.getElementById(cy.scratch(HIGHLIGHTED_ID_KEY) ?? '');
  return isVisible(highlighted) ? highlighted : cy.collection();
};

/** 보이는 노드를 화면에 맞출 때 가장자리에 두는 여백(px) */
const FIT_PADDING = 50;

/**
 * 보이는 노드가 모두 화면에 들어오게 확대/축소하고 옮긴다. 숨긴 노드도 자리는 차지하므로 전체를 맞추면
 * 보이는 노드가 구석에 작게 남는다. 노드의 위치는 바꾸지 않는다.
 *
 * 원래 크기(zoom 1)보다 크게 확대하지는 않는다 — 노드가 한두 개면 화면을 가득 채워 버린다.
 */
export const fitVisibleNodes = (cy: cytoscape.Core) => {
  const nodes = getVisibleNodes(cy);
  if (nodes.empty()) {
    return;
  }
  cy.fit(nodes, FIT_PADDING);
  if (cy.zoom() > 1) {
    cy.zoom(1);
    cy.center(nodes);
  }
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
