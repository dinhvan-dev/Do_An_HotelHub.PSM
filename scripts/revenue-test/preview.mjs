// Start from the frontend directory. Keep the app's config, except for this preview's ports.
import { createRequire } from 'node:module';
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { existsSync } from 'node:fs';

const local = createRequire(resolve('package.json'));
const { createServer } = await import(pathToFileURL(local.resolve('vite')));
const target = 'http://127.0.0.1:8082';
const server = await createServer({
  cacheDir: 'node_modules/.vite-revenue-preview',
  server: {
    host: '127.0.0.1', port: 5174, strictPort: true, allowedHosts: ['127.0.0.1'],
    proxy: { '/hotelhub': { target } }
  }
});
if (server.config.server.proxy?.['/hotelhub']?.target !== target ||
    server.config.env.VITE_API_BASE_URL !== '/hotelhub') {
  throw new Error('Unexpected preview API target');
}
await server.listen();
server.printUrls();
const timer = setInterval(async () => {
  if (!existsSync(process.env.HH_PREVIEW_SIGNAL)) {
    clearInterval(timer);
    await server.close();
  }
}, 1500);
