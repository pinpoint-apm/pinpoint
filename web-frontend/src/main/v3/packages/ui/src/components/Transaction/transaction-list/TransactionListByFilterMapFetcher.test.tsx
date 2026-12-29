import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';
import { render } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { FilteredMapType as FilteredMap } from '@pinpoint-fe/ui/src/constants';
import { getScatterData } from '@pinpoint-fe/ui/src/utils';
import { TransactionListByFilterMapFetcher } from './TransactionListByFilterMapFetcher';

const FROM = 1700000000000;

const { mutate } = vi.hoisted(() => ({ mutate: vi.fn() }));

vi.mock('@pinpoint-fe/ui/src/hooks', () => ({
  usePostTransactionMetaData: () => ({ mutate }),
  useTransactionSearchParameters: () => ({
    application: { applicationName: 'app-a', serviceType: 'TOMCAT' },
    dragInfo: { x1: 1700000000000, x2: 1700000060000, y1: 0, y2: 10000 },
  }),
}));
vi.mock('./TransactionListTable', () => ({ TransactionListTable: () => null }));

// Renders the list with the points of the opener window and returns the requested parameters.
const renderAndGetRequest = (scatter: FilteredMap.Scatter) => {
  const scatterData = getScatterData(
    { from: FROM, to: FROM + 60000, resultFrom: FROM, resultTo: FROM + 60000, scatter },
    undefined,
    { isFilterMap: true },
  );
  window.opener = { __pp_scatter_data__: scatterData.acc };

  render(
    <MemoryRouter>
      <TransactionListByFilterMapFetcher nextDataIndex={99} />
    </MemoryRouter>,
  );

  expect(mutate).toHaveBeenCalledTimes(1);
  return Object.fromEntries(mutate.mock.calls[0][0] as FormData);
};

describe('TransactionListByFilterMapFetcher', () => {
  let opener: Window['opener'];

  beforeEach(() => {
    opener = window.opener;
    mutate.mockReset();
  });

  afterEach(() => {
    window.opener = opener;
  });

  test('should compose the v1 id from the metadata when the dot has a sequence', () => {
    const request = renderAndGetRequest({
      metadata: { 1: ['agent-1', 'tx-agent', 1690000000000] },
      dotList: [
        [200, 30, 1, 8, 1, 1],
        [100, 20, 1, 7, 1, 1],
      ],
    });

    expect(request).toEqual({
      ApplicationName: 'app-a',
      I0: 'tx-agent^1690000000000^7',
      T0: `${FROM + 100}`,
      R0: '20',
      I1: 'tx-agent^1690000000000^8',
      T1: `${FROM + 200}`,
      R1: '30',
    });
  });

  test('should send the id of the dot as it is when the dot has the complete id', () => {
    const request = renderAndGetRequest({
      metadata: { 1: ['agent-1', '', 0] },
      dotList: [
        [100, 20, 1, 'AAECAwQFBgcICQoLDA0ODw^2^0', 1, 1],
        [200, 30, 1, '000102030405060708090a0b0c0d0e0f', 1, 1],
      ],
    });

    expect(request).toMatchObject({
      I0: 'AAECAwQFBgcICQoLDA0ODw^2^0',
      I1: '000102030405060708090a0b0c0d0e0f',
    });
  });
});
