import React from 'react';
import { useDeleteUserGroup, useGetUserGroup } from '@pinpoint-fe/ui/src/hooks';
import { useTranslation } from 'react-i18next';
import { DataTable } from '../../../DataTable';
import { useReactToastifyToast } from '../../../Toast';
import { getUserGroupTableColumns } from './userGroupTableColumns';
import { useNavigate } from 'react-router';
import { APP_PATH, ConfigUserGroup } from '@pinpoint-fe/ui/src/constants';
import { convertParamsToQueryString } from '@pinpoint-fe/ui/src/utils';
import { UserGroupTableToolbar } from './UserGroupTableToolbar';

export interface UserGroupTableFetcherProps {
  userId?: string;
  enableUserGroupAdd?: boolean;
  enableAllUserGroupRemove?: boolean;
  enableOnlyMyUserGroupRemove?: boolean;
}

export const UserGroupTableFetcher = ({
  userId = '',
  enableAllUserGroupRemove = false,
  enableOnlyMyUserGroupRemove = true,
  ...props
}: UserGroupTableFetcherProps) => {
  const navigate = useNavigate();
  const toast = useReactToastifyToast();
  const { t } = useTranslation();
  const [query, setQuery] = React.useState('');
  const queryParams = query ? { userGroupId: query } : userId ? { userId } : {};
  const { data, refetch } = useGetUserGroup(queryParams);
  const myUserGroupListRef = React.useRef<ConfigUserGroup.UserGroup[]>([]);
  const myUserGroupList = query ? myUserGroupListRef.current : data;
  const { isMutating, onRemove } = useDeleteUserGroup({
    onCompleteRemove: () => {
      toast.success(t('COMMON.REMOVE_SUCCESS'), {
        autoClose: 2000,
      });
      refetch();
    },
  });

  const columns = getUserGroupTableColumns({
    disabled: (userGroupName: string) =>
      !(
        enableAllUserGroupRemove ||
        (enableOnlyMyUserGroupRemove && myUserGroupList?.some(({ id }) => id === userGroupName))
      ) || isMutating,
    label: {
      userGroupName: t('CONFIGURATION.USER_GROUP.LABEL.USER_GROUP_NAME'),
      actions: t('CONFIGURATION.COMMON.LABEL.ACTIONS'),
    },
    onClickRemove: (userGroupName: string) => onRemove({ id: userGroupName, userId }),
  });

  // data가 바뀔 때만 갱신한다. query는 그 시점의 값을 읽기만 한다.
  const syncMyUserGroupList = React.useEffectEvent((nextData?: ConfigUserGroup.UserGroup[]) => {
    if (query) {
      return;
    }

    myUserGroupListRef.current = nextData || [];
  });

  React.useEffect(() => {
    syncMyUserGroupList(data);
  }, [data]);

  return (
    <div className="space-y-2">
      <UserGroupTableToolbar
        userId={userId}
        onCompleteAdd={refetch}
        onClickSearch={setQuery}
        {...props}
      />
      <div className="border rounded-md">
        <DataTable
          autoResize
          columns={columns}
          data={data || []}
          onClickRow={(data) => {
            navigate(
              `${APP_PATH.CONFIG_USER_GROUP}?${convertParamsToQueryString({
                groupName: data.original.id,
              })}`,
            );
          }}
        />
      </div>
    </div>
  );
};
