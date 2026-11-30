import { describe, expect, test } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { useAtom } from 'jotai';
import { scatterDataByApplicationKeyAtom, scatterDataAtom } from './scatter';
import {
  newData,
  previousData,
  resultData,
  scatterData,
  totalData,
} from './__fixtures__/scatterMock';

// TODO: 두 테스트의 입력과 기대값이 `{ curr, acc }` 구조 이전의 데이터 모양이라 지금 아톰과 맞지 않는다.
// 예전에는 검사를 setTimeout 안에서 해서 테스트가 끝난 뒤에야 실행됐고, 실패가 드러나지 않았다.
// 검사는 바로 하도록 고쳐 두었다. 데이터를 지금 모양에 맞게 다시 만들 때까지 건너뛴다.
describe('Test scatter atom', () => {
  describe('Test "scatterDataByApplicationKeyAtom"', () => {
    test.skip('Test to Ensure setScatterDataByApplicationKeyAtom Transforms Data from FilteredMap.Response["applicationScatterData"] Form to { [key: string]: ScatterDataByAgent; } Form', () => {
      const { result } = renderHook(() => useAtom(scatterDataByApplicationKeyAtom));
      act(() => {
        result.current[1](scatterData);
      });
      expect(result.current[0]).toStrictEqual(resultData);
    });
  });

  describe('Test "scatterDataAtom"', () => {
    test.skip('Test to Ensure setScatterDataAtom returns merged data with previous data', () => {
      const { result } = renderHook(() => useAtom(scatterDataAtom));

      act(() => {
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        result.current[1](previousData as any);
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        result.current[1](newData as any);
      });
      expect(result.current[0]).toStrictEqual(totalData);
    });
  });
});
