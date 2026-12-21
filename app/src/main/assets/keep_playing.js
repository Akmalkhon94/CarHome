// Injected into the YouTube panel. Keeps the video playing when the page is
// told it is hidden or loses audio focus, without fighting the user or YouTube.
(function () {
  if (window.__carhome) return;
  window.__carhome = 1;

  // 1. The page always looks visible and focused.
  try {
    Object.defineProperty(document, 'hidden', { get: function () { return false; }, configurable: true });
    Object.defineProperty(document, 'visibilityState', { get: function () { return 'visible'; }, configurable: true });
    Object.defineProperty(document, 'webkitHidden', { get: function () { return false; }, configurable: true });
    Document.prototype.hasFocus = function () { return true; };
  } catch (e) {}
  ['visibilitychange', 'webkitvisibilitychange', 'pagehide', 'freeze'].forEach(function (t) {
    window.addEventListener(t, function (e) { e.stopImmediatePropagation(); }, true);
    document.addEventListener(t, function (e) { e.stopImmediatePropagation(); }, true);
  });
  window.addEventListener('blur', function (e) { if (e.target === window) e.stopImmediatePropagation(); }, true);

  // 2. Remember when the user last touched the page.
  var lastTouch = 0;
  ['touchstart', 'touchend', 'mousedown', 'keydown', 'click'].forEach(function (t) {
    document.addEventListener(t, function () { lastTouch = Date.now(); }, true);
  });

  // The video YouTube is really using: attached to the page, visible, biggest.
  function mainVideo() {
    var vs = document.querySelectorAll('video'), best = null;
    for (var i = 0; i < vs.length; i++) {
      var v = vs[i];
      if (!v.isConnected || v.offsetWidth === 0 || v.offsetHeight === 0 || !v.currentSrc) continue;
      if (!best || v.offsetWidth * v.offsetHeight > best.offsetWidth * best.offsetHeight) best = v;
    }
    return best;
  }

  // 3. Resume a pause that came without a touch, but only for the real player,
  //    and give up for a minute if YouTube keeps pausing it (no tug of war).
  var resumes = [], blockedUntil = 0;
  document.addEventListener('pause', function (e) {
    var v = e.target;
    if (!v || v.tagName !== 'VIDEO' || v.ended) return;
    if (window.__carhomeHold || Date.now() - lastTouch < 1500 || Date.now() < blockedUntil) return;
    setTimeout(function () {
      if (window.__carhomeHold || mainVideo() !== v || !v.paused || v.ended || Date.now() - lastTouch < 1500) return;
      var all = document.querySelectorAll('video');
      for (var i = 0; i < all.length; i++) if (all[i] !== v && !all[i].paused) return;
      var now = Date.now();
      resumes = resumes.filter(function (t) { return now - t < 20000; });
      resumes.push(now);
      if (resumes.length > 3) { blockedUntil = now + 60000; resumes = []; return; }
      var p = v.play(); if (p && p.catch) p.catch(function () {});
    }, 1500);
  }, true);

  // 4. A video YouTube removed from the page must not keep playing in the background.
  var seen = [];
  document.addEventListener('playing', function (e) {
    var v = e.target;
    if (v && v.tagName === 'VIDEO' && seen.indexOf(v) < 0) seen.push(v);
  }, true);
  setInterval(function () {
    seen = seen.filter(function (v) {
      if (v.isConnected) return true;
      try { v.pause(); } catch (e) {}
      return false;
    });
  }, 1000);

  // 5. Used by Car Home around panel resizing.
  window.__carhomeState = function () {
    var m = mainVideo();
    return m && !m.paused && !m.ended ? 'playing' : 'idle';
  };
  window.__carhomeResume = function () {
    window.dispatchEvent(new Event('resize'));
    resumes = []; blockedUntil = 0;
    var m = mainVideo();
    if (m && m.paused && !m.ended) { var p = m.play(); if (p && p.catch) p.catch(function () {}); }
  };
})();

// 6. Theater / full-screen views: pin YouTube's player to the whole panel so the
//    video is fully visible at its own ratio (only on watch pages).
(function () {
  if (window.__carhomeFit) return;
  var CSS =
    'html.carhome-fit.carhome-watch #player-container-id,' +
    'html.carhome-fit.carhome-watch .player-container{position:fixed!important;top:0!important;left:0!important;' +
    'right:0!important;bottom:0!important;width:100vw!important;height:100vh!important;max-height:none!important;' +
    'min-height:0!important;padding:0!important;margin:0!important;z-index:2147483000!important;' +
    'background:#000!important;transform:none!important}' +
    'html.carhome-fit.carhome-watch #player,html.carhome-fit.carhome-watch #movie_player,' +
    'html.carhome-fit.carhome-watch .html5-video-player,html.carhome-fit.carhome-watch .html5-video-container' +
    '{width:100%!important;height:100%!important;max-height:none!important;padding:0!important;margin:0!important}' +
    'html.carhome-fit.carhome-watch video.html5-main-video,html.carhome-fit.carhome-watch .html5-video-container video' +
    '{width:100%!important;height:100%!important;left:0!important;top:0!important;object-fit:contain!important}' +
    'html.carhome-fit.carhome-watch body{overflow:hidden!important}';
  function watchClass() {
    var on = /^\/watch/.test(location.pathname);
    document.documentElement.classList.toggle('carhome-watch', on);
  }
  setInterval(watchClass, 500);
  window.__carhomeFit = function (on) {
    var st = document.getElementById('carhome-fit-css');
    if (on && !st) {
      st = document.createElement('style');
      st.id = 'carhome-fit-css';
      st.textContent = CSS;
      (document.head || document.documentElement).appendChild(st);
    }
    watchClass();
    document.documentElement.classList.toggle('carhome-fit', !!on);
    setTimeout(function () { window.dispatchEvent(new Event('resize')); }, 50);
    setTimeout(function () { window.dispatchEvent(new Event('resize')); }, 500);
  };
})();
