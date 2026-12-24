import { useCallback, useEffect, useState } from 'react';
import type { Page } from '../api';

export function message(error: unknown): string {
  return error instanceof Error ? error.message : 'Something went wrong';
}

/** What `load` answers, loaded again on `reload`. `load` must keep its identity between renders. */
export function useLoaded<T>(load: () => Promise<T>) {
  const [value, setValue] = useState<T>();
  const [error, setError] = useState<string>();
  const [round, setRound] = useState(0);
  useEffect(() => {
    let current = true;
    load().then(
      (loaded) => {
        if (current) {
          setValue(loaded);
          setError(undefined);
        }
      },
      (failed: unknown) => {
        if (current) {
          setError(message(failed));
        }
      },
    );
    return () => {
      current = false;
    };
  }, [load, round]);
  const reload = useCallback(() => {
    setRound((n) => n + 1);
  }, []);
  return { value, error, reload };
}

/** A list that grows page by page. `load` must keep its identity between renders. */
export function usePages<T>(load: (cursor?: string) => Promise<Page<T>>) {
  const first = useCallback(() => load(), [load]);
  const { value, error, reload: reloadFirst } = useLoaded(first);
  const [more, setMore] = useState<Page<T>>();
  const [moreError, setMoreError] = useState<string>();
  const items = [...(value?.items ?? []), ...(more?.items ?? [])];
  const cursor = more === undefined ? value?.nextCursor : more.nextCursor;
  const loadMore =
    cursor === undefined
      ? undefined
      : () => {
          load(cursor).then(
            (next) => {
              setMore((shown) => ({ ...next, items: [...(shown?.items ?? []), ...next.items] }));
            },
            (failed: unknown) => {
              setMoreError(message(failed));
            },
          );
        };
  const reload = () => {
    setMore(undefined);
    reloadFirst();
  };
  return {
    items,
    loading: value === undefined && error === undefined,
    error: error ?? moreError,
    loadMore,
    reload,
  };
}

/** Runs one action at a time and keeps what went wrong. */
export function useAction() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const run = useCallback((action: () => Promise<void>, onError?: (failed: unknown) => void) => {
    setBusy(true);
    setError(undefined);
    action()
      .catch((failed: unknown) => {
        setError(message(failed));
        onError?.(failed);
      })
      .finally(() => {
        setBusy(false);
      });
  }, []);
  return { busy, error, run };
}
