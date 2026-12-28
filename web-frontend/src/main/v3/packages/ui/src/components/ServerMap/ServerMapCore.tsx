import React from 'react';
import { useTranslation } from 'react-i18next';
import {
  Node,
  Edge,
  ServerMap as ServerMapComponent,
  ServerMapProps as ServerMapComponentProps,
  MergedEdge,
  fitVisibleNodes,
  getVisibleTarget,
  isBaseNodeOutOfView,
} from '@pinpoint-fe/server-map';
import { FilteredMapType as FilteredMap, GetServerMap } from '@pinpoint-fe/ui/src/constants';
import {
  addCommas,
  buildServerMapSearchList,
  expandServiceGroups,
  findServiceGroupLink,
  findServiceGroupNode,
  getExpandedServiceGroupId,
  getServerImagePath,
  getTimeSeriesApdexInfo,
  ServerMapSearchItem,
  EMPTY_NODE_FILTER_STATE,
  getHiddenElementIds,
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
} from '@pinpoint-fe/ui/src/utils';
import {
  ServerMapMenu,
  SERVERMAP_MENU_CONTENT_TYPE,
  SERVERMAP_MENU_FUNCTION_TYPE,
  ServerMapMenuContent,
  ServerMapMenuItem,
} from './ServerMapMenu';
import { useOnClickOutside } from 'usehooks-ts';
import { useUpdateEffect } from '@pinpoint-fe/ui/src/hooks';
import { FaExternalLinkAlt, FaSearch } from 'react-icons/fa';
import { FaLocationCrosshairs, FaRotate } from 'react-icons/fa6';
import { FaGear } from 'react-icons/fa6';
import {
  Button,
  ErrorBoundary,
  ThrowError,
  Separator,
  ServerMapQueryOption,
  ServerMapQueryOptionProps,
  ServerMapSearchList,
  Tooltip,
  TooltipContent,
  TooltipProvider,
  TooltipTrigger,
  ServerMapSkeleton,
} from '..';
import { ApdexScoreValue } from '../ApdexScore/ApdexScoreValue';
import cytoscape from 'cytoscape';
import { cn } from '../../lib';
import { Input } from '../ui/input';

/** 팝업이 map 영역 가장자리에 닿지 않도록 두는 여백(px) */
const POPPER_EDGE_GAP = 8;
/**
 * hover 팝업(Apdex)을 노드 왼쪽에 붙일 때 쓰는 팝업 폭(px).
 *
 * 팝업은 왼쪽 위 모서리 좌표로 배치되는데 그 폭은 렌더 전에 알 수 없으므로 고정값으로 잡는다.
 * 최소 폭(min-w-40 = 160px)에 수치 열이 붙은 실제 폭에 맞춘 값이다.
 */
const HOVER_POPPER_WIDTH = 210;

/**
 * hover 팝업을 노드 옆에 붙일 x 좌표. 원하는 쪽(기준 노드의 반대쪽)에 자리가 없으면 반대쪽에 붙인다.
 * 양쪽 다 모자라면 map 안에 들어오게 맞춘다.
 *
 * 폭은 실제로 잰 값이어야 한다. 팝업 폭은 rem 단위라 root 글자 크기에 따라 달라지고(MCP Apps 뷰는
 * 13px), 기준 노드가 없는 servicemap에서는 모든 노드가 왼쪽에 붙이는 쪽으로 판정된다.
 */
const fitBeside = (
  anchor: { left: number; right: number; preferRight: boolean },
  width: number,
  limit: number,
) => {
  const rightX = anchor.right;
  const leftX = anchor.left - width;
  const fitsRight = rightX + width + POPPER_EDGE_GAP <= limit;
  const fitsLeft = leftX >= POPPER_EDGE_GAP;
  const x = anchor.preferRight
    ? fitsRight || !fitsLeft
      ? rightX
      : leftX
    : fitsLeft || !fitsRight
      ? leftX
      : rightX;
  const max = Math.max(POPPER_EDGE_GAP, limit - width - POPPER_EDGE_GAP);
  return Math.min(Math.max(x, POPPER_EDGE_GAP), max);
};

export interface ServerMapCoreProps extends Omit<ServerMapComponentProps, 'data'> {
  data?: GetServerMap.Response | FilteredMap.Response;
  isLoading?: boolean;
  error?: Error | null;
  /**
   * Filter Transaction 메뉴(노드·링크 우클릭)의 항목을 처리한다. 주지 않으면 그 메뉴를 열지 않는다 —
   * 메뉴는 이 콜백을 부르는 것이 전부라, 처리할 곳이 없으면 눌러도 아무 일이 없는 죽은 버튼이 된다.
   * 실시간 보기가 그렇다(주소에 조회 기간이 없어 filteredMap을 열 기준이 없다).
   * Merge 메뉴(배경 우클릭)는 이 컴포넌트 안에서 처리하므로 이 값과 무관하게 열린다.
   */
  onClickMenuItem?: (type: SERVERMAP_MENU_FUNCTION_TYPE, data: Node | Edge) => void;
  onMergeStateChange?: () => void;
  /** map 데이터가 올 때마다 지금 묶여 있는 노드와 링크를 넘긴다. */
  onMergedChange?: ServerMapComponentProps['onDataMerged'];
  onClickSubNode?: (subNode: GetServerMap.NodeData) => void;
  selectedSubNodeId?: string;
  onClickSubLink?: (subLink: GetServerMap.LinkData) => void;
  selectedSubLinkId?: string;
  /**
   * 한 번 가운데로 옮겨 보여줄 노드의 id. 그려지면 옮기고 `onFocusNode`를 부른다 — 부른 쪽은 이 값을
   * 비워 다시 옮기지 않게 한다. 접힌 service group의 자식이면 그 group으로 옮긴다.
   * 사용자 클릭이 아니라 페이지가 대신 고른 선택을 보여줄 때 쓴다(`serverMapFocusNodeIdAtom`).
   */
  focusNodeId?: string;
  onFocusNode?: () => void;
  inputPlaceHolder?: string;
  queryOption?: ServerMapQueryOptionProps['queryOption'];
  onApplyChangedOption?: ServerMapQueryOptionProps['onApply'];
  /**
   * 우클릭 메뉴(Merge, Filter Transaction)를 끈다. 이 메뉴들은 web 화면(필터 마법사 등)으로 이어지는 기능이라
   * 그 화면이 없는 곳(MCP Apps 뷰)에서 쓴다. Apdex hover 팝업과 service group 자식 목록 팝업은 그대로 뜬다.
   */
  disableMenu?: boolean;
  /**
   * 노드 필터. `onChangeNodeFilter`와 함께 주면 검색 목록에 체크박스를 그리고, 체크를 푼
   * 노드와 그 노드에 닿는 링크를 숨긴다. 숨긴 노드도 자리는 그대로 차지해 다른 노드는 움직이지 않는다.
   * 규칙은 `utils/helper/mapNodeFilter.ts`에 있다.
   */
  nodeFilter?: NodeFilterState;
  onChangeNodeFilter?: (next: NodeFilterState) => void;
}

