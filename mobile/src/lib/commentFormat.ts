/** 좋아요 수 표시: 999 이하는 그대로, 1천 이상은 "1.2천", 1만 이상은 "1.2만", 1억 이상은 "1.2억". */
export function formatCount(n: number): string {
  if (!Number.isFinite(n) || n < 0) return "0";
  const trim = (v: number) => (Math.round(v * 10) / 10).toString().replace(/\.0$/, "");
  if (n >= 100_000_000) return `${trim(n / 100_000_000)}억`;
  if (n >= 10_000) return `${trim(n / 10_000)}만`;
  if (n >= 1_000) return `${trim(n / 1_000)}천`;
  return String(Math.floor(n));
}

/** 작성 시각을 "3분 전" 같은 상대 시간으로. 시각을 읽지 못하면 빈 문자열. */
export function timeAgo(iso: string | null | undefined, now: number = Date.now()): string {
  if (!iso) return "";
  const t = Date.parse(iso);
  if (Number.isNaN(t)) return "";
  const sec = Math.max(0, Math.floor((now - t) / 1000));
  if (sec < 60) return "방금";
  const min = Math.floor(sec / 60);
  if (min < 60) return `${min}분 전`;
  const hour = Math.floor(min / 60);
  if (hour < 24) return `${hour}시간 전`;
  const day = Math.floor(hour / 24);
  if (day < 30) return `${day}일 전`;
  const month = Math.floor(day / 30);
  if (month < 12) return `${month}개월 전`;
  return `${Math.floor(day / 365) || 1}년 전`;
}
