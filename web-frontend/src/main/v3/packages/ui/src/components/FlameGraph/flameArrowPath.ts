export interface FlamePoint {
  x: number;
  y: number;
}

export interface FlameRect {
  x: number;
  y: number;
  width: number;
  height: number;
}

export interface FlameArrowBounds {
  width: number;
  height: number;
}

// 화살표 선과 다른 노드 사이에 남길 최소 간격(px)
const MARGIN = 5;
// 시작 노드 오른쪽 / 도착 노드 왼쪽에서 곧게 뻗는 길이(px). 옆 노드가 가까우면 그만큼 줄인다.
const LEAD = 20;
const MIN_LEAD = 8;
// 선이 그래프 가장자리에 붙지 않도록 남기는 간격(px)
const BOUNDS_INSET = 2;
// 길 찾기 비용. 1px 이동 = 1. 꺾을 때마다, 그리고 노드 위를 지날 때 1px마다 더한다.
const BEND_COST = 40;
const OVERLAP_COST = 50;
// 길을 찾을 영역을 점점 넓힌다. 겹치지 않는 길을 찾으면 멈춘다. 마지막은 그래프 전체다.
const SEARCH_PADDINGS: FlamePoint[] = [
  { x: 80, y: 60 },
  { x: 300, y: 240 },
  { x: Infinity, y: Infinity },
];
// 한 축의 좌표가 이보다 많으면 계산이 너무 무거워진다. 그때는 노드 가장자리를 바깥쪽으로
// COARSE_STEPS 칸짜리 눈금에 맞춰 좌표 수를 줄인다. 노드가 조금 커 보일 뿐 피해 가는 것은 같다.
const MAX_AXIS_COORDS = 500;
const COARSE_STEPS = 120;
// 이보다 좁은 틈에는 가운데 길을 만들지 않는다.
const MIN_LANE_GAP = 4;
const EPSILON = 1e-6;

export const FLAME_ARROW_RADIUS = 12;
// 화살촉 길이(px). FlameArrow의 marker 폭(8) x 선 굵기(1.25)
export const FLAME_ARROW_HEAD = 10;

// 오른쪽, 아래, 왼쪽, 위
const DX = [1, 0, -1, 0];
const DY = [0, 1, 0, -1];
const RIGHT = 0;
const LEFT = 2;

interface Region {
  left: number;
  top: number;
  right: number;
  bottom: number;
}

interface RouteResult {
  points: FlamePoint[];
  overlap: number;
}

const right = (rect: FlameRect) => rect.x + rect.width;
const bottom = (rect: FlameRect) => rect.y + rect.height;

// y 높이의 가로줄이 rect의 안쪽(테두리 제외)을 지나는지
const coversY = (rect: FlameRect, y: number) => rect.y < y && y < bottom(rect);

const getLead = (room: number, boundsRoom: number) => {
  const lead = room >= LEAD + MARGIN ? LEAD : Math.max(room / 2, Math.min(MIN_LEAD, room));
  // 옆 노드에 막혀 있어도 화살표가 어느 쪽으로 나가는지 보이도록 최소 길이는 남긴다.
  return Math.max(lead, Math.min(MIN_LEAD, boundsRoom));
};

const uniqueSorted = (values: number[]) => {
  const sorted = [...values].sort((a, b) => a - b);
  return sorted.filter((value, i) => i === 0 || value - sorted[i - 1] > EPSILON);
};

// 좌표 사이에 가운데 길을 하나씩 더한다. 노드 사이의 틈 한가운데로 선이 지나갈 수 있게 하기 위해서다.
const withLanes = (coords: number[]) => {
  const lanes: number[] = [];
  for (let i = 1; i < coords.length; i++) {
    if (coords[i] - coords[i - 1] >= MIN_LANE_GAP) {
      lanes.push((coords[i] + coords[i - 1]) / 2);
    }
  }
  return uniqueSorted([...coords, ...lanes]);
};

// value와 같은 좌표의 인덱스. 없으면 value보다 큰 첫 좌표의 인덱스
const indexOf = (coords: number[], value: number) => {
  let low = 0;
  let high = coords.length;
  while (low < high) {
    const mid = (low + high) >> 1;
    if (coords[mid] < value - EPSILON) {
      low = mid + 1;
    } else {
      high = mid;
    }
  }
  return low;
};

