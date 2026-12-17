/**
 * react-native-youtube-iframe 의 onError 는 YouTube 오류 코드를 이름 문자열로 바꿔서 준다.
 *   2 → invalid_parameter, 5 → HTML5_error, 100 → video_not_found, 101/150 → embed_not_allowed
 * 그 표에 없는 코드(152 등)는 undefined 로 온다. 어떤 값이든 onError 가 불렸다면 그 영상은 재생할 수 없으니 건너뛴다.
 * 숫자 코드(100/101/150/152 등)가 직접 오는 경우도 같이 처리한다.
 */
export type EmbedErrorKind = "not_found" | "embed_not_allowed" | "player_error";

export interface EmbedErrorInfo {
  kind: EmbedErrorKind;
  message: string;
}

const MESSAGES: Record<EmbedErrorKind, string> = {
  not_found: "삭제됐거나 비공개인 영상이에요",
  embed_not_allowed: "이 영상은 앱에서 재생할 수 없어요",
  player_error: "영상을 재생하지 못했어요",
};

export function interpretEmbedError(error: string | number | null | undefined): EmbedErrorInfo {
  let kind: EmbedErrorKind = "player_error";
  if (error === "video_not_found" || error === 100) kind = "not_found";
  else if (error === "embed_not_allowed" || error === 101 || error === 150 || error === 152 || error === 153) kind = "embed_not_allowed";
  return { kind, message: MESSAGES[kind] };
}
