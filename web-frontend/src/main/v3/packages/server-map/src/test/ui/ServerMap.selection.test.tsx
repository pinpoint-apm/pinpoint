import { afterEach, describe, expect, it, type MockInstance, vi } from 'vitest';
import React from 'react';
import { cleanup, render } from '@testing-library/react';
import type cytoscape from 'cytoscape';
import { getVisibleTarget } from '../../core/visibility';
import { ServerMap, ServerMapProps } from '../../ui/ServerMap';

// 배치와 하이라이트를 실제로 돌려 본다. jsdom에는 canvas가 없으므로 화면 없이(headless) 만든다.
vi.mock('cytoscape', async (importOriginal) => {
  const { default: actual } = await importOriginal<{ default: typeof cytoscape }>();
  const headless = (options: cytoscape.CytoscapeOptions) =>
    actual({ ...options, container: undefined, headless: true, styleEnabled: true });
  return { default: Object.assign(headless, { use: actual.use }) };
});

const dataOf = (totalCount: number): ServerMapProps['data'] => ({
  nodes: ['a', 'b', 'c'].map((id) => ({
    id,
    label: id,
    type: 'TOMCAT',
    shouldNotMerge: () => true,
  })),
  edges: [
    { id: 'a~b', source: 'a', target: 'b', transactionInfo: { totalCount, avgResponseTime: 1 } },
    { id: 'b~c', source: 'b', target: 'c', transactionInfo: { totalCount, avgResponseTime: 1 } },
  ],
});

/** map이 다시 와서(값이 달라진 새 data) 전체 배치를 다시 돌린 뒤의 그래프. */
const renderAndRefetch = (
  props: Pick<ServerMapProps, 'baseNodeId' | 'selectedId' | 'hiddenIds'>,
) => {
  let cy: cytoscape.Core | undefined;
  const element = (totalCount: number, data = dataOf(totalCount)) => (
    <ServerMap {...props} data={data} forceLayoutUpdate cy={(core) => (cy = core)} />
  );
  const { rerender } = render(element(1));
  const center = vi.spyOn(cy!, 'center');
  const fit = vi.spyOn(cy!, 'fit');
  rerender(element(2));
  return { cy: cy!, center, fit };
};

/** 하이라이트되지 않은 링크의 색. */
const DEFAULT_LINE_COLOR = 'rgb(192,195,200)';
const borderColor = (cy: cytoscape.Core, id: string) => cy.getElementById(id).style('border-color');
const lineColor = (cy: cytoscape.Core, id: string) => cy.getElementById(id).style('line-color');