// 노드 가장자리를 바깥쪽으로(왼쪽/위는 내리고, 오른쪽/아래는 올려) 같은 간격의 눈금에 맞춘다.
// 노드가 실제보다 작아지지 않으므로, 눈금에 맞춘 노드를 피한 길은 실제 노드도 피한다.
const coarsenBlocks = (blocks: FlameRect[], low: number, high: number, axis: 'x' | 'y') => {
  const step = (high - low) / COARSE_STEPS;
  const snapDown = (value: number) => Math.max(low + Math.floor((value - low) / step) * step, low);
  const snapUp = (value: number) => Math.min(low + Math.ceil((value - low) / step) * step, high);

  return blocks.map((block) => {
    if (axis === 'x') {
      const x = snapDown(block.x);
      return { ...block, x, width: snapUp(right(block)) - x };
    }
    const y = snapDown(block.y);
    return { ...block, y, height: snapUp(bottom(block)) - y };
  });
};

class MinHeap {
  private keys: number[] = [];
  private values: number[] = [];

  get size() {
    return this.keys.length;
  }

  peekKey() {
    return this.keys[0];
  }

  push(key: number, value: number) {
    const { keys, values } = this;
    let i = keys.length;
    keys.push(key);
    values.push(value);
    while (i > 0) {
      const parent = (i - 1) >> 1;
      if (keys[parent] <= key) {
        break;
      }
      keys[i] = keys[parent];
      values[i] = values[parent];
      i = parent;
    }
    keys[i] = key;
    values[i] = value;
  }

  pop() {
    const { keys, values } = this;
    const top = values[0];
    const lastKey = keys.pop() as number;
    const lastValue = values.pop() as number;
    const size = keys.length;
    if (size > 0) {
      let i = 0;
      while (true) {
        let child = 2 * i + 1;
        if (child >= size) {
          break;
        }
        if (child + 1 < size && keys[child + 1] < keys[child]) {
          child++;
        }
        if (keys[child] >= lastKey) {
          break;
        }
        keys[i] = keys[child];
        values[i] = values[child];
        i = child;
      }
      keys[i] = lastKey;
      values[i] = lastValue;
    }
    return top;
  }
}

/**
 * region 안에서 from(오른쪽으로 들어온 상태)부터 to까지 가로/세로 선으로만 이어지는 길을 찾는다.
 * 노드를 피해 가는 길 중 짧고 덜 꺾이는 길을 고른다(A* 탐색).
 * 피할 수 없으면 노드 위를 가장 적게 지나는 길을 고른다.
 */
