export function lazyDialog<T>(load: () => Promise<{ default: T }>): () => Promise<T> {
  let pending: Promise<T> | undefined;
  return () => pending ??= load().then(module => module.default).catch(error => {
    pending = undefined;
    throw error;
  });
}
