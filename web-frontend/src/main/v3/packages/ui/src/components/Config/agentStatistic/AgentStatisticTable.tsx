import React from 'react';
import {
  APP_PATH,
  BASE_PATH,
  SEARCH_PARAMETER_DATE_FORMAT,
  AgentOverview,
} from '@pinpoint-fe/ui/src/constants';
import { Button, Input, VirtualizedDataTable } from '../../../components';
import { Cell, ColumnDef } from '@tanstack/react-table';
import { LuMoveDown, LuMoveUp } from 'react-icons/lu';
import { cn } from '../../../lib';
import { RxMagnifyingGlass } from 'react-icons/rx';
import { addMinutes } from 'date-fns';
import { formatInTimeZone } from 'date-fns-tz';
import { useRequestService, useTimezone } from '@pinpoint-fe/ui/src/hooks';
import { getInspectorPath } from '@pinpoint-fe/ui/src/utils';

function containsString(obj: AgentOverview.Instance, input: string): boolean {
  const keysToCheck: (keyof AgentOverview.Instance)[] = [
    'applicationName',
    'agentId',
    'agentName',
    'agentVersion',
    'vmVersion',
  ];
  return keysToCheck.some(
    (key) =>
      typeof obj[key] === 'string' && obj[key]?.toLocaleLowerCase()?.includes(input?.toLowerCase()),
  );
}

export function AgentStatisticTable({ data }: { data?: AgentOverview.Response }) {
  const [timezone] = useTimezone();
  const serviceName = useRequestService();
  const [input, setInput] = React.useState('');
  const [filterInput, setFilterInput] = React.useState('');
  const [filteredRowIds, setFilteredRowIds] = React.useState<string[]>([]);
  const [focusRowId, setFocusRowId] = React.useState<string>();

  const columns: ColumnDef<AgentOverview.Instance>[] = [
    {
      accessorKey: 'applicationName',
      header: 'ApplicationName',
      size: 350,
    },
    {
      accessorKey: 'agentId',
      header: 'Agent ID',
    },
    {
      accessorKey: 'agentName',
      header: 'Agent Name',
    },
    {
      accessorKey: 'agentVersion',
      header: 'Agent Version',
    },
    {
      accessorKey: 'vmVersion',
      header: 'JVM Version',
    },
  ];

  // 검색은 filterInput이 바뀔 때만 다시 한다. data는 그 시점의 값을 읽기만 한다.
  const applyFilter = React.useEffectEvent((keyword: string) => {
    if (!keyword) {
      setFilteredRowIds([]);
      return;
    }

    const newFocusRows: string[] = [];
    data?.forEach((instance, i) => {
      if (containsString(instance, keyword)) {
        newFocusRows.push(`${i}`);
      }
    });
    setFilteredRowIds(newFocusRows);
    setFocusRowId(newFocusRows?.[0]);
  });

  React.useEffect(() => {
    applyFilter(filterInput);
  }, [filterInput]);

  function goToNextSearchIndex() {
    setFocusRowId((prev) => {
      const idIndex = filteredRowIds?.findIndex((fw) => fw === prev);
      return filteredRowIds?.[idIndex === filteredRowIds?.length - 1 ? 0 : idIndex + 1];
    });
  }

  function backToPrevSearchIndex() {
    setFocusRowId((prev) => {
      const idIndex = filteredRowIds?.findIndex((fw) => fw === prev);
      return filteredRowIds?.[idIndex <= 0 ? filteredRowIds?.length - 1 : idIndex - 1];
    });
  }

  function handleClickCell(data: Cell<AgentOverview.Instance, string | number>) {
    const original = data?.row?.original as AgentOverview.Instance;

    if (data?.column?.id === 'applicationName') {
      window.open(
        `${BASE_PATH}${APP_PATH.SERVER_MAP}/${original?.applicationName}@${original?.serviceType}`,
      );
    } else {
      const endTime = formatInTimeZone(
        addMinutes(original?.startTimestamp, 5),
        timezone,
        SEARCH_PARAMETER_DATE_FORMAT,
      );
      const inspectorPath = getInspectorPath(
        { applicationName: original?.applicationName, serviceType: original?.serviceType },
        {
          from: formatInTimeZone(original?.startTimestamp, timezone, SEARCH_PARAMETER_DATE_FORMAT),
          to: endTime,
        },
        // 이 목록은 전역으로 고른 service의 agent다. 새 탭이 그 선택값에 흔들리지 않게 경로에 싣는다.
        serviceName,
      );
      window.open(`${BASE_PATH}${inspectorPath}&agentId=${original?.agentId}`);
    }
  }

  return (
    <div className="flex flex-col gap-2 overflow-hidden h-[-webkit-fill-available]">
      <div className="border flex rounded pr-0.5 w-64 self-end">
        <Input
          className="h-full text-xs border-none shadow-none focus-visible:ring-0 placeholder:text-xs"
          placeholder="Search..."
          value={input}
          onChange={(e) => setInput(e.currentTarget.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter') {
              if (e.shiftKey) {
                backToPrevSearchIndex();
              } else {
                setFilterInput((prev) => {
                  if (prev === input) {
                    goToNextSearchIndex();
                  }
                  return input;
                });
              }
            } else if (e.key === 'Escape') {
              setInput('');
              setFilterInput('');
              setFocusRowId(undefined);
            }
          }}
        />
        <div className="flex items-center opacity-50">
          {filteredRowIds?.length ? (
            <>
              <span className="whitespace-nowrap text-xxs">
                {filteredRowIds?.findIndex((id) => id === focusRowId) + 1} of{' '}
                {filteredRowIds?.length}
              </span>
              <Button
                variant="ghost"
                className="h-full p-0.5"
                onClick={() => backToPrevSearchIndex()}
              >
                <LuMoveUp />
              </Button>
              <Button
                variant="ghost"
                className="h-full p-0.5"
                onClick={() => goToNextSearchIndex()}
              >
                <LuMoveDown />
              </Button>
            </>
          ) : (
            ''
          )}
          <Button variant="ghost" className="h-full p-0.5" onClick={() => setFilterInput(input)}>
            <RxMagnifyingGlass />
          </Button>
        </div>
      </div>
      <VirtualizedDataTable<AgentOverview.Instance, string | number>
        enableColumnResizing
        tableClassName={cn('text-xs [&_td]:p-1.5')}
        rowClassName={(row) => {
          if (row?.id === focusRowId) {
            return 'bg-yellow-200';
          }

          if (filteredRowIds?.includes(row?.id)) {
            return 'bg-yellow-100';
          }
          return '';
        }}
        focusRowIndex={focusRowId ? Number(focusRowId) : undefined}
        data={data || []}
        columns={columns || []}
        onClickCell={handleClickCell}
      />
    </div>
  );
}
