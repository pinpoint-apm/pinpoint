import {
  ApplicationType,
  FilteredMapType as FilteredMap,
  GetServerMap,
} from '@pinpoint-fe/ui/src/constants';
import { Edge as ServerMapEdge, Node as ServerMapNode } from '@pinpoint-fe/server-map';

export type Edge = ServerMapEdge;
export type Node = ServerMapNode;

/**
 * 기준 노드 id에서 application을 읽는다. 읽을 수 없으면 빈 문자열이다.
 * (`getBaseNodeId`가 실제 node.key를 돌려주므로 그 형식들을 그대로 받는다.)
 *
 * 형식 판별은 `parseNodeApplication` 하나에 맡긴다 — 규칙이 바뀔 때 고칠 곳이 하나여야 한다.
 */
export const parseBaseNodeId = (
  baseNodeId: string,
): { applicationName: string; serviceType: string } => {
  const parsed = parseNodeApplication(baseNodeId);

  return {
    applicationName: parsed?.applicationName ?? '',
    serviceType: parsed?.serviceType ?? '',
  };
};

/**
 * 앞에서부터 첫 번째 **escape되지 않은** '^'의 위치. 없으면 -1.
 * 앞에 붙은 '\'의 개수가 짝수면 escape되지 않은 것이다(백엔드 `ServiceNodeNameParser`와 같은 규칙).
 */
const findServiceDelimiter = (value: string) => {
  for (let i = 0; i < value.length; i++) {
    if (value[i] !== '^') {
      continue;
    }

    let backslashCount = 0;
    for (let j = i - 1; j >= 0 && value[j] === '\\'; j--) {
      backslashCount++;
    }

    if (backslashCount % 2 === 0) {
      return i;
    }
  }

  return -1;
};

/** 백엔드 `ApplicationNameEscaper.unescape`와 같다. '\X'를 'X'로 되돌린다. */
const unescapeApplicationName = (value: string) => value.replace(/\\(.)/g, '$1');

/**
 * map에서 클릭한 노드/링크의 id에서 application을 읽는다. 읽을 수 없으면 null이다.
 *
 * id의 형태가 API마다 다르다(백엔드 `NodeName` / `ServiceNodeName`).
 * - servermap: `applicationName^serviceType` (2단, applicationName을 escape하지 않는다)
 * - servicemap: `serviceName^escape(applicationName)^serviceType` (3단)
 *
 * **백엔드 `ServiceNodeNameParser`와 같은 규칙으로 읽는다.** serviceType은 마지막 '^' 뒤,
 * applicationName은 그 앞부분을 첫 번째 escape되지 않은 '^'에서 잘라낸 나머지다.
 * 단순히 '^'로 쪼개 뒤 두 토큰을 쓰면, applicationName 안의 escape된 '^'(`a\^b`)를 구분자로
 * 읽어 이름이 잘린다(`svc^a\^b^TOMCAT` → `b`).
 *
 * 3단일 때만 unescape한다. 2단은 백엔드가 escape하지 않으므로(`NodeName.newNodeKey`)
 * unescape하면 이름에 든 '\'가 사라진다.
 *
 * 마지막 토큰(serviceType)은 두 API 모두 `ServiceType.toString()`이라 값이 같다.
 *
 * servicemap의 service group(접힌 service) 노드·링크는 id가 serviceName 하나뿐이라 기준
 * application이 없다. URL 세그먼트를 파싱하는 `getApplicationTypeAndName`을 쓰면 3단 id에서
 * applicationName에 `serviceName^applicationName`이 들어오므로 이 함수를 쓴다.
 */
export const parseNodeApplication = (nodeId = ''): ApplicationType | null => {
  const lastDelimiter = nodeId.lastIndexOf('^');

  if (lastDelimiter === -1) {
    return null;
  }

  const serviceType = nodeId.slice(lastDelimiter + 1);
  const serviceNameAndApplication = nodeId.slice(0, lastDelimiter);
  const serviceDelimiter = findServiceDelimiter(serviceNameAndApplication);
  const applicationName =
    serviceDelimiter === -1
      ? serviceNameAndApplication
      : unescapeApplicationName(serviceNameAndApplication.slice(serviceDelimiter + 1));

  if (!applicationName || !serviceType) {
    return null;
  }

  return { applicationName, serviceType };
};

