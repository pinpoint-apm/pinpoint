import { describe, expect, test } from 'vitest';
import { FlameNodeType } from './FlameNode';
import { flameGraphDefaultConfig } from './FlameGraphConfigContext';
import { layoutFlameNodes } from './flameNodeLayout';

const config = flameGraphDefaultConfig;
const MIN = config.width.minNode;
const LEFT = config.padding.left;
const rowY = (row: number) => config.padding.top + row * config.height.node;

const node = (
  id: string,
  start: number,
  duration: number,
  children: FlameNodeType<null>[] = [],
): FlameNodeType<null> => ({ id, name: id, start, duration, detail: null, children });

// 1ms = 10px
const layout = (nodes: FlameNodeType<null>[]) =>
  layoutFlameNodes(nodes, { start: 0, widthRatio: 10, yOffset: 0, config });

describe('layoutFlameNodes', () => {
  test('places nodes by start time and duration', () => {
    const child = node('child', 2, 3);
    const root = node('root', 0, 10, [child]);

    layout([root]);

    expect(root).toMatchObject({ x: LEFT, width: 100, y: config.padding.top });
    expect(child).toMatchObject({ x: LEFT + 20, width: 30 });
    expect(child.y).toBe(config.padding.top + config.height.node);
  });

  test('gives a 0ms node the minimum width', () => {
    const zero = node('zero', 5, 0);

    layout([node('root', 0, 10, [zero])]);

    expect(zero).toMatchObject({ x: LEFT + 50, width: MIN });
  });

  test('stacks 0ms siblings with the same start below one another so none is hidden', () => {
    const a = node('a', 5, 0);
    const b = node('b', 5, 0);
    const c = node('c', 5, 0);

    const rowCount = layout([node('root', 0, 10, [a, b, c])]);

    // 옆으로 밀지 않으므로 모두 실제 시작 시각 위치에 그려진다.
    expect([a.x, b.x, c.x]).toEqual([LEFT + 50, LEFT + 50, LEFT + 50]);
    expect([a.y, b.y, c.y]).toEqual([rowY(1), rowY(2), rowY(3)]);
    expect(rowCount).toBe(4);
  });

  test('draws the children of a stacked node below it without covering other nodes', () => {
    const aChild = node('aChild', 5, 0);
    const a = node('a', 5, 0, [aChild]);
    const bChild = node('bChild', 5, 0);
    const b = node('b', 5, 0, [bChild]);

    layout([node('root', 0, 10, [a, b])]);

    // a: 1행, aChild: 2행 → b는 1행이 막혀 2행, 그런데 2행의 같은 자리는 aChild가 있으므로 3행
    expect([a.y, aChild.y]).toEqual([rowY(1), rowY(2)]);
    expect(b.y).toBe(rowY(3));
    expect(bChild.y).toBe(rowY(4));
    expect(bChild.x).toBe(b.x);
  });

  test('keeps siblings that do not overlap on the same row', () => {
    const a = node('a', 0, 2);
    const b = node('b', 2, 3);

    const rowCount = layout([node('root', 0, 10, [a, b])]);

    expect(b).toMatchObject({ x: LEFT + 20, y: rowY(1) });
    expect(a.y).toBe(rowY(1));
    expect(rowCount).toBe(2);
  });

  test('reuses a row once the minimum width no longer overlaps', () => {
    // 1ms = 1px 이라 4px 최소 폭이 다음 몇 개의 호출과 겹친다.
    const calls = [0, 1, 2, 3, 4, 5].map((start) => node(`c${start}`, start, 0));

    layoutFlameNodes([node('root', 0, 10, calls)], {
      start: 0,
      widthRatio: 1,
      yOffset: 0,
      config,
    });

    expect(calls.map(({ y }) => y)).toEqual([rowY(1), rowY(2), rowY(3), rowY(4), rowY(1), rowY(2)]);
  });

  test('never moves a node away from its start time, even with many short calls', () => {
    // 3초 트랜잭션에서 1ms 호출 200개가 1.5ms 간격으로 몰려 있는 경우
    const widthRatio = 0.4;
    const calls = Array.from({ length: 200 }, (_, i) => node(`c${i}`, 500 + i * 1.5, 1));

    layoutFlameNodes([node('root', 0, 3000, calls)], { start: 0, widthRatio, yOffset: 0, config });

    calls.forEach((call) => {
      expect(call.x).toBeCloseTo(call.start * widthRatio + LEFT);
    });
  });

  test('keeps the plain tree depth when nothing overlaps', () => {
    const grandChild = node('grandChild', 3, 1);
    const child = node('child', 2, 5, [grandChild]);
    const root = node('root', 0, 10, [child]);

    const rowCount = layout([root]);

    expect([root.y, child.y, grandChild.y]).toEqual([rowY(0), rowY(1), rowY(2)]);
    expect(rowCount).toBe(3);
  });

  test('applies the group y offset', () => {
    const root = node('root', 0, 10);

    layoutFlameNodes([root], { start: 0, widthRatio: 10, yOffset: 100, config });

    expect(root.y).toBe(100 + config.padding.top);
  });

  test('lays out by start time without reordering the children', () => {
    const late = node('late', 5, 0);
    const early = node('early', 5, 0);
    const first = node('first', 1, 0);
    const root = node('root', 0, 10, [late, first, early]);

    layout([root]);

    expect(root.children.map(({ id }) => id)).toEqual(['late', 'first', 'early']);
    expect(first.x).toBe(LEFT + 10);
    expect(late).toMatchObject({ x: LEFT + 50, y: rowY(1) });
    expect(early).toMatchObject({ x: LEFT + 50, y: rowY(2) });
  });
});
