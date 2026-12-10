import { describe, expect, test } from 'vitest';
import { FlameNodeType } from './FlameNode';
import { flameGraphDefaultConfig } from './FlameGraphConfigContext';
import { layoutFlameNodes } from './flameNodeLayout';
import { FlamePoint, FlameRect, routeFlameArrow, toFlameArrowPath } from './flameArrowPath';

const rect = (x: number, y: number, width: number, height = 20): FlameRect => ({
  x,
  y,
  width,
  height,
});

const bounds = { width: 1000, height: 600 };

// 가로/세로 선분이 rect의 안쪽(테두리 제외)을 지나는 길이
const overlapLength = (a: FlamePoint, b: FlamePoint, r: FlameRect) => {
  if (a.y === b.y) {
    if (a.y <= r.y || a.y >= r.y + r.height) {
      return 0;
    }
    const from = Math.max(Math.min(a.x, b.x), r.x);
    const to = Math.min(Math.max(a.x, b.x), r.x + r.width);
    return Math.max(to - from, 0);
  }
  if (a.x <= r.x || a.x >= r.x + r.width) {
    return 0;
  }
  const from = Math.max(Math.min(a.y, b.y), r.y);
  const to = Math.min(Math.max(a.y, b.y), r.y + r.height);
  return Math.max(to - from, 0);
};

const totalOverlap = (points: FlamePoint[], rects: FlameRect[]) =>
  points
    .slice(1)
    .reduce(
      (sum, point, i) =>
        sum + rects.reduce((acc, r) => acc + overlapLength(points[i], point, r), 0),
      0,
    );

const expectWellFormed = (points: FlamePoint[], source: FlameRect, target: FlameRect) => {
  const first = points[0];
  const second = points[1];
  const beforeLast = points[points.length - 2];
  const last = points[points.length - 1];

  // 시작 노드의 오른쪽 가운데에서 오른쪽으로 나간다.
  expect(first).toEqual({ x: source.x + source.width, y: source.y + source.height / 2 });
  expect(second.y).toBe(first.y);
  expect(second.x).toBeGreaterThan(first.x);
  // 도착 노드의 왼쪽 가운데로 왼쪽에서 들어간다.
  expect(last).toEqual({ x: target.x, y: target.y + target.height / 2 });
  expect(beforeLast.y).toBe(last.y);
  expect(beforeLast.x).toBeLessThan(last.x);
  // 가로/세로 선으로만 이어진다.
  points.slice(1).forEach((point, i) => {
    expect(point.x === points[i].x || point.y === points[i].y).toBe(true);
  });
};

