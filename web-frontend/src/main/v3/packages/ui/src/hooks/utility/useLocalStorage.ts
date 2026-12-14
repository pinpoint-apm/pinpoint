import React from 'react';
import { useLocalStorage as useLocalStorageTS } from 'usehooks-ts';
import { APP_SETTING_KEYS, EXPERIMENTAL_CONFIG_KEYS } from '@pinpoint-fe/ui/src/constants';
import {
  removeLocalStorageValue,
  setLocalStorageValue,
} from '@pinpoint-fe/ui/src/utils/localStorage';

type LocalStorageKeyTypes = APP_SETTING_KEYS | EXPERIMENTAL_CONFIG_KEYS | string;

export const useLocalStorage = <T, K extends LocalStorageKeyTypes = LocalStorageKeyTypes>(
  key: K,
  initialValue: T,
) => {
  const [data, setData] = useLocalStorageTS<T>(key, () => {
    try {
      const initValue = window.localStorage.getItem(key);

      if (initValue === null || initValue === undefined || initValue === 'undefined') {
        return initialValue;
      }

      return JSON.parse(initValue);
    } catch (error) {
      console.error('Error getting local storage item:', error);
      return initialValue;
    }
  });

  // key는 effect event로 읽는다. key만 바뀐 렌더에 이전 key의 data를 새 key에 써 버리지 않도록
  // 트리거는 data 하나로 둔다.
  const persistValue = React.useEffectEvent((value: T) => {
    setLocalStorageValue(key, value);
  });
  React.useEffect(() => {
    if (data !== undefined && data !== null && data !== 'undefined') {
      persistValue(data);
    }
  }, [data]);

  return [data, setData] as [T, React.Dispatch<React.SetStateAction<T>>];
};

export const useExpiredLocalStorage = <
  T extends {
    value?: unknown;
    expire: number; // ms
  },
  K extends LocalStorageKeyTypes = LocalStorageKeyTypes,
>(
  key: K,
  initialValue?: T,
) => {
  const [data, setData] = useLocalStorage(key, initialValue);

  // key는 effect event로 읽는다. 만료 검사는 지금처럼 data가 바뀔 때만 한다.
  const removeValue = React.useEffectEvent(() => {
    removeLocalStorageValue(key);
  });
  React.useEffect(() => {
    const now = new Date().getTime();

    if (data?.expire && data?.expire < now) {
      removeValue();
    }
  }, [data]);

  return [data, setData] as [T, React.Dispatch<React.SetStateAction<T>>];
};
