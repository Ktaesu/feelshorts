import { describe, expect, it } from "vitest";
import { embedUrl, parseEmbedError } from "./youtube";

describe("youtube", () => {
  it("embedUrl 은 youtube.com 임베드이고 자동재생·반복·JS API 를 켠다", () => {
    const u = new URL(embedUrl("abc123", true));
    expect(u.origin + u.pathname).toBe("https://www.youtube.com/embed/abc123");
    expect(u.searchParams.get("autoplay")).toBe("1");
    expect(u.searchParams.get("mute")).toBe("1");
    expect(u.searchParams.get("playlist")).toBe("abc123");
    expect(u.searchParams.get("enablejsapi")).toBe("1");
    expect(new URL(embedUrl("abc123", false)).searchParams.get("mute")).toBe("0");
  });
  it("onError 메시지에서 오류 코드를 뽑는다 (문자열·객체 모두)", () => {
    expect(parseEmbedError(JSON.stringify({ event: "onError", info: 150 }))).toBe(150);
    expect(parseEmbedError({ event: "onError", info: 101 })).toBe(101);
  });
  it("다른 이벤트나 잘못된 데이터는 null", () => {
    expect(parseEmbedError(JSON.stringify({ event: "onReady" }))).toBeNull();
    expect(parseEmbedError("not json")).toBeNull();
    expect(parseEmbedError(null)).toBeNull();
    expect(parseEmbedError(42)).toBeNull();
  });
});
