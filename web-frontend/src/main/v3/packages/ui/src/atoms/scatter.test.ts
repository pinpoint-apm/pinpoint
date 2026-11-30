import { beforeEach, describe, expect, test } from 'vitest';
import { createStore } from 'jotai';
import {
  FilteredMapType as FilteredMap,
  GetScatter,
  SCATTER_DATA_TOTAL_KEY,
} from '@pinpoint-fe/ui/src/constants';
import { scatterDataByApplicationKeyAtom, scatterDataAtom } from './scatter';

// dotList 한 줄: [x 오프셋, y, metadata 키, transactionId, 성공(1)/실패, 보임(1)/숨김(0)]
const createResponse = (
  overrides: Partial<GetScatter.Response> & Pick<GetScatter.Response, 'from' | 'to' | 'scatter'>,
): GetScatter.Response => ({
  currentServerTime: overrides.to,
  complete: false,
  resultFrom: overrides.from,
  resultTo: overrides.to,
  ...overrides,
});

const createFilteredScatterData = (
  overrides: Pick<FilteredMap.ScatterData, 'from' | 'to' | 'scatter'>,
): FilteredMap.ScatterData => ({
  resultFrom: overrides.from,
  resultTo: overrides.to,
  ...overrides,
});

describe('scatterDataAtom', () => {
  let store: ReturnType<typeof createStore>;

  beforeEach(() => {
    store = createStore();
    // 화면(ScatterChartFetcher)은 조회 대상이 바뀔 때마다 먼저 비우고 채운다. 같은 순서를 따른다.
    store.set(scatterDataAtom, undefined);
  });

  const first = createResponse({
    from: 1000,
    to: 2000,
    scatter: {
      metadata: { 0: ['agent-a', 'agent-a', 111] },
      dotList: [
        [100, 5, 0, 11, 1, 1],
        [200, 7, 0, 12, 0, 0],
      ],
    },
  });
  const second = createResponse({
    from: 2000,
    to: 3000,
    complete: true,
    scatter: {
      metadata: { 0: ['agent-b', 'agent-b', 222] },
      dotList: [[50, 3, 0, 13, 1, 1]],
    },
  });

  const firstSuccess = { x: 1100, y: 5, type: 'success', hidden: false };
  const firstFailed = { x: 1200, y: 7, type: 'failed', hidden: true };
  const secondSuccess = { x: 2050, y: 3, type: 'success', hidden: false };

  test('should turn a response into points grouped by agent', () => {
    store.set(scatterDataAtom, first);

    expect(store.get(scatterDataAtom)).toStrictEqual({
      curr: {
        [SCATTER_DATA_TOTAL_KEY]: [firstSuccess, firstFailed],
        'agent-a': [firstSuccess, firstFailed],
      },
      acc: {
        [SCATTER_DATA_TOTAL_KEY]: [firstSuccess, firstFailed],
        'agent-a': [firstSuccess, firstFailed],
      },
      dateRange: undefined,
    });
  });

  test('should keep only the latest response in curr and every response in acc', () => {
    store.set(scatterDataAtom, first);
    store.set(scatterDataAtom, second);

    expect(store.get(scatterDataAtom)).toStrictEqual({
      curr: {
        [SCATTER_DATA_TOTAL_KEY]: [secondSuccess],
        'agent-b': [secondSuccess],
      },
      acc: {
        [SCATTER_DATA_TOTAL_KEY]: [firstSuccess, firstFailed, secondSuccess],
        'agent-a': [firstSuccess, firstFailed],
        'agent-b': [secondSuccess],
      },
      dateRange: [2000, 3000],
    });
  });

  test('should clear the points when set to undefined', () => {
    store.set(scatterDataAtom, first);
    store.set(scatterDataAtom, undefined);

    expect(store.get(scatterDataAtom)).toStrictEqual({
      curr: { [SCATTER_DATA_TOTAL_KEY]: [] },
      acc: { [SCATTER_DATA_TOTAL_KEY]: [] },
      dateRange: undefined,
    });
  });
});

