// 값은 백엔드 TagVocabulary.ROLES, docs/tag-guide.md, 웹 프로토타입 frontend/src/lib/roles.ts 와 같아야 한다.
// 한글 값이 곧 표시명이고 API 의 role 파라미터로 그대로 쓴다. accent 는 모바일 화면용 색이다.
export const ROLES = [
  { id: "눈물", description: "실컷 울고 싶을 때", accent: "#7AA7FF" },
  { id: "위로", description: "달래 주고 알아주는 말", accent: "#C8A2FF" },
  { id: "힐링", description: "편안하게 마음 풀고 싶을 때", accent: "#6FE3B4" },
  { id: "웃음", description: "가볍게 웃고 싶을 때", accent: "#FFD25E" },
  { id: "동기부여", description: "작은 한 걸음이 필요할 때", accent: "#FF8A5E" },
  { id: "학습", description: "짧게 보고 외우는 공부", accent: "#5ED8FF" },
] as const;

export type RoleId = (typeof ROLES)[number]["id"];

export function isRole(value: string): value is RoleId {
  return ROLES.some((r) => r.id === value);
}
