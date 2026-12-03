import { defineConfig, type Connect, type Plugin } from 'vite';
import { svelte } from '@sveltejs/vite-plugin-svelte';
import { resolve } from 'node:path';
import type { IncomingMessage, ServerResponse } from 'node:http';
import { PassThrough, Writable } from 'node:stream';
import { proxyApi, publicProxyMethod } from './src/api/proxy.js';

function publicApiProxy(): Plugin {
  return {
    name: 'public-api-proxy',
    configureServer(server) {
      server.middlewares.use(handleApiProxy);
    },
    configurePreviewServer(server) {
      server.middlewares.use(handleApiProxy);
    }
  };
}

function webRequestBody(upload: PassThrough): ReadableStream<Uint8Array> {
  const chunks: AsyncIterator<Uint8Array> = upload[Symbol.asyncIterator]();
  return new ReadableStream<Uint8Array>({
    async pull(stream) {
      const chunk = await chunks.next();
      if (chunk.done) stream.close();
      else stream.enqueue(chunk.value);
    },
    cancel() { upload.destroy(); },
  }, { highWaterMark: 0 });
}

async function handleApiProxy(
  req: IncomingMessage,
  res: ServerResponse,
  next: Connect.NextFunction
): Promise<void> {
  if (!req.url?.startsWith('/')) return next();
  const url = new URL(`http://localhost${req.url}`);
  const method = publicProxyMethod(url.pathname);
  if (!method) return next();
  if (req.method === 'OPTIONS') {
    res.setHeader('Access-Control-Allow-Origin', '*');
    res.setHeader('Access-Control-Allow-Methods', `${method}, OPTIONS`);
    res.setHeader('Access-Control-Allow-Headers', 'Content-Type');
    res.statusCode = 204;
    res.end();
    return;
  }
  if (req.method !== method) return next();

  const controller = new AbortController();
  const responseHeaders: string[] = [];
  // The bounded body reader may cancel. Isolate that from the HTTP socket so it can still receive a 413.
  const upload = method === 'POST' ? new PassThrough() : undefined;
  let uploadTimer: ReturnType<typeof setTimeout> | undefined;
  let uploadTimedOut = false;
  const clearUploadTimer = () => clearTimeout(uploadTimer);
  const abortOnDisconnect = () => {
    if (res.writableFinished) return;
    controller.abort();
    upload?.destroy();
  };
  res.once('close', abortOnDisconnect);
  req.once('error', abortOnDisconnect);

  try {
    const headers = new Headers();
    for (const [name, value] of Object.entries(req.headers)) {
      if (value !== undefined) headers.set(name, Array.isArray(value) ? value.join(', ') : value);
    }
    const init: RequestInit & { duplex?: 'half' } = { method, headers, signal: controller.signal };
    if (upload) {
      init.body = webRequestBody(upload);
      init.duplex = 'half';
      uploadTimer = setTimeout(() => {
        uploadTimedOut = true;
        upload.destroy(new Error('接收请求体超时'));
      }, 15000);
      req.once('end', clearUploadTimer);
      req.pipe(upload);
    }
    const response = await proxyApi(new Request(url, init), undefined, url);
    if (!response) return next();
    clearUploadTimer();
    if (controller.signal.aborted) {
      try { await response.body?.cancel(); } catch { /* Already closed. */ }
      return;
    }
    if (upload && !req.readableEnded) res.setHeader('Connection', 'close');
    res.statusCode = response.status;
    response.headers.forEach((value, name) => {
      // Node fetch can decode the body without rewriting its encoding or length headers.
      if (['content-encoding', 'content-length', 'transfer-encoding'].includes(name)) return;
      res.setHeader(name, value);
      responseHeaders.push(name);
    });
    if (response.body) {
      // Leave the socket available for an error response if the upstream fails before the first write.
      await response.body.pipeTo(Writable.toWeb(res), { signal: controller.signal, preventAbort: true });
    } else res.end();
  } catch (error) {
    if (controller.signal.aborted || res.destroyed) return;
    controller.abort();
    if (res.headersSent) {
      res.destroy();
      return;
    }
    for (const name of responseHeaders) res.removeHeader(name);
    if (upload && !req.readableEnded) res.setHeader('Connection', 'close');
    const upstreamTimedOut = error instanceof Error && error.name === 'TimeoutError';
    res.statusCode = uploadTimedOut ? 408 : upstreamTimedOut ? 504 : 502;
    res.setHeader('Access-Control-Allow-Origin', '*');
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    res.setHeader('Cache-Control', 'no-store');
    res.end(JSON.stringify({ error: uploadTimedOut ? '接收请求体超时' : upstreamTimedOut ? '上游响应超时，请稍后重试' : '代理请求失败，请稍后重试' }));
  } finally {
    clearUploadTimer();
    req.off('end', clearUploadTimer);
    req.off('error', abortOnDisconnect);
    res.off('close', abortOnDisconnect);
    if (upload) {
      req.unpipe(upload);
      upload.destroy();
    }
  }
}

export default defineConfig({
  plugins: [publicApiProxy(), svelte()],
  build: {
    cssTarget: 'chrome111',
    cssMinify: 'esbuild',
    outDir: 'dist',
    emptyOutDir: true,
    rollupOptions: {
      input: {
        main: resolve(import.meta.dirname, 'index.html'),
        search: resolve(import.meta.dirname, 'search/index.html'),
        nav: resolve(import.meta.dirname, 'nav/index.html'),
        admin: resolve(import.meta.dirname, 'admin.html')
      }
    }
  }
});
