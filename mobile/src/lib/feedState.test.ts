import type { FeedItem } from "./api";
import { feedReducer, initialFeedState, shouldLoadMore, type FeedState } from "./feedState";

const item = (id: string): FeedItem => ({ youtubeId: id, title: id, channel: null, duration: 10, role: "웃음", format: "기타" });
const ready = (n: number, nextCursor: string | null = "c"): FeedState =>
  feedReducer(initialFeedState, { type: "firstLoaded", page: { items: Array.from({ length: n }, (_, i) => item(`v${i}`)), nextCursor } });

describe("feedReducer", () => {
  it("첫 페이지가 비면 empty", () => {
    expect(ready(0, null).status).toBe("empty");
  });
  it("중복 영상은 합치지 않는다", () => {
    const s = feedReducer(ready(2), { type: "moreLoaded", page: { items: [item("v1"), item("x")], nextCursor: null } });
    expect(s.items.map((i) => i.youtubeId)).toEqual(["v0", "v1", "x"]);
    expect(s.nextCursor).toBeNull();
  });
  it("추가 로딩 실패는 기존 목록을 유지하고 moreError 를 기록한다", () => {
    const s = feedReducer(feedReducer(ready(2), { type: "moreStarted" }), { type: "moreFailed", message: "x" });
    expect(s.items).toHaveLength(2);
    expect(s.moreError).toBe("x");
    expect(s.loadingMore).toBe(false);
  });
  it("첫 로딩 실패는 error", () => {
    expect(feedReducer(initialFeedState, { type: "firstFailed", message: "m" })).toMatchObject({ status: "error", error: "m" });
  });
});

describe("shouldLoadMore", () => {
  it("남은 영상이 3개 이하일 때만 불러온다", () => {
    const s = ready(10);
    expect(shouldLoadMore(s, 5)).toBe(false); // 남은 4개
    expect(shouldLoadMore(s, 6)).toBe(true); // 남은 3개
  });
  it("다음 페이지가 없거나 로딩 중이거나 직전 실패 상태면 불러오지 않는다", () => {
    expect(shouldLoadMore(ready(5, null), 4)).toBe(false);
    expect(shouldLoadMore(feedReducer(ready(5), { type: "moreStarted" }), 4)).toBe(false);
    expect(shouldLoadMore(feedReducer(ready(5), { type: "moreFailed", message: "x" }), 4)).toBe(false);
  });
});
