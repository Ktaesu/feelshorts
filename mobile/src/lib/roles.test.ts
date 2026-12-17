import { ROLES, isRole } from "./roles";

describe("roles", () => {
  it("백엔드 TagVocabulary.ROLES 와 같은 값·순서", () => {
    expect(ROLES.map((r) => r.id)).toEqual(["눈물", "위로", "힐링", "웃음", "동기부여", "학습"]);
  });
  it("isRole", () => {
    expect(isRole("웃음")).toBe(true);
    expect(isRole("공감")).toBe(false);
  });
});
