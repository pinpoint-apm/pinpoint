import React from 'react';
import { TbFilterSearch } from 'react-icons/tb';
import { useTranslation } from 'react-i18next';
import { ServerMapSearchItem, serverMapSearchFilter } from '@pinpoint-fe/ui/src/utils';
import { Popover, PopoverContent, PopoverTrigger } from '../ui/popover';
import { Button } from '../ui/button';
import {
  Command,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
} from '../ui/command';
import { Checkbox } from '../ui/checkbox';
import { cn } from '../../lib';
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from '..';

export interface ServerMapSearchListNodeFilter {
  /** 체크되어 있으면(보이는 노드) true. */
  isChecked: (item: ServerMapSearchItem) => boolean;
  /** 체크박스를 직접 누를 수 없으면 true(USER 노드). 체크 상태는 그대로 보여 준다. */
  isDisabled: (item: ServerMapSearchItem) => boolean;
  onCheckedChange: (item: ServerMapSearchItem, checked: boolean) => void;
  /** 맨 위 All 체크박스. 모든 노드가 보일 때만 체크된다. 아니면 검색 버튼에 빨간 점을 찍는다. */
  isAllChecked: boolean;
  /**
   * All을 켜면 모든 노드를 보이게 하고, 끄면 모두 숨긴다. map 전체가 대상이다.
   * 검색 중에는 All을 그리지 않는다 — 걸러진 목록 위에 두면 그 항목만 바꾸는 것처럼 읽힌다.
   */
  onAllCheckedChange: (checked: boolean) => void;
  /** 이 항목과 바로 이어진 노드만 보이게 한다. */
  onShowOnly: (item: ServerMapSearchItem) => void;
  /** 검색에 걸린 항목만 보이게 한다. */
  onShowOnlyResults: (items: ServerMapSearchItem[]) => void;
}

export interface ServerMapSearchListProps {
  list?: ServerMapSearchItem[];
  onClickItem?: (item: ServerMapSearchItem) => void;
  inputPlaceHolder?: string;
  /**
   * 주면 항목마다 체크박스를 그려 노드를 숨기거나 보이게 한다(map 노드 필터).
   * 체크가 풀린(숨긴) 항목은 눌러도 그 노드로 이동하지 않는다 — 가 봐야 보이는 것이 없다.
   */
  nodeFilter?: ServerMapSearchListNodeFilter;
}

/** 항목에 보일 글자. */
const getItemText = ({ node, isServiceGroup, callee }: ServerMapSearchItem) => {
  // service group은 application 묶음이라 serviceType이 없다. flatten이
  // 자식 첫 노드의 타입을 합성해 두지만 그것을 이름 뒤에 붙이면 B가
  // TOMCAT application인 것처럼 읽힌다. 이름만 보여준다.
  if (isServiceGroup) {
    return node.applicationName;
  }
  // USER 노드는 이름이 모두 `USER`라 호출하는 application으로 구별한다.
  // 앞부분은 다른 노드와 같은 `이름 (타입)` 형식을 그대로 두고 뒤에 덧붙인다.
  const nodeText = `${node.applicationName} (${node.serviceType})`;
  return callee ? `${nodeText} → ${callee.applicationName} (${callee.serviceType})` : nodeText;
};

/**
 * 검색 대상 글자. 소속 service로 검색해도 소속 application이 걸리고, application 이름으로 검색하면
 * 그 앞의 USER도 함께 걸린다.
 */
const getItemKeywords = (item: ServerMapSearchItem) =>
  [getItemText(item), item.serviceName].filter((k): k is string => !!k);

