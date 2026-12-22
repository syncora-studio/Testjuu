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
 * Defuses ad-detector globals, blocks rogue window.open redirects safely, hides ad slots,
 * and disables transparent full-screen click-trap overlays above video players.
 */
const val ANTI_ADBLOCK_AND_REDIRECT_JS: String = """
(function(){
  if(window.__syncoraShieldV2)return;
  window.__syncoraShieldV2=true;

  // 1) Defuse common anti-adblock probe globals without breaking player scripts
  try{
    var fakeAdTrue=['canRunAds','__adblock_ok'];
    var fakeAdFalse=['isAdBlockActive','adBlockEnabled','adblock','adsBlocked','hasAdblock','__adb'];
    fakeAdTrue.forEach(function(k){
      try{Object.defineProperty(window,k,{get:function(){return true;},configurable:true});}catch(e){window[k]=true;}
    });
    fakeAdFalse.forEach(function(k){
      try{Object.defineProperty(window,k,{get:function(){return false;},configurable:true});}catch(e){window[k]=false;}
    });
    if(!window.adsbygoogle){window.adsbygoogle={loaded:true,push:function(){}};}
  }catch(e){}

  // 2) Cosmetic CSS hiding (never hides real video containers)
  try{
    var style=document.createElement('style');
    style.id='syncora-ad-shield-v2';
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

  // 3) Hardened window.open neutralizer (returns harmless stub so popunder scripts stop silently)
  var adPattern=/doubleclick|googlesyndication|popads|popcash|propeller|adsterra|exoclick|clickadu|juicyads|trafficjunky|hilltopads|monetag|alwingulla|onclick|oclasrv|magsrv|tsyndicate|realsrv|admaven|ad-maven|ouo\.io|ouo\.press|adf\.ly|bc\.vc|shorte\.st|linkvertise|highperformanceformat|effectivegatecpm|profitablecpmrate|topcreativeformat|bet365|1xbet|melbet|mostbet|stripchat|chaturbate/i;
  function makeStubWin(){
    return {closed:false,focus:function(){},blur:function(){},close:function(){this.closed=true;},postMessage:function(){},document:{write:function(){},close:function(){}},location:{href:''}};
  }
  function notifyBlocked(u){
    try{
      if(window.SyncoraMediaBridge&&window.SyncoraMediaBridge.onRedirectBlocked){
        window.SyncoraMediaBridge.onRedirectBlocked(String(u||''));
      }
    }catch(e){}
  }
  try{
    window.open=function(u){
      var s=String(u||'');
      if(!s||s==='about:blank'||adPattern.test(s)){notifyBlocked(s);return makeStubWin();}
      try{
        var curHost=location.hostname.toLowerCase();
        var targetUrl=new URL(s,location.href);
        var targetHost=targetUrl.hostname.toLowerCase();
        if(targetHost!==curHost&&!targetHost.endsWith('.'+curHost)&&!curHost.endsWith('.'+targetHost)){
          notifyBlocked(targetUrl.href);
          return makeStubWin();
        }
        window.location.href=targetUrl.href;
        return window;
      }catch(e){
        notifyBlocked(s);
        return makeStubWin();
      }
    };
  }catch(e){}

  // 4) Neutralize transparent full-screen click-trap overlays stacked over video players
  function sweepClickTraps(){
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
        if(z<900)continue;
        var rect=el.getBoundingClientRect();
        if(rect.width<vw*0.65||rect.height<vh*0.5)continue;
        var bg=st.backgroundColor||'';
        var op=parseFloat(st.opacity||'1');
        var isInvisible=op<=0.08||bg==='transparent'||bg==='rgba(0, 0, 0, 0)';
        if(isInvisible&&el.children.length<=2){
          el.style.setProperty('pointer-events','none','important');
          el.style.setProperty('display','none','important');
        }
      }
    }catch(e){}
  }
  setTimeout(sweepClickTraps,900);
  setTimeout(sweepClickTraps,2500);
  document.addEventListener('click',function(e){
    try{
      var a=e.target&&e.target.closest?e.target.closest('a[href]'):null;
      if(a&&a.href&&adPattern.test(a.href)){
        e.preventDefault();
        e.stopPropagation();
        notifyBlocked(a.href);
      }
    }catch(err){}
  },true);
})();
"""

/**
 * BrowserHere/1DM-grade deep media sniffer:
 * Hooks fetch, XMLHttpRequest, HTMLMediaElement.src, Element.setAttribute('src'),
 * scans <video>, <source>, <iframe> embeds, OpenGraph/Twitter meta tags, and JSON-LD VideoObject.
 */
