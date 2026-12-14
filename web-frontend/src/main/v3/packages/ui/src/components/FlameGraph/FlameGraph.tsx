import React from 'react';
import { createPortal } from 'react-dom';
import throttle from 'lodash/throttle';
import cloneDeep from 'lodash/cloneDeep';
import { FlameNode, FlameNodeType, FlameNodeProps } from './FlameNode';
import { FlameAxis } from './FlameAxis';
import { FlameGraphConfigContext, flameGraphDefaultConfig } from './FlameGraphConfigContext';
import { FlameTimeline } from './FlameTimeline';
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from '../ui';
import { GoZoomIn, GoZoomOut } from 'react-icons/go';
import { Button } from '../ui';
import { FlameArrow } from './FlameArrow';
import { layoutFlameNodes } from './flameNodeLayout';
import { findFlameArrowNodes, FlameNodeFlows } from './flameArrowNodes';
import { FlamePoint, FlameRect, routeFlameArrow } from './flameArrowPath';

export interface FlameGraphProps<T> extends Pick<
  FlameNodeProps<T>,
  'customNodeStyle' | 'customTextStyle' | 'onClickNode'
> {
  data: FlameNodeType<T>[][];
  start?: number;
  end?: number;
  nodeFlows?: FlameNodeFlows;
  // Optional DOM node to portal the graph controls into, so they share one row with the host's
  // own toolbar instead of floating above the graph and overlapping it.
  toolbarSlot?: HTMLElement | null;
  // Host-supplied controls sharing the toolbar row, placed before / after the zoom buttons.
  toolbarStart?: React.ReactNode;
  toolbarEnd?: React.ReactNode;
}

