import { APP_ID, buildPlayerHtml, isAllowedPlayerUrl, parsePlayerMessage, PLAYER_BASE_URL, PLAYER_ORIGIN } from "./playerHtml";

describe("buildPlayerHtml", () => {
  it("영상 ID 를 넣고 음소거 자동재생으로 시작한다", () => {
    const html = buildPlayerHtml("ydLxvb41A4s");
    expect(html).toContain('videoId:"ydLxvb41A4s"');
    expect(html).toContain("autoplay:1,mute:1");
    expect(html).toContain("playsinline:1");
  });
  it("ID 형식이 아니면 거부한다 (스크립트 주입 방지)", () => {
    expect(() => buildPlayerHtml('x"};alert(1);//')).toThrow();
    expect(() => buildPlayerHtml("")).toThrow();
  });
  it("앱 ID 로 클라이언트를 식별한다 (YouTube 를 사칭하지 않는다)", () => {
    expect(PLAYER_ORIGIN).toBe(`https://${APP_ID}`);
    expect(PLAYER_BASE_URL).toBe(`${PLAYER_ORIGIN}/`);
    expect(PLAYER_BASE_URL).not.toContain("youtube");
    const html = buildPlayerHtml("ydLxvb41A4s");
    // origin 플레이어 변수는 페이지 origin(baseUrl 의 origin)과 정확히 같아야 postMessage 가 통한다.
    expect(html).toContain(`origin:${JSON.stringify(PLAYER_ORIGIN)}`);
    expect(html).toContain(`widget_referrer:${JSON.stringify(PLAYER_BASE_URL)}`);
    expect(html).toContain('content="strict-origin-when-cross-origin"');
  });
  it("페이지 스크립트가 문법 오류 없이 해석된다", () => {
    const html = buildPlayerHtml("ydLxvb41A4s");
    const script = /<script>([\s\S]*?)<\/script>/.exec(html)?.[1] ?? "";
    expect(script).toContain("onYouTubeIframeAPIReady");
    expect(() => new Function(script)).not.toThrow();
  });
  it("진단용 로그와 오류 코드를 RN 으로 보낸다", () => {
    const html = buildPlayerHtml("ydLxvb41A4s");
    expect(html).toContain("window.onerror");
    expect(html).toContain("onAutoplayBlocked");
    expect(html).toContain("post({type:'error',data:Number(e.data)})");
  });
});

describe("parsePlayerMessage", () => {
  it("ready/state/error/log 를 해석한다", () => {
    expect(parsePlayerMessage('{"type":"ready"}')).toEqual({ type: "ready" });
    expect(parsePlayerMessage('{"type":"state","data":1}')).toEqual({ type: "state", data: 1 });
    expect(parsePlayerMessage('{"type":"error","data":153}')).toEqual({ type: "error", data: 153 });
    expect(parsePlayerMessage('{"type":"log","data":"hi"}')).toEqual({ type: "log", data: "hi" });
  });
  it("잘못된 입력은 null", () => {
    expect(parsePlayerMessage("not json")).toBeNull();
    expect(parsePlayerMessage('{"type":"error"}')).toBeNull();
    expect(parsePlayerMessage('{"type":"log","data":1}')).toBeNull();
    expect(parsePlayerMessage('{"type":"x"}')).toBeNull();
    expect(parsePlayerMessage("null")).toBeNull();
  });
});

describe("isAllowedPlayerUrl", () => {
  it.each([
    "about:blank",
    "about:srcdoc",
    PLAYER_BASE_URL,
    "https://www.youtube.com/embed/ydLxvb41A4s?enablejsapi=1&origin=https%3A%2F%2Fcom.feelshorts.app",
    "https://www.youtube-nocookie.com/embed/ydLxvb41A4s",
    "https://m.youtube.com/",
    "https://accounts.google.com/o/oauth2/iframe",
    "https://googleads.g.doubleclick.net/pagead/id",
    "https://static.doubleclick.net/instream/ad_status.js",
    "https://i.ytimg.com/vi/x/hqdefault.jpg",
  ])("허용: %s", (url) => {
    expect(isAllowedPlayerUrl(url)).toBe(true);
  });
  it.each([
    "intent://watch?v=x#Intent;scheme=vnd.youtube;end",
    "vnd.youtube:ydLxvb41A4s",
    "market://details?id=com.google.android.youtube",
    "http://www.youtube.com/embed/x",
    "https://evil.example.com/",
    "https://youtube.com.evil.example/",
    "https://notyoutube.com/",
    "https://www.youtube.com@evil.example/",
  ])("차단: %s", (url) => {
    expect(isAllowedPlayerUrl(url)).toBe(false);
  });
});

describe("소리 켠 시작", () => {
  it("startMuted=false 면 mute 0 으로 시작하고 음소거 대체 경로가 있다", () => {
    const html = buildPlayerHtml("ydLxvb41A4s", false);
    expect(html).toContain("autoplay:1,mute:0");
    expect(html).toContain("forceMute");
    expect(parsePlayerMessage('{"type":"forcedMute"}')).toEqual({ type: "forcedMute" });
  });
  it("기본값은 음소거 시작", () => {
    expect(buildPlayerHtml("ydLxvb41A4s")).toContain("autoplay:1,mute:1");
  });
});
