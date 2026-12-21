import { describe, expect, it } from 'vitest';
import cytoscape from 'cytoscape';
import dagre from 'cytoscape-dagre';
import { applyHiddenElements, applyHiddenMemberCounts, HIDDEN_CLASS } from '../../core/visibility';

cytoscape.use(dagre);

const createCy = () =>
  cytoscape({
    headless: true,
    styleEnabled: true,
    style: [
      { selector: 'node', style: { width: 100, height: 100 } },
      { selector: `.${HIDDEN_CLASS}`, style: { visibility: 'hidden' } },
    ],
    elements: [
      { data: { id: 'a' } },
      { data: { id: 'b' } },
      { data: { id: 'c' } },
      { data: { id: 'd' } },
      { data: { id: 'a~b', source: 'a', target: 'b' } },
      { data: { id: 'a~c', source: 'a', target: 'c' } },
      { data: { id: 'c~d', source: 'c', target: 'd' } },
    ],
  });

const hiddenIdsOf = (cy: cytoscape.Core) =>
  cy
    .elements(`.${HIDDEN_CLASS}`)
    .map((ele) => ele.id())
    .sort();

const runLayout = (cy: cytoscape.Core) => {
  cy.layout({ name: 'dagre', rankDir: 'LR', rankSep: 200 } as cytoscape.LayoutOptions).run();
  return Object.fromEntries(cy.nodes().map((node) => [node.id(), { ...node.position() }]));
};

describe('applyHiddenElements', () => {
  it('hides the given nodes and the links touching them', () => {
    const cy = createCy();

    applyHiddenElements(cy, ['c']);

    expect(hiddenIdsOf(cy)).toEqual(['a~c', 'c', 'c~d']);
  });

  it('hides a link on its own', () => {
    const cy = createCy();

    applyHiddenElements(cy, ['a~b']);

    expect(hiddenIdsOf(cy)).toEqual(['a~b']);
  });

  it('shows again what is no longer in the list', () => {
    const cy = createCy();
    applyHiddenElements(cy, ['c']);

    applyHiddenElements(cy, []);

    expect(hiddenIdsOf(cy)).toEqual([]);
  });

  it('ignores ids that are not drawn', () => {
    const cy = createCy();

    applyHiddenElements(cy, ['nothing']);

    expect(hiddenIdsOf(cy)).toEqual([]);
  });

  describe('merged nodes', () => {
    const createMergedCy = () =>
      cytoscape({
        headless: true,
        elements: [
          { data: { id: 'a' } },
          {
            data: {
              id: 'merged',
              // 단일 → 다중 merge처럼 묶음 안에 또 묶음이 들어갈 수 있다.
              nodes: [{ id: 'db1' }, { id: 'inner', nodes: [{ id: 'db2' }, { id: 'db3' }] }],
            },
          },
          { data: { id: 'a~merged', source: 'a', target: 'merged' } },
        ],
      });

    it('hides a merged node when every node inside it is in the list', () => {
      const cy = createMergedCy();

      applyHiddenElements(cy, ['db1', 'db2', 'db3']);

      expect(hiddenIdsOf(cy)).toEqual(['a~merged', 'merged']);
    });

    it('keeps a merged node while one of the nodes inside it is not in the list', () => {
      const cy = createMergedCy();

      applyHiddenElements(cy, ['db1', 'db2']);

      expect(hiddenIdsOf(cy)).toEqual([]);
    });
  });

  it('keeps every node where the layout puts it, hidden or not', () => {
    const before = runLayout(createCy());
    const cy = createCy();

    applyHiddenElements(cy, ['c']);
    const after = runLayout(cy);

    expect(after).toEqual(before);
  });
});

describe('applyHiddenMemberCounts', () => {
  const createGroupCy = () => {
    const cy = cytoscape({
      headless: true,
      elements: [{ data: { id: 'group' } }, { data: { id: 'a' } }],
    });
    const group = { id: 'group', label: 'B', subNodesCount: 3, memberIds: ['b1', 'b2', 'b3'] };
    cy.data({
      group: { data: { ...group, imgArr: ['original'] } },
      a: { data: { id: 'a', label: 'A', imgArr: ['a'] } },
    });
    return cy;
  };
  const renderNode = (node: { subNodesCount?: number }, _status: string, isSelected?: boolean) =>
    `count:${node.subNodesCount}${isSelected ? ':selected' : ''}`;
  const groupData = (cy: cytoscape.Core) => cy.data('group').data;

  it('redraws the group node with the count of visible members', () => {
    const cy = createGroupCy();

    applyHiddenMemberCounts(cy, ['b1'], renderNode);

    expect(groupData(cy).visibleSubNodesCount).toBe(2);
    expect(decodeURIComponent(groupData(cy).imgArr[0])).toContain('count:2');
    expect(decodeURIComponent(groupData(cy).imgArrHighlight[0])).toContain('count:2:selected');
  });

  it('leaves the picture alone while the count stays the same', () => {
    const cy = createGroupCy();

    applyHiddenMemberCounts(cy, ['other'], renderNode);

    expect(groupData(cy).imgArr).toEqual(['original']);
  });

  it('counts every member again when nothing is hidden', () => {
    const cy = createGroupCy();
    applyHiddenMemberCounts(cy, ['b1', 'b2'], renderNode);

    applyHiddenMemberCounts(cy, [], renderNode);

    expect(groupData(cy).visibleSubNodesCount).toBe(3);
    expect(decodeURIComponent(groupData(cy).imgArr[0])).toContain('count:3');
  });

  it('does not touch nodes that are not groups', () => {
    const cy = createGroupCy();

    applyHiddenMemberCounts(cy, ['b1'], renderNode);

    expect(cy.data('a').data.imgArr).toEqual(['a']);
  });
});