/**
 * map에서 클릭한 노드/링크의 id에서 serviceName을 읽는다. 3단 id가 아니면 undefined다.
 *
 * `parseNodeApplication`과 같은 규칙으로 자른다 — 마지막 '^' 앞부분에서 첫 번째 escape되지 않은
 * '^'의 앞이 serviceName이다(백엔드 `ServiceNodeNameParser`).
 *
 * 2단 id(servermap, 설정이 꺼진 filteredMap)에는 serviceName이 없다. 그때 필터에 빈 값을
 * 싣지 않도록 undefined를 돌려준다 — 필터에 없으면 백엔드가 DEFAULT로 읽는다(`FilterDescriptor`).
 * service group(접힌 service) id는 serviceName 하나뿐이지만 application이 없어 기준이 될 수
 * 없으므로 역시 undefined다.
 */
export const parseNodeServiceName = (nodeId = ''): string | undefined => {
  const lastDelimiter = nodeId.lastIndexOf('^');

  if (lastDelimiter === -1) {
    return undefined;
  }

  const serviceNameAndApplication = nodeId.slice(0, lastDelimiter);
  const serviceDelimiter = findServiceDelimiter(serviceNameAndApplication);

  if (serviceDelimiter === -1) {
    return undefined;
  }

  return serviceNameAndApplication.slice(0, serviceDelimiter) || undefined;
};

const isSameApplication = (a?: ApplicationType | null, b?: ApplicationType | null) =>
  !!a && !!b && a.applicationName === b.applicationName && a.serviceType === b.serviceType;

/**
 * map 노드가 이 application의 것인지.
 *
 * **key의 뒤 두 토큰으로 비교한다.** 2단/3단 형식 차이에 걸리지 않는 유일한 방법이다.
 * 2단짜리 `nodeKey`와 비교하는 방법도 있지만, 그 필드의 serviceType은 `ServiceType.getName()`
 * 형식인데 URL에서 온 값은 `getDesc()` 형식이라 둘이 다른 타입에서 어긋난다
 * (`UNKNOWN_DB_EXECUTE_QUERY`의 desc는 `UNKNOWN_DB`, `SPRING_ORM_IBATIS`는 `SPRING`).
 * `key`는 두 형식 모두 desc이므로 같은 기준끼리 비교하게 된다.
 *
 * 권한이 없는 노드는 백엔드가 serviceType을 UNAUTHORIZED로 치환해 내려주므로 이름만 비교한다.
 */
export const isNodeOfApplication = (
  node: GetServerMap.NodeData | FilteredMap.NodeData,
  application?: ApplicationType | null,
) => {
  if (!application?.applicationName) {
    return false;
  }

  return (
    isSameApplication(parseNodeApplication(node.key), application) ||
    (node.applicationName === application.applicationName && node.serviceType === 'UNAUTHORIZED')
  );
};

/** map에서 이 application에 해당하는 노드. 없으면 undefined다. */
export const findNodeOfApplication = <T extends GetServerMap.NodeData | FilteredMap.NodeData>(
  nodes: T[] | undefined,
  application?: ApplicationType | null,
): T | undefined => nodes?.find((node) => isNodeOfApplication(node, application));

/**
 * map에서 이 application을 그리는 노드. 접힌 service group 안의 자식(`subNodes`)까지 찾는다.
 * 없으면 undefined다.
 *
 * `findNodeOfApplication`은 그래프에 그려지는 노드만 본다. 그런데 비DEFAULT servicemap에서는
 * application이 다른 service의 group에 묶여 그 자체로는 그려지지 않을 수 있다. 그 application을
 * **고른 것과 같은 선택**을 만들어야 할 때(링크로 들어온 application을 선택해 둘 때) 쓴다 —
 * group 노드를 돌려주면 안 된다. group은 선택 대상이 아니다(`ServiceMapFetcher#handleClickNode`).
 */
