import { beforeAll, describe, expect, test, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { GetServerMap } from '@pinpoint-fe/ui/src/constants';
import { ServerMapSearchItem } from '@pinpoint-fe/ui/src/utils';
import { ServerMapSearchList, ServerMapSearchListNodeFilter } from './ServerMapSearchList';

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key }),
}));

// cmdk와 Radix popover가 jsdom에 없는 API를 부른다.
beforeAll(() => {
  globalThis.ResizeObserver ??= class {
    observe() {}
    unobserve() {}
    disconnect() {}
  } as unknown as typeof ResizeObserver;
});

const item = (key: string, applicationName = key): ServerMapSearchItem => ({
  node: { key, applicationName, serviceType: 'TOMCAT' } as GetServerMap.NodeData,
});

const VISIBLE = item('visible');
const HIDDEN = item('hidden');
const USER = item('user');

const renderList = (
  props: { nodeFilter?: ServerMapSearchListNodeFilter; onClickItem?: () => void } = {},
) => {
  render(<ServerMapSearchList list={[VISIBLE, HIDDEN, USER]} {...props} />);
  fireEvent.click(screen.getByRole('button'));
};

const makeNodeFilter = (isAllChecked = false): ServerMapSearchListNodeFilter => ({
  isChecked: ({ node }) => node.key !== 'hidden',
  isDisabled: ({ node }) => node.key === 'user',
  onCheckedChange: vi.fn(),
  isAllChecked,
  onAllCheckedChange: vi.fn(),
  onShowOnly: vi.fn(),
  onShowOnlyResults: vi.fn(),
});

