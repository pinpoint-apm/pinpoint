import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';
import { createStore, Provider } from 'jotai';
import { MemoryRouter, useLocation } from 'react-router';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { globalSearchDisplayAtom } from '@pinpoint-fe/ui/src/atoms';
import { GlobalSearch } from './GlobalSearch';

// `lib` re-exports the chart helpers, and they read a canvas at import time.
vi.mock('@pinpoint-fe/ui/src/lib/charts', () => ({}));

const Location = () => {
  const { pathname, search } = useLocation();
  return <div data-testid="location">{`${pathname}${search}`}</div>;
};

const searchFor = async (text: string) => {
  const store = createStore();
  store.set(globalSearchDisplayAtom, true);
  render(
    <Provider store={store}>
      <MemoryRouter initialEntries={['/serverMap']}>
        <GlobalSearch />
        <Location />
      </MemoryRouter>
    </Provider>,
  );
  await userEvent.type(screen.getByPlaceholderText(/Type a command/), text);
};

const transactionInfo = () => {
  const [pathname, query] = (screen.getByTestId('location').textContent ?? '').split('?');
  expect(pathname).toBe('/transactionDetail');
  return JSON.parse(new URLSearchParams(query).get('transactionInfo') ?? '');
};

describe('GlobalSearch', () => {
  let target: HTMLDivElement;

  beforeEach(() => {
    // cmdk observes its list and scrolls to the selected item; jsdom has neither.
    vi.stubGlobal(
      'ResizeObserver',
      class {
        observe() {}
        unobserve() {}
        disconnect() {}
      },
    );
    Element.prototype.scrollIntoView = vi.fn();
    target = document.createElement('div');
    target.id = '__pinpoint_global_search__';
    document.body.appendChild(target);
  });

  afterEach(() => {
    target.remove();
    vi.unstubAllGlobals();
  });

  test.each([
    ['agent-1^1699626600000^1', 'agent-1'],
    ['AZtqLwABAgMEBQYHCAkKCw^2^0', 'AZtqLwABAgMEBQYHCAkKCw'],
  ])('opens the transaction of %s with agentId', async (traceId, agentId) => {
    await searchFor(`${traceId}{Enter}`);

    expect(transactionInfo()).toEqual({ agentId, spanId: '-1', traceId, focusTimestamp: 0 });
  });

  test.each([
    ['lower case', 'da20c11e62a64f66bfcba1245cb84159'],
    ['upper case', 'DA20C11E62A64F66BFCBA1245CB84159'],
  ])('opens the transaction of a %s hex id without agentId', async (_, traceId) => {
    await searchFor(`${traceId}{Enter}`);

    expect(transactionInfo()).toEqual({ spanId: '-1', traceId, focusTimestamp: 0 });
  });

  test('opens the transaction of a hex id from the suggestion', async () => {
    const traceId = 'da20c11e62a64f66bfcba1245cb84159';
    await searchFor(traceId);
    await userEvent.click(screen.getByText('Search by Transaction Id'));

    expect(transactionInfo()).toEqual({ spanId: '-1', traceId, focusTimestamp: 0 });
  });

  test.each(['da20c11e62a64f66bfcba1245cb8415', 'da20c11e62a64f66bfcba1245cb8415g', 'agent-1^1'])(
    'ignores %s, which is not a transaction id',
    async (text) => {
      await searchFor(`${text}{Enter}`);

      expect(screen.getByTestId('location').textContent).toBe('/serverMap');
    },
  );
});
