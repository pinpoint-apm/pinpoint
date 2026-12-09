import React from 'react';
import { useTranslation } from 'react-i18next';
import { RxDotsVertical } from 'react-icons/rx';
import { Button } from '../../components/ui/button';
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '../../components/ui/dropdown-menu';
import { AlarmPermissionContext } from './AlarmPermissionContext';

export interface AlarmActionButtonsProps<T> {
  data: T;
  onClickEdit?: (data?: T) => void;
  onClickDelete?: (data?: T) => void;
}

export const AlarmActionButtons = <T,>({
  data,
  onClickEdit,
  onClickDelete,
}: AlarmActionButtonsProps<T>) => {
  const { t } = useTranslation();
  const { permissionContext } = React.useContext(AlarmPermissionContext);

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button variant="outline" className="px-2 py-1">
          <RxDotsVertical />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent>
        <DropdownMenuItem
          className="hover:cursor-pointer"
          disabled={!permissionContext.edit}
          onClick={(e) => {
            e.stopPropagation();
            onClickEdit?.(data);
          }}
        >
          {t('COMMON.EDIT')}
        </DropdownMenuItem>
        <DropdownMenuSeparator />
        <DropdownMenuItem
          className="text-destructive focus:text-destructive hover:cursor-pointer"
          disabled={!permissionContext.delete}
          onClick={(e) => {
            e.stopPropagation();
            onClickDelete?.(data);
          }}
        >
          {t('COMMON.DELETE')}
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
};