export const findNodeOrSubNodeOfApplication = (
  nodes: GetServerMap.NodeData[] | undefined,
  application?: ApplicationType | null,
): GetServerMap.NodeData | undefined => {
  const node = findNodeOfApplication(nodes, application);

  if (node) {
    return node;
  }

  for (const groupNode of nodes ?? []) {
    const subNode = Array.isArray(groupNode.subNodes)
      ? findNodeOfApplication(groupNode.subNodes, application)
      : undefined;

    if (subNode) {
      return subNode;
    }
  }

  return undefined;
};

/**
 * map 링크가 이 두 application을 잇는 것인지. 노드와 같은 이유로 `key`의 뒤 두 토큰으로 비교한다.
 * 링크 key는 노드 이름 둘을 '~'로 이은 것이다(`{from}~{to}`).
 */
export const isLinkOfApplications = (
  link: GetServerMap.LinkData | FilteredMap.LinkData,
  from?: ApplicationType | null,
  to?: ApplicationType | null,
) => {
  const [fromSegment, toSegment] = (link.key ?? '').split('~');

  return (
    isSameApplication(parseNodeApplication(fromSegment), from) &&
    isSameApplication(parseNodeApplication(toSegment), to)
  );
};

/** map에서 이 두 application을 잇는 링크. 없으면 undefined다. */
export const findLinkOfApplications = <T extends GetServerMap.LinkData | FilteredMap.LinkData>(
  links: T[] | undefined,
  from?: ApplicationType | null,
  to?: ApplicationType | null,
): T | undefined => links?.find((link) => isLinkOfApplications(link, from, to));

// applicationName^serviceType (2-part). serviceMap 응답 노드는 key가
// serviceName^applicationName^serviceType (3-part)지만 별도로 nodeKey(2-part) 필드를 가진다.
// 매칭 시 둘 다 비교하고, 매칭된 노드의 실제 key를 반환하여 cytoscape id와 일치시킨다.
export const getBaseNodeId = ({
  application,
  applicationMapData,
}: {
  application: ApplicationType | null;
  applicationMapData?: GetServerMap.ApplicationMapData | FilteredMap.ApplicationMapData;
}) => {
  if (application && applicationMapData) {
    const nodeList = applicationMapData.nodeDataArray;
    const baseNodeId = `${application?.applicationName}^${application?.serviceType}`;

    if (nodeList.length === 0) return baseNodeId;

    const matched = (nodeList as GetServerMap.NodeData[]).find(
      (n) => n.key === baseNodeId || n.nodeKey === baseNodeId,
    );
    if (matched) return matched.key;
    // 사용자가 진입한 application이 service group의 자식 노드인 경우, 그래프에 그려지는
    // service group 노드의 key를 base로 사용한다.
    const groupContaining = (nodeList as GetServerMap.NodeData[]).find(
      (n) =>
        Array.isArray(n.subNodes) &&
        n.subNodes.some((inner) => inner.key === baseNodeId || inner.nodeKey === baseNodeId),
    );
    if (groupContaining) return groupContaining.key;
    // 권한이 없는 노드는 백엔드가 serviceType을 UNAUTHORIZED로 치환해 내려준다.
    // serviceMap 응답에서는 key가 3-part(serviceName^app^UNAUTHORIZED)이고 nodeKey가
    // 2-part(app^UNAUTHORIZED)이므로, 합성한 2-part id 대신 실제 노드의 key를 반환해
    // cytoscape id(=node.key)와 일치시켜야 센터링/하이라이트가 동작한다.
    const unauthorizedKey = baseNodeId.replace(/\^[^^]*$/, '^UNAUTHORIZED');
    const unauthorizedNode = (nodeList as GetServerMap.NodeData[]).find(
      (n) => n.key === unauthorizedKey || n.nodeKey === unauthorizedKey,
    );
    if (unauthorizedNode) return unauthorizedNode.key;
    // 권한 없는 노드가 service group의 자식인 경우, 그래프에 그려지는 것은 그룹 노드이므로
    // subNodes까지 탐색해 그룹 노드의 key를 base로 사용한다. (위 groupContaining과 동일한 처리)
    const groupContainingUnauthorized = (nodeList as GetServerMap.NodeData[]).find(
      (n) =>
        Array.isArray(n.subNodes) &&
        n.subNodes.some(
          (inner) => inner.key === unauthorizedKey || inner.nodeKey === unauthorizedKey,
        ),
    );
    if (groupContainingUnauthorized) return groupContainingUnauthorized.key;
    return unauthorizedKey;
  }
  return '';
};