const searchRoute = (
  from: FlamePoint,
  to: FlamePoint,
  blocks: FlameRect[],
  region: Region,
): RouteResult | undefined => {
  const inRegion = blocks
    .filter(
      (block) =>
        block.x < region.right &&
        right(block) > region.left &&
        block.y < region.bottom &&
        bottom(block) > region.top,
    )
    .map((block) => {
      const left = Math.max(block.x, region.left);
      const top = Math.max(block.y, region.top);
      return {
        x: left,
        y: top,
        width: Math.min(right(block), region.right) - left,
        height: Math.min(bottom(block), region.bottom) - top,
      };
    });

  const axisCoords = (grid: FlameRect[], axis: 'x' | 'y') =>
    axis === 'x'
      ? withLanes(
          uniqueSorted([
            region.left,
            region.right,
            from.x,
            to.x,
            ...grid.flatMap((block) => [block.x, right(block)]),
          ]),
        )
      : withLanes(
          uniqueSorted([
            region.top,
            region.bottom,
            from.y,
            to.y,
            ...grid.flatMap((block) => [block.y, bottom(block)]),
          ]),
        );

  let grid: FlameRect[] = inRegion;
  let xs = axisCoords(grid, 'x');
  if (xs.length > MAX_AXIS_COORDS) {
    grid = coarsenBlocks(grid, region.left, region.right, 'x');
    xs = axisCoords(grid, 'x');
  }
  let ys = axisCoords(grid, 'y');
  if (ys.length > MAX_AXIS_COORDS) {
    grid = coarsenBlocks(grid, region.top, region.bottom, 'y');
    ys = axisCoords(grid, 'y');
  }
  const nx = xs.length;
  const ny = ys.length;

  // 칸(cell)마다 노드가 덮고 있는지 표시한다. 칸 (i, j)는 xs[i]~xs[i+1], ys[j]~ys[j+1] 영역이다.
  const cellCols = nx - 1;
  const cellRows = ny - 1;
  const covered = new Uint8Array(Math.max(cellCols * cellRows, 0));
  grid.forEach((block) => {
    const i0 = indexOf(xs, block.x);
    const i1 = indexOf(xs, right(block));
    const j0 = indexOf(ys, block.y);
    const j1 = indexOf(ys, bottom(block));
    for (let j = j0; j < j1; j++) {
      for (let i = i0; i < i1; i++) {
        covered[j * cellCols + i] = 1;
      }
    }
  });

  // 영역 바깥은 벽으로 본다. 그래야 영역 가장자리에 걸친 노드를 가장자리 선을 따라 지나가지 않는다.
  const isCovered = (i: number, j: number) =>
    i < 0 || j < 0 || i >= cellCols || j >= cellRows || covered[j * cellCols + i] === 1;

  // 선분의 양쪽 칸이 모두 덮여 있으면 그 선분은 노드 위(또는 붙어 있는 두 노드의 경계)를 지난다.
  const isBlocked = (i: number, j: number, dir: number) => {
    if (dir === RIGHT || dir === LEFT) {
      const col = dir === RIGHT ? i : i - 1;
      return isCovered(col, j - 1) && isCovered(col, j);
    }
    const row = DY[dir] > 0 ? j : j - 1;
    return isCovered(i - 1, row) && isCovered(i, row);
  };

  const fromI = indexOf(xs, from.x);
  const fromJ = indexOf(ys, from.y);
  const toI = indexOf(xs, to.x);
  const toJ = indexOf(ys, to.y);

  const stateCount = nx * ny * 4;
  const cost = new Float64Array(stateCount).fill(Infinity);
  const prevState = new Int32Array(stateCount).fill(-1);
  const stateOf = (i: number, j: number, dir: number) => (j * nx + i) * 4 + dir;
  const heuristic = (i: number, j: number) => Math.abs(xs[i] - xs[toI]) + Math.abs(ys[j] - ys[toJ]);

  const heap = new MinHeap();
  const startState = stateOf(fromI, fromJ, RIGHT);
  cost[startState] = 0;
  heap.push(heuristic(fromI, fromJ), startState);

  let bestCost = Infinity;
  let bestState = -1;

  while (heap.size > 0 && heap.peekKey() < bestCost) {
    const state = heap.pop();
    const dir = state % 4;
    const cell = (state - dir) / 4;
    const i = cell % nx;
    const j = (cell - i) / nx;
    const stateCost = cost[state];

    if (i === toI && j === toJ && dir !== LEFT) {
      // 도착 노드로는 오른쪽으로 들어가야 하므로, 다른 방향으로 왔다면 한 번 더 꺾는다.
      const total = stateCost + (dir === RIGHT ? 0 : BEND_COST);
      if (total < bestCost) {
        bestCost = total;
        bestState = state;
      }
    }

    for (let nextDir = 0; nextDir < 4; nextDir++) {
      if (nextDir === (dir + 2) % 4) {
        continue;
      }
      const ni = i + DX[nextDir];
      const nj = j + DY[nextDir];
      if (ni < 0 || nj < 0 || ni >= nx || nj >= ny) {
        continue;
      }
      const length = Math.abs(xs[ni] - xs[i]) + Math.abs(ys[nj] - ys[j]);
      const nextCost =
        stateCost +
        length +
        (isBlocked(i, j, nextDir) ? length * OVERLAP_COST : 0) +
        (nextDir === dir ? 0 : BEND_COST);
      const nextState = stateOf(ni, nj, nextDir);
      if (nextCost < cost[nextState]) {
        cost[nextState] = nextCost;
        prevState[nextState] = state;
        heap.push(nextCost + heuristic(ni, nj), nextState);
      }
    }
  }

  if (bestState === -1) {
    return undefined;
  }

  const points: FlamePoint[] = [];
  let overlap = 0;
  for (let state = bestState; state !== -1; state = prevState[state]) {
    const cell = (state - (state % 4)) / 4;
    const i = cell % nx;
    const j = (cell - i) / nx;
    points.unshift({ x: xs[i], y: ys[j] });

    const prev = prevState[state];
    if (prev !== -1) {
      const prevCell = (prev - (prev % 4)) / 4;
      const pi = prevCell % nx;
      const pj = (prevCell - pi) / nx;
      if (isBlocked(pi, pj, state % 4)) {
        overlap += Math.abs(xs[i] - xs[pi]) + Math.abs(ys[j] - ys[pj]);
      }
    }
  }
  points[0] = from;
  points[points.length - 1] = to;

  return { points, overlap };
};

