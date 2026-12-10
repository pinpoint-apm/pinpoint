import React from 'react';
import { colors } from '@pinpoint-fe/ui/src/constants';

export const flameGraphDefaultConfig = {
  height: {
    node: 20,
    timeline: 48,
  },
  width: {
    // 0ms처럼 아주 짧은 호출도 보이고 클릭할 수 있도록 보장하는 최소 폭(px)
    minNode: 4,
  },
  padding: {
    top: 8,
    bottom: 0,
    // 그래프 양 끝의 여백. 맨 끝에 있는 노드로 드나드는 비동기 화살표가 곧게 뻗고 꺾을 자리다.
    // (flameArrowPath의 LEAD + MARGIN보다 넉넉해야 화살표가 뭉개지지 않는다)
    right: 30,
    left: 30,
    // 노드 안 글자의 좌우 여백
    text: 10,
    group: 20,
  },
  color: {
    axis: colors.gray[300],
    time: colors.gray[400],
  },
  yAxisCount: 10,
};

export const FlameGraphConfigContext = React.createContext<{
  config: typeof flameGraphDefaultConfig;
  // setConfig: React.Dispatch<React.SetStateAction<typeof flameGraphDefaultConfig>>;
}>({
  config: flameGraphDefaultConfig,
  // setConfig: () => {},
});
