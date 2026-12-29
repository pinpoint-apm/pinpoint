import { describe, expect, test } from 'vitest';
import { mergeFilteredMapNodeData, mergeFilteredMapLinkData } from './merge';
import {
  prevTimestamp,
  nextTimestamp,
  newLink,
  newNode,
  prevLink,
  prevNode,
  resultLink,
  resultNode,
} from './__fixtures__/mergeMock';

describe('Test merge helper utils', () => {
  describe('Test "mergeFilteredMapNodeData"', () => {
    test('Merge two nodes to one node', () => {
      const result = mergeFilteredMapNodeData(
        {
          timestamp: prevTimestamp,
          data: prevNode,
        },
        {
          timestamp: nextTimestamp,
          data: newNode,
        },
      );
      expect(result).toEqual(resultNode);
    });

    test('Count every distinct instance across the merged responses', () => {
      const nodeWithAgents = (agentIds: string[]) => {
        const node = structuredClone(newNode);
        node.instanceCount = agentIds.length;
        node.serverList = Object.fromEntries(
          agentIds.map((agentId) => [agentId, { instanceList: { [agentId]: {} } }]),
        ) as unknown as typeof node.serverList;
        return node;
      };

      const result = mergeFilteredMapNodeData(
        { timestamp: prevTimestamp, data: nodeWithAgents(['a', 'b']) },
        { timestamp: nextTimestamp, data: nodeWithAgents(['b', 'c', 'd']) },
      );

      expect(result.instanceCount).toBe(4);
    });
  });
  describe('Test "mergeFilteredMapLinkData"', () => {
    test('Merge two links to one link', () => {
      // const input = 3000;
      const result = mergeFilteredMapLinkData(
        {
          timestamp: prevTimestamp,
          data: prevLink,
        },
        {
          timestamp: nextTimestamp,
          data: newLink,
        },
      );
      expect(result).toMatchObject(resultLink);
    });
  });
});