// apdexSlot은 백엔드가 미리 집계해 보내는 0~24개의 Apdex 점수 배열이다.
// 배열 길이에 맞춰 칸을 나누어 timeSeriesApdexInfo로 렌더링한다.
const APDEX_SLOT_MAX = 24;
// 백엔드의 ApdexScoreSlotViewBuilder.UNCOLLECTED_VALUE. 데이터가 수집되지 않은 슬롯을 의미하며
// 시각화에서는 Excellent(1)와 동일하게 다룬다.
const APDEX_UNCOLLECTED = -1;

export const getTimeSeriesApdexInfo = (
  node: GetServerMap.NodeData | FilteredMap.NodeData,
): number[] => {
  const { isAuthorized } = node;
  const apdexSlot = 'apdexSlot' in node ? node.apdexSlot : undefined;

  if (!isAuthorized || !apdexSlot || apdexSlot.length === 0) {
    return [];
  }

  return apdexSlot
    .slice(0, APDEX_SLOT_MAX)
    .map((score) => (score === APDEX_UNCOLLECTED ? 1 : score));
};

/**
 * map에서 고른 대상이 **merged**인지 — 그래프가 여러 노드/링크를 하나로 묶어 그린 것.
 *
 * 묶인 것의 id는 합성값(`{source}_MergeSingleNodesByServerMap^MONGO`)이라 map 데이터에서 찾을 수
 * 없다. 그래서 "묶음 목록(`nodes`/`edges`)은 있는데 그 id로 찾은 데이터는 없다"로 판별한다.
 *
 * 목록에서 자식 하나를 고르면 `nodes`는 목록을 계속 보여주려고 그대로 남고 id만 실제 노드 key로
 * 바뀐다. 그러면 데이터가 잡히므로 더 이상 merged가 아니다.
 */
export const isMergedMapTarget = (
  currentTarget: { nodes?: unknown[]; edges?: unknown[] } | undefined,
  currentTargetData: unknown,
): boolean => !!(currentTarget?.nodes || currentTarget?.edges) && !currentTargetData;

/**
 * 이 노드를 호출하는 application(들어오는 링크의 출발지). 하나로 정해지지 않으면 undefined다.
 *
 * 통계 API는 `applicationName`/`serviceTypeName`을 **상대편(기준) application**으로 쓰고
 * `nodeKey`로 볼 노드를 정한다(`ServerMapHistogramController#getStatisticsFromServerMap`).
 * DB·캐시처럼 자기 agent가 없는 리프 노드는 호출자 링크에서 수치가 나오므로, 기준을 노드 자신으로
 * 두면 백엔드가 그 노드를 map 중심으로 놓는 다른 분기로 빠진다.
 *
 * 들어오는 링크가 여럿이면 어느 쪽을 기준으로 삼을지 정할 수 없으므로 undefined를 돌려주고,
 * 호출부가 기존 기준(노드 자신)을 그대로 쓰게 한다.
 */
export const findCallerApplication = (
  links: (GetServerMap.LinkData | FilteredMap.LinkData)[] | undefined,
  nodeKey: string | undefined,
): ApplicationType | undefined => {
  if (!nodeKey) {
    return undefined;
  }

  const inboundLinks = (links ?? []).filter((link) => link.to === nodeKey);
  if (inboundLinks.length !== 1) {
    return undefined;
  }

  const { applicationName, serviceType } = inboundLinks[0].sourceInfo ?? {};
  return applicationName && serviceType ? { applicationName, serviceType } : undefined;
};

