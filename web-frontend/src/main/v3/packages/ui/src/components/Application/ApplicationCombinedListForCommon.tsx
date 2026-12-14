import React from 'react';
import { Popover, PopoverClose, PopoverContent, PopoverTrigger, Separator } from '../ui';
import { ApplicationItem, ApplicationList, ApplicationVirtualList } from './ApplicationList';
import { ApplicationType } from '@pinpoint-fe/ui/src/constants';
import { LuStar, LuStarOff } from 'react-icons/lu';
import { cn } from '../../lib/utils';
import { Toaster } from '../ui/toaster';
import { ListItemSkeleton, VirtualSearchList } from '../VirtualList';
import { RxCaretSort } from 'react-icons/rx';
import { ServerIcon } from './ServerIcon';
import { t } from 'i18next';
import { useToast } from '@pinpoint-fe/ui/src/lib';
import { useIsDefaultService } from '@pinpoint-fe/ui/src/hooks';

export interface ApplicationCombinedListForCommonProps {
  favoriteList?: ApplicationType[];
  isFavoriteListLoading?: boolean;
  onClickFavorite?: (newFavoriteList: ApplicationType[]) => void;
  triggerClassName?: string;
  contentClassName?: string;
  open?: boolean;
  disabled?: boolean;
  selectedApplication?: ApplicationType | null;
  selectPlaceHolder?: string;
  addFavoriteMessage?: string;
  removeFavoriteMessage?: string;
  onClickApplication?: (application: ApplicationType) => void;
}

