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

/** 페이지 스크립트를 가짜 window/YT 로 실행해 동작을 확인한다. */
function runPage(startMuted: boolean) {
  const script = /<script>([\s\S]*?)<\/script>/.exec(buildPlayerHtml("ydLxvb41A4s", startMuted))?.[1] ?? "";
  const posted: string[] = [];
  const timers: { ms: number; fn: () => void }[] = [];
  const calls: string[] = [];
  let state = 5;
  let events: Record<string, (e?: any) => void> = {};
  const target = {
    mute: () => calls.push("mute"),
    unMute: () => calls.push("unMute"),
    setVolume: () => {},
    playVideo: () => calls.push("play"),
    pauseVideo: () => {
      calls.push("pause");
      state = 2;
    },
    getPlayerState: () => state,
  };
  const win: any = { ReactNativeWebView: { postMessage: (m: string) => posted.push(m) }, addEventListener: () => {} };
  const YT = {
    Player: function (_id: string, opts: { events: Record<string, (e?: any) => void> }) {
      events = opts.events;
      return target;
    },
  };
  const api = new Function(
    "window", "document", "location", "navigator", "YT", "setTimeout", "console",
    script + ";return {onApiReady:onYouTubeIframeAPIReady,apiFail:apiFail};",
  )(win, { referrer: "" }, { href: "", origin: "" }, { userAgent: "" }, YT, (fn: () => void, ms: number) => timers.push({ ms, fn }), { error: () => {} });
  const types = () => posted.map((m) => JSON.parse(m).type as string);
  return { api, win, timers, calls, types, events: () => events, target };
}

describe("페이지 동작 (가짜 YT 로 실행)", () => {
  it("소리 켠 시작에서 자동재생이 안 되면 음소거로 재생하고 forcedMute 를 보낸다", () => {
    const t = runPage(false);
    t.api.onApiReady();
    t.events().onReady({ target: t.target });
    t.timers.find((x) => x.ms === 2500)!.fn();
    expect(t.calls).toEqual(["play", "mute", "play"]);
    expect(t.types()).toContain("forcedMute");
  });
  it("2.5초 안에 사용자가 일시정지하면 대체 재생으로 다시 재생하지 않는다", () => {
    const t = runPage(false);
    t.api.onApiReady();
    t.events().onReady({ target: t.target });
    t.win.cmd("pause");
    t.timers.find((x) => x.ms === 2500)!.fn();
    expect(t.calls).toEqual(["play", "pause"]);
    expect(t.types()).not.toContain("forcedMute");
  });
  it("일시정지 중 자동재생 차단 알림이 와도 재생하지 않고 음소거만 한다", () => {
    const t = runPage(false);
    t.api.onApiReady();
    t.win.cmd("pause");
    t.events().onAutoplayBlocked();
    expect(t.calls).toEqual(["pause", "mute"]);
  });
  it("IFrame API 를 15초 안에 못 받으면 apiError 를 한 번만 보낸다", () => {
    const t = runPage(true);
    t.timers.find((x) => x.ms === 15000)!.fn();
    t.api.apiFail("again");
    expect(t.types().filter((x) => x === "apiError")).toHaveLength(1);
  });
  it("IFrame API 가 준비되면 15초 타이머는 오류를 보내지 않는다", () => {
    const t = runPage(true);
    t.api.onApiReady();
    t.timers.find((x) => x.ms === 15000)!.fn();
    expect(t.types()).not.toContain("apiError");
  });
  it("apiError 메시지를 해석한다", () => {
    expect(parsePlayerMessage('{"type":"apiError"}')).toEqual({ type: "apiError" });
  });
});
