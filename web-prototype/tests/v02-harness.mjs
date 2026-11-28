// Loads the untouched v0.2 prototype into a VM with DOM stubs so new code can be compared against it.
import vm from 'node:vm';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const source = path.join(here, '..', '..', 'reference', 'v0.2', 'src', 'game.js');

export function loadV02() {
  const elements = new Map();
  const el = (id) => {
    if (!elements.has(id)) {
      elements.set(id, {
        style: {}, classList: { toggle() {} }, querySelector: () => el(id + 'child'), focus() {},
        getBoundingClientRect: () => ({ width: 760, height: 540, left: 0 }), getContext: () => ({}), setPointerCapture() {},
      });
    }
    return elements.get(id);
  };
  const context = {
    document: { getElementById: el, querySelectorAll: () => [], addEventListener() {} },
    window: { addEventListener() {} },
    localStorage: { getItem: () => 0, setItem() {} },
    ResizeObserver: class { observe() {} },
    devicePixelRatio: 1, requestAnimationFrame() {}, Math, console,
  };
  vm.createContext(context);
  vm.runInContext(fs.readFileSync(source, 'utf8'), context);
  return (code) => vm.runInContext(code, context);
}
