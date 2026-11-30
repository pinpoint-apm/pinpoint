import { fileURLToPath } from 'node:url';
import { defineConfig, mergeConfig } from 'vitest/config';
import viteConfig from './vite.config';

export default mergeConfig(
  viteConfig,
  defineConfig({
    resolve: {
      alias: {
        // 테스트와 소스는 `@pinpoint-fe/ui/src/*` 딥 임포트를 쓴다. 상대 경로로 가져온 것과 같은
        // 모듈 인스턴스가 되도록 이 패키지의 src 로 직접 잇는다.
        '@pinpoint-fe/ui/src': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },
    test: {
      environment: 'jsdom',
      include: ['src/**/*.test.{ts,tsx}'],
      setupFiles: ['./src/test/setup.ts'],
    },
  }),
);
