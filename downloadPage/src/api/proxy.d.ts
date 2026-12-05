export function publicProxyMethod(pathname: string): 'GET' | 'POST' | undefined;
export function proxyApi(
  request: Request, env: { GITHUB_TOKEN?: string } | undefined, url: URL,
  ctx?: { waitUntil(promise: Promise<unknown>): void },
): Promise<Response | null>;
