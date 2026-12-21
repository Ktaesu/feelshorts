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
  fetchImpl?: typeof fetch;
}

export async function fetchFeed(role: string, opts: FetchFeedOptions = {}): Promise<FeedPage> {
  const params = new URLSearchParams({ role });
  if (opts.size !== undefined) params.set("size", String(opts.size));
  if (opts.cursor) params.set("cursor", opts.cursor);
  const doFetch = opts.fetchImpl ?? fetch;

  let res: Response;
  try {
    res = await doFetch(`/api/feed?${params}`, { signal: opts.signal, headers: { Accept: "application/json" } });
  } catch (e) {
    if (opts.signal?.aborted) throw e;
    throw new ApiError("서버에 연결하지 못했어요", null);
  }

  if (!res.ok) {
    let message = "영상을 불러오지 못했어요";
    try {
      const body = (await res.json()) as { message?: unknown };
      if (res.status === 400 && typeof body.message === "string") message = body.message;
    } catch {
      // 본문이 JSON 이 아니면 기본 메시지를 쓴다.
    }
    throw new ApiError(message, res.status);
  }

  let body: unknown;
  try {
    body = await res.json();
  } catch {
    throw new ApiError("응답을 읽지 못했어요", res.status);
  }
  const page = body as Partial<FeedPage>;
  if (!page || !Array.isArray(page.items)) throw new ApiError("응답 형식이 올바르지 않아요", res.status);
  return { items: page.items, nextCursor: page.nextCursor ?? null };
}