export const ServerMapSearchList = ({
  list = [],
  onClickItem,
  inputPlaceHolder = 'Input Node Name',
  nodeFilter,
}: ServerMapSearchListProps) => {
  const { t } = useTranslation();
  const [open, setOpen] = React.useState(false);
  // 검색어. 검색 중에는 All을 숨기려고 직접 들고 있다. 목록 필터(`serverMapSearchFilter`)와 같이
  // 공백만 있으면 검색하지 않는 것으로 본다.
  const [search, setSearch] = React.useState('');
  const isSearching = search.trim() !== '';
  // 검색에 걸린 항목. 목록(cmdk)과 같은 필터를 쓰므로 화면에 보이는 행과 같다.
  const searchResults = isSearching
    ? list.filter((item) => serverMapSearchFilter(item.node.key, search, getItemKeywords(item)))
    : [];
  const allCheckboxId = React.useId();
  const inputRef = React.useRef<HTMLInputElement>(null);
  // 숨긴 노드가 있으면(All이 꺼져 있으면) 검색 버튼에 빨간 점을 찍어 지도가 걸러져 있음을 알린다.
  const isFiltered = !!nodeFilter && !nodeFilter.isAllChecked;

  // 닫을 때 검색어를 비운다. 전에는 닫히면 입력창과 함께 검색어도 사라졌다 — 그대로 맞춘다.
  const handleOpenChange = (nextOpen: boolean) => {
    setOpen(nextOpen);
    if (!nextOpen) {
      setSearch('');
    }
  };

  const handleClickItem: ServerMapSearchListProps['onClickItem'] = (item) => {
    onClickItem?.(item);
    handleOpenChange(false);
  };

  // cmdk는 안쪽 버튼에서 누른 Enter도 강조된 행을 고른 것으로 처리한다. 버튼이 눌리도록 막는다.
  const stopEnter = (e: React.KeyboardEvent) => {
    if (e.key === 'Enter') {
      e.stopPropagation();
    }
  };

  // "Only" 버튼은 강조된 행에만 보인다. 버튼에서 화살표 키로 강조를 옮기면 버튼이 사라져 포커스를
  // 잃으므로 검색창으로 돌려보낸다. 강조를 옮기는 것은 cmdk가 이어서 한다.
  const handleOnlyKeyDown = (e: React.KeyboardEvent) => {
    stopEnter(e);
    if (['ArrowUp', 'ArrowDown', 'Home', 'End'].includes(e.key)) {
      inputRef.current?.focus();
    }
  };

  return (
    <TooltipProvider>
      <Tooltip>
        <TooltipTrigger asChild>
          <div>
            <Popover open={open} onOpenChange={handleOpenChange}>
              <PopoverTrigger asChild>
                <Button variant="outline" className="relative flex w-12 h-12 p-2 text-lg">
                  <TbFilterSearch className="w-6 h-6" />
                  {isFiltered && (
                    // 버튼 구석이 아니라 아이콘(24px, 가운데)의 오른쪽 위에 얹는다. 아이콘 선과 겹치는
                    // 곳은 배경색 테두리(ring)로 떼어 점이 또렷하게 보이게 한다.
                    <span
                      role="status"
                      aria-label="Filtered"
                      className="absolute w-2 h-2 rounded-full top-2.5 right-2.5 bg-destructive ring-2 ring-background"
                    />
                  )}
                </Button>
              </PopoverTrigger>
              <PopoverContent side={'left'} align="start" className="p-0 w-90">
                <Command filter={serverMapSearchFilter}>
                  <CommandInput
                    ref={inputRef}
                    placeholder={inputPlaceHolder}
                    value={search}
                    onValueChange={setSearch}
                  />
                  {nodeFilter && !isSearching && (
                    // 목록(CommandList) 밖에 두어 목록을 스크롤해도 맨 위에 남는다.
                    // 높이와 체크박스 위치를 목록의 행과 맞춘다: 바깥은 CommandGroup(p-1), 안쪽은
                    // CommandItem(px-2 py-1.5)과 같은 여백이다.
                    <div className="p-1 border-b">
                      <div className="flex items-center gap-2 px-2 py-1.5 text-sm">
                        <Checkbox
                          id={allCheckboxId}
                          checked={nodeFilter.isAllChecked}
                          onCheckedChange={(checked) =>
                            nodeFilter.onAllCheckedChange(checked === true)
                          }
                        />
                        <label htmlFor={allCheckboxId} className="flex-1 cursor-pointer">
                          All
                        </label>
                        {/* All이 하는 일. 행의 service 이름과 같은 모양이다. */}
                        <div
                          className="max-w-[60%] pl-2 text-xs truncate shrink-0 text-muted-foreground"
                          title={t('SERVER_MAP.NODE_FILTER_ALL')}
                        >
                          {t('SERVER_MAP.NODE_FILTER_ALL')}
                        </div>
                      </div>
                    </div>
                  )}
                  {nodeFilter && searchResults.length > 0 && (
                    <div className="p-1 border-b">
                      <Button
                        variant="ghost"
                        size="sm"
                        className="justify-start w-full px-2"
                        onKeyDown={stopEnter}
                        onClick={() => {
                          nodeFilter.onShowOnlyResults(searchResults);
                          handleOpenChange(false);
                        }}
                      >
                        {t('SERVER_MAP.NODE_FILTER_ONLY_RESULTS', { total: searchResults.length })}
                      </Button>
                    </div>
                  )}
                  <CommandList>
                    <CommandEmpty>{t('COMMON.EMPTY_ON_SEARCH')}</CommandEmpty>
                    <CommandGroup>
                      {list.map((item, i) => {
                        const { node, serviceName } = item;
                        const text = getItemText(item);
                        // cmdk는 value로 항목을 식별하므로 노드마다 하나뿐인 key를 쓴다. 보이는
                        // 글자를 value로 두면 USER처럼 같은 글자의 항목이 여럿일 때 화살표 키
                        // 강조와 Enter 선택이 엉킨다. 검색은 keywords로 한다.
                        const isChecked = nodeFilter ? nodeFilter.isChecked(item) : true;

                        return (
                          <CommandItem
                            key={`${node.key}-${i}`}
                            value={node.key}
                            keywords={getItemKeywords(item)}
                            // disabled를 쓰지 않는다 — 행 전체에 pointer-events가 꺼져 체크박스까지
                            // 누를 수 없게 된다. 숨긴 항목은 고르는 것만 막는다.
                            onSelect={() => {
                              if (isChecked) {
                                handleClickItem(item);
                              }
                            }}
                            className={cn(
                              nodeFilter && 'group gap-2',
                              !isChecked && 'cursor-default',
                            )}
                          >
                            {nodeFilter && (
                              <Checkbox
                                checked={isChecked}
                                disabled={nodeFilter.isDisabled(item)}
                                aria-label={text}
                                // 체크박스를 누른 것이 행을 고른 것(노드로 이동)으로 번지지 않게 한다.
                                onClick={(e) => e.stopPropagation()}
                                onCheckedChange={(checked) =>
                                  nodeFilter.onCheckedChange(item, checked === true)
                                }
                              />
                            )}
                            <div
                              className={cn(
                                'flex-1 min-w-0 truncate',
                                !isChecked && 'text-muted-foreground',
                              )}
                              title={text}
                            >
                              {text}
                            </div>
                            {serviceName && (
                              // 긴 service 이름이 application 이름을 밀어내지 않도록 폭을 제한한다.
                              // shrink-0 없이 두면 이름이 긴 쪽이 행을 다 차지한다(왼쪽은 basis 0).
                              <div
                                className="max-w-[45%] pl-2 text-xs truncate shrink-0 text-muted-foreground"
                                title={serviceName}
                              >
                                {serviceName}
                              </div>
                            )}
                            {nodeFilter && (
                              // 강조된 행(마우스를 올렸거나 화살표 키로 고른 행)에만 보인다. 포커스가 있는
                              // 동안은 마우스로 다른 행을 강조해도 남겨 둔다(사라지면 포커스를 잃는다).
                              <Button
                                variant="outline"
                                size="xs"
                                className="hidden h-5 shrink-0 bg-background group-data-[selected=true]:inline-flex focus:inline-flex"
                                title={t('SERVER_MAP.NODE_FILTER_ONLY_DESC')}
                                onKeyDown={handleOnlyKeyDown}
                                onClick={(e) => {
                                  e.stopPropagation();
                                  nodeFilter.onShowOnly(item);
                                  handleOpenChange(false);
                                }}
                              >
                                {t('SERVER_MAP.NODE_FILTER_ONLY')}
                              </Button>
                            )}
                          </CommandItem>
                        );
                      })}
                    </CommandGroup>
                  </CommandList>
                </Command>
              </PopoverContent>
            </Popover>
          </div>
        </TooltipTrigger>
        <TooltipContent side="left">
          <p>Search Node</p>
        </TooltipContent>
      </Tooltip>
    </TooltipProvider>
  );
};
