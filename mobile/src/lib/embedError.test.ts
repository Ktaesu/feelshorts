import { interpretEmbedError } from "./embedError";

describe("interpretEmbedError", () => {
  it.each([
    ["video_not_found", "not_found"],
    [100, "not_found"],
    ["embed_not_allowed", "embed_not_allowed"],
    [101, "embed_not_allowed"],
    [150, "embed_not_allowed"],
    [152, "embed_not_allowed"],
    [153, "embed_not_allowed"],
    [2, "player_error"],
    [5, "player_error"],
    ["HTML5_error", "player_error"],
    ["invalid_parameter", "player_error"],
    [undefined, "player_error"],
  ] as const)("%s → %s", (input, kind) => {
    expect(interpretEmbedError(input).kind).toBe(kind);
  });
  it("항상 안내 문구를 준다", () => {
    expect(interpretEmbedError(undefined).message).not.toBe("");
  });
});
