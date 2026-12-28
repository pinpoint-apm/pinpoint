import { describe, expect, test } from 'vitest';
import { render, screen } from '@testing-library/react';
import { ChartsBoardHeader } from './ChartsBoardHeader';

const nodes = ['x', 'y', 'z'].map((id) => ({ id, label: id }));
const edges = ['A^x^UNKNOWN', 'A^y^UNKNOWN'].map((target) => ({
  id: `A^app^TOMCAT~${target}`,
  source: 'A^app^TOMCAT',
  target,
}));

describe('ChartsBoardHeader', () => {
  test('should show the given total for a merged node', () => {
    render(
      <ChartsBoardHeader
        currentTarget={{ id: 'merged', type: 'node', applicationName: 'total: 3', nodes }}
        mergedTotal={2}
      />,
    );

    expect(screen.getByText('total: 2')).toBeTruthy();
  });

  test('should show the name of a node picked from the merged list', () => {
    render(
      <ChartsBoardHeader
        currentTarget={{ id: 'x', type: 'node', applicationName: 'x', nodes }}
        mergedTotal={2}
      />,
    );

    expect(screen.getByText('x')).toBeTruthy();
  });

  test('should show the given total for a merged link', () => {
    render(
      <ChartsBoardHeader
        currentTarget={{ id: 'merged', type: 'edge', source: 'A^app^TOMCAT', edges }}
        mergedTotal={1}
      />,
    );

    expect(screen.getByText('total: 1')).toBeTruthy();
  });
});