export const FlameGraph = <T,>({
  data,
  start = 0,
  end = 0,
  nodeFlows,
  onClickNode,
  customNodeStyle,
  customTextStyle,
  toolbarSlot,
  toolbarStart,
  toolbarEnd,
}: FlameGraphProps<T>) => {
  const widthOffset = end - start || 1;
  const [config] = React.useState(flameGraphDefaultConfig);
  const [zoom, setZoom] = React.useState(1);

  const containerRef = React.useRef<HTMLDivElement>(null);
  const svgRef = React.useRef<SVGSVGElement>(null);
  const [width, setWidth] = React.useState(0);
  const containerWidth = width * zoom;
  const widthRatio = (containerWidth - config.padding.left - config.padding.right) / widthOffset;
  const [scrollLeft, setScrollLeft] = React.useState(0);

  React.useEffect(() => {
    setScrollLeft(0);
  }, [data]);

  // 아직 화면에 반영되지 않은 zoom / scrollLeft 값.
  // wheel 이벤트가 렌더링보다 빠르게 연달아 들어와도 최신 값을 기준으로 계산하기 위해 ref로 관리한다.
  const zoomRef = React.useRef(zoom);
  const pendingScrollLeftRef = React.useRef<number | null>(null);
  // 여러 wheel 이벤트가 한 번에 렌더링되어 zoom이 제자리로 돌아와도(확대 후 다시 축소)
  // 남은 scrollLeft를 반드시 적용하도록, zoom 요청마다 값을 올려 아래 layout effect를 깨운다.
  const [zoomRequestId, setZoomRequestId] = React.useState(0);

  // anchorX(컨테이너 기준 x좌표) 아래에 있던 지점이 zoom 이후에도 같은 위치에 남도록 zoom을 변경한다.
  const zoomAt = React.useCallback(
    (getNextZoom: (prevZoom: number) => number, anchorX?: number) => {
      const container = containerRef.current;
      if (!container) {
        return;
      }

      const prevZoom = zoomRef.current;
      const nextZoom = getNextZoom(prevZoom);
      if (nextZoom === prevZoom) {
        return;
      }

      const viewWidth = container.clientWidth;
      const { left, right } = flameGraphDefaultConfig.padding;
      const horizontalPadding = left + right;
      const prevContentWidth = viewWidth * prevZoom - horizontalPadding;
      const nextContentWidth = viewWidth * nextZoom - horizontalPadding;
      const anchor = anchorX ?? viewWidth / 2;
      const prevScrollLeft = pendingScrollLeftRef.current ?? container.scrollLeft;

      // padding을 제외한 그래프 영역에서 anchor 지점이 차지하는 비율을 유지한다.
      const ratio = prevContentWidth > 0 ? nextContentWidth / prevContentWidth : 1;
      const nextScrollLeft = left + (prevScrollLeft + anchor - left) * ratio - anchor;

      zoomRef.current = nextZoom;
      pendingScrollLeftRef.current = Math.max(0, nextScrollLeft);
      setZoom(nextZoom);
      setZoomRequestId((prevId) => prevId + 1);
    },
    [],
  );

  // 늘어난 너비가 DOM에 반영된 직후(paint 전)에 scrollLeft를 적용해야 브라우저가 값을 잘라내지 않는다.
  React.useLayoutEffect(() => {
    const container = containerRef.current;
    const pendingScrollLeft = pendingScrollLeftRef.current;
    if (!container || pendingScrollLeft === null) {
      return;
    }

    pendingScrollLeftRef.current = null;
    container.scrollLeft = pendingScrollLeft;
    setScrollLeft(container.scrollLeft);
  }, [zoomRequestId]);

  React.useEffect(() => {
    const handleWheel = (event: WheelEvent) => {
      if (event.metaKey) {
        event.preventDefault();

        const container = containerRef.current;
        if (!container) {
          return;
        }

        const rect = container.getBoundingClientRect();
        const mouseX = event.clientX - rect.left;

        zoomAt((prevZoom) => Math.max(1, prevZoom - event.deltaY * 0.01), mouseX);
        return;
      }

      setScrollLeft(containerRef.current?.scrollLeft || 0);
    };

    const container = containerRef.current;

    container?.addEventListener('wheel', handleWheel);

    return () => {
      container?.removeEventListener('wheel', handleWheel);
    };
  }, [zoomAt]);

  React.useEffect(() => {
    if (containerRef.current) {
      const throttledCalculateHeight = throttle(() => {
        // 마운트 시점의 containerWidth(width 초기값 0 * zoom)는 언제나 0이었다. 같은 값을 그대로 쓴다.
        setWidth(containerRef.current?.clientWidth || 0);
      }, 200);

      const resizeObserver = new ResizeObserver(() => {
        throttledCalculateHeight();
      });

      resizeObserver.observe(containerRef.current);

      return () => {
        resizeObserver.disconnect();
      };
    }
  }, []);

  const { dataForRender, containerHeight } = React.useMemo(() => {
    const { height, padding, color } = config;
    // 앞 그룹들이 사용한 행 수의 합. 겹친 노드가 아래 행으로 내려가므로 트리 깊이가 아니라 실제 행 수로 센다.
    let rowOffset = 0;
    let groupsHeight = 0;

    const returnData = data.map((group, i) => {
      const yOffset = rowOffset * height.node + padding.group * i;
      const newGroup = cloneDeep(group);
      const rowCount = layoutFlameNodes(newGroup, { start, widthRatio, yOffset, config });
      rowOffset += rowCount;
      groupsHeight += rowCount * height.node + padding.group;

      // node별 렌더링
      return newGroup.map((newNode) => {
        return {
          ...newNode,
          yOffset,
          color,
          padding,
        };
      });
    });

    return {
      dataForRender: returnData,
      containerHeight: groupsHeight + 2 * padding.bottom,
    };
  }, [data, config, widthRatio, start]);

  // 화살표는 노드 위치와 따로 계산한다. 위치 계산에 묶어 두면 노드를 클릭해도(nodeFlows가 바뀌어도)
  // 다시 계산되지 않아, 화면 폭이 바뀌는 첫 클릭에서만 우연히 화살표가 그려졌다.
  const arrows = React.useMemo(
    () => findFlameArrowNodes(dataForRender, nodeFlows),
    [dataForRender, nodeFlows],
  );

  // 화살표가 다른 노드를 피해 가도록, 그려진 모든 노드의 위치를 보고 길을 정한다.
  const arrowRoutes = React.useMemo(() => {
    const { selected } = arrows;
    if (!selected || containerWidth <= 0) {
      return [];
    }

    const rects = new Map<FlameNodeType<T>, FlameRect>();
    const collect = (node: FlameNodeType<T>) => {
      rects.set(node, {
        x: node.x || 0,
        y: node.y || 0,
        width: node.width || 0,
        height: node.height || 0,
      });
      (node.children || []).forEach(collect);
    };
    dataForRender.forEach((group) => group.forEach(collect));

    const nodes = [...rects.values()];
    const bounds = { width: containerWidth, height: containerHeight };
    const route = (source: FlameNodeType<T>, target: FlameNodeType<T>): FlamePoint[] => {
      const sourceRect = rects.get(source);
      const targetRect = rects.get(target);
      return sourceRect && targetRect ? routeFlameArrow(sourceRect, targetRect, nodes, bounds) : [];
    };

    return [
      ...arrows.next.map((nextNode) => route(selected, nextNode)),
      ...arrows.prev.map((prevNode) => route(prevNode, selected)),
    ];
  }, [arrows, dataForRender, containerWidth, containerHeight]);

  function handleZoomClick(type: 'in' | 'out') {
    // 버튼으로 zoom 할 때는 현재 보이는 영역의 가운데를 기준으로 한다.
    zoomAt((prevZoom) => (type === 'in' ? prevZoom + 1 : Math.max(1, prevZoom - 1)));
  }

  const toolbar = (
    <div className="flex flex-wrap items-center justify-end gap-1">
      {toolbarStart}
      <TooltipProvider>
        <Tooltip delayDuration={0}>
          <TooltipTrigger asChild>
            <div className="space-x-1">
              <Button
                variant={'outline'}
                size="sm"
                className="h-7"
                onClick={() => handleZoomClick('in')}
              >
                <GoZoomIn size={15} />
              </Button>
              <Button
                variant={'outline'}
                size="sm"
                className="h-7"
                onClick={() => handleZoomClick('out')}
              >
                <GoZoomOut size={15} />
              </Button>
            </div>
          </TooltipTrigger>
          <TooltipContent>Zoom In/Out: Command + Scroll</TooltipContent>
        </Tooltip>
      </TooltipProvider>
      {toolbarEnd}
    </div>
  );

  return (
    <FlameGraphConfigContext.Provider value={{ config }}>
      {toolbarSlot ? (
        createPortal(toolbar, toolbarSlot)
      ) : (
        <div className="absolute right-4 -top-10">{toolbar}</div>
      )}
      <div className="relative w-full h-full overflow-x-auto" ref={containerRef}>
        <svg width={containerWidth} height={config.height.timeline} className="shadow-md">
          <FlameTimeline width={containerWidth} start={start} end={end} zoom={zoom} />
        </svg>
        <div className="w-fit h-[calc(100%-3rem)] overflow-y-auto overflow-x-hidden">
          <svg width={containerWidth} height={containerHeight} ref={svgRef}>
            <FlameAxis width={containerWidth} zoom={zoom} />
            {containerWidth &&
              // group별 렌더링
              dataForRender.map((group, _i) => {
                // node별 렌더링
                return group.map((node) => {
                  return (
                    <React.Fragment key={node.id}>
                      <FlameNode
                        scrollLeft={scrollLeft}
                        node={node}
                        svgRef={svgRef as React.RefObject<SVGSVGElement>}
                        customNodeStyle={customNodeStyle}
                        customTextStyle={customTextStyle}
                        onClickNode={onClickNode}
                      />
                      <line
                        x1={0}
                        y1={node?.yOffset - node?.padding?.group / 2 + node?.padding?.top}
                        x2={containerWidth}
                        y2={node?.yOffset - node?.padding.group / 2 + node?.padding.top}
                        stroke={node?.color.axis}
                      />
                    </React.Fragment>
                  );
                });
              })}
            {arrowRoutes.map((points, i) => (
              <FlameArrow key={i} points={points} />
            ))}
          </svg>
        </div>
      </div>
    </FlameGraphConfigContext.Provider>
  );
};