describe('ServerMapSearchList', () => {
  test('should not render checkboxes without a node filter', () => {
    renderList();

    expect(screen.queryAllByRole('checkbox')).toHaveLength(0);
  });

  test('should render the check state of each item', () => {
    renderList({ nodeFilter: makeNodeFilter() });

    const getState = (name: string) =>
      screen.getByRole('checkbox', { name }).getAttribute('aria-checked');

    expect(getState('visible (TOMCAT)')).toBe('true');
    expect(getState('hidden (TOMCAT)')).toBe('false');
  });

  test('should disable the checkbox of a USER node', () => {
    renderList({ nodeFilter: makeNodeFilter() });

    const isDisabled = (name: string) =>
      screen.getByRole('checkbox', { name }).hasAttribute('disabled');

    expect(isDisabled('user (TOMCAT)')).toBe(true);
    expect(isDisabled('visible (TOMCAT)')).toBe(false);
  });

  test('should report the new check state without selecting the item', () => {
    const nodeFilter = makeNodeFilter();
    const onClickItem = vi.fn();
    renderList({ nodeFilter, onClickItem });

    fireEvent.click(screen.getByRole('checkbox', { name: 'visible (TOMCAT)' }));

    expect(nodeFilter.onCheckedChange).toHaveBeenCalledWith(VISIBLE, false);
    expect(onClickItem).not.toHaveBeenCalled();
  });

  test('should not select a hidden item', () => {
    const onClickItem = vi.fn();
    renderList({ nodeFilter: makeNodeFilter(), onClickItem });

    fireEvent.click(screen.getByText('hidden (TOMCAT)'));
    expect(onClickItem).not.toHaveBeenCalled();

    fireEvent.click(screen.getByText('visible (TOMCAT)'));
    expect(onClickItem).toHaveBeenCalledWith(VISIBLE);
  });

  describe('show only', () => {
    const RESULTS = 'SERVER_MAP.NODE_FILTER_ONLY_RESULTS';
    const search = (value: string) =>
      fireEvent.change(screen.getByRole('combobox'), { target: { value } });

    test('should report the item, also a hidden one, and close without selecting it', () => {
      const nodeFilter = makeNodeFilter();
      const onClickItem = vi.fn();
      renderList({ nodeFilter, onClickItem });

      fireEvent.click(screen.getAllByText('SERVER_MAP.NODE_FILTER_ONLY')[1]);

      expect(nodeFilter.onShowOnly).toHaveBeenCalledWith(HIDDEN);
      expect(onClickItem).not.toHaveBeenCalled();
      expect(screen.queryByRole('combobox')).toBeNull();
    });

    test('should not select the highlighted item when Enter is pressed on the button', () => {
      const onClickItem = vi.fn();
      renderList({ nodeFilter: makeNodeFilter(), onClickItem });

      fireEvent.keyDown(screen.getAllByText('SERVER_MAP.NODE_FILTER_ONLY')[0], { key: 'Enter' });

      expect(onClickItem).not.toHaveBeenCalled();
    });

    test('should return focus to the input and move the highlight on an arrow key', () => {
      renderList({ nodeFilter: makeNodeFilter() });
      const button = screen.getAllByText('SERVER_MAP.NODE_FILTER_ONLY')[0];
      button.focus();

      fireEvent.keyDown(button, { key: 'ArrowDown' });

      expect(document.activeElement).toBe(screen.getByRole('combobox'));
      expect(
        screen.getByRole('option', { name: /hidden \(TOMCAT\)/ }).getAttribute('aria-selected'),
      ).toBe('true');
    });

    test('should report only the items matching the search and close', () => {
      const nodeFilter = makeNodeFilter();
      renderList({ nodeFilter });
      expect(screen.queryByText(RESULTS)).toBeNull();

      search('VIS');
      fireEvent.click(screen.getByText(RESULTS));

      expect(nodeFilter.onShowOnlyResults).toHaveBeenCalledWith([VISIBLE]);
      expect(screen.queryByRole('combobox')).toBeNull();
    });

    test('should not offer the results button when nothing matches', () => {
      renderList({ nodeFilter: makeNodeFilter() });

      search('nothing');

      expect(screen.queryByText(RESULTS)).toBeNull();
    });

    test('should not render the buttons without a node filter', () => {
      renderList();
      search('vis');

      expect(screen.queryByText(RESULTS)).toBeNull();
      expect(screen.queryByText('SERVER_MAP.NODE_FILTER_ONLY')).toBeNull();
    });
  });

  describe('filtered indicator', () => {
    const renderButton = (nodeFilter?: ServerMapSearchListNodeFilter) =>
      render(<ServerMapSearchList list={[VISIBLE, HIDDEN, USER]} nodeFilter={nodeFilter} />);

    test('should mark the button when some nodes are hidden', () => {
      renderButton(makeNodeFilter(false));

      expect(screen.getByRole('status', { name: 'Filtered' })).not.toBeNull();
    });

    test('should not mark the button when all nodes are visible', () => {
      renderButton(makeNodeFilter(true));

      expect(screen.queryByRole('status', { name: 'Filtered' })).toBeNull();
    });

    test('should not mark the button without a node filter', () => {
      renderButton();

      expect(screen.queryByRole('status', { name: 'Filtered' })).toBeNull();
    });
  });

  describe('All', () => {
    test('should render the All checkbox outside the scrolling list', () => {
      renderList({ nodeFilter: makeNodeFilter() });

      const all = screen.getByRole('checkbox', { name: 'All' });
      expect(screen.getByRole('listbox').contains(all)).toBe(false);
    });

    test('should describe what All does next to it', () => {
      renderList({ nodeFilter: makeNodeFilter() });

      expect(screen.getByText('SERVER_MAP.NODE_FILTER_ALL')).not.toBeNull();
    });

    test('should hide the All checkbox while searching', () => {
      renderList({ nodeFilter: makeNodeFilter() });

      fireEvent.change(screen.getByRole('combobox'), { target: { value: 'vis' } });

      expect(screen.queryByRole('checkbox', { name: 'All' })).toBeNull();
      expect(screen.queryByText('SERVER_MAP.NODE_FILTER_ALL')).toBeNull();
      expect(screen.getByRole('checkbox', { name: 'visible (TOMCAT)' })).not.toBeNull();
    });

    test('should show the All checkbox again when the search is cleared', () => {
      renderList({ nodeFilter: makeNodeFilter() });
      const input = screen.getByRole('combobox');

      fireEvent.change(input, { target: { value: 'vis' } });
      fireEvent.change(input, { target: { value: '' } });

      expect(screen.getByRole('checkbox', { name: 'All' })).not.toBeNull();
    });

    test('should keep the All checkbox for a blank search', () => {
      renderList({ nodeFilter: makeNodeFilter() });

      fireEvent.change(screen.getByRole('combobox'), { target: { value: '   ' } });

      expect(screen.getByRole('checkbox', { name: 'All' })).not.toBeNull();
    });

    test('should clear the search when reopened', () => {
      renderList({ nodeFilter: makeNodeFilter() });
      fireEvent.change(screen.getByRole('combobox'), { target: { value: 'vis' } });

      // 검색 버튼을 다시 눌러 닫고, 한 번 더 눌러 연다.
      fireEvent.click(screen.getAllByRole('button')[0]);
      expect(screen.queryByRole('combobox')).toBeNull();
      fireEvent.click(screen.getByRole('button'));

      expect((screen.getByRole('combobox') as HTMLInputElement).value).toBe('');
      expect(screen.getByRole('checkbox', { name: 'All' })).not.toBeNull();
    });

    test('should not render the All checkbox without a node filter', () => {
      renderList();

      expect(screen.queryByText('All')).toBeNull();
    });

    test.each([
      [false, true],
      [true, false],
    ])('should report %s → %s when clicked', (isAllChecked, next) => {
      const nodeFilter = makeNodeFilter(isAllChecked);
      const onClickItem = vi.fn();
      renderList({ nodeFilter, onClickItem });

      const all = screen.getByRole('checkbox', { name: 'All' });
      expect(all.getAttribute('aria-checked')).toBe(String(isAllChecked));
      fireEvent.click(all);

      expect(nodeFilter.onAllCheckedChange).toHaveBeenCalledWith(next);
      expect(onClickItem).not.toHaveBeenCalled();
    });
  });
});
