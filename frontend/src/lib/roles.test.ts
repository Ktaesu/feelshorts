import { describe, expect, it } from "vitest";
import { ROLES, isRole } from "./roles";

describe("roles", () => {
  it("백엔드 TagVocabulary.ROLES 와 같은 6개다", () => {
    expect(ROLES.map((r) => r.id)).toEqual(["눈물", "위로", "힐링", "웃음", "동기부여", "학습"]);
  });
  it("isRole 은 목록에 있는 값만 허용한다", () => {
    expect(isRole("위로")).toBe(true);
    expect(isRole("휴식")).toBe(false);
    expect(isRole("")).toBe(false);
  });
});
