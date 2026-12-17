/**
 * 플레이어 WebView 에 넣는 HTML 과 메시지 해석.
 * react-native-youtube-iframe 은 래퍼 페이지가 16:9 고정이라 세로 영상이 화면의 일부만 차지해서,
 * YouTube IFrame Player API 를 직접 쓰는 페이지로 대체했다 (영역 전체를 채우고, 음소거 자동재생으로 시작).
 */
export const PLAYER_BASE_URL = "https://www.youtube.com";

const ID_PATTERN = /^[A-Za-z0-9_-]{6,20}$/;

export function buildPlayerHtml(youtubeId: string): string {
  if (!ID_PATTERN.test(youtubeId)) throw new Error("잘못된 youtubeId");
  const id = JSON.stringify(youtubeId);
  return `<!DOCTYPE html>
<html><head>
<meta name="referrer" content="strict-origin-when-cross-origin">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<style>
html,body{margin:0;height:100%;background:#000;overflow:hidden}
#player{position:absolute;top:0;left:0;width:100%;height:100%;border:0}
</style></head>
<body><div id="player"></div>
<script>
var player;
function post(o){window.ReactNativeWebView.postMessage(JSON.stringify(o));}
window.cmd=function(c){
  if(!player||!player.playVideo)return;
  if(c==='play')player.playVideo();
  else if(c==='pause')player.pauseVideo();
  else if(c==='mute')player.mute();
  else if(c==='unmute'){player.unMute();player.setVolume(100);}
};
function onYouTubeIframeAPIReady(){
  player=new YT.Player('player',{
    width:'100%',height:'100%',videoId:${id},
    playerVars:{origin:${JSON.stringify(PLAYER_BASE_URL)},autoplay:1,mute:1,controls:0,playsinline:1,rel:0,modestbranding:1,fs:0,disablekb:1,iv_load_policy:3,loop:1,playlist:${id}},
    events:{
      onReady:function(e){e.target.mute();e.target.playVideo();post({type:'ready'});},
      onStateChange:function(e){post({type:'state',data:e.data});},
      onError:function(e){post({type:'error',data:e.data});}
    }
  });
}
</script>
<script src="https://www.youtube.com/iframe_api"></script>
</body></html>`;
}

export type PlayerMessage =
  | { type: "ready" }
  | { type: "state"; data: number }
  | { type: "error"; data: number };

/** WebView onMessage 의 문자열을 해석한다. 형식이 아니면 null. */
export function parsePlayerMessage(raw: string): PlayerMessage | null {
  try {
    const m = JSON.parse(raw) as { type?: unknown; data?: unknown };
    if (m.type === "ready") return { type: "ready" };
    if ((m.type === "state" || m.type === "error") && typeof m.data === "number") return { type: m.type, data: m.data };
  } catch {
    // 무시
  }
  return null;
}
