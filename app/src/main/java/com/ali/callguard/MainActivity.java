package com.ali.callguard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.content.res.ColorStateList;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {

    static final int GREEN = Color.parseColor("#128C7E");
    static final int GREEN_DARK = Color.parseColor("#075E54");
    static final int RED = Color.parseColor("#E53935");
    static final int GREY = Color.parseColor("#6B7280");
    static final int BG = Color.parseColor("#F2F5F4");

    LinearLayout root, exList, logList, warnBox, diagList;
    CheckBox cbWa, cbWb;
    boolean diagOpen = false;
    Button diagToggle;
    Switch sw;
    TextView statusTxt;
    EditText exInput;
    boolean updatingSwitch = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(0, 0, 0, dp(24));
        sv.addView(root);
        setContentView(sv);
        build();
    }

    // ================= بناء الواجهة =================
    void build() {
        // الترويسة
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackgroundColor(GREEN_DARK);
        head.setPadding(dp(20), dp(22), dp(20), dp(22));
        TextView t = text("مساعد الواتساب", 24, Color.WHITE, true);
        TextView s = text("يرفض مكالمات الواتساب تلقائياً وانت مشغول", 14, Color.parseColor("#CFE9E4"), false);
        head.addView(t);
        head.addView(s);
        root.addView(head);

        // تحذير الصلاحيات
        warnBox = new LinearLayout(this);
        warnBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(warnBox);

        // بطاقة التشغيل
        LinearLayout c1 = card();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text("وضع مشغول", 18, Color.BLACK, true));
        statusTxt = text("", 14, GREY, false);
        col.addView(statusTxt);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        sw = new Switch(this);
        sw.setScaleX(1.3f);
        sw.setScaleY(1.3f);
        int[][] st = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(st, new int[]{GREEN, Color.parseColor("#BDBDBD")}));
        sw.setTrackTintList(new ColorStateList(st, new int[]{Color.parseColor("#80128C7E"), Color.parseColor("#E0E0E0")}));
        sw.setOnCheckedChangeListener((v, on) -> {
            if (updatingSwitch) return;
            Store.setOn(this, on);
            refreshStatus();
        });
        row.addView(sw);
        c1.addView(row);
        TextView tip = text("تكدر تشغّله وتطفيه من الشريط اللي فوق (اسحب من فوق ← قلم التعديل ← ضيف زر \"مساعد الواتساب\")", 12, GREY, false);
        tip.setPadding(0, dp(10), 0, 0);
        c1.addView(tip);

        // بطاقة اختيار الواتساب
        LinearLayout ca = card();
        ca.addView(text("على أي واتساب يشتغل؟", 18, Color.BLACK, true));
        cbWa = new CheckBox(this);
        cbWa.setText("واتساب العادي");
        cbWa.setTextSize(16);
        cbWb = new CheckBox(this);
        cbWb.setText("واتساب الأعمال");
        cbWb.setTextSize(16);
        int[][] cst = {{android.R.attr.state_checked}, {}};
        ColorStateList ctl = new ColorStateList(cst, new int[]{GREEN, GREY});
        cbWa.setButtonTintList(ctl);
        cbWb.setButtonTintList(ctl);
        android.widget.CompoundButton.OnCheckedChangeListener appL = (v, on) -> {
            if (updatingSwitch) return;
            Store.setApps(this, cbWa.isChecked(), cbWb.isChecked());
        };
        cbWa.setOnCheckedChangeListener(appL);
        cbWb.setOnCheckedChangeListener(appL);
        ca.addView(cbWa);
        ca.addView(cbWb);

        // بطاقة الاستثناءات
        LinearLayout c2 = card();
        c2.addView(text("قائمة الاستثناءات", 18, Color.BLACK, true));
        c2.addView(text("هذول مكالماتهم تمر عادي. اكتب الاسم مثل ما محفوظ عندك بالتلفون، أو الرقم.", 13, GREY, false));
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setPadding(0, dp(10), 0, dp(6));
        exInput = new EditText(this);
        exInput.setHint("الاسم أو الرقم");
        exInput.setSingleLine(true);
        exInput.setInputType(InputType.TYPE_CLASS_TEXT);
        exInput.setTextDirection(View.TEXT_DIRECTION_RTL);
        addRow.addView(exInput, new LinearLayout.LayoutParams(0, -2, 1));
        Button add = button("إضافة", GREEN);
        add.setOnClickListener(v -> {
            String name = exInput.getText().toString();
            if (name.trim().isEmpty()) { toast("اكتب اسم أول"); return; }
            if (Store.addException(this, name)) { exInput.setText(""); toast("انضاف ✅"); }
            else toast("موجود من قبل");
        });
        addRow.addView(add);
        c2.addView(addRow);
        exList = new LinearLayout(this);
        exList.setOrientation(LinearLayout.VERTICAL);
        c2.addView(exList);

        // بطاقة السجل
        LinearLayout c3 = card();
        LinearLayout logHead = new LinearLayout(this);
        logHead.setOrientation(LinearLayout.HORIZONTAL);
        logHead.setGravity(Gravity.CENTER_VERTICAL);
        logHead.addView(text("سجل المكالمات", 18, Color.BLACK, true), new LinearLayout.LayoutParams(0, -2, 1));
        Button clr = flat("مسح السجل", RED);
        clr.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage("تريد تمسح كل السجل؟")
                .setPositiveButton("نعم", (d, w) -> Store.clearLog(this))
                .setNegativeButton("لا", null).show());
        logHead.addView(clr);
        c3.addView(logHead);
        logList = new LinearLayout(this);
        logList.setOrientation(LinearLayout.VERTICAL);
        c3.addView(logList);

        // بطاقة التحديث
        LinearLayout cu = card();
        LinearLayout ur = new LinearLayout(this);
        ur.setOrientation(LinearLayout.HORIZONTAL);
        ur.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout ucol = new LinearLayout(this);
        ucol.setOrientation(LinearLayout.VERTICAL);
        ucol.addView(text("التحديثات", 18, Color.BLACK, true));
        ucol.addView(text("نسختك الحالية: " + Updater.currentVersion(this), 13, GREY, false));
        ur.addView(ucol, new LinearLayout.LayoutParams(0, -2, 1));
        Button upd = button("تحديث", GREEN);
        upd.setOnClickListener(v -> new Updater(this).check());
        ur.addView(upd);
        cu.addView(ur);

        // بطاقة التشخيص
        LinearLayout cd = card();
        LinearLayout dh = new LinearLayout(this);
        dh.setOrientation(LinearLayout.HORIZONTAL);
        dh.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout dcol = new LinearLayout(this);
        dcol.setOrientation(LinearLayout.VERTICAL);
        dcol.addView(text("التشخيص", 18, Color.BLACK, true));
        dcol.addView(text("إذا مكالمة مرت وما انرفضت، انسخ هذا ودزه لـClaude", 12, GREY, false));
        dh.addView(dcol, new LinearLayout.LayoutParams(0, -2, 1));
        diagToggle = flat("عرض", GREEN);
        diagToggle.setOnClickListener(v -> { diagOpen = !diagOpen; refreshDiag(); });
        dh.addView(diagToggle);
        cd.addView(dh);
        diagList = new LinearLayout(this);
        diagList.setOrientation(LinearLayout.VERTICAL);
        cd.addView(diagList);

        // التطوير
        TextView dev = text("تطوير: علي حميد", 13, GREEN, true);
        dev.setGravity(Gravity.CENTER);
        dev.setPadding(0, dp(16), 0, 0);
        dev.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/9647703000874"))); }
            catch (Exception ignored) { }
        });
        root.addView(dev);
    }

    // ================= التحديث =================
    void refreshAll() {
        refreshWarnings();
        refreshStatus();
        refreshExceptions();
        refreshLog();
        refreshApps();
        refreshDiag();
    }

    void refreshApps() {
        updatingSwitch = true;
        cbWa.setChecked(Store.appSelected(this, Store.WA));
        cbWb.setChecked(Store.appSelected(this, Store.WB));
        updatingSwitch = false;
    }

    void refreshDiag() {
        diagList.removeAllViews();
        diagToggle.setText(diagOpen ? "إخفاء" : "عرض");
        if (!diagOpen) return;
        long conn = Store.lastConnected(this);
        SimpleDateFormat f = new SimpleDateFormat("hh:mm:ss a  yyyy/MM/dd", new Locale("ar", "IQ"));
        StringBuilder all = new StringBuilder();
        all.append("نسخة ").append(Updater.currentVersion(this))
                .append(" • الصلاحية: ").append(hasListenerAccess() ? "مفعلة" : "مو مفعلة")
                .append(" • التشغيل: ").append(Store.isOn(this) ? "شغال" : "طافي")
                .append("\nآخر اتصال للخدمة: ").append(conn == 0 ? "ولا مرة" : f.format(new Date(conn)))
                .append("\nأندرويد ").append(android.os.Build.VERSION.RELEASE).append(" • ").append(android.os.Build.MODEL);
        JSONArray d = Store.diag(this);
        if (d.length() == 0) all.append("\n\nبعد ما وصل أي إشعار مكالمة واتساب.");
        for (int i = 0; i < d.length(); i++) {
            JSONObject o = d.optJSONObject(i);
            if (o == null) continue;
            all.append("\n\n— ").append(f.format(new Date(o.optLong("t")))).append(" —\n").append(o.optString("m"));
        }
        final String txt = all.toString();
        TextView tv = text(txt, 12, Color.DKGRAY, false);
        tv.setTextIsSelectable(true);
        tv.setPadding(dp(10), dp(10), dp(10), dp(10));
        tv.setBackground(round(Color.parseColor("#F5F5F5"), 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        diagList.addView(tv, lp);
        LinearLayout br = new LinearLayout(this);
        br.setOrientation(LinearLayout.HORIZONTAL);
        Button copy = button("نسخ", GREEN);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("diag", txt));
            toast("انّسخ ✅");
        });
        br.addView(copy);
        Button clr = flat("مسح", RED);
        clr.setOnClickListener(v -> Store.clearDiag(this));
        br.addView(clr);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-2, -2);
        lp2.topMargin = dp(8);
        diagList.addView(br, lp2);
    }

    void askAppsFirstTime() {
        if (Store.appsChosen(this)) return;
        boolean[] sel = {true, true};
        new AlertDialog.Builder(this)
                .setTitle("اختار الواتساب")
                .setMultiChoiceItems(new String[]{"واتساب العادي", "واتساب الأعمال"}, sel,
                        (d, which, on) -> sel[which] = on)
                .setCancelable(false)
                .setPositiveButton("حفظ", (d, w) -> {
                    Store.setApps(this, sel[0], sel[1]);
                    refreshApps();
                })
                .show();
    }

    void refreshStatus() {
        boolean on = Store.isOn(this);
        updatingSwitch = true;
        sw.setChecked(on);
        updatingSwitch = false;
        if (!hasListenerAccess()) {
            statusTxt.setText("⚠️ يحتاج صلاحية الإشعارات حتى يشتغل");
            statusTxt.setTextColor(RED);
        } else if (on) {
            statusTxt.setText("شغّال — كل مكالمات الواتساب تنرفض");
            statusTxt.setTextColor(GREEN);
        } else {
            statusTxt.setText("طافي — المكالمات تجي عادي");
            statusTxt.setTextColor(GREY);
        }
    }

    void refreshWarnings() {
        warnBox.removeAllViews();
        if (!hasListenerAccess()) {
            LinearLayout w = card(warnBox);
            w.setBackground(round(Color.parseColor("#FFF3E0"), 14));
            w.addView(text("الخطوة 1: فعّل صلاحية قراءة الإشعارات", 16, Color.parseColor("#E65100"), true));
            w.addView(text("التطبيق يحتاجها حتى يشوف مكالمة الواتساب ويرفضها. بالصفحة اللي تنفتح فعّل \"مساعد الواتساب\".\n\nإذا طلعتلك رسالة \"إعداد مقيد\": روح لمعلومات التطبيق ← النقاط الثلاث فوق ← السماح بالإعدادات المقيدة، وارجع فعّلها.", 13, Color.DKGRAY, false));
            LinearLayout br = new LinearLayout(this);
            br.setOrientation(LinearLayout.HORIZONTAL);
            br.setPadding(0, dp(10), 0, 0);
            Button go = button("فتح الصلاحية", Color.parseColor("#E65100"));
            go.setOnClickListener(v -> {
                try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
                catch (Exception e) { toast("ما انفتحت، دورها بالإعدادات ← الإشعارات"); }
            });
            br.addView(go);
            Button info = flat("معلومات التطبيق", Color.parseColor("#E65100"));
            info.setOnClickListener(v -> {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                startActivity(i);
            });
            br.addView(info);
            w.addView(br);
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
            LinearLayout w = card(warnBox);
            w.addView(text("حتى ما يطفّيه توفير البطارية", 15, Color.BLACK, true));
            w.addView(text("اسمح للتطبيق يشتغل بالخلفية بدون قيود، حتى ما يوكف بعد فترة.", 13, GREY, false));
            Button bat = button("السماح", GREEN);
            bat.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = dp(8);
            w.addView(bat, lp);
        }
    }

    void refreshExceptions() {
        exList.removeAllViews();
        List<String> list = Store.exceptions(this);
        if (list.isEmpty()) {
            exList.addView(text("ماكو أحد بالقائمة — كل المكالمات تنرفض", 13, GREY, false));
            return;
        }
        for (String name : list) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(12), dp(4), dp(4), dp(4));
            r.setBackground(round(Color.parseColor("#E8F5F2"), 10));
            r.addView(text("✅  " + name, 16, Color.BLACK, false), new LinearLayout.LayoutParams(0, -2, 1));
            Button del = flat("حذف", RED);
            del.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setMessage("تشيل \"" + name + "\" من الاستثناءات؟")
                    .setPositiveButton("نعم", (d, w) -> Store.removeException(this, name))
                    .setNegativeButton("لا", null).show());
            r.addView(del);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(6);
            exList.addView(r, lp);
        }
    }

    void refreshLog() {
        logList.removeAllViews();
        JSONArray arr = Store.log(this);
        if (arr.length() == 0) {
            logList.addView(text("بعد ماكو مكالمات", 13, GREY, false));
            return;
        }
        SimpleDateFormat f = new SimpleDateFormat("hh:mm a  •  yyyy/MM/dd", new Locale("ar", "IQ"));
        List<String> exs = Store.exceptions(this);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            final String name = o.optString("n");
            boolean rejected = "rejected".equals(o.optString("s"));
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(8), 0, dp(8));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text((rejected ? "⛔  " : "✅  ") + name, 16, Color.BLACK, true));
            String sub = "مكالمة " + o.optString("ty", "صوتية") + " — "
                    + (rejected ? "انرفضت" : "مرّت (مستثنى)") + "\n"
                    + f.format(new Date(o.optLong("t")));
            col.addView(text(sub, 12, rejected ? RED : GREEN, false));
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            if (rejected && !Store.isException(this, name)) {
                Button ex = flat("استثناء", GREEN);
                ex.setOnClickListener(v -> {
                    Store.addException(this, name);
                    toast("انضاف " + name + " للاستثناءات");
                });
                r.addView(ex);
            }
            logList.addView(r);
            if (i < arr.length() - 1) {
                View line = new View(this);
                line.setBackgroundColor(Color.parseColor("#EEEEEE"));
                logList.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
            }
        }
    }

    boolean hasListenerAccess() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(getPackageName());
    }

    // ================= دورة الحياة =================
    @Override
    protected void onResume() {
        super.onResume();
        Store.p(this).registerOnSharedPreferenceChangeListener(this);
        if (hasListenerAccess()) {
            try { NotificationListenerService.requestRebind(new ComponentName(this, CallListener.class)); }
            catch (Exception ignored) { }
        }
        refreshAll();
        askAppsFirstTime();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Store.p(this).unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        runOnUiThread(() -> {
            if (Store.K_LOG.equals(key)) refreshLog();
            else if (Store.K_EX.equals(key)) { refreshExceptions(); refreshLog(); }
            else if (Store.K_ON.equals(key)) refreshStatus();
            else if (Store.K_DIAG.equals(key)) refreshDiag();
            else if (Store.K_APP_WA.equals(key) || Store.K_APP_WB.equals(key)) refreshApps();
        });
    }

    // ================= أدوات =================
    LinearLayout card() { return card(root); }

    LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        c.setBackground(round(Color.WHITE, 14));
        c.setElevation(dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(12), dp(12), dp(12), 0);
        parent.addView(c, lp);
        return c;
    }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    Button button(String s, int color) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setBackground(round(color, 10));
        b.setPadding(dp(18), 0, dp(18), 0);
        return b;
    }

    Button flat(String s, int color) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextColor(color);
        b.setAllCaps(false);
        b.setBackgroundColor(Color.TRANSPARENT);
        return b;
    }

    GradientDrawable round(int color, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
