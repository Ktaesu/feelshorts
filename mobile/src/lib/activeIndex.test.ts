import { pickActiveIndex } from "./activeIndex";

const v = (index: number | null, isViewable = true) => ({ index, isViewable });

describe("pickActiveIndex", () => {
  it("보이는 항목의 인덱스를 고른다", () => {
    expect(pickActiveIndex([v(2)], 0)).toBe(2);
  });
  it("보이는 항목이 없으면 현재 값을 유지한다", () => {
    expect(pickActiveIndex([], 3)).toBe(3);
    expect(pickActiveIndex([v(4, false)], 3)).toBe(3);
  });
  it("index 가 null 인 항목은 무시한다", () => {
    expect(pickActiveIndex([v(null)], 1)).toBe(1);
  });
  it("둘이 동시에 보이면 이미 활성인 쪽을 유지하고, 아니면 앞쪽을 고른다", () => {
    expect(pickActiveIndex([v(1), v(2)], 2)).toBe(2);
    expect(pickActiveIndex([v(2), v(1)], 0)).toBe(1);
  });
});
