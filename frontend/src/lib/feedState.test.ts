import { describe, expect, it } from "vitest";
import type { FeedItem } from "./api";
import { feedReducer, initialFeedState, shouldLoadMore } from "./feedState";

const item = (id: string): FeedItem => ({ youtubeId: id, title: id, channel: null, duration: null, role: "위로", format: "기타" });

describe("feedReducer", () => {
  it("첫 페이지가 비면 empty, 있으면 ready", () => {
    expect(feedReducer(initialFeedState, { type: "firstLoaded", page: { items: [], nextCursor: null } }).status).toBe("empty");
    const s = feedReducer(initialFeedState, { type: "firstLoaded", page: { items: [item("a")], nextCursor: "n" } });
    expect(s).toMatchObject({ status: "ready", nextCursor: "n" });
  });
  it("다음 페이지는 중복 id 를 걸러 이어 붙인다", () => {
    let s = feedReducer(initialFeedState, { type: "firstLoaded", page: { items: [item("a"), item("b")], nextCursor: "n" } });
    s = feedReducer(s, { type: "moreStarted" });
    s = feedReducer(s, { type: "moreLoaded", page: { items: [item("b"), item("c")], nextCursor: null } });
    expect(s.items.map((i) => i.youtubeId)).toEqual(["a", "b", "c"]);
    expect(s).toMatchObject({ nextCursor: null, loadingMore: false });
  });
  it("추가 로딩 실패는 목록을 유지하고 moreError 만 둔다", () => {
    let s = feedReducer(initialFeedState, { type: "firstLoaded", page: { items: [item("a")], nextCursor: "n" } });
    s = feedReducer(s, { type: "moreFailed", message: "x" });
    expect(s).toMatchObject({ status: "ready", moreError: "x", loadingMore: false });
    expect(s.items).toHaveLength(1);
  });
  it("첫 로딩 실패는 error", () => {
    expect(feedReducer(initialFeedState, { type: "firstFailed", message: "m" })).toMatchObject({ status: "error", error: "m" });
  });
});

describe("shouldLoadMore", () => {
  const ready = feedReducer(initialFeedState, {
    type: "firstLoaded",
    page: { items: Array.from({ length: 10 }, (_, i) => item(String(i))), nextCursor: "n" },
  });
  it("끝에서 3개 안쪽이면 true, 멀면 false", () => {
    expect(shouldLoadMore(ready, 0)).toBe(false);
    expect(shouldLoadMore(ready, 6)).toBe(true);
  });
  it("다음 커서가 없거나 로딩 중이거나 오류 상태면 false", () => {
    expect(shouldLoadMore({ ...ready, nextCursor: null }, 9)).toBe(false);
    expect(shouldLoadMore({ ...ready, loadingMore: true }, 9)).toBe(false);
    expect(shouldLoadMore({ ...ready, moreError: "x" }, 9)).toBe(false);
  });
});
