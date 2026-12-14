import React from 'react';
import { ErrorBoundary } from '../Error/ErrorBoundary';
import { WebhookListFetcher, WebhookListFetcherProps } from './WebhookListFetcher';
import { Checkbox } from '../ui/checkbox';
import { useGetWebhook } from '@pinpoint-fe/ui/src/hooks';
import { ScrollArea } from '../../components/ui/scroll-area';
import { cn } from '../../lib/utils';
import { Label } from '../../components';
import { Link } from 'react-router';
import { APP_PATH } from '@pinpoint-fe/ui/src/constants';

export interface WebhookCheckedListProps extends WebhookListFetcherProps {
  disabled?: boolean;
  onCheckedChange?: (props: string[]) => void;
}

export const WebhookCheckedList = ({
  onCheckedChange,
  disabled,
  disableFetch,
  ...props
}: WebhookCheckedListProps) => {
  const { data: usedWebhookList } = useGetWebhook({
    applicationName: props?.ruleId ? props?.applicationName : undefined,
    ruleId: props?.ruleId,
    disableFetch: !!disableFetch || !props?.ruleId,
  });
  const [checkedWebhook, setCheckedWebhook] = React.useState<string[]>([]);

  React.useEffect(() => {
    const used = usedWebhookList?.map((webhook) => webhook.webhookId) as string[];

    setCheckedWebhook(used || []);
  }, [usedWebhookList]);

  // onCheckedChange는 호출부가 렌더마다 새로 넘기므로 effect event로 부른다. 체크 목록이 바뀔 때만 알린다.
  const notifyCheckedChange = React.useEffectEvent((checked: string[]) => {
    onCheckedChange?.(checked);
  });
  React.useEffect(() => {
    notifyCheckedChange(checkedWebhook);
  }, [checkedWebhook]);

  return (
    <ErrorBoundary>
      <React.Suspense fallback={'loading'}>
        <WebhookListFetcher {...props}>
          {(webhookList) =>
            webhookList && webhookList.length > 0 ? (
              <ScrollArea
                className={cn('border rounded h-52', {
                  'border-input opacity-70': disabled,
                })}
              >
                <div className="p-3 space-y-2">
                  {webhookList.map((webhook, i) => (
                    <div key={i} className="flex items-center space-x-2">
                      <Checkbox
                        disabled={disabled}
                        id={webhook.webhookId}
                        checked={checkedWebhook.includes(webhook.webhookId as string)}
                        onCheckedChange={(check) => {
                          if (check) {
                            setCheckedWebhook((prev) => {
                              const next = [...prev, webhook.webhookId as string];
                              return next;
                            });
                          } else {
                            setCheckedWebhook((prev) => {
                              const next = prev.filter((id) => id !== webhook.webhookId);
                              return next;
                            });
                          }
                        }}
                      />
                      <Label htmlFor={webhook.webhookId}>
                        {webhook.alias ? `${webhook.alias} (${webhook.url})` : webhook.url}
                      </Label>
                    </div>
                  ))}
                </div>
              </ScrollArea>
            ) : (
              <div
                className={cn('p-4 border rounded min-h-15 text-sm', {
                  'border-input opacity-50': disabled,
                })}
              >
                No Registered Webhook. If you want to register webhook, open webhook settings or go
                to{' '}
                <Link
                  className={cn('hover:underline text-primary', {
                    ' pointer-events-none': disabled,
                  })}
                  to={APP_PATH.CONFIG_WEBHOOK}
                >
                  webhook configuration page
                </Link>
                .
              </div>
            )
          }
        </WebhookListFetcher>
      </React.Suspense>
    </ErrorBoundary>
  );
};
