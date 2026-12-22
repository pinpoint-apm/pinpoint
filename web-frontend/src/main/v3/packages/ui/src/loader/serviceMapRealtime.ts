import { APP_PATH } from '@pinpoint-fe/ui/src/constants';
import { DEFAULT_SERVICE } from '@pinpoint-fe/ui/src/atoms';
import { getRequestService } from '@pinpoint-fe/ui/src/hooks';
import { getServiceMapRealtimePath, parseServiceScopedPath } from '@pinpoint-fe/ui/src/utils';
import { LoaderFunctionArgs, redirect } from 'react-router';
import { resolveHiddenPageRedirect } from './hiddenPage';

/**
 * servicemap 실시간 보기의 라우트 로더.
 *
 * 표준 형태는 `/serviceMap/realtime/{serviceName}/{application}@{serviceType}?` 하나뿐이다.
 * 실시간 보기는 기간을 "지금부터 5분 전"으로 화면이 직접 만들기 때문에 query string이 없다.
 *
 * 1) serviceName 세그먼트가 없으면 현재 보고 있는 service를 붙인다.
 * 2) 실려 들어온 query string은 지운다. (servermap 실시간 보기와 같은 처리)
 *
 * DEFAULT가 아닌 service의 경로에 실린 application 세그먼트는 **지우지 않는다.** 그 service는 소속
 * application을 모두 모아 그려 기준 application이 없지만, 실린 application은 "이 노드를 보러 왔다"는
 * 뜻이다(기간 조회에서 고른 노드를 싣고 실시간 버튼을 누른 경우 등). 화면(`RealtimePage`)이 경로에서
 * 지우기 전에 읽어 그 노드를 고른다 — servicemap 로더와 `ServerMapPage`의 관계와 같다(이슈 #11280,
 * #11390). 여기서 리다이렉트로 지우면 화면이 그 application을 읽을 기회가 없다.
 *
 * 두 가지를 따로 판단해 각각 리다이렉트하지 않고 목적지를 한 번에 정한다.
 */
export const serviceMapRealtimeLoader = async ({ request }: LoaderFunctionArgs) => {
  try {
    // servicemap이 꺼져 있으면 이 화면은 메뉴에 없다. servermap 실시간 보기로 옮긴다.
    const hiddenPageRedirect = await resolveHiddenPageRedirect(request.url);

    if (hiddenPageRedirect) {
      return redirect(hiddenPageRedirect);
    }

    const { pathname, search } = new URL(request.url);
    const { serviceName, application } = parseServiceScopedPath(
      APP_PATH.SERVICE_MAP_REALTIME,
      pathname,
    );

    if (!serviceName || search) {
      // 위 `resolveHiddenPageRedirect`가 이미 configuration을 읽어 두었으므로(`getConfiguration`이
      // 그 값을 `configurationAtom`에도 넣는다) 보통은 여기서 service가 정해진다. 백엔드가 죽어
      // 설정을 못 읽은 경우에만 undefined이고, 그때는 DEFAULT로 다룬다.
      return redirect(
        getServiceMapRealtimePath(
          serviceName || getRequestService() || DEFAULT_SERVICE,
          application,
        ),
      );
    }

    return application;
  } catch (err) {
    console.error('Error in serviceMapRealtimeLoader:', err);
    return null;
  }
};
