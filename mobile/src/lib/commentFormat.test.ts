import { formatCount, timeAgo } from "./commentFormat";

describe("formatCount", () => {
  it("작은 수는 그대로", () => {
    expect(formatCount(0)).toBe("0");
    expect(formatCount(999)).toBe("999");
  });
  it("천·만·억 단위로 줄인다", () => {
    expect(formatCount(1000)).toBe("1천");
    expect(formatCount(1234)).toBe("1.2천");
    expect(formatCount(10_000)).toBe("1만");
    expect(formatCount(13_400)).toBe("1.3만");
    expect(formatCount(250_000_000)).toBe("2.5억");
  });
  it("이상한 값은 0", () => {
    expect(formatCount(-1)).toBe("0");
    expect(formatCount(NaN)).toBe("0");
  });
});

describe("timeAgo", () => {
  const now = Date.parse("2026-12-21T12:00:00Z");
  const ago = (ms: number) => new Date(now - ms).toISOString();
  it("상대 시간", () => {
    expect(timeAgo(ago(10_000), now)).toBe("방금");
    expect(timeAgo(ago(5 * 60_000), now)).toBe("5분 전");
    expect(timeAgo(ago(3 * 3_600_000), now)).toBe("3시간 전");
    expect(timeAgo(ago(4 * 86_400_000), now)).toBe("4일 전");
    expect(timeAgo(ago(65 * 86_400_000), now)).toBe("2개월 전");
    expect(timeAgo(ago(800 * 86_400_000), now)).toBe("2년 전");
  });
  it("미래 시각은 방금, 읽을 수 없으면 빈 문자열", () => {
    expect(timeAgo(new Date(now + 60_000).toISOString(), now)).toBe("방금");
    expect(timeAgo(null, now)).toBe("");
    expect(timeAgo("not a date", now)).toBe("");
  });
});