/**
 * 이 노드가 호출하는 application(나가는 링크의 도착지). 하나로 정해지지 않으면 undefined다.
 * `findCallerApplication`의 반대 방향이다.
 *
 * **USER 노드의 기준 application을 찾는 데 쓴다.** USER 노드의 내부 application 이름은
 * `{앱이름}_{호출되는쪽 타입이름}`으로 합성된 값이라(`UserNodeUtils#newUserNodeName`) 그 자체로는
 * 조회 기준이 될 수 없다. 그리고 **문자열을 쪼개 되돌릴 수도 없다** — 앱 이름과 타입 이름 둘 다
 * `_`를 가질 수 있어서(`IdValidateUtils.ID_PATTERN_VALUE` = `[a-zA-Z0-9._\-]+`,
 * 타입 쪽은 `SPRING_BOOT`·`MYSQL_EXECUTE_QUERY` 등) 경계를 알 수 없다:
 * `my_app_TOMCAT`은 `my_app`+`TOMCAT`일 수도 `my`+`app_TOMCAT`일 수도 있다.
 *
 * 나가는 링크의 `targetInfo`가 그 값을 **파싱 없이** 갖고 있다:
 * `{ from: 'ApiGateway_SPRING_BOOT^USER', targetInfo: { applicationName: 'ApiGateway',
 * serviceType: 'SPRING_BOOT' } }`. 이 값이 곧 백엔드가 기대하는 루트다 — USER 노드는 그 WAS의
 * 호출자이므로 백엔드가 `isToNode`로 방향을 알아내 `toApplications`에 넣는다.
 *
 * @param nodeKey 노드의 `key` 필드(링크의 `from`/`to`와 같은 형식). `nodeKey` 필드가 아니다.
 */
export const findCalleeApplication = (
  links: (GetServerMap.LinkData | FilteredMap.LinkData)[] | undefined,
  nodeKey: string | undefined,
): ApplicationType | undefined => {
  if (!nodeKey) {
    return undefined;
  }

  const outboundLinks = (links ?? []).filter((link) => link.from === nodeKey);
  if (outboundLinks.length !== 1) {
    return undefined;
  }

  const { applicationName, serviceType } = outboundLinks[0].targetInfo ?? {};
  return applicationName && serviceType ? { applicationName, serviceType } : undefined;
};

/**
 * 이 노드를 호출하는 WAS 중 **호출 수(`totalCount`)가 가장 많은 것.** 호출하는 WAS가 없으면 undefined다.
 * 호출 수가 같으면 링크 목록에서 먼저 나온 것을 고른다.
 *
 * **UNKNOWN 노드의 기준 application을 찾는 데 쓴다** (→ `getUnknownNodeBaseApplication`).
 * `findCallerApplication`과 달리 호출자가 여럿이어도 하나를 고른다.
 *
 * 펼친 service group 안의 링크는 응답에서 group의 `subLinks`에만 있으므로 그것까지 본다
 * (`withServiceGroupChildren`과 같은 규칙이다. 그 함수는 이 파일을 import하는 `serviceMap.ts`에 있어
 * 여기서 가져오지 않는다).
 *
 * @param nodeKey 노드의 `key` 필드(링크의 `from`/`to`와 같은 형식). `nodeKey` 필드가 아니다.
 */
export const findTopCallerWasApplication = (
  links: (GetServerMap.LinkData | FilteredMap.LinkData)[] | undefined,
  nodeKey: string | undefined,
): ApplicationType | undefined => {
  if (!nodeKey) {
    return undefined;
  }

  const allLinks = (links ?? []).flatMap((link) => [
    link,
    ...((link as { subLinks?: (GetServerMap.LinkData | FilteredMap.LinkData)[] }).subLinks ?? []),
  ]);

  let topLink: GetServerMap.LinkData | FilteredMap.LinkData | undefined;
  for (const link of allLinks) {
    if (link.to !== nodeKey) {
      continue;
    }
    const { applicationName, serviceType, nodeCategory } = link.sourceInfo ?? {};
    if (!applicationName || !serviceType || nodeCategory !== GetServerMap.NodeCategory.SERVER) {
      continue;
    }
    if (!topLink || (link.totalCount ?? 0) > (topLink.totalCount ?? 0)) {
      topLink = link;
    }
  }

  if (!topLink) {
    return undefined;
  }
  const { applicationName, serviceType } = topLink.sourceInfo;
  return { applicationName, serviceType };
};

