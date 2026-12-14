import '@testing-library/jest-dom/vitest';
import { configure } from '@testing-library/dom';

// CI and local integration builds can contend for CPU; preserve assertions while waiting for async rendering.
configure({ asyncUtilTimeout: 10000 });

Object.defineProperty(window, 'matchMedia', {
  writable: true,
  value: (query: string) => ({
    matches: false,
    media: query,
    onchange: null,
    addEventListener: () => undefined,
    removeEventListener: () => undefined,
    addListener: () => undefined,
    removeListener: () => undefined,
    dispatchEvent: () => false,
  }),
});
