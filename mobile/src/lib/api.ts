import { API_BASE_URL } from "../config";

export interface FeedItem {
  youtubeId: string;
  title: string;
  channel: string | null;
  duration: number | null;
  role: string;
  format: string;
}

export interface FeedPage {
  items: FeedItem[];
  nextCursor: string | null;
}

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number | null,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

export interface FetchFeedOptions {
  size?: number;
  cursor?: string | null;
  signal?: AbortSignal;
  baseUrl?: string;
  timeoutMs?: number;
  fetchImpl?: typeof fetch;
}

export const DEFAULT_TIMEOUT_MS = 15_000;

/** GET /api/feed. 호출자가 signal 로 취소하면 AbortError 를 그대로 던지고, 그 외 실패는 ApiError 로 바꾼다. */
export async function fetchFeed(role: string, opts: FetchFeedOptions = {}): Promise<FeedPage> {
  const params = new URLSearchParams({ role });
  if (opts.size !== undefined) params.set("size", String(opts.size));
  if (opts.cursor) params.set("cursor", opts.cursor);
  const doFetch = opts.fetchImpl ?? fetch;
  const url = `${opts.baseUrl ?? API_BASE_URL}/api/feed?${params.toString()}`;

  const timeout = new AbortController();
  const timer = setTimeout(() => timeout.abort(), opts.timeoutMs ?? DEFAULT_TIMEOUT_MS);
  const onAbort = () => timeout.abort();
  opts.signal?.addEventListener("abort", onAbort);
  if (opts.signal?.aborted) timeout.abort();

  try {
    let res: Response;
    try {
      res = await doFetch(url, { signal: timeout.signal, headers: { Accept: "application/json" } });
    } catch (e) {
      if (opts.signal?.aborted) throw e;
      throw new ApiError("서버에 연결하지 못했어요", null);
    }

    if (!res.ok) {
      let message = "영상을 불러오지 못했어요";
      try {
        const body = (await res.json()) as { message?: unknown };
        if (res.status === 400 && typeof body.message === "string") message = body.message;
      } catch (e) {
        if (opts.signal?.aborted) throw e;
        // 본문이 JSON 이 아니면 기본 메시지를 쓴다.
      }
      throw new ApiError(message, res.status);
    }

    let body: unknown;
    try {
      body = await res.json();
    } catch (e) {
      if (opts.signal?.aborted) throw e;
      throw new ApiError("응답을 읽지 못했어요", res.status);
    }
    const page = body as Partial<FeedPage> | null;
    if (!page || !Array.isArray(page.items)) throw new ApiError("응답 형식이 올바르지 않아요", res.status);
    return { items: page.items, nextCursor: page.nextCursor ?? null };
  } finally {
    clearTimeout(timer);
    opts.signal?.removeEventListener("abort", onAbort);
  }
}
