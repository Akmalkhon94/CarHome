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
    if (Date.now() - lastTouch < 1500 || Date.now() < blockedUntil) return;
    setTimeout(function () {
      if (mainVideo() !== v || !v.paused || v.ended || Date.now() - lastTouch < 1500) return;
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