describe('ServerMap selection after a full layout', () => {
  afterEach(cleanup);

  it('기준 노드가 없는 map이 다시 와도 선택한 노드의 하이라이트와 위치를 유지한다', () => {
    const { cy, center } = renderAndRefetch({ baseNodeId: '', selectedId: 'a' });

    expect(borderColor(cy, 'a')).not.toBe(borderColor(cy, 'c'));
    const lastCentered = center.mock.lastCall?.[0] as cytoscape.CollectionReturnValue;
    expect(lastCentered.map((el) => el.id())).toEqual(['a']);
  });

  it('선택한 링크의 하이라이트를 유지한다', () => {
    const { cy } = renderAndRefetch({ baseNodeId: '', selectedId: 'a~b' });

    expect(lineColor(cy, 'a~b')).not.toBe(lineColor(cy, 'b~c'));
  });

  it('기준 노드가 있어도 하이라이트는 선택한 노드에 두고, 위치는 기준 노드에 맞춘다', () => {
    const { cy, center } = renderAndRefetch({ baseNodeId: 'a', selectedId: 'c' });

    expect(lineColor(cy, 'b~c')).not.toBe(DEFAULT_LINE_COLOR);
    expect(lineColor(cy, 'a~b')).toBe(DEFAULT_LINE_COLOR);
    const lastCentered = center.mock.lastCall?.[0] as cytoscape.CollectionReturnValue;
    expect(lastCentered.map((el) => el.id())).toEqual(['a']);
  });

  it('선택이 없으면 기준 노드를 하이라이트한다', () => {
    const { cy } = renderAndRefetch({ baseNodeId: 'a' });

    expect(lineColor(cy, 'a~b')).not.toBe(lineColor(cy, 'b~c'));
  });

  it('기준 노드를 숨겼으면 처음 그릴 때 보이는 노드가 모두 들어오게 맞춘다', () => {
    let fit: MockInstance<cytoscape.Core['fit']> | undefined;
    render(
      <ServerMap
        baseNodeId="b"
        hiddenIds={['b']}
        data={dataOf(1)}
        cy={(core) => (fit = vi.spyOn(core, 'fit'))}
      />,
    );

    const lastFitted = fit?.mock.lastCall?.[0] as unknown as cytoscape.CollectionReturnValue;
    expect(lastFitted.map((el) => el.id())).toEqual(['a', 'c']);
  });

  it.each(['', 'b'])(
    '기준 노드(%j)가 보이지 않아도 다시 배치할 때는 확대 크기를 지키고 보이는 노드로 옮긴다',
    (baseNodeId) => {
      const { center, fit } = renderAndRefetch({ baseNodeId, hiddenIds: ['b'] });

      expect(fit).not.toHaveBeenCalled();
      const lastCentered = center.mock.lastCall?.[0] as cytoscape.CollectionReturnValue;
      expect(lastCentered.map((el) => el.id())).toEqual(['a', 'c']);
    },
  );

  it('선택한 노드를 숨겼으면 다시 배치할 때 그 자리로 옮기지 않는다', () => {
    const { center } = renderAndRefetch({ baseNodeId: '', selectedId: 'b', hiddenIds: ['b'] });

    const lastCentered = center.mock.lastCall?.[0] as cytoscape.CollectionReturnValue;
    expect(lastCentered.map((el) => el.id())).toEqual(['a', 'c']);
  });

  it('기준 노드가 보이면 다른 노드를 숨겨도 확대/축소하지 않는다', () => {
    const { fit } = renderAndRefetch({ baseNodeId: 'b', hiddenIds: ['a'] });

    expect(fit).not.toHaveBeenCalled();
  });

  it('빈 곳을 클릭해 cytoscape의 선택이 풀려도 클릭한 노드를 지금 대상으로 찾는다', () => {
    const { cy } = renderAndRefetch({ baseNodeId: 'a' });
    cy.getElementById('c').select().emit('tap');
    cy.elements().unselect();

    expect(getVisibleTarget(cy).map((el) => el.id())).toEqual(['c']);
  });
});

describe('ServerMap merged elements on refetch', () => {
  afterEach(cleanup);

  // 'app'이 부르는 UNKNOWN 노드들. 끝 노드이고 종류가 같아 한 묶음이 된다. 구성원이 바뀌어도 묶음의 id는 같다.
  const mergedDataOf = (ids: string[]): ServerMapProps['data'] => ({
    nodes: [
      { id: 'app', label: 'app', type: 'TOMCAT' },
      ...ids.map((id) => ({ id, label: id, type: 'UNKNOWN' })),
    ],
    edges: ids.map((id) => ({ id: `app~${id}`, source: 'app', target: id })),
  });

  const renderAndPoll = (hiddenIds?: string[]) => {
    let cy: cytoscape.Core | undefined;
    const onClickNode = vi.fn();
    const onClickEdge = vi.fn();
    const element = (ids: string[]) => (
      <ServerMap
        baseNodeId="app"
        data={mergedDataOf(ids)}
        hiddenIds={hiddenIds}
        onClickNode={onClickNode}
        onClickEdge={onClickEdge}
        cy={(core) => (cy = core)}
      />
    );
    const { rerender } = render(element(['x', 'y', 'z']));
    rerender(element(['x', 'y']));
    const merged = cy!.nodes().filter((node) => Boolean(node.data('nodes')));
    return { merged, onClickNode, onClickEdge };
  };

  it('클릭하면 지금 묶여 있는 노드와 링크를 넘긴다', () => {
    const { merged, onClickNode, onClickEdge } = renderAndPoll();
    merged.emit('tap');
    merged.connectedEdges().emit('tap');

    const { data: node } = onClickNode.mock.lastCall![0];
    expect(node.label).toBe('total: 2');
    expect(node.nodes.map(({ id }: { id: string }) => id)).toEqual(['x', 'y']);
    const { data: edge } = onClickEdge.mock.lastCall![0];
    expect(edge.edges.map(({ target }: { target: string }) => target)).toEqual(['x', 'y']);
  });

  it('사라진 노드가 숨겨져 있지 않아도, 지금 묶인 노드가 모두 숨겨졌으면 묶음 노드를 숨긴다', () => {
    const { merged } = renderAndPoll(['x', 'y']);

    expect(merged.hasClass('hidden')).toBe(true);
  });
});
