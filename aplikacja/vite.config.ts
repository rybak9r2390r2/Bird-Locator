import { createHash } from 'node:crypto';
import { readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { defineConfig, type Plugin } from 'vite';

const precache = (): Plugin => ({
  name: 'precache', apply: 'build',
  closeBundle() {
    const files = readdirSync('dist', { recursive: true, withFileTypes: true })
      .filter((f) => f.isFile() && !/\.onnx$|^sw\.js$|^index\.html$/.test(f.name))
      .map((f) => `${f.parentPath}/${f.name}`.replace(/^dist\//, './')).sort();
    const h = createHash('sha256').update(readFileSync('dist/index.html'));
    for (const f of files) h.update(f).update(readFileSync(`dist/${f}`));
    const sw = readFileSync('dist/sw.js', 'utf8')
      .replace('__PLIKI__', JSON.stringify(['./', ...files])).replace('__WERSJA__', h.digest('hex').slice(0, 10));
    writeFileSync('dist/sw.js', sw);
  },
});

export default defineConfig({
  base: './',
  worker: { format: 'es' },
  build: { target: 'es2022', assetsInlineLimit: 0 },
  plugins: [precache()],
});
