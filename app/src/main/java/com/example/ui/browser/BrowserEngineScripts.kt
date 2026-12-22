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
 * Advanced anti-adblock, anti-popunder, and invisible click-hijack neutralizer.
 * Safe to inject via addDocumentStartJavaScript across all frames (including cross-origin iframes).
 */
const val ANTI_ADBLOCK_AND_REDIRECT_JS: String = """
(function(){
  if(window.__syncoraShieldV4)return;
  window.__syncoraShieldV4=true;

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

  var adPattern=/doubleclick|googlesyndication|popads|popcash|propeller|adsterra|exoclick|clickadu|juicyads|trafficjunky|hilltopads|monetag|alwingulla|onclick|oclasrv|magsrv|tsyndicate|realsrv|admaven|ad-maven|ouo\.io|ouo\.press|adf\.ly|bc\.vc|shorte\.st|linkvertise|highperformanceformat|effectivegatecpm|profitablecpmrate|topcreativeformat|bet365|1xbet|melbet|mostbet|22bet|stripchat|chaturbate|bongacams|acint\.net|bidgear|adcash|galaksion|trafficstars|plugrush|zeroredirect|dolohen|evadav|richpush|clickid=|zoneid=|popunder/i;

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

  // 1) Defuse anti-adblock probe globals
  try{
    ['canRunAds','__adblock_ok'].forEach(function(k){
      try{Object.defineProperty(window,k,{get:function(){return true;},configurable:true});}catch(e){window[k]=true;}
    });
    ['isAdBlockActive','adBlockEnabled','adblock','adsBlocked','hasAdblock','__adb'].forEach(function(k){
      try{Object.defineProperty(window,k,{get:function(){return false;},configurable:true});}catch(e){window[k]=false;}
    });
    if(!window.adsbygoogle){window.adsbygoogle={loaded:true,push:function(){}};}
  }catch(e){}

  // 2) Freeze window.open so popunder scripts cannot restore or bypass it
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

  // 3) Block JS-created synthetic popunder anchor clicks (a.target='_blank'; a.click())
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

  // 4) Block location.assign / location.replace jumps to known ad/redirect networks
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

  // 5) Capture real click/pointer taps on ad links or cross-origin _blank traps inside players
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

  // 6) Cosmetic CSS hiding for ad slots and banners
  function applyCosmeticCss(){
    if(!shieldOn())return;
    try{
      if(document.getElementById('syncora-ad-shield-v4'))return;
      var style=document.createElement('style');
      style.id='syncora-ad-shield-v4';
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

  // 7) Continuously remove invisible full-screen click-trap overlays stacked over video players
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
    setTimeout(sweepClickTraps,700);
    setTimeout(sweepClickTraps,2000);
    var moTimer=0;
    var mo=new MutationObserver(function(){
      if(moTimer)return;
      moTimer=setTimeout(function(){moTimer=0;sweepClickTraps();},600);
    });
    if(document.body)mo.observe(document.body,{childList:true,subtree:true});
  });
})();
"""

/**
 * 1DM / Web Video Caster / BrowserHere-class deep media sniffer.
 * Runs at DOCUMENT START across ALL frames (including cross-origin iframes via androidx.webkit).
 * Hooks fetch (URL + response Content-Type + #EXTM3U peek), XHR (URL + response header + #EXTM3U),
 * HTMLMediaElement.src, Element.setAttribute('src'), performance resource entries,
 * <video>/<source>/<iframe> embeds, OpenGraph/Twitter meta tags, JSON-LD, and inline scripts.
 */
