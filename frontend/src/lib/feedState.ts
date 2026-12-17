import type { FeedItem, FeedPage } from "./api";

export interface FeedState {
  items: FeedItem[];
  nextCursor: string | null;
  status: "loading" | "ready" | "empty" | "error";
  loadingMore: boolean;
  moreError: string | null;
  error: string | null;
}

export const initialFeedState: FeedState = {
  items: [],
  nextCursor: null,
  status: "loading",
  loadingMore: false,
  moreError: null,
  error: null,
};

export type FeedAction =
  | { type: "reset" }
  | { type: "firstLoaded"; page: FeedPage }
  | { type: "firstFailed"; message: string }
  | { type: "moreStarted" }
  | { type: "moreLoaded"; page: FeedPage }
  | { type: "moreFailed"; message: string };

function merge(existing: FeedItem[], incoming: FeedItem[]): FeedItem[] {
  const seen = new Set(existing.map((i) => i.youtubeId));
  return [...existing, ...incoming.filter((i) => !seen.has(i.youtubeId))];
}

export function feedReducer(state: FeedState, action: FeedAction): FeedState {
  switch (action.type) {
    case "reset":
      return initialFeedState;
    case "firstLoaded": {
      const items = merge([], action.page.items);
      return { ...initialFeedState, items, nextCursor: action.page.nextCursor, status: items.length ? "ready" : "empty" };
    }
    case "firstFailed":
      return { ...initialFeedState, status: "error", error: action.message };
    case "moreStarted":
      return { ...state, loadingMore: true, moreError: null };
    case "moreLoaded":
      return { ...state, items: merge(state.items, action.page.items), nextCursor: action.page.nextCursor, loadingMore: false };
    case "moreFailed":
      return { ...state, loadingMore: false, moreError: action.message };
  }
}

/** 끝에 가까워지면(남은 영상이 prefetch 개 이하) 다음 페이지를 불러온다. */
export function shouldLoadMore(state: FeedState, activeIndex: number, prefetch = 3): boolean {
  return (
    state.status === "ready" &&
    state.nextCursor !== null &&
    !state.loadingMore &&
    state.moreError === null &&
    state.items.length - 1 - activeIndex <= prefetch
  );
}
