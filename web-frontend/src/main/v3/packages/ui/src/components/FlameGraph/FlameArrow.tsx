import { FlamePoint, toFlameArrowPath } from './flameArrowPath';

export interface FlameArrowProps {
  // 시작 노드의 오른쪽 가운데부터 도착 노드의 왼쪽 가운데까지 이어지는 꺾은선 (routeFlameArrow)
  points: FlamePoint[];
}

export const FlameArrow = ({ points }: FlameArrowProps) => {
  const d = toFlameArrowPath(points);
  if (!d) {
    return null;
  }

  return (
    <>
      <marker
        id="arrowhead"
        markerWidth="8"
        markerHeight="5.6"
        refX="8"
        refY="2.8"
        orient="auto"
        markerUnits="strokeWidth"
      >
        <polygon points="0 0, 8 2.8, 0 5.6" fill="black" />
      </marker>
      <path d={d} fill="none" stroke="black" strokeWidth="1.25" markerEnd="url(#arrowhead)" />
    </>
  );
};
