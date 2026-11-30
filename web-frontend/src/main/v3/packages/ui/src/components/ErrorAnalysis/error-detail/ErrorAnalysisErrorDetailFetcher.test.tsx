import { beforeEach, describe, expect, test, vi, type Mock } from 'vitest';
import React from 'react';
import { render } from '@testing-library/react';
import { ErrorAnalysisTransactionInfo } from '@pinpoint-fe/ui/src/constants';

// The utils barrel also loads the chart helpers, and echarts ships ESM only, which jest cannot
// load. No chart is drawn here.
vi.mock('echarts/core', () => ({ use: vi.fn() }));
vi.mock('echarts/charts', () => ({}));
vi.mock('echarts/components', () => ({}));
vi.mock('echarts/renderers', () => ({}));
vi.mock('echarts/features', () => ({}));

const mockData: { current: ErrorAnalysisTransactionInfo.ErrorData[] } = { current: [] };

vi.mock('@pinpoint-fe/ui/src/hooks', () => ({
  useGetErrorAnalysisTransactionInfoData: () => ({ data: mockData.current }),
  useRequestService: () => 'DEFAULT',
  useTimezone: () => ['UTC'],
}));
// The code viewer and the copy button reach packages jest cannot parse; they are not under test.
vi.mock('../..', () => ({ CollapsibleCodeViewer: () => null }));
vi.mock('../../Button', () => ({
  ClipboardCopyButton: ({ children }: { children: React.ReactNode }) => <span>{children}</span>,
}));

import { ErrorAnalysisErrorDetailFetcher } from './ErrorAnalysisErrorDetailFetcher';

const card = (exceptionDepth: number, errorClassName: string, errorMessage: string) =>
  ({
    exceptionDepth,
    errorClassName,
    errorMessage,
    timestamp: 0,
    stackTrace: [],
  }) as unknown as ErrorAnalysisTransactionInfo.ErrorData;

const errorInfo = {
  applicationName: 'app',
  agentId: 'agent',
  transactionId: 'tx',
  spanId: '1',
  exceptionId: '2',
};

const scrolled = () =>
  (Element.prototype.scrollIntoView as Mock).mock.contexts.map((el) =>
    (el as Element).textContent?.includes('IllegalArgumentException')
      ? 'IllegalArgumentException'
      : 'NestedServletException',
  );

describe('ErrorAnalysisErrorDetailFetcher', () => {
  beforeEach(() => {
    // jsdom has no layout, so it does not implement scrolling.
    Element.prototype.scrollIntoView = vi.fn();
    mockData.current = [
      card(0, 'org.springframework.web.util.NestedServletException', 'Request processing failed'),
      card(1, 'java.lang.IllegalArgumentException', 'bad id'),
    ];
  });

  test('should start at the top when nothing was clicked', () => {
    render(<ErrorAnalysisErrorDetailFetcher errorInfo={errorInfo} />);

    expect(Element.prototype.scrollIntoView).not.toHaveBeenCalled();
    expect(document.querySelector('[aria-current]')).toBeNull();
  });

  test('should scroll to and mark the clicked cause', () => {
    render(
      <ErrorAnalysisErrorDetailFetcher
        errorInfo={errorInfo}
        focus={{ errorClassName: 'IllegalArgumentException', errorMessage: 'bad id' }}
      />,
    );

    expect(scrolled()).toEqual(['IllegalArgumentException']);
    expect(document.querySelector('[aria-current="true"]')?.textContent).toContain(
      'java.lang.IllegalArgumentException',
    );
  });

  test('should not scroll again when the same chain is fetched again', () => {
    const focus = { exceptionDepth: 1 };
    const { rerender } = render(
      <ErrorAnalysisErrorDetailFetcher errorInfo={errorInfo} focus={focus} />,
    );
    mockData.current = [...mockData.current];
    rerender(
      <ErrorAnalysisErrorDetailFetcher errorInfo={errorInfo} focus={{ exceptionDepth: 1 }} />,
    );

    expect(Element.prototype.scrollIntoView).toHaveBeenCalledTimes(1);
  });

  test('should scroll again when another cause is clicked', () => {
    const { rerender } = render(
      <ErrorAnalysisErrorDetailFetcher errorInfo={errorInfo} focus={{ exceptionDepth: 1 }} />,
    );
    rerender(
      <ErrorAnalysisErrorDetailFetcher errorInfo={errorInfo} focus={{ exceptionDepth: 0 }} />,
    );

    expect(scrolled()).toEqual(['IllegalArgumentException', 'NestedServletException']);
  });

  test('should start at the top when the clicked exception is not in the chain', () => {
    render(
      <ErrorAnalysisErrorDetailFetcher errorInfo={errorInfo} focus={{ errorClassName: 'ERROR' }} />,
    );

    expect(Element.prototype.scrollIntoView).not.toHaveBeenCalled();
  });
});
