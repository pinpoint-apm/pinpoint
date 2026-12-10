import { FlameNodeType } from './FlameNode';
import { flameGraphDefaultConfig } from './FlameGraphConfigContext';

export interface FlameNodeLayoutOptions {
  start: number;
  widthRatio: number;
  yOffset: number;
  config: typeof flameGraphDefaultConfig;
}

// 부동소수점 오차로 맞닿은 노드(앞 노드의 끝 == 뒤 노드의 시작)가 겹친다고 판단되지 않게 하는 여유값(px)
const EPSILON = 1e-6;

type Range = [start: number, end: number];

// 한 행에서 이미 차지한 x 구간들(시작 위치 순으로 정렬, 서로 겹치지 않음)
type Row = Range[];

// row에 [x, end) 구간을 놓을 수 있으면 삽입 위치를, 겹치면 -1을 반환한다.
const findInsertIndex = (row: Row, x: number, end: number) => {
  let low = 0;
  let high = row.length;
  while (low < high) {
    const mid = (low + high) >> 1;
    if (row[mid][0] < x) {
      low = mid + 1;
    } else {
      high = mid;
    }
  }

  const prev = row[low - 1];
  const next = row[low];
  if (prev && prev[1] - EPSILON > x) {
    return -1;
  }
  if (next && next[0] + EPSILON < end) {
    return -1;
  }
  return low;
};

/**
 * 노드와 하위 노드들의 위치(x, y)와 크기(width, height)를 정하고, 사용한 행 수를 반환한다.
 * 화면 없이 단위 테스트할 수 있도록 FlameGraph 컴포넌트에서 분리한 순수 계산 로직이다.
 *
 * - x는 항상 시작 시각으로만 정한다. 노드가 실제 시각과 다른 곳에 그려지지 않게 하기 위해서다.
 * - 아주 짧은 호출(0ms 등)도 보이고 클릭할 수 있도록 최소 폭(config.width.minNode)을 보장한다.
 * - 최소 폭 때문에 노드끼리 겹치면(같은 시각에 시작한 0ms 호출 등) 옆으로 밀지 않고, 겹치지 않는
 *   가장 가까운 아래 행에 그린다. 하위 노드는 항상 자기 부모보다 아래 행에 그린다.
 *   겹침이 없으면 행은 트리 깊이와 같다.
 */
export const layoutFlameNodes = <T>(nodes: FlameNodeType<T>[], options: FlameNodeLayoutOptions) => {
  const { start, widthRatio, yOffset, config } = options;
  const { height, width, padding } = config;
  const rows: Row[] = [];

  const place = (siblings: FlameNodeType<T>[], minRow: number) => {
    // 배열 순서(렌더링 순서)는 그대로 두고, 위치 계산만 시작 시각 순으로 한다.
    [...siblings]
      .sort((a, b) => a.start - b.start)
      .forEach((node) => {
        const x = (node.start - start) * widthRatio + padding.left;
        const nodeWidth = Math.max(node.duration * widthRatio, width.minNode);
        const end = x + nodeWidth;

        let row = minRow;
        let insertIndex = -1;
        while (insertIndex === -1) {
          rows[row] = rows[row] || [];
          insertIndex = findInsertIndex(rows[row], x, end);
          if (insertIndex === -1) {
            row++;
          }
        }
        rows[row].splice(insertIndex, 0, [x, end]);

        node.x = x;
        node.y = row * height.node + yOffset + padding.top;
        node.width = nodeWidth;
        node.height = height.node;

        place(node.children || [], row + 1);
      });
  };

  place(nodes, 0);
  return rows.length;
};
