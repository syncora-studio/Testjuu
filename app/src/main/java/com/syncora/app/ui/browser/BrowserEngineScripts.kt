package com.syncora.app.ui.browser

import com.syncora.app.data.ParsedMedia

data class DetectedStream(
    val media: ParsedMedia,
    val quality: String,
    val host: String,
    val sourceTag: String,
    val score: Int,
    val posterUrl: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val durationSec: Int = 0,
    val contentLengthBytes: Long = 0L,
    val isEmbedPage: Boolean = false,
    val variants: List<StreamVariant> = emptyList()
)

/** 1x1 transparent GIF returned for blocked tracking pixels so anti-adblock checks pass cleanly. */
val TRANSPARENT_GIF_BYTES: ByteArray = byteArrayOf(
    0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00,
    0x80.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
    0x21, 0xF9.toByte(), 0x04, 0x01, 0x00, 0x00, 0x00, 0x00, 0x2C,
    0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x02,
    0x02, 0x44, 0x01, 0x00, 0x3B
)

/**
 * Bulletproof Anti-Pop-Ad & Redirect Firewall (v6).
 */
const val ANTI_ADBLOCK_AND_REDIRECT_JS: String = """
(function(){
  if(window.__syncoraShieldV6)return;
  window.__syncoraShieldV6=true;

  function shieldOn(){
    try{
      if(window.SyncoraMediaBridge&&typeof window.SyncoraMediaBridge.isShieldEnabled==='function'){
        return !!window.SyncoraMediaBridge.isShieldEnabled();
      }
    }catch(e){}
    return true;
  }

  function isSameSite(targetUrl){
    try{
      var cur=new URL(location.href);
      var dst=new URL(targetUrl,location.href);
      var ch=cur.hostname.toLowerCase();
      var dh=dst.hostname.toLowerCase();
      if(dh===ch||dh.endsWith('.'+ch)||ch.endsWith('.'+dh))return true;
      return false;
    }catch(e){return false;}
  }

  function isSearchPage(){
    var h=(location.hostname||'').toLowerCase();
    return h.indexOf('google.')>=0||h.indexOf('bing.com')>=0||h.indexOf('duckduckgo.com')>=0||h.indexOf('archive.org')>=0;
  }

  function isDomainBlocked(u){
    try{
      if(window.SyncoraMediaBridge&&typeof window.SyncoraMediaBridge.isDomainBlocked==='function'){
        return !!window.SyncoraMediaBridge.isDomainBlocked(String(u||''));
      }
    }catch(e){}
    return false;
  }

  function notifyBlocked(u){
    try{
      var target=String(u||'');
      if(isDomainBlocked(target))return;
      if(window.SyncoraMediaBridge&&window.SyncoraMediaBridge.onRedirectBlocked){
        window.SyncoraMediaBridge.onRedirectBlocked(target);
      }
    }catch(e){}
  }

  var adPattern=/doubleclick|googlesyndication|popads|popcash|propeller|adsterra|exoclick|clickadu|juicyads|trafficjunky|hilltopads|monetag|alwingulla|onclick|oclasrv|magsrv|tsyndicate|realsrv|admaven|ad-maven|ouo\.io|ouo\.press|adf\.ly|bc\.vc|shorte\.st|linkvertise|highperformanceformat|effectivegatecpm|profitablecpmrate|topcreativeformat|bet365|1xbet|melbet|mostbet|22bet|stripchat|chaturbate|bongacams|acint\.net|bidgear|adcash|galaksion|trafficstars|plugrush|zeroredirect|dolohen|evadav|richpush|clickid=|zoneid=|popunder|\/redirect\.php|[?&]ad_redirect=/i;

  function makeStubWin(){
    return {
      closed:false,
      name:'',
      opener:null,
      focus:function(){},
      blur:function(){},
      close:function(){this.closed=true;},
      postMessage:function(){},
      document:{write:function(){},writeln:function(){},close:function(){},open:function(){return this;}},
      location:{href:'',replace:function(){},assign:function(){}}
    };
  }

  try{
    ['canRunAds','__adblock_ok'].forEach(function(k){
      try{Object.defineProperty(window,k,{get:function(){return true;},configurable:true});}catch(e){window[k]=true;}
    });
    ['isAdBlockActive','adBlockEnabled','adblock','adsBlocked','hasAdblock','__adb'].forEach(function(k){
      try{Object.defineProperty(window,k,{get:function(){return false;},configurable:true});}catch(e){window[k]=false;}
    });
    if(!window.adsbygoogle){window.adsbygoogle={loaded:true,push:function(){}};}
  }catch(e){}

  var origOpen=window.open;
  var safeOpen=function(u){
    if(!shieldOn())return origOpen?origOpen.apply(window,arguments):null;
    var s=String(u||'');
    if(!s||s==='about:blank'||adPattern.test(s)||isDomainBlocked(s)){
      notifyBlocked(s);
      return makeStubWin();
    }
    if(isSameSite(s)){
      try{window.location.href=new URL(s,location.href).href;}catch(e){}
      return window;
    }
    notifyBlocked(s);
    return makeStubWin();
  };
  try{
    Object.defineProperty(window,'open',{value:safeOpen,writable:false,configurable:false});
  }catch(e){
    window.open=safeOpen;
  }

  try{
    var origAssign=location.assign.bind(location);
    var origReplace=location.replace.bind(location);
    location.assign=function(u){
      var s=String(u||'');
      if(shieldOn()&&(adPattern.test(s)||isDomainBlocked(s)||(!isSameSite(s)&&!isSearchPage()))){
        notifyBlocked(s);
        return;
      }
      return origAssign(u);
    };
    location.replace=function(u){
      var s=String(u||'');
      if(shieldOn()&&(adPattern.test(s)||isDomainBlocked(s)||(!isSameSite(s)&&!isSearchPage()))){
        notifyBlocked(s);
        return;
      }
      return origReplace(u);
    };
  }catch(e){}

  try{
    var origAnchorClick=HTMLAnchorElement.prototype.click;
    HTMLAnchorElement.prototype.click=function(){
      if(shieldOn()){
        var href=this.getAttribute('href')||this.href||'';
        var tgt=(this.getAttribute('target')||'').toLowerCase();
        if(adPattern.test(href)||(tgt==='_blank'&&!isSameSite(href)&&!isSearchPage())){
          notifyBlocked(href);
          return;
        }
      }
      return origAnchorClick.apply(this,arguments);
    };
  }catch(e){}

  function guardLinkEvent(e){
    if(!shieldOn())return;
    try{
      var a=e.target&&e.target.closest?e.target.closest('a[href]'):null;
      if(!a)return;
      var href=a.href||a.getAttribute('href')||'';
      if(!href||href.indexOf('javascript:')===0||href.indexOf('#')===0)return;
      var tgt=(a.getAttribute('target')||'').toLowerCase();
      if(adPattern.test(href)){
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        notifyBlocked(href);
        return;
      }
      if(tgt==='_blank'&&!isSameSite(href)&&!isSearchPage()){
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        notifyBlocked(href);
      }
    }catch(err){}
  }
  document.addEventListener('click',guardLinkEvent,true);
  document.addEventListener('auxclick',guardLinkEvent,true);

  function applyCosmeticCss(){
    if(!shieldOn())return;
    try{
      if(document.getElementById('syncora-ad-shield-v6'))return;
      var style=document.createElement('style');
      style.id='syncora-ad-shield-v6';
      style.textContent=[
        'ins.adsbygoogle',
        '[id^="div-gpt-ad"]',
        '[id^="google_ads_iframe"]',
        '[id*="adsterra"]',
        '[id*="exoclick"]',
        '[id*="popads"]',
        '[id*="propeller"]',
        'iframe[src*="doubleclick.net"]',
        'iframe[src*="googlesyndication.com"]',
        'iframe[src*="exoclick.com"]',
        'iframe[src*="adsterra.com"]',
        'iframe[src*="popads"]',
        'iframe[src*="popcash"]',
        'iframe[src*="magsrv.com"]',
        'iframe[src*="tsyndicate.com"]',
        'iframe[src*="juicyads.com"]',
        'iframe[src*="trafficjunky"]',
        'iframe[src*="highperformanceformat"]',
        'iframe[src*="profitablecpmrate"]',
        'iframe[src*="effectivegatecpm"]',
        'iframe[src*="clickadu"]',
        'iframe[src*="hilltopads"]',
        '[class*="taboola"]',
        '[class*="outbrain"]',
        '[class*="mgid"]',
        '[class*="ad-banner"]',
        '[class*="ad-container"]',
        '[class*="ad-wrapper"]',
        '[class*="popunder"]',
        '[class*="popup-ad"]',
        '[class*="sticky-ad"]',
        '[class*="floating-ad"]',
        '[data-ad-slot]',
        '[data-ad-client]',
        '.ad-overlay',
        '.adsbox',
        '.ad-unit'
      ].join(',')+'{display:none!important;visibility:hidden!important;height:0!important;max-height:0!important;pointer-events:none!important;}';
      (document.head||document.documentElement).appendChild(style);
    }catch(e){}
  }

  function sweepClickTraps(){
    if(!shieldOn())return;
    try{
      var vw=window.innerWidth||document.documentElement.clientWidth||360;
      var vh=window.innerHeight||document.documentElement.clientHeight||640;
      var nodes=document.querySelectorAll('div,a,span,section');
      for(var i=0;i<nodes.length&&i<350;i++){
        var el=nodes[i];
        if(el.querySelector('video,iframe'))continue;
        var st=window.getComputedStyle(el);
        if(st.position!=='fixed'&&st.position!=='absolute')continue;
        var z=parseInt(st.zIndex,10)||0;
        if(z<500)continue;
        var rect=el.getBoundingClientRect();
        if(rect.width<vw*0.6||rect.height<vh*0.45)continue;
        var bg=st.backgroundColor||'';
        var op=parseFloat(st.opacity||'1');
        var isInvisible=op<=0.1||bg==='transparent'||bg==='rgba(0, 0, 0, 0)';
        var hasAdTag=adPattern.test(el.getAttribute('href')||el.className||el.id||'');
        if((isInvisible||hasAdTag)&&el.children.length<=2){
          el.style.setProperty('pointer-events','none','important');
          el.style.setProperty('display','none','important');
        }
      }
    }catch(e){}
  }

  if(document.head||document.documentElement)applyCosmeticCss();
  document.addEventListener('DOMContentLoaded',function(){
    applyCosmeticCss();
    sweepClickTraps();
    setTimeout(sweepClickTraps,600);
    setTimeout(sweepClickTraps,1800);
    var moTimer=0;
    var mo=new MutationObserver(function(){
      if(moTimer)return;
      moTimer=setTimeout(function(){moTimer=0;sweepClickTraps();},500);
    });
    if(document.body)mo.observe(document.body,{childList:true,subtree:true});
  });
})();
"""

