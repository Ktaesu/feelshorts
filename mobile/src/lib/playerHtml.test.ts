import { buildPlayerHtml, parsePlayerMessage } from "./playerHtml";

describe("buildPlayerHtml", () => {
  it("영상 ID 를 넣고 음소거 자동재생으로 시작한다", () => {
    const html = buildPlayerHtml("ydLxvb41A4s");
    expect(html).toContain('videoId:"ydLxvb41A4s"');
    expect(html).toContain("autoplay:1,mute:1");
  });
  it("ID 형식이 아니면 거부한다 (스크립트 주입 방지)", () => {
    expect(() => buildPlayerHtml('x"};alert(1);//')).toThrow();
    expect(() => buildPlayerHtml("")).toThrow();
  });
});

describe("parsePlayerMessage", () => {
  it("ready/state/error 를 해석한다", () => {
    expect(parsePlayerMessage('{"type":"ready"}')).toEqual({ type: "ready" });
    expect(parsePlayerMessage('{"type":"state","data":1}')).toEqual({ type: "state", data: 1 });
    expect(parsePlayerMessage('{"type":"error","data":101}')).toEqual({ type: "error", data: 101 });
  });
  it("잘못된 입력은 null", () => {
    expect(parsePlayerMessage("not json")).toBeNull();
    expect(parsePlayerMessage('{"type":"error"}')).toBeNull();
    expect(parsePlayerMessage('{"type":"x"}')).toBeNull();
  });
});