// 같은 점이 이어지거나, 한 직선 위에 있는 가운데 점을 지운다.
const simplify = (points: FlamePoint[]) => {
  const deduped = points.filter(
    (point, i) =>
      i === 0 ||
      Math.abs(point.x - points[i - 1].x) > EPSILON ||
      Math.abs(point.y - points[i - 1].y) > EPSILON,
  );
  return deduped.filter((point, i) => {
    if (i === 0 || i === deduped.length - 1) {
      return true;
    }
    const prev = deduped[i - 1];
    const next = deduped[i + 1];
    const sameX = Math.abs(prev.x - point.x) < EPSILON && Math.abs(point.x - next.x) < EPSILON;
    const sameY = Math.abs(prev.y - point.y) < EPSILON && Math.abs(point.y - next.y) < EPSILON;
    return !sameX && !sameY;
  });
};

/**
 * 시작 노드의 오른쪽 가운데에서 출발해 도착 노드의 왼쪽 가운데로 들어가는 화살표의 꺾은선 좌표를 구한다.
 * 화면 없이 단위 테스트할 수 있도록 FlameGraph 컴포넌트에서 분리한 순수 계산 로직이다.
 *
 * - 선은 가로/세로로만 꺾이며, 다른 노드와 MARGIN 이상 떨어진 길을 고른다. 모서리는 toFlameArrowPath가 둥글게 만든다.
 * - 시작 노드에서는 오른쪽으로, 도착 노드로는 왼쪽에서 오른쪽으로 곧게 들어간다.
 *   도착 노드가 시작 노드 끝보다 왼쪽에 있으면 노드 사이의 빈 곳으로 돌아서 들어간다.
 * - 옆 노드에 꽉 막혀 겹침을 피할 수 없을 때만, 노드 위를 가장 적게 지나는 길을 고른다.
 *
 * @param nodes 그래프의 모든 노드. source와 target(같은 객체)도 들어 있어도 된다.
 */