const val DEEP_MEDIA_SNIFFER_JS: String = """
(function(){
  if(window.__syncoraSnifferV2)return;
  window.__syncoraSnifferV2=true;

  var seen=Object.create(null);
  var streamRe=/(\.(m3u8|m3u|mpd|mp4|webm|m4v|mov)(\?|$|#)|format=m3u8|type=m3u8|mime=video(%2f|\/)|master\.json|\/hls\/.*playlist|\/dash\/.*manifest)/i;
  var noiseRe=/(\/ads\/|preroll|vast|vpaid|doubleclick|googlesyndication|storyboard|sprite|\.vtt(\?|$)|\.srt(\?|$)|\.jpg(\?|$)|\.png(\?|$)|\.webp(\?|$)|googlevideo\.com)/i;
  var embedRe=/(youtube\.com\/embed|youtube-nocookie\.com\/embed|player\.vimeo\.com|dailymotion\.com\/embed|player\.twitch\.tv|clips\.twitch\.tv|streamable\.com\/e|ok\.ru\/videoembed|archive\.org\/embed|dood\.|ds2play\.|filemoon\.|streamwish\.|strwish\.|vidmoly\.|mixdrop\.|voe\.sx|streamtape\.|lulustream\.|vidsrc\.)/i;

  function absUrl(u){
    try{return new URL(u,location.href).href;}catch(e){return '';}
  }
  function report(raw,tag){
    if(!raw||typeof raw!=='string')return;
    var u=raw.trim();
    if(u.indexOf('blob:')===0||u.indexOf('data:')===0)return;
    u=absUrl(u);
    if(!u||u.indexOf('http')!==0||seen[u]||noiseRe.test(u))return;
    if(tag==='NET'&&!streamRe.test(u)&&!embedRe.test(u))return;
    if(tag==='IFRAME'&&!embedRe.test(u))return;
    seen[u]=1;
    try{
      if(window.SyncoraMediaBridge&&window.SyncoraMediaBridge.onMediaFound){
        window.SyncoraMediaBridge.onMediaFound(u,document.title||'',tag||'DOM');
      }
    }catch(e){}
  }

  // 1) Hook XMLHttpRequest.prototype.open
  try{
    var origXhrOpen=XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open=function(method,url){
      try{if(url)report(String(url),'NET');}catch(e){}
      return origXhrOpen.apply(this,arguments);
    };
  }catch(e){}

  // 2) Hook window.fetch
  try{
    var origFetch=window.fetch;
    if(origFetch){
      window.fetch=function(){
        try{
          var r=arguments[0];
          var u=typeof r==='string'?r:(r&&r.url?r.url:'');
          if(u)report(u,'NET');
        }catch(e){}
        return origFetch.apply(this,arguments);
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
          try{if(v)report(String(v),'VIDEO');}catch(e){}
          return desc.set.call(this,v);
        },
        configurable:true
      });
    }
  }catch(e){}

  // 4) Hook setAttribute('src', ...) for dynamic <video>/<source>/<iframe> players
  try{
    var origSetAttr=Element.prototype.setAttribute;
    Element.prototype.setAttribute=function(name,val){
      try{
        if(name&&String(name).toLowerCase()==='src'&&val){
          var t=(this.tagName||'').toUpperCase();
          if(t==='VIDEO'||t==='SOURCE')report(String(val),'VIDEO');
          else if(t==='IFRAME')report(String(val),'IFRAME');
        }
      }catch(e){}
      return origSetAttr.apply(this,arguments);
    };
  }catch(e){}

  // 5) Full DOM + Meta + JSON-LD + Nested iframe scanner
  function scan(){
    try{
      var metas=document.querySelectorAll('meta[property="og:video:secure_url"],meta[property="og:video:url"],meta[property="og:video"],meta[name="twitter:player:stream"],meta[itemprop="contentUrl"]');
      for(var m=0;m<metas.length;m++){if(metas[m].content)report(metas[m].content,'META');}

      var vids=document.querySelectorAll('video');
      for(var i=0;i<vids.length;i++){
        var v=vids[i];
        var src=v.currentSrc||v.getAttribute('src')||v.src||'';
        if(src)report(src,'VIDEO');
        var sources=v.querySelectorAll('source');
        for(var j=0;j<sources.length;j++){
          var s=sources[j].getAttribute('src')||sources[j].src||'';
          if(s)report(s,'VIDEO');
        }
      }

      var frames=document.querySelectorAll('iframe[src]');
      for(var f=0;f<frames.length;f++){
        var fs=frames[f].getAttribute('src')||frames[f].src||'';
        if(fs)report(fs,'IFRAME');
      }

      var lds=document.querySelectorAll('script[type="application/ld+json"]');
      for(var k=0;k<lds.length;k++){
        var txt=lds[k].textContent||'';
        var cm=txt.match(/"(?:contentUrl|embedUrl)"\s*:\s*"(https?:[^"]+)"/ig);
        if(cm){
          for(var c=0;c<cm.length;c++){
            var inner=cm[c].match(/"(https?:[^"]+)"/i);
            if(inner&&inner[1])report(inner[1].replace(/\\\//g,'/'),'JSONLD');
          }
        }
      }

      // Scan inline player config scripts for direct m3u8/mp4 URLs
      var scripts=document.querySelectorAll('script:not([src])');
      for(var p=0;p<scripts.length&&p<25;p++){
        var body=scripts[p].textContent||'';
        if(body.length>120000)continue;
        if(body.indexOf('.m3u8')<0&&body.indexOf('.mp4')<0&&body.indexOf('.mpd')<0)continue;
        var matches=body.match(/https?:\\?\/\\?\/[^"'\s<>\\]+(?:\.m3u8|\.mpd|\.mp4)(?:\?[^"'\s<>\\]*)?/ig);
        if(matches){
          for(var x=0;x<matches.length&&x<6;x++){
            report(matches[x].replace(/\\\//g,'/'),'SCRIPT');
          }
        }
      }
    }catch(e){}
  }

  document.addEventListener('play',function(e){
    var v=e.target;
    if(v&&v.tagName==='VIDEO'){
      var s=v.currentSrc||v.src||'';
      if(s)report(s,'VIDEO');
      scan();
    }
  },true);

  var timer=0;
  var mo=new MutationObserver(function(){
    if(timer)return;
    timer=setTimeout(function(){timer=0;scan();},800);
  });
  if(document.body)mo.observe(document.body,{childList:true,subtree:true});
  scan();
  setTimeout(scan,1400);
  setTimeout(scan,3500);
})();
"""
