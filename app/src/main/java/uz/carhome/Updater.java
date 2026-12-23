package uz.carhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Online updates from the car: reads version.json from the repo's build-output
 * branch, downloads CarHome.apk, checks its SHA-256, and installs it with
 * Android's package installer (Android shows its own Install confirmation).
 * Android also refuses any APK not signed with Car Home's own key.
 */
public class Updater {

    static final String BASE = "https://raw.githubusercontent.com/Akmalkhon94/CarHome/build-output/";
    static final String ACTION_STATUS = "uz.carhome.INSTALL_STATUS";

    private final Activity act;
    private final SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean busy = false;
    private BroadcastReceiver receiver;

    Updater(Activity act, SharedPreferences prefs) {
        this.act = act;
        this.prefs = prefs;
    }

    long currentVersion() {
        try {
            return act.getPackageManager().getPackageInfo(act.getPackageName(), 0).getLongVersionCode();
        } catch (Exception e) {
            return 0;
        }
    }

    String currentVersionName() {
        try {
            return act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** manual: the user tapped "Check for updates" (always answers, ignores "Later"). */
    void check(final boolean manual) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            JSONObject v = null;
            String error = null;
            try {
                v = new JSONObject(new String(get(BASE + "version.json?t=" + System.currentTimeMillis()), "UTF-8"));
            } catch (Exception e) {
                error = "No internet or no update server";
            }
            final JSONObject info = v;
            final String err = error;
            ui.post(() -> {
                busy = false;
                if (act.isFinishing()) return;
                if (info == null) {
                    if (manual) Toast.makeText(act, err, Toast.LENGTH_LONG).show();
                    return;
                }
                long code = info.optLong("versionCode", 0);
                if (code <= currentVersion()) {
                    if (manual) Toast.makeText(act, "Car Home is up to date (" + currentVersionName() + ")",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                long laterUntil = prefs.getLong("update_later_" + code, 0);
                if (!manual && System.currentTimeMillis() < laterUntil) return;
                offer(info);
            });
        }).start();
    }

    private void offer(final JSONObject info) {
        long code = info.optLong("versionCode");
        String notes = info.optString("notes", "");
        new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Car Home update " + info.optString("versionName", String.valueOf(code)))
                .setMessage((notes.isEmpty() ? "" : notes + "\n\n") + "Installed now: " + currentVersionName())
                .setPositiveButton("Install", (d, w) -> install(info))
                .setNegativeButton("Later", (d, w) -> prefs.edit()
                        .putLong("update_later_" + code, System.currentTimeMillis() + 12L * 3600 * 1000).apply())
                .show();
    }

    private void install(final JSONObject info) {
        PackageManager pm = act.getPackageManager();
        if (!pm.canRequestPackageInstalls()) {
            Toast.makeText(act, "Allow Car Home to install updates, then tap Install again", Toast.LENGTH_LONG).show();
            try {
                act.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + act.getPackageName())));
            } catch (Exception ignored) {
            }
            return;
        }
        if (busy) return;
        busy = true;
        Toast.makeText(act, "Downloading update…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String err = null;
            try {
                File f = new File(act.getCacheDir(), "update.apk");
                String sha = download(BASE + "CarHome.apk?v=" + info.optLong("versionCode"), f);
                if (!sha.equalsIgnoreCase(info.optString("sha256"))) {
                    f.delete();
                    throw new Exception("Download damaged, try again");
                }
                installFile(f);
            } catch (Exception e) {
                err = e.getMessage() != null ? e.getMessage() : "Update failed";
            }
            final String error = err;
            ui.post(() -> {
                busy = false;
                if (error != null) Toast.makeText(act, error, Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private void installFile(File f) throws Exception {
        registerReceiver();
        PackageInstaller pi = act.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(act.getPackageName());
        p.setSize(f.length());
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("CarHome.apk", 0, f.length())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent i = new Intent(ACTION_STATUS).setPackage(act.getPackageName());
            PendingIntent pend = PendingIntent.getBroadcast(act, id, i, PendingIntent.FLAG_UPDATE_CURRENT);
            s.commit(pend.getIntentSender());
        }
    }

    private void registerReceiver() {
        if (receiver != null) return;
        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm != null) {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        act.startActivity(confirm);
                    }
                } else if (status != PackageInstaller.STATUS_SUCCESS) {
                    String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                    Toast.makeText(act, "Update not installed" + (msg != null ? ": " + msg : ""),
                            Toast.LENGTH_LONG).show();
                }
            }
        };
        act.registerReceiver(receiver, new IntentFilter(ACTION_STATUS));
    }

    void release() {
        if (receiver != null) {
            try {
                act.unregisterReceiver(receiver);
            } catch (Exception ignored) {
            }
            receiver = null;
        }
    }

    private static byte[] get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setUseCaches(false);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    /** Downloads to f and returns the file's SHA-256 in hex. */
    private static String download(String url, File f) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setUseCaches(false);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
                out.write(buf, 0, n);
            }
        } finally {
            c.disconnect();
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
