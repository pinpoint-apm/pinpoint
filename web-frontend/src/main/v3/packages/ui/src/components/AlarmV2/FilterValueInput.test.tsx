import { beforeAll, describe, expect, test, vi, type Mock } from 'vitest';
import type React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import { toast } from 'react-toastify';
import userEvent from '@testing-library/user-event';
import { END_POINTS } from '@pinpoint-fe/ui/src/constants';
import {
  createSuspenseWrapper,
  mockFetchResponse,
  setupFetchMock,
  getFetchedUrl,
} from '@pinpoint-fe/ui/src/test/apiHookTestUtils';
import { queryClient } from '@pinpoint-fe/ui/src/hooks/api/reactQueryHelper';
import { toBasicISOString } from '@pinpoint-fe/ui/src/utils';
import { FilterValueInput, FilterValueInputProps } from './FilterValueInput';

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string, params?: { value?: string }) =>
      params?.value ? `${key}:${params.value}` : key,
  }),
}));

vi.mock('@pinpoint-fe/ui/src/lib/charts', () => ({}));

beforeAll(() => {
  // Radix Popover measures its trigger, and jsdom has no ResizeObserver.
  global.ResizeObserver ??= class {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
});

const renderInput = (
  props: Partial<FilterValueInputProps> = {},
  wrapper: React.JSXElementConstructor<{ children: React.ReactNode }> = createSuspenseWrapper(),
) => {
  const onChange = vi.fn();
  render(
    <FilterValueInput
      dataSource="URI_STAT"
      filterKey="uri"
      op="EQ"
      applicationName="Shopping-Web"
      applicationType="SPRING_BOOT"
      placeholder="value"
      onChange={onChange}
      {...props}
    />,
    { wrapper },
  );
  return onChange;
};

describe('FilterValueInput', () => {
  setupFetchMock();

  test('lists the URIs with the most calls in the last day for uri EQ', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-07T09:00:00Z'));
    mockFetchResponse([{ uri: '/api/users/{id}' }, { uri: '/api/orders' }]);

    const onChange = renderInput();
    vi.useRealTimers();

    await userEvent.click(await screen.findByRole('combobox'));
    expect(screen.getAllByRole('option').map((o) => o.textContent)).toEqual([
      '/api/users/{id}',
      '/api/orders',
    ]);
    await userEvent.click(screen.getByRole('option', { name: '/api/orders' }));
    expect(onChange).toHaveBeenCalledWith('/api/orders');

    const url = new URL(getFetchedUrl(), 'http://localhost');
    expect(url.pathname).toBe(END_POINTS.URL_STATISTIC_SUMMARY);
    expect(Object.fromEntries(url.searchParams)).toEqual({
      applicationName: 'Shopping-Web',
      from: toBasicISOString(new Date('2026-12-06T09:00:00Z')),
      to: toBasicISOString(new Date('2026-12-07T09:00:00Z')),
      orderby: 'totalCount',
      isDesc: 'true',
      count: '50',
    });
  });

  test('narrows the list by the search and takes a value that is not in it', async () => {
    mockFetchResponse([{ uri: '/api/users/{id}' }, { uri: '/api/orders' }]);

    const onChange = renderInput();

    await userEvent.click(await screen.findByRole('combobox'));
    await userEvent.type(
      screen.getByPlaceholderText('CONFIGURATION.ALARM_V2.FILTER_VALUE_SEARCH'),
      '/api/o',
    );
    expect(screen.getAllByRole('option').map((o) => o.textContent)).toEqual([
      '/api/orders',
      'CONFIGURATION.ALARM_V2.FILTER_VALUE_USE:/api/o',
    ]);
    await userEvent.click(
      screen.getByRole('option', { name: 'CONFIGURATION.ALARM_V2.FILTER_VALUE_USE:/api/o' }),
    );
    expect(onChange).toHaveBeenCalledWith('/api/o');
  });

  test('lists a URI once when the summary returns it for two histogram versions', async () => {
    mockFetchResponse([{ uri: '/api/orders' }, { uri: '/api/users/{id}' }, { uri: '/api/orders' }]);

    renderInput();

    await waitFor(() => expect(screen.getByRole('combobox')).toHaveProperty('disabled', false));
    await userEvent.click(screen.getByRole('combobox'));
    expect(screen.getAllByRole('option').map((o) => o.textContent)).toEqual([
      '/api/orders',
      '/api/users/{id}',
    ]);
  });

  test('takes a pasted value with surrounding spaces as the trimmed value', async () => {
    mockFetchResponse([{ uri: '/api/orders' }]);

    const onChange = renderInput();

    await waitFor(() => expect(screen.getByRole('combobox')).toHaveProperty('disabled', false));
    await userEvent.click(screen.getByRole('combobox'));
    await userEvent.type(
      screen.getByPlaceholderText('CONFIGURATION.ALARM_V2.FILTER_VALUE_SEARCH'),
      ' /api/new ',
    );
    await userEvent.click(
      screen.getByRole('option', { name: 'CONFIGURATION.ALARM_V2.FILTER_VALUE_USE:/api/new' }),
    );
    expect(onChange).toHaveBeenCalledWith('/api/new');
  });

  test('lists the agents of the application for agentId, sorted', async () => {
    mockFetchResponse([{ agentId: 'web-2' }, { agentId: 'web-1' }]);

    renderInput({ filterKey: 'agentId', op: 'NEQ', value: 'web-2' });

    expect(await screen.findByRole('combobox')).toHaveProperty('textContent', 'web-2');
    await userEvent.click(screen.getByRole('combobox'));
    expect(screen.getAllByRole('option').map((o) => o.textContent)).toEqual(['web-1', 'web-2']);
    const url = new URL(getFetchedUrl(), 'http://localhost');
    expect(url.pathname).toBe(END_POINTS.AGENT_LIST);
    expect(url.searchParams.get('applicationName')).toBe('Shopping-Web');
    expect(url.searchParams.get('serviceTypeName')).toBe('SPRING_BOOT');
  });

  test.each([
    ['a part of a value', { op: 'CONTAINS' }],
    ['the start of a value', { op: 'STARTS_WITH' }],
    ['a key without a list', { filterKey: 'callee' }],
    ['a rule without an application', { applicationName: undefined }],
  ])('is a text field for %s', async (_, props) => {
    const onChange = renderInput(props);

    await userEvent.type(screen.getByPlaceholderText('value'), 'x');
    expect(onChange).toHaveBeenCalledWith('x');
    expect(global.fetch).not.toHaveBeenCalled();
    expect(screen.queryByRole('combobox')).toBeNull();
  });

  test('waits on a disabled list while the values load', async () => {
    let respond: (body: unknown) => void = () => {};
    (global.fetch as Mock).mockReturnValue(
      new Promise((resolve) => {
        respond = (body) => resolve({ ok: true, json: async () => body });
      }),
    );

    renderInput({ value: '/api/orders' });

    expect(screen.getByRole('combobox')).toHaveProperty('disabled', true);
    expect(screen.queryByPlaceholderText('value')).toBeNull();
    respond([{ uri: '/api/orders' }]);
    await waitFor(() => expect(screen.getByRole('combobox')).toHaveProperty('disabled', false));
  });

  test('keeps the label and the error state of the form on the list', async () => {
    mockFetchResponse([{ uri: '/api/orders' }]);

    renderInput({ id: 'filter-value', 'aria-invalid': true, 'aria-describedby': 'filter-message' });

    await waitFor(() => expect(screen.getByRole('combobox')).toHaveProperty('disabled', false));
    const combobox = screen.getByRole('combobox');
    expect(combobox.id).toBe('filter-value');
    expect(combobox.getAttribute('aria-invalid')).toBe('true');
    expect(combobox.getAttribute('aria-describedby')).toBe('filter-message');
  });

  test('is a text field for agentId without an application type', async () => {
    renderInput({ filterKey: 'agentId', applicationType: undefined });

    await waitFor(() => expect(screen.getByPlaceholderText('value')).toBeTruthy());
    expect(global.fetch).not.toHaveBeenCalled();
  });

  test.each([
    ['fails', { ok: false, status: 500, json: async () => ({}), text: async () => '' }],
    ['is forbidden', { ok: false, status: 403, json: async () => ({}), text: async () => '' }],
    ['is empty', { ok: true, json: async () => [] }],
  ])('is a text field without a page error when the list %s', async (_, response) => {
    (global.fetch as Mock).mockResolvedValue(response);
    const toastError = vi.spyOn(toast, 'error');
    queryClient.clear();

    const onChange = renderInput({}, ({ children }) => (
      <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    ));

    await userEvent.type(await screen.findByPlaceholderText('value'), 'x');
    expect(onChange).toHaveBeenCalledWith('x');
    expect(global.fetch).toHaveBeenCalled();
    expect(screen.queryByRole('combobox')).toBeNull();
    expect(toastError).not.toHaveBeenCalled();
    expect(queryClient.getQueryCache().findAll()[0]?.state.status).toBe('success');
  });
});
