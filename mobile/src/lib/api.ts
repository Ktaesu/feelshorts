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

export interface FeedComment {
  author: string;
  text: string;
  likeCount: number;
  publishedAt: string | null;
}

export interface CommentPage {
  items: FeedComment[];
  /** 영상 주인이 댓글을 꺼 둔 영상 */
  disabled: boolean;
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

export interface RequestOptions {
  signal?: AbortSignal;
  baseUrl?: string;
  timeoutMs?: number;
  fetchImpl?: typeof fetch;
}

export interface FetchFeedOptions extends RequestOptions {
  size?: number;
  cursor?: string | null;
}

export const DEFAULT_TIMEOUT_MS = 15_000;

/**
 * GET 요청을 보내고 JSON 본문을 돌려준다. 호출자가 signal 로 취소하면 AbortError 를 그대로 던지고,
 * 그 외 실패는 ApiError 로 바꾼다. 오류 응답의 메시지는 failMessage(상태 코드, 서버가 준 message) 가 정한다.
 */
async function getJson(
  path: string,
  params: URLSearchParams,
  opts: RequestOptions,
  failMessage: (status: number, serverMessage: string | null) => string,
): Promise<{ status: number; body: unknown }> {
  const doFetch = opts.fetchImpl ?? fetch;
  const url = `${opts.baseUrl ?? API_BASE_URL}${path}?${params.toString()}`;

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
      let serverMessage: string | null = null;
      try {
        const body = (await res.json()) as { message?: unknown };
        if (typeof body.message === "string") serverMessage = body.message;
      } catch (e) {
        if (opts.signal?.aborted) throw e;
        // 본문이 JSON 이 아니면 서버 메시지 없이 기본 메시지를 쓴다.
      }
      throw new ApiError(failMessage(res.status, serverMessage), res.status);
    }

    let body: unknown;
    try {
      body = await res.json();
    } catch (e) {
      if (opts.signal?.aborted) throw e;
      throw new ApiError("응답을 읽지 못했어요", res.status);
    }
    return { status: res.status, body };
  } finally {
    clearTimeout(timer);
    opts.signal?.removeEventListener("abort", onAbort);
  }
}

/** GET /api/feed. */
export async function fetchFeed(role: string, opts: FetchFeedOptions = {}): Promise<FeedPage> {
  const params = new URLSearchParams({ role });
  if (opts.size !== undefined) params.set("size", String(opts.size));
  if (opts.cursor) params.set("cursor", opts.cursor);
  const { status, body } = await getJson("/api/feed", params, opts, (code, message) =>
    code === 400 && message ? message : "영상을 불러오지 못했어요",
  );
  const page = body as Partial<FeedPage> | null;
  if (!page || !Array.isArray(page.items)) throw new ApiError("응답 형식이 올바르지 않아요", status);
  return { items: page.items, nextCursor: page.nextCursor ?? null };
}

/** GET /api/comments. 서버가 영상별로 캐시하므로 같은 영상은 자주 불러도 된다. */
export async function fetchComments(youtubeId: string, opts: RequestOptions = {}): Promise<CommentPage> {
  const { status, body } = await getJson("/api/comments", new URLSearchParams({ youtubeId }), opts, (code) => {
    if (code === 404) return "이 영상의 댓글은 볼 수 없어요";
    if (code === 503) return "지금은 댓글을 불러올 수 없어요. 잠시 뒤 다시 시도해 주세요";
    return "댓글을 불러오지 못했어요";
  });
  const page = body as Partial<CommentPage> | null;
  if (!page || !Array.isArray(page.items)) throw new ApiError("응답 형식이 올바르지 않아요", status);
  return { items: page.items, disabled: page.disabled === true };
}
