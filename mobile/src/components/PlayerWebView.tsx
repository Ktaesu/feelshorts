import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { StyleSheet } from "react-native";
import { WebView, type WebViewMessageEvent } from "react-native-webview";
import { buildPlayerHtml, parsePlayerMessage, PLAYER_BASE_URL } from "../lib/playerHtml";

interface Props {
  youtubeId: string;
  width: number;
  height: number;
  playing: boolean;
  muted: boolean;
  onError: (code: number) => void;
}

/** 영역 전체를 채우는 YouTube 플레이어. 마운트되면 음소거로 자동재생을 시작한다. */
export function PlayerWebView({ youtubeId, width, height, playing, muted, onError }: Props) {
  const web = useRef<WebView<object>>(null);
  const [ready, setReady] = useState(false);
  const source = useMemo(() => ({ html: buildPlayerHtml(youtubeId), baseUrl: PLAYER_BASE_URL }), [youtubeId]);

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
    },
    [onError],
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
      onShouldStartLoadWithRequest={(r) => r.url === "about:blank" || r.url.startsWith(PLAYER_BASE_URL) || r.url.startsWith("https://www.youtube-nocookie.com") || r.url.startsWith("https://www.google.com") || r.url.startsWith("https://googleads.g.doubleclick.net")}
    />
  );
}

const styles = StyleSheet.create({ web: { backgroundColor: "#000" } });
