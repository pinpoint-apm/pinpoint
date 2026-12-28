import { HiOutlineArrowRight } from 'react-icons/hi';
import { parseNodeApplication } from '@pinpoint-fe/ui/src/utils';
import { Edge, Node } from '@pinpoint-fe/server-map';
import { ServerIcon } from '../Application/ServerIcon';

export interface ChartsBoardHeaderProps {
  currentTarget: {
    id?: string;
    imgPath?: string;
    applicationName?: string;
    type?: string;
    source?: string;
    target?: string;
    nodes?: Node[];
    edges?: Edge[];
  } | null;
  /**
   * 묶음(자동 merge)을 골랐을 때 보여줄 개수. 주지 않으면 클릭한 순간의 개수를 쓴다.
   * 노드 필터로 숨긴 노드를 뺀 목록의 개수를 넘겨, map의 묶음 노드와 같은 숫자를 보여준다.
   */
  mergedTotal?: number;
}

export const ChartsBoardHeader = ({ currentTarget, mergedTotal }: ChartsBoardHeaderProps) => {
  // 묶음의 목록에서 노드 하나를 고르면 `nodes`는 남아 있고 id만 그 노드의 것이 된다. 그때는 이름을 보여준다.
  const isMergedNode =
    !!currentTarget?.nodes && !currentTarget.nodes.some(({ id }) => id === currentTarget.id);

  return (
    <div className="flex items-center h-12 gap-2 px-2 text-lg font-semibold shrink-0 border-b-1">
      {currentTarget &&
        (currentTarget?.type === 'node' ? (
          <>
            <ServerIcon application={currentTarget} className="" />
            <div className="truncate">
              {isMergedNode && mergedTotal !== undefined
                ? `total: ${mergedTotal}`
                : currentTarget?.applicationName}
            </div>
          </>
        ) : (
          (() => {
            // 링크의 source/target은 map 노드의 id다. servicemap 응답에서는 3-part
            // (serviceName^applicationName^serviceType)이므로 URL 세그먼트를 파싱하는
            // `getApplicationTypeAndName`으로 읽으면 이름 앞에 serviceName이 붙어 보인다.
            const sourceApp = parseNodeApplication(currentTarget?.source);
            const targetApp = currentTarget.edges
              ? {
                  applicationName: `total: ${mergedTotal ?? currentTarget.edges.length}`,
                  serviceType: parseNodeApplication(currentTarget.edges[0].target)?.serviceType,
                }
              : parseNodeApplication(currentTarget?.target);

            return (
              <div className="flex items-center justify-between w-full">
                <div className="flex items-center flex-1 gap-2">
                  <ServerIcon application={sourceApp ?? {}} className="" />
                  <div className="truncate">{sourceApp?.applicationName}</div>
                </div>
                <div className="w-5 mx-3">
                  <HiOutlineArrowRight />
                </div>
                <div className="flex items-center flex-1 gap-2">
                  <ServerIcon application={targetApp ?? {}} className="" />
                  <div className="truncate">{targetApp?.applicationName}</div>
                </div>
              </div>
            );
          })()
        ))}
    </div>
  );
};