const val DEEP_MEDIA_SNIFFER_JS: String = """
(function(){
  if(window.__syncoraSnifferV3)return;
  window.__syncoraSnifferV3=true;

  var seen=Object.create(null);
  var streamRe=/(\.(m3u8|m3u|mpd|mp4|webm|m4v|mov)(\?|$|#)|format=m3u8|type=m3u8|mime=video(%2f|\/)|master\.json|\/hls\/.*playlist|\/dash\/.*manifest|\/manifest\b|playlist\.m3u)/i;
  var noiseRe=/(\/ads\/|preroll|vast|vpaid|doubleclick|googlesyndication|storyboard|sprite|\.vtt(\?|$)|\.srt(\?|$)|\.jpg(\?|$)|\.png(\?|$)|\.webp(\?|$)|\.css(\?|$)|\.woff|googlevideo\.com)/i;
  var embedRe=/(youtube\.com\/embed|youtube-nocookie\.com\/embed|player\.vimeo\.com|dailymotion\.com\/embed|player\.twitch\.tv|clips\.twitch\.tv|streamable\.com\/e|ok\.ru\/videoembed|archive\.org\/embed|dood\.|ds2play\.|filemoon\.|streamwish\.|strwish\.|wishembed\.|vidmoly\.|mixdrop\.|voe\.sx|streamtape\.|lulustream\.|vidsrc\.|2embed\.|superembed\.|autoembed\.)/i;

  function absUrl(u){
    try{return new URL(u,location.href).href;}catch(e){return '';}
  }
  function emit(raw,tag,forced){
    if(!raw||typeof raw!=='string')return;
    var u=raw.trim();
    if(u.indexOf('blob:')===0||u.indexOf('data:')===0)return;
    u=absUrl(u);
    if(!u||u.indexOf('http')!==0||seen[u])return;
    if(!forced&&noiseRe.test(u))return;
    if(!forced&&tag==='NET'&&!streamRe.test(u)&&!embedRe.test(u))return;
    if(!forced&&tag==='IFRAME'&&!embedRe.test(u))return;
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

  // 1) Hook XMLHttpRequest (request URL + response Content-Type + #EXTM3U content!)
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
              if(head.trim().indexOf('#EXTM3U')===0){
                emit(u,'HLS',true);
              }
            }
          }catch(e){}
        });
      }catch(e){}
      return origSend.apply(this,arguments);
    };
  }catch(e){}

  // 2) Hook window.fetch (request URL + response Content-Type + #EXTM3U peek!)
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
                  if(cl===0||cl<300000){
                    resp.clone().text().then(function(txt){
                      if(txt&&txt.slice(0,24).trim().indexOf('#EXTM3U')===0){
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

  // 3) Hook HTMLMediaElement.src setter
  try{
    var desc=Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype,'src');
    if(desc&&desc.set){
      Object.defineProperty(HTMLMediaElement.prototype,'src',{
        get:desc.get,
        set:function(v){
          try{if(v)emit(String(v),'VIDEO',false);}catch(e){}
          return desc.set.call(this,v);
        },
        configurable:true
      });
    }
  }catch(e){}

  // 4) Hook Element.setAttribute('src', ...)
  try{
    var origSetAttr=Element.prototype.setAttribute;
    Element.prototype.setAttribute=function(name,val){
      try{
        if(name&&String(name).toLowerCase()==='src'&&val){
          var t=(this.tagName||'').toUpperCase();
          if(t==='VIDEO'||t==='SOURCE')emit(String(val),'VIDEO',false);
          else if(t==='IFRAME')emit(String(val),'IFRAME',false);
        }
      }catch(e){}
      return origSetAttr.apply(this,arguments);
    };
  }catch(e){}

  // 5) Full scanner (DOM, iframes, meta, JSON-LD, inline scripts, performance API, Hls.js/jwplayer)
  function scan(){
    try{
      // Performance Resource Timing catches streams loaded right before script scan
      if(window.performance&&performance.getEntriesByType){
        var entries=performance.getEntriesByType('resource');
        for(var e=0;e<entries.length&&e<250;e++){
          var en=entries[e].name||'';
          if(en&&streamRe.test(en))emit(en,'PERF',false);
        }
      }

      var metas=document.querySelectorAll('meta[property="og:video:secure_url"],meta[property="og:video:url"],meta[property="og:video"],meta[name="twitter:player:stream"],meta[itemprop="contentUrl"]');
      for(var m=0;m<metas.length;m++){if(metas[m].content)emit(metas[m].content,'META',false);}

      var vids=document.querySelectorAll('video');
      for(var i=0;i<vids.length;i++){
        var v=vids[i];
        var src=v.currentSrc||v.getAttribute('src')||v.src||'';
        if(src)emit(src,'VIDEO',false);
        var sources=v.querySelectorAll('source');
        for(var j=0;j<sources.length;j++){
          var s=sources[j].getAttribute('src')||sources[j].src||'';
          if(s)emit(s,'VIDEO',false);
        }
      }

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
            if(inner&&inner[1])emit(inner[1].replace(/\\\//g,'/'),'JSONLD',false);
          }
        }
      }

      // Check JWPlayer active playlist if present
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

      // Scan inline player config scripts for direct m3u8/mp4/mpd links
      var scripts=document.querySelectorAll('script:not([src])');
      for(var p=0;p<scripts.length&&p<30;p++){
        var body=scripts[p].textContent||'';
        if(body.length>150000)continue;
        if(body.indexOf('.m3u8')<0&&body.indexOf('.mp4')<0&&body.indexOf('.mpd')<0&&body.indexOf('file:')<0)continue;
        var matches=body.match(/https?:\\?\/\\?\/[^"'\s<>\\]+(?:\.m3u8|\.mpd|\.mp4|\.webm)(?:\?[^"'\s<>\\]*)?/ig);
        if(matches){
          for(var x=0;x<matches.length&&x<8;x++){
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
      if(s)emit(s,'VIDEO',false);
      scan();
    }
  },true);

  document.addEventListener('loadedmetadata',scan,true);
  document.addEventListener('DOMContentLoaded',function(){
    scan();
    var timer=0;
    var mo=new MutationObserver(function(){
      if(timer)return;
      timer=setTimeout(function(){timer=0;scan();},750);
    });
    if(document.body)mo.observe(document.body,{childList:true,subtree:true});
    setTimeout(scan,1200);
    setTimeout(scan,3000);
  });
})();
"""
