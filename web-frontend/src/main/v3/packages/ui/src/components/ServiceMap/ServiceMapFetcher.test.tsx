import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';
import { act, render } from '@testing-library/react';
import { createStore, Provider, useAtomValue } from 'jotai';
import { serverMapCarriedNodeAtom, serverMapCurrentTargetAtom } from '@pinpoint-fe/ui/src/atoms';
import { GetServiceMap } from '@pinpoint-fe/ui/src/constants';

const mockUseGetServiceMap = vi.fn();
const mockIsDefaultService = vi.fn();
const mockEnableStatisticsAgentState = vi.fn();
const mockServerMapCore = vi.fn();
let mockApplication: { applicationName: string; serviceType: string } | null;
const mockQueryOption = {
  inbound: 3,
  outbound: 2,
  wasOnly: true,
  bidirectional: true,
};

vi.mock('@pinpoint-fe/ui/src/hooks', () => ({
  useGetServiceMap: (...args: unknown[]) => mockUseGetServiceMap(...args),
  useIsDefaultService: () => mockIsDefaultService(),
  useEnableStatisticsAgentState: () => mockEnableStatisticsAgentState(),
  useServerMapSearchParameters: () => ({
    application: mockApplication,
    dateRange: { from: new Date('2024-01-01T00:00:00'), to: new Date('2024-01-01T01:00:00') },
    queryOption: mockQueryOption,
  }),
}));

vi.mock('@pinpoint-fe/ui/src/hooks/serverMap', () => ({
  useMapNodeFilter: () => [{ hidden: new Set() }, vi.fn()],
  useClearHiddenTarget: () => undefined,
  useSyncMergedTarget: () => vi.fn(),
  useServerMapCurrentTarget: () => useAtomValue(serverMapCurrentTargetAtom),
}));

// cytoscape를 끌고 오는 실제 map은 이 테스트의 관심사가 아니다. 조회 파라미터만 본다.
vi.mock('../ServerMap/ServerMapCore', () => ({
  ServerMapCore: (props: { selectedId?: string }) => {
    mockServerMapCore(props);
    return null;
  },
}));

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key }),
}));

import { ServiceMapFetcher } from './ServiceMapFetcher';

const getRequestedParams = (): GetServiceMap.Parameters => mockUseGetServiceMap.mock.calls[0][0];

describe('ServiceMapFetcher', () => {
  beforeEach(() => {
    mockApplication = { applicationName: 'a-1', serviceType: 'SPRING_BOOT' };
    mockUseGetServiceMap.mockReturnValue({ data: undefined, isLoading: false, error: null });
    mockEnableStatisticsAgentState.mockReturnValue(true);
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  test.each([true, false])('sends useStatisticsAgentState=%s as it is set', (enabled) => {
    mockIsDefaultService.mockReturnValue(true);
    mockEnableStatisticsAgentState.mockReturnValue(enabled);

    render(<ServiceMapFetcher />);

    expect(getRequestedParams().useStatisticsAgentState).toBe(enabled);
  });

  // DEFAULT service는 고른 application 하나를 기준으로 map을 그리므로 조회 조건 박스가 있고,
  // 거기서 정한 값이 그대로 조회에 실려야 한다(servermap과 같다).
  test('sends the search option of the DEFAULT service', () => {
    mockIsDefaultService.mockReturnValue(true);

    render(<ServiceMapFetcher />);

    expect(getRequestedParams()).toMatchObject({
      applicationName: 'a-1',
      serviceTypeName: 'SPRING_BOOT',
      calleeRange: 3,
      callerRange: 2,
      wasOnly: true,
      bidirectional: true,
    });
  });

  // DEFAULT가 아닌 service는 기준 application이 없어 조회 조건 박스도 없다. 경로에 남아 있는
  // 값이 있더라도 싣지 않아야 백엔드가 지금까지와 같은 고정값으로 map을 그린다.
  test('omits the search option when the service has no base application', () => {
    mockIsDefaultService.mockReturnValue(false);

    render(<ServiceMapFetcher />);

    const params = getRequestedParams();
    expect(params.calleeRange).toBeUndefined();
    expect(params.callerRange).toBeUndefined();
    expect(params.wasOnly).toBeUndefined();
    expect(params.bidirectional).toBeUndefined();
    expect(params.applicationName).toBeUndefined();
  });

  // 페이지가 선택을 세우기 전에 map이 먼저 그려지면 전체 기준으로 그렸다가 옮겨 가며 흔들린다.
  describe('the node carried into a map without a base application', () => {
    const node = (service: string, name: string) => ({
      key: `${service}^${name}^SPRING_BOOT`,
      applicationName: name,
      serviceType: 'SPRING_BOOT',
    });
    const response = {
      applicationMapData: {
        nodeDataArray: [
          node('A', 'a-1'),
          { type: 'service', key: 'B', serviceName: 'B', nodes: [node('B', 'a-1')] },
        ],
        linkDataArray: [],
      },
    };
    const selectedId = () => mockServerMapCore.mock.lastCall?.[0].selectedId;
    const renderFetcher = (store = createStore()) => {
      mockIsDefaultService.mockReturnValue(false);
      mockUseGetServiceMap.mockReturnValue({ data: response, isLoading: false, error: null });
      const ui = () => (
        <Provider store={store}>
          <ServiceMapFetcher />
        </Provider>
      );
      const { rerender } = render(ui());
      return { store, rerender: () => rerender(ui()) };
    };

    test('is given to the map from the first render, and kept after the path is cleaned', () => {
      const { rerender } = renderFetcher();
      expect(mockServerMapCore.mock.calls[0][0].selectedId).toBe('A^a-1^SPRING_BOOT');

      mockApplication = null;
      rerender();
      expect(selectedId()).toBe('A^a-1^SPRING_BOOT');
    });

    test('is found by its key when it belongs to another service', () => {
      mockApplication = null;
      const store = createStore();
      store.set(serverMapCarriedNodeAtom, { path: '/', nodeKey: 'B^a-1^SPRING_BOOT' });
      renderFetcher(store);

      expect(mockServerMapCore.mock.calls[0][0].selectedId).toBe('B^a-1^SPRING_BOOT');
    });

    test('does not come back when the real selection is cleared', () => {
      const { store } = renderFetcher();
      act(() => store.set(serverMapCurrentTargetAtom, { id: 'A^a-1^SPRING_BOOT', type: 'node' }));
      act(() => store.set(serverMapCurrentTargetAtom, undefined));

      expect(selectedId()).toBeUndefined();
    });
  });
});
