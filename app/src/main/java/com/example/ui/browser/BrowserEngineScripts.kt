package com.example.ui.browser

import com.example.data.ParsedMedia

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
    val contentLengthBytes: Long = 0L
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
  if(window.__syncoraSnifferV7)return;
  window.__syncoraSnifferV7=true;

  var found=Object.create(null);
  var extPart='(?:m3u8|m3u|mpd|mp4|webm|m4v|mov)';
  var streamRe=new RegExp('(\\.'+extPart+'(?:[?&#]|$)|[?&][^=&#]+=[^&#]*\\.'+extPart+'(?:[&#]|$)|format=m3u8|type=m3u8|mime=video(%2f|\\/)|mime=application(%2f|\\/)(?:x-mpegurl|vnd\\.apple\\.mpegurl)|master\\.json|\\/hls\\/.*playlist|\\/dash\\/.*manifest|\\/get_video\\.php\\?|\\/get_video\\?|[?&](?:videos|video|file|src|stream)=[^&#]+)','i');
  var phpMediaHintRe=/\/(?:get_video|video|stream|watch|dl|file)\.php\?/i;
  var noiseRe=/(\/ads?\/|\/ad[-_]|preroll|vpaid|doubleclick|googlesyndication|storyboard|sprite|(?:^|[\/?&_=-])vast(?:[\/?&._=-]|$))/i;
  var nonMediaPathRe=/\.(?:vtt|srt|ass|jpg|jpeg|png|webp|svg|ico|css|js|woff|woff2|ttf|ts|m4s)(?:[?#]|$)/i;
  var embedRe=/(youtube\.com\/embed|youtube-nocookie\.com\/embed|player\.vimeo\.com|dailymotion\.com\/embed|player\.twitch\.tv|clips\.twitch\.tv|streamable\.com\/e|ok\.ru\/videoembed|archive\.org\/embed|dood\.|ds2play\.|filemoon\.|streamwish\.|strwish\.|wishembed\.|vidmoly\.|mixdrop\.|voe\.sx|streamtape\.|lulustream\.|vidsrc\.|2embed\.|superembed\.|autoembed\.)/i;

  function absUrl(u,base){
    try{return new URL(u,base||location.href).href;}catch(e){return '';}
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
    var l=String(u||'').toLowerCase();
    if(/\.m3u8(?:[?&#]|$)|format=m3u8|type=m3u8|master\.json|mpegurl/.test(l))return 'HLS';
    if(/\.mpd(?:[?&#]|$)|dash\+xml/.test(l))return 'DASH';
    if(/\.webm(?:[?&#]|$)|video\/webm/.test(l))return 'WEBM';
    if(embedRe.test(l))return 'EMBED';
    return 'MP4';
  }
  function isMediaMime(ct){
    if(!ct)return false;
    var l=ct.toLowerCase();
    return l.indexOf('mpegurl')>=0||l.indexOf('dash+xml')>=0||l.indexOf('video/')===0;
  }
  function isStrictStreamUrl(u){
    if(!u)return false;
    if(nonMediaPathRe.test(u))return false;
    if(noiseRe.test(u))return false;
    return streamRe.test(u)||embedRe.test(u);
  }
  function isRichUrl(u){
    return /\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov)(?:[?&#]|$)|[?&][^=&#]+=[^&#]*\.(?:m3u8|mpd|mp4|webm|m4v|mov)(?:[&#]|$)|format=m3u8|type=m3u8|mime=video/i.test(u)||embedRe.test(u);
  }
  function sendToNative(item){
    try{
      var bridge=window.SyncoraMediaBridge;
      if(!bridge)return;
      if(typeof bridge.onMediaFoundJson==='function'){
        bridge.onMediaFoundJson(JSON.stringify(item));
      }else if(typeof bridge.onMediaFound==='function'){
        bridge.onMediaFound(item.url,item.title||'',item.tag||'NET');
      }
    }catch(e){}
  }
  function emit(raw,opts){
    if(!raw||typeof raw!=='string')return;
    var trimmed=raw.trim();
    if(!trimmed||trimmed.indexOf('data:')===0||trimmed.indexOf('blob:')===0||trimmed.indexOf('javascript:')===0)return;
    var o=opts||{};
    var u=absUrl(trimmed,o.base);
    if(!u||u.indexOf('http')!==0)return;
    if(!o.forced&&(noiseRe.test(u)||nonMediaPathRe.test(u)))return;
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
            if(trimmed.indexOf('#EXTM3U')===0||trimmed.indexOf('<MPD')>=0){
              emit(u,{tag:inferTag(u,ct,trimmed),ct:ct,head:trimmed,forced:true});
            }else if(isStrictStreamUrl(u)&&ct.indexOf('text/html')<0){
              emit(u,{tag:inferTag(u,ct,''),ct:ct});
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
                if(!u||ct.indexOf('image/')===0||ct.indexOf('font/')===0||ct.indexOf('css')>=0||ct.indexOf('text/html')>=0)return;
                var cl=parseInt((resp.headers&&resp.headers.get)?(resp.headers.get('content-length')||'0'):'0',10)||0;
                if(cl===0||cl<500000){
                  resp.clone().text().then(function(txt){
                    if(!txt)return;
                    var head=txt.slice(0,128).replace(/^\uFEFF/,'').trim();
                    if(head.indexOf('#EXTM3U')===0||head.indexOf('<MPD')>=0){
                      emit(u,{tag:inferTag(u,ct,head),ct:ct,head:head,forced:true});
                    }else if(isStrictStreamUrl(u)){
                      emit(u,{tag:inferTag(u,ct,''),ct:ct});
                    }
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

      // B) Direct media links & data-* attributes (catches get_video.php?videos=c11/EP1.mp4!)
      var links=doc.querySelectorAll('a[href],[data-src],[data-url],[data-video],[data-file],[data-stream],[data-hls],[data-mp4]');
      for(var l=0;l<links.length&&l<250;l++){
        var node=links[l];
        var attrs=['href','data-src','data-url','data-video','data-file','data-stream','data-hls','data-mp4'];
        for(var a=0;a<attrs.length;a++){
          var raw=node.getAttribute(attrs[a])||'';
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

      // E) Iframe embeds + recursive same-origin frame scan
      var frames=doc.querySelectorAll('iframe');
      for(var fi=0;fi<frames.length;fi++){
        var fr=frames[fi];
        var fs=fr.getAttribute('src')||fr.src||'';
        if(fs&&embedRe.test(fs)){
          emit(fs,{base:base,tag:'EMBED',forced:true});
        }
        try{
          var fDoc=fr.contentDocument||(fr.contentWindow&&fr.contentWindow.document);
          if(fDoc&&fDoc!==doc)scanDoc(fDoc,depth+1);
        }catch(e){}
      }

      // F) Inline scripts (handles escaped slashes and query-string video endpoints)
      var scripts=doc.querySelectorAll('script:not([src])');
      for(var p=0;p<scripts.length&&p<40;p++){
        var body=scripts[p].textContent||'';
        if(body.length>220000)continue;
        if(body.indexOf('.m3u8')<0&&body.indexOf('.mp4')<0&&body.indexOf('.mpd')<0&&body.indexOf('.webm')<0&&body.indexOf('get_video')<0)continue;
        var re=/(?:https?:(?:\\\/|\/){2}(?:\\\/|\\u0026|[^"'\s<>\\])+|\/[A-Za-z0-9_.\-\/]*get_video\.php\?(?:\\u0026|[^"'\s<>\\])+)/ig;
        var matches=body.match(re);
        if(matches){
          var count=0;
          for(var x=0;x<matches.length&&count<16;x++){
            var cand=matches[x].replace(/\\\//g,'/').replace(/\\u0026/ig,'&');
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
        for(var e=0;e<entries.length&&e<400;e++){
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

  function boot(){
    scan();
    var timer=0;
    var mo=new MutationObserver(function(){
      if(timer)return;
      timer=setTimeout(function(){timer=0;scan();},500);
    });
    if(document.body)mo.observe(document.body,{childList:true,subtree:true});
    setTimeout(scan,700);
    setTimeout(scan,2000);
    setTimeout(scan,4500);
  }
  if(document.readyState==='loading'){
    document.addEventListener('DOMContentLoaded',boot);
  }else{
    boot();
  }
})();
"""
