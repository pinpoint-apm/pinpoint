import type { PluginOption } from 'vite';
import { defineConfig, mergeConfig } from 'vitest/config';
import viteConfig from './vite.config';

// remove-attr 는 빌드뿐 아니라 언제나 data-testid 를 지운다. 테스트는 그 속성으로
// 요소를 찾으므로 테스트에서만 이 플러그인을 뺀다. vite.config.ts 는 그대로 둔다.
const isRemoveAttrPlugin = (plugin: PluginOption) =>
  !!plugin && typeof plugin === 'object' && 'name' in plugin && plugin.name === 'remove-attributes';

export default mergeConfig(
  { ...viteConfig, plugins: viteConfig.plugins?.filter((plugin) => !isRemoveAttrPlugin(plugin)) },
  defineConfig({
    test: {
      environment: 'jsdom',
      include: ['src/**/*.test.{ts,tsx}'],
      setupFiles: ['./src/test/setup.ts'],
    },
  }),
);
