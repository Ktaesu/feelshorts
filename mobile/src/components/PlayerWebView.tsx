import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { StyleSheet } from "react-native";
import { WebView, type WebViewMessageEvent } from "react-native-webview";
import { buildPlayerHtml, isAllowedPlayerUrl, parsePlayerMessage, PLAYER_BASE_URL } from "../lib/playerHtml";

interface Props {
  youtubeId: string;
  width: number;
  height: number;
  playing: boolean;
  muted: boolean;
  onError: (code: number) => void;
  /** 소리를 켠 자동재생이 막혀 음소거로 바뀌었을 때 */
  onForcedMute?: () => void;
  /** 플레이어를 띄우지 못했을 때(스크립트 로드 실패, WebView 렌더러 종료 등) */
  onFailed?: (message: string) => void;
}

/** 영역 전체를 채우는 YouTube 플레이어. 마운트되면 자동재생을 시작한다(소리를 켠 상태가 막히면 음소거로 대체). */
export function PlayerWebView({ youtubeId, width, height, playing, muted, onError, onForcedMute, onFailed }: Props) {
  const web = useRef<WebView<object>>(null);
  const [ready, setReady] = useState(false);
  // 시작 음소거 여부는 마운트 시점 값만 쓴다 (이후 변경은 명령으로 보낸다).
  const startMuted = useRef(muted).current;
  const source = useMemo(() => ({ html: buildPlayerHtml(youtubeId, startMuted), baseUrl: PLAYER_BASE_URL }), [youtubeId, startMuted]);

  const send = useCallback((cmd: "play" | "pause" | "mute" | "unmute") => {
    web.current?.injectJavaScript(`window.cmd && window.cmd(${JSON.stringify(cmd)}); true;`);
  }, []);

  // 준비된 뒤의 변경만 명령으로 보낸다 (준비 전 명령은 사라진다). 시작은 페이지가 자동재생·음소거로 한다.
  useEffect(() => {
    if (ready) send(muted ? "mute" : "unmute");
  }, [ready, muted, send]);
  useEffect(() => {
    if (ready) send(playing ? "play" : "pause");
  }, [ready, playing, send]);

  const onMessage = useCallback(
    (e: WebViewMessageEvent) => {
      const m = parsePlayerMessage(e.nativeEvent.data);
      if (!m) return;
      if (m.type === "ready") setReady(true);
      else if (m.type === "error") onError(m.data);
      else if (m.type === "forcedMute") onForcedMute?.();
      else if (m.type === "apiError") onFailed?.("플레이어를 불러오지 못했어요");
      else if (m.type === "log" && __DEV__) console.log(`[player ${youtubeId}] ${m.data}`);
    },
    [onError, onForcedMute, onFailed, youtubeId],
  );

  // Android 는 iframe 내비게이션에도 이 콜백을 부를 수 있고 프레임을 구분할 수 없으므로, YouTube/Google 계열은 모두 허용한다.
  const onShouldStart = useCallback(
    (r: { url: string }) => {
      const ok = isAllowedPlayerUrl(r.url);
      if (!ok && __DEV__) console.log(`[player ${youtubeId}] blocked navigation ${r.url}`);
      return ok;
    },
    [youtubeId],
  );

  return (
    <WebView<object>
      ref={web}
      style={[styles.web, { width, height }]}
      source={source}
      originWhitelist={["*"]}
      onMessage={onMessage}
      javaScriptEnabled
      domStorageEnabled
      allowsInlineMediaPlayback
      mediaPlaybackRequiresUserAction={false}
      scrollEnabled={false}
      bounces={false}
      overScrollMode="never"
      setSupportMultipleWindows={false}
      onShouldStartLoadWithRequest={onShouldStart}
      onError={(e) => console.warn(`[player ${youtubeId}] load error`, e.nativeEvent.code, e.nativeEvent.description, e.nativeEvent.url)}
      onHttpError={(e) => console.warn(`[player ${youtubeId}] http error`, e.nativeEvent.statusCode, e.nativeEvent.url)}
      onRenderProcessGone={(e) => {
        console.warn(`[player ${youtubeId}] render process gone`, e.nativeEvent.didCrash);
        // 종료된 WebView 는 쓸 수 없으므로 이 영상을 재생 불가로 처리해 다음 영상으로 넘어간다.
        onFailed?.("플레이어가 중단됐어요");
      }}
    />
  );
}

const styles = StyleSheet.create({ web: { backgroundColor: "#000" } });
