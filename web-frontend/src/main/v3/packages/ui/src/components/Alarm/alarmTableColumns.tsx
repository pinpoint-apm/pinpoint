import type { TFunction } from 'i18next';
import { AlarmRule } from '@pinpoint-fe/ui/src/constants';
import { ColumnDef } from '@tanstack/react-table';
import { MdOutlineEmail, MdOutlineSms, MdOutlineWebhook } from 'react-icons/md';
import { AlarmActionButtons } from './AlarmActionButtons';

export const AlarmTypes = ({ data }: { data: AlarmRule.AlarmRuleData }) => {
  const { emailSend, smsSend, webhookSend } = data;
  const isNone = !(emailSend || smsSend || webhookSend);

  return (
    <div className="flex items-center gap-3">
      {isNone ? (
        '-'
      ) : (
        <>
          {emailSend && <MdOutlineEmail className="w-4 h-4" />}
          {smsSend && <MdOutlineSms className="w-4 h-4" />}
          {webhookSend && <MdOutlineWebhook className="w-4 h-4" />}
        </>
      )}
    </div>
  );
};

export interface AlarmTableColumns {
  onClickEdit?: (data?: AlarmRule.AlarmRuleData) => void;
  onClickDelete?: (data?: AlarmRule.AlarmRuleData) => void;
}

export const alarmTableColumns: (
  props: AlarmTableColumns,
  t: TFunction,
) => ColumnDef<AlarmRule.AlarmRuleData>[] = ({ onClickEdit, onClickDelete }, t) => [
  {
    accessorKey: 'checkerName',
    header: () => t('CONFIGURATION.ALARM.RULE_NAME'),
    cell: (props) => props.getValue(),
  },

  {
    accessorKey: 'userGroupId',
    header: () => t('CONFIGURATION.ALARM.USER_GROUP'),
    cell: (props) => props.getValue(),
    meta: {
      headerClassName: 'w-40',
      cellClassName: '',
    },
  },
  {
    accessorKey: 'threshold',
    header: () => t('CONFIGURATION.COMMON.THRESHOLD'),
    cell: (props) => props.getValue(),
    meta: {
      headerClassName: 'w-36 px-4',
      cellClassName: 'text-right px-4',
    },
  },
  {
    accessorKey: 'type',
    header: () => t('CONFIGURATION.COMMON.TYPE'),
    cell: (props) => {
      return <AlarmTypes data={props.row.original} />;
    },
    meta: {
      headerClassName: 'w-36 px-4',
      cellClassName: 'px-4',
    },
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
