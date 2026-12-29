import React from 'react';
import { Popover, PopoverContent, PopoverTrigger } from '../../components/ui/popover';
import { PiQuestionFill, PiInfo } from 'react-icons/pi';
import {
  FaCircle,
  FaPlus,
  FaDownload,
  FaExpandArrowsAlt,
  FaArrowAltCircleDown,
  FaExclamationCircle,
  FaTimesCircle,
  FaAngry,
  FaFrown,
  FaMeh,
  FaSmile,
  FaSmileBeam,
  FaCalendarAlt,
  FaClock,
  FaRegHandPointer,
} from 'react-icons/fa';
import { BsGearFill } from 'react-icons/bs';
import { TbFilterSearch } from 'react-icons/tb';
import { VscDebugStepInto, VscDebugStepOut } from 'react-icons/vsc';
import * as PopoverPrimitive from '@radix-ui/react-popover';
import { Trans, useTranslation } from 'react-i18next';
import { Separator } from '../../components/ui/separator';
import { BiSolidServer } from 'react-icons/bi';
import { PiHardDriveFill } from 'react-icons/pi';
import HeatmapVisualMapIcon from './HeatmapVisualMapIcon';
import { cn } from '../../lib/utils';

export type HelpContent = {
  TITLE?: string;
  DESC?: string;
  CATEGORY?: {
    TITLE?: string;
    DESC?: string;
    ITEMS?: {
      NAME?: string;
      DESC?: string;
    }[];
  }[];
};

const components = {
  FaCircle: <FaCircle key="FaCircle" />,
  FaPlus: <FaPlus key="FaPlus" />,
  FaDownload: <FaDownload key="FaDownload" />,
  FaExpandArrowsAlt: <FaExpandArrowsAlt key="FaExpandArrowsAlt" />,
  BsGearFill: <BsGearFill key="BsGearFill" />,
  BiSolidServer: <BiSolidServer key="BiSolidServer" />,
  PiHardDriveFill: <PiHardDriveFill key="PiHardDriveFill" />,
  FaArrowAltCircleDown: <FaArrowAltCircleDown key="FaArrowAltCircleDown" />,
  FaTimesCircle: <FaTimesCircle key="FaTimesCircle" />,
  FaExclamationCircle: <FaExclamationCircle key="FaExclamationCircle" />,
  FaSmileBeam: <FaSmileBeam key="FaSmileBeam" />,
  FaSmile: <FaSmile key="FaSmile" />,
  FaMeh: <FaMeh key="FaMeh" />,
  FaFrown: <FaFrown key="FaFrown" />,
  FaAngry: <FaAngry key="FaAngry" />,
  FaClock: <FaClock key="FaClock" />,
  FaCalendarAlt: <FaCalendarAlt key="FaCalendarAlt" />,
  // '<'는 Trans가 태그 시작으로 읽으므로 엘리먼트로 감싸 문자 그대로 내보낸다.
  // react-i18next v17부터 components 맵의 모든 항목에 cloneElement가 걸려서,
  // 문자열을 그대로 넣어 두면 type이 undefined인 엘리먼트가 만들어진다.
  Lt: <React.Fragment key="Lt">{'<'}</React.Fragment>,
  FaRegHandPointer: <FaRegHandPointer key="FaRegHandPointer" />,
  HeatmapVisualMapIcon: <HeatmapVisualMapIcon key="HeatmapVisualMapIcon" />,
  TbFilterSearch: <TbFilterSearch key="TbFilterSearch" />,
  VscDebugStepInto: <VscDebugStepInto key="VscDebugStepInto" />,
  VscDebugStepOut: <VscDebugStepOut key="VscDebugStepOut" />,
};

export const HelpPopover = ({
  helpKey,
  prevContent,
}: {
  helpKey: string;
  prevContent?: React.ReactNode;
}) => {
  const { t } = useTranslation();

  let helpContent: HelpContent;
  try {
    helpContent = (helpKey ? t(helpKey, { returnObjects: true }) || {} : {}) as HelpContent;
  } catch (err) {
    return;
  }

  function renderContent() {
    return (
      <>
        <div className="max-w-[500px]">
          <div className="text-[13px]">
            {helpContent?.DESC && <Trans i18nKey={`${helpKey}.DESC`} />}
          </div>
          {helpContent?.CATEGORY?.map((category, i) => {
            return (
              <div key={i}>
                <Separator className="my-3" />
                <div className="flex items-baseline mt-1 text-[13px] gap-2.5">
                  <h4
                    className={cn('mb-2 text-sm font-semibold text-center min-w-20', {
                      'w-1/5': helpContent?.CATEGORY?.[i]?.DESC,
                    })}
                  >
                    <Trans i18nKey={`${helpKey}.CATEGORY.${i}.TITLE`} />
                  </h4>
                  {helpContent?.CATEGORY?.[i]?.DESC && (
                    <div className="w-4/5 text-xs">
                      <Trans i18nKey={`${helpKey}.CATEGORY.${i}.DESC`} />
                    </div>
                  )}
                </div>
                <div className="flex flex-col gap-3">
                  {category?.ITEMS?.map((item, j) => {
                    return (
                      <div key={j} className="flex mt-1 text-[13px] gap-2.5 items-center">
                        <div className="w-1/5 text-center min-w-20">
                          {item?.NAME ? (
                            <Trans
                              i18nKey={`${helpKey}.CATEGORY.${i}.ITEMS.${j}.NAME`}
                              className="text-xs text-primary"
                              components={components}
                              size={12}
                            />
                          ) : (
                            <PiInfo />
                          )}
                        </div>
                        <div className="w-4/5 text-xs">
                          <Trans
                            i18nKey={`${helpKey}.CATEGORY.${i}.ITEMS.${j}.DESC`}
                            components={components}
                          />
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            );
          })}
        </div>
      </>
    );
  }

  return (
    <Popover modal={true}>
      <PopoverTrigger className="flex items-center">
        <PiQuestionFill className="fill-gray-400" fontSize={'large'} />
      </PopoverTrigger>
      <PopoverPrimitive.Portal>
        <PopoverContent className="w-auto overflow-auto max-h-[80vh]">
          {helpContent?.TITLE && (
            <h2 className="mb-1 text-base font-semibold text-primary">
              <Trans i18nKey={`${helpKey}.TITLE`} />
            </h2>
          )}
          {prevContent}
          {renderContent()}
        </PopoverContent>
      </PopoverPrimitive.Portal>
    </Popover>
  );
};