describe('scatterDataByApplicationKeyAtom', () => {
  let store: ReturnType<typeof createStore>;

  beforeEach(() => {
    store = createStore();
  });

  // filteredMap의 점은 트랜잭션을 찾아가는 데 필요한 값을 함께 싣는다.
  const appAFirst = createFilteredScatterData({
    from: 1000,
    to: 2000,
    scatter: {
      metadata: { 1: ['agent-a', 'agent-a-id', 999] },
      dotList: [[100, 5, 1, 45, 1, 1]],
    },
  });
  const appASecond = createFilteredScatterData({
    from: 2000,
    to: 3000,
    scatter: {
      metadata: { 1: ['agent-a', 'agent-a-id', 999] },
      dotList: [[10, 2, 1, 46, 0, 1]],
    },
  });
  const appB = createFilteredScatterData({
    from: 2000,
    to: 3000,
    scatter: {
      metadata: { 2: ['agent-b', 'agent-b-id', 888] },
      dotList: [[20, 4, 2, 47, 1, 0]],
    },
  });

  const appAFirstPoint = {
    x: 1100,
    y: 5,
    type: 'success',
    hidden: false,
    transactionId: 45,
    collectorAcceptTime: 999,
    agentId: 'agent-a-id',
  };
  const appASecondPoint = {
    x: 2010,
    y: 2,
    type: 'failed',
    hidden: false,
    transactionId: 46,
    collectorAcceptTime: 999,
    agentId: 'agent-a-id',
  };
  const appBPoint = {
    x: 2020,
    y: 4,
    type: 'success',
    hidden: true,
    transactionId: 47,
    collectorAcceptTime: 888,
    agentId: 'agent-b-id',
  };

  test('should turn each application scatter into points grouped by agent', () => {
    store.set(scatterDataByApplicationKeyAtom, { 'app-a^TOMCAT': appAFirst });

    expect(store.get(scatterDataByApplicationKeyAtom)).toStrictEqual({
      'app-a^TOMCAT': {
        curr: { [SCATTER_DATA_TOTAL_KEY]: [appAFirstPoint], 'agent-a': [appAFirstPoint] },
        acc: { [SCATTER_DATA_TOTAL_KEY]: [appAFirstPoint], 'agent-a': [appAFirstPoint] },
        dateRange: undefined,
      },
    });
  });

  test('should merge a new response into the applications it already has', () => {
    store.set(scatterDataByApplicationKeyAtom, { 'app-a^TOMCAT': appAFirst });
    store.set(scatterDataByApplicationKeyAtom, {
      'app-a^TOMCAT': appASecond,
      'app-b^TOMCAT': appB,
    });

    expect(store.get(scatterDataByApplicationKeyAtom)).toStrictEqual({
      'app-a^TOMCAT': {
        curr: { [SCATTER_DATA_TOTAL_KEY]: [appASecondPoint], 'agent-a': [appASecondPoint] },
        acc: {
          [SCATTER_DATA_TOTAL_KEY]: [appAFirstPoint, appASecondPoint],
          'agent-a': [appAFirstPoint, appASecondPoint],
        },
        dateRange: undefined,
      },
      'app-b^TOMCAT': {
        curr: { [SCATTER_DATA_TOTAL_KEY]: [appBPoint], 'agent-b': [appBPoint] },
        acc: { [SCATTER_DATA_TOTAL_KEY]: [appBPoint], 'agent-b': [appBPoint] },
        dateRange: undefined,
      },
    });
  });

  test('should keep an application that the new response does not include', () => {
    store.set(scatterDataByApplicationKeyAtom, { 'app-a^TOMCAT': appAFirst });
    const before = store.get(scatterDataByApplicationKeyAtom)?.['app-a^TOMCAT'];

    store.set(scatterDataByApplicationKeyAtom, { 'app-b^TOMCAT': appB });

    const after = store.get(scatterDataByApplicationKeyAtom);
    expect(Object.keys(after ?? {})).toEqual(['app-a^TOMCAT', 'app-b^TOMCAT']);
    expect(after?.['app-a^TOMCAT']).toBe(before);
  });

  test('should clear every application when set to undefined', () => {
    store.set(scatterDataByApplicationKeyAtom, { 'app-a^TOMCAT': appAFirst });
    store.set(scatterDataByApplicationKeyAtom, undefined);

    expect(store.get(scatterDataByApplicationKeyAtom)).toBeUndefined();
  });
});
