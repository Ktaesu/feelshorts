import { useCallback, useEffect, useMemo, useReducer, useRef, useState } from "react";
import { ActivityIndicator, BackHandler, FlatList, Pressable, StyleSheet, Text, View, type LayoutChangeEvent } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { Button } from "../components/Button";
import { FeedItemView } from "../components/FeedItemView";
import { Notice } from "../components/Notice";
import { PAGE_SIZE } from "../config";
import { pickActiveIndex, type ViewableLike } from "../lib/activeIndex";
import { ApiError, fetchFeed, type FeedItem } from "../lib/api";
import { feedReducer, initialFeedState, shouldLoadMore } from "../lib/feedState";
import type { RoleId } from "../lib/roles";
import { colors } from "../theme";

const SKIP_DELAY_MS = 1200;
const VIEWABILITY = { itemVisiblePercentThreshold: 60 } as const;

type Row = { kind: "video"; item: FeedItem } | { kind: "end" };

function messageOf(e: unknown): string {
  return e instanceof ApiError ? e.message : "영상을 불러오지 못했어요";
}

export function FeedScreen({ role, onBack }: { role: RoleId; onBack: () => void }) {
  const insets = useSafeAreaInsets();
  const [state, dispatch] = useReducer(feedReducer, initialFeedState);
  const [activeIndex, setActiveIndex] = useState(0);
  const [blocked, setBlocked] = useState<ReadonlyMap<string, string>>(new Map());
  const [soundOn, setSoundOn] = useState(true);
  const [attempt, setAttempt] = useState(0);
  const [size, setSize] = useState<{ width: number; height: number } | null>(null);
  const list = useRef<FlatList<Row>>(null);
  const controller = useRef<AbortController | null>(null);
  const activeRef = useRef(0);

  // 안드로이드 뒤로가기는 감정 선택으로 돌아간다.
  useEffect(() => {
    const sub = BackHandler.addEventListener("hardwareBackPress", () => {
      onBack();
      return true;
    });
    return () => sub.remove();
  }, [onBack]);

  // 첫 페이지 (역할이 바뀌거나 다시 시도하면 처음부터)
  useEffect(() => {
    const ac = new AbortController();
    controller.current = ac;
    dispatch({ type: "reset" });
    activeRef.current = 0;
    setActiveIndex(0);
    setBlocked(new Map());
    fetchFeed(role, { size: PAGE_SIZE, signal: ac.signal })
      .then((page) => dispatch({ type: "firstLoaded", page }))
      .catch((e) => {
        if (!ac.signal.aborted) dispatch({ type: "firstFailed", message: messageOf(e) });
      });
    return () => ac.abort();
  }, [role, attempt]);

  const loadMore = useCallback(() => {
    const ac = controller.current;
    if (!ac || !state.nextCursor) return;
    dispatch({ type: "moreStarted" });
    fetchFeed(role, { size: PAGE_SIZE, cursor: state.nextCursor, signal: ac.signal })
      .then((page) => dispatch({ type: "moreLoaded", page }))
      .catch((e) => {
        if (!ac.signal.aborted) dispatch({ type: "moreFailed", message: messageOf(e) });
      });
  }, [role, state.nextCursor]);

  useEffect(() => {
    if (shouldLoadMore(state, activeIndex)) loadMore();
  }, [state, activeIndex, loadMore]);

  const rows = useMemo<Row[]>(() => [...state.items.map((item) => ({ kind: "video", item }) as Row), { kind: "end" }], [state.items]);
  const count = state.items.length;

  const scrollToIndex = useCallback((index: number) => {
    list.current?.scrollToIndex({ index, animated: true });
  }, []);

  // onViewableItemsChanged 는 FlatList 가 마운트된 뒤 바뀌면 안 되므로 ref 로 최신 상태를 읽는다.
  const onViewableItemsChanged = useRef(({ viewableItems }: { viewableItems: ViewableLike[] }) => {
    const next = pickActiveIndex(viewableItems, activeRef.current);
    if (next !== activeRef.current) {
      activeRef.current = next;
      setActiveIndex(next);
    }
  }).current;

  // 임베드 불가 영상은 잠깐 안내하고 다음으로 넘어간다
  const current = state.items[activeIndex];
  const currentMessage = current ? (blocked.get(current.youtubeId) ?? null) : null;
  useEffect(() => {
    if (currentMessage === null) return;
    const t = setTimeout(() => scrollToIndex(activeIndex + 1), SKIP_DELAY_MS);
    return () => clearTimeout(t);
  }, [currentMessage, activeIndex, scrollToIndex]);

  const forceMute = useCallback(() => setSoundOn(false), []);
  const markBlocked = useCallback((id: string, message: string) => setBlocked((m) => new Map(m).set(id, message)), []);

  const onLayout = useCallback((e: LayoutChangeEvent) => {
    const { width, height } = e.nativeEvent.layout;
    setSize((s) => (s && s.width === width && s.height === height ? s : { width, height }));
  }, []);

  const renderItem = useCallback(
    ({ item: row, index }: { item: Row; index: number }) => {
      if (!size) return null;
      if (row.kind === "end") {
        return (
          <View style={{ width: size.width, height: size.height }}>
            {state.moreError ? (
              <Notice title={state.moreError}>
                <Button label="다시 시도" onPress={loadMore} />
              </Notice>
            ) : state.nextCursor ? (
              <Notice title="더 불러오는 중…">
                <ActivityIndicator color={colors.text} />
              </Notice>
            ) : (
              <Notice title="여기까지예요" body="준비된 영상을 모두 봤어요.">
                <Button label="다른 감정 고르기" onPress={onBack} />
              </Notice>
            )}
          </View>
        );
      }
      return (
        <FeedItemView
          item={row.item}
          width={size.width}
          height={size.height}
          active={index === activeIndex}
          soundOn={soundOn}
          blockedMessage={blocked.get(row.item.youtubeId) ?? null}
          hasNext={index + 1 <= count}
          onUnplayable={markBlocked}
          onNext={() => scrollToIndex(index + 1)}
          onForcedMute={forceMute}
        />
      );
    },
    [size, state.moreError, state.nextCursor, loadMore, onBack, activeIndex, soundOn, blocked, count, markBlocked, forceMute, scrollToIndex],
  );

  return (
    <View style={styles.root} onLayout={onLayout}>
      {state.status === "loading" && (
        <Notice title="불러오는 중…">
          <ActivityIndicator color={colors.text} />
        </Notice>
      )}
      {state.status === "error" && (
        <Notice title={state.error ?? "영상을 불러오지 못했어요"}>
          <Button label="다시 시도" onPress={() => setAttempt((n) => n + 1)} />
          <Button label="다른 감정 고르기" onPress={onBack} accent={colors.surfaceBorder} labelColor={colors.text} />
        </Notice>
      )}
      {state.status === "empty" && (
        <Notice title="아직 준비된 영상이 없어요" body={`‘${role}’ 영상은 검수가 끝나는 대로 채워져요.`}>
          <Button label="다른 감정 고르기" onPress={onBack} />
        </Notice>
      )}

      {state.status === "ready" && size && (
        <FlatList
          ref={list}
          data={rows}
          keyExtractor={(row) => (row.kind === "end" ? "__end" : row.item.youtubeId)}
          renderItem={renderItem}
          extraData={{ activeIndex, soundOn, blocked, moreError: state.moreError, nextCursor: state.nextCursor }}
          pagingEnabled
          showsVerticalScrollIndicator={false}
          decelerationRate="fast"
          getItemLayout={(_, index) => ({ length: size.height, offset: size.height * index, index })}
          viewabilityConfig={VIEWABILITY}
          onViewableItemsChanged={onViewableItemsChanged}
          windowSize={3}
          initialNumToRender={1}
          maxToRenderPerBatch={2}
          removeClippedSubviews
          overScrollMode="never"
        />
      )}

      <View style={[styles.header, { paddingTop: insets.top + 8 }]} pointerEvents="box-none">
        <Pressable accessibilityRole="button" accessibilityLabel="감정 다시 고르기" onPress={onBack} style={styles.chip} hitSlop={8}>
          <Text style={styles.chipText}>← 감정</Text>
        </Pressable>
        <Text style={styles.role}>{role}</Text>
        <Pressable
          accessibilityRole="button"
          accessibilityState={{ selected: soundOn }}
          onPress={() => setSoundOn((v) => !v)}
          style={styles.chip}
          hitSlop={8}
        >
          <Text style={styles.chipText}>{soundOn ? "소리 끄기" : "소리 켜기"}</Text>
        </Pressable>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },
  header: {
    position: "absolute",
    top: 0,
    left: 0,
    right: 0,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingHorizontal: 16,
    paddingBottom: 8,
  },
  chip: { backgroundColor: colors.scrim, paddingHorizontal: 14, paddingVertical: 8, borderRadius: 999 },
  chipText: { color: colors.text, fontSize: 14, fontWeight: "600" },
  role: { color: colors.text, fontSize: 15, fontWeight: "700", textShadowColor: "rgba(0,0,0,0.6)", textShadowRadius: 6 },
});
