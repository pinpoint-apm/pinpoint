import { afterAll, beforeAll, describe, expect, test } from 'vitest';
import { render } from '@testing-library/react';
import { FlameGraph } from './FlameGraph';
import { FlameNodeType } from './FlameNode';

type Detail = { args: { id: string } };

const node = (
  id: string,
  start: number,
  duration: number,
  children: FlameNodeType<Detail>[] = [],
): FlameNodeType<Detail> => ({ id, name: id, start, duration, detail: { args: { id } }, children });

// handle(HttpServerRequest)(6) -> Asynchronous Invocation(12) 로 이어지는 비동기 호출.
// handle(Object Object)(13)에는 화살표가 없다.
const data = [[node('1', 0, 10, [node('6', 0, 1)])], [node('12', 1, 1, [node('13', 1, 1)])]];

const countArrows = (container: HTMLElement) =>
  container.querySelectorAll('marker#arrowhead').length;

describe('FlameGraph', () => {
  const clientWidth = Object.getOwnPropertyDescriptor(HTMLElement.prototype, 'clientWidth');
  const elementPrototype = SVGElement.prototype as SVGElement & {
    getComputedTextLength?: () => number;
  };
  const getComputedTextLength = elementPrototype.getComputedTextLength;

  beforeAll(() => {
    // jsdom에는 레이아웃이 없으므로 폭을 주고, ResizeObserver가 곧바로 그 폭을 알리게 한다.
    // 노드 이름을 줄이는 데 쓰는 글자 폭 측정도 jsdom에 없으므로 0으로 둔다.
    elementPrototype.getComputedTextLength = () => 0;
    Object.defineProperty(HTMLElement.prototype, 'clientWidth', {
      configurable: true,
      get: () => 1000,
    });
    global.ResizeObserver = class {
      constructor(private callback: ResizeObserverCallback) {}
      observe() {
        this.callback([], this as unknown as ResizeObserver);
      }
      unobserve() {}
      disconnect() {}
    };
  });

  afterAll(() => {
    elementPrototype.getComputedTextLength = getComputedTextLength;
    if (clientWidth) {
      Object.defineProperty(HTMLElement.prototype, 'clientWidth', clientWidth);
    }
  });

  test('draws the arrows of a node selected right after one without arrows', () => {
    const { container, rerender } = render(
      <FlameGraph
        data={data}
        start={0}
        end={10}
        onClickNode={() => {}}
        nodeFlows={{ prev: [], selected: '13', next: [] }}
      />,
    );
    expect(countArrows(container)).toBe(0);

    // 화면 폭은 그대로 두고 선택만 바꾼다.
    rerender(
      <FlameGraph
        data={data}
        start={0}
        end={10}
        onClickNode={() => {}}
        nodeFlows={{ prev: ['6'], selected: '12', next: [] }}
      />,
    );
    expect(countArrows(container)).toBe(1);

    rerender(
      <FlameGraph
        data={data}
        start={0}
        end={10}
        onClickNode={() => {}}
        nodeFlows={{ prev: [], selected: undefined, next: [] }}
      />,
    );
    expect(countArrows(container)).toBe(0);
  });
});
