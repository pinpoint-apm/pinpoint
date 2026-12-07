import React from 'react';
import { useTranslation } from 'react-i18next';
import { useQuery } from '@tanstack/react-query';
import { CaretSortIcon, CheckIcon } from '@radix-ui/react-icons';
import { Input, InputProps } from '@pinpoint-fe/ui/src/components/ui';
import { Popover, PopoverContent, PopoverTrigger } from '@pinpoint-fe/ui/src/components/ui/popover';
import {
  Command,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
} from '@pinpoint-fe/ui/src/components/ui/command';
import { cn } from '@pinpoint-fe/ui/src/lib/utils';
import { getFilterValueSource } from './filterValueSources';

const DAY_MS = 24 * 60 * 60 * 1000;

const containsFilter = (value: string, search: string, keywords?: string[]) => {
  const needle = search.trim().toLowerCase();
  return [value, ...(keywords ?? [])].some((text) => text.toLowerCase().includes(needle)) ? 1 : 0;
};

export interface FilterValueInputProps extends Omit<InputProps, 'value' | 'onChange' | 'onBlur'> {
  value?: string;
  onChange: (value: string) => void;
  onBlur?: () => void;
  dataSource: string;
  filterKey: string;
  op: string;
  applicationName?: string;
  applicationType?: string;
  ref?: React.Ref<HTMLInputElement & HTMLButtonElement>;
}

/**
 * The value field of a filter. Where the data source lists the values of the key, the field
 * picks one from that list, and a value outside it can still be typed; without a list, or when
 * the list fails or is empty, it is a plain text field.
 */
export const FilterValueInput = ({
  value = '',
  onChange,
  dataSource,
  filterKey,
  op,
  applicationName,
  applicationType,
  ref,
  ...inputProps
}: FilterValueInputProps) => {
  const { t } = useTranslation();
  const [to] = React.useState(() => new Date());
  const [open, setOpen] = React.useState(false);
  const [search, setSearch] = React.useState('');
  const source = getFilterValueSource(dataSource, filterKey);
  const enabled = !!applicationName && !!source && source.ops.includes(op);

  const { data: values, isPending } = useQuery({
    queryKey: ['alarmFilterValues', dataSource, filterKey, applicationName, applicationType],
    // A failed list leaves a text field; the global handler would toast it or mark the page forbidden.
    queryFn: () =>
      source!
        .fetchValues({
          applicationName: applicationName!,
          applicationType,
          from: new Date(to.getTime() - DAY_MS),
          to,
        })
        .catch((): string[] => []),
    enabled,
    staleTime: 5 * 60 * 1000,
    retry: false,
  });

  if (!enabled || (!isPending && !values?.length)) {
    return (
      <Input
        {...inputProps}
        ref={ref}
        value={value}
        onChange={(event) => onChange(event.target.value)}
      />
    );
  }

  const typed = search.trim();
  const select = (next: string) => {
    onChange(next);
    setOpen(false);
  };

  return (
    <Popover
      open={open}
      onOpenChange={(next) => {
        setOpen(next);
        setSearch('');
      }}
    >
      <PopoverTrigger asChild>
        <button
          type="button"
          role="combobox"
          aria-expanded={open}
          ref={ref}
          id={inputProps.id}
          name={inputProps.name}
          aria-describedby={inputProps['aria-describedby']}
          aria-invalid={inputProps['aria-invalid']}
          onBlur={inputProps.onBlur}
          disabled={inputProps.disabled || isPending}
          className={cn(
            'flex h-9 w-full items-center justify-between rounded-md border border-input bg-transparent px-3 py-2 text-sm shadow-xs focus:outline-hidden focus:ring-1 focus:ring-ring disabled:cursor-not-allowed disabled:opacity-50',
            inputProps.className,
          )}
        >
          <span className={cn('truncate', !value && 'text-muted-foreground')}>
            {value || inputProps.placeholder}
          </span>
          <CaretSortIcon className="w-4 h-4 opacity-50 shrink-0" />
        </button>
      </PopoverTrigger>
      <PopoverContent align="start" className="p-0 w-[var(--radix-popover-trigger-width)]">
        <Command filter={containsFilter}>
          <CommandInput
            value={search}
            onValueChange={setSearch}
            maxLength={inputProps.maxLength}
            placeholder={t('CONFIGURATION.ALARM_V2.FILTER_VALUE_SEARCH')}
          />
          <CommandList>
            <CommandGroup>
              {values?.map((candidate) => (
                <CommandItem key={candidate} value={candidate} onSelect={() => select(candidate)}>
                  <CheckIcon
                    className={cn('mr-2 h-4 w-4 shrink-0', candidate !== value && 'invisible')}
                  />
                  <span className="truncate">{candidate}</span>
                </CommandItem>
              ))}
              {typed && !values?.includes(typed) && (
                <CommandItem
                  value={`typed:${typed}`}
                  keywords={[typed]}
                  onSelect={() => select(typed)}
                >
                  <span className="truncate pl-6">
                    {t('CONFIGURATION.ALARM_V2.FILTER_VALUE_USE', { value: typed })}
                  </span>
                </CommandItem>
              )}
            </CommandGroup>
          </CommandList>
        </Command>
      </PopoverContent>
    </Popover>
  );
};
