export interface ViewableLike {
  index?: number | null;
  isViewable: boolean;
}

/** 보이는 항목 중 활성 인덱스를 고른다. 보이는 항목이 없으면(스크롤 도중) 현재 값을 유지한다. */
export function pickActiveIndex(viewable: readonly ViewableLike[], current: number): number {
  const visible = viewable.filter((v) => v.isViewable && v.index != null).map((v) => v.index as number);
  if (visible.length === 0) return current;
  // 60% 이상 보이는 항목만 viewable 로 오므로 보통 하나다. 둘이면 이미 활성인 쪽을 유지한다.
  return visible.includes(current) ? current : Math.min(...visible);
}
