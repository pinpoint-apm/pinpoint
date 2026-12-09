import { FlameNodeType } from './FlameNode';
import { flameGraphDefaultConfig } from './FlameGraphConfigContext';

export interface FlameNodeLayoutOptions {
  start: number;
  widthRatio: number;
  yOffset: number;
  config: typeof flameGraphDefaultConfig;
}

/**
 * 노드와 하위 노드들의 위치(x, y)와 크기(width, height)를 정한다.
 * 화면 없이 단위 테스트할 수 있도록 FlameGraph 컴포넌트에서 분리한 순수 계산 로직이다.
 *
 * - 아주 짧은 호출(0ms 등)도 보이고 클릭할 수 있도록 최소 폭(config.width.minNode)을 보장한다.
 * - 최소 폭 때문에 형제 노드끼리 겹치면(같은 시각에 시작한 0ms 호출 등) 뒤 노드를 앞 노드의 오른쪽으로 밀어,
 *   모든 노드가 가려지지 않고 클릭할 수 있게 한다. 밀린 만큼 하위 노드들도 함께 이동한다.
 */
export const layoutFlameNodes = <T>(
  nodes: FlameNodeType<T>[],
  options: FlameNodeLayoutOptions,
  depth = 0,
  xShift = 0,
) => {
  const { start, widthRatio, yOffset, config } = options;
  const { height, width, padding } = config;
  let prevEnd = -Infinity;

  // 배열 순서(렌더링 순서)는 그대로 두고, 위치 계산만 시작 시각 순으로 한다.
  [...nodes]
    .sort((a, b) => a.start - b.start)
    .forEach((node) => {
      const x = (node.start - start) * widthRatio + padding.left + xShift;
      const overlap = Math.max(prevEnd - x, 0);

      node.x = x + overlap;
      node.y = depth * height.node + yOffset + padding.top;
      node.width = Math.max(node.duration * widthRatio, width.minNode);
      node.height = height.node;

      layoutFlameNodes(node.children || [], options, depth + 1, xShift + overlap);
      prevEnd = node.x + node.width;
    });
};