export const ApplicationCombinedListForCommon = ({
  favoriteList,
  isFavoriteListLoading,
  onClickFavorite,
  triggerClassName,
  contentClassName,
  open,
  disabled,
  selectedApplication,
  onClickApplication,
}: ApplicationCombinedListForCommonProps) => {
  // 즐겨찾기는 사용자 단위로만 저장된다 — 저장에도 조회에도 service 개념이 없다
  // (`UserConfigController`는 serviceName을 받기만 하고 쓰지 않는다). 그래서 비DEFAULT service에서는
  // 그 service에 없는 application이 목록에 섞여 나온다. 목록도, 등록/해제하는 별 버튼도 노출하지 않는다.
  const showFavoriteList = useIsDefaultService();
  const favoriteApplications = showFavoriteList ? favoriteList : undefined;

  const [isOpen, setIsOpen] = React.useState(!!open);
  const popoverContentRef = React.useRef<HTMLDivElement>(null);
  // 자동 열림 직후, 다른 Radix 레이어의 dismiss가 팝오버를 곧바로 닫지 못하게 막는 창(window).
  const suppressDismissRef = React.useRef(false);

  // `open`은 최초 마운트 시 초기값으로만 쓰이므로, 이후 prop 변화를 isOpen에 반영한다.
  // (예: 서비스 변경으로 application이 비워져 open이 true가 될 때 자동으로 열려야 한다.)
  // 이때 서비스 선택 DropdownMenu가 닫히며 포커스를 트리거로 되돌리는데(onCloseAutoFocus),
  // 그 focus-outside가 방금 연 팝오버를 곧바로 닫아버린다. 팝오버는 즉시 열되, 짧은 시간 동안
  // outside-dismiss(아래 onInteractOutside)를 무시해 "열리자마자 닫히는" 현상을 막는다.
  React.useEffect(() => {
    if (!open) {
      // 억제 창이 열려 있는 동안 닫히면 ref가 true로 고착될 수 있으므로 반드시 되돌린다.
      suppressDismissRef.current = false;
      setIsOpen(false);
      return;
    }
    suppressDismissRef.current = true;
    setIsOpen(true);
    const timer = setTimeout(() => {
      suppressDismissRef.current = false;
    }, 300);
    // 타이머가 끝나기 전에 open이 바뀌어 정리될 때도 ref를 false로 되돌려 고착을 막는다.
    return () => {
      clearTimeout(timer);
      suppressDismissRef.current = false;
    };
  }, [open]);

  const [filterKeyword, setFilterKeyword] = React.useState('');
  const prevFilterKeywordRef = React.useRef(filterKeyword);

  const [filteredLists, setFilteredLists] = React.useState({
    favoriteList: [],
    applicationList: [],
  });

  // 마우스 움직임 여부를 확인하기 위한 상태
  const [isMouseMove, setIsMouseMove] = React.useState(false);
  // 마우스 이동으로 focus한 아이템의 정보를 저장하기 위한 상태
  const [mouseEnterInfo, setMouseEnterInfo] = React.useState<{
    id: 'favoriteList' | 'applicationList';
    index: number;
  }>({
    id: 'favoriteList',
    index: 0,
  });

  // 키보드 방향키로 이동하여 focus한 아이템의 정보를 저장하기 위한 상태
  const [focusInfo, setFocusInfo] = React.useState<{
    id: 'favoriteList' | 'applicationList'; // 각 favoriteList, applicationList virtualList를 구분하기 위한 값
    index: number;
  }>({
    id: 'favoriteList',
    index: 0,
  });

  const { toast, dismiss } = useToast();
  // 안내 toast의 자동 닫힘 타이머는 팝오버 안의 Toaster가 돌린다. 시간이 다 되기 전에 팝오버를 닫으면
  // 타이머가 함께 사라져 전역 저장소에 열린 채로 남고, 다시 열 때 그대로 보인다. 그래서 닫힐 때 직접 닫는다.
  const favoriteToastIdsRef = React.useRef<string[]>([]);
  const isFavoriteApplication = (application: ApplicationType) => {
    return favoriteList?.some((favoriteApp: ApplicationType) => {
      return (
        favoriteApp.applicationName === application.applicationName &&
        favoriteApp?.serviceType === application?.serviceType
      );
    });
  };

  const handleClickItem = (application: ApplicationType) => {
    onClickApplication?.(application);
  };

  const handleClickFavorite = async (
    e: React.MouseEvent,
    application: ApplicationType,
    option?: { disableToast: boolean },
  ) => {
    e.stopPropagation();

    const isExist = isFavoriteApplication(application);
    const newFavoriteList = isExist
      ? favoriteList?.filter(
          (app: ApplicationType) =>
            !(
              app.applicationName === application.applicationName &&
              app?.serviceType === application?.serviceType
            ),
        )
      : [...(favoriteList || []), application].sort((a, b) => {
          if (a.applicationName && b.applicationName) {
            return a.applicationName.localeCompare(b.applicationName);
          }
          return 1;
        });

    try {
      await onClickFavorite?.(newFavoriteList || []);

      if (!option?.disableToast) {
        const { id } = toast({
          description: (
            <div className="flex items-center gap-1 text-xs">
              {isExist ? <LuStarOff /> : <LuStar className="fill-emerald-400 stroke-emerald-400" />}
              {isExist ? 'Removed from favorites.' : 'Added to favorites.'}
            </div>
          ),
          variant: 'small',
        });
        favoriteToastIdsRef.current.push(id);
      }
    } catch (error) {
      if (!option?.disableToast) {
        const { id } = toast({
          title: (error as Error).message || 'Failed to update favorites',
          description: 'Please try again',
          variant: 'destructive',
        });
        favoriteToastIdsRef.current.push(id);
      }
    } finally {
      popoverContentRef.current?.focus();
    }
  };

  // dismiss는 렌더마다 새로 만들어지므로 effect event로 읽는다. 닫힘(isOpen)만 effect를 깨운다.
  const dismissFavoriteToasts = React.useEffectEvent(() => {
    favoriteToastIdsRef.current.forEach((id) => dismiss(id));
    favoriteToastIdsRef.current = [];
  });
  React.useEffect(() => {
    if (isOpen) return;
    dismissFavoriteToasts();
  }, [isOpen]);

  // isOpen이 변경되면 focusInfo를 초기화
  React.useEffect(() => {
    setIsMouseMove(false);

    if (favoriteApplications && favoriteApplications.length > 0) {
      setFocusInfo({ id: 'favoriteList', index: 0 });
    } else {
      setFocusInfo({ id: 'applicationList', index: 0 });
    }
  }, [isOpen, favoriteApplications]);

  // 즐겨찾기를 감추는 동안에는 그 목록을 가리키던 포커스도 함께 지운다. 목록을 렌더하지 않으면
  // getFilteredList도 더는 호출되지 않아 이전 service에서 걸러 둔 값이 그대로 남는데, 그대로 두면
  // Enter가 화면에 없는 항목을 선택한다.
  React.useEffect(() => {
    if (showFavoriteList) {
      return;
    }
    setFilteredLists((prev) => (prev.favoriteList.length ? { ...prev, favoriteList: [] } : prev));
    setMouseEnterInfo({ id: 'applicationList', index: 0 });
    setFocusInfo({ id: 'applicationList', index: 0 });
  }, [showFavoriteList]);

  // filterKeyword와 filteredLists는 effect event로 읽는다. 트리거는 favoriteList 변경 하나로 유지한다.
  const resetFocusOnFilterKeywordChange = React.useEffectEvent(() => {
    // filterKeyword가 변경되었을 경우 focusInfo를 초기화
    if (prevFilterKeywordRef.current !== filterKeyword) {
      setIsMouseMove(false);
      if (filteredLists['favoriteList']?.length) {
        setFocusInfo({ id: 'favoriteList', index: 0 });
      } else if (filteredLists['applicationList']?.length) {
        setFocusInfo({ id: 'applicationList', index: 0 });
      }
      prevFilterKeywordRef.current = filterKeyword;
      return;
    }
  });
  React.useEffect(() => {
    resetFocusOnFilterKeywordChange();
    // filterKeyword가 변경되고 -> filteredLists가 변경되기 때문에 dependency array에 filteredLists?.favoriteList를 넣어줘야 함
  }, [filteredLists?.favoriteList]);

  const handleKeyDown = (e: React.KeyboardEvent) => {
    const favoriteListLength = filteredLists['favoriteList']?.length || 0;
    const applicationListLength = filteredLists['applicationList']?.length || 0;

    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setFocusInfo((prev) => {
        const nowInfo = isMouseMove ? mouseEnterInfo : prev;

        // favoriteList 끝에 도달했을 경우
        if (nowInfo?.id === 'favoriteList' && nowInfo?.index >= favoriteListLength - 1) {
          if (applicationListLength > 0) {
            return { id: 'applicationList', index: 0 };
          } else {
            return { id: 'favoriteList', index: 0 };
          }
        }

        // applicationList 끝에 도달했을 경우
        if (nowInfo?.id === 'applicationList' && nowInfo?.index >= applicationListLength - 1) {
          if (favoriteListLength > 0) {
            return { id: 'favoriteList', index: 0 };
          } else {
            return { id: 'applicationList', index: 0 };
          }
        }

        return { id: nowInfo?.id, index: nowInfo?.index + 1 }; // 현재 list 내에서 다음 아이템으로 이동
      });
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setFocusInfo((prev) => {
        const nowInfo = isMouseMove ? mouseEnterInfo : prev;

        // applicationList의 처음에 도달했을 경우
        if (nowInfo?.id === 'applicationList' && nowInfo?.index <= 0) {
          if (favoriteListLength > 0) {
            return { id: 'favoriteList', index: favoriteListLength - 1 };
          } else {
            return { id: 'applicationList', index: applicationListLength - 1 };
          }
        }

        // favoriteList의 처음에 도달했을 경우
        if (nowInfo?.id === 'favoriteList' && nowInfo?.index <= 0) {
          if (applicationListLength > 0) {
            return { id: 'applicationList', index: applicationListLength - 1 };
          } else {
            return { id: 'favoriteList', index: favoriteListLength - 1 };
          }
        }

        return { id: nowInfo?.id, index: nowInfo?.index - 1 }; // 현재 list 내에서 이전 아이템으로 이동
      });
    } else if (e.key === 'Enter') {
      e.preventDefault();
      const nowInfo = isMouseMove ? mouseEnterInfo : focusInfo;

      const clickedItem = nowInfo
        ? filteredLists[nowInfo?.id as 'favoriteList' | 'applicationList']?.[nowInfo?.index]
        : null;

      if (clickedItem) {
        handleClickItem(clickedItem as ApplicationType);
        setIsOpen(false);
      }
    }

    // 실제로 포커스를 이동/선택하는 네비게이션 키에서만 마우스 이동 상태를 해제한다.
    // 검색어 입력이나 Shift 등 그 외 키에서도 해제하면, 사용자가 마우스로 스크롤해 둔
    // 리스트가 focusIndex(=포커스 위치, 보통 맨 위)로 강제 스크롤되어 튕겨 올라간다.
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'Enter') {
      setIsMouseMove(false);
    }
  };

  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  function getFilteredList(filteredList: any, id: 'favoriteList' | 'applicationList') {
    setFilteredLists((prev) => {
      const newLists = { ...prev };
      newLists[id] = filteredList;
      return newLists;
    });
  }

  return (
    <Popover open={isOpen} onOpenChange={setIsOpen}>
      <PopoverTrigger
        className={cn('w-80 min-w-80 border-b-1 text-sm disabled:opacity-50', triggerClassName)}
        disabled={disabled}
      >
        <div className="flex items-center w-full p-1 pt-2">
          {selectedApplication ? (
            <div className="flex items-center flex-1 gap-2 overflow-hidden group/applist-input">
              <ServerIcon className="w-6" application={selectedApplication} />
              <div className="truncate">{selectedApplication.applicationName}</div>
              {showFavoriteList && (
                <div
                  className="flex-none hidden w-5 h-5 ml-auto cursor-pointer group-hover/applist-input:block"
                  onClick={(e) =>
                    handleClickFavorite(e, selectedApplication, { disableToast: true })
                  }
                >
                  <LuStar
                    className={cn('opacity-50 pb-0.5', {
                      'fill-emerald-400 stroke-emerald-400 opacity-70':
                        isFavoriteApplication(selectedApplication),
                    })}
                  />
                </div>
              )}
            </div>
          ) : (
            t('APP_SELECT.SELECT_YOUR_APP')
          )}
          <RxCaretSort className="w-4 h-4 ml-auto opacity-50" />
        </div>
      </PopoverTrigger>
      <PopoverContent
        className={cn('w-80 p-0 text-sm', contentClassName)}
        onKeyDown={handleKeyDown}
        onMouseMove={() => {
          setIsMouseMove(true);
        }}
        onInteractOutside={(e) => {
          // 자동 열림 직후, 서비스 DropdownMenu가 닫히며 발생하는 focus/pointer outside가
          // 팝오버를 곧바로 닫지 않도록 무시한다. 창이 지난 뒤엔 정상적으로 바깥 클릭 시 닫힌다.
          if (suppressDismissRef.current) e.preventDefault();
        }}
        ref={popoverContentRef}
      >
        <VirtualSearchList
          inputClassName="focus-visible:ring-0 border-none shadow-none"
          placeHolder={t('APP_SELECT.INPUT_APP_NAME_PLACE_HOLDER')}
          onChangeFilterKeyword={setFilterKeyword}
        >
          {(props) => {
            return (
              <div>
                {showFavoriteList && (
                  <>
                    <Separator />
                    <div className="p-2 text-xs font-semibold">Favorite List</div>
                    <div className="h-48">
                      {isFavoriteListLoading ? (
                        <ListItemSkeleton skeletonOption={{ viewBoxHeight: 192 }} />
                      ) : (
                        <ApplicationVirtualList
                          focusIndex={
                            isMouseMove
                              ? undefined
                              : focusInfo?.id === 'favoriteList'
                                ? focusInfo?.index
                                : -1
                          }
                          getFilteredList={(filteredList) => {
                            getFilteredList(filteredList, 'favoriteList');
                          }}
                          itemAs={PopoverClose}
                          list={favoriteApplications}
                          filterKeyword={props?.filterKeyword}
                          onClickItem={handleClickItem}
                          onMouseEnter={(idx, _item) => {
                            setMouseEnterInfo({ id: 'favoriteList', index: idx });
                          }}
                          itemChild={(application) => {
                            return (
                              <>
                                <ApplicationItem {...application} />
                                <div
                                  className="flex-none w-6 h-6 ml-auto cursor-pointer"
                                  onClick={(e) => handleClickFavorite(e, application)}
                                >
                                  <LuStar className=" fill-emerald-400 stroke-emerald-400" />
                                </div>
                              </>
                            );
                          }}
                        />
                      )}
                    </div>
                  </>
                )}
                <Separator />
                <div className="p-2 text-xs font-semibold">Application List</div>
                <ApplicationList
                  {...props}
                  focusIndex={
                    isMouseMove
                      ? undefined
                      : focusInfo?.id === 'applicationList'
                        ? focusInfo?.index
                        : -1
                  }
                  getFilteredList={(filteredList) =>
                    getFilteredList(filteredList, 'applicationList')
                  }
                  onClickItem={handleClickItem}
                  onMouseEnter={(idx, _item) => {
                    setMouseEnterInfo({ id: 'applicationList', index: idx });
                  }}
                  itemAs={PopoverClose}
                  itemChild={(application) => {
                    const isFavorite = isFavoriteApplication(application);
                    return (
                      <>
                        <ApplicationItem {...application} />
                        {showFavoriteList && (
                          <div
                            className={cn('ml-auto h-6 w-6 cursor-pointer flex-none', {
                              'hover:[&>svg]:fill-emerald-400 hover:[&>svg]:stroke-emerald-400':
                                !isFavorite,
                            })}
                            onClick={(e) => handleClickFavorite(e, application)}
                          >
                            <LuStar
                              className={cn({
                                'fill-emerald-400 stroke-emerald-400': isFavorite,
                              })}
                            />
                          </div>
                        )}
                      </>
                    );
                  }}
                />
              </div>
            );
          }}
        </VirtualSearchList>
        <Toaster duration={1000} />
      </PopoverContent>
    </Popover>
  );
};
