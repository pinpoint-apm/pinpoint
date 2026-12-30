import { TransactionInfoType as TransactionInfo } from '@pinpoint-fe/ui/src/constants';
import { getTransactionDetailPath } from './route';

export type TransactionListQueryParam = {
  x1: number;
  x2: number;
  y1: number;
  y2: number;
  checkedLegends: string[];
  agentId?: string;
};

export const getTransactionListQueryString = (queryParam: TransactionListQueryParam) => {
  return `dragInfo=${encodeURI(
    JSON.stringify({
      x1: Math.floor(queryParam.x1),
      x2: Math.ceil(queryParam.x2),
      y1: queryParam.y2 <= 0 ? 0 : Math.floor(queryParam.y2),
      y2: Math.ceil(queryParam.y1),
      agentId: queryParam.agentId || '',
      dotStatus: queryParam.checkedLegends,
    }),
  )}`;
};

export const getTransactionDetailQueryString = (queryParam: TransactionInfo.Parameters) => {
  return `transactionInfo=${encodeURI(
    JSON.stringify({
      agentId: queryParam.agentId,
      spanId: queryParam.spanId,
      traceId: queryParam.traceId,
      focusTimestamp: queryParam.focusTimestamp,
      ...(queryParam.linkTraceId ? { linkTraceId: queryParam.linkTraceId } : {}),
      ...(queryParam.linkSpanId ? { linkSpanId: queryParam.linkSpanId } : {}),
    }),
  )}`;
};

export const getTransactionTableUniqueKey = (transaction: {
  traceId?: string;
  spanId?: string;
  application?: string;
  path?: string;
}) => {
  return `${transaction?.traceId}${transaction?.spanId}${
    transaction?.application || transaction?.path
  }`;
};

// Pinpoint V2 transaction id: <16 bytes in base64url, 22 characters>^2^<sequence>
const TRANSACTION_ID_V2 = /^([\w-]{22})\^2\^\d+$/;

/**
 * Text of a transaction id to show to the user. A Pinpoint V2 id is shown as 32 hex characters, the same as an
 * OpenTelemetry trace id. Keep the original id for requests and links.
 */
export const formatTransactionId = (transactionId?: string) => {
  const encoded = transactionId?.match(TRANSACTION_ID_V2)?.[1];
  if (!encoded) {
    return transactionId;
  }
  return Array.from(atob(encoded.replace(/-/g, '+').replace(/_/g, '/')), (char) =>
    char.charCodeAt(0).toString(16).padStart(2, '0'),
  ).join('');
};

export const getTransactionDetailPathByTransactionId = (transactionId: string) => {
  const trimmedId = transactionId.trim();
  const [agentId] = trimmedId.split('^');

  return `${getTransactionDetailPath()}?${getTransactionDetailQueryString({
    agentId,
    spanId: '-1',
    traceId: trimmedId,
    focusTimestamp: 0,
  })}`;
};
