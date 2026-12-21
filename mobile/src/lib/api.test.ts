import { ApiError, fetchComments, fetchFeed } from "./api";

const BASE = "http://host:8081";
const page = { items: [{ youtubeId: "abc", title: "t", channel: "c", duration: 30, role: "웃음", format: "예능" }], nextCursor: "next" };

function res(body: unknown, status = 200): Response {
  return { ok: status >= 200 && status < 300, status, json: async () => body } as Response;
}

describe("fetchFeed", () => {
  it("역할·size·cursor 를 쿼리에 인코딩해 호출한다", async () => {
    const f = jest.fn().mockResolvedValue(res(page));
    const out = await fetchFeed("웃음", { size: 5, cursor: "a b", baseUrl: BASE, fetchImpl: f });
    const url = new URL(f.mock.calls[0][0]);
    expect(url.origin + url.pathname).toBe("http://host:8081/api/feed");
    expect(url.searchParams.get("role")).toBe("웃음");
    expect(url.searchParams.get("size")).toBe("5");
    expect(url.searchParams.get("cursor")).toBe("a b");
    expect(out).toEqual(page);
  });

  it("cursor 가 없으면 파라미터를 넣지 않고, 마지막 페이지의 nextCursor 는 null 이다", async () => {
    const f = jest.fn().mockResolvedValue(res({ items: [] }));
    const out = await fetchFeed("힐링", { baseUrl: BASE, fetchImpl: f });
    expect(f.mock.calls[0][0]).not.toContain("cursor");
    expect(out).toEqual({ items: [], nextCursor: null });
  });

  it("400 이면 서버 message 를 그대로 올린다", async () => {
    const f = jest.fn().mockResolvedValue(res({ message: "role 은 ... 중 하나여야 한다" }, 400));
    await expect(fetchFeed("x", { baseUrl: BASE, fetchImpl: f })).rejects.toMatchObject({ status: 400, message: "role 은 ... 중 하나여야 한다" });
  });

  it("500 이면 서버 본문을 노출하지 않고 기본 메시지를 쓴다", async () => {
    const f = jest.fn().mockResolvedValue(res({ message: "boom" }, 500));
    await expect(fetchFeed("웃음", { baseUrl: BASE, fetchImpl: f })).rejects.toMatchObject({ status: 500, message: "영상을 불러오지 못했어요" });
  });

  it("네트워크 오류는 ApiError(status null)", async () => {
    const f = jest.fn().mockRejectedValue(new TypeError("Network request failed"));
    const err = await fetchFeed("웃음", { baseUrl: BASE, fetchImpl: f }).catch((e) => e);
    expect(err).toBeInstanceOf(ApiError);
    expect(err.status).toBeNull();
  });

  it("응답 형식이 틀리면 ApiError", async () => {
    const f = jest.fn().mockResolvedValue(res({ nope: 1 }));
    await expect(fetchFeed("웃음", { baseUrl: BASE, fetchImpl: f })).rejects.toThrow("응답 형식이 올바르지 않아요");
  });

  it("호출자가 취소하면 ApiError 로 바꾸지 않고 그대로 던진다", async () => {
    const ac = new AbortController();
    const abortErr = new Error("aborted");
    const f = jest.fn().mockImplementation(async () => {
      ac.abort();
      throw abortErr;
    });
    await expect(fetchFeed("웃음", { baseUrl: BASE, fetchImpl: f, signal: ac.signal })).rejects.toBe(abortErr);
  });

  it("오류 응답 본문을 읽는 중 호출자가 취소해도 ApiError 로 바꾸지 않는다", async () => {
    const ac = new AbortController();
    const abortErr = new Error("aborted");
    const f = jest.fn().mockResolvedValue({
      ok: false,
      status: 500,
      json: async () => {
        ac.abort();
        throw abortErr;
      },
    } as unknown as Response);
    await expect(fetchFeed("웃음", { baseUrl: BASE, fetchImpl: f, signal: ac.signal })).rejects.toBe(abortErr);
  });

  it("취소가 아니면 본문이 JSON 이 아닌 오류 응답은 기본 메시지의 ApiError", async () => {
    const f = jest.fn().mockResolvedValue({
      ok: false,
      status: 502,
      json: async () => {
        throw new Error("not json");
      },
    } as unknown as Response);
    await expect(fetchFeed("웃음", { baseUrl: BASE, fetchImpl: f })).rejects.toMatchObject({ message: "영상을 불러오지 못했어요", status: 502 });
  });

  it("시간 초과면 연결 실패 ApiError", async () => {
    jest.useFakeTimers();
    const f = jest.fn().mockImplementation(
      (_u: string, init: RequestInit) =>
        new Promise((_r, reject) => init.signal!.addEventListener("abort", () => reject(new Error("timeout")))),
    );
    const p = fetchFeed("웃음", { baseUrl: BASE, fetchImpl: f, timeoutMs: 1000 });
    const assertion = expect(p).rejects.toMatchObject({ message: "서버에 연결하지 못했어요" });
    await jest.advanceTimersByTimeAsync(1001);
    await assertion;
    jest.useRealTimers();
  });
});

describe("fetchComments", () => {
  it("youtubeId 를 인코딩해 호출하고 댓글을 돌려준다", async () => {
    const f = jest.fn().mockResolvedValue(
      res({ items: [{ author: "@a", text: "t", likeCount: 3, publishedAt: "2026-12-01T00:00:00Z" }], disabled: false }),
    );
    const out = await fetchComments("abc_DEF-123", { baseUrl: BASE, fetchImpl: f });
    const url = new URL(f.mock.calls[0][0]);
    expect(url.origin + url.pathname).toBe("http://host:8081/api/comments");
    expect(url.searchParams.get("youtubeId")).toBe("abc_DEF-123");
    expect(out).toEqual({ items: [{ author: "@a", text: "t", likeCount: 3, publishedAt: "2026-12-01T00:00:00Z" }], disabled: false });
  });

  it("댓글이 꺼진 영상은 disabled", async () => {
    const f = jest.fn().mockResolvedValue(res({ items: [], disabled: true }));
    expect(await fetchComments("abc", { baseUrl: BASE, fetchImpl: f })).toEqual({ items: [], disabled: true });
  });

  it("disabled 가 없으면 false 로 본다", async () => {
    const f = jest.fn().mockResolvedValue(res({ items: [] }));
    expect((await fetchComments("abc", { baseUrl: BASE, fetchImpl: f })).disabled).toBe(false);
  });

  it("404/503/그 밖의 오류마다 안내 문구가 다르다", async () => {
    const msg = async (status: number) =>
      fetchComments("abc", { baseUrl: BASE, fetchImpl: jest.fn().mockResolvedValue(res({ message: "서버 문구" }, status)) }).catch((e) => e);
    expect(await msg(404)).toMatchObject({ message: "이 영상의 댓글은 볼 수 없어요", status: 404 });
    expect((await msg(503)).message).toContain("잠시 뒤 다시 시도");
    expect(await msg(502)).toMatchObject({ message: "댓글을 불러오지 못했어요", status: 502 });
  });

  it("형식이 틀린 응답과 네트워크 오류", async () => {
    await expect(fetchComments("abc", { baseUrl: BASE, fetchImpl: jest.fn().mockResolvedValue(res({})) })).rejects.toThrow("응답 형식이 올바르지 않아요");
    await expect(fetchComments("abc", { baseUrl: BASE, fetchImpl: jest.fn().mockRejectedValue(new Error("net")) })).rejects.toBeInstanceOf(ApiError);
  });
});