/**
 * UNKNOWN 노드를 골랐을 때 통계 조회의 기준 application. UNKNOWN 노드가 아니거나 기준을 정할 수
 * 없으면 undefined다 — 호출부는 원래 기준을 그대로 쓴다.
 *
 * **UNKNOWN 노드는 자기 자신이 기준이 될 수 없다.** UNKNOWN은 저장된 이름이 아니라 web이 붙인
 * 이름표다. collector는 에이전트 없는 호출 대상을 RPC 타입 이름(`host^HTTP_CLIENT_4` 등)으로
 * 저장하고, web이 map을 그릴 때 받는 쪽 에이전트를 못 찾으면 타입만 UNKNOWN으로 바꾼다
 * (`RpcCallProcessor`). 그래서 `host^UNKNOWN`을 루트로 보내면 백엔드가 그 이름으로 호출자를 찾지
 * 못해(InLink가 없다) 빈 히스토그램을 돌려준다.
 *
 * 그래서 **호출 수가 가장 많은 WAS**를 기준으로 삼는다(→ `findTopCallerWasApplication`). 그러면
 * 백엔드는 "그 WAS에서 본 UNKNOWN 노드"의 수치를 만든다. DEFAULT·비DEFAULT service 모두 같은 규칙이다.
 */
export const getUnknownNodeBaseApplication = (
  currentTarget:
    | {
        type?: 'node' | 'edge';
        applicationName?: string;
        serviceType?: string;
        nodes?: unknown[];
        edges?: unknown[];
      }
    | undefined,
  currentTargetData: unknown,
  links?: (GetServerMap.LinkData | FilteredMap.LinkData)[],
): ApplicationType | undefined => {
  if (currentTarget?.type !== 'node' || isMergedMapTarget(currentTarget, currentTargetData)) {
    return undefined;
  }

  const nodeData = currentTargetData as GetServerMap.NodeData | undefined;
  // UNKNOWN 타입은 name==desc=='UNKNOWN'이라 표시용 필드로도 안전하게 판별된다.
  if ((currentTarget.serviceType ?? nodeData?.serviceType) !== 'UNKNOWN') {
    return undefined;
  }

  return findTopCallerWasApplication(links, nodeData?.key);
};

/**
 * `nodeKey`(`applicationName^serviceTypeName`)에서 **조회용** application을 만든다.
 *
 * 노드의 `applicationName`·`serviceType` 필드는 화면 표시용이라 조회 기준으로 쓸 수 없다.
 * 타입 검사에 걸리지 않고 조용히 빈 데이터나 400이 되므로 반드시 `nodeKey`에서 뽑는다:
 *
 * | 노드 | 표시용 필드 | `nodeKey` |
 * |---|---|---|
 * | USER | `USER` / `USER` — 이름이 리터럴로 치환된다(`Node#getApplicationTextName`, 2014년부터) | `myapp_TOMCAT^USER` |
 * | MySQL | `{dbId}` / `MYSQL` — `serviceType`은 `getDesc()`다 | `{dbId}^MYSQL_EXECUTE_QUERY` |
 * | MSSQL | `{dbId}` / `MSSQLSERVER` — 그 이름의 타입이 없어 400이 된다 | `{dbId}^MSSQL_EXECUTE_QUERY` |
 *
 * 백엔드는 `serviceTypeName`을 `getName()`으로 해석하므로(`ApplicationValidator#newApplication`
 * → `findServiceTypeByName`) desc를 보내면 다른 타입에 붙거나 `UNDEFINED`가 된다.
 * map 노드로 뜨는 타입 중 desc≠name인 것: `MYSQL`/`ORACLE`/`POSTGRESQL`/`MONGO`/`CUBRID`/
 * `INFORMIX`/`CLICK_HOUSE`/`UNKNOWN_DB`의 `*_EXECUTE_QUERY`, `MSSQLSERVER`, `JDK_HTTPCONNECTOR`.
 * WAS 타입은 둘이 같아서 문제가 드러나지 않는다 — WAS 노드만 눌러 보면 정상으로 보인다.
 *
 * 구분자는 **첫 `^`** 하나다. 백엔드도 같은 규칙으로 쪼갠다
 * (`ServerMapHistogramController#newApplication`의 `split(nodeKey, 2)`).
 * `key`와 달리 `nodeKey`는 servicemap에서도 항상 2단이다(`NodeView`가 service를 붙이지 않는다).
 */
