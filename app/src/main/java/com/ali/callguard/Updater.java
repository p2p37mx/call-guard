package com.ali.callguard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** تحديث التطبيق من صفحة Releases بالـGitHub مع نسبة التنزيل */
public class Updater {
    static final String API = "https://api.github.com/repos/p2p37mx/call-guard/releases/latest";

    final Activity a;
    Updater(Activity a) { this.a = a; }

    static int currentVersion(Activity a) {
        try { return (int) a.getPackageManager().getPackageInfo(a.getPackageName(), 0).getLongVersionCode(); }
        catch (Exception e) { return 0; }
    }

    void check() {
        AlertDialog wait = new AlertDialog.Builder(a).setMessage("جاري فحص التحديث...").setCancelable(false).show();
        new Thread(() -> {
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(API).openConnection();
                con.setRequestProperty("Accept", "application/vnd.github+json");
                con.setConnectTimeout(15000);
                con.setReadTimeout(20000);
                String body = readAll(con.getInputStream());
                JSONObject j = new JSONObject(body);
                String tag = j.optString("tag_name", "").replaceAll("[^0-9]", "");
                int latest = tag.isEmpty() ? 0 : Integer.parseInt(tag);
                String url = null;
                long size = 0;
                JSONArray as = j.optJSONArray("assets");
                if (as != null) for (int i = 0; i < as.length(); i++) {
                    JSONObject o = as.getJSONObject(i);
                    if (o.optString("name").endsWith(".apk")) { url = o.optString("browser_download_url"); size = o.optLong("size"); break; }
                }
                final String fUrl = url;
                final long fSize = size;
                a.runOnUiThread(() -> {
                    wait.dismiss();
                    int cur = currentVersion(a);
                    if (latest <= cur || fUrl == null) {
                        new AlertDialog.Builder(a).setMessage("عندك آخر نسخة ✅ (نسخة " + cur + ")")
                                .setPositiveButton("تمام", null).show();
                    } else {
                        new AlertDialog.Builder(a)
                                .setTitle("أكو تحديث جديد")
                                .setMessage("نسختك: " + cur + "\nالنسخة الجديدة: " + latest
                                        + (fSize > 0 ? "\nالحجم: " + String.format("%.1f", fSize / 1048576.0) + " ميگا" : ""))
                                .setPositiveButton("تحديث", (d, w) -> download(fUrl))
                                .setNegativeButton("بعدين", null).show();
                    }
                });
            } catch (Exception e) {
                a.runOnUiThread(() -> {
                    wait.dismiss();
                    toast("ما گدرت أفحص، تأكد من الإنترنت");
                });
            }
        }).start();
    }

    void download(String url) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            toast("فعّل \"السماح من هذا المصدر\" وارجع اضغط تحديث");
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
            } catch (Exception ignored) { }
            return;
        }

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (20 * a.getResources().getDisplayMetrics().density);
        box.setPadding(p, p, p, p / 2);
        TextView pct = new TextView(a);
        pct.setText("0%");
        pct.setTextSize(28);
        pct.setGravity(Gravity.CENTER);
        TextView mb = new TextView(a);
        mb.setGravity(Gravity.CENTER);
        mb.setText("جاري الاتصال...");
        ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        box.addView(pct);
        box.addView(bar);
        box.addView(mb);
        final boolean[] cancelled = {false};
        AlertDialog dlg = new AlertDialog.Builder(a).setTitle("تنزيل التحديث").setView(box)
                .setCancelable(false)
                .setNegativeButton("إلغاء", (d, w) -> cancelled[0] = true).show();

        new Thread(() -> {
            try {
                File dir = new File(a.getCacheDir(), "upd");
                dir.mkdirs();
                File apk = new File(dir, "WhatsAppHelper-update.apk");
                HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
                con.setInstanceFollowRedirects(true);
                con.setConnectTimeout(20000);
                con.setReadTimeout(30000);
                long total = con.getContentLengthLong();
                long done = 0, lastT = 0;
                try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(apk)) {
                    byte[] b = new byte[16384];
                    int n;
                    while ((n = in.read(b)) > 0) {
                        if (cancelled[0]) return;
                        out.write(b, 0, n);
                        done += n;
                        long now = System.currentTimeMillis();
                        if (now - lastT > 120) {
                            lastT = now;
                            final long d = done, t = total;
                            a.runOnUiThread(() -> show(pct, bar, mb, d, t));
                        }
                    }
                }
                final long d = done;
                a.runOnUiThread(() -> {
                    show(pct, bar, mb, d, d);
                    dlg.dismiss();
                    install(apk);
                });
            } catch (Exception e) {
                a.runOnUiThread(() -> {
                    dlg.dismiss();
                    if (!cancelled[0]) toast("فشل التنزيل، حاول مرة ثانية");
                });
            }
        }).start();
    }

    private void show(TextView pct, ProgressBar bar, TextView mb, long done, long total) {
        int percent = total > 0 ? (int) (done * 100 / total) : 0;
        pct.setText(percent + "%");
        bar.setProgress(percent);
        mb.setText(String.format("%.1f / %.1f ميگا", done / 1048576.0, Math.max(total, done) / 1048576.0));
    }

    private void install(File apk) {
        try {
            Uri u = FileProvider.getUriForFile(a, "com.ali.callguard.files", apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            toast("ما گدرت أفتح التثبيت");
        }
    }

    private static String readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }

    private void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_LONG).show(); }
}
