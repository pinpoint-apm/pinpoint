import { beforeEach, describe, expect, it, vi } from 'vitest';
import React from 'react';
import { render } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { ServerMap } from '../../ui/ServerMap';
import { Node, Edge } from '../../types';

// cytoscape를 mock
vi.mock('cytoscape', () => {
  const mockUseFn = vi.fn();
  const createMockCy = () => {
    const mockOn = vi.fn().mockReturnThis();
    const mockStyle = vi.fn().mockReturnThis();

    return {
      use: mockUseFn,
      style: mockStyle,
      on: mockOn,
      off: vi.fn(),
      removeAllListeners: vi.fn(),
      removeData: vi.fn(),
      destroy: vi.fn(),
      data: vi.fn(),
      nodes: vi.fn(() => ({
        map: vi.fn(() => []),
        style: vi.fn(),
        filter: vi.fn(() => ({
          map: vi.fn(() => []),
        })),
      })),
      edges: vi.fn(() => ({
        style: vi.fn(),
        filter: vi.fn(() => ({
          remove: vi.fn(() => ({ nonempty: vi.fn(() => false) })),
        })),
      })),
      getElementById: vi.fn(() => ({
        id: vi.fn(() => 'n1'),
        data: vi.fn(() => ({ id: 'n1', label: 'Node 1' })),
        style: vi.fn(),
        remove: vi.fn(),
        connectedEdges: vi.fn(() => ({
          remove: vi.fn(),
        })),
        inside: vi.fn(() => true),
        nonempty: vi.fn(() => true),
        isNode: vi.fn(() => true),
        isEdge: vi.fn(() => false),
        same: vi.fn(() => false),
        position: vi.fn(() => ({ x: 0, y: 0 })),
        boundingBox: vi.fn(() => ({ y1: 0, y2: 100, h: 100 })),
        width: vi.fn(() => 100),
        predecessors: vi.fn(() => ({
          contains: vi.fn(() => false),
          nodes: vi.fn(() => ({
            toArray: vi.fn(() => []),
          })),
        })),
        successors: vi.fn(() => ({
          contains: vi.fn(() => false),
          nodes: vi.fn(() => ({
            toArray: vi.fn(() => []),
          })),
        })),
        connectedNodes: vi.fn(() => ({
          style: vi.fn(),
        })),
      })),
      add: vi.fn(() => ({
        id: vi.fn(() => 'n1'),
        position: vi.fn(),
        predecessors: vi.fn(() => ({
          contains: vi.fn(() => false),
          nodes: vi.fn(() => ({
            toArray: vi.fn(() => []),
          })),
        })),
        successors: vi.fn(() => ({
          contains: vi.fn(() => false),
          nodes: vi.fn(() => ({
            toArray: vi.fn(() => []),
          })),
        })),
        same: vi.fn(() => false),
        boundingBox: vi.fn(() => ({ y1: 0, y2: 100, h: 100 })),
      })),
      batch: vi.fn((fn) => fn()),
      layout: vi.fn(() => ({
        run: vi.fn(),
        stop: vi.fn(),
        removeAllListeners: vi.fn(),
      })),
      resize: vi.fn(),
      center: vi.fn(),
      container: vi.fn(() => ({
        style: { cursor: 'default' },
      })),
    };
  };

  const mockCytoscape = vi.fn(() => createMockCy());
  (mockCytoscape as any).use = mockUseFn;

  return {
    __esModule: true,
    default: mockCytoscape,
  };
});

vi.mock('cytoscape-dagre', () => ({ default: {} }));

describe('ServerMap', () => {
  const mockNodes: Node[] = [
    { id: 'n1', label: 'Node 1', type: 'WAS' },
    { id: 'n2', label: 'Node 2', type: 'DB' },
  ];

  const mockEdges: Edge[] = [{ id: 'e1', source: 'n1', target: 'n2' }];

  const defaultProps = {
    data: {
      nodes: mockNodes,
      edges: mockEdges,
    },
    baseNodeId: 'n1',
  };

  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('컴포넌트가 렌더링되어야 함', () => {
    const { container } = render(<ServerMap {...defaultProps} />);
    expect(container.firstChild).toBeInTheDocument();
  });

  it('커스텀 className이 적용되어야 함', () => {
    const { container } = render(<ServerMap {...defaultProps} className="custom-class" />);
    expect(container.firstChild).toHaveClass('custom-class');
  });

  it('커스텀 style이 적용되어야 함', () => {
    const customStyle = { width: '500px', height: '300px' };
    const { container } = render(<ServerMap {...defaultProps} style={customStyle} />);
    const element = container.firstChild as HTMLElement;
    expect(element.style.width).toBe('500px');
    expect(element.style.height).toBe('300px');
  });
});