export const parseNodeKeyApplication = (nodeKey?: string): ApplicationType | undefined => {
  if (!nodeKey) {
    return undefined;
  }

  const delimiterIndex = nodeKey.indexOf('^');
  if (delimiterIndex <= 0) {
    return undefined;
  }

  const applicationName = nodeKey.slice(0, delimiterIndex);
  const serviceType = nodeKey.slice(delimiterIndex + 1);
  return applicationName && serviceType ? { applicationName, serviceType } : undefined;
};

/**
 * 우측 패널의 조회가 기준으로 삼을 application. 경로에 application이 없는 화면
 * (service 전체를 모아 그린 servicemap)에서 이 값이 기준이 된다.
 *
 * - merged 대상이면 **없다.** 여러 application을 묶은 것이라 기준이 성립하지 않는다.
 *   `applicationName` 자리에 있는 것은 그래프가 붙인 라벨("total: 2")이므로 그대로 쓰면 그 이름으로
 *   조회가 나간다. servermap은 경로의 application이 기준이 되어 가려져 있었고, 경로에 application이
 *   없는 servicemap에서 드러났다. (이슈 #10587)
 * - **merged 묶음 목록에서 고른 노드는 그 노드의 호출자가 기준이다.** servermap에서는 경로의
 *   application(map 중심)이 그 자리를 맡는데, 경로에 application이 없는 servicemap에서 노드 자신을
 *   기준으로 두면 요청이 다른 분기로 빠져 수치가 달라진다(→ `findCallerApplication`).
 * - **USER 노드는 그 USER가 호출하는 WAS가 기준이다**(→ `findCalleeApplication`). 이름이
 *   `{앱이름}_{타입이름}`으로 합성된 값이라 자기 자신을 기준으로 삼을 수 없다.
 * - 그 외 노드면 그 노드. 노드 자신을 기준으로 삼는 것은 그 application을 직접 열어 본 것과 같은
 *   결과가 된다. **식별자는 `nodeKey`에서 뽑는다**(→ `parseNodeKeyApplication`) — 표시용
 *   `applicationName`/`serviceType`을 그대로 쓰면 DB·캐시 노드가 조용히 빈 데이터나 400이 된다.
 *   nodeKey를 아직 모르는 순간에는 클릭 즉시 채워지는 `currentTarget`으로 폴백한다.
 * - 링크면 출발지 노드. 링크 통계의 기준도 출발지이므로 같은 기준이다.
 */
export const getSelectedTargetApplication = (
  currentTarget:
    | {
        type?: 'node' | 'edge';
        applicationName?: string;
        serviceType?: string;
        nodes?: unknown[];
        edges?: unknown[];
      }
    | undefined,
  // map API마다 노드/링크 타입이 갈리므로(servermap · servicemap · filteredMap)
  // 여기서는 읽는 필드만 좁혀서 본다.
  currentTargetData: unknown,
  /** merged 묶음에서 고른 노드의 호출자를 찾는 데 쓴다. 없으면 그 보정을 하지 않는다. */
  links?: (GetServerMap.LinkData | FilteredMap.LinkData)[],
): ApplicationType | undefined => {
  if (isMergedMapTarget(currentTarget, currentTargetData)) {
    return undefined;
  }

  if (currentTarget?.type === 'node') {
    const nodeData = currentTargetData as GetServerMap.NodeData | undefined;

    const isFromMergedGroup = !!(currentTarget.nodes || currentTarget.edges);
    if (isFromMergedGroup) {
      const caller = findCallerApplication(links, nodeData?.key);
      if (caller) {
        return caller;
      }
    }

    // USER 노드는 이름이 합성값이라 자기 자신이 기준이 될 수 없다. 이 USER가 호출하는 WAS가
    // 기준이다 → `findCalleeApplication`. (`serviceType`은 USER 타입에서 name==desc=='USER'라
    // 표시용 필드로도 안전하게 판별된다. 같은 판별을 `serverMapCurrentTargetDataAtom`도 쓴다.)
    if ((currentTarget.serviceType ?? nodeData?.serviceType) === 'USER') {
      const callee = findCalleeApplication(links, nodeData?.key);
      if (callee) {
        return callee;
      }
    }

    // UNKNOWN 노드는 web이 붙인 이름표라 자기 자신이 기준이 될 수 없다. 호출 수가 가장 많은
    // WAS가 기준이다 → `getUnknownNodeBaseApplication`.
    const unknownNodeBase = getUnknownNodeBaseApplication(currentTarget, currentTargetData, links);
    if (unknownNodeBase) {
      return unknownNodeBase;
    }

    // 노드 자신이 기준일 때도 **표시용 필드가 아니라 `nodeKey`에서** 뽑는다
    // (→ `parseNodeKeyApplication`). map 데이터가 아직 안 붙어 nodeKey를 모르는 순간에는
    // 표시용 필드로 폴백한다 — 예전과 같은 동작이고, 붙는 즉시 정확한 값으로 바뀐다.
    const fromNodeKey = parseNodeKeyApplication(nodeData?.nodeKey);
    if (fromNodeKey) {
      return fromNodeKey;
    }

    const { applicationName, serviceType } = currentTarget;
    return applicationName && serviceType ? { applicationName, serviceType } : undefined;
  }

  // 링크는 표시용 `sourceInfo`를 그대로 쓴다. 링크 조회(`/servermap/linkHistogram`)는 이 값이 아니라
  // 링크의 sourceInfo/targetInfo에서 service·applicationName·serviceTypeCode를 직접 읽기 때문에
  // (`useGetHistogramStatistics`) 이 값이 조회에 영향을 주지 않는다. 링크의 출발지는 호출하는 쪽이라 WAS 아니면 USER인데,
  // WAS는 name==desc라 어긋날 값도 없다.
  const sourceInfo = (currentTargetData as GetServerMap.LinkData | undefined)?.sourceInfo;
  return sourceInfo?.applicationName && sourceInfo?.serviceType
    ? { applicationName: sourceInfo.applicationName, serviceType: sourceInfo.serviceType }
    : undefined;
};

