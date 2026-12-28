"use client";

import Link from "next/link";
import { useCallback, useEffect, useReducer, useRef, useState } from "react";
import { ApiError, fetchFeed } from "@/lib/api";
import { feedReducer, initialFeedState, shouldLoadMore } from "@/lib/feedState";
import { FeedItemView } from "./FeedItemView";

const PAGE_SIZE = 10;
const SKIP_DELAY_MS = 1200;

function messageOf(e: unknown): string {
  return e instanceof ApiError ? e.message : "영상을 불러오지 못했어요";
}

export function Feed({ role }: { role: string }) {
  const [state, dispatch] = useReducer(feedReducer, initialFeedState);
  const [activeIndex, setActiveIndex] = useState(0);
  const [blocked, setBlocked] = useState<ReadonlySet<string>>(new Set());
  const [soundOn, setSoundOn] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const scroller = useRef<HTMLDivElement>(null);
  const controller = useRef<AbortController | null>(null);

  // 첫 페이지 (역할이 바뀌거나 다시 시도하면 처음부터)
  useEffect(() => {
    const ac = new AbortController();
    controller.current = ac;
    dispatch({ type: "reset" });
    setActiveIndex(0);
    setBlocked(new Set());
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

  const scrollToIndex = useCallback((index: number) => {
    const el = scroller.current;
    if (el) el.scrollTo({ top: index * el.clientHeight, behavior: "smooth" });
  }, []);

  // 현재 화면에 보이는 영상 = 재생 대상
  const count = state.items.length;
  useEffect(() => {
    const root = scroller.current;
    if (!root) return;
    const io = new IntersectionObserver(
      (entries) => {
        for (const e of entries) {
          if (e.isIntersecting) setActiveIndex(Number((e.target as HTMLElement).dataset.index));
        }
      },
      { root, threshold: 0.6 },
    );
    root.querySelectorAll("[data-index]").forEach((n) => io.observe(n));
    return () => io.disconnect();
  }, [count]);

  // 키보드로 넘기기
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "ArrowDown" || e.key === "j") {
        e.preventDefault();
        scrollToIndex(Math.min(activeIndex + 1, count - 1));
      } else if (e.key === "ArrowUp" || e.key === "k") {
        e.preventDefault();
        scrollToIndex(Math.max(activeIndex - 1, 0));
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [activeIndex, count, scrollToIndex]);

  // 임베드 불가 영상은 잠깐 안내하고 다음으로 넘어간다
  const current = state.items[activeIndex];
  const currentBlocked = current ? blocked.has(current.youtubeId) : false;
  const hasNext = activeIndex + 1 < count;
  useEffect(() => {
    if (!currentBlocked || !hasNext) return;
    const t = setTimeout(() => scrollToIndex(activeIndex + 1), SKIP_DELAY_MS);
    return () => clearTimeout(t);
  }, [currentBlocked, hasNext, activeIndex, scrollToIndex]);

  const markBlocked = useCallback((id: string) => setBlocked((s) => new Set(s).add(id)), []);

  return (
    <main className="feed-root">
      <header className="feed-header">
        <Link href="/" className="chip" aria-label="감정 다시 고르기">
          ← 감정
        </Link>
        <span className="feed-role">{role}</span>
        <button type="button" className="chip" onClick={() => setSoundOn((v) => !v)} aria-pressed={soundOn}>
          {soundOn ? "소리 끄기" : "소리 켜기"}
        </button>
      </header>

      {state.status === "loading" && <Notice title="불러오는 중…" />}
      {state.status === "error" && (
        <Notice title={state.error ?? "영상을 불러오지 못했어요"}>
          <button type="button" className="btn" onClick={() => setAttempt((n) => n + 1)}>
            다시 시도
          </button>
        </Notice>
      )}
      {state.status === "empty" && (
        <Notice title="아직 준비된 영상이 없어요" body={`‘${role}’ 영상은 검수가 끝나는 대로 채워져요.`}>
          <Link href="/" className="btn">
            다른 감정 고르기
          </Link>
        </Notice>
      )}

      {state.status === "ready" && (
        <div className="feed-scroller" ref={scroller}>
          {state.items.map((item, i) => (
            <FeedItemView
              key={item.youtubeId}
              item={item}
              index={i}
              active={i === activeIndex}
              soundOn={soundOn}
              blocked={blocked.has(item.youtubeId)}
              hasNext={i + 1 < count}
              onUnplayable={markBlocked}
              onNext={() => scrollToIndex(i + 1)}
            />
          ))}
          <section className="feed-item feed-end" data-index={count}>
            {state.moreError ? (
              <Notice title={state.moreError}>
                <button type="button" className="btn" onClick={loadMore}>
                  다시 시도
                </button>
              </Notice>
            ) : state.nextCursor ? (
              <Notice title="더 불러오는 중…" />
            ) : (
              <Notice title="여기까지예요" body="준비된 영상을 모두 봤어요.">
                <Link href="/" className="btn">
                  다른 감정 고르기
                </Link>
              </Notice>
            )}
          </section>
        </div>
      )}
    </main>
  );
}

function Notice({ title, body, children }: { title: string; body?: string; children?: React.ReactNode }) {
  return (
    <div className="notice" role="status">
      <p className="notice-title">{title}</p>
      {body && <p className="notice-body">{body}</p>}
      {children}
    </div>
  );
}
