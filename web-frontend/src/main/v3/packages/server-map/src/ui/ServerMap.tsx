import React from 'react';
import cytoscape, { InputEventObject } from 'cytoscape';
import dagre, { DagreLayoutOptions } from 'cytoscape-dagre';

import { Node, Edge, MergedNode, MergedEdge, MergeInfo } from '../types';
import { getMergedData, syncMergedMembers } from '../core/merge';
import { syncEdges } from '../core/edge';
import {
  applyHiddenElements,
  applyHiddenMemberCounts,
  fitVisibleNodes,
  getVisibleNodes,
  HIDDEN_CLASS,
  HIGHLIGHTED_ID_KEY,
  isBaseNodeOutOfView,
} from '../core/visibility';
import { findDrawnElement, getHighlightTarget } from '../core/selection';
import {
  placeGroupChanges,
  releaseRemovedGroups,
  ShiftRecord,
  snapshotNodes,
} from '../core/anchor';
import { getServerMapStyle, getTheme } from '../constants/style/theme-helper';
import { GraphStyle, ServerMapTheme } from '../constants/style/theme';
import keyBy from 'lodash/keyBy';

cytoscape.use(dagre);

type ClickEventHandler<T> = (param: {
  data?: T;
  eventType: 'right' | 'left' | 'programmatic' | 'hover';
  position: Partial<cytoscape.Position>;
  target?: cytoscape.CollectionReturnValue;
  isLeftNode?: boolean;
}) => void;

export interface ServerMapProps extends Pick<
  React.HTMLProps<HTMLDivElement>,
  'className' | 'style'
> {
  data: {
    nodes: Node[];
    edges: Edge[];
  };
  baseNodeId: string;
  customTheme?: ServerMapTheme;
  forceLayoutUpdate?: boolean;
  onHoverNode?: ClickEventHandler<MergedNode>;
  onClickNode?: ClickEventHandler<MergedNode>;
  onDoubleClickNode?: ClickEventHandler<MergedNode>;
  /**
   * 노드를 한 번만 클릭했을 때. `onClickNode`와 달리 더블클릭의 일부인 클릭에서는 불리지 않는다.
   * 두 번째 클릭을 기다리느라 `onClickNode`보다 조금(cytoscape `multiClickDebounceTime`) 늦다.
   */
  onSingleClickNode?: ClickEventHandler<MergedNode>;
  /**
   * 바깥에서 정한 선택(노드 또는 링크의 id). 바뀌면 그 요소를 하이라이트한다.
   *
   * 그래프를 클릭하지 않고 고른 경우(묶음 노드의 자식 목록 팝업 등)에도 선택을 기억해 두기 위한
   * 것이다. 그 요소가 그래프에 없으면 그것을 대신 그리고 있는 요소(`memberIds`)를 하이라이트한다.
   */
  selectedId?: string;
  onClickEdge?: ClickEventHandler<MergedEdge>;
  onClickBackground?: ClickEventHandler<object>;
  onDataMerged?: (mergeInfo: MergeInfo) => void;
  renderNodeLabel?: (node: MergedNode) => string | undefined;
  renderEdgeLabel?: (edge: MergedEdge) => string | undefined;
  renderNode?: (
    node: MergedNode,
    transactionStatusSVGString: string,
    isSelected?: boolean,
  ) => string;
  cy?: (cy: cytoscape.Core) => void;
  /**
   * 숨길 노드·링크의 id. 노드를 숨기면 그 노드에 닿는 링크도 함께 숨긴다.
   * 숨긴 요소도 자리는 그대로 차지하므로(배치 계산에 그대로 들어간다) 다른 노드의 위치는 바뀌지 않는다.
   */
  hiddenIds?: string[];
}