describe('routeFlameArrow', () => {
  test('should draw a straight line when the target is right next to the source in the same row', () => {
    const source = rect(10, 10, 50);
    const target = rect(100, 10, 50);

    expect(routeFlameArrow(source, target, [source, target], bounds)).toEqual([
      { x: 60, y: 20 },
      { x: 100, y: 20 },
    ]);
  });

  test('should route from the right middle of the source to the left middle of the target', () => {
    const source = rect(10, 10, 50);
    const target = rect(200, 100, 50);

    const points = routeFlameArrow(source, target, [source, target], bounds);

    expectWellFormed(points, source, target);
    // 아래로 내려가 다시 오른쪽으로 들어가는 S자: 꺾는 곳은 둘
    expect(points).toHaveLength(4);
  });

  test('should go around a node lying between the source and the target', () => {
    const source = rect(10, 10, 50);
    const target = rect(300, 10, 50);
    const wall = rect(150, 0, 50, 60);
    const nodes = [source, target, wall];

    const points = routeFlameArrow(source, target, nodes, bounds);

    expectWellFormed(points, source, target);
    expect(totalOverlap(points, [wall])).toBe(0);
  });

  test('should loop back without crossing nodes when the target starts before the source ends', () => {
    // 부모(0~200) 아래의 자식(source)이 끝나기 전에 다른 그룹의 노드(target)가 시작한다.
    const parent = rect(10, 10, 200);
    const source = rect(10, 30, 80);
    const target = rect(60, 80, 60);
    const targetChild = rect(60, 100, 60);
    const nodes = [parent, source, target, targetChild];

    const points = routeFlameArrow(source, target, nodes, bounds);

    expectWellFormed(points, source, target);
    expect(totalOverlap(points, nodes)).toBe(0);
  });

  test('should keep away from other nodes by a margin', () => {
    const source = rect(10, 10, 50);
    const target = rect(300, 10, 50);
    const wall = rect(150, 0, 50, 60);

    const points = routeFlameArrow(source, target, [source, target, wall], bounds);
    const grown = { x: wall.x - 4, y: wall.y - 4, width: wall.width + 8, height: wall.height + 8 };

    expect(totalOverlap(points, [grown])).toBe(0);
  });

  test('should cross as little as possible when the target is boxed in', () => {
    const source = rect(10, 10, 50);
    const target = rect(300, 100, 50);
    // 도착 노드의 왼쪽에 붙은 노드: 화살표가 들어갈 틈이 없다.
    const neighbor = rect(200, 100, 100);
    const nodes = [source, target, neighbor];

    const points = routeFlameArrow(source, target, nodes, bounds);

    expect(points[0]).toEqual({ x: 60, y: 20 });
    expect(points[points.length - 1]).toEqual({ x: 300, y: 110 });
    // 위에서 행의 가운데까지 내려오는 10px + 곧게 들어가는 최소 길이 8px
    expect(totalOverlap(points, [neighbor])).toBeLessThanOrEqual(18);
  });

  test('should avoid every node in a laid-out flame graph', () => {
    // 화면에서 문제가 됐던 모양: handle(Http...)에서 두 비동기 호출로 이어진다.
    const { config } = { config: flameGraphDefaultConfig };
    const node = (
      id: string,
      start: number,
      duration: number,
      children: FlameNodeType<null>[] = [],
    ): FlameNodeType<null> => ({ id, name: id, start, duration, detail: null, children });

    const handle = node('handle', 0, 1);
    const async1 = node('async1', 1, 1, [node('h1', 1, 1, [node('get', 1, 1)])]);
    const async2 = node('async2', 2, 1, [node('h2', 2, 1)]);
    const groups = [[node('vertx', 0, 10, [handle])], [async1], [async2]];

    let rowOffset = 0;
    groups.forEach((group, i) => {
      const yOffset = rowOffset * config.height.node + config.padding.group * i;
      rowOffset += layoutFlameNodes(group, { start: 0, widthRatio: 80, yOffset, config });
    });

    const all: FlameNodeType<null>[] = [];
    const collect = (n: FlameNodeType<null>) => {
      all.push(n);
      n.children.forEach(collect);
    };
    groups.forEach((group) => group.forEach(collect));
    const rects = new Map(all.map((n) => [n, rect(n.x!, n.y!, n.width!, n.height!)]));
    const nodes = [...rects.values()];
    const height = rowOffset * config.height.node + config.padding.group * groups.length;

    [async1, async2].forEach((target) => {
      const source = rects.get(handle)!;
      const targetRect = rects.get(target)!;
      const points = routeFlameArrow(source, targetRect, nodes, { width: 900, height });

      expectWellFormed(points, source, targetRect);
      expect(totalOverlap(points, nodes)).toBe(0);
    });
  });

  test('should leave room for a straight entry when the target is at the left edge of the graph', () => {
    // 화면에서 뭉개졌던 모양: 그래프 맨 왼쪽(시작 시각 0)에 있는 노드로 아래에서 돌아 들어온다.
    const left = flameGraphDefaultConfig.padding.left;
    const parent = rect(left, 100, 4);
    const source = rect(left, 120, 4);
    const sibling = rect(left, 140, 4);
    const target = rect(left, 200, 4);
    const nodes = [parent, source, sibling, target];

    const points = routeFlameArrow(source, target, nodes, { width: 1000, height: 300 });
    const beforeLast = points[points.length - 2];

    expectWellFormed(points, source, target);
    expect(totalOverlap(points, nodes)).toBe(0);
    // 화살촉(10px)과 둥근 모서리가 들어갈 만큼 곧게 들어가고, 그래프 밖으로 나가지 않는다.
    expect(target.x - beforeLast.x).toBeGreaterThanOrEqual(20);
    points.forEach((point) => expect(point.x).toBeGreaterThan(0));
  });

  test('should not draw a straight line that runs within the margin of another node', () => {
    const source = rect(10, 10, 50);
    const target = rect(200, 10, 50);
    // 선(y=20)에서 3px 아래에 걸친 노드
    const close = rect(100, 23, 40);

    const points = routeFlameArrow(source, target, [source, target, close], bounds);

    expect(points.length).toBeGreaterThan(2);
    expectWellFormed(points, source, target);
    expect(totalOverlap(points, [close])).toBe(0);
  });

  test('should still avoid nodes when there are too many node edges to route on a fine grid', () => {
    const source = rect(10, 10, 20);
    const target = rect(1900, 10, 20);
    // 좌표가 수백 개 생기도록 잘게 나뉜 노드들이 가는 길을 막는다.
    const tiny = Array.from({ length: 200 }, (_, i) => rect(100 + i * 4.5, 0, 3, 60));
    const nodes = [source, target, ...tiny];

    const points = routeFlameArrow(source, target, nodes, { width: 2000, height: 300 });

    expectWellFormed(points, source, target);
    expect(totalOverlap(points, tiny)).toBe(0);
  });

  test('should still return a path ending at the target when the graph is tiny', () => {
    const source = rect(10, 10, 50);
    const target = rect(20, 40, 20);

    const points = routeFlameArrow(source, target, [source, target], { width: 70, height: 70 });

    expect(points[0]).toEqual({ x: 60, y: 20 });
    expect(points[points.length - 1]).toEqual({ x: 20, y: 50 });
  });
});

describe('toFlameArrowPath', () => {
  test('should return an empty path for less than two points', () => {
    expect(toFlameArrowPath([])).toBe('');
    expect(toFlameArrowPath([{ x: 0, y: 0 }])).toBe('');
  });

  test('should draw a straight line for two points', () => {
    expect(
      toFlameArrowPath([
        { x: 0, y: 0 },
        { x: 50, y: 0 },
      ]),
    ).toBe('M 0,0 L 50,0');
  });

  test('should round every corner with a curve', () => {
    const path = toFlameArrowPath(
      [
        { x: 0, y: 0 },
        { x: 40, y: 0 },
        { x: 40, y: 100 },
        { x: 100, y: 100 },
      ],
      12,
      10,
    );

    expect(path).toBe('M 0,0 L 28,0 Q 40,0 40,12 L 40,88 Q 40,100 52,100 L 100,100');
  });

  test('should shrink the curve so that neighbouring corners and the arrow head keep their room', () => {
    const path = toFlameArrowPath(
      [
        { x: 0, y: 0 },
        { x: 40, y: 0 },
        { x: 40, y: 10 },
        { x: 56, y: 10 },
      ],
      12,
      10,
    );

    // 세로 구간(10px)은 두 모서리가 절반씩, 마지막 구간(16px)은 화살촉(10px)을 남긴다.
    expect(path).toBe('M 0,0 L 35,0 Q 40,0 40,5 L 40,5 Q 40,10 45,10 L 56,10');
  });
});
