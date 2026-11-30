---
paths:
  - "**/*.test.ts"
  - "**/*.test.tsx"
---

# 테스트 규칙

## 프레임워크 및 설정
- Vitest, jsdom 테스트 환경. 패키지마다 `vitest.config.ts`가 그 패키지의 `vite.config.ts`를 그대로 가져다 쓴다
  (`datetime-picker`만 `data-testid`를 지우는 `remove-attr` 플러그인을 테스트에서 뺀다)
- `globals`는 켜지 않는다. `describe`·`test`·`expect`·`vi` 등은 파일마다 `vitest`에서 import 한다
- 공통 준비는 패키지의 `src/test/setup.ts`에 둔다 (Testing Library 화면 정리 `cleanup` 포함)
- 테스트 파일은 소스와 함께 위치: `*.test.ts` / `*.test.tsx`
- 모듈 별칭: `@pinpoint-fe/ui/src/*`는 `packages/ui/src/*`로 해석 (`packages/ui/vitest.config.ts`)

## 테스트 실행
- 전체 워크스페이스: `yarn test`
- 특정 패키지: `yarn workspace @pinpoint-fe/ui test`
- 단일 파일: `yarn workspace @pinpoint-fe/ui vitest run path/to/file.test.ts`

## 테스트 패턴

### 아톰 테스트
```typescript
import { describe, expect, test } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { useAtom } from 'jotai';
import { someAtom } from './someAtom';

describe('someAtom', () => {
  test('should initialize with default value', () => {
    const { result } = renderHook(() => useAtom(someAtom));
    expect(result.current[0]).toEqual(expectedDefault);
  });

  test('should update correctly', () => {
    const { result } = renderHook(() => useAtom(someAtom));
    act(() => { result.current[1](newValue); });
    expect(result.current[0]).toEqual(newValue);
  });
});
```

### 유틸리티 함수 테스트
```typescript
import { describe, expect, test } from 'vitest';
import { someUtil } from './someUtil';

describe('someUtil', () => {
  test('should handle normal input', () => {
    expect(someUtil(input)).toBe(expected);
  });

  test('should handle edge cases', () => {
    expect(someUtil(edgeInput)).toBe(edgeExpected);
  });
});
```

## 가이드라인
- 구현 세부사항이 아닌 동작을 테스트
- 테스트 파일은 소스와 이름 일치: `myUtils.ts` → `myUtils.test.ts`
- 설명적인 테스트 이름 사용: `should [behavior] when [condition]`
- API 훅은 `fetch`를 모킹하고 쿼리 파라미터 및 응답 처리 검증

## Jest와 다른 점 (옮기면서 실제로 걸린 것들)
- **`vi.mock`은 파일 맨 위로 끌어올려진다.** 팩토리 안에서 바깥의 변수를 바로 읽으면 아직 만들어지기 전이라 에러가 난다.
  필요한 값은 팩토리 안에서 만들거나 `vi.hoisted`로 만든다.
- **실제 모듈의 일부만 바꿀 때는 `importOriginal()`을 쓴다.** 팩토리가 `async`가 된다.
  ```typescript
  vi.mock('react-router', async (importOriginal) => ({
    ...(await importOriginal<typeof import('react-router')>()),
    redirect: (url: string) => ({ __isRedirect: true, url }),
  }));
  ```
  팩토리 밖에서 실제 모듈이 필요하면 `await vi.importActual<typeof import('x')>('x')`.
- **default export가 있는 모듈을 mock하면 `default` 키를 돌려준다.** `() => ({})`처럼 비워 두면
  `No "default" export is defined on the mock` 으로 실패한다.
- **모듈을 새로 평가하려면 `vi.resetModules()` 뒤에 `await import()`한다** (`jest.isolateModules`·`require` 대신).
  `node_modules`의 패키지(React 등)는 다시 읽지 않으므로 React가 두 벌로 갈리지 않는다.
- **`require()`를 쓰지 않는다.** 소스 TS 모듈은 `require`로 읽히지 않는다.
- **검사(`expect`)를 `setTimeout` 안에 넣지 않는다.** 테스트가 끝난 뒤에 실행되어 실패해도 통과로 보인다
  (Vitest는 그 실패를 실행 전체의 에러로 잡는다). `act`/`waitFor`로 기다린 뒤 바로 검사한다.
- **mock 타입은 `vitest`의 `Mock`·`MockInstance`를 쓴다.** `vi.mocked(fn)`도 쓸 수 있다.
- **`mockImplementation()`은 인자를 받는다.** 아무것도 하지 않게 하려면 `mockImplementation(() => {})`.
