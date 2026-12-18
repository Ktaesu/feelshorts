/**
 * 플레이어 WebView 에 넣는 HTML 과 메시지 해석, 허용할 URL 판단.
 * react-native-youtube-iframe 은 래퍼 페이지가 16:9 고정이라 세로 영상이 화면의 일부만 차지해서,
 * YouTube IFrame Player API 를 직접 쓰는 페이지로 대체했다 (영역 전체를 채우고, 음소거 자동재생으로 시작).
 *
 * 클라이언트 식별(Referer):
 *   YouTube 는 임베드 플레이어에 HTTP Referer 로 앱을 식별하라고 요구하고, 없거나 잘못되면 오류 153 을 낸다.
 *   Android 에서 로컬 HTML 을 띄우면 loadDataWithBaseURL 의 baseUrl 이 곧 Referer 가 되고,
 *   그 값은 "앱 ID(역도메인)를 도메인으로 쓰는 https URL" 이어야 한다
 *   (https://developers.google.com/youtube/terms/required-minimum-functionality).
 *   예전에는 baseUrl 을 https://www.youtube.com 으로 둬서 YouTube 자신을 사칭하는 Referer 가 나갔고,
 *   이것이 모든 영상이 오류로 끝나던 가장 유력한 원인이다.
 *   Expo Go 에서 다른 값으로 시험하려면 APP_ID 만 바꾸면 된다 (예: "host.exp.exponent").
 */
export const APP_ID = "com.feelshorts.app";

/** 페이지의 origin. origin 플레이어 변수와 반드시 같아야 한다 (다르면 postMessage 가 버려져 onReady/onError 가 안 온다). */
export const PLAYER_ORIGIN = `https://${APP_ID}`;

/** WebView source.baseUrl (= Android 에서 Referer). */
export const PLAYER_BASE_URL = `${PLAYER_ORIGIN}/`;

const ID_PATTERN = /^[A-Za-z0-9_-]{6,20}$/;

/**
 * startMuted=false 면 소리를 켠 채로 자동재생을 시도한다. 막히면(onAutoplayBlocked 또는 2.5초 안에 재생이 안 시작되면)
 * 음소거로 다시 재생하고 앱에 forcedMute 를 알려 '소리 켜기' 상태로 돌린다.
 */
export function buildPlayerHtml(youtubeId: string, startMuted = true): string {
  if (!ID_PATTERN.test(youtubeId)) throw new Error("잘못된 youtubeId");
  const id = JSON.stringify(youtubeId);
  const origin = JSON.stringify(PLAYER_ORIGIN);
  const referrer = JSON.stringify(PLAYER_BASE_URL);
  const muteFlag = startMuted ? 1 : 0;
  return `<!DOCTYPE html>
<html><head>
<meta name="referrer" content="strict-origin-when-cross-origin">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<style>
html,body{margin:0;width:100%;height:100%;background:#000;overflow:hidden}
#player,iframe{position:absolute;top:0;left:0;width:100%;height:100%;border:0}
</style></head>
<body><div id="player"></div>
<script>
var player, apiReady = false, apiFailed = false, wantPlay = true;
function post(o){try{window.ReactNativeWebView.postMessage(JSON.stringify(o));}catch(_){}}
function log(s){post({type:'log',data:String(s).slice(0,500)});}
window.onerror=function(msg,src,line){log('onerror: '+msg+' @'+src+':'+line);};
window.addEventListener('unhandledrejection',function(e){log('unhandledrejection: '+(e&&e.reason));});
(function(){var ce=console.error;console.error=function(){try{log('console.error: '+Array.prototype.join.call(arguments,' '));}catch(_){}if(ce)ce.apply(console,arguments);};})();
log('page href='+location.href+' origin='+location.origin+' referrer='+document.referrer+' ua='+navigator.userAgent);
function apiFail(why){if(apiReady||apiFailed)return;apiFailed=true;log(why);post({type:'apiError'});}
setTimeout(function(){apiFail('iframe_api not ready after 15s');},15000);
window.cmd=function(c){
  if(!player||!player.playVideo)return;
  if(c==='play'){wantPlay=true;player.playVideo();}
  else if(c==='pause'){wantPlay=false;player.pauseVideo();}
  else if(c==='mute')player.mute();
  else if(c==='unmute'){player.unMute();player.setVolume(100);}
};
var forced=false;
function forceMute(why){if(forced)return;forced=true;log('fallback to muted: '+why);player.mute();if(wantPlay)player.playVideo();post({type:'forcedMute'});}
function onYouTubeIframeAPIReady(){
  apiReady = true;
  player=new YT.Player('player',{
    width:'100%',height:'100%',videoId:${id},
    playerVars:{origin:${origin},widget_referrer:${referrer},enablejsapi:1,autoplay:1,mute:${muteFlag},controls:0,playsinline:1,rel:0,modestbranding:1,fs:0,disablekb:1,iv_load_policy:3,loop:1,playlist:${id}},
    events:{
      onReady:function(e){if(${muteFlag})e.target.mute();e.target.playVideo();post({type:'ready'});if(!${muteFlag})setTimeout(function(){if(!wantPlay)return;var st=player.getPlayerState();if(st!==1&&st!==3)forceMute('not playing after 2.5s, state='+st);},2500);},
      onStateChange:function(e){post({type:'state',data:e.data});},
      onAutoplayBlocked:function(){log('autoplay blocked');if(!${muteFlag})forceMute('autoplay blocked');},
      onError:function(e){log('player onError '+e.data);post({type:'error',data:Number(e.data)});}
    }
  });
}
</script>
<script src="https://www.youtube.com/iframe_api" onerror="apiFail('failed to load iframe_api script')"></script>
</body></html>`;
}

