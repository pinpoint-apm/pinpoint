import type { TFunction } from 'i18next';
import { Webhook } from '@pinpoint-fe/ui/src/constants';
import { ColumnDef } from '@tanstack/react-table';
import { AlarmActionButtons } from '../Alarm';

export interface WebhookTableColumnsProps {
  onClickEdit?: (data?: Webhook.WebhookData) => void;
  onClickDelete?: (data?: Webhook.WebhookData) => void;
}

export const webhookTableColumns: (
  props: WebhookTableColumnsProps,
  t: TFunction,
) => ColumnDef<Webhook.WebhookData>[] = ({ onClickEdit, onClickDelete }, t) => [
  {
    accessorKey: 'alias',
    header: () => t('CONFIGURATION.WEBHOOK.ALIAS'),
    cell: (props) => props.row.original.alias || props.row.original.url,
  },

  {
    accessorKey: 'url',
    header: () => t('CONFIGURATION.WEBHOOK.URL'),
    cell: (props) => props.getValue(),
  },
  {
    accessorKey: 'actions',
    header: () => t('CONFIGURATION.COMMON.LABEL.ACTIONS'),
    cell: (props) => {
      return (
        <AlarmActionButtons
          data={props.row.original}
          onClickEdit={onClickEdit}
          onClickDelete={onClickDelete}
        />
      );
    },
    meta: {
      headerClassName: 'w-20',
      cellClassName: 'text-center px-4',
    },
  },
];
