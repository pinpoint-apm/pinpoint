import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';
import { debounce } from './functions';

describe('Test functions utils', () => {
  describe('Test "debounce"', () => {
    beforeEach(() => {
      vi.useFakeTimers();
    });

    afterEach(() => {
      vi.useRealTimers();
    });

    test('Execute function after default delay (250ms)', () => {
      const mockFn = vi.fn();
      const debouncedFn = debounce(mockFn);

      debouncedFn();
      expect(mockFn).not.toHaveBeenCalled();

      vi.advanceTimersByTime(250);
      expect(mockFn).toHaveBeenCalledTimes(1);
    });

    test('Execute function after custom delay', () => {
      const mockFn = vi.fn();
      const debouncedFn = debounce(mockFn, 500);

      debouncedFn();
      expect(mockFn).not.toHaveBeenCalled();

      vi.advanceTimersByTime(250);
      expect(mockFn).not.toHaveBeenCalled();

      vi.advanceTimersByTime(250);
      expect(mockFn).toHaveBeenCalledTimes(1);
    });

    test('Cancel previous call when called multiple times', () => {
      const mockFn = vi.fn();
      const debouncedFn = debounce(mockFn, 250);

      debouncedFn();
      vi.advanceTimersByTime(100);

      debouncedFn();
      vi.advanceTimersByTime(100);

      debouncedFn();
      vi.advanceTimersByTime(250);

      expect(mockFn).toHaveBeenCalledTimes(1);
    });

    test('Handle rapid successive calls', () => {
      const mockFn = vi.fn();
      const debouncedFn = debounce(mockFn, 100);

      debouncedFn();
      debouncedFn();
      debouncedFn();
      debouncedFn();

      vi.advanceTimersByTime(100);
      expect(mockFn).toHaveBeenCalledTimes(1);
    });
  });
});
