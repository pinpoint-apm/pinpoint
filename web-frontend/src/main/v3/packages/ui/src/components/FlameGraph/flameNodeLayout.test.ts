import { describe, expect, test } from 'vitest';
import { FlameNodeType } from './FlameNode';
import { flameGraphDefaultConfig } from './FlameGraphConfigContext';
import { layoutFlameNodes } from './flameNodeLayout';

const config = flameGraphDefaultConfig;
const MIN = config.width.minNode;
const LEFT = config.padding.left;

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

  test('lays out 0ms siblings with the same start side by side so none is hidden', () => {
    const a = node('a', 5, 0);
    const b = node('b', 5, 0);
    const c = node('c', 5, 0);

    layout([node('root', 0, 10, [a, b, c])]);

    expect([a.x, b.x, c.x]).toEqual([LEFT + 50, LEFT + 50 + MIN, LEFT + 50 + MIN * 2]);
  });

  test('moves the children of a pushed node with it', () => {
    const grandChild = node('grandChild', 5, 0);
    const a = node('a', 5, 0);
    const b = node('b', 5, 0, [grandChild]);

    layout([node('root', 0, 10, [a, b])]);

    expect(grandChild.x).toBe(b.x);
  });

  test('does not move siblings that do not overlap', () => {
    const a = node('a', 0, 2);
    const b = node('b', 2, 3);

    layout([node('root', 0, 10, [a, b])]);

    expect(b.x).toBe(LEFT + 20);
  });

  test('lays out by start time without reordering the children', () => {
    const late = node('late', 5, 0);
    const early = node('early', 5, 0);
    const first = node('first', 1, 0);
    const root = node('root', 0, 10, [late, first, early]);

    layout([root]);

    expect(root.children.map(({ id }) => id)).toEqual(['late', 'first', 'early']);
    expect(first.x).toBe(LEFT + 10);
    expect(late.x).toBe(LEFT + 50);
    expect(early.x).toBe(LEFT + 50 + MIN);
  });
});