export type PlayerMessage =
  | { type: "ready" }
  | { type: "state"; data: number }
  | { type: "error"; data: number }
  | { type: "forcedMute" }
  | { type: "apiError" }
  | { type: "log"; data: string };

/** WebView onMessage 의 문자열을 해석한다. 형식이 아니면 null. */
export function parsePlayerMessage(raw: string): PlayerMessage | null {
  try {
    const m = JSON.parse(raw) as { type?: unknown; data?: unknown };
    if (m.type === "ready") return { type: "ready" };
    if (m.type === "forcedMute") return { type: "forcedMute" };
    if (m.type === "apiError") return { type: "apiError" };
    if ((m.type === "state" || m.type === "error") && typeof m.data === "number" && Number.isFinite(m.data))
      return { type: m.type, data: m.data };
    if (m.type === "log" && typeof m.data === "string") return { type: "log", data: m.data };
  } catch {
    // 무시
  }
  return null;
}

/**
 * 플레이어가 동작하는 데 필요한 도메인 (iframe 내비게이션 포함).
 * Android 의 onShouldStartLoadWithRequest 는 iframe 내비게이션에도 불릴 수 있는데 isTopFrame 을 항상 true 로 주므로
 * 프레임을 구분할 수 없다. 그래서 페이지 자신과 YouTube/Google 계열 도메인은 모두 허용하고, 나머지(외부 앱 스킴 등)만 막는다.
 */
const ALLOWED_HOST_SUFFIXES = [
  "youtube.com",
  "youtube-nocookie.com",
  "youtu.be",
  "ytimg.com",
  "googlevideo.com",
  "google.com",
  "gstatic.com",
  "googleapis.com",
  "doubleclick.net",
  "googlesyndication.com",
];

/** RN 의 URL 폴리필은 hostname 을 지원하지 않으므로 정규식으로 호스트를 꺼낸다. */
function hostOf(url: string): string | null {
  const m = /^https:\/\/([^/?#:@]+)(?::\d+)?(?:[/?#]|$)/i.exec(url);
  return m ? m[1].toLowerCase() : null;
}

export function isAllowedPlayerUrl(url: string): boolean {
  if (url === "about:blank" || url === "about:srcdoc" || url.startsWith("data:") || url.startsWith("blob:")) return true;
  const host = hostOf(url);
  if (!host) return false;
  if (host === APP_ID) return true;
  return ALLOWED_HOST_SUFFIXES.some((s) => host === s || host.endsWith(`.${s}`));
}