export const ServerMapCore = ({
  data,
  isLoading,
  error,
  baseNodeId,
  onHoverNode,
  onClickNode,
  onClickEdge,
  onClickMenuItem,
  onMergeStateChange,
  onMergedChange,
  onClickSubNode,
  selectedSubNodeId,
  onClickSubLink,
  selectedSubLinkId,
  focusNodeId,
  onFocusNode,
  onApplyChangedOption,
  queryOption,
  inputPlaceHolder,
  disableMenu,
  nodeFilter,
  onChangeNodeFilter,
  ...props
}: ServerMapCoreProps) => {
  const isEmpty = data?.applicationMapData?.nodeDataArray.length === 0;
  const { t } = useTranslation();
  const containerRef = React.useRef<HTMLDivElement>(null);
  const rightClickTargetRef = React.useRef<Node | Edge | undefined>(undefined);
  const hoverNodeRef = React.useRef<Node | undefined>(undefined);
  // hover 팝업을 붙일 노드의 양쪽 테두리(렌더 좌표). 어느 쪽에 붙일지는 팝업 폭을 잰 뒤 정한다.
  const hoverAnchorRef = React.useRef<{ left: number; right: number; preferRight: boolean }>(
    undefined,
  );
  const [popperContentType, setPopperContentType] = React.useState<SERVERMAP_MENU_CONTENT_TYPE>();
  const [popperPosition, setPopperPosition] = React.useState<
    Partial<{
      x: number;
      y: number;
    }>
  >({
    x: 0,
    y: 0,
  });
  const allServiceTypes = React.useRef<string[] | undefined>(undefined);
  const popperContentRef = React.useRef<HTMLDivElement>(null);
  const [unCheckedServiceTypes, setUnCheckedServiceTypes] = React.useState<string[]>([]);
  const [checkedServiceTypes, setCheckedServiceTypes] = React.useState<string[]>([]);
  const cyRef = React.useRef<Parameters<NonNullable<ServerMapComponentProps['cy']>>[0] | undefined>(
    undefined,
  );
  const [serverMapData, setServerMapData] = React.useState<{
    nodes: Node[];
    edges: Edge[];
  }>({
    nodes: [],
    edges: [],
  });
  // 더블클릭으로 펼친 service group의 key. 화면에서만 푸는 것이라 백엔드에 다시 묻지 않는다
  // (`expandServiceGroups`). 실시간 보기처럼 데이터가 다시 와도 펼친 상태가 유지되도록 state로 둔다.
  const [expandedServiceKeys, setExpandedServiceKeys] = React.useState<ReadonlySet<string>>(
    () => new Set(),
  );
  const mapView = React.useMemo(
    () =>
      expandServiceGroups(
        (data?.applicationMapData?.nodeDataArray ?? []) as GetServerMap.NodeData[],
        (data?.applicationMapData?.linkDataArray ?? []) as GetServerMap.LinkData[],
        expandedServiceKeys,
      ),
    [data, expandedServiceKeys],
  );
  // cytoscape 이벤트 핸들러는 한 번 등록되어 이후 렌더의 값을 보지 못한다(아래 popperContentTypeRef와
  // 같은 이유). 펼칠 때마다 그려진 노드·링크가 바뀌므로 핸들러는 ref로 최신 값을 본다.
  const mapViewRef = React.useRef(mapView);
  React.useEffect(() => {
    mapViewRef.current = mapView;
  }, [mapView]);
  const serviceGroupTargetRef = React.useRef<GetServerMap.NodeData | undefined>(undefined);
  /** service group이 지금 그래프에 그려진 id. 펼쳐져 있으면 자식들을 감싼 상자의 id다. */
  const getDrawnServiceGroupId = (group?: GetServerMap.NodeData) => {
    if (!group) {
      return undefined;
    }
    const isExpanded = mapViewRef.current.expandedGroups.some((g) => g.group.key === group.key);
    return isExpanded ? getExpandedServiceGroupId(group.key) : group.key;
  };
  const serviceGroupLinkTargetRef = React.useRef<GetServerMap.LinkData | undefined>(undefined);
  const [serviceGroupSearch, setServiceGroupSearch] = React.useState('');
  const serviceGroupSearchRef = React.useRef<HTMLInputElement>(null);
  // 팝업이 map 영역을 넘칠 때만 채워지는 대체 좌표. 넘치지 않으면 undefined로 두고
  // popperPosition을 그대로 쓴다 — 팝업이 열려 있는 동안 pan/zoom마다 좌표가 갱신되는데,
  // 그때마다 상태를 새로 쓰면 이동 한 번에 렌더가 두 번씩 돈다.
  const [clampedPosition, setClampedPosition] = React.useState<{ x: number; y: number }>();
  const menuPosition = clampedPosition ?? popperPosition;
  // cytoscape 이벤트 핸들러는 한 번 등록되어 popperContentType의 최신값을 stale closure로 놓친다.
  // 가드는 ref를 통해 항상 최신 상태를 본다.
  const popperContentTypeRef = React.useRef<SERVERMAP_MENU_CONTENT_TYPE | undefined>(undefined);
  React.useEffect(() => {
    popperContentTypeRef.current = popperContentType;
    if (
      popperContentType !== SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LIST &&
      popperContentType !== SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LINK_LIST
    ) {
      setServiceGroupSearch('');
    }
  }, [popperContentType]);
  // 우클릭 핸들러도 한 번 등록되므로 disableMenu를 ref로 본다. 켜지는 순간 이미 열린 우클릭 메뉴만
  // 닫는다 — hover·service group 팝업은 disableMenu와 무관하게 남는다.
  const disableMenuRef = React.useRef(disableMenu);
  React.useEffect(() => {
    disableMenuRef.current = disableMenu;
    if (!disableMenu) {
      return;
    }
    setPopperContentType((type) =>
      type === SERVERMAP_MENU_CONTENT_TYPE.BACKGROUND ||
      type === SERVERMAP_MENU_CONTENT_TYPE.NODE ||
      type === SERVERMAP_MENU_CONTENT_TYPE.EDGE
        ? undefined
        : type,
    );
  }, [disableMenu]);
  // Filter Transaction 메뉴는 처리할 곳(onClickMenuItem)이 있을 때만 연다. 우클릭 핸들러가 한 번만
  // 등록되므로 disableMenu와 같은 이유로 ref로 본다.
  const hasFilterMenuRef = React.useRef(!!onClickMenuItem);
  React.useEffect(() => {
    hasFilterMenuRef.current = !!onClickMenuItem;
  }, [onClickMenuItem]);

  /**
   * 팝업을 map 영역 안쪽으로 접어 넣는다.
   *
   * 팝업은 노드의 렌더 좌표에 절대 위치로 그려지므로, 오른쪽/아래 가장자리의 노드에서 열면 map
   * 컨테이너를 넘친다. 넘치면 조상(overflow hidden)의 scrollWidth가 늘어나고, 그 상태에서 검색
   * 입력에 포커스가 가면 브라우저가 입력을 보이게 하려고 scrollLeft를 옮긴다. 그러면 map 전체가
   * 왼쪽으로 밀려 사이드 네비게이션 아래로 들어간다.
   *
   * 넘칠 때만 기준점 반대편으로 뒤집고(popper의 flip), 그래도 모자라면 가장자리에 맞춘다.
   * 넘치지 않는 경우에는 기존 위치 그대로다.
   */
  React.useLayoutEffect(() => {
    const container = containerRef.current;
    // popperContentRef는 테두리를 그리는 래퍼 안에 있으므로, 실제 팝업 크기는 부모에서 잰다.
    const content = popperContentRef.current?.parentElement ?? popperContentRef.current;

    // 값이 그대로면 이전 참조를 돌려줘 리렌더를 만들지 않는다.
    const update = (next?: { x: number; y: number }) =>
      setClampedPosition((prev) => {
        if (!next) {
          return undefined;
        }
        return prev && prev.x === next.x && prev.y === next.y ? prev : next;
      });

    if (!popperContentType || !container || !content) {
      update();
      return;
    }

    const { width, height } = content.getBoundingClientRect();
    const fit = (start: number, size: number, limit: number) => {
      const flipped = start + size + POPPER_EDGE_GAP > limit ? start - size : start;
      const max = Math.max(POPPER_EDGE_GAP, limit - size - POPPER_EDGE_GAP);
      return Math.min(Math.max(flipped, POPPER_EDGE_GAP), max);
    };

    const anchor =
      popperContentType === SERVERMAP_MENU_CONTENT_TYPE.HOVER_NODE
        ? hoverAnchorRef.current
        : undefined;
    const x = anchor
      ? fitBeside(anchor, width, container.clientWidth)
      : fit(popperPosition.x ?? 0, width, container.clientWidth);
    const y = fit(popperPosition.y ?? 0, height, container.clientHeight);

    // 넘치지 않으면 popperPosition을 그대로 쓰면 되므로 대체 좌표를 두지 않는다.
    update(x === popperPosition.x && y === popperPosition.y ? undefined : { x, y });
  }, [popperContentType, popperPosition.x, popperPosition.y]);

  // service group 팝업의 검색 입력에 포커스를 준다. autoFocus를 쓰지 않는 이유는 위 클램프 주석과
  // 같다 — 팝업이 조금이라도 넘친 순간에 포커스가 가면 브라우저가 화면을 스크롤해 버린다.
  React.useEffect(() => {
    if (
      popperContentType === SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LIST ||
      popperContentType === SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LINK_LIST
    ) {
      serviceGroupSearchRef.current?.focus({ preventScroll: true });
    }
  }, [popperContentType]);

  // service group 팝업이 열려 있는 동안 그래프 pan/zoom 시 팝업도 노드/엣지를 따라가도록 위치를 갱신한다.
  React.useEffect(() => {
    const cy = cyRef.current;
    if (!cy) return;
    const isNodePopup = popperContentType === SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LIST;
    const isLinkPopup = popperContentType === SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LINK_LIST;
    if (!isNodePopup && !isLinkPopup) return;
    const targetId = isNodePopup
      ? getDrawnServiceGroupId(serviceGroupTargetRef.current)
      : serviceGroupLinkTargetRef.current?.key;
    if (!targetId) return;

    const updatePosition = () => {
      const target = cy.getElementById(targetId);
      if (!target || target.empty()) return;
      if (isNodePopup) {
        const pos = target.renderedPosition();
        if (pos) setPopperPosition({ x: pos.x, y: pos.y });
      } else {
        // 엣지는 renderedPosition()이 없어 renderedBoundingBox의 중점을 사용한다.
        const bb = target.renderedBoundingBox();
        if (bb) setPopperPosition({ x: (bb.x1 + bb.x2) / 2, y: (bb.y1 + bb.y2) / 2 });
      }
    };

    updatePosition();
    cy.on('pan zoom layoutstop', updatePosition);
    return () => {
      cy.off('pan zoom layoutstop', updatePosition);
    };
  }, [popperContentType]);

  // 페이지가 대신 고른 노드를 가운데로 옮긴다(`focusNodeId` 참고). 그 노드가 아직 그려지지 않았으면
  // 기다린다 — map 데이터가 그래프에 들어가는 것(`serverMapData`)은 선택보다 한 박자 늦다.
  // 접힌 group의 자식은 그래프에 노드가 없으므로 그것을 그리는 group(또는 펼친 상자)으로 옮기고,
  // 자동 merge로 묶였으면 묶음 노드로 옮긴다. 검색 목록에서 고를 때와 같은 대상이다.
  // data와 onFocusNode는 그 순간의 값을 읽기만 한다. 옮기는 시점은 focusNodeId와 serverMapData만 정한다.
  const focusNodeOnGraph = React.useEffectEvent((focusNodeId: string) => {
    const cy = cyRef.current;

    if (!cy) {
      return;
    }

    let target = cy.getElementById(focusNodeId);

    if (target.empty()) {
      const group = (
        data?.applicationMapData?.nodeDataArray as GetServerMap.NodeData[] | undefined
      )?.find((node) => node.subNodes?.some((subNode) => subNode.key === focusNodeId));
      const groupId = getDrawnServiceGroupId(group);

      if (groupId) {
        target = cy.getElementById(groupId);
      }
    }

    if (target.empty()) {
      target = cy
        .nodes()
        .filter((node) =>
          Boolean((node.data().nodes as Node[] | undefined)?.some(({ id }) => id === focusNodeId)),
        );
    }

    if (target.nonempty()) {
      cy.center(target);
      onFocusNode?.();
    }
  });
  React.useEffect(() => {
    if (!focusNodeId) {
      return;
    }

    focusNodeOnGraph(focusNodeId);
  }, [focusNodeId, serverMapData]);

  // 기준 application이 바뀌면 다른 map이다. 이전 map에서 펼친 상태를 이어 가지 않는다.
  useUpdateEffect(() => {
    setExpandedServiceKeys(new Set());
  }, [baseNodeId]);

  // 펼쳐 둔 group이 응답에서 사라지면(실시간 보기에서 그 service의 호출이 끊김) 펼친 상태도 지운다.
  // 남겨 두면 다시 나타날 때 놓일 자리(접힌 group 노드)가 없는 채로 펼쳐져, 자식들이 엉뚱한 곳에 그려진다.
  // 응답이 아직 없는 동안은 지우지 않는다 — 다시 조회하는 사이에 펼친 상태를 잃지 않도록.
  React.useEffect(() => {
    const nodeDataArray = data?.applicationMapData?.nodeDataArray as
      GetServerMap.NodeData[] | undefined;
    if (!nodeDataArray) {
      return;
    }
    setExpandedServiceKeys((prev) => {
      const next = [...prev].filter((key) => findServiceGroupNode(nodeDataArray, key));
      return next.length === prev.size ? prev : new Set(next);
    });
  }, [data]);

  useOnClickOutside(popperContentRef as React.RefObject<HTMLDivElement>, () => {
    setPopperContentType(undefined);
  });

  React.useEffect(() => {
    const { nodeDataArray = [] } = data?.applicationMapData || {};
    const nodeTypes = new Set(nodeDataArray.map((node) => node.serviceType));
    const isFilteredMap = 'lastFetchedTimestamp' in (data || {});

    allServiceTypes.current = Array.from(nodeTypes);

    // 펼친 group을 감싸는 부모(compound) 상자. 자식보다 먼저 둔다. 생길 때는 접혀 있던 group
    // 노드 자리에 놓이고(anchorId), 다시 접으면 group 노드가 이 상자 자리에 놓인다.
    const parentNodes: Node[] = mapView.expandedGroups.map(({ id, group }) => ({
      id,
      label: group.applicationName,
      anchorId: group.key,
    }));
    const groupKeyOfParent = new Map(
      mapView.expandedGroups.map(({ id, group }) => [id, group.key]),
    );

    const nodes: Node[] = mapView.nodes.map((node) => {
      const subNodes = node.subNodes;
      const hasSubNodes = Array.isArray(subNodes);
      const parent = mapView.parentOf.get(node.key);
      return {
        id: node.key,
        label: node.applicationName,
        type: node.serviceType,
        apdex: node.apdex,
        imgPath: hasSubNodes ? '' : getServerImagePath(node),
        subNodesCount: hasSubNodes ? subNodes!.length : undefined,
        transactionInfo: getTransactionInfo(node),
        timeSeriesApdexInfo: isFilteredMap
          ? undefined // filtered map에서는 시간 시리즈 Apdex 정보를 사용하지 않는다.
          : getTimeSeriesApdexInfo(node),
        parent,
        // 묶음 노드는 자식들을 대신 그린다. 자식이 선택된 채로 묶이면 이 노드가 하이라이트된다.
        memberIds: subNodes?.map(({ key }) => key),
        // 펼친 group의 자식은 그 group 노드가 있던 자리에, 접힌 group은 자기를 감싸던 상자 자리에 놓인다.
        // 기준 노드가 바로 전에 그려져 있지 않았으면 쓰이지 않는다.
        anchorId: parent
          ? groupKeyOfParent.get(parent)
          : hasSubNodes
            ? getExpandedServiceGroupId(node.key)
            : undefined,
        shouldNotMerge: () => {
          // service group 노드(subNodes 보유)는 cytoscape의 자동 merge에 휘말리지 않도록 단독 표시한다.
          return (
            node.nodeCategory === GetServerMap.NodeCategory.SERVER ||
            node.serviceType === 'USER' ||
            hasSubNodes ||
            unCheckedServiceTypes.some((t) => t === node.serviceType)
          );
        },
      };
    });

    const edges = mapView.links.map((link) => ({
      id: link.key,
      source: link.from,
      target: link.to,
      // 묶음 링크는 자식 링크들을 대신 그린다. 노드의 memberIds와 같다.
      memberIds: link.subLinks?.map(({ key }) => key),
      transactionInfo: {
        totalCount: link.totalCount,
        avgResponseTime: link.responseStatistics.Avg,
      },
    }));

    setServerMapData({ nodes: [...parentNodes, ...nodes], edges });
  }, [data, mapView, unCheckedServiceTypes]);

  // 검색 목록. service group 노드는 그 자체와 소속 application을 모두 담아, service에 묶인
  // application도 이름으로 찾을 수 있게 한다.
  const searchList = React.useMemo(
    () =>
      buildServerMapSearchList(
        data?.applicationMapData?.nodeDataArray as GetServerMap.NodeData[] | undefined,
        data?.applicationMapData?.linkDataArray as GetServerMap.LinkData[] | undefined,
      ),
    [data],
  );

  // 노드 필터. 숨김은 application 단위로 정하므로 연결 관계도 group을 풀어 application 단위로 본다.
  const nodeGraph = React.useMemo(
    () =>
      getNodeGraph(
        data?.applicationMapData?.nodeDataArray as GetServerMap.NodeData[] | undefined,
        data?.applicationMapData?.linkDataArray as GetServerMap.LinkData[] | undefined,
      ),
    [data],
  );
  const isNodeFilterEnabled = !!nodeFilter && !!onChangeNodeFilter;
  // map이 다시 오면(실시간 갱신, 시간 범위 변경) 연결 관계가 바뀔 수 있다. USER 노드의 숨김을 지금
  // 연결로 다시 정한다 — 숨길 때의 연결로 정해 둔 채면, USER가 보이는 노드를 새로 호출해도 숨겨진 채 남는다.
  React.useEffect(() => {
    if (!nodeFilter || !onChangeNodeFilter) {
      return;
    }
    const synced = syncUserNodes(nodeFilter, nodeGraph);
    if (synced !== nodeFilter) {
      onChangeNodeFilter(synced);
    }
  }, [nodeGraph, nodeFilter, onChangeNodeFilter]);
  const hiddenIds = React.useMemo(
    () => (nodeFilter ? getHiddenElementIds(nodeFilter, mapView) : undefined),
    [nodeFilter, mapView],
  );
  // "이것만 보기"를 누르면 남은 노드를 화면에 맞춘다. 숨김이 그래프에 입혀진 뒤여야 하므로 표시만 해 두고
  // 여기서 맞춘다(자식인 `ServerMap`의 effect가 먼저 돈다). 체크박스로 바꿀 때는 보던 자리를 지킨다.
  const shouldFitRef = React.useRef(false);
  React.useEffect(() => {
    if (shouldFitRef.current && cyRef.current) {
      shouldFitRef.current = false;
      fitVisibleNodes(cyRef.current);
    }
  }, [hiddenIds]);
  const isSubNodeHidden = (key: string) => !!nodeFilter && isNodeHidden(nodeFilter, key);
  // group 링크(`subLinks` 보유). 라벨의 호출 수에서 숨긴 application에 닿는 안쪽 링크를 뺄 때 쓴다.
  // 숫자를 그래프 데이터에 담지 않는다 — 데이터를 다시 넘기면 배치가 다시 돌아 보던 자리를 잃는다.
  const groupLinkByKey = React.useMemo(
    () => new Map(mapView.links.filter((link) => link.subLinks).map((link) => [link.key, link])),
    [mapView],
  );
  const searchListNodeFilter = React.useMemo(() => {
    if (!nodeFilter || !onChangeNodeFilter) {
      return undefined;
    }
    // group은 소속 application 전체를 뜻한다.
    const getItemKeys = ({ node, isServiceGroup }: ServerMapSearchItem) =>
      isServiceGroup ? (node.subNodes ?? []).map(({ key }) => key) : [node.key];
    const showOnly = (keys: string[], withNeighbors: boolean) => {
      shouldFitRef.current = true;
      onChangeNodeFilter(showOnlyNodes(nodeFilter, keys, nodeGraph, { withNeighbors }));
    };

    return {
      isChecked: ({ node, isServiceGroup }: ServerMapSearchItem) =>
        isServiceGroup
          ? isServiceGroupVisible(nodeFilter, node)
          : !isNodeHidden(nodeFilter, node.key),
      // USER 노드는 직접 숨기거나 보이게 할 수 없다. 이어진 노드를 따라서만 숨겨지고 돌아온다.
      isDisabled: ({ node, isServiceGroup }: ServerMapSearchItem) =>
        !isServiceGroup && nodeGraph.userKeys.has(node.key),
      // 지금 map에 있는 노드만 센다. map에 없는 숨긴 노드는 다시 오면 숨겨진 채 그려지고, 그때 다시
      // 센다. All을 켜면 map에 없는 key까지 모두 풀린다.
      isAllChecked: !hasHiddenNodeInGraph(nodeFilter, nodeGraph),
      onAllCheckedChange: (checked: boolean) => {
        onChangeNodeFilter(
          checked
            ? EMPTY_NODE_FILTER_STATE
            : hideNodes(nodeFilter, [...nodeGraph.adjacency.keys()], nodeGraph),
        );
      },
      // group의 체크박스는 소속 application 전체를 한꺼번에 숨기거나 보이게 한다.
      onCheckedChange: (item: ServerMapSearchItem, checked: boolean) => {
        const keys = getItemKeys(item);
        onChangeNodeFilter(
          checked ? showNodes(nodeFilter, keys, nodeGraph) : hideNodes(nodeFilter, keys, nodeGraph),
        );
      },
      onShowOnly: (item: ServerMapSearchItem) => showOnly(getItemKeys(item), true),
      onShowOnlyResults: (items: ServerMapSearchItem[]) =>
        showOnly(items.flatMap(getItemKeys), false),
    };
  }, [nodeFilter, onChangeNodeFilter, nodeGraph]);

  useUpdateEffect(() => {
    onMergeStateChange?.();
  }, [unCheckedServiceTypes]);

  if (isLoading) {
    return <ServerMapSkeleton className="w-full h-full" />;
  }

  const getTransactionInfo = (node: GetServerMap.NodeData | FilteredMap.NodeData) => {
    const { nodeCategory, isAuthorized } = node;

    if (nodeCategory === GetServerMap.NodeCategory.SERVER && isAuthorized) {
      return {
        good: ['1s', '3s', '5s'].reduce((prev, curr) => {
          return prev + node?.histogram?.[curr as keyof GetServerMap.Histogram];
        }, 0),
        slow: node.histogram?.Slow,
        bad: node.histogram?.Error,
        instanceCount: node.instanceCount,
      };
    }
  };

  const handleClickBackground: ServerMapCoreProps['onClickBackground'] = ({
    eventType,
    position,
  }) => {
    if (eventType === 'right' && !disableMenuRef.current) {
      setPopperPosition(position);
      setPopperContentType(SERVERMAP_MENU_CONTENT_TYPE.BACKGROUND);
    }
  };

  const handleHoverNode: ServerMapCoreProps['onHoverNode'] = (params) => {
    const { eventType, position, data, isLeftNode, target } = params;
    // service group 팝업이 열려 있는 동안에는 hover/unhover로 인해 팝업이 닫히거나 위치가 바뀌지 않도록 위임만 한다.
    if (
      popperContentTypeRef.current === SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LIST ||
      popperContentTypeRef.current === SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LINK_LIST
    ) {
      onHoverNode?.(params);
      return;
    }
    if (eventType === 'hover') {
      if (data && data?.apdex) {
        if (target) {
          // 팝업은 노드 테두리에 붙인다. 기준은 언제나 노드의 반지름이어야 한다 —
          // 지름을 빼면 노드가 클수록 그만큼 더 멀어지는데, service group 노드는 일반 노드보다
          // 1.3배(theme-helper의 width/height)라서 그 차이가 눈에 띄게 벌어졌다.
          const centerX = target.renderedPosition()?.x;
          const centerY = target.renderedPosition()?.y;
          const radius = (target.renderedWidth() || 0) / 2;

          hoverAnchorRef.current = {
            left: centerX - radius,
            right: centerX + radius,
            preferRight: !!isLeftNode,
          };
          // 팝업 폭을 재기 전의 첫 위치다. 실제 위치는 폭을 잰 뒤 fitBeside가 정한다.
          setPopperPosition(
            isLeftNode
              ? { x: centerX + radius, y: centerY }
              : // 팝업은 왼쪽 위 모서리가 이 좌표에 놓이므로, 노드 왼쪽에 붙이려면 팝업 폭만큼
                // 더 빼야 한다.
                { x: centerX - radius - HOVER_POPPER_WIDTH, y: centerY },
          );
        } else {
          hoverAnchorRef.current = undefined;
          setPopperPosition(position);
        }

        setPopperContentType(SERVERMAP_MENU_CONTENT_TYPE.HOVER_NODE);
        hoverNodeRef.current = data;
      } else {
        setPopperContentType(undefined);
        hoverNodeRef.current = undefined;
      }
    }
    onHoverNode?.(params);
  };

  const handleClickNode: ServerMapCoreProps['onClickNode'] = (params) => {
    const { eventType, position, data: clickedData } = params;
    const { nodes: viewNodes, expandedGroups } = mapViewRef.current;
    const serviceGroup = findServiceGroupNode(viewNodes, clickedData?.id);
    // 펼친 group을 감싼 상자.
    const expandedGroup = expandedGroups.find(({ id }) => id === clickedData?.id)?.group;

    // service group 노드는 필터 메뉴를 열지 않는다. 기준 application이 없어 filteredMap 조회가
    // 성립하지 않으므로(`getFilterTargetApplication`이 null) 메뉴를 띄워봐야 눌러도 아무 일이
    // 일어나지 않는다. transactionInfo가 없는 노드에 메뉴를 띄우지 않는 것과 같은 처리다.
    if (
      eventType === 'right' &&
      !disableMenuRef.current &&
      hasFilterMenuRef.current &&
      clickedData?.transactionInfo &&
      !serviceGroup
    ) {
      setPopperPosition(position);
      setPopperContentType(SERVERMAP_MENU_CONTENT_TYPE.NODE);
      rightClickTargetRef.current = clickedData;
    } else if (eventType === 'left' && clickedData) {
      // group 노드와 상자의 자식 목록 팝업은 여기서 열지 않는다 → handleSingleClickNode
      if (
        !serviceGroup &&
        !expandedGroup &&
        popperContentTypeRef.current !== SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LIST &&
        popperContentTypeRef.current !== SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LINK_LIST
      ) {
        setPopperContentType(undefined);
      }
    }
    // 상자는 응답에 없는 노드라 조회 대상이 될 수 없다. 넘기면 상위에서 상자의 id로 선택을 만든다.
    if (!expandedGroup) {
      onClickNode?.(params);
    }
  };

  /**
   * service group 노드나 펼친 상자를 한 번만 클릭하면 자식 목록 팝업을 연다.
   *
   * 좌클릭(`handleClickNode`)에서 열면 더블클릭의 첫 클릭에서도 팝업이 열렸다가, 곧이어 펼치면서
   * 닫혀 깜빡인다. 한 번 클릭은 더블클릭이 아닌 것이 확인된 뒤에 오므로(cytoscape `onetap`)
   * 팝업이 조금 늦게 뜨는 대신 더블클릭에서는 아예 열리지 않는다.
   */
  const handleSingleClickNode: ServerMapCoreProps['onSingleClickNode'] = ({
    position,
    data: clickedData,
  }) => {
    const { nodes: viewNodes, expandedGroups } = mapViewRef.current;
    const group =
      findServiceGroupNode(viewNodes, clickedData?.id) ??
      expandedGroups.find(({ id }) => id === clickedData?.id)?.group;

    if (group) {
      setPopperPosition(position);
      setPopperContentType(SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LIST);
      serviceGroupTargetRef.current = group;
    }
  };

  /**
   * service group을 더블클릭하면 펼치고, 펼친 상자를 더블클릭하면 다시 접는다.
   *
   * 한 번 클릭으로 열어 둔 팝업이 있으면 닫는다. 펼치거나 접으면 그 노드가 그래프에서 사라져
   * 팝업이 가리킬 곳이 없다.
   */
  const handleDoubleClickNode: ServerMapCoreProps['onDoubleClickNode'] = ({
    data: clickedData,
  }) => {
    const { nodes: viewNodes, expandedGroups } = mapViewRef.current;
    const serviceGroup = findServiceGroupNode(viewNodes, clickedData?.id);
    const expandedGroup = expandedGroups.find(({ id }) => id === clickedData?.id)?.group;
    const group = serviceGroup ?? expandedGroup;

    if (!group) {
      return;
    }

    setExpandedServiceKeys((prev) => {
      const next = new Set(prev);
      if (serviceGroup) {
        next.add(group.key);
      } else {
        next.delete(group.key);
      }
      return next;
    });
    setPopperContentType(undefined);
  };

  const handleClickEdge: ServerMapCoreProps['onClickEdge'] = (params) => {
    const { eventType, position, data: clickedData } = params;
    // 펼친 group에 닿는 링크는 화면에서 다시 묶은 것이라 응답에 없다. 그려진 링크에서 찾는다.
    const serviceGroupLink = findServiceGroupLink(mapViewRef.current.links, clickedData?.id);

    // service group 링크(Application→Service, Service→Application, Service→Service)는 필터
    // 메뉴를 열지 않는다. 한쪽 끝에 application이 없어 필터가 반쪽만 걸린 filteredMap이 열리기
    // 때문이다. 노드와 같은 이유이고, filteredMap으로 연결되는 것은 Application→Application뿐이다.
    if (
      eventType === 'right' &&
      !disableMenuRef.current &&
      hasFilterMenuRef.current &&
      clickedData?.transactionInfo &&
      !serviceGroupLink
    ) {
      setPopperPosition(position);
      setPopperContentType(SERVERMAP_MENU_CONTENT_TYPE.EDGE);
      rightClickTargetRef.current = clickedData;
    } else if (eventType === 'left' && clickedData) {
      if (serviceGroupLink) {
        setPopperPosition(position);
        setPopperContentType(SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LINK_LIST);
        serviceGroupLinkTargetRef.current = serviceGroupLink;
      } else if (
        popperContentTypeRef.current !== SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LIST &&
        popperContentTypeRef.current !== SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LINK_LIST
      ) {
        setPopperContentType(undefined);
      }
    }
    // group 링크는 조회 대상이 될 수 없다(팝업에서 자식 링크를 골라야 선택이다). 화면에서 다시 묶은
    // group 링크는 응답에 없어서 상위가 group인지 알아볼 수 없으므로 여기서 거른다.
    if (!serviceGroupLink) {
      onClickEdge?.(params);
    }
  };

  const handleClickMenuItem = (type: SERVERMAP_MENU_FUNCTION_TYPE) => {
    onClickMenuItem?.(type, rightClickTargetRef.current!);
    setPopperContentType(undefined);
  };

  /**
   * 그래프에 그려진 service group 노드 위에 자식 application 목록 팝업을 띄운다.
   * group 노드는 merge 대상이 아니므로(shouldNotMerge) 항상 자기 key로 그려져 있다.
   */
  const openServiceGroupList = (group: GetServerMap.NodeData) => {
    serviceGroupTargetRef.current = group;

    const target = cyRef.current?.getElementById(getDrawnServiceGroupId(group)!);
    const position = target && !target.empty() ? target.renderedPosition() : undefined;

    if (position) {
      setPopperPosition({ x: position.x, y: position.y });
    }
    setPopperContentType(SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LIST);
  };

  /**
   * 검색 목록에서 항목을 고르면 그 노드로 이동한다.
   *
   * service group(접힌 service)에 묶인 자식 application은 그래프에 노드가 없다 — 그려진 것은
   * group 하나뿐이다. 그래서 센터링·선택은 group 노드에 하고, 자식 목록 팝업을 열어 무엇을
   * 골랐는지 보여준 뒤 조회 대상만 그 application으로 넘긴다(group 노드 좌클릭 → 목록에서
   * 자식 선택과 같은 상태다).
   */
  const handleClickSearchListItem = ({ node, serviceGroup }: ServerMapSearchItem) => {
    // 펼친 group의 자식은 그래프에 자기 노드가 있으므로 평범한 노드처럼 그 노드로 간다.
    const isExpandedChild = Boolean(serviceGroup && mapViewRef.current.parentOf.has(node.key));
    // group 노드 자체를 골랐을 때도 좌클릭과 같이 자식 목록을 펼친다. group은 그 자체로 조회
    // 대상이 될 수 없어(ServiceMapFetcher가 선택으로 만들지 않는다) 목록을 열지 않으면 노드만
    // 가운데로 오고 아무 일도 일어나지 않은 화면이 된다.
    const group = isExpandedChild
      ? undefined
      : (serviceGroup ??
        findServiceGroupNode(
          data?.applicationMapData?.nodeDataArray as GetServerMap.NodeData[] | undefined,
          node.key,
        ));
    const key = getDrawnServiceGroupId(group) ?? node.key;
    let clickedNode = cyRef.current?.getElementById(key);

    if (clickedNode?.empty()) {
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
      clickedNode = cyRef.current?.nodes().filter((n: any) => {
        const { nodes } = n.data();

        return Boolean(nodes) && nodes.some(({ id }: Node) => id === key);
      });
    }

    cyRef.current!.center(clickedNode);
    clickedNode?.select();
    clickedNode?.emit('tap');

    if (group) {
      openServiceGroupList(group);
    }
    if (serviceGroup && !isExpandedChild) {
      onClickSubNode?.(node);
    }
  };

  /**
   * 자식 목록 팝업에서 application을 고른다.
   *
   * 펼친 group의 자식은 그래프에 자기 노드가 있으므로 그 노드를 클릭한 것과 같게 한다 — 그래야
   * 조회 대상과 그래프의 강조가 같은 노드를 가리킨다. 접힌 group은 자식 노드가 그래프에 없어
   * 조회 대상만 넘긴다.
   */
  const handleClickSubNodeItem = (subNode: GetServerMap.NodeData) => {
    const drawnNode = mapViewRef.current.parentOf.has(subNode.key)
      ? cyRef.current?.getElementById(subNode.key)
      : undefined;

    if (drawnNode?.nonempty()) {
      drawnNode.emit('tap');
    } else {
      onClickSubNode?.(subNode);
    }
  };

  const reset = () => {
    const baseNode = cyRef.current?.getElementById(baseNodeId);
    cyRef.current?.zoom(1);
    cyRef.current
      ?.layout({
        name: 'dagre',
        fit: false,
        rankDir: 'LR',
        rankSep: 200,
      } as cytoscape.LayoutOptions)
      .run();
    // 기준 노드가 보이지 않으면 배치만으로는 보이는 노드가 화면 밖에 남을 수 있어 화면에 맞춘다.
    if (cyRef.current && isBaseNodeOutOfView(cyRef.current, baseNodeId)) {
      fitVisibleNodes(cyRef.current);
    }

    cyRef.current?.$('node:selected').unselect();
    baseNode?.select();
    baseNode?.emit('tap');
    setPopperContentType(undefined);
  };

  const locateCurrentTarget = () => {
    const cy = cyRef.current;
    const currentTarget = cy && getVisibleTarget(cy, props.selectedId);

    if (currentTarget?.nonempty()) {
      cy?.center(currentTarget);
    } else if (cy && nodeFilter && isNodeHidden(nodeFilter, baseNodeId)) {
      // 기준 노드도 숨겼으면 돌아갈 곳이 없다. 보이는 노드를 화면에 맞춘다.
      fitVisibleNodes(cy);
    } else {
      reset();
    }
  };

  const renderApdexScore = () => {
    const totalSamples = hoverNodeRef?.current?.apdex?.apdexFormula?.totalSamples || 0;
    const satisfiedCount = hoverNodeRef?.current?.apdex?.apdexFormula?.satisfiedCount || 0;
    const toleratingCount = hoverNodeRef?.current?.apdex?.apdexFormula?.toleratingCount || 0;
    const frustratedCount = totalSamples - satisfiedCount - toleratingCount;

    return (
      <div className="flex flex-col gap-1 px-4 py-2 text-xs">
        <div className="flex items-center justify-between gap-2">
          Total<div className="font-semibold">{totalSamples}</div>
        </div>
        <div className="flex items-center justify-between gap-2">
          Satisfied<div className="font-semibold text-[#34b994]">{satisfiedCount}</div>
        </div>
        <div className="flex items-center justify-between gap-2">
          Tolerating<div className="font-semibold text-[#51afdf]">{toleratingCount}</div>
        </div>
        <div className="flex items-center justify-between gap-2">
          Frustrated<div className="font-semibold text-[#e95459]">{frustratedCount}</div>
        </div>
      </div>
    );
  };

  return (
    <div className="relative w-full h-full" ref={containerRef}>
      {isEmpty ? (
        <div className="flex items-center justify-center flex-1 w-full h-full text-muted-foreground">
          {t('COMMON.NO_AGENTS')}
        </div>
      ) : (
        <>
          <div className="absolute flex flex-col gap-2 top-3 right-4 z-3 bg-white">
            <ServerMapSearchList
              inputPlaceHolder={inputPlaceHolder}
              list={searchList}
              onClickItem={handleClickSearchListItem}
              nodeFilter={searchListNodeFilter}
            />
            {onApplyChangedOption && (
              <ServerMapQueryOption queryOption={queryOption} onApply={onApplyChangedOption} />
            )}
          </div>
          <div className="flex absolute flex-col z-3 gap-2 right-4 bottom-6">
            <TooltipProvider>
              <Tooltip>
                <TooltipTrigger asChild>
                  <Button
                    variant="outline"
                    className="flex w-12 h-12 p-2 text-lg bg-white"
                    onClick={locateCurrentTarget}
                  >
                    <FaLocationCrosshairs />
                  </Button>
                </TooltipTrigger>
                <TooltipContent side="left">
                  <p>Current Target</p>
                </TooltipContent>
              </Tooltip>
              <Tooltip>
                <TooltipTrigger asChild>
                  <Button
                    variant="outline"
                    className="flex w-12 h-12 p-2 text-lg bg-white"
                    onClick={reset}
                  >
                    <FaRotate />
                  </Button>
                </TooltipTrigger>
                <TooltipContent side="left">
                  <p>Reset</p>
                </TooltipContent>
              </Tooltip>
            </TooltipProvider>
          </div>
          <ServerMapMenu contentType={popperContentType} position={menuPosition}>
            <div ref={popperContentRef}>
              {popperContentType === SERVERMAP_MENU_CONTENT_TYPE.BACKGROUND && (
                <ServerMapMenuContent title="Merge">
                  {checkedServiceTypes.length === 0 && unCheckedServiceTypes.length === 0 ? (
                    <ServerMapMenuItem className="my-2 pointer-events-none text-muted-foreground">
                      There are no merged service types.
                    </ServerMapMenuItem>
                  ) : (
                    <>
                      {checkedServiceTypes.map((type) => (
                        <ServerMapMenuItem key={type}>
                          <label className="flex items-center flex-1 w-full gap-2 cursor-pointer">
                            <input
                              defaultChecked={true}
                              type="checkbox"
                              onClick={() => {
                                setCheckedServiceTypes((prev) => prev.filter((t) => t !== type));
                                setUnCheckedServiceTypes((prev) => [...prev, type]);
                              }}
                            />
                            <div className="truncate">{type}</div>
                          </label>
                        </ServerMapMenuItem>
                      ))}
                      {unCheckedServiceTypes
                        .filter((t) => allServiceTypes.current?.find((at) => at === t))
                        .map((type) => (
                          <ServerMapMenuItem key={type}>
                            <label className="flex items-center flex-1 w-full gap-2 cursor-pointer">
                              <input
                                type="checkbox"
                                onClick={() => {
                                  setCheckedServiceTypes((prev) => [...prev, type]);
                                  setUnCheckedServiceTypes((prev) =>
                                    prev.filter((t) => t !== type),
                                  );
                                }}
                              />
                              <div className="truncate">{type}</div>
                            </label>
                          </ServerMapMenuItem>
                        ))}
                    </>
                  )}
                  <Separator />
                  <ServerMapMenuItem onClick={reset}>
                    <FaRotate style={{ fill: 'var(--primary)' }} />
                    Reset
                  </ServerMapMenuItem>
                </ServerMapMenuContent>
              )}
              {popperContentType === SERVERMAP_MENU_CONTENT_TYPE.EDGE && (
                <ServerMapMenuContent title={'Filter Transaction'}>
                  <ServerMapMenuItem
                    onClick={() =>
                      handleClickMenuItem(SERVERMAP_MENU_FUNCTION_TYPE.FILTER_TRANSACTION)
                    }
                  >
                    <FaExternalLinkAlt style={{ fill: 'var(--primary)' }} />
                    Open in new tab
                  </ServerMapMenuItem>
                  <Separator />
                  <ServerMapMenuItem
                    onClick={() => handleClickMenuItem(SERVERMAP_MENU_FUNCTION_TYPE.FILTER_WIZARD)}
                  >
                    <FaGear style={{ fill: 'var(--primary)' }} />
                    Configures
                  </ServerMapMenuItem>
                </ServerMapMenuContent>
              )}
              {popperContentType === SERVERMAP_MENU_CONTENT_TYPE.NODE && (
                <ServerMapMenuContent title={'Filter Transaction'}>
                  <ServerMapMenuItem
                    onClick={() => handleClickMenuItem(SERVERMAP_MENU_FUNCTION_TYPE.FILTER_WIZARD)}
                  >
                    <FaGear style={{ fill: 'var(--primary)' }} />
                    Configures
                  </ServerMapMenuItem>
                </ServerMapMenuContent>
              )}
              {popperContentType === SERVERMAP_MENU_CONTENT_TYPE.HOVER_NODE && (
                <ServerMapMenuContent title={'Apdex Score'}>
                  {renderApdexScore()}
                </ServerMapMenuContent>
              )}
              {popperContentType === SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LIST &&
                (() => {
                  const search = serviceGroupSearch.trim().toLowerCase();
                  // 숨긴 자식은 목록에도 보이지 않는다. 고르면 그래프에 없는 노드가 선택된다.
                  const subNodes = (serviceGroupTargetRef.current?.subNodes ?? []).filter(
                    ({ key }) => !isSubNodeHidden(key),
                  );
                  const filteredSubNodes = search
                    ? subNodes.filter((n) => n.applicationName?.toLowerCase().includes(search))
                    : subNodes;
                  return (
                    // w-max는 가장 긴 application 이름만큼 팝업을 넓힌다. 상한을 두지 않으면
                    // 이름이 긴 노드에서 팝업이 map 컨테이너를 넘고, 그 상태로 검색 입력에
                    // 포커스가 가면 브라우저가 map을 왼쪽으로 스크롤한다(위 클램프 주석 참고).
                    <ServerMapMenuContent
                      title={serviceGroupTargetRef.current?.applicationName ?? 'Service Group'}
                      onClose={() => setPopperContentType(undefined)}
                      className="w-max min-w-72 max-w-[22.5rem]"
                    >
                      <div className="px-3 pb-2">
                        <div className="relative">
                          <FaSearch className="absolute -translate-y-1/2 pointer-events-none left-2 top-1/2 text-muted-foreground" />
                          <Input
                            ref={serviceGroupSearchRef}
                            placeholder={t('COMMON.SEARCH_INPUT')}
                            value={serviceGroupSearch}
                            onChange={(e) => setServiceGroupSearch(e.target.value)}
                            className="h-8 pl-7"
                          />
                        </div>
                      </div>
                      <div className="overflow-y-auto max-h-72">
                        {filteredSubNodes.length === 0 ? (
                          <div className="px-3 py-2 text-muted-foreground">
                            {t('COMMON.EMPTY_ON_SEARCH')}
                          </div>
                        ) : (
                          filteredSubNodes.map((subNode) => {
                            const isSelected = subNode.key === selectedSubNodeId;
                            return (
                              <ServerMapMenuItem
                                key={subNode.key}
                                className={cn(isSelected && 'bg-accent font-semibold')}
                                onClick={() => handleClickSubNodeItem(subNode)}
                              >
                                {/* 아이콘은 바로 옆 이름이 말해 주는 것을 되풀이할 뿐이라
                                    스크린 리더에는 읽히지 않게 둔다. */}
                                <img
                                  src={getServerImagePath(subNode)}
                                  alt=""
                                  width={28}
                                  className="shrink-0"
                                />
                                <div className="flex-1 truncate" title={subNode.applicationName}>
                                  {subNode.applicationName}
                                </div>
                                {/* 목록의 Apdex는 map 응답에 실려 온 노드의 값을 그대로 쓴다
                                    (ChartsBoard처럼 노드마다 /getApdexScore를 부르지 않는다).
                                    formula째로 넘겨야 표본이 없어 0으로 온 값을 실패로
                                    칠하지 않는다. */}
                                <ApdexScoreValue apdex={subNode.apdex} className="shrink-0" />
                              </ServerMapMenuItem>
                            );
                          })
                        )}
                      </div>
                    </ServerMapMenuContent>
                  );
                })()}
              {popperContentType === SERVERMAP_MENU_CONTENT_TYPE.SERVICE_GROUP_LINK_LIST &&
                (() => {
                  const search = serviceGroupSearch.trim().toLowerCase();
                  const subLinks = (serviceGroupLinkTargetRef.current?.subLinks ?? []).filter(
                    ({ from, to }) => !isSubNodeHidden(from) && !isSubNodeHidden(to),
                  );
                  const filteredSubLinks = search
                    ? subLinks.filter(
                        (l) =>
                          l.sourceInfo?.applicationName?.toLowerCase().includes(search) ||
                          l.targetInfo?.applicationName?.toLowerCase().includes(search),
                      )
                    : subLinks;
                  // 서비스 그룹 링크의 from/to는 ServiceGroupNode key를 가리키므로,
                  // 그려진 노드에서 찾아 applicationName(=serviceName)을 제목에 사용한다.
                  // 응답의 nodeDataArray가 아니라 mapView에서 찾는 이유: group을 펼치며 다시 묶은
                  // 링크는 한쪽 끝이 펼친 group의 자식 application이라 응답의 최상위 노드에 없다.
                  const linkFromKey = serviceGroupLinkTargetRef.current?.from;
                  const linkToKey = serviceGroupLinkTargetRef.current?.to;
                  const nodes = mapView.nodes;
                  const fromNode = nodes.find((n) => n.key === linkFromKey);
                  const toNode = nodes.find((n) => n.key === linkToKey);
                  const linkTitle = serviceGroupLinkTargetRef.current
                    ? `${fromNode?.applicationName ?? linkFromKey} → ${toNode?.applicationName ?? linkToKey}`
                    : 'Service Group';
                  return (
                    <ServerMapMenuContent
                      title={linkTitle}
                      onClose={() => setPopperContentType(undefined)}
                      className="w-max min-w-80 max-w-[22.5rem]"
                    >
                      <div className="px-3 pb-2">
                        <div className="relative">
                          <FaSearch className="absolute -translate-y-1/2 pointer-events-none left-2 top-1/2 text-muted-foreground" />
                          <Input
                            ref={serviceGroupSearchRef}
                            placeholder={t('COMMON.SEARCH_INPUT')}
                            value={serviceGroupSearch}
                            onChange={(e) => setServiceGroupSearch(e.target.value)}
                            className="h-8 pl-7"
                          />
                        </div>
                      </div>
                      <div className="overflow-y-auto max-h-72">
                        {filteredSubLinks.length === 0 ? (
                          <div className="px-3 py-2 text-muted-foreground">
                            {t('COMMON.EMPTY_ON_SEARCH')}
                          </div>
                        ) : (
                          filteredSubLinks.map((subLink) => {
                            const isSelected = subLink.key === selectedSubLinkId;
                            const fromName = subLink.sourceInfo?.applicationName ?? subLink.from;
                            const toName = subLink.targetInfo?.applicationName ?? subLink.to;
                            return (
                              <ServerMapMenuItem
                                key={subLink.key}
                                className={cn(isSelected && 'bg-accent font-semibold')}
                                onClick={() => onClickSubLink?.(subLink)}
                              >
                                <div
                                  className="flex items-center flex-1 min-w-0 gap-1"
                                  title={`${fromName} → ${toName}`}
                                >
                                  <span className="truncate">{fromName}</span>
                                  <span className="shrink-0 text-muted-foreground">→</span>
                                  <span className="truncate">{toName}</span>
                                </div>
                                <div className="ml-2 text-muted-foreground shrink-0">
                                  {addCommas(subLink.totalCount ?? 0)}
                                </div>
                              </ServerMapMenuItem>
                            );
                          })
                        )}
                      </div>
                    </ServerMapMenuContent>
                  );
                })()}
            </div>
          </ServerMapMenu>
          <ErrorBoundary>
            {error ? (
              <ThrowError error={error} />
            ) : (
              serverMapData.nodes.length > 0 && (
                <ServerMapComponent
                  baseNodeId={baseNodeId}
                  data={serverMapData}
                  renderNode={(node, transactionStatusSVGString, isSelected) => {
                    if (node?.subNodesCount !== undefined) {
                      // 서비스 그룹 노드: 이름은 동그라미 하단(라벨)에 두고, 원은 이중선으로 표현한다.
                      // 두 원 모두 SVG로 직접 그려(바깥 테두리는 숨김) 굵기·간격·색을 제어한다.
                      // 가운데를 가르던 가로선은 없애고 노드 개수를 원 중앙에 배치한다.
                      // 기본은 회색(#ddd), 선택 시에는 하이라이트색(#4A61D1)을 사용한다.
                      // 바깥 원(r=48)은 얇게(1.5), 안쪽 원(r=44)은 굵기 3.
                      const ringColor = isSelected ? '#4A61D1' : '#ddd';
                      return `
                  <circle cx="50" cy="50" r="48" fill="none" stroke="${ringColor}" stroke-width="1.5" />
                  <circle cx="50" cy="50" r="44" fill="none" stroke="${ringColor}" stroke-width="3" />
                  <text x="50" y="50" font-size="22" font-weight="bold" dominant-baseline="central" text-anchor="middle" font-family="Arial, Helvetica, sans-serif">${node.subNodesCount}</text>
                `;
                    }
                    return `
                  ${transactionStatusSVGString}
                  ${
                    node?.apdex?.apdexScore !== undefined &&
                    `<text
                      x="50" y="80"
                      font-size="smaller"
                      dominant-baseline="middle"
                      text-anchor="middle"
                      font-family="Arial, Helvetica, sans-serif"
                    >${(Math.floor(node?.apdex?.apdexScore * 100) / 100).toFixed(2)}</text>`
                  }
                `;
                  }}
                  renderNodeLabel={(node) => {
                    // 묶음 노드는 일부만 숨길 수 있다. 숨긴 노드는 개수에서 뺀다(모두 숨기면 묶음 노드도 숨겨진다).
                    if (nodeFilter && node?.nodes) {
                      return `total: ${getVisibleMergedKeys(nodeFilter, node.nodes).length}`;
                    }
                    return node?.label ?? '';
                  }}
                  renderEdgeLabel={(edge: MergedEdge) => {
                    const groupLink = groupLinkByKey.get(edge?.id);
                    const transactionInfo =
                      (nodeFilter &&
                        groupLink &&
                        getVisibleLinkStatistics(nodeFilter, groupLink)) ||
                      edge?.transactionInfo;
                    if (transactionInfo?.totalCount) {
                      return `${addCommas(transactionInfo.totalCount)}${
                        transactionInfo.avgResponseTime
                          ? ` (${transactionInfo.avgResponseTime} ms)`
                          : ''
                      }`;
                    } else if (edge?.edges) {
                      // 묶음 링크도 숨긴 노드로 가는 링크는 합계에서 뺀다.
                      return `${edge.edges
                        .filter(({ target }) => !nodeFilter || !isNodeHidden(nodeFilter, target))
                        .reduce((acc, curr) => acc + curr.transactionInfo?.totalCount, 0)}`;
                    }
                    return '';
                  }}
                  onHoverNode={handleHoverNode}
                  onClickBackground={handleClickBackground}
                  onClickNode={handleClickNode}
                  onDoubleClickNode={handleDoubleClickNode}
                  onSingleClickNode={handleSingleClickNode}
                  onClickEdge={handleClickEdge}
                  onDataMerged={(mergeInfo) => {
                    setCheckedServiceTypes(mergeInfo.types);
                    onMergedChange?.(mergeInfo);
                  }}
                  cy={(cy) => {
                    cyRef.current = cy;
                  }}
                  hiddenIds={isNodeFilterEnabled ? hiddenIds : undefined}
                  {...props}
                />
              )
            )}
          </ErrorBoundary>
        </>
      )}
    </div>
  );
};