export const ServerMap = ({
  data,
  customTheme = {},
  baseNodeId,
  forceLayoutUpdate,
  onHoverNode,
  onClickNode,
  onDoubleClickNode,
  onSingleClickNode,
  selectedId,
  onClickEdge,
  onClickBackground,
  onDataMerged,
  renderNodeLabel,
  renderEdgeLabel,
  renderNode,
  className,
  style,
  cy,
  hiddenIds,
}: ServerMapProps) => {
  const containerRef = React.useRef<HTMLDivElement>(null);
  const cyRef = React.useRef<cytoscape.Core | undefined>(undefined);
  const layoutRef = React.useRef<cytoscape.Layouts | undefined>(undefined);
  const serverMapTheme = getTheme(customTheme);
  const [selectedElementId, setSelectedElementId] = React.useState('');
  // 지금 하이라이트된 요소의 id. 데이터가 바뀌어 선택을 대신 그리는 요소가 달라졌는지 알아보는 데 쓴다.
  const highlightedIdRef = React.useRef<string | undefined>(undefined);
  // 펼칠 때 주변 노드를 비켜 세운 양(기준 노드 id → 이동량). 다시 묶을 때 되돌린다.
  const shiftsRef = React.useRef(new Map<string, ShiftRecord>());
  // 데이터 effect가 최신 값을 읽도록 ref에 둔다(그 effect의 deps는 data뿐이다).
  const hiddenIdsRef = React.useRef(hiddenIds);
  hiddenIdsRef.current = hiddenIds;
  // cytoscape 이벤트 핸들러는 한 번 등록되어 이후 렌더의 값을 보지 못하므로 선택도 ref로 읽는다.
  const selectedIdRef = React.useRef(selectedId);
  selectedIdRef.current = selectedId;
  const renderNodeRef = React.useRef(renderNode);
  renderNodeRef.current = renderNode;

  React.useEffect(() => {
    return () => {
      cyRef.current?.destroy();
    };
  }, []);

  React.useEffect(() => {
    setSelectedElementId(baseNodeId);

    if (cyRef.current) {
      layoutRef.current?.removeAllListeners();
      layoutRef.current?.stop();
      layoutRef.current = undefined;
      cyRef.current?.removeData();
      cyRef.current?.removeAllListeners();
      cyRef.current?.destroy();
      cyRef.current = undefined;
    }

    cyRef.current = cytoscape({
      zoom: 1,
      minZoom: 0.1,
      maxZoom: 3,
      wheelSensitivity: 0.2,
      container: containerRef.current,
    });
    cy?.(cyRef.current);

    cyRef.current.style(
      getServerMapStyle({
        cy: cyRef.current,
        theme: serverMapTheme,
        edgeLabelRenderer: renderEdgeLabel,
        nodeLabelRenderer: renderNodeLabel,
      }),
    );

    addEventListener();
  }, [baseNodeId]);

  React.useEffect(() => {
    const cy = cyRef.current;
    if (cy) {
      cy.style(
        getServerMapStyle({
          cy,
          theme: serverMapTheme,
          edgeLabelRenderer: renderEdgeLabel,
          nodeLabelRenderer: renderNodeLabel,
        }),
      );
    }
  }, [renderNodeLabel, renderEdgeLabel]);

  React.useEffect(() => {
    if (data) {
      const cy = cyRef.current;
      if (cy) {
        const { nodes: newNodes, edges: newEdges, mergeInfo } = getMergedData(data, renderNode);
        let addedNodes: cytoscape.CollectionReturnValue[] | undefined;
        let isEdgesChanged = false;
        onDataMerged?.(mergeInfo);
        // 지워지기 전 위치. 새 노드를 anchorId 노드가 있던 자리에 놓는 데 쓴다.
        const prevSnapshot = layoutRef.current ? snapshotNodes(cy) : undefined;

        cy.batch(() => {
          cy.removeData();
          cy.data(keyBy([...newNodes, ...newEdges], 'data.id'));

          const oldNodeKeys = cy.nodes().map((node) => node.id());
          // 부모(compound) 노드를 자식보다 먼저 추가해야 자식의 parent가 걸린다.
          const parentIds = new Set(newNodes.map(({ data }) => data.parent).filter(Boolean));
          const newNodeKeys = newNodes
            .map(({ data }) => data.id)
            .sort((a, b) => Number(parentIds.has(b)) - Number(parentIds.has(a)));

          new Set([...oldNodeKeys, ...newNodeKeys]).forEach((key) => {
            const isOldNodes = oldNodeKeys.includes(key);
            const isNewNodes = newNodeKeys.includes(key);
            const shouldRemove = isOldNodes && !isNewNodes;
            const shouldAdd = !isOldNodes && isNewNodes;

            if (shouldRemove) {
              const node = cy.getElementById(key);

              node.remove();
              node.connectedEdges().remove();
            } else if (shouldAdd) {
              const { data } = newNodes.find(({ data }) => data.id === key)!;

              addedNodes = addedNodes ? [...addedNodes, cy.add({ data })] : [cy.add({ data })]; // add node
            } else {
              return;
            }
          });

          // 링크는 노드와 따로 맞춘다. 노드가 그대로여도 링크만 생기거나 없어질 수 있다.
          isEdgesChanged = syncEdges(cy, newEdges);
          syncMergedMembers(cy, mergeInfo);
          applyHiddenElements(cy, hiddenIdsRef.current);
          applyHiddenMemberCounts(
            cy,
            hiddenIdsRef.current,
            renderNodeRef.current,
            highlightedIdRef.current,
          );
        });

        const added = addedNodes ?? [];
        const isAnchored = (node: cytoscape.CollectionReturnValue) => {
          const anchorId = node.data('anchorId');
          return Boolean(anchorId && prevSnapshot?.has(anchorId));
        };
        // 이미 펼쳐져 있던 상자에 새로 들어온 자식(실시간 보기에서 group에 application이 늘어난 경우).
        // 자식의 anchorId는 접힌 group 노드인데 지금은 상자가 그 자리를 대신하고 있어 anchor가 없다.
        const isJoined = (node: cytoscape.CollectionReturnValue) => {
          const parent = node.data('parent');
          return !isAnchored(node) && Boolean(parent && prevSnapshot?.has(parent));
        };
        const anchored = prevSnapshot ? added.filter(isAnchored) : [];
        const joined = prevSnapshot ? added.filter(isJoined) : [];
        const unanchored = prevSnapshot
          ? added.filter((node) => !isAnchored(node) && !isJoined(node))
          : added;
        // 펼치기/묶기처럼 추가된 노드가 모두 제자리가 정해진 경우에는 전체 배치를 다시 돌리지 않는다.
        // 다시 돌리면 map 전체가 새로 배치되어 보던 자리를 잃는다.
        const isAnchoredChange = anchored.length + joined.length > 0 && unanchored.length === 0;

        if (!layoutRef.current || (forceLayoutUpdate && !isAnchoredChange)) {
          layoutRef.current = cy?.layout({
            name: 'dagre',
            fit: false,
            rankDir: 'LR',
            rankSep: 200,
          } as DagreLayoutOptions);
          layoutRef.current?.run();
          // 기준 노드가 없는 map은 배치할 때마다 전체 노드를 가운데에 둔다(`layoutready`). 선택이 있으면
          // 그것을 보여준다 — 캐시된 map에서 고른 노드로 옮긴 뒤 다시 조회한 map이 오면 자리를 잃는다.
          const selectedElement = selectedId ? findDrawnElement(cy, selectedId) : undefined;
          // 숨긴 선택으로는 옮기지 않는다(빈 화면이 된다).
          if (
            selectedElement?.nonempty() &&
            !selectedElement.hasClass(HIDDEN_CLASS) &&
            cy.getElementById(baseNodeId).empty()
          ) {
            cy.center(selectedElement);
          }
        } else {
          // 펼치거나 접은 group, 자식이 늘거나 준 상자를 제자리에 놓는다. 한 응답에 여럿이 함께 실릴 수
          // 있어 한꺼번에 넘긴다(하나씩 놓으면 뒤에 놓은 것이 앞의 것에 밀린 것을 지운다).
          placeGroupChanges(cy, anchored, prevSnapshot!, shiftsRef.current);
          // 펼쳐 둔 group이 통째로 사라졌으면 그것이 밀어 둔 노드를 되돌린다. 위보다 나중이어야 한다.
          releaseRemovedGroups(cy, shiftsRef.current);
          const centerNode = cy.getElementById(baseNodeId);
          // 기준 노드가 없는 map(비DEFAULT servicemap)에서는 빈 컬렉션이라 위치를 읽을 수 없다
          // (position()이 undefined). 펼치거나 접으면서 병합 노드의 id가 바뀌면 anchor 없는 노드가
          // 생기므로, 실시간 보기에서 더블클릭만으로 이 경로에 들어올 수 있다.
          if (unanchored.length > 0 && centerNode.nonempty()) {
            const { x: centerNodeX, y: centerNodeY } = centerNode.position();
            const { y1: _centerNodeY1, y2: centerNodeY2 } = centerNode.boundingBox();
            let rankDiff: number; // Indicates rank diff between added node and the center node

            unanchored.forEach((addedNode: any) => {
              rankDiff = 0;
              const predecessors = addedNode.predecessors();
              const successors = addedNode.successors();

              const hasIncomers = predecessors.contains(centerNode); // or hasOutgoers
              const traverseTarget = hasIncomers ? predecessors : successors;

              rankDiff =
                traverseTarget
                  .nodes()
                  .toArray()
                  .findIndex((ele: any) => ele.id() === baseNodeId) + 1;
              const newX =
                centerNodeX +
                rankDiff * (GraphStyle.RANK_SEP + GraphStyle.NODE_WIDTH) * (hasIncomers ? 1 : -1);

              const { y } = addedNode.position();
              const { h, y1 } = addedNode.boundingBox();
              const labelHeight = h - (y - y1) * 2;

              const overlayableNodes = cy.nodes().filter((node: any) => {
                const isSameNode = node.same(addedNode);
                const { x } = node.position();
                const width = node.width();
                const isXPosOverlaid = Math.abs(newX - x) <= width;

                return !isSameNode && isXPosOverlaid;
              });

              let newY1;

              if (Math.random() >= 0.5) {
                // Add at the top
                const topY = Math.min(
                  ...overlayableNodes.map(
                    (node: any) => node.position().y - GraphStyle.NODE_RADIUS,
                  ),
                  centerNodeY - GraphStyle.NODE_RADIUS,
                );
                const newY2 = topY - GraphStyle.NODE_RADIUS;

                newY1 = newY2 - h;
              } else {
                // Add at the bottom
                const bottomY = Math.max(
                  ...overlayableNodes.map((node: any) => node.boundingBox().y2),
                  centerNodeY2,
                );

                newY1 = bottomY + GraphStyle.NODE_RADIUS;
              }

              const newY = (h - labelHeight) / 2 + newY1;

              addedNode.position({
                x: newX,
                y: newY,
              });
            });
          }

          // 묶여서 선택된 요소가 사라졌으면 그것을 대신 그리는 묶음 요소를 하이라이트한다.
          // 선택은 그대로 두어, 다시 펼치면 원래 요소가 하이라이트된다.
          const highlightTarget = getHighlightTarget(cy, {
            selectedId,
            clickedId: selectedElementId,
            baseNodeId,
          });

          // 노드가 그대로여도 다시 입혀야 하는 경우가 있다.
          // - 링크만 바뀜: 새로 그린 링크에는 하이라이트가 없다(선택된 링크가 다시 생기거나, 선택된
          //   노드에 새 링크가 붙은 경우).
          // - 선택을 대신 그리는 요소가 달라짐: 묶음 링크의 memberIds에서 선택된 링크가 빠지면, 그
          //   묶음 링크는 더 이상 선택을 대신하지 않는데 하이라이트가 남는다.
          // 그 밖의 갱신(실시간 보기의 대부분)에서는 스타일을 건드리지 않는다.
          if (
            added.length > 0 ||
            isEdgesChanged ||
            highlightTarget.id() !== highlightedIdRef.current
          ) {
            highlightElement(highlightTarget);
          }
        }
      }
    }
  }, [data]);

  React.useEffect(() => {
    const cy = cyRef.current;
    if (!cy || !selectedId) {
      return;
    }
    const selectedElement = findDrawnElement(cy, selectedId);
    // 아직 그려지지 않은 요소(데이터 도착 전)라면 지금 선택을 건드리지 않는다.
    if (selectedElement.nonempty()) {
      setSelectedElementId(selectedId);
      highlightElement(selectedElement);
    }
  }, [selectedId]);

  // 숨길 목록만 바뀌면 배치는 건드리지 않고 클래스만 다시 입힌다.
  React.useEffect(() => {
    const cy = cyRef.current;
    if (cy) {
      applyHiddenElements(cy, hiddenIds);
      applyHiddenMemberCounts(cy, hiddenIds, renderNodeRef.current, highlightedIdRef.current);
    }
  }, [hiddenIds]);

  const handleClickNode = (param: Parameters<ClickEventHandler<MergedNode>>[0]) => {
    onClickNode?.(param);
  };

  const handleClickLink = (param: Parameters<ClickEventHandler<MergedEdge>>[0]) => {
    onClickEdge?.(param);
  };

  const handleClickBackground = (param: Parameters<ClickEventHandler<any>>[0]) => {
    onClickBackground?.(param);
  };

  const handleHoverNode = (param: Parameters<ClickEventHandler<MergedNode>>[0]) => {
    onHoverNode?.(param);
  };

  const handleDoubleClickNode = (param: Parameters<ClickEventHandler<MergedNode>>[0]) => {
    onDoubleClickNode?.(param);
  };

  const handleSingleClickNode = (param: Parameters<ClickEventHandler<MergedNode>>[0]) => {
    onSingleClickNode?.(param);
  };

  const addEventListener = React.useCallback(() => {
    const cy = cyRef.current;

    if (cy) {
      // cytoscape 인스턴스마다 한 번 등록하므로 그 인스턴스의 첫 배치인지를 여기서 기억한다.
      let isFirstLayout = true;
      // 전체 배치를 새로 하면 펼칠 때 비켜 세운 기록은 더 이상 지금 위치와 맞지 않는다.
      cy.on('layoutstart', () => {
        shiftsRef.current.clear();
      });
      cy.on('layoutready', () => {
        const baseNode = cy.getElementById(baseNodeId);
        // 데이터가 다시 와서 배치를 새로 해도 선택은 그대로다. 기준 노드만 하이라이트하면 선택한 노드의
        // 하이라이트가 사라지고, selectedId가 바뀌지 않았으므로 다시 입힐 곳도 없다.
        highlightElement(
          getHighlightTarget(cy, { selectedId: selectedIdRef.current, clickedId: '', baseNodeId }),
        );
        cy.resize();
        // baseNodeId가 실제 노드 id와 어긋나면 baseNode가 빈 컬렉션이고,
        // cy.center(empty)는 아무 동작도 하지 않아 노드가 화면 밖/구석에 남는다.
        // 이 경우 전체 노드 기준으로 센터링해 항상 화면 안에 보이도록 한다.
        // (엣지를 제외한 cy.nodes()를 사용해 노드 클러스터 중심에 더 가깝게 맞춘다.)
        // 숨긴 노드가 있어 기준 노드를 가운데에 둘 수 없으면 보이는 노드를 기준으로 한다. 처음 그릴 때만
        // 모두 들어오게 맞추고, 그 뒤(다시 조회, merge 변경)에는 사용자가 정한 확대 크기를 지킨다.
        const visibleNodes = getVisibleNodes(cy);
        if (visibleNodes.nonempty() && isBaseNodeOutOfView(cy, baseNodeId)) {
          if (isFirstLayout) {
            fitVisibleNodes(cy);
          } else {
            cy.center(visibleNodes);
          }
        } else {
          cy.center(
            baseNode.nonempty() && !baseNode.hasClass(HIDDEN_CLASS) ? baseNode : cy.nodes(),
          );
        }
        isFirstLayout = false;
      })
        .on('mouseover', ({ target, renderedPosition }) => {
          cy.container()!.style.cursor = target === cy ? 'default' : 'pointer';

          const position = {
            x: renderedPosition?.x,
            y: renderedPosition?.y,
          };

          if (target?.isNode?.()) {
            const baseNode = cy.getElementById(baseNodeId);
            const isLeftNode = target.renderedPosition()?.x <= baseNode.renderedPosition()?.x;

            handleHoverNode({
              eventType: 'hover',
              position,
              data: target.data(),
              target: target,
              isLeftNode,
            });
          }
        })
        .on('mouseout', ({ target }) => {
          if (target?.isNode?.()) {
            handleHoverNode({
              eventType: 'hover',
              position: {
                x: 0,
                y: 0,
              },
              data: undefined,
            });
          }
          cy.container()!.style.cursor = 'default';
        })
        .on(
          'tap',
          ({ target, originalEvent: _originalEvent, renderedPosition }: InputEventObject) => {
            const eventType = renderedPosition ? 'left' : 'programmatic';
            const position = {
              x: renderedPosition?.x,
              y: renderedPosition?.y,
            };

            if (target === cy) {
              handleClickBackground({
                eventType,
                position,
              });
            } else if (target.isNode()) {
              highlightNode(target);

              handleClickNode({
                eventType,
                position,
                data: target.data(),
              });

              setSelectedElementId(target.id());
            } else if (target.isEdge()) {
              highlightEdge(target);

              handleClickLink({
                eventType,
                position,
                data: target.data(),
              });

              setSelectedElementId(target.id());
            }
          },
        )
        // onetap은 두 번째 클릭이 오지 않았을 때만 온다(더블클릭이면 오지 않는다).
        // 코드로 emit('tap')한 클릭은 사용자 입력이 아니라 여기에 오지 않는다.
        .on('onetap', ({ target, renderedPosition }: InputEventObject) => {
          if (target !== cy && target.isNode() && renderedPosition) {
            handleSingleClickNode({
              eventType: 'left',
              position: {
                x: renderedPosition.x,
                y: renderedPosition.y,
              },
              data: target.data(),
              target,
            });
          }
        })
        .on('dbltap', ({ target, renderedPosition }: InputEventObject) => {
          if (target !== cy && target.isNode()) {
            handleDoubleClickNode({
              eventType: 'left',
              position: {
                x: renderedPosition?.x,
                y: renderedPosition?.y,
              },
              data: target.data(),
              target,
            });
          }
        })
        .on('cxttap', ({ target, renderedPosition }: InputEventObject) => {
          const eventType = 'right';
          const position = {
            x: renderedPosition?.x,
            y: renderedPosition?.y,
          };

          if (target === cy) {
            handleClickBackground({
              eventType,
              position,
            });
          } else if (target.isNode()) {
            handleClickNode({
              eventType,
              position,
              data: target.data(),
            });
          } else if (target.isEdge()) {
            handleClickLink({
              eventType,
              position,
              data: target.data(),
            });
          }
        });
    }
  }, [onClickNode, onDoubleClickNode, onSingleClickNode, onClickEdge, onClickBackground]);

  // 서비스 그룹 노드의 배경 이미지를 기본(imgArr)으로 되돌린다.
  // 인라인 background-image는 서비스 그룹 노드에만 지정한다. 일반 노드는 스타일시트가
  // background-image(cy.data 기반)를 관리하도록 두어야, 데이터 갱신 시 상태 링이 최신으로 유지된다.
  const resetNodeImages = () => {
    const cy = cyRef.current!;
    cy.nodes().forEach((node) => {
      const nodeData = cy.data(node.id())?.data;
      if (nodeData?.subNodesCount !== undefined && nodeData?.imgArr) {
        node.style('background-image', nodeData.imgArr);
      }
    });
  };

  // 대상 노드를 하이라이트 이미지(imgArrHighlight)로 전환한다.
  // imgArrHighlight는 서비스 그룹 노드에만 존재하므로, 일반 노드는 자연히 건드리지 않는다.
  const highlightNodeImage = (target: cytoscape.NodeCollection) => {
    const cy = cyRef.current!;
    target.forEach((node) => {
      const nodeData = cy.data(node.id())?.data;
      if (nodeData?.imgArrHighlight) {
        node.style('background-image', nodeData.imgArrHighlight);
      }
    });
  };

  // 서비스 그룹 노드는 두 원을 SVG로 그리므로 cytoscape 테두리를 숨긴다.
  // 하이라이트 로직이 모든 노드 테두리를 기본값(굵기 3)으로 되돌리므로, 이후 서비스 노드만 다시 0으로 맞춘다.
  const hideServiceNodeBorder = () => {
    const cy = cyRef.current!;
    cy.nodes().forEach((node) => {
      const nodeData = cy.data(node.id())?.data;
      if (nodeData?.subNodesCount !== undefined) {
        node.style('border-width', 0);
      }
    });
  };

  // 노드 스타일을 기본값으로 되돌린다. 부모(compound) 노드는 기본 노드 스타일을 덮어씌우면
  // 상자 모양이 흰 배경·굵은 테두리로 바뀌므로, 인라인 스타일을 지워 스타일시트(node:parent)로 돌린다.
  const resetNodeStyles = () => {
    const cy = cyRef.current!;
    /* eslint-disable-next-line @typescript-eslint/no-non-null-asserted-optional-chain */
    cy.nodes(':childless').style(serverMapTheme.node?.default!);
    cy.nodes(':parent').removeStyle();
  };

  const highlightElement = (target: cytoscape.CollectionReturnValue) => {
    // 빈 컬렉션(기준 노드가 없는 map)은 노드로 다룬다 — 모든 하이라이트를 지운다.
    if (!target.nonempty() || target.isNode()) {
      highlightNode(target);
    } else {
      highlightEdge(target);
    }
  };

  const highlightNode = (target: cytoscape.CollectionReturnValue) => {
    const cy = cyRef.current!;
    highlightedIdRef.current = target.nonempty() ? target.id() : undefined;
    cy.scratch(HIGHLIGHTED_ID_KEY, highlightedIdRef.current ?? '');
    /* eslint-disable @typescript-eslint/no-non-null-asserted-optional-chain */
    resetNodeStyles();
    cy.edges().style(serverMapTheme.edge?.default!);
    resetNodeImages();
    hideServiceNodeBorder();
    cy.getElementById(baseNodeId).style(serverMapTheme.node?.main!);
    target.style(serverMapTheme.node?.highlight!);
    highlightNodeImage(target.nodes());
    target.connectedEdges().style(serverMapTheme.edge?.highlight!);
    /* eslint-enable @typescript-eslint/no-non-null-asserted-optional-chain */
  };

  const highlightEdge = (target: cytoscape.CollectionReturnValue) => {
    const cy = cyRef.current!;
    highlightedIdRef.current = target.nonempty() ? target.id() : undefined;
    cy.scratch(HIGHLIGHTED_ID_KEY, highlightedIdRef.current ?? '');

    /* eslint-disable @typescript-eslint/no-non-null-asserted-optional-chain */
    resetNodeStyles();
    cy.edges().style(serverMapTheme.edge?.default!);
    resetNodeImages();
    hideServiceNodeBorder();
    cy.getElementById(baseNodeId).style(serverMapTheme.node?.main!);
    const connectedNodes = target.connectedNodes();
    connectedNodes.style({ 'border-color': serverMapTheme.node?.highlight?.['border-color']! });
    highlightNodeImage(connectedNodes);
    target.style(serverMapTheme.edge?.highlight!);
    /* eslint-enable @typescript-eslint/no-non-null-asserted-optional-chain */
  };

  return (
    <div
      style={{ width: '100%', height: '100%', overflow: 'hidden', ...style }}
      className={className}
      ref={containerRef}
    />
  );
};
