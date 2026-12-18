// 값은 백엔드 TagVocabulary.ROLES 와 docs/tag-guide.md 1-2 와 같아야 한다. 한글 값이 곧 표시명이다.
export const ROLES = [
  { id: "눈물", description: "실컷 울고 싶을 때" },
  { id: "위로", description: "달래 주고 알아주는 말" },
  { id: "힐링", description: "편안하게 마음 풀고 싶을 때" },
  { id: "웃음", description: "가볍게 웃고 싶을 때" },
  { id: "동기부여", description: "작은 한 걸음이 필요할 때" },
  { id: "학습", description: "짧게 보고 외우는 공부" },
] as const;

export type RoleId = (typeof ROLES)[number]["id"];

export function isRole(value: string): value is RoleId {
  return ROLES.some((r) => r.id === value);
}
