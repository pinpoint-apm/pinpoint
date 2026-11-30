import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach } from 'vitest';

// Testing Library 는 전역 afterEach 가 있을 때만 화면 정리를 스스로 등록한다.
// vitest 는 globals 를 켜지 않으므로 여기서 직접 등록한다.
afterEach(() => {
  cleanup();
});
