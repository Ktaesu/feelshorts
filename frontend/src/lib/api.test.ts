import { describe, expect, it, vi } from "vitest";
import { ApiError, fetchFeed } from "./api";

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

describe("fetchFeed", () => {
  it("role, size, cursor 를 쿼리로 보내고 응답을 돌려준다", async () => {
    const page = { items: [{ youtubeId: "a", title: "t", channel: null, duration: null, role: "위로", format: "기타" }], nextCursor: "c2" };
    const f = vi.fn().mockResolvedValue(json(page));
    const res = await fetchFeed("위로", { size: 5, cursor: "c1", fetchImpl: f });
    expect(res).toEqual(page);
    const url = new URL(f.mock.calls[0][0], "http://x");
    expect(url.pathname).toBe("/api/feed");
    expect(url.searchParams.get("role")).toBe("위로");
    expect(url.searchParams.get("size")).toBe("5");
    expect(url.searchParams.get("cursor")).toBe("c1");
  });

  it("cursor 가 없으면 보내지 않고 nextCursor 가 없으면 null 로 맞춘다", async () => {
    const f = vi.fn().mockResolvedValue(json({ items: [] }));
    const res = await fetchFeed("웃음", { fetchImpl: f });
    expect(res).toEqual({ items: [], nextCursor: null });
    expect(f.mock.calls[0][0]).not.toContain("cursor");
  });

  it("400 은 서버 message 를 담은 ApiError 로 던진다", async () => {
    const f = vi.fn().mockResolvedValue(json({ message: "role 이 올바르지 않다" }, 400));
    await expect(fetchFeed("x", { fetchImpl: f })).rejects.toMatchObject({ status: 400, message: "role 이 올바르지 않다" });
  });

  it("500 은 서버 내부 메시지를 노출하지 않고 기본 메시지를 쓴다", async () => {
    const f = vi.fn().mockResolvedValue(json({ message: "stack trace" }, 500));
    await expect(fetchFeed("위로", { fetchImpl: f })).rejects.toMatchObject({ status: 500, message: "영상을 불러오지 못했어요" });
  });

  it("본문이 JSON 이 아닌 오류도 ApiError 다", async () => {
    const f = vi.fn().mockResolvedValue(new Response("<html>", { status: 502 }));
    await expect(fetchFeed("위로", { fetchImpl: f })).rejects.toBeInstanceOf(ApiError);
  });

  it("네트워크 실패는 status null 의 ApiError 다", async () => {
    const f = vi.fn().mockRejectedValue(new TypeError("fail"));
    await expect(fetchFeed("위로", { fetchImpl: f })).rejects.toMatchObject({ status: null });
  });

  it("취소되면 원래 오류를 그대로 던진다", async () => {
    const ac = new AbortController();
    ac.abort();
    const err = new DOMException("aborted", "AbortError");
    const f = vi.fn().mockRejectedValue(err);
    await expect(fetchFeed("위로", { fetchImpl: f, signal: ac.signal })).rejects.toBe(err);
  });

  it("items 가 없는 200 응답은 형식 오류다", async () => {
    const f = vi.fn().mockResolvedValue(json({ foo: 1 }));
    await expect(fetchFeed("위로", { fetchImpl: f })).rejects.toBeInstanceOf(ApiError);
  });
});
