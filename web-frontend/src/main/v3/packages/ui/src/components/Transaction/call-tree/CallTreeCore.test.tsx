import { beforeAll, describe, expect, test, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { TransactionInfoType as TransactionInfo } from '@pinpoint-fe/ui/src/constants';

// jsdom has no layout, so the virtualizer would measure a 0px viewport and draw no rows.
vi.mock('@tanstack/react-virtual', () => ({
  useVirtualizer: ({ count }: { count: number }) => ({
    getVirtualItems: () =>
      Array.from({ length: count }, (_, index) => ({ index, key: index, start: index, size: 1 })),
    getTotalSize: () => count,
    measureElement: () => {},
    scrollToIndex: () => {},
  }),
}));

import { CallTreeCore } from './CallTreeCore';
import { METHOD_COLUMN_MIN_SIZE } from './callTreeTableColumns';

const row = (fields: Partial<TransactionInfo.CallStackKeyValueMap>) =>
  ({
    tab: 0,
    arguments: '',
    isMethod: false,
    hasException: false,
    ...fields,
  }) as TransactionInfo.CallStackKeyValueMap;

const methodRow = row({ id: 1, title: 'doWork', isMethod: true });
const exceptionRow = row({
  id: 2,
  title: 'failingCall',
  isMethod: true,
  hasException: true,
  errorKey: { exceptionId: 'exception-1' },
});
const otelLinkRow = row({
  id: 3,
  title: 'Link',
  arguments: JSON.stringify({
    traceId: 'trace-1',
    spanId: '10',
    linkTraceId: 'trace-2',
    linkSpanId: '20',
  }),
});
const sqlRow = row({ id: 4, title: 'SQL', arguments: 'select * from t where id = ?' });
const bindValueRow = row({ id: 5, title: 'SQL-BindValue', arguments: '42' });

const rows = [methodRow, exceptionRow, otelLinkRow, sqlRow];
const mapData = [...rows, bindValueRow];
const metaData = {
  callStackStart: 1700000000000,
  callTreeTimelineDurationNanos: 1_000_000,
} as TransactionInfo.Response;

// Rendered with no router and no React Query provider, the way an MCP Apps view draws it.
describe('CallTreeCore', () => {
  beforeAll(() => {
    // jsdom has no ResizeObserver; the table only uses it to re-measure on resize.
    global.ResizeObserver = class {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
  });

  test('draws the rows without the router or React Query', () => {
    render(<CallTreeCore data={rows} mapData={mapData} metaData={metaData} />);

    expect(screen.getByText('doWork')).toBeTruthy();
    // Without link builders, the rows that would link show their titles only.
    expect(screen.getByText('failingCall').closest('a')).toBeNull();
    expect(screen.getByText('Link')).toBeTruthy();
  });

  test('links the rows through the given builders', () => {
    render(
      <CallTreeCore
        data={rows}
        mapData={mapData}
        metaData={metaData}
        getErrorAnalysisHref={(errorKey) => `/errorAnalysis?exceptionId=${errorKey.exceptionId}`}
        renderOtelLink={(otelLink, text) => <span>{`${text} to ${otelLink.linkTraceId}`}</span>}
      />,
    );

    expect(screen.getByText('failingCall').closest('a')?.getAttribute('href')).toBe(
      '/errorAnalysis?exceptionId=exception-1',
    );
    expect(screen.getByText('Link to trace-2')).toBeTruthy();
  });

  test('passes the row exception to the error analysis link builder', () => {
    const getErrorAnalysisHref = vi.fn(() => '/errorAnalysis');
    const causeRow = row({
      id: 6,
      title: 'IllegalArgumentException',
      arguments: 'bad id',
      isMethod: false,
      hasException: true,
      errorKey: { exceptionId: 'exception-1' },
    });
    render(
      <CallTreeCore
        data={[causeRow]}
        mapData={[causeRow]}
        metaData={metaData}
        getErrorAnalysisHref={getErrorAnalysisHref}
      />,
    );

    // Rows of one chain share the errorKey, so the row's own exception tells which cause it is.
    expect(getErrorAnalysisHref).toHaveBeenCalledWith(
      { exceptionId: 'exception-1' },
      { className: 'IllegalArgumentException', message: 'bad id' },
    );
  });

  test('binds the SQL through the given function', async () => {
    const bindSql = vi.fn().mockResolvedValue({ bindedQuery: 'select * from t where id = 42' });
    render(<CallTreeCore data={rows} mapData={mapData} metaData={metaData} bindSql={bindSql} />);

    fireEvent.click(screen.getByRole('button', { name: /SQL/ }));

    await waitFor(() => expect(bindSql).toHaveBeenCalledTimes(1));
    const formData: FormData = bindSql.mock.calls[0][0];
    expect(formData.get('type')).toBe('sql');
    expect(formData.get('metaData')).toBe('select * from t where id = ?');
    expect(formData.get('bind')).toBe('42');
  });

  // #7745: a deep row's indent runs past the Method column, which clips its overflow. The step
  // button must stay outside the part that clips, or the rows that most need a step in lose it.
  test('should keep the step button out of the clipped indent when the row is deep', () => {
    const deepRow = row({ id: 7, title: 'recursionBusiness', isMethod: true, tab: 100 });
    render(<CallTreeCore data={[deepRow]} mapData={[deepRow]} metaData={metaData} />);

    const stepButton = screen.getByRole('button', { name: /STEP_IN_SPAN|Step in/ });
    const clippedBox = screen.getByText('recursionBusiness').closest('.overflow-hidden');

    expect(clippedBox).not.toBeNull();
    expect(clippedBox?.contains(stepButton)).toBe(false);
  });

  test('should not let the Method column shrink below the step button', () => {
    render(<CallTreeCore data={rows} mapData={mapData} metaData={metaData} />);

    const methodHeader = screen.getByRole('columnheader', { name: 'Method' });
    const resizer = methodHeader.querySelector('.cursor-col-resize') as HTMLElement;
    fireEvent.mouseDown(resizer, { clientX: 400 });
    fireEvent.mouseMove(document, { clientX: 0 });
    fireEvent.mouseUp(document, { clientX: 0 });

    expect(methodHeader.style.width).toBe(`${METHOD_COLUMN_MIN_SIZE}px`);
  });

  // The server measures the gap of an overlapping sibling from the start of its parent. A negative
  // gap is left only for a call that started before its parent, and it has no tooltip.
  test('should explain the parallel marker in the Gap tooltip', () => {
    const parallelRow = (fields: Partial<TransactionInfo.CallStackKeyValueMap>) =>
      row({ parentId: 10, isMethod: true, apiType: '', methodType: 0, ...fields });
    const first = parallelRow({
      id: 11,
      title: 'firstCall',
      beginOffsetNanos: 1_000_000,
      endOffsetNanos: 59_000_000,
      gapNanos: 1_000_000,
    });
    const second = parallelRow({
      id: 12,
      title: 'secondCall',
      beginOffsetNanos: 2_000_000,
      endOffsetNanos: 36_000_000,
      gapNanos: 2_000_000,
    });
    const beforeParent = parallelRow({
      id: 13,
      title: 'beforeParentCall',
      beginOffsetNanos: 59_000_000,
      endOffsetNanos: 60_000_000,
      gapNanos: -3_000_000,
    });
    const parallelRows = [first, second, beforeParent];
    render(
      <CallTreeCore
        data={parallelRows}
        mapData={parallelRows}
        metaData={{ ...metaData, callTreeTimelineDurationNanos: 60_000_000 }}
      />,
    );

    const titles = screen.getAllByText('∥').map((marker) => marker.parentElement?.title);

    expect(titles).toHaveLength(2);
    expect(titles[0]).toMatch(/CALL_TREE_GAP_PARALLEL|same time/);
    expect(titles[1]).toMatch(/CALL_TREE_GAP_PARALLEL|same time/);
    // not parallel: no marker and no tooltip, also for a negative value
    expect(screen.getByText('-3').title).toBe('');
  });
});
