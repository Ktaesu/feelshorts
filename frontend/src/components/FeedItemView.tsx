"use client";

import { useEffect, useRef } from "react";
import type { FeedItem } from "@/lib/api";
import { YOUTUBE_ORIGIN, commandMessage, embedUrl, listeningMessage, parseEmbedError } from "@/lib/youtube";

interface Props {
  item: FeedItem;
  index: number;
  active: boolean;
  soundOn: boolean;
  blocked: boolean;
  hasNext: boolean;
  onUnplayable: (youtubeId: string) => void;
  onNext: () => void;
}

export function FeedItemView({ item, index, active, soundOn, blocked, hasNext, onUnplayable, onNext }: Props) {
  const frame = useRef<HTMLIFrameElement>(null);
  const soundRef = useRef(soundOn);
  soundRef.current = soundOn;

  // 임베드 오류(퍼가기 금지, 삭제 등) 감지
  useEffect(() => {
    if (!active || blocked) return;
    const onMessage = (e: MessageEvent) => {
      if (e.origin !== YOUTUBE_ORIGIN || e.source !== frame.current?.contentWindow) return;
      if (parseEmbedError(e.data) !== null) onUnplayable(item.youtubeId);
    };
    window.addEventListener("message", onMessage);
    return () => window.removeEventListener("message", onMessage);
  }, [active, blocked, item.youtubeId, onUnplayable]);

  // 소리 토글은 iframe 을 다시 만들지 않고 명령으로 전달
  useEffect(() => {
    if (!active) return;
    frame.current?.contentWindow?.postMessage(commandMessage(soundOn ? "unMute" : "mute"), YOUTUBE_ORIGIN);
  }, [active, soundOn]);

  const meta = [item.channel, item.format].filter(Boolean).join(" · ");

  return (
    <section className="feed-item" data-index={index} aria-label={item.title}>
      <div className="player">
        {active && !blocked ? (
          <iframe
            ref={frame}
            title={item.title}
            src={embedUrl(item.youtubeId, !soundRef.current)}
            allow="autoplay; encrypted-media; picture-in-picture; fullscreen"
            allowFullScreen
            referrerPolicy="strict-origin-when-cross-origin"
            onLoad={() => frame.current?.contentWindow?.postMessage(listeningMessage(), YOUTUBE_ORIGIN)}
          />
        ) : (
          <div className="player-placeholder">
            {blocked && (
              <>
                <p className="notice-title">이 영상은 여기서 재생할 수 없어요</p>
                {hasNext ? <p className="notice-body">다음 영상으로 넘어가요…</p> : <p className="notice-body">마지막 영상이에요.</p>}
                {hasNext && (
                  <button type="button" className="btn" onClick={onNext}>
                    바로 다음 영상
                  </button>
                )}
              </>
            )}
          </div>
        )}
      </div>
      <div className="caption">
        <p className="caption-title">{item.title}</p>
        {meta && <p className="caption-meta">{meta}</p>}
        {hasNext && !blocked && active && (
          <button type="button" className="next" onClick={onNext} aria-label="다음 영상">
            ↓
          </button>
        )}
      </div>
    </section>
  );
}
