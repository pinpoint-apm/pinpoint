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
import { TraceViewerData } from '@pinpoint-fe/ui/src/constants';
import { FlameArrow } from './FlameArrow';

export interface FlameGraphProps<T> extends Pick<
  FlameNodeProps<T>,
  'customNodeStyle' | 'customTextStyle' | 'onClickNode'
> {
  data: FlameNodeType<T>[][];
  start?: number;
  end?: number;
  nodeFlows?: {
    prev: string[];
    selected?: string;
    next: string[];
  };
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
  const [arrows, setArrows] = React.useState({
    prev: [] as FlameNodeType<T>[],
    selected: undefined as FlameNodeType<T> | undefined,
    next: [] as FlameNodeType<T>[],
  });

  const containerRef = React.useRef<HTMLDivElement>(null);
  const svgRef = React.useRef<SVGSVGElement>(null);
  const [width, setWidth] = React.useState(0);
  const containerHeight = getContainerHeight();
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
        setWidth(containerRef.current?.clientWidth || containerWidth);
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

  React.useEffect(() => {
    if (!nodeFlows?.selected || (nodeFlows?.prev?.length === 0 && nodeFlows?.next?.length === 0)) {
      setArrows({
        prev: [],
        selected: undefined,
        next: [],
      });
      return;
    }
  }, [nodeFlows]);

  const styleArrow = React.useCallback(
    (node: FlameNodeType<T>) => {
      const detail = node?.detail as TraceViewerData.TraceEvent | undefined;

      if (nodeFlows?.selected && nodeFlows?.selected === detail?.args?.id) {
        return {
          type: 'selected',
          node,
        };
      }

      if (detail?.args?.id && nodeFlows?.prev?.includes(detail?.args?.id)) {
        return {
          type: 'prev',
          node,
        };
      }

      if (detail?.args?.id && nodeFlows?.next?.includes(detail?.args?.id)) {
        return {
          type: 'next',
          node,
        };
      }

      for (const child of node.children || []) {
        return styleArrow(child);
      }

      return;
    },
    [nodeFlows],
  );

  const styleNode = (node: FlameNodeType<T>, depth = 0, xOffset = 0, yOffset = 0) => {
    const children = node.children || [];
    const { height, padding } = config;
    const widthPerNode = Math.max(node.duration * widthRatio, config.width.minNode);
    node.x = (node.start - start) * widthRatio + padding.left;
    node.y = depth * height.node + yOffset + padding.top;
    node.width = widthPerNode;
    node.height = height.node;
    let currentXOffset = xOffset;

    children.forEach((child) => {
      styleNode(child, depth + 1, currentXOffset, yOffset);
      currentXOffset += widthPerNode;
    });
  };

  const dataForRender = React.useMemo(() => {
    let pd = 0;
    const prevNodes: FlameNodeType<T>[] = [];
    const nextNodes: FlameNodeType<T>[] = [];
    let selectedNode;

    const returnData = data.map((group, i) => {
      if (i === 0) pd = 0;
      else {
        const prevGroupMaxDepth = Math.max(...data[i - 1].map((node) => getMaxDepth(node)));
        pd = prevGroupMaxDepth + pd + 1;
      }

      // node별 렌더링
      return group.map((node) => {
        const { height, padding, color } = config;
        const newNode = cloneDeep(node);
        const yOffset = pd * height.node + padding.group * i;

        styleNode(newNode, 0, 0, yOffset);
        const temp = styleArrow(newNode);

        if (temp?.type === 'selected') {
          selectedNode = temp.node;
        } else if (temp?.type === 'prev') {
          prevNodes.push(temp.node);
        } else if (temp?.type === 'next') {
          nextNodes.push(temp.node);
        }

        return {
          ...newNode,
          yOffset,
          color,
          padding,
        };
      });
    });

    setArrows({
      prev: prevNodes,
      selected: selectedNode,
      next: nextNodes,
    });

    return returnData;
  }, [data, config, widthRatio, start]);

  function getContainerHeight() {
    const { height, padding } = config;

    return data.reduce((acc, group) => {
      const groupHeights = group.map(
        (node) => (getMaxDepth(node) + 1) * height.node + padding.group,
      );
      return acc + Math.max(...groupHeights);
    }, 2 * padding.bottom);
  }

  function getMaxDepth(node: FlameNodeType<T>, depth = 0) {
    let MaxDepth = depth;

    node.children.forEach((child) => {
      const childDepth = getMaxDepth(child, depth + 1);

      MaxDepth = Math.max(MaxDepth, childDepth);
    });

    return MaxDepth;
  }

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
            {arrows.next.map((nextNode, i) => {
              return (
                <FlameArrow
                  key={i}
                  x1={(arrows?.selected?.x || 0) + (arrows?.selected?.width || 0)}
                  y1={(arrows?.selected?.y || 0) + (arrows?.selected?.height || 0) / 2}
                  x2={nextNode?.x}
                  y2={(nextNode?.y || 0) + (nextNode?.height || 0) / 2}
                />
              );
            })}
            {arrows.prev.map((prevNode, i) => {
              return (
                <FlameArrow
                  key={i}
                  x1={(prevNode?.x || 0) + (prevNode?.width || 0)}
                  y1={(prevNode?.y || 0) + (prevNode?.height || 0) / 2}
                  x2={arrows?.selected?.x}
                  y2={(arrows?.selected?.y || 0) + (arrows?.selected?.height || 0) / 2}
                />
              );
            })}
          </svg>
        </div>
      </div>
    </FlameGraphConfigContext.Provider>
  );
};
