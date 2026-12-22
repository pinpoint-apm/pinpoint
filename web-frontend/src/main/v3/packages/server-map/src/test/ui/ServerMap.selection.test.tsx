import { afterEach, describe, expect, it, vi } from 'vitest';
import React from 'react';
import { cleanup, render } from '@testing-library/react';
import type cytoscape from 'cytoscape';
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
const renderAndRefetch = (props: Pick<ServerMapProps, 'baseNodeId' | 'selectedId'>) => {
  let cy: cytoscape.Core | undefined;
  const element = (totalCount: number, data = dataOf(totalCount)) => (
    <ServerMap {...props} data={data} forceLayoutUpdate cy={(core) => (cy = core)} />
  );
  const { rerender } = render(element(1));
  const center = vi.spyOn(cy!, 'center');
  rerender(element(2));
  return { cy: cy!, center };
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
});
