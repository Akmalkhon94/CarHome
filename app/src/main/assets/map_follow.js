// Injected into the Yandex map panel. The web page cannot read the head unit's
// GPS by itself, so Car Home passes every GPS fix in through __carhomePos().
(function () {
  if (window.__carhomePos) return;
  var last = null, watchers = {}, waiting = [], nextId = 1;
  var lastTouch = 0, lastClick = 0, centred = null;

  function position() {
    return { coords: { latitude: last.lat, longitude: last.lon, accuracy: last.acc, altitude: null,
      altitudeAccuracy: null, heading: last.heading, speed: last.speed }, timestamp: Date.now() };
  }
  function getCurrentPosition(ok) {
    if (last) setTimeout(function () { ok(position()); }, 0); else waiting.push(ok);
  }
  function watchPosition(ok) {
    var id = nextId++;
    watchers[id] = ok;
    if (last) setTimeout(function () { if (watchers[id]) ok(position()); }, 0);
    return id;
  }
  function clearWatch(id) { delete watchers[id]; }
  try {
    var target = window.Geolocation ? Geolocation.prototype : navigator.geolocation;
    [['getCurrentPosition', getCurrentPosition], ['watchPosition', watchPosition], ['clearWatch', clearWatch]]
      .forEach(function (m) { Object.defineProperty(target, m[0], { value: m[1], configurable: true, writable: true }); });
  } catch (e) {}
  try {
    var query = navigator.permissions.query.bind(navigator.permissions);
    navigator.permissions.query = function (d) {
      if (d && d.name === 'geolocation') return Promise.resolve({ state: 'granted', onchange: null,
        addEventListener: function () {}, removeEventListener: function () {} });
      return query(d);
    };
  } catch (e) {}

  // Only real touches count; Car Home's own clicks are not trusted events.
  ['touchstart', 'touchmove', 'mousedown', 'wheel'].forEach(function (t) {
    document.addEventListener(t, function (e) { if (e.isTrusted) lastTouch = Date.now(); }, true);
  });

  function metres(a, b) {
    var k = Math.PI / 180, x = (b.lon - a.lon) * k * Math.cos((a.lat + b.lat) / 2 * k), y = (b.lat - a.lat) * k;
    return Math.sqrt(x * x + y * y) * 6371000;
  }
  function locateButton() {
    return document.querySelector('button[aria-label="Моё местоположение"],button[aria-label="My location"],' +
      'button[aria-label*="местоположение"],button[aria-label*="location" i]');
  }

  // Returns 'ok', or 'nobutton' when the page offers no way to re-centre.
  window.__carhomePos = function (lat, lon, acc, heading, speed) {
    last = { lat: lat, lon: lon, acc: acc, heading: heading, speed: speed };
    waiting.splice(0).forEach(function (f) { try { f(position()); } catch (e) {} });
    Object.keys(watchers).forEach(function (id) { try { watchers[id](position()); } catch (e) {} });
    var now = Date.now();
    if (now - lastTouch < 20000 || now - lastClick < 3000) return 'ok';   // the user is looking around
    if (centred && metres(centred, last) < 25) return 'ok';               // parked or crawling
    var b = locateButton();
    if (!b) return 'nobutton';
    lastClick = now;
    centred = last;
    b.click();
    return 'ok';
  };
})();
