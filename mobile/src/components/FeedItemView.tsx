import { useCallback, useEffect, useState } from "react";
import { Pressable, StyleSheet, Text, View } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import type { FeedItem } from "../lib/api";
import { interpretEmbedError } from "../lib/embedError";
import { colors } from "../theme";
import { Button } from "./Button";
import { PlayerWebView } from "./PlayerWebView";

interface Props {
  item: FeedItem;
  width: number;
  height: number;
  active: boolean;
  soundOn: boolean;
  blockedMessage: string | null;
  hasNext: boolean;
  onUnplayable: (youtubeId: string, message: string) => void;
  onNext: () => void;
  onForcedMute: () => void;
}

/** 활성일 때만 플레이어를 마운트한다. 비활성이 되면 언마운트되어 재생이 멈춘다. */
export function FeedItemView({ item, width, height, active, soundOn, blockedMessage, hasNext, onUnplayable, onNext, onForcedMute }: Props) {
  const insets = useSafeAreaInsets();
  const [playing, setPlaying] = useState(true);

  useEffect(() => {
    if (active) setPlaying(true);
  }, [active]);

  const onError = useCallback(
    (code: number) => onUnplayable(item.youtubeId, `${interpretEmbedError(code).message} (오류 ${code})`),
    [item.youtubeId, onUnplayable],
  );

  const onFailed = useCallback((message: string) => onUnplayable(item.youtubeId, message), [item.youtubeId, onUnplayable]);

  const meta = [item.channel, item.format].filter(Boolean).join(" · ");
  const showPlayer = active && blockedMessage === null;

  return (
    <View style={{ width, height, backgroundColor: "#000" }}>
      {showPlayer ? (
        <>
          <PlayerWebView youtubeId={item.youtubeId} width={width} height={height} playing={playing} muted={!soundOn} onError={onError} onForcedMute={onForcedMute} onFailed={onFailed} />
          {/* 웹뷰가 터치를 가로채면 세로 스와이프가 FlatList 로 전달되지 않으므로 투명 레이어가 터치를 받고, 탭하면 일시정지/재생한다. */}
          <Pressable
            style={StyleSheet.absoluteFill}
            onPress={() => setPlaying((p) => !p)}
            accessibilityRole="button"
            accessibilityLabel={playing ? "일시정지" : "재생"}
          />
          {!playing && (
            <View style={styles.pauseBadge} pointerEvents="none">
              <Text style={styles.pauseText}>▶</Text>
            </View>
          )}
        </>
      ) : blockedMessage !== null ? (
        <View style={styles.blocked}>
          <Text style={styles.blockedTitle}>{blockedMessage}</Text>
          <Text style={styles.blockedBody}>{hasNext ? "다음 영상으로 넘어가요…" : "마지막 영상이에요."}</Text>
          {hasNext && <Button label="바로 다음 영상" onPress={onNext} />}
        </View>
      ) : null}

      <View style={[styles.caption, { paddingBottom: insets.bottom + 28 }]} pointerEvents="none">
        <Text style={styles.title} numberOfLines={2}>
          {item.title}
        </Text>
        {meta ? (
          <Text style={styles.meta} numberOfLines={1}>
            {meta}
          </Text>
        ) : null}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  pauseBadge: { ...StyleSheet.absoluteFill, alignItems: "center", justifyContent: "center" },
  pauseText: { color: colors.text, fontSize: 64, opacity: 0.85 },
  blocked: { ...StyleSheet.absoluteFill, alignItems: "center", justifyContent: "center", padding: 32, gap: 12 },
  blockedTitle: { color: colors.text, fontSize: 18, fontWeight: "700", textAlign: "center" },
  blockedBody: { color: colors.textDim, fontSize: 14, textAlign: "center", marginBottom: 12 },
  caption: {
    position: "absolute",
    left: 0,
    right: 0,
    bottom: 0,
    paddingHorizontal: 20,
    paddingTop: 48,
    backgroundColor: "rgba(0,0,0,0.35)",
  },
  title: { color: colors.text, fontSize: 17, fontWeight: "700", lineHeight: 24 },
  meta: { color: colors.textDim, fontSize: 13, marginTop: 4 },
});
