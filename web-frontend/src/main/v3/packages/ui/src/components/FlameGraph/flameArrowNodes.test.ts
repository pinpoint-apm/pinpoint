import { describe, expect, test } from 'vitest';
import { FlameNodeType } from './FlameNode';
import { findFlameArrowNodes } from './flameArrowNodes';

type Detail = { args: { id: string } };

const node = (id: string, children: FlameNodeType<Detail>[] = []): FlameNodeType<Detail> => ({
  id,
  name: id,
  start: 0,
  duration: 1,
  detail: { args: { id } },
  children,
});

describe('findFlameArrowNodes', () => {
  test('finds the selected node and the nodes at the other end of its arrows', () => {
    const prev = node('6');
    const selected = node('12', [node('13')]);
    const next = node('22');
    const groups = [[node('1', [prev])], [selected], [next]];

    const arrows = findFlameArrowNodes(groups, { prev: ['6'], selected: '12', next: ['22'] });

    expect(arrows.selected).toBe(selected);
    expect(arrows.prev).toEqual([prev]);
    expect(arrows.next).toEqual([next]);
  });

  test('finds nodes that are not the first child, at any depth', () => {
    const deep = node('5');
    const selected = node('9');
    const root = node('1', [node('2'), node('3', [node('4'), deep])]);
    const otherRoot = node('7', [node('8'), selected]);

    const arrows = findFlameArrowNodes([[root, otherRoot]], {
      prev: ['5'],
      selected: '9',
      next: [],
    });

    expect(arrows.selected).toBe(selected);
    expect(arrows.prev).toEqual([deep]);
  });

  test('collects every node of a flow, not only the first match in a group', () => {
    const a = node('2');
    const b = node('3');
    const groups = [[node('1')], [a, b]];

    const arrows = findFlameArrowNodes(groups, { prev: [], selected: '1', next: ['2', '3'] });

    expect(arrows.next).toEqual([a, b]);
  });

  test('draws nothing when the selected node has no arrows', () => {
    const arrows = findFlameArrowNodes([[node('1', [node('2')])]], {
      prev: [],
      selected: '1',
      next: [],
    });

    expect(arrows).toEqual({ prev: [], selected: undefined, next: [] });
  });

  test('draws nothing when nothing is selected', () => {
    expect(findFlameArrowNodes([[node('1')]], undefined)).toEqual({
      prev: [],
      selected: undefined,
      next: [],
    });
  });

  test('draws nothing when the selected node is not in the graph', () => {
    const arrows = findFlameArrowNodes([[node('1')]], { prev: ['1'], selected: '99', next: [] });

    expect(arrows).toEqual({ prev: [], selected: undefined, next: [] });
  });
});
