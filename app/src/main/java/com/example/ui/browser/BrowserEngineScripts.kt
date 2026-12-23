package com.example.ui.browser

import com.example.data.ParsedMedia

data class DetectedStream(
    val media: ParsedMedia,
    val quality: String,
    val host: String,
    val sourceTag: String,
    val score: Int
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

  function notifyBlocked(u){
    try{
      if(window.SyncoraMediaBridge&&window.SyncoraMediaBridge.onRedirectBlocked){
        window.SyncoraMediaBridge.onRedirectBlocked(String(u||''));
      }
    }catch(e){}
  }

  var adPattern=/doubleclick|googlesyndication|popads|popcash|propeller|adsterra|exoclick|clickadu|juicyads|trafficjunky|hilltopads|monetag|alwingulla|onclick|oclasrv|magsrv|tsyndicate|realsrv|admaven|ad-maven|ouo\.io|ouo\.press|adf\.ly|bc\.vc|shorte\.st|linkvertise|highperformanceformat|effectivegatecpm|profitablecpmrate|topcreativeformat|bet365|1xbet|melbet|mostbet|22bet|stripchat|chaturbate|bongacams|acint\.net|bidgear|adcash|galaksion|trafficstars|plugrush|zeroredirect|dolohen|evadav|richpush|clickid=|zoneid=|popunder|redirect|affiliate|offer/i;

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
    if(!s||s==='about:blank'||adPattern.test(s)){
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
      if(shieldOn()&&adPattern.test(String(u||''))){notifyBlocked(u);return;}
      return origAssign(u);
    };
    location.replace=function(u){
      if(shieldOn()&&adPattern.test(String(u||''))){notifyBlocked(u);return;}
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
 * Enhanced Deep Media Sniffer (v6):
 * Captures Blob/MSE videos, active <video> elements (even when PiP or playing),
 * XHR, fetch, performance entries, and page metadata.
 * Exposes window.__syncoraGrabActiveVideo() so native code can extract active video players instantly.
 */
const val DEEP_MEDIA_SNIFFER_JS: String = """
(function(){
  if(window.__syncoraSnifferV6)return;
  window.__syncoraSnifferV6=true;

  var seen=Object.create(null);
  var streamRe=/(\.(m3u8|m3u|mpd|mp4|webm|m4v|mov)(\?|$|#)|format=m3u8|type=m3u8|mime=video(%2f|\/)|master\.json|\/hls\/.*playlist|\/dash\/.*manifest|\/manifest\b|playlist\.m3u|\/stream\/|\/play\/|\/video\/|get_video|videos=|stream=)/i;
  var noiseRe=/(\/ads\/|preroll|vast|vpaid|doubleclick|googlesyndication|storyboard|sprite|\.vtt(\?|$)|\.srt(\?|$)|\.jpg(\?|$)|\.png(\?|$)|\.webp(\?|$)|\.css(\?|$)|\.woff|googlevideo\.com)/i;
  var embedRe=/(youtube\.com\/embed|youtube-nocookie\.com\/embed|player\.vimeo\.com|dailymotion\.com\/embed|player\.twitch\.tv|clips\.twitch\.tv|streamable\.com\/e|ok\.ru\/videoembed|archive\.org\/embed|dood\.|ds2play\.|filemoon\.|streamwish\.|strwish\.|wishembed\.|vidmoly\.|mixdrop\.|voe\.sx|streamtape\.|lulustream\.|vidsrc\.|2embed\.|superembed\.|autoembed\.)/i;

  function absUrl(u){
    try{return new URL(u,location.href).href;}catch(e){return '';}
  }
  function emit(raw,tag,forced){
    if(!raw||typeof raw!=='string')return;
    var u=raw.trim();
    if(u.indexOf('data:')===0)return;
    // Allow blob: URLs if accompanied by page fallback or active video element
    if(u.indexOf('blob:')===0){
      u=location.href; // Fallback to current page URL so user can watch/cast the active page video!
      tag='BLOB_PAGE';
    }
    u=absUrl(u);
    if(!u||u.indexOf('http')!==0||seen[u])return;
    if(!forced&&noiseRe.test(u))return;
    seen[u]=1;
    try{
      if(window.SyncoraMediaBridge&&window.SyncoraMediaBridge.onMediaFound){
        window.SyncoraMediaBridge.onMediaFound(u,document.title||location.hostname||'',tag||'NET');
      }
    }catch(e){}
  }
  function isMediaMime(ct){
    if(!ct)return false;
    ct=ct.toLowerCase();
    return ct.indexOf('mpegurl')>=0||ct.indexOf('dash+xml')>=0||ct.indexOf('video/')===0;
  }
  function tagFromMime(ct,bodyHead){
    if(bodyHead&&bodyHead.trim().indexOf('#EXTM3U')===0)return 'HLS';
    var l=(ct||'').toLowerCase();
    if(l.indexOf('mpegurl')>=0)return 'HLS';
    if(l.indexOf('dash+xml')>=0)return 'DASH';
    return 'VIDEO';
  }

  // Expose grabber for active playing videos (PiP / HTML5 <video>)
  window.__syncoraGrabActiveVideo=function(){
    try{
      var vids=document.querySelectorAll('video');
      for(var i=0;i<vids.length;i++){
        var v=vids[i];
        var s=v.currentSrc||v.src||v.getAttribute('src')||'';
        if(s){
          if(s.indexOf('blob:')===0)return location.href;
          return absUrl(s);
        }
      }
    }catch(e){}
    return location.href;
  };

  // 1) Hook XHR
  try{
    var origOpen=XMLHttpRequest.prototype.open;
    var origSend=XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open=function(method,url){
      try{
        this.__syncoraUrl=url?String(url):'';
        if(this.__syncoraUrl)emit(this.__syncoraUrl,'NET',false);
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
              emit(u,tagFromMime(ct,''),true);
              return;
            }
            if((!xhr.responseType||xhr.responseType==='text')&&xhr.responseText&&xhr.responseText.length>8){
              var head=xhr.responseText.slice(0,24);
              if(head.trim().indexOf('#EXTM3U')===0||streamRe.test(u)){
                emit(u,'HLS',true);
              }
            }
          }catch(e){}
        });
      }catch(e){}
      return origSend.apply(this,arguments);
    };
  }catch(e){}

  // 2) Hook fetch
  try{
    var origFetch=window.fetch;
    if(origFetch){
      window.fetch=function(){
        var reqUrl='';
        try{
          var r=arguments[0];
          reqUrl=typeof r==='string'?r:(r&&r.url?r.url:'');
          if(reqUrl)emit(reqUrl,'NET',false);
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
                  emit(u,tagFromMime(ct,''),true);
                  return;
                }
                if(u&&!seen[u]&&ct.indexOf('image/')!==0&&ct.indexOf('font/')!==0&&ct.indexOf('css')<0){
                  var cl=parseInt((resp.headers&&resp.headers.get)?(resp.headers.get('content-length')||'0'):'0',10)||0;
                  if(cl===0||cl<400000){
                    resp.clone().text().then(function(txt){
                      if(txt&&(txt.slice(0,24).trim().indexOf('#EXTM3U')===0||streamRe.test(u))){
                        emit(u,'HLS',true);
                      }
                    }).catch(function(){});
                  }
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
          try{if(v)emit(String(v),'VIDEO',true);}catch(e){}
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
          if(t==='VIDEO'||t==='SOURCE')emit(String(val),'VIDEO',true);
          else if(t==='IFRAME')emit(String(val),'IFRAME',false);
        }
      }catch(e){}
      return origSetAttr.apply(this,arguments);
    };
  }catch(e){}

  // Hook URL.createObjectURL for MSE/Blob streams
  try{
    if(window.URL && window.URL.createObjectURL){
      var origCreateObjectURL = window.URL.createObjectURL;
      window.URL.createObjectURL = function(obj){
        try{
          if(obj instanceof MediaSource || obj instanceof Blob){
            emit(location.href, 'MSE_BLOB', true);
          }
        }catch(e){}
        return origCreateObjectURL.apply(this, arguments);
      };
    }
  }catch(e){}

  // 5) Scan
  function scan(){
    try{
       // Scan all <a> anchors and data attributes for video endpoints (e.g. get_video.php?videos=...)
      var links = document.querySelectorAll('a[href], [data-src], [data-url], [data-video], [data-file], [data-stream]');
      for(var l=0; l<links.length && l<150; l++){
        var href = links[l].getAttribute('href') || links[l].getAttribute('data-src') || links[l].getAttribute('data-url') || links[l].getAttribute('data-video') || links[l].getAttribute('data-file') || links[l].getAttribute('data-stream') || '';
        if(href && (streamRe.test(href) || href.indexOf('get_video') >= 0 || href.indexOf('videos=') >= 0)){
          emit(href, 'LINK', true);
        }
      }
      // Deep iframe recursive scan
      try{
        var frames = document.querySelectorAll('iframe');
        for(var fi=0; fi<frames.length; fi++){
          try{
            var fDoc = frames[fi].contentDocument || frames[fi].contentWindow.document;
            if(fDoc){
              var fVids = fDoc.querySelectorAll('video');
              for(var fv=0; fv<fVids.length; fv++){
                var fSrc = fVids[fv].currentSrc || fVids[fv].src || '';
                if(fSrc) emit(fSrc, 'IFRAME_VIDEO', true);
              }
            }
          }catch(e){}
        }
      }catch(e){}
      // Also grab active <video> elements right away (covers PiP / HTML5 videos)
      var vids=document.querySelectorAll('video');
      for(var i=0;i<vids.length;i++){
        var v=vids[i];
        var src=v.currentSrc||v.getAttribute('src')||v.src||'';
        if(src){
          emit(src,'VIDEO',true);
        } else if(!v.paused||v.currentTime>0){
          // Active video playing without explicit non-blob src -> emit current page URL as watchable target
          emit(location.href,'ACTIVE_VIDEO',true);
        }
        var sources=v.querySelectorAll('source');
        for(var j=0;j<sources.length;j++){
          var s=sources[j].getAttribute('src')||sources[j].src||'';
          if(s)emit(s,'VIDEO',true);
        }
      }

      if(window.performance&&performance.getEntriesByType){
        var entries=performance.getEntriesByType('resource');
        for(var e=0;e<entries.length&&e<250;e++){
          var en=entries[e].name||'';
          if(en&&streamRe.test(en))emit(en,'PERF',false);
        }
      }

      var metas=document.querySelectorAll('meta[property="og:video:secure_url"],meta[property="og:video:url"],meta[property="og:video"],meta[name="twitter:player:stream"],meta[itemprop="contentUrl"]');
      for(var m=0;m<metas.length;m++){if(metas[m].content)emit(metas[m].content,'META',true);}

      var frames=document.querySelectorAll('iframe[src]');
      for(var f=0;f<frames.length;f++){
        var fs=frames[f].getAttribute('src')||frames[f].src||'';
        if(fs)emit(fs,'IFRAME',false);
      }

      var lds=document.querySelectorAll('script[type="application/ld+json"]');
      for(var k=0;k<lds.length;k++){
        var txt=lds[k].textContent||'';
        var cm=txt.match(/"(?:contentUrl|embedUrl)"\s*:\s*"(https?:[^"]+)"/ig);
        if(cm){
          for(var c=0;c<cm.length;c++){
            var inner=cm[c].match(/"(https?:[^"]+)"/i);
            if(inner&&inner[1])emit(inner[1].replace(/\\\//g,'/'),'JSONLD',true);
          }
        }
      }

      if(typeof window.jwplayer==='function'){
        try{
          var jp=window.jwplayer();
          if(jp&&jp.getPlaylistItem){
            var item=jp.getPlaylistItem();
            if(item&&item.file)emit(item.file,'PLAYER',true);
            if(item&&item.sources){
              for(var si=0;si<item.sources.length;si++){
                if(item.sources[si].file)emit(item.sources[si].file,'PLAYER',true);
              }
            }
          }
        }catch(e){}
      }

      var scripts=document.querySelectorAll('script:not([src])');
      for(var p=0;p<scripts.length&&p<35;p++){
        var body=scripts[p].textContent||'';
        if(body.length>180000)continue;
        if(body.indexOf('.m3u8')<0&&body.indexOf('.mp4')<0&&body.indexOf('.mpd')<0&&body.indexOf('file:')<0)continue;
        var matches=body.match(/https?:\\?\/\\?\/[^"'\s<>\\]+(?:\.m3u8|\.mpd|\.mp4|\.webm)(?:\?[^"'\s<>\\]*)?/ig);
        if(matches){
          for(var x=0;x<matches.length&&x<10;x++){
            emit(matches[x].replace(/\\\//g,'/'),'SCRIPT',false);
          }
        }
      }
    }catch(e){}
  }

  window.__syncoraForceScan=scan;

  document.addEventListener('play',function(e){
    var v=e.target;
    if(v&&v.tagName==='VIDEO'){
      var s=v.currentSrc||v.src||'';
      if(s)emit(s,'VIDEO',true);
      else emit(location.href,'ACTIVE_VIDEO',true);
      scan();
    }
  },true);

  document.addEventListener('loadedmetadata',scan,true);
  document.addEventListener('DOMContentLoaded',function(){
    scan();
    var timer=0;
    var mo=new MutationObserver(function(){
      if(timer)return;
      timer=setTimeout(function(){timer=0;scan();},600);
    });
    if(document.body)mo.observe(document.body,{childList:true,subtree:true});
    setTimeout(scan,800);
    setTimeout(scan,2000);
    setTimeout(scan,4500);
  });
})();
"""
