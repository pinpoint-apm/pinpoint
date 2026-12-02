const DEFAULT_SCALE = 2;
const MAX_SCALE = 10;

// One locale, so a value reads the same in every browser and the same as in the alarm message.
const FORMATTERS = Array.from(
  { length: MAX_SCALE + 1 },
  (_, scale) =>
    new Intl.NumberFormat('en-US', { maximumFractionDigits: scale, useGrouping: false }),
);

/**
 * Two decimals, or more when that many would print the value as one of its thresholds, the same
 * rule as the alarm message. The value and every threshold of its metric share the result.
 */
export const metricScale = (value?: number | null, thresholds: readonly (number | null)[] = []) => {
  let scale = DEFAULT_SCALE;
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    return scale;
  }
  for (const threshold of thresholds) {
    if (typeof threshold !== 'number' || !Number.isFinite(threshold) || threshold === value) {
      continue;
    }
    while (
      scale < MAX_SCALE &&
      FORMATTERS[scale].format(value) === FORMATTERS[scale].format(threshold)
    ) {
      scale++;
    }
  }
  return scale;
};

export interface MetricRow {
  metric: string;
  metric_key?: string;
  value: number | null;
  threshold: number | null;
}

/**
 * The scale of each row. Rows of one query share theirs, as the alarm message prints them;
 * rows written before the query key was recorded fall back to the metric and the value.
 */
export const rowScales = (rows: readonly MetricRow[]) =>
  rows.map((row) => {
    const sameQuery = (other: MetricRow) =>
      row.metric_key
        ? other.metric_key === row.metric_key
        : other.metric === row.metric && other.value === row.value;
    return metricScale(
      row.value,
      rows.filter(sameQuery).map((other) => other.threshold),
    );
  });

export const formatMetricValue = (
  metric: string,
  value?: number | null,
  scale: number = DEFAULT_SCALE,
): string => {
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    return '-';
  }
  const formatted = FORMATTERS[scale].format(value);
  return metric.endsWith('_rate') ? `${formatted}%` : formatted;
};