/**
 * Syncora Video Explorer Engine (v7):
 * Modeled after Video Explorer browser extensions + network stream sniffers.
 * - Captures real HLS/M3U8, DASH/MPD, MP4, WebM, MOV, M4V, and PHP/query-param video endpoints
 *   (e.g. get_video.php?videos=c11/EP1.mp4) across XHR (text + arraybuffer), fetch, Performance API,
 *   DOM <video>/<source>, links, data-* attributes, meta tags, JSON-LD, inline scripts, players,
 *   and same-origin iframes.
 * - Sends structured metadata (poster, resolution, duration, type, tag) and upgrades entries when
 *   richer metadata arrives — without poisoning results with fake blob: -> HTML page URLs.
 * - Exposes window.__syncoraExploreMedia() returning a JSON array of all discovered media.
 */
const val DEEP_MEDIA_SNIFFER_JS: String = """
(function(){
  if(window.__syncoraSnifferV11)return;
  window.__syncoraSnifferV11=true;
  var __syncoraPaused=false;

  var found=Object.create(null);
  var extPart='(?:m3u8|m3u|mpd|mp4|webm|m4v|mov|mkv|flv|ogv)';
  var streamRe=new RegExp('(\\.'+extPart+'(?:[?&#]|%3f|%26|%23|$)|[?&][^=&#]+=[^&#]*\\.'+extPart+'(?:[&#]|%3f|%26|%23|$)|format=m3u8|type=m3u8|mime=video(%2f|\\/)|mime=application(%2f|\\/)(?:x-mpegurl|vnd\\.apple\\.mpegurl)|master\\.json|\\/hls\\/.*playlist|\\/dash\\/.*manifest|\\/get_video\\.php\\?|\\/get_video\\?|\\/(?:video|stream|play|dl|file)\\.php\\?|[?&](?:videos|video|file|src|stream)=[^&#]+)','i');
  var phpMediaHintRe=/\/(?:get_video|video|stream|play|dl|file)\.php\?/i;
  var noiseRe=/(\/ads?\/|\/ad[-_]|preroll|vpaid|doubleclick|googlesyndication|storyboard|sprite|(?:^|[\/?&_=-])vast(?:[\/?&._=-]|$))/i;
  var nonMediaPathRe=/\.(?:vtt|srt|ass|jpg|jpeg|png|webp|svg|ico|css|js|woff|woff2|ttf|ts|m4s)$/i;
  var embedRe=/(?:youtube\.com\/embed|youtube-nocookie\.com\/embed|mega\.(?:nz|co\.nz)\/(?:file|embed)\/[^#?\s]+|mediafire\.com\/(?:file|watch)\/[^#?\s]+|vkvideo\.(?:ru|com)\/(?:video|clip)-?\d+_\d+|vkvideo\.(?:ru|com)\/(?:video|clip|playlist)\/|vk\.(?:com|ru)\/(?:video_ext\.php|(?:video|clip)-?\d+_\d+|video\/|clip\/|playlist\/-?\d+_\d+)|vk\.(?:com|ru)\/[^#]*[?&]z=(?:video|clip)-?\d+_\d+|ok\.ru\/(?:video|videoembed|live)\/\d+|odnoklassniki\.ru\/video\/\d+|(?:my|video)\.mail\.ru\/[^#]*\/(?:video|videoembed)(?:\/|$)|rutube\.ru\/(?:video|play\/embed|shorts)\/|sibnet\.ru\/(?:shell\.php|video\d+)|myvi\.(?:ru|top|tv)\/(?:watch|embed|video)\/|player\.vimeo\.com|vimeo\.com\/(?:video\/)?\d{6,}|vimeo\.com\/(?:channels\/[^/?#]+\/\d+|showcase\/\d+|groups\/[^/?#]+\/videos\/\d+)|dailymotion\.com\/(?:embed\/)?video\/|dai\.ly\/[a-z0-9]{5,}|streamable\.com\/(?:e\/)?(?!login|signup|signin|pricing|about|privacy|terms|contact|support|blog|careers|features|enterprise|help|status|settings|dashboard|account|profile|explore|home|search|cookies|dmca|tos|upgrade|videos|discover)[a-z0-9]{4,16}(?:[?#/]|$)|player\.twitch\.tv|clips\.twitch\.tv\/[a-z0-9_-]+|twitch\.tv\/(?:videos\/\d+|[^/?#]+\/clip\/)|kick\.com\/(?:videos?\/|[^/?#]+\/clips\/)|archive\.org\/(?:embed|details)\/|rumble\.com\/(?:embed\/)?v[a-z0-9]{4,}|bitchute\.com\/(?:video|embed)\/|player\.bilibili\.com|bilibili\.com\/video\/(?:bv|av)[a-z0-9]+|b23\.tv\/[a-z0-9]{4,}|embed\.nicovideo\.jp|nicovideo\.jp\/watch\/(?:sm|nm|so)\d+|nico\.ms\/(?:sm|nm|so)\d+|odysee\.com\/(?:@[^/?#]+\/[^/?#]+|\$\/embed\/)|loom\.com\/(?:share|embed)\/|coub\.com\/(?:view|embed)\/|wistia\.(?:com|net)\/(?:medias|embed)\/|drive\.google\.com\/file\/d\/|fb\.watch\/[a-z0-9_-]+|facebook\.com\/(?:reel\/\d+|[^/?#]+\/videos\/\d+|videos\/\d+|share\/v\/|watch\/?\?[^#]*v=\d+)|tiktok\.com\/(?:@[^/?#]+\/)?video\/\d+|v[mt]\.tiktok\.com\/[a-z0-9]+|instagram\.com\/(?:reel|reels|tv|p)\/|pixeldrain\.com\/[ul]\/|gofile\.io\/d\/|krakenfiles\.com\/view\/|dood\.|ds2play\.|filemoon\.|streamwish\.|strwish\.|wishembed\.|sfastwish\.|cdnwish\.|awish\.|dwish\.|mwish\.|hlswish\.|playerwish\.|flashwish\.|vidmoly\.|mixdrop\.|voe\.sx|streamtape\.|lulustream\.|luluvdo\.|vidsrc\.|2embed\.|embasic\.|superembed\.|autoembed\.|mp4upload\.|uqload\.|vidoza\.|upstream\.|sendvid\.|fembed\.|streamsb\.|sbplay\.|vidhide\.|vidhidevip\.|filelions\.|alions\.|d0000d\.|d0o0d\.|doodstream\.|emturbovid\.|streamhub\.|hgcloud\.|goodstream\.|myvidplay\.|vidtube\.|strcloud\.|vembed\.|mivalyo\.|cybervynx\.|vidguard\.|videa\.hu|streamlare\.|vcdnlare\.|earnvids\.|rpmvid\.|listeamed\.|turbovidhls\.|abyss\.to|yourupload\.|okstream\.|drop\.download|hydrax\.|vidspeed\.|embedrise\.|streamruby\.|rubyvid\.|vidara\.|smoothpre\.|callistanise\.|minochinos\.|bunkr\.|\/embed[-/])/i;
  var payloadUrlRe=/(?:https?:(?:\\\/|\\u002f|\/){2}(?:\\\/|\\u002f|\\u0026|[^"'\s<>\\])+|\/\/[A-Za-z0-9.-]+\.[A-Za-z]{2,}(?:\\\/|\\u002f|\/)(?:\\\/|\\u002f|\\u0026|[^"'\s<>\\])+|\/[A-Za-z0-9_.\-\/]*(?:get_video|video|stream|play|dl|file)\.php\?(?:\\u0026|[^"'\s<>\\])+)/ig;

  // Safe text-only Dean Edwards p,a,c,k,e,d unpacker (zero eval!) used by anime embeds
  // like StreamWish, FileMoon, VidHide, Dood, Mixdrop, etc.
  function unpackPackedText(src){
    var out=[];
    try{
      var re=/\}\('((?:\\'|[^'])+)',\s*(\d+),\s*(\d+),\s*'((?:\\'|[^'])+)'\.split\('\|'\)/g;
      var m,loops=0;
      while((m=re.exec(src))!==null&&loops<4){
        loops++;
        var p=m[1].replace(/\\'/g,"'").replace(/\\\\/g,'\\');
        var a=parseInt(m[2],10)||36;
        var c=parseInt(m[3],10)||0;
        var k=m[4].split('|');
        if(a<2||a>62||c<=0||c>4000||p.length>120000)continue;
        var alpha='0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ';
        function baseEncode(num){
          if(num===0)return '0';
          var s='';
          var n=num;
          while(n>0){s=alpha.charAt(n%a)+s;n=Math.floor(n/a);}
          return s;
        }
        var dict=Object.create(null);
        for(var i=c-1;i>=0;i--){
          if(k[i])dict[baseEncode(i)]=k[i];
        }
        var unpacked=p.replace(/\b[0-9a-zA-Z]+\b/g,function(w){
          return Object.prototype.hasOwnProperty.call(dict,w)?dict[w]:w;
        });
        out.push(unpacked);
      }
    }catch(e){}
    return out;
  }

  // Safe base64 media URL scanner (for atob("...") obfuscated anime links)
  function scanBase64Media(txt,base){
    try{
      if(!txt||typeof atob!=='function'||txt.length>200000)return;
      var b64Re=/atob\(\s*['"]([A-Za-z0-9+\/=]{20,600})['"]\s*\)/g;
      var m,count=0;
      while((m=b64Re.exec(txt))!==null&&count<10){
        try{
          var decoded=atob(m[1]);
          if(decoded&&decoded.indexOf('http')>=0){
            scanPayloadText(decoded,base);
            count++;
          }
        }catch(e){}
      }
    }catch(e){}
  }

  function scanPayloadText(txt,base){
    try{
      if(!txt||txt.length>220000)return;
      if(/(?:\.(?:m3u8|mp4|mpd|webm|mkv|flv|mov)|get_video|\/embed[-\/]|<iframe)/i.test(txt)){
        var matches=txt.match(payloadUrlRe);
        if(matches){
          var count=0;
          for(var i=0;i<matches.length&&count<14;i++){
            var cand=matches[i].replace(/\\\//g,'/').replace(/\\u002f/ig,'/').replace(/\\u0026/ig,'&');
            if(isStrictStreamUrl(cand)){
              emit(cand,{base:base,tag:inferTag(cand,'',''),forced:embedRe.test(cand)||/\.(?:m3u8|mpd|mp4|webm|mkv|flv|mov)(?:[?&#]|$)/i.test(cand)});
              count++;
            }
          }
        }
      }
      if(txt.indexOf("split('|')")>=0){
        var unpackedList=unpackPackedText(txt);
        for(var ui=0;ui<unpackedList.length;ui++){
          scanPayloadText(unpackedList[ui],base);
        }
      }
      if(txt.indexOf('atob(')>=0){
        scanBase64Media(txt,base);
      }
    }catch(e){}
  }

  function pathOnlyOf(u){
    return String(u||'').split('#')[0].split('?')[0].toLowerCase();
  }
  function absUrl(u,base){
    try{
      var urlObj=new URL(u,base||location.href);
      if((/^mega\.(?:nz|co\.nz)$/i.test(urlObj.hostname)||urlObj.hostname.toLowerCase().endsWith('.mega.nz'))&&urlObj.pathname.toLowerCase().indexOf('/file/')===0){
        urlObj.pathname='/embed/'+urlObj.pathname.slice(6);
      }
      return urlObj.href;
    }catch(e){return '';}
  }
  function inferTag(u,ct,head){
    if(head){
      var h=String(head).replace(/^\uFEFF/,'').trim();
      if(h.indexOf('#EXTM3U')===0)return 'HLS';
      if(h.indexOf('<MPD')>=0||h.indexOf('<mpd')>=0)return 'DASH';
    }
    var c=String(ct||'').toLowerCase();
    if(c.indexOf('mpegurl')>=0)return 'HLS';
    if(c.indexOf('dash+xml')>=0)return 'DASH';
    if(c.indexOf('video/webm')>=0)return 'WEBM';
    if(c.indexOf('video/')===0)return 'MP4';
    var l=String(u||'').toLowerCase();
    if(/\.m3u8?(?:[?&#]|%3f|%26|$)|format=m3u8|type=m3u8|master\.json|mpegurl/.test(l))return 'HLS';
    if(/\.mpd(?:[?&#]|%3f|%26|$)|dash\+xml/.test(l))return 'DASH';
    if(/\.webm(?:[?&#]|%3f|%26|$)|video\/webm/.test(l))return 'WEBM';
    if(/\.(?:mp4|m4v|mov|mkv|flv|ogv)(?:[?&#]|%3f|%26|%23|$)|[?&][^=&#]+=[^&#]*\.(?:mp4|m4v|mov|mkv|flv|ogv)(?:[&#]|%3f|%26|%23|$)|get_video\.php\?|mime=video/i.test(l))return 'MP4';
    if(embedRe.test(l))return 'EMBED';
    return 'NET';
  }
  function isMediaMime(ct){
    if(!ct)return false;
    var l=ct.toLowerCase();
    return l.indexOf('mpegurl')>=0||l.indexOf('dash+xml')>=0||l.indexOf('video/')===0;
  }
  function isStrictStreamUrl(u){
    if(!u)return false;
    if(nonMediaPathRe.test(pathOnlyOf(u)))return false;
    if(noiseRe.test(u))return false;
    return streamRe.test(u)||embedRe.test(u);
  }
  function isRichUrl(u){
    return /\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov|mkv|flv|ogv)(?:[?&#]|%3f|%26|%23|$)|[?&][^=&#]+=[^&#]*\.(?:m3u8|mpd|mp4|webm|m4v|mov|mkv|flv|ogv)(?:[&#]|%3f|%26|%23|$)|format=m3u8|type=m3u8|mime=video/i.test(u)||embedRe.test(u);
  }
  function sendToNative(item){
    try{
      var bridge=window.SyncoraMediaBridge;
      if(bridge){
        if(typeof bridge.onMediaFoundJson==='function'){
          bridge.onMediaFoundJson(JSON.stringify(item));
          return;
        }else if(typeof bridge.onMediaFound==='function'){
          bridge.onMediaFound(item.url,item.title||'',item.tag||'NET');
          return;
        }
      }
      // Cross-origin iframe fallback: relay discovery straight to top frame
      if(window.top&&window.top!==window){
        window.top.postMessage({__syncoraMedia:item},'*');
      }
    }catch(e){}
  }
  if(window.top===window){
    try{
      window.addEventListener('message',function(ev){
        var d=ev&&ev.data;
        if(d&&d.__syncoraMedia&&d.__syncoraMedia.url){
          var m=d.__syncoraMedia;
          if(!found[m.url]){
            found[m.url]=m;
            sendToNative(m);
          }
        }
      });
    }catch(e){}
  }
  function emit(raw,opts){
    if(!raw||typeof raw!=='string')return;
    var trimmed=raw.trim();
    var o=opts||{};
    if(trimmed.indexOf('blob:')===0){
      var bw=parseInt(o.width||0,10)||0;
      var bh=parseInt(o.height||0,10)||0;
      var bdur=Number.isFinite(o.duration)&&o.duration>0?Math.round(o.duration):0;
      if(bw>0||bh>0||bdur>0){
        if(embedRe.test(location.href)){
          emit(location.href,{title:o.title,poster:o.poster,width:bw,height:bh,duration:bdur,tag:'EMBED',forced:true});
        }else{
          var keys=Object.keys(found);
          for(var bi=0;bi<keys.length;bi++){
            var ex=found[keys[bi]];
            var ch=false;
            if(!ex.width&&bw){ex.width=bw;ch=true;}
            if(!ex.height&&bh){ex.height=bh;ch=true;}
            if(!ex.duration&&bdur){ex.duration=bdur;ch=true;}
            if(ch)sendToNative(ex);
          }
        }
      }
      return;
    }
    if(!trimmed||trimmed.indexOf('data:')===0||trimmed.indexOf('javascript:')===0)return;
    var u=absUrl(trimmed,o.base);
    if(!u||u.indexOf('http')!==0)return;
    if(!o.forced&&(noiseRe.test(u)||nonMediaPathRe.test(pathOnlyOf(u))))return;
    var isPhpHint=phpMediaHintRe.test(u);
    if(!o.forced&&!isRichUrl(u)&&!isPhpHint&&!o.fromMediaEl)return;

    var prev=found[u];
    var title=String(o.title||document.title||location.hostname||'').trim().slice(0,120);
    var poster=o.poster?absUrl(String(o.poster),o.base):'';
    var width=parseInt(o.width||0,10)||0;
    var height=parseInt(o.height||0,10)||0;
    var duration=Number.isFinite(o.duration)&&o.duration>0?Math.round(o.duration):0;
    var tag=o.tag||inferTag(u,o.ct,o.head);

    if(prev){
      var changed=false;
      if(!prev.poster&&poster){prev.poster=poster;changed=true;}
      if(!prev.width&&width){prev.width=width;changed=true;}
      if(!prev.height&&height){prev.height=height;changed=true;}
      if(!prev.duration&&duration){prev.duration=duration;changed=true;}
      if((!prev.title||prev.title===location.hostname)&&title){prev.title=title;changed=true;}
      if(prev.tag==='NET'&&tag&&tag!=='NET'){prev.tag=tag;changed=true;}
      if(changed)sendToNative(prev);
      return;
    }

    var item={
      url:u,
      title:title,
      tag:tag,
      poster:poster,
      width:width,
      height:height,
      duration:duration
    };
    found[u]=item;
    sendToNative(item);
  }
  function headFromBuffer(buf){
    try{
      if(!buf||buf.byteLength<4)return '';
      var slice=new Uint8Array(buf,0,Math.min(128,buf.byteLength));
      if(typeof TextDecoder!=='undefined'){
        return new TextDecoder('utf-8').decode(slice);
      }
      var s='';
      for(var i=0;i<slice.length;i++)s+=String.fromCharCode(slice[i]);
      return s;
    }catch(e){return '';}
  }
  function readVideoMeta(v,base){
    var p=v.getAttribute('poster')||v.poster||'';
    var t=v.getAttribute('title')||v.getAttribute('aria-label')||document.title||location.hostname||'';
    return {
      title:t,
      poster:p,
      width:v.videoWidth||0,
      height:v.videoHeight||0,
      duration:Number.isFinite(v.duration)&&v.duration>0?v.duration:0,
      base:base,
      fromMediaEl:true
    };
  }

  // 1) Hook XHR (text + arraybuffer + Content-Type)
  try{
    var origOpen=XMLHttpRequest.prototype.open;
    var origSend=XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open=function(method,url){
      try{
        this.__syncoraUrl=url?String(url):'';
        if(this.__syncoraUrl&&isStrictStreamUrl(this.__syncoraUrl)){
          emit(this.__syncoraUrl,{tag:inferTag(this.__syncoraUrl,'','')});
        }
      }catch(e){}
      return origOpen.apply(this,arguments);
    };
    XMLHttpRequest.prototype.send=function(){
      var xhr=this;
      try{
        xhr.addEventListener('load',function(){
          try{
            var u=xhr.responseURL||xhr.__syncoraUrl||'';
            if(!u)return;
            var ct=xhr.getResponseHeader('content-type')||'';
            if(isMediaMime(ct)){
              emit(u,{tag:inferTag(u,ct,''),ct:ct,forced:true});
              return;
            }
            var head='';
            if((!xhr.responseType||xhr.responseType==='text')&&xhr.responseText&&xhr.responseText.length>6){
              head=xhr.responseText.slice(0,128);
            }else if(xhr.responseType==='arraybuffer'&&xhr.response){
              head=headFromBuffer(xhr.response);
            }
            var trimmed=head.replace(/^\uFEFF/,'').trim();
            if(trimmed.indexOf('#EXTM3U')===0||trimmed.indexOf('<MPD')>=0||trimmed.indexOf('<mpd')>=0){
              emit(u,{tag:inferTag(u,ct,trimmed),ct:ct,head:trimmed,forced:true});
            }else if(isStrictStreamUrl(u)&&ct.indexOf('text/html')<0){
              emit(u,{tag:inferTag(u,ct,''),ct:ct});
            }
            if((!xhr.responseType||xhr.responseType==='text')&&xhr.responseText&&ct.indexOf('css')<0&&ct.indexOf('javascript')<0){
              scanPayloadText(xhr.responseText,u);
            }
          }catch(e){}
        });
      }catch(e){}
      return origSend.apply(this,arguments);
    };
  }catch(e){}

  // 2) Hook fetch (Content-Type + manifest sniff)
  try{
    var origFetch=window.fetch;
    if(origFetch){
      window.fetch=function(){
        var reqUrl='';
        try{
          var r=arguments[0];
          reqUrl=typeof r==='string'?r:(r&&r.url?r.url:'');
          if(reqUrl&&isStrictStreamUrl(reqUrl)){
            emit(reqUrl,{tag:inferTag(reqUrl,'','')});
          }
        }catch(e){}
        var p=origFetch.apply(this,arguments);
        try{
          if(p&&typeof p.then==='function'){
            p.then(function(resp){
              try{
                if(!resp)return;
                var u=resp.url||reqUrl||'';
                var ct=(resp.headers&&resp.headers.get)?(resp.headers.get('content-type')||''):'';
                if(isMediaMime(ct)){
                  emit(u,{tag:inferTag(u,ct,''),ct:ct,forced:true});
                  return;
                }
                if(!u||ct.indexOf('font/')===0||ct.indexOf('css')>=0||ct.indexOf('javascript')>=0)return;
                var cl=parseInt((resp.headers&&resp.headers.get)?(resp.headers.get('content-length')||'0'):'0',10)||0;
                if((cl===0||cl<500000)&&typeof resp.clone==='function'){
                  resp.clone().text().then(function(txt){
                    if(!txt)return;
                    var head=txt.slice(0,160).replace(/^\uFEFF/,'').trim();
                    if(head.indexOf('#EXTM3U')===0||head.indexOf('<MPD')>=0||head.indexOf('<mpd')>=0){
                      emit(u,{tag:inferTag(u,ct,head),ct:ct,head:head,forced:true});
                    }else if(isStrictStreamUrl(u)&&ct.indexOf('text/html')<0){
                      emit(u,{tag:inferTag(u,ct,''),ct:ct});
                    }
                    if(txt.length<120000)scanPayloadText(txt,u);
                  }).catch(function(){});
                }
              }catch(e){}
            }).catch(function(){});
          }
        }catch(e){}
        return p;
      };
    }
  }catch(e){}

  // 3) Hook HTMLMediaElement.src
  try{
    var desc=Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype,'src');
    if(desc&&desc.set){
      Object.defineProperty(HTMLMediaElement.prototype,'src',{
        get:desc.get,
        set:function(v){
          try{
            if(v&&String(this.tagName||'').toUpperCase()==='VIDEO'){
              emit(String(v),readVideoMeta(this,location.href));
            }
          }catch(e){}
          return desc.set.call(this,v);
        },
        configurable:true
      });
    }
  }catch(e){}

  // 4) Hook setAttribute('src', ...)
  try{
    var origSetAttr=Element.prototype.setAttribute;
    Element.prototype.setAttribute=function(name,val){
      try{
        if(name&&String(name).toLowerCase()==='src'&&val){
          var t=(this.tagName||'').toUpperCase();
          if(t==='VIDEO'){
            emit(String(val),readVideoMeta(this,location.href));
          }else if(t==='SOURCE'){
            var parentVideo=this.closest?this.closest('video'):null;
            emit(String(val),parentVideo?readVideoMeta(parentVideo,location.href):{fromMediaEl:true});
          }else if(t==='IFRAME'&&embedRe.test(String(val))){
            emit(String(val),{tag:'EMBED'});
          }
        }
      }catch(e){}
      return origSetAttr.apply(this,arguments);
    };
  }catch(e){}

  // 4b) Lightweight MediaSource / blob hint: notifies native to stay alert for HLS/DASH manifests
  try{
    if(window.URL&&typeof window.URL.createObjectURL==='function'){
      var origCreateObjUrl=window.URL.createObjectURL;
      var mseNotified=false;
      window.URL.createObjectURL=function(obj){
        try{
          if(!mseNotified&&obj&&typeof MediaSource!=='undefined'&&obj instanceof MediaSource){
            mseNotified=true;
            setTimeout(function(){if(!__syncoraPaused)scan();},400);
          }
        }catch(e){}
        return origCreateObjUrl.apply(this,arguments);
      };
    }
  }catch(e){}

  function scanDoc(doc,depth){
    if(!doc||!doc.querySelectorAll||depth>2)return;
    var base=doc.baseURI||location.href;
    try{
      // A) <video> & <source> elements with full metadata (poster, resolution, duration)
      var vids=doc.querySelectorAll('video');
      for(var i=0;i<vids.length;i++){
        var v=vids[i];
        var meta=readVideoMeta(v,base);
        var src=v.currentSrc||v.getAttribute('src')||v.src||'';
        if(src)emit(src,meta);
        var sources=v.querySelectorAll('source');
        for(var j=0;j<sources.length;j++){
          var s=sources[j].getAttribute('src')||sources[j].src||'';
          if(s)emit(s,meta);
        }
      }

      // B) Direct media links & multi-server data-* attributes (watch.php, dramacafe, cimanow, etc.)
      var serverAttrs=['href','data-src','data-lazy-src','data-url','data-video','data-file','data-stream','data-hls','data-hls-src','data-mp4','data-mp4-src','data-embed','data-server','data-link','data-watch','data-player','data-iframe','data-source'];
      var links=doc.querySelectorAll('a[href],[data-src],[data-lazy-src],[data-url],[data-video],[data-file],[data-stream],[data-hls],[data-hls-src],[data-mp4],[data-mp4-src],[data-embed],[data-server],[data-link],[data-watch],[data-player],[data-iframe],[data-source]');
      for(var l=0;l<links.length&&l<300;l++){
        var node=links[l];
        for(var a=0;a<serverAttrs.length;a++){
          var raw=node.getAttribute(serverAttrs[a])||'';
          if(!raw)continue;
          if(isStrictStreamUrl(raw)){
            var lbl=(node.getAttribute('title')||node.textContent||'').trim().slice(0,120);
            emit(raw,{base:base,title:lbl,tag:inferTag(raw,'',''),forced:true});
          }
        }
      }

      // C) Meta tags
      var metas=doc.querySelectorAll('meta[property="og:video:secure_url"],meta[property="og:video:url"],meta[property="og:video"],meta[name="twitter:player:stream"],meta[itemprop="contentUrl"]');
      for(var m=0;m<metas.length;m++){
        if(metas[m].content)emit(metas[m].content,{base:base,tag:inferTag(metas[m].content,'',''),forced:true});
      }

      // D) JSON-LD structured data
      var lds=doc.querySelectorAll('script[type="application/ld+json"]');
      for(var k=0;k<lds.length;k++){
        var txt=lds[k].textContent||'';
        var cm=txt.match(/"(?:contentUrl|embedUrl)"\s*:\s*"(https?:[^"]+)"/ig);
        if(cm){
          for(var c=0;c<cm.length;c++){
            var inner=cm[c].match(/"(https?:[^"]+)"/i);
            if(inner&&inner[1]){
              var cleanLd=inner[1].replace(/\\\//g,'/');
              emit(cleanLd,{base:base,tag:inferTag(cleanLd,'',''),forced:true});
            }
          }
        }
      }

      // E) Iframe embeds (including lazy data-src iframes) + recursive same-origin frame scan
      var frames=doc.querySelectorAll('iframe');
      for(var fi=0;fi<frames.length;fi++){
        var fr=frames[fi];
        var fs=fr.getAttribute('src')||fr.getAttribute('data-src')||fr.getAttribute('data-lazy-src')||fr.src||'';
        if(fs&&embedRe.test(fs)&&!noiseRe.test(fs)){
          emit(fs,{base:base,tag:'EMBED',forced:true});
        }
        try{
          var fDoc=fr.contentDocument||(fr.contentWindow&&fr.contentWindow.document);
          if(fDoc&&fDoc!==doc)scanDoc(fDoc,depth+1);
        }catch(e){}
      }

      // F) Inline scripts (http(s), \u002f escaped, protocol-relative //..., packed p,a,c,k,e,d, and atob base64)
      var scripts=doc.querySelectorAll('script:not([src])');
      for(var p=0;p<scripts.length&&p<50;p++){
        var body=scripts[p].textContent||'';
        if(body.length>260000)continue;
        if(body.indexOf("split('|')")>=0){
          var unpacked=unpackPackedText(body);
          for(var up=0;up<unpacked.length;up++){
            scanPayloadText(unpacked[up],base);
          }
        }
        if(body.indexOf('atob(')>=0){
          scanBase64Media(body,base);
        }
        if(!/\.(?:m3u8|mp4|mpd|webm|mkv|flv|mov|m4v)|(?:get_video|video|stream|play|dl|file)\.php/i.test(body))continue;
        var re=/(?:https?:(?:\\\/|\\u002f|\/){2}(?:\\\/|\\u002f|\\u0026|[^"'\s<>\\])+|\/\/[A-Za-z0-9.-]+\.[A-Za-z]{2,}(?:\\\/|\\u002f|\/)(?:\\\/|\\u002f|\\u0026|[^"'\s<>\\])+|\/[A-Za-z0-9_.\-\/]*(?:get_video|video|stream|play|dl|file)\.php\?(?:\\u0026|[^"'\s<>\\])+|(?:\.\/|\/)?[A-Za-z0-9_.\-\/]+\.(?:m3u8|mp4|mpd|webm|mkv|flv|mov|m4v)(?:\?(?:\\u0026|[^"'\s<>\\])*)?)/ig;
        var matches=body.match(re);
        if(matches){
          var count=0;
          for(var x=0;x<matches.length&&count<24;x++){
            var cand=matches[x]
              .replace(/\\\//g,'/')
              .replace(/\\u002f/ig,'/')
              .replace(/\\u0026/ig,'&');
            if(isStrictStreamUrl(cand)){
              emit(cand,{base:base,tag:inferTag(cand,'','')});
              count++;
            }
          }
        }
      }
    }catch(e){}
  }

  function scan(){
    try{
      scanDoc(document,0);

      // Performance Resource Timing captures background HLS/MP4/DASH/PHP streams loaded BEFORE script injection
      if(window.performance&&performance.getEntriesByType){
        var entries=performance.getEntriesByType('resource');
        for(var e=0;e<entries.length&&e<800;e++){
          var en=entries[e].name||'';
          if(en&&isStrictStreamUrl(en)){
            emit(en,{tag:inferTag(en,'','')});
          }
        }
      }

      // Common JS players
      if(typeof window.jwplayer==='function'){
        try{
          var jp=window.jwplayer();
          if(jp&&jp.getPlaylistItem){
            var item=jp.getPlaylistItem();
            var jPoster=(item&&item.image)||'';
            var jTitle=(item&&item.title)||document.title||'';
            if(item&&item.file)emit(item.file,{title:jTitle,poster:jPoster,forced:true});
            if(item&&item.sources){
              for(var si=0;si<item.sources.length;si++){
                if(item.sources[si].file)emit(item.sources[si].file,{title:jTitle,poster:jPoster,forced:true});
              }
            }
          }
        }catch(e){}
      }
      if(typeof window.videojs==='function'){
        try{
          var players=window.videojs.getPlayers?window.videojs.getPlayers():{};
          Object.keys(players).forEach(function(key){
            var pl=players[key];
            if(!pl)return;
            var src=pl.currentSrc?pl.currentSrc():'';
            var po=pl.poster?pl.poster():'';
            if(src)emit(src,{poster:po,title:document.title||'',fromMediaEl:true});
          });
        }catch(e){}
      }
    }catch(e){}
  }

  window.__syncoraForceScan=scan;
  window.__syncoraExploreMedia=function(){
    scan();
    var out=[];
    for(var k in found){
      if(Object.prototype.hasOwnProperty.call(found,k))out.push(found[k]);
    }
    return JSON.stringify(out);
  };
  window.__syncoraExploreStats=function(){
    try{
      var iframes=document.querySelectorAll('iframe');
      var iframeSrcs=[];
      var xOrigin=0;
      for(var i=0;i<iframes.length&&i<10;i++){
        var f=iframes[i];
        var fs=f.getAttribute('src')||f.getAttribute('data-src')||f.src||'';
        if(fs)iframeSrcs.push(fs.slice(0,120));
        try{var d=f.contentDocument;if(!d)xOrigin++;}catch(e){xOrigin++;}
      }
      var vids=document.querySelectorAll('video');
      var perf=0;
      try{if(window.performance&&performance.getEntriesByType)perf=performance.getEntriesByType('resource').length;}catch(e){}
      return JSON.stringify({
        url:location.href,
        videos:vids.length,
        iframes:iframes.length,
        crossOriginIframes:xOrigin,
        iframeSample:iframeSrcs,
        scripts:document.querySelectorAll('script:not([src])').length,
        perfEntries:perf,
        foundCount:Object.keys(found).length
      });
    }catch(e){return '{}';}
  };
  window.__syncoraTriggerEmbedPlay=function(){
    try{
      var selectors=['.vjs-big-play-button','.jw-icon-display','.plyr__control--overlaid','.art-state','[data-plyr="play"]','button.play','button[aria-label*="play" i]'];
      for(var i=0;i<selectors.length;i++){
        var btn=document.querySelector(selectors[i]);
        if(btn&&typeof btn.click==='function'){
          try{btn.click();}catch(e){}
        }
      }
      var vids=document.querySelectorAll('video');
      for(var j=0;j<vids.length;j++){
        try{var pr=vids[j].play();if(pr&&pr.catch)pr.catch(function(){});}catch(e){}
      }
    }catch(e){}
  };

  document.addEventListener('play',function(e){
    var v=e.target;
    if(v&&v.tagName==='VIDEO'){
      var s=v.currentSrc||v.getAttribute('src')||v.src||'';
      if(s)emit(s,readVideoMeta(v,location.href));
      scan();
    }
  },true);

  document.addEventListener('loadedmetadata',function(e){
    var v=e.target;
    if(v&&v.tagName==='VIDEO'){
      var s=v.currentSrc||v.getAttribute('src')||v.src||'';
      if(s)emit(s,readVideoMeta(v,location.href));
    }
    scan();
  },true);

  window.__syncoraSetPaused=function(p){__syncoraPaused=!!p;};

  function boot(){
    if(!__syncoraPaused)scan();
    var timer=0;
    var mutScans=0;
    var mo=new MutationObserver(function(muts){
      if(__syncoraPaused||mutScans>=6||timer)return;
      var hasMediaNode=false;
      for(var i=0;i<muts.length;i++){
        var added=muts[i].addedNodes;
        for(var j=0;j<added.length;j++){
          var n=added[j];
          if(n&&n.nodeType===1){
            var tn=(n.tagName||'').toUpperCase();
            if(tn==='VIDEO'||tn==='SOURCE'||tn==='IFRAME'||(n.querySelector&&n.querySelector('video,iframe'))){
              hasMediaNode=true;break;
            }
          }
        }
        if(hasMediaNode)break;
      }
      if(!hasMediaNode)return;
      timer=setTimeout(function(){
        timer=0;
        if(!__syncoraPaused){mutScans++;scan();}
      },1600);
    });
    if(document.body)mo.observe(document.body,{childList:true,subtree:true});
    setTimeout(function(){if(!__syncoraPaused)scan();},1400);
    setTimeout(function(){if(!__syncoraPaused)scan();},4200);
  }
  if(document.readyState==='loading'){
    document.addEventListener('DOMContentLoaded',boot);
  }else{
    boot();
  }
})();
"""
