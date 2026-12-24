package uz.carhome;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    static final String NAVI_PKG = "ru.yandex.yandexnavi";
    static final String YT_PKG = "com.google.android.youtube";
    static final String YT_URL = "https://m.youtube.com/";
    static final String APPS_SLOT = "__apps__";
    static final int DOCK_SLOTS = 7;

    static final int HOST_ID = 2026;
    static final int REQ_BIND = 1;
    static final int REQ_CONFIG = 2;
    static final int REQ_PICK_APP = 3;
    static final int REQ_PERM = 4;

    // Tashkent, used for weather until GPS has a fix
    static final double DEFAULT_LAT = 41.3111;
    static final double DEFAULT_LON = 69.2797;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;

    private View ytCard, mapCard;
    private WebView webView;
    private FrameLayout fullscreen, mapContainer;
    private View customView;
    private WebView mapWeb;
    private boolean webMapCentred = false;
    private String mapFollowJs = "";
    private Location mapLoadedFor;
    private long mapLoadedAt = 0;
    private WebChromeClient.CustomViewCallback customCallback;

    private TextView tvTime, tvDate, tvWeatherTemp, tvWeatherText, tvCity, tvHiLo;
    private TextView tvTrack, tvArtist, ytSub, mapSub;
    private ImageView btnPlay, ivWeather, ivArt;
    private ProgressBar pbMusic;
    private SpeedGaugeView gauge;
    private String cityName = null;
    private LinearLayout dock;

    private AppWidgetManager widgetManager;
    private AppWidgetHost widgetHost;
    private int pendingWidgetId = -1;
    private int pendingDockSlot = -1;

    private LocationManager locationManager;
    private Location lastLocation;
    private long lastFixTime = 0;
    private boolean weatherFromGps = false;

    private MediaSessionManager sessionManager;
    private MediaController mediaController;
    private boolean mediaAccess = false;

    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private boolean compactDate = false;
    private final SimpleDateFormat shortDateFmt = new SimpleDateFormat("EEE, d MMM", Locale.getDefault());
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault());

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        keepPlayingJs = loadAsset("keep_playing.js");
        mapFollowJs = loadAsset("map_follow.js");
        prefs = getSharedPreferences("carhome", MODE_PRIVATE);

        ytCard = findViewById(R.id.ytCard);
        mapCard = findViewById(R.id.mapCard);
        webView = findViewById(R.id.webview);
        fullscreen = findViewById(R.id.fullscreen);
        mapContainer = findViewById(R.id.mapContainer);
        tvTime = findViewById(R.id.tvTime);
        tvDate = findViewById(R.id.tvDate);
        gauge = findViewById(R.id.gauge);
        tvCity = findViewById(R.id.tvCity);
        tvHiLo = findViewById(R.id.tvHiLo);
        ivWeather = findViewById(R.id.ivWeather);
        ivArt = findViewById(R.id.ivArt);
        pbMusic = findViewById(R.id.pbMusic);
        ytSub = findViewById(R.id.ytSub);
        mapSub = findViewById(R.id.mapSub);
        findViewById(R.id.ytFrame).setClipToOutline(true);
        findViewById(R.id.mapContainer).setClipToOutline(true);
        findViewById(R.id.ivArt).setClipToOutline(true);
        tvWeatherTemp = findViewById(R.id.tvWeatherTemp);
        tvWeatherText = findViewById(R.id.tvWeatherText);
        tvTrack = findViewById(R.id.tvTrack);
        tvArtist = findViewById(R.id.tvArtist);
        btnPlay = findViewById(R.id.btnPlay);
        dock = findViewById(R.id.dock);

        setupYouTube();
        setupMap();
        setupMusicButtons();
        buildDock();

        findViewById(R.id.weatherCard).setOnClickListener(v -> loadWeather());

        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (hasLocationPermission()) {
            startLocation();
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_PERM);
        }

        handler.post(tick);
        handler.post(weatherLoop);

        updater = new Updater(this, prefs);
        handler.postDelayed(updateLoop, 20000);
        findViewById(R.id.clockCard).setOnClickListener(v -> showSettings());
        if ("windows".equals(prefs.getString("panel_mode", "web"))) {
            enterWindowsMode();
            handler.postDelayed(this::openWindows, 1500);
        } else {
            handler.postDelayed(this::offerWindowsOnce, 4000);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        try {
            widgetHost.startListening();
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mediaAccess) setupMediaSessions();
        tvTrack.setSelected(true); // start marquee
        if (windowsMode && windowWentFullScreen) {
            // Android opened the app full screen instead of as a window
            exitWindowsMode();
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Floating windows didn't work")
                    .setMessage("The app opened full screen instead of in a window, so Car Home "
                            + "switched back to its own panels. Turn on freeform windows "
                            + "(tap the clock → Real apps in floating windows for the steps), "
                            + "restart the head unit and try again.")
                    .setPositiveButton("OK", null)
                    .show();
            windowWentFullScreen = false;
        }
        if (!windowsMode) webView.evaluateJavascript("window.__carhomeHold=false", null);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // With working floating windows, Car Home stays visible behind them and is not stopped.
        if (windowsMode && SystemClock.elapsedRealtime() - lastWindowLaunch < 6000) windowWentFullScreen = true;
        try {
            widgetHost.stopListening();
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try {
            locationManager.removeUpdates(locationListener);
        } catch (Exception ignored) {
        }
        if (sessionManager != null) {
            try {
                sessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            } catch (Exception ignored) {
            }
        }
        if (mediaController != null) mediaController.unregisterCallback(mediaCallback);
        if (updater != null) updater.release();
        webView.destroy();
        if (mapWeb != null) mapWeb.destroy();
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (windowsMode) {
            // Home pressed: bring both windows back over their panels
            handler.postDelayed(this::openWindows, 300);
            return;
        }
        // Home always returns to the normal view, also from YouTube's own full screen
        if (customView != null) hideCustomView();
        if ((ytMode != YT_NORMAL || ytCard.getVisibility() != View.VISIBLE || mapCard.getVisibility() != View.VISIBLE)) {
            changeLayout(() -> {
                setYtMode(YT_NORMAL);
                ytCard.setVisibility(View.VISIBLE);
                mapCard.setVisibility(View.VISIBLE);
            });
        }
    }

    @Override
    public void onBackPressed() {
        if (windowsMode) return;
        if (customView != null) {
            hideCustomView();
        } else if (webView.canGoBack()) {
            webView.goBack();
        } else if (ytMode != YT_NORMAL || ytCard.getVisibility() != View.VISIBLE || mapCard.getVisibility() != View.VISIBLE) {
            changeLayout(() -> {
                setYtMode(YT_NORMAL);
                ytCard.setVisibility(View.VISIBLE);
                mapCard.setVisibility(View.VISIBLE);
            });
        }
        // a launcher never closes itself on Back
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERM && hasLocationPermission()) startLocation();
    }

    // ---------------------------------------------------------------- clock + speed

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Date now = new Date();
            tvTime.setText(timeFmt.format(now));
            String date = (compactDate ? shortDateFmt : dateFmt).format(now);
            tvDate.setText(date.substring(0, 1).toUpperCase(Locale.getDefault()) + date.substring(1));
            if (lastFixTime != 0 && SystemClock.elapsedRealtime() - lastFixTime > 5000) {
                gauge.setSpeed(0);
            }
            updateMusicProgress();
            handler.postDelayed(this, 1000);
        }
    };

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressWarnings("MissingPermission")
    private void startLocation() {
        try {
            if (locationManager.getAllProviders().contains(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, locationListener);
                Location l = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                if (l != null) lastLocation = l;
            }
        } catch (Exception ignored) {
        }
        try {
            if (locationManager.getAllProviders().contains(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 60000, 100, locationListener);
                if (lastLocation == null) {
                    lastLocation = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private final LocationListener locationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location l) {
            // a rough network position must not pull the map away from a fresh GPS fix
            if (!LocationManager.GPS_PROVIDER.equals(l.getProvider()) && lastFixTime != 0
                    && SystemClock.elapsedRealtime() - lastFixTime < 30000) return;
            lastLocation = l;
            if (LocationManager.GPS_PROVIDER.equals(l.getProvider())) {
                lastFixTime = SystemClock.elapsedRealtime();
                int kmh = l.hasSpeed() ? Math.round(l.getSpeed() * 3.6f) : 0;
                if (kmh < 2) kmh = 0; // hide GPS jitter when parked
                gauge.setSpeed(kmh);
            }
            if (!weatherFromGps) loadWeather();
            if (!webMapCentred && mapWeb != null && mapWeb.getParent() != null) loadWebMap();
            else feedMap(l);
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }

        @Override
        public void onProviderEnabled(String provider) {
        }

        @Override
        public void onProviderDisabled(String provider) {
        }
    };

    // ---------------------------------------------------------------- weather (open-meteo.com, no key)

    private final Runnable weatherLoop = new Runnable() {
        @Override
        public void run() {
            loadWeather();
            handler.postDelayed(this, 20 * 60 * 1000);
        }
    };

    private void loadWeather() {
        final boolean fromGps = lastLocation != null;
        final double lat = fromGps ? lastLocation.getLatitude() : DEFAULT_LAT;
        final double lon = fromGps ? lastLocation.getLongitude() : DEFAULT_LON;
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                URL url = new URL(String.format(Locale.US,
                        "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                                + "&current=temperature_2m,weather_code,wind_speed_10m,is_day"
                                + "&daily=temperature_2m_max,temperature_2m_min&forecast_days=1&timezone=auto",
                        lat, lon));
                c = (HttpURLConnection) url.openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
                r.close();
                JSONObject root = new JSONObject(sb.toString());
                JSONObject cur = root.getJSONObject("current");
                final long temp = Math.round(cur.getDouble("temperature_2m"));
                final int code = cur.getInt("weather_code");
                final long wind = Math.round(cur.getDouble("wind_speed_10m"));
                final boolean day = cur.optInt("is_day", 1) == 1;
                JSONObject daily = root.optJSONObject("daily");
                final String hiLo = daily == null ? "" :
                        "↑ " + Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0)) + "°\n↓ "
                                + Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0)) + "°";
                final String city = fromGps ? cityFor(lat, lon) : null;
                runOnUiThread(() -> {
                    ivWeather.setImageResource(weatherIcon(code, day));
                    tvWeatherTemp.setText(temp + "°");
                    ((ImageView) findViewById(R.id.ivClockWx)).setImageResource(weatherIcon(code, day));
                    ((TextView) findViewById(R.id.tvClockWx)).setText(temp + "°");
                    tvHiLo.setText(hiLo);
                    tvWeatherText.setText(weatherText(code) + " · " + wind + " km/h");
                    if (city != null) cityName = city;
                    tvCity.setText(cityName != null ? cityName : (fromGps ? "" : "Tashkent"));
                    if (fromGps) weatherFromGps = true;
                });
            } catch (Exception e) {
                runOnUiThread(() -> tvWeatherText.setText("No internet"));
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    private static int weatherIcon(int code, boolean day) {
        if (code == 0) return day ? R.drawable.wx_sun : R.drawable.wx_moon;
        if (code <= 2) return day ? R.drawable.wx_partly : R.drawable.wx_partly_night;
        if (code == 3) return R.drawable.wx_cloudy;
        if (code == 45 || code == 48) return R.drawable.wx_fog;
        if (code >= 51 && code <= 67) return R.drawable.wx_rain;
        if (code >= 71 && code <= 77) return R.drawable.wx_snow;
        if (code >= 80 && code <= 82) return R.drawable.wx_rain;
        if (code == 85 || code == 86) return R.drawable.wx_snow;
        if (code >= 95) return R.drawable.wx_storm;
        return R.drawable.wx_cloudy;
    }

    /** City name for the weather card; null if the system has no geocoder or no internet. */
    private String cityFor(double lat, double lon) {
        try {
            if (!android.location.Geocoder.isPresent()) return null;
            List<android.location.Address> a = new android.location.Geocoder(this, Locale.getDefault())
                    .getFromLocation(lat, lon, 1);
            if (a == null || a.isEmpty()) return null;
            android.location.Address ad = a.get(0);
            if (ad.getLocality() != null) return ad.getLocality();
            if (ad.getSubAdminArea() != null) return ad.getSubAdminArea();
            return ad.getAdminArea();
        } catch (Exception e) {
            return null;
        }
    }

    private static String weatherText(int code) {
        if (code == 0) return "Clear";
        if (code <= 2) return "Partly cloudy";
        if (code == 3) return "Cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code == 85 || code == 86) return "Snow showers";
        if (code >= 95) return "Thunderstorm";
        return "Cloudy";
    }

    // ---------------------------------------------------------------- YouTube panel

    private void setupYouTube() {
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setSupportZoom(false);
        // Look like normal Chrome, not an embedded WebView, so Google allows signing in
        ws.setUserAgentString(chromeUserAgent(ws.getUserAgentString()));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.setBackgroundColor(Color.BLACK);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String scheme = request.getUrl().getScheme();
                // keep web pages inside the panel; ignore intent://, market:// and app links
                return !("http".equals(scheme) || "https".equals(scheme));
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                view.evaluateJavascript(keepPlayingJs, null);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                view.evaluateJavascript(keepPlayingJs, null);
                if (ytMode != YT_NORMAL) view.evaluateJavascript("window.__carhomeFit&&window.__carhomeFit(true)", null);
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customCallback = callback;
                fullscreen.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                fullscreen.setVisibility(View.VISIBLE);
            }

            @Override
            public void onHideCustomView() {
                hideCustomView();
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (title == null) return;
                String t = title.replace(" - YouTube", "").trim();
                ytSub.setText(t.isEmpty() || t.equals("YouTube") ? "Home" : t);
            }
        });

        String last = prefs.getString("yt_last", YT_URL);
        webView.loadUrl(last != null && last.startsWith("https://") ? last : YT_URL);

        findViewById(R.id.ytHome).setOnClickListener(v -> webView.loadUrl(YT_URL));
        findViewById(R.id.ytBack).setOnClickListener(v -> {
            if (webView.canGoBack()) webView.goBack();
        });
        findViewById(R.id.ytExpand).setOnClickListener(v -> cycleYtMode());
        findViewById(R.id.btnExitFull).setOnClickListener(v -> changeLayout(() -> setYtMode(YT_NORMAL)));
        // long-press Home in the panel: reload the page if YouTube ever gets stuck
        findViewById(R.id.ytHome).setOnLongClickListener(v -> {
            webView.reload();
            Toast.makeText(this, "YouTube reloaded", Toast.LENGTH_SHORT).show();
            return true;
        });
        findViewById(R.id.ytApp).setOnClickListener(v -> {
            if (windowsMode) openWindow(YT_PKG, ytFrame());
            else openInYouTubeApp();
        });
    }

    /** Script from assets/keep_playing.js, injected into every YouTube page. */
    private String keepPlayingJs = "";
    private boolean resumeYtWhenShown = false;

    private String loadAsset(String name) {
        try (java.io.InputStream in = getAssets().open(name)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------------------------------------------------------- floating windows (real apps)
    //
    // In this mode the real YouTube and Yandex Navigator apps open as freeform
    // windows placed exactly over the two panels. Car Home then pauses its own
    // web panels completely, so it uses almost no CPU while the apps run.
    // Rules that keep it from getting stuck:
    //  - windows are opened only on purpose (start-up, Home, a tap), never in a
    //    loop from onResume;
    //  - if Android opens an app full screen instead of as a window, Car Home
    //    notices and switches back to the web panels by itself.

    private boolean windowsMode = false;
    private long lastWindowLaunch = 0, lastOpenAll = 0;
    private boolean windowWentFullScreen = false;
    private View ytHint, mapHint;
    private Updater updater;

    private boolean freeformEnabled() {
        try {
            if (Settings.Global.getInt(getContentResolver(), "enable_freeform_support", 0) != 0) return true;
        } catch (Exception ignored) {
        }
        return getPackageManager().hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT);
    }

    private View makeHint(int icon, String text, Runnable onTap) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        v.setBackgroundColor(0xFF101317);
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setColorFilter(0x668C9AB8);
        v.addView(i, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(getColor(R.color.text_dim));
        t.setTextSize(15);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(10), dp(16), 0);
        v.addView(t);
        v.setOnClickListener(x -> onTap.run());
        return v;
    }

    private void enterWindowsMode() {
        windowsMode = true;
        prefs.edit().putString("panel_mode", "windows").apply();
        windowWentFullScreen = false;
        if (ytMode != YT_NORMAL) setYtMode(YT_NORMAL);
        ytCard.setVisibility(View.VISIBLE);
        mapCard.setVisibility(View.VISIBLE);
        if (customView != null) hideCustomView();

        // stop the web panels completely
        webView.evaluateJavascript("window.__carhomeHold=true;"
                + "document.querySelectorAll('video').forEach(function(v){try{v.pause()}catch(e){}})", null);
        handler.postDelayed(() -> {
            if (!windowsMode) return;
            webView.onPause();
            if (mapWeb != null) mapWeb.onPause();
            webView.pauseTimers();
        }, 300);

        if (ytHint == null) {
            ytHint = makeHint(R.drawable.ic_play, "YouTube opens here as a window\nTap to open", () -> openWindow(YT_PKG, ytFrame()));
            mapHint = makeHint(R.drawable.ic_nav, "Navigator opens here as a window\nTap to open", () -> openWindow(NAVI_PKG, mapContainer));
        }
        addOnTop(ytFrame(), ytHint);
        addOnTop(mapContainer, mapHint);

        for (int id : new int[]{R.id.ytBack, R.id.ytHome, R.id.ytExpand, R.id.mapChange, R.id.mapExpand}) {
            findViewById(id).setVisibility(View.GONE);
        }
        ytSub.setText("Real app · window");
        mapSub.setText("Yandex Navigator · window");
    }

    private void exitWindowsMode() {
        windowsMode = false;
        prefs.edit().putString("panel_mode", "web").apply();
        if (ytHint != null) ((ViewGroup) ytFrame()).removeView(ytHint);
        if (mapHint != null) mapContainer.removeView(mapHint);
        webView.resumeTimers();
        webView.onResume();
        if (mapWeb != null) mapWeb.onResume();
        webView.evaluateJavascript("window.__carhomeHold=false", null);
        for (int id : new int[]{R.id.ytBack, R.id.ytHome, R.id.ytExpand, R.id.mapChange, R.id.mapExpand}) {
            findViewById(id).setVisibility(View.VISIBLE);
        }
        ytSub.setText("Home");
        mapSub.setText(prefs.getInt("map_widget", -1) != -1 ? "Widget" : "Yandex · Traffic");
    }

    private View ytFrame() {
        return findViewById(R.id.ytFrame);
    }

    private static void addOnTop(View container, View child) {
        ViewGroup g = (ViewGroup) container;
        if (child.getParent() != null) ((ViewGroup) child.getParent()).removeView(child);
        g.addView(child, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        child.setElevation(dpStatic(container, 2));
    }

    private static float dpStatic(View v, float x) {
        return x * v.getResources().getDisplayMetrics().density;
    }

    /** Opens an app as a window exactly over the given panel area. */
    private void openWindow(String pkg, View area) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) {
            Toast.makeText(this, appLabel(pkg) + " is not installed", Toast.LENGTH_LONG).show();
            return;
        }
        if (area.getWidth() == 0) return;
        int[] loc = new int[2];
        area.getLocationOnScreen(loc);
        android.graphics.Rect r = new android.graphics.Rect(loc[0], loc[1],
                loc[0] + area.getWidth(), loc[1] + area.getHeight());
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
        o.setLaunchBounds(r);
        lastWindowLaunch = SystemClock.elapsedRealtime();
        try {
            Bundle b = o.toBundle();
            // Android 9+ ignores the bounds on a normal full-screen display unless the
            // freeform windowing mode (5) is requested too.
            if (b != null) b.putInt("android.activity.windowingMode", 5);
            startActivity(i, b);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open " + appLabel(pkg), Toast.LENGTH_LONG).show();
        }
    }

    /** Navigator first, YouTube 0.7 s later, so the head unit isn't hit by both at once. */
    private void openWindows() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastOpenAll < 3000) return;
        lastOpenAll = now;
        openWindow(NAVI_PKG, mapContainer);
        handler.postDelayed(() -> {
            if (windowsMode) openWindow(YT_PKG, ytFrame());
        }, 700);
    }

    private void chooseWindowsMode() {
        if (freeformEnabled()) {
            enterWindowsMode();
            handler.postDelayed(this::openWindows, 400);
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Floating windows are off")
                .setMessage("Turn them on once:\n\n"
                        + "Settings → Для разработчиков → turn on\n"
                        + "• Включить окна произвольной формы (freeform windows)\n"
                        + "• Изменение размера в многооконном режиме (force resizable)\n"
                        + "then restart the head unit.\n\n"
                        + "Or from a laptop with ADB:\n"
                        + "adb shell settings put global enable_freeform_support 1\n"
                        + "adb shell settings put global force_resizable_activities 1\n"
                        + "adb reboot")
                .setPositiveButton("Try anyway", (d, w) -> {
                    enterWindowsMode();
                    handler.postDelayed(this::openWindows, 400);
                })
                .setNeutralButton("Open settings", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
                    } catch (Exception e) {
                        Toast.makeText(this, "Developer options are locked: tap the build number 7 times first",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Asked once after this update, so the windows mode is not hidden behind the clock. */
    private void offerWindowsOnce() {
        if (windowsMode || isFinishing() || prefs.getBoolean("windows_offered", false)) return;
        prefs.edit().putBoolean("windows_offered", true).apply();
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Use the real YouTube and Navigator?")
                .setMessage("They open as floating windows over the two panels. "
                        + "You can change this any time: tap the clock.")
                .setPositiveButton("Turn on", (d, w) -> chooseWindowsMode())
                .setNegativeButton("Not now", null)
                .show();
    }

    /** Tap on the clock: settings. */
    private void showSettings() {
        String[] items = {
                (windowsMode ? "   " : "✓ ") + "YouTube & map in Car Home panels (web)",
                (windowsMode ? "✓ " : "   ") + "Real YouTube & Navigator in floating windows",
                "Check for updates",
                "Version " + updater.currentVersionName() + " · Android API " + android.os.Build.VERSION.SDK_INT
                        + " · freeform " + (freeformEnabled() ? "ON" : "OFF")
        };
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Car Home settings")
                .setItems(items, (d, which) -> {
                    if (which == 0 && windowsMode) {
                        exitWindowsMode();
                        Toast.makeText(this, "Close the YouTube and Navigator windows with their ✕",
                                Toast.LENGTH_LONG).show();
                    } else if (which == 1 && !windowsMode) {
                        chooseWindowsMode();
                    } else if (which == 2) {
                        updater.check(true);
                    }
                })
                .show();
    }

    private final Runnable updateLoop = new Runnable() {
        @Override
        public void run() {
            updater.check(false);
            handler.postDelayed(this, 3L * 3600 * 1000);
        }
    };

    // ---------------------------------------------------------------- YouTube views: normal / theater / full screen

    static final int YT_NORMAL = 0, YT_THEATER = 1, YT_FULL = 2;
    private int ytMode = YT_NORMAL;
    private View[] gadgetCards;
    private ViewGroup.LayoutParams[] gadgetParams;
    private ViewGroup.LayoutParams ytCardParams, ytFrameParams;
    private LinearLayout theaterTopRow;

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static void size(View v, int w, int h) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        lp.width = w;
        lp.height = h;
        v.setLayoutParams(lp);
    }

    /** Size button: Normal → Theater → Full screen → Normal. */
    private void cycleYtMode() {
        int next = (ytMode + 1) % 3;
        changeLayout(() -> setYtMode(next));
        String[] names = {"Normal view", "Theater view", "Full screen · Back or the button on top to exit"};
        Toast.makeText(this, names[next], Toast.LENGTH_SHORT).show();
    }

    private void setYtMode(int mode) {
        LinearLayout row2 = findViewById(R.id.row2);
        LinearLayout side = findViewById(R.id.sideColumn);
        View main = findViewById(R.id.main);
        View header = findViewById(R.id.ytHeader);
        View frame = findViewById(R.id.ytFrame);
        View exitBtn = findViewById(R.id.btnExitFull);
        ImageView btn = findViewById(R.id.ytExpand);
        if (gadgetCards == null) {
            gadgetCards = new View[]{findViewById(R.id.clockCard), findViewById(R.id.gaugeCard),
                    findViewById(R.id.weatherCard), findViewById(R.id.musicCard)};
            gadgetParams = new ViewGroup.LayoutParams[gadgetCards.length];
            for (int i = 0; i < gadgetCards.length; i++) gadgetParams[i] = gadgetCards[i].getLayoutParams();
            ytCardParams = ytCard.getLayoutParams();
            ytFrameParams = frame.getLayoutParams();
        }
        ytMode = mode;

        // ---- back to the normal layout first
        for (View c : gadgetCards) {
            ViewGroup parent = (ViewGroup) c.getParent();
            if (parent != null) parent.removeView(c);
        }
        for (int i = 0; i < gadgetCards.length; i++) row2.addView(gadgetCards[i], gadgetParams[i]);
        side.removeAllViews();
        if (theaterTopRow != null) theaterTopRow.removeAllViews();
        side.setVisibility(View.GONE);
        row2.setVisibility(View.VISIBLE);
        dock.setVisibility(View.VISIBLE);
        mapCard.setVisibility(View.VISIBLE);
        ytCard.setVisibility(View.VISIBLE);
        header.setVisibility(View.VISIBLE);
        ytCard.setBackgroundResource(R.drawable.card);
        ytCard.setElevation(0);
        ytCard.setLayoutParams(ytCardParams);
        frame.setLayoutParams(ytFrameParams);
        frame.setClipToOutline(true);
        main.setPadding(dp(6), dp(6), dp(6), dp(6));
        exitBtn.setVisibility(View.GONE);
        setGadgetsCompact(false);
        btn.setImageResource(R.drawable.ic_fullscreen);

        if (mode == YT_THEATER) {
            // YouTube: full height, exactly 16:9. Right column: narrow map + compact gadgets.
            int availH = main.getHeight() - dp(12) - (dock.getHeight() + dp(12));
            int frameH = availH - dp(12 + 52 + 8);
            int cardW = Math.round(frameH * 16f / 9f) + dp(16);
            int maxW = main.getWidth() - dp(12) - dp(12) - dp(340);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    Math.min(cardW, maxW), ViewGroup.LayoutParams.MATCH_PARENT, 0);
            lp.setMargins(dp(6), dp(6), dp(6), dp(6));
            ytCard.setLayoutParams(lp);

            row2.removeAllViews();
            row2.setVisibility(View.GONE);
            if (theaterTopRow == null) {
                theaterTopRow = new LinearLayout(this);
                theaterTopRow.setOrientation(LinearLayout.HORIZONTAL);
            }
            theaterTopRow.addView(gadgetCards[0], cardLp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            theaterTopRow.addView(gadgetCards[1], cardLp(dp(100), ViewGroup.LayoutParams.MATCH_PARENT, 0));
            // weather moves into the clock card, so the map gets one card more of height
            side.addView(theaterTopRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(108)));
            row2.addView(gadgetCards[2], gadgetParams[2]); // parked, row2 is hidden
            side.addView(gadgetCards[3], cardLp(ViewGroup.LayoutParams.MATCH_PARENT, dp(68), 0));
            side.setVisibility(View.VISIBLE);
            setGadgetsCompact(true);
            btn.setImageResource(R.drawable.ic_fullscreen);
        } else if (mode == YT_FULL) {
            // Only the video: no header, no frame, no map, no gadgets, no dock.
            row2.setVisibility(View.GONE);
            dock.setVisibility(View.GONE);
            mapCard.setVisibility(View.GONE);
            header.setVisibility(View.GONE);
            ytCard.setBackground(null);
            ytCard.setElevation(0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            ytCard.setLayoutParams(lp);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
            frame.setLayoutParams(flp);
            frame.setClipToOutline(false);
            main.setPadding(0, 0, 0, 0);
            exitBtn.setAlpha(1f);
            exitBtn.setVisibility(View.VISIBLE);
            exitBtn.animate().alpha(0.35f).setStartDelay(3000).setDuration(600).start();
        }
        webView.evaluateJavascript("window.__carhomeFit&&window.__carhomeFit(" + (mode != YT_NORMAL) + ")", null);
    }

    private LinearLayout.LayoutParams cardLp(int w, int h, float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h, weight);
        lp.setMargins(dp(6), dp(6), dp(6), dp(6));
        return lp;
    }

    /** Smaller text and buttons for the theater-view side column. */
    private void setGadgetsCompact(boolean c) {
        tvTime.setTextSize(c ? 34 : 62);
        tvDate.setTextSize(c ? 11 : 14);
        tvWeatherTemp.setTextSize(c ? 28 : 44);
        tvWeatherText.setTextSize(c ? 11 : 13);
        tvCity.setTextSize(c ? 11 : 13);
        tvHiLo.setVisibility(c ? View.GONE : View.VISIBLE);
        tvWeatherText.setVisibility(c ? View.GONE : View.VISIBLE);
        findViewById(R.id.clockWx).setVisibility(c ? View.VISIBLE : View.GONE);
        tvArtist.setVisibility(c ? View.GONE : View.VISIBLE);
        // narrow map header: no subtitle, no widget button, icon-only Navigate
        mapSub.setVisibility(c ? View.GONE : View.VISIBLE);
        findViewById(R.id.mapChange).setVisibility(c ? View.GONE : View.VISIBLE);
        findViewById(R.id.navLabel).setVisibility(c ? View.GONE : View.VISIBLE);
        View nav = findViewById(R.id.mapOpen);
        nav.setPadding(dp(c ? 11 : 12), 0, dp(c ? 11 : 16), 0);
        compactDate = c;
        handler.removeCallbacks(tick);
        handler.post(tick);
        size(ivWeather, dp(c ? 44 : 68), dp(c ? 44 : 68));
        tvTrack.setTextSize(c ? 14 : 19);
        tvArtist.setTextSize(c ? 12 : 14);
        ivArt.setVisibility(c ? View.GONE : View.VISIBLE);
        View prev = findViewById(R.id.btnPrev), next = findViewById(R.id.btnNext);
        size(prev, dp(c ? 34 : 50), dp(c ? 34 : 50));
        size(next, dp(c ? 34 : 50), dp(c ? 34 : 50));
        size(btnPlay, dp(c ? 44 : 64), dp(c ? 44 : 64));
        int sp = dp(c ? 9 : 13), pp = dp(c ? 12 : 17);
        prev.setPadding(sp, sp, sp, sp);
        next.setPadding(sp, sp, sp, sp);
        btnPlay.setPadding(pp, pp, pp, pp);
        View music = findViewById(R.id.musicCard);
        music.setPadding(dp(c ? 12 : 16), 0, dp(c ? 8 : 14), 0);
        View info = findViewById(R.id.musicInfo);
        ((ViewGroup.MarginLayoutParams) info.getLayoutParams()).setMarginStart(dp(c ? 0 : 14));
        info.requestLayout();
    }

    /**
     * Changes the panel layout without breaking the video: remembers whether it was
     * playing, applies the change, then lets YouTube re-measure and resumes it.
     */
    private void changeLayout(Runnable change) {
        final boolean[] done = {false};
        webView.evaluateJavascript("window.__carhomeState?window.__carhomeState():'idle'", r -> {
            if (done[0]) return;
            done[0] = true;
            applyLayout(change, r != null && r.contains("playing"));
        });
        // a busy or frozen YouTube page must never block the buttons
        handler.postDelayed(() -> {
            if (done[0]) return;
            done[0] = true;
            applyLayout(change, false);
        }, 400);
    }

    private void applyLayout(Runnable change, boolean playing) {
        change.run();
        if (ytCard.getVisibility() != View.VISIBLE) {
            if (playing) resumeYtWhenShown = true;
        } else if (playing || resumeYtWhenShown) {
            resumeYtWhenShown = false;
            webView.postDelayed(() -> webView.evaluateJavascript(
                    "window.__carhomeResume&&window.__carhomeResume()", null), 800);
        }
        mapContainer.postDelayed(this::resizeWidget, 300);
    }

    static String chromeUserAgent(String ua) {
        if (ua == null) return null;
        return ua.replace("; wv", "").replaceAll("Version/\\d+(\\.\\d+)* ", "");
    }

    /** Dock YouTube button: pause the panel's video, then open the real YouTube app. */
    private void launchYouTubeApp() {
        webView.evaluateJavascript("window.__carhomeHold=true;"
                + "document.querySelectorAll('video').forEach(function(v){try{v.pause()}catch(e){}})", null);
        resumeYtWhenShown = false;
        launchPackage(YT_PKG);
    }

    /** Panel ↗ button: pause the panel and continue the same video in the YouTube app. */
    private void openInYouTubeApp() {
        final String url = webView.getUrl();
        webView.evaluateJavascript(
                "(function(){var v=document.querySelectorAll('video');for(var i=0;i<v.length;i++){try{v[i].pause()}catch(e){}}"
                        + "var m=document.querySelector('video');return m?Math.floor(m.currentTime):0})()", r -> {
            int t = 0;
            try {
                t = Integer.parseInt(r == null ? "0" : r.trim());
            } catch (Exception ignored) {
            }
            Intent i = null;
            if (url != null && (url.contains("/watch") || url.contains("/shorts/"))) {
                String u = url.replace("://m.youtube.com", "://www.youtube.com");
                if (t > 5 && url.contains("/watch")) u += (u.contains("?") ? "&" : "?") + "t=" + t;
                i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u));
                i.setPackage(YT_PKG);
            }
            if (i != null && i.resolveActivity(getPackageManager()) != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } else {
                launchPackage(YT_PKG);
            }
        });
    }

    private void hideCustomView() {
        if (customView == null) return;
        fullscreen.removeView(customView);
        fullscreen.setVisibility(View.GONE);
        customView = null;
        if (customCallback != null) customCallback.onCustomViewHidden();
        customCallback = null;
    }

    @Override
    protected void onPause() {
        super.onPause();
        String url = webView.getUrl();
        if (url != null) prefs.edit().putString("yt_last", url).apply();
        // The video keeps playing while another app is open, but Car Home stops
        // forcing it to resume, so it never fights an app that takes the sound.
        webView.evaluateJavascript("window.__carhomeHold=true", null);
    }

    // ---------------------------------------------------------------- map panel (hosts an app widget)

    private void setupMap() {
        widgetManager = AppWidgetManager.getInstance(this);
        widgetHost = new AppWidgetHost(getApplicationContext(), HOST_ID);

        int id = prefs.getInt("map_widget", -1);
        if (id != -1 && widgetManager.getAppWidgetInfo(id) != null) {
            showWidget(id);
        } else {
            showWebMap();
        }

        findViewById(R.id.mapChange).setOnClickListener(v -> pickWidget());
        findViewById(R.id.mapOpen).setOnClickListener(v -> {
            if (windowsMode) openWindow(NAVI_PKG, mapContainer);
            else launchPackage(NAVI_PKG);
        });
        findViewById(R.id.mapExpand).setOnClickListener(v -> changeLayout(() -> {
            if (ytMode != YT_NORMAL) setYtMode(YT_NORMAL);
            mapCard.setVisibility(View.VISIBLE);
            ytCard.setVisibility(ytCard.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        }));
    }

    private void showMapPlaceholder() {
        showWebMap();
    }

    /** Live Yandex map (with traffic) inside the panel, centred on the car. */
    private void showWebMap() {
        mapContainer.removeAllViews();
        mapSub.setText("Yandex · Traffic");
        if (mapWeb == null) {
            mapWeb = new WebView(this);
            WebSettings ws = mapWeb.getSettings();
            ws.setJavaScriptEnabled(true);
            ws.setDomStorageEnabled(true);
            ws.setGeolocationEnabled(true);
            ws.setUserAgentString(chromeUserAgent(ws.getUserAgentString()));
            mapWeb.setBackgroundColor(Color.parseColor("#1B1F25"));
            mapWeb.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    String scheme = request.getUrl().getScheme();
                    return !("http".equals(scheme) || "https".equals(scheme));
                }

                @Override
                public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                    view.evaluateJavascript(mapFollowJs, null);
                }

                @Override
                public void onPageCommitVisible(WebView view, String url) {
                    view.evaluateJavascript(mapFollowJs, null);
                }

                @Override
                public void onPageFinished(WebView view, String url) {
                    view.evaluateJavascript(mapFollowJs, null);
                    mapLoadedAt = SystemClock.elapsedRealtime();
                    if (lastLocation != null) feedMap(lastLocation);
                }
            });
            mapWeb.setWebChromeClient(new WebChromeClient() {
                @Override
                public void onGeolocationPermissionsShowPrompt(String origin,
                        android.webkit.GeolocationPermissions.Callback callback) {
                    callback.invoke(origin, true, false);
                }
            });
            loadWebMap();
        }
        ViewGroup parent = (ViewGroup) mapWeb.getParent();
        if (parent != null) parent.removeView(mapWeb);
        mapContainer.addView(mapWeb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void loadWebMap() {
        if (mapWeb == null) return;
        double lat = lastLocation != null ? lastLocation.getLatitude() : DEFAULT_LAT;
        double lon = lastLocation != null ? lastLocation.getLongitude() : DEFAULT_LON;
        mapWeb.loadUrl(String.format(Locale.US,
                "https://yandex.uz/map-widget/v1/?l=map%%2Ctrf&ll=%.6f%%2C%.6f&z=16&lang=ru_RU&theme=dark", lon, lat));
        webMapCentred = lastLocation != null;
        mapLoadedFor = lastLocation;
        mapLoadedAt = 0;
    }

    /** Passes a GPS fix to the map page, which then follows the car. */
    private void feedMap(Location l) {
        if (windowsMode || mapWeb == null || mapWeb.getParent() == null || mapLoadedAt == 0) return;
        mapWeb.evaluateJavascript(String.format(Locale.US,
                "window.__carhomePos?window.__carhomePos(%.6f,%.6f,%.1f,%s,%s):'nobutton'",
                l.getLatitude(), l.getLongitude(), l.hasAccuracy() ? l.getAccuracy() : 30f,
                l.hasBearing() ? String.valueOf(l.getBearing()) : "null",
                l.hasSpeed() ? String.valueOf(l.getSpeed()) : "null"), r -> {
            // Fallback if Yandex changes its page: reload around the car, but not often
            if (r != null && r.contains("nobutton") && mapLoadedFor != null
                    && mapLoadedFor.distanceTo(l) > 400
                    && SystemClock.elapsedRealtime() - mapLoadedAt > 30000) loadWebMap();
        });
    }

    private void pickWidget() {
        final List<AppWidgetProviderInfo> all = new ArrayList<>(widgetManager.getInstalledProviders());
        final PackageManager pm = getPackageManager();
        // Yandex Navigator / Yandex Maps first
        Collections.sort(all, (a, b) -> {
            int ra = rank(a.provider.getPackageName()), rb = rank(b.provider.getPackageName());
            if (ra != rb) return ra - rb;
            return a.loadLabel(pm).compareToIgnoreCase(b.loadLabel(pm));
        });
        String[] labels = new String[all.size() + 1];
        labels[0] = "Yandex map — live, with traffic (default)";
        for (int i = 0; i < all.size(); i++) {
            AppWidgetProviderInfo info = all.get(i);
            String app;
            try {
                app = pm.getApplicationLabel(pm.getApplicationInfo(info.provider.getPackageName(), 0)).toString();
            } catch (Exception e) {
                app = info.provider.getPackageName();
            }
            labels[i + 1] = app + " — " + info.loadLabel(pm);
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("What should the map panel show?")
                .setItems(labels, (d, which) -> {
                    if (which == 0) useWebMap();
                    else bindWidget(all.get(which - 1));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void useWebMap() {
        int old = prefs.getInt("map_widget", -1);
        if (old != -1) widgetHost.deleteAppWidgetId(old);
        prefs.edit().putInt("map_widget", -1).apply();
        showWebMap();
    }

    private static int rank(String pkg) {
        if (pkg.startsWith(NAVI_PKG)) return 0;
        if (pkg.startsWith("ru.yandex")) return 1;
        return 2;
    }

    private void bindWidget(AppWidgetProviderInfo info) {
        int id = widgetHost.allocateAppWidgetId();
        pendingWidgetId = id;
        boolean ok = false;
        try {
            ok = widgetManager.bindAppWidgetIdIfAllowed(id, info.provider);
        } catch (Exception ignored) {
        }
        if (ok) {
            configureWidget(id, info);
        } else {
            Intent i = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
            i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
            try {
                startActivityForResult(i, REQ_BIND);
            } catch (Exception e) {
                widgetHost.deleteAppWidgetId(id);
                Toast.makeText(this, "This system does not allow adding widgets", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void configureWidget(int id, AppWidgetProviderInfo info) {
        if (info != null && info.configure != null) {
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIG, null);
                return;
            } catch (Exception ignored) {
            }
        }
        finishWidget(id);
    }

    private void finishWidget(int id) {
        int old = prefs.getInt("map_widget", -1);
        if (old != -1 && old != id) widgetHost.deleteAppWidgetId(old);
        prefs.edit().putInt("map_widget", id).apply();
        showWidget(id);
    }

    private void showWidget(int id) {
        AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
        if (info == null) {
            showMapPlaceholder();
            return;
        }
        AppWidgetHostView hv = widgetHost.createView(getApplicationContext(), id, info);
        mapSub.setText(info.loadLabel(getPackageManager()));
        hv.setPadding(0, 0, 0, 0);
        mapContainer.removeAllViews();
        mapContainer.addView(hv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mapContainer.post(this::resizeWidget);
    }

    private void resizeWidget() {
        int id = prefs.getInt("map_widget", -1);
        if (id == -1 || mapContainer.getWidth() == 0) return;
        float density = getResources().getDisplayMetrics().density;
        int w = (int) (mapContainer.getWidth() / density);
        int h = (int) (mapContainer.getHeight() / density);
        Bundle o = new Bundle();
        o.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w);
        o.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w);
        o.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h);
        o.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h);
        try {
            widgetManager.updateAppWidgetOptions(id, o);
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- music

    private void setupMusicButtons() {
        findViewById(R.id.btnPrev).setOnClickListener(v -> mediaCommand(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        btnPlay.setOnClickListener(v -> mediaCommand(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        findViewById(R.id.btnNext).setOnClickListener(v -> mediaCommand(KeyEvent.KEYCODE_MEDIA_NEXT));
        findViewById(R.id.musicInfo).setOnClickListener(v -> {
            if (!mediaAccess) {
                try {
                    startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(this, "Notification access settings not found", Toast.LENGTH_LONG).show();
                }
            } else if (mediaController != null && mediaController.getPackageName() != null) {
                launchPackage(mediaController.getPackageName());
            }
        });
    }

    private void setupMediaSessions() {
        sessionManager = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
        ComponentName cn = new ComponentName(this, MediaListener.class);
        try {
            List<MediaController> list = sessionManager.getActiveSessions(cn);
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, cn, handler);
            mediaAccess = true;
            updateSessions(list);
        } catch (SecurityException e) {
            mediaAccess = false;
            tvTrack.setText("Music");
            tvArtist.setText("Tap here to show song names");
        }
    }

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener = this::updateSessions;

    private void updateSessions(List<MediaController> list) {
        if (mediaController != null) mediaController.unregisterCallback(mediaCallback);
        mediaController = null;
        if (list != null && !list.isEmpty()) {
            mediaController = list.get(0);
            for (MediaController mc : list) {
                PlaybackState st = mc.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                    mediaController = mc;
                    break;
                }
            }
        }
        if (mediaController != null) mediaController.registerCallback(mediaCallback, handler);
        refreshMedia();
    }

    private final MediaController.Callback mediaCallback = new MediaController.Callback() {
        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            refreshMedia();
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            refreshMedia();
        }

        @Override
        public void onSessionDestroyed() {
            if (mediaController != null) mediaController.unregisterCallback(this);
            mediaController = null;
            refreshMedia();
        }
    };

    private void refreshMedia() {
        if (!mediaAccess) return;
        if (mediaController == null) {
            tvTrack.setText("Nothing playing");
            tvArtist.setText("");
            btnPlay.setImageResource(R.drawable.ic_play);
            showArt(null);
            pbMusic.setProgress(0);
            return;
        }
        MediaMetadata md = mediaController.getMetadata();
        String title = md != null ? md.getString(MediaMetadata.METADATA_KEY_TITLE) : null;
        String artist = md != null ? md.getString(MediaMetadata.METADATA_KEY_ARTIST) : null;
        tvTrack.setText(title != null && !title.isEmpty() ? title : appLabel(mediaController.getPackageName()));
        tvArtist.setText(artist != null ? artist : "");
        tvTrack.setSelected(true);
        btnPlay.setImageResource(isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
        android.graphics.Bitmap art = null;
        if (md != null) {
            art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        }
        showArt(art);
        updateMusicProgress();
    }

    private void showArt(android.graphics.Bitmap art) {
        if (art != null) {
            ivArt.setPadding(0, 0, 0, 0);
            ivArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
            ivArt.setImageBitmap(art);
        } else {
            int p = (int) (23 * getResources().getDisplayMetrics().density);
            ivArt.setPadding(p, p, p, p);
            ivArt.setScaleType(ImageView.ScaleType.FIT_CENTER);
            ivArt.setImageResource(R.drawable.ic_music);
        }
    }

    private void updateMusicProgress() {
        if (mediaController == null || pbMusic == null) return;
        MediaMetadata md = mediaController.getMetadata();
        PlaybackState st = mediaController.getPlaybackState();
        long dur = md != null ? md.getLong(MediaMetadata.METADATA_KEY_DURATION) : 0;
        if (dur <= 0 || st == null) {
            pbMusic.setProgress(0);
            return;
        }
        long pos = st.getPosition();
        if (st.getState() == PlaybackState.STATE_PLAYING) {
            pos += (long) ((SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
        }
        pbMusic.setProgress((int) Math.max(0, Math.min(1000, pos * 1000 / dur)));
    }

    private boolean isPlaying() {
        if (mediaController == null) return false;
        PlaybackState st = mediaController.getPlaybackState();
        return st != null && st.getState() == PlaybackState.STATE_PLAYING;
    }

    private void mediaCommand(int keyCode) {
        if (mediaController != null) {
            MediaController.TransportControls t = mediaController.getTransportControls();
            if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) t.skipToNext();
            else if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) t.skipToPrevious();
            else if (isPlaying()) t.pause();
            else t.play();
            return;
        }
        // no session info: send a media key, the active player (e.g. Bluetooth music) receives it
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        long now = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
    }

    // ---------------------------------------------------------------- dock

    private String dockSlot(int i) {
        String def = "";
        if (i == 0) def = NAVI_PKG;
        else if (i == 1) def = YT_PKG;
        else if (i == DOCK_SLOTS - 1) def = APPS_SLOT;
        return prefs.getString("dock_" + i, def);
    }

    private void buildDock() {
        dock.removeAllViews();
        float d = getResources().getDisplayMetrics().density;
        boolean addShown = false;
        for (int i = 0; i < DOCK_SLOTS; i++) {
            final int slot = i;
            final String pkg = dockSlot(i);
            // one "Add" button is enough; the other empty slots stay hidden
            if (pkg.isEmpty()) {
                if (addShown) continue;
                addShown = true;
            }

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            Drawable tileBg = getDrawable(R.drawable.btn).mutate();
            tileBg.setAlpha(0);
            item.setBackground(tileBg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins((int) (4 * d), (int) (5 * d), (int) (4 * d), (int) (5 * d));
            item.setLayoutParams(lp);
            item.setOnTouchListener((v, e) -> {
                if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) v.getBackground().setAlpha(255);
                else if (e.getAction() == android.view.MotionEvent.ACTION_UP
                        || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) v.getBackground().setAlpha(0);
                return false;
            });

            ImageView icon = new ImageView(this);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams((int) (46 * d), (int) (46 * d));
            icon.setLayoutParams(ilp);

            TextView label = new TextView(this);
            label.setTextColor(0xFFA3ABB8);
            label.setTextSize(12);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            label.setPadding((int) (4 * d), (int) (4 * d), (int) (4 * d), 0);

            int pad = (int) (12 * d);
            if (APPS_SLOT.equals(pkg)) {
                icon.setBackgroundResource(R.drawable.dock_tile);
                icon.setPadding(pad, pad, pad, pad);
                icon.setImageResource(R.drawable.ic_apps);
                label.setText("All apps");
            } else if (pkg.isEmpty() || !isInstalled(pkg)) {
                icon.setBackgroundResource(R.drawable.dock_add);
                icon.setPadding(pad, pad, pad, pad);
                icon.setImageResource(R.drawable.ic_add);
                icon.setColorFilter(0x8CFFFFFF);
                label.setText(pkg.isEmpty() ? "Add" : "Not installed");
            } else {
                Drawable dr = appIcon(pkg);
                if (dr != null) icon.setImageDrawable(dr);
                label.setText(appLabel(pkg));
            }
            item.addView(icon);
            item.addView(label);

            item.setOnClickListener(v -> {
                lastWindowLaunch = 0;
                if (APPS_SLOT.equals(pkg)) {
                    startActivity(new Intent(this, AppsActivity.class));
                } else if (pkg.isEmpty() || !isInstalled(pkg)) {
                    pickDockApp(slot);
                } else {
                    if (windowsMode && YT_PKG.equals(pkg)) openWindow(YT_PKG, ytFrame());
                    else if (windowsMode && NAVI_PKG.equals(pkg)) openWindow(NAVI_PKG, mapContainer);
                    else if (YT_PKG.equals(pkg)) launchYouTubeApp();
                    else launchPackage(pkg);
                }
            });
            item.setOnLongClickListener(v -> {
                pickDockApp(slot);
                return true;
            });
            dock.addView(item);
        }
    }

    private void pickDockApp(int slot) {
        pendingDockSlot = slot;
        Intent i = new Intent(this, AppsActivity.class);
        i.putExtra(AppsActivity.EXTRA_PICK, true);
        startActivityForResult(i, REQ_PICK_APP);
    }

    // ---------------------------------------------------------------- results

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_BIND) {
            if (resultCode == RESULT_OK && pendingWidgetId != -1) {
                configureWidget(pendingWidgetId, widgetManager.getAppWidgetInfo(pendingWidgetId));
            } else if (pendingWidgetId != -1) {
                widgetHost.deleteAppWidgetId(pendingWidgetId);
            }
        } else if (requestCode == REQ_CONFIG) {
            if (resultCode == RESULT_OK && pendingWidgetId != -1) {
                finishWidget(pendingWidgetId);
            } else if (pendingWidgetId != -1) {
                widgetHost.deleteAppWidgetId(pendingWidgetId);
            }
        } else if (requestCode == REQ_PICK_APP) {
            if (resultCode == RESULT_OK && data != null && pendingDockSlot >= 0) {
                String pkg = data.getStringExtra(AppsActivity.EXTRA_PACKAGE);
                if (pkg != null) {
                    prefs.edit().putString("dock_" + pendingDockSlot, pkg).apply();
                    buildDock();
                }
            }
            pendingDockSlot = -1;
        }
    }

    // ---------------------------------------------------------------- helpers

    private boolean isInstalled(String pkg) {
        return getPackageManager().getLaunchIntentForPackage(pkg) != null;
    }

    private Drawable appIcon(String pkg) {
        try {
            return getPackageManager().getApplicationIcon(pkg);
        } catch (Exception e) {
            return null;
        }
    }

    private String appLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private void launchPackage(String pkg) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) {
            Toast.makeText(this, appLabel(pkg) + " is not installed", Toast.LENGTH_LONG).show();
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }
}
