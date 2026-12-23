import React from 'react';
import { useSetAtom } from 'jotai';
import { servicesAtom } from '@pinpoint-fe/ui/src/atoms';
import { useGetServices } from '@pinpoint-fe/ui/src/hooks';
import { useEnableServiceMap } from './useEnableServiceMap';

export const useServicesFetch = () => {
  // configurationAtom에서 직접 읽어 enable을 판단한다(`useEnableServiceMap`). fetch 인터셉터와
  // 같은 atom, 같은 규칙이다. service 목록은 service와 무관한 응답이라 요청에 serviceName은 실리지
  // 않는다(`SERVICE_AGNOSTIC_ENDPOINTS`).
  const enableServiceMap = useEnableServiceMap();
  const { data: services } = useGetServices({ enabled: enableServiceMap });
  const setServices = useSetAtom(servicesAtom);

  React.useEffect(() => {
    if (!enableServiceMap) {
      setServices(undefined);
      return;
    }
    setServices(services);
  }, [enableServiceMap, services, setServices]);
};
