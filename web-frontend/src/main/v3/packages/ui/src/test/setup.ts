import { cleanup } from '@testing-library/react';
import { afterEach, beforeEach } from 'vitest';

// Testing Library 는 전역 afterEach 가 있을 때만 화면 정리를 스스로 등록한다.
// vitest 는 globals 를 켜지 않으므로 여기서 직접 등록한다.
afterEach(() => {
  cleanup();
});

// 경로에서 serviceName을 읽는 규칙은 앱의 라우트 정의(`registerAppRoutes`)에서 온다. 앱은 부트스트랩에서
// 등록하지만 테스트에는 앱이 없으므로 같은 모양의 라우트를 매 테스트 전에 넣는다.
//
// `beforeEach` 안에서 import 해야 한다. 테스트 파일의 `vi.mock`·`vi.resetModules` 뒤의 모듈
// 레지스트리에서 꺼내야, 테스트가 실제로 쓰는 것과 같은 모듈 인스턴스에 등록된다.
beforeEach(async () => {
  const { registerAppRoutes } = await import('../utils/helper/application');
  const { TEST_APP_ROUTES } = await import('../utils/helper/__fixtures__/appRoutes');

  registerAppRoutes(TEST_APP_ROUTES);
});

// jsdom에는 scrollIntoView가 없다. 저장 실패 시 어긋난 입력으로 스크롤하는 코드가 이것을
// 부르므로, 아무것도 하지 않는 구현으로 채운다.
if (typeof Element !== 'undefined' && !Element.prototype.scrollIntoView) {
  Element.prototype.scrollIntoView = function scrollIntoView() {};
}