/**
 * 고른 노드를 다른 map 화면(기간 조회 ↔ 실시간 보기)으로 이어 보낼 때 경로에 실을 application.
 * 노드를 고르지 않았으면 null이다.
 *
 * 기준 application이 없는 map(비DEFAULT servicemap)은 경로의 application을 지우기 전에 읽어 그 노드를
 * 다시 고른다(`findNodeOrSubNodeOfApplication`, 이슈 #11280). 그래서 그 매처와 **같은 출처**인 노드
 * `key`에서 뽑는다(`parseNodeApplication`). 표시용 `applicationName`/`serviceType`을 실으면 desc≠name인
 * 타입에서 건너편이 그 노드를 찾지 못한다.
 *
 * - **서버(WAS) 노드만 싣는다.** 실린 application은 경로에서 지워지기 전에 사이드 메뉴의 "지금
 *   application"(`searchParametersAtom`)으로도 저장되어 inspector 같은 화면 링크에 쓰인다. DB·USER·
 *   UNKNOWN 노드가 실리면 그 링크가 application이 아닌 것을 여는 깨진 화면이 된다. 이름도 자유로워
 *   (`[host:port, …]` 등) 인코딩 없이 경로 세그먼트에 실을 수 없다. 실시간 보기도 서버 노드만
 *   차트를 그리므로 잃는 것이 없다.
 * - 링크는 싣지 않는다. 출발지 노드를 실으면 고르지 않은 노드가 선택된다.
 * - merged 묶음 자체도 싣지 않는다. 여러 노드를 묶은 것이라 하나로 정할 수 없다
 *   (묶음 목록에서 고른 노드는 데이터가 잡히므로 그 노드를 싣는다 → `isMergedMapTarget`).
 */
export const getSelectedNodeApplication = (
  currentTarget: { type?: 'node' | 'edge'; nodes?: unknown[]; edges?: unknown[] } | undefined,
  currentTargetData: unknown,
): ApplicationType | null => {
  if (currentTarget?.type !== 'node' || isMergedMapTarget(currentTarget, currentTargetData)) {
    return null;
  }

  const nodeData = currentTargetData as
    Pick<GetServerMap.NodeData, 'key' | 'nodeCategory'> | undefined;

  if (nodeData?.nodeCategory !== GetServerMap.NodeCategory.SERVER) {
    return null;
  }

  return parseNodeApplication(nodeData.key);
};