export const routeFlameArrow = (
  source: FlameRect,
  target: FlameRect,
  nodes: FlameRect[],
  bounds: FlameArrowBounds,
): FlamePoint[] => {
  const start = { x: right(source), y: source.y + source.height / 2 };
  const end = { x: target.x, y: target.y + target.height / 2 };
  const obstacles = nodes.filter(
    (node) => node !== source && node !== target && node.width > 0 && node.height > 0,
  );

  // 같은 행에서 바로 오른쪽에 있고 사이에 아무것도 없으면 곧게 잇는다.
  // 길 찾기와 같이, 선에서 MARGIN 안쪽에 걸친 노드도 막는 것으로 본다.
  if (
    Math.abs(start.y - end.y) < EPSILON &&
    end.x >= start.x &&
    !obstacles.some(
      (node) =>
        node.y - MARGIN < start.y &&
        start.y < bottom(node) + MARGIN &&
        node.x < end.x &&
        right(node) > start.x,
    )
  ) {
    return [start, end];
  }

  const area: Region = {
    left: BOUNDS_INSET,
    top: BOUNDS_INSET,
    right: Math.max(bounds.width - BOUNDS_INSET, BOUNDS_INSET),
    bottom: Math.max(bounds.height - BOUNDS_INSET, BOUNDS_INSET),
  };

  // 시작 노드 오른쪽 / 도착 노드 왼쪽에 곧게 뻗을 수 있는 빈 공간
  const roomRight = obstacles
    .filter((node) => coversY(node, start.y) && right(node) > start.x)
    .reduce((room, node) => Math.min(room, Math.max(node.x - start.x, 0)), Infinity);
  const roomLeft = obstacles
    .filter((node) => coversY(node, end.y) && node.x < end.x)
    .reduce((room, node) => Math.min(room, Math.max(end.x - right(node), 0)), Infinity);
  const startBoundsRoom = Math.max(area.right - start.x, 0);
  const endBoundsRoom = Math.max(end.x - area.left, 0);
  const from = {
    x: start.x + getLead(Math.min(roomRight, startBoundsRoom), startBoundsRoom),
    y: start.y,
  };
  const to = {
    x: end.x - getLead(Math.min(roomLeft, endBoundsRoom), endBoundsRoom),
    y: end.y,
  };

  // 다른 노드는 MARGIN만큼 부풀려 선이 붙지 않게 한다.
  // 시작/도착 노드는 위아래만 부풀린다. 좌우를 부풀리면 노드 가장자리에서 나가고 들어오는 선이 막힌다.
  const blocks: FlameRect[] = [
    ...obstacles.map((node) => ({
      x: node.x - MARGIN,
      y: node.y - MARGIN,
      width: node.width + 2 * MARGIN,
      height: node.height + 2 * MARGIN,
    })),
    ...[source, target].map((node) => ({
      x: node.x,
      y: node.y - MARGIN,
      width: node.width,
      height: node.height + 2 * MARGIN,
    })),
  ];

  let best: RouteResult | undefined;
  for (const padding of SEARCH_PADDINGS) {
    const region: Region = {
      left: Math.max(Math.min(start.x, end.x, from.x, to.x) - padding.x, area.left),
      top: Math.max(Math.min(start.y, end.y) - padding.y, area.top),
      right: Math.min(Math.max(start.x, end.x, from.x, to.x) + padding.x, area.right),
      bottom: Math.min(Math.max(start.y, end.y) + padding.y, area.bottom),
    };
    const result = searchRoute(from, to, blocks, region);
    if (result && (!best || result.overlap < best.overlap)) {
      best = result;
    }
    if (best && best.overlap < EPSILON) {
      break;
    }
  }

  if (!best) {
    // 길 찾기는 노드 위를 지나는 길도 비용을 매겨 고르므로 언제나 결과가 있다. 만일을 위한 안전장치다.
    const midX = (from.x + to.x) / 2;
    const midY = (from.y + to.y) / 2;
    const middle =
      to.x >= from.x
        ? [
            { x: midX, y: from.y },
            { x: midX, y: to.y },
          ]
        : [from, { x: from.x, y: midY }, { x: to.x, y: midY }, to];
    return simplify([start, ...middle, end]);
  }

  return simplify([start, ...best.points, end]);
};

/**
 * 꺾은선을 모서리가 둥근 SVG path로 바꾼다.
 * 마지막 구간은 화살촉이 똑바로 들어가도록 화살촉 길이만큼 곧게 남긴다.
 */
export const toFlameArrowPath = (
  points: FlamePoint[],
  radius = FLAME_ARROW_RADIUS,
  headLength = FLAME_ARROW_HEAD,
) => {
  if (points.length < 2) {
    return '';
  }

  const format = (point: FlamePoint) => `${point.x},${point.y}`;
  const distance = (a: FlamePoint, b: FlamePoint) => Math.hypot(b.x - a.x, b.y - a.y);
  const toward = (from: FlamePoint, to: FlamePoint, length: number) => {
    const total = distance(from, to);
    return {
      x: from.x + ((to.x - from.x) * length) / total,
      y: from.y + ((to.y - from.y) * length) / total,
    };
  };

  const last = points.length - 1;
  let path = `M ${format(points[0])}`;
  for (let k = 1; k < last; k++) {
    const corner = points[k];
    const lengthIn = distance(points[k - 1], corner);
    const lengthOut = distance(corner, points[k + 1]);
    // 이웃한 모서리와 곡선이 겹치지 않도록 구간의 절반까지만 쓴다. 처음/마지막 구간은 반대쪽에 모서리가 없다.
    const maxIn = k === 1 ? lengthIn : lengthIn / 2;
    const maxOut = k === last - 1 ? lengthOut - headLength : lengthOut / 2;
    const r = Math.max(Math.min(radius, maxIn, maxOut), 0);

    if (r === 0) {
      path += ` L ${format(corner)}`;
    } else {
      path += ` L ${format(toward(corner, points[k - 1], r))}`;
      path += ` Q ${format(corner)} ${format(toward(corner, points[k + 1], r))}`;
    }
  }
  path += ` L ${format(points[last])}`;

  return path;
};
