export const YOUTUBE_ORIGIN = "https://www.youtube.com";

export function embedUrl(youtubeId: string, muted: boolean): string {
  const p = new URLSearchParams({
    autoplay: "1",
    mute: muted ? "1" : "0",
    controls: "1",
    playsinline: "1",
    rel: "0",
    loop: "1",
    playlist: youtubeId, // loop 에 필요
    enablejsapi: "1",
    origin: typeof window === "undefined" ? "" : window.location.origin,
  });
  return `${YOUTUBE_ORIGIN}/embed/${encodeURIComponent(youtubeId)}?${p}`;
}

/** 임베드 iframe 이 postMessage 로 보내는 오류(onError)면 오류 코드를, 아니면 null. 2·5·100·101·150 모두 재생 불가로 본다. */
export function parseEmbedError(data: unknown): number | null {
  let msg: unknown = data;
  if (typeof data === "string") {
    try {
      msg = JSON.parse(data);
    } catch {
      return null;
    }
  }
  if (!msg || typeof msg !== "object") return null;
  const m = msg as { event?: unknown; info?: unknown };
  if (m.event !== "onError") return null;
  return typeof m.info === "number" ? m.info : -1;
}

/** iframe 에 "listening" 을 보내야 YouTube 가 상태·오류 이벤트를 돌려준다. */
export function listeningMessage(): string {
  return JSON.stringify({ event: "listening", id: 1, channel: "widget" });
}

export function commandMessage(func: "unMute" | "mute" | "playVideo" | "pauseVideo"): string {
  return JSON.stringify({ event: "command", func, args: [] });
}
