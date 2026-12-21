import { useEffect, useRef, useState } from "react";
import { ActivityIndicator, FlatList, Modal, Pressable, StyleSheet, Text, View } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { ApiError, fetchComments, type CommentPage, type FeedComment } from "../lib/api";
import { formatCount, timeAgo } from "../lib/commentFormat";
import { colors } from "../theme";
import { Button } from "./Button";

interface Props {
  visible: boolean;
  youtubeId: string | null;
  onClose: () => void;
}

type State = { status: "loading" } | { status: "error"; message: string } | { status: "ready"; page: CommentPage };

/** 아래에서 올라오는 댓글 시트. 영상별 결과를 메모리에 두어 다시 열면 바로 보인다(서버도 캐시한다). */
export function CommentsSheet({ visible, youtubeId, onClose }: Props) {
  const insets = useSafeAreaInsets();
  const [state, setState] = useState<State>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);
  const cache = useRef(new Map<string, CommentPage>());

  useEffect(() => {
    if (!visible || !youtubeId) return;
    const hit = cache.current.get(youtubeId);
    if (hit) {
      setState({ status: "ready", page: hit });
      return;
    }
    const ac = new AbortController();
    setState({ status: "loading" });
    fetchComments(youtubeId, { signal: ac.signal })
      .then((page) => {
        cache.current.set(youtubeId, page);
        setState({ status: "ready", page });
      })
      .catch((e) => {
        if (!ac.signal.aborted) setState({ status: "error", message: e instanceof ApiError ? e.message : "댓글을 불러오지 못했어요" });
      });
    return () => ac.abort();
  }, [visible, youtubeId, attempt]);

  return (
    <Modal visible={visible} transparent animationType="slide" onRequestClose={onClose} statusBarTranslucent>
      <View style={styles.root}>
        <Pressable style={styles.backdrop} onPress={onClose} accessibilityLabel="댓글 닫기" />
        <View style={[styles.sheet, { paddingBottom: insets.bottom + 12 }]}>
          <View style={styles.titleRow}>
            <Text style={styles.title}>댓글</Text>
            <Pressable onPress={onClose} hitSlop={12} accessibilityRole="button" accessibilityLabel="닫기">
              <Text style={styles.close}>✕</Text>
            </Pressable>
          </View>
          <Body state={state} onRetry={() => setAttempt((n) => n + 1)} />
        </View>
      </View>
    </Modal>
  );
}

function Body({ state, onRetry }: { state: State; onRetry: () => void }) {
  if (state.status === "loading") {
    return (
      <View style={styles.center}>
        <ActivityIndicator color={colors.text} />
      </View>
    );
  }
  if (state.status === "error") {
    return (
      <View style={styles.center}>
        <Text style={styles.message}>{state.message}</Text>
        <Button label="다시 시도" onPress={onRetry} />
      </View>
    );
  }
  if (state.page.disabled) {
    return (
      <View style={styles.center}>
        <Text style={styles.message}>이 영상은 댓글이 꺼져 있어요</Text>
      </View>
    );
  }
  if (state.page.items.length === 0) {
    return (
      <View style={styles.center}>
        <Text style={styles.message}>아직 댓글이 없어요</Text>
      </View>
    );
  }
  return (
    <FlatList
      data={state.page.items}
      keyExtractor={(_, i) => String(i)}
      renderItem={({ item }) => <CommentRow comment={item} />}
      ItemSeparatorComponent={() => <View style={styles.separator} />}
      showsVerticalScrollIndicator={false}
    />
  );
}

function CommentRow({ comment }: { comment: FeedComment }) {
  const when = timeAgo(comment.publishedAt);
  return (
    <View style={styles.row}>
      <Text style={styles.meta} numberOfLines={1}>
        {[comment.author, when].filter(Boolean).join(" · ")}
      </Text>
      <Text style={styles.text}>{comment.text}</Text>
      {comment.likeCount > 0 ? <Text style={styles.likes}>♥ {formatCount(comment.likeCount)}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, justifyContent: "flex-end" },
  backdrop: { ...StyleSheet.absoluteFill, backgroundColor: "rgba(0,0,0,0.5)" },
  sheet: {
    height: "65%",
    backgroundColor: colors.surface,
    borderTopLeftRadius: 20,
    borderTopRightRadius: 20,
    paddingHorizontal: 20,
    paddingTop: 16,
  },
  titleRow: { flexDirection: "row", alignItems: "center", justifyContent: "space-between", marginBottom: 12 },
  title: { color: colors.text, fontSize: 17, fontWeight: "700" },
  close: { color: colors.textDim, fontSize: 18 },
  center: { flex: 1, alignItems: "center", justifyContent: "center", gap: 16 },
  message: { color: colors.textDim, fontSize: 15, textAlign: "center" },
  row: { paddingVertical: 12, gap: 4 },
  separator: { height: StyleSheet.hairlineWidth, backgroundColor: colors.surfaceBorder },
  meta: { color: colors.textDim, fontSize: 12 },
  text: { color: colors.text, fontSize: 15, lineHeight: 21 },
  likes: { color: colors.textDim, fontSize: 12 },
});
