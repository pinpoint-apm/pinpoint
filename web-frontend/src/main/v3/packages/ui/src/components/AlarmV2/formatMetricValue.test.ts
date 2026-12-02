import { describe, expect, it } from 'vitest';
import { formatMetricValue, metricScale, rowScales } from './formatMetricValue';

describe('formatMetricValue', () => {
  it('keeps two decimals at most for every metric', () => {
    expect(formatMetricValue('avg_response_ms', 17.520416153932207)).toBe('17.52');
    expect(formatMetricValue('error_rate', 12.3456)).toBe('12.35%');
    expect(formatMetricValue('total_count', 42)).toBe('42');
  });

  it('prints neither grouping nor a locale decimal separator', () => {
    expect(formatMetricValue('total_count', 1234567.891)).toBe('1234567.89');
  });

  it('adds the decimals it takes not to read as a threshold', () => {
    expect(formatMetricValue('apdex_score', 99.9991, metricScale(99.9991, [100]))).toBe('99.999');
    expect(formatMetricValue('apdex_score', 100, metricScale(99.9991, [100]))).toBe('100');
    expect(formatMetricValue('avg_response_ms', 500.004, metricScale(500.004, [500]))).toBe(
      '500.004',
    );
    expect(formatMetricValue('avg_response_ms', 612.4712, metricScale(612.4712, [500]))).toBe(
      '612.47',
    );
  });

  it('takes the scale every threshold asks for, not only the first', () => {
    expect(metricScale(50.0004, [100, 50])).toBe(4);
    expect(metricScale(50.0004, [50, 100])).toBe(4);
  });

  it('gives the rows of one query one scale, and other queries their own', () => {
    const row = (metric_key: string, value: number, threshold: number) => ({
      metric: 'avg_response_ms',
      metric_key,
      value,
      threshold,
    });

    expect(
      rowScales([
        row('avg_response_ms[window=60s]', 500.004, 500),
        row('avg_response_ms[window=60s]', 500.004, 1000),
        row('avg_response_ms[window=300s]', 500.004, 1000),
      ]),
    ).toEqual([3, 3, 2]);
  });

  it('groups rows without a query key by their metric and value', () => {
    expect(
      rowScales([
        { metric: 'apdex_score', value: 99.9991, threshold: 100 },
        { metric: 'apdex_score', value: 99.9991, threshold: 50 },
        { metric: 'apdex_score', value: 70, threshold: 100 },
      ]),
    ).toEqual([3, 3, 2]);
  });

  it('shows a dash when there is no value', () => {
    expect(formatMetricValue('avg_response_ms', null)).toBe('-');
    expect(formatMetricValue('avg_response_ms', Number.NaN)).toBe('-');
  });
});
