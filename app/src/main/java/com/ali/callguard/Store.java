package com.ali.callguard;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** كل الحفظ داخل ذاكرة التلفون (SharedPreferences) */
public class Store {
    static final String PREFS = "guard";
    static final String K_ON = "enabled";
    static final String K_EX = "exceptions";
    static final String K_LOG = "log";
    static final int MAX_LOG = 200;

    static SharedPreferences p(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------- تشغيل / إطفاء ----------
    static boolean isOn(Context c) { return p(c).getBoolean(K_ON, true); }
    static void setOn(Context c, boolean on) { p(c).edit().putBoolean(K_ON, on).apply(); }

    // ---------- الاستثناءات ----------
    static List<String> exceptions(Context c) {
        List<String> out = new ArrayList<>();
        String raw = p(c).getString(K_EX, "");
        for (String s : raw.split("\n")) {
            if (!s.trim().isEmpty()) out.add(s.trim());
        }
        return out;
    }

    static void saveExceptions(Context c, List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) { if (sb.length() > 0) sb.append('\n'); sb.append(s); }
        p(c).edit().putString(K_EX, sb.toString()).apply();
    }

    static boolean addException(Context c, String name) {
        name = name.trim();
        if (name.isEmpty()) return false;
        List<String> list = exceptions(c);
        for (String s : list) if (norm(s).equals(norm(name))) return false;
        list.add(0, name);
        saveExceptions(c, list);
        return true;
    }

    static void removeException(Context c, String name) {
        List<String> list = exceptions(c);
        list.remove(name);
        saveExceptions(c, list);
    }

    /** هل اسم المتصل موجود بقائمة الاستثناءات؟ */
    static boolean isException(Context c, String caller) {
        if (caller == null) return false;
        String callerN = norm(caller);
        String callerD = digits(caller);
        for (String ex : exceptions(c)) {
            String exD = digits(ex);
            if (exD.length() >= 7 && exD.length() == ex.replaceAll("[\\s+\\-()]", "").length()) {
                // رقم: نقارن آخر 9 أرقام
                String tail = exD.length() > 9 ? exD.substring(exD.length() - 9) : exD;
                if (callerD.length() >= 7 && callerD.contains(tail)) return true;
                continue;
            }
            String exN = norm(ex);
            if (exN.isEmpty()) continue;
            if (callerN.equals(exN) || callerN.contains(exN)) return true;
        }
        return false;
    }

    /** توحيد الكتابة العربية حتى "أحمد" و "احمد" يعتبرون نفس الاسم */
    static String norm(String s) {
        if (s == null) return "";
        s = s.toLowerCase()
                .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
                .replace('ة', 'ه').replace('ى', 'ي')
                .replace("ـ", ""); // تطويل
        s = s.replaceAll("[\\u064B-\\u0652]", ""); // تشكيل
        return s.replaceAll("[\\s\\p{Punct}\\u200E\\u200F\\u202A-\\u202E]", "");
    }

    static String digits(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch >= '0' && ch <= '9') sb.append(ch);
            else if (ch >= '٠' && ch <= '٩') sb.append((char) ('0' + (ch - '٠')));
        }
        return sb.toString();
    }

    // ---------- السجل ----------
    static JSONArray log(Context c) {
        try { return new JSONArray(p(c).getString(K_LOG, "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    /** status: "rejected" أو "allowed" */
    static void addLog(Context c, String name, String type, String status) {
        try {
            JSONArray old = log(c);
            JSONArray now = new JSONArray();
            JSONObject o = new JSONObject();
            o.put("n", name == null ? "غير معروف" : name);
            o.put("ty", type);
            o.put("s", status);
            o.put("t", System.currentTimeMillis());
            now.put(o);
            for (int i = 0; i < old.length() && i < MAX_LOG - 1; i++) now.put(old.get(i));
            p(c).edit().putString(K_LOG, now.toString()).apply();
        } catch (Exception ignored) { }
    }

    static void clearLog(Context c) { p(c).edit().putString(K_LOG, "[]").apply(); }

    // ---------- اختيار تطبيقات الواتساب ----------
    static final String WA = "com.whatsapp", WB = "com.whatsapp.w4b";
    static final String K_APP_WA = "app_wa", K_APP_WB = "app_wb", K_CHOSEN = "apps_chosen";

    static boolean isWhatsApp(String pkg) { return WA.equals(pkg) || WB.equals(pkg); }

    static boolean appSelected(Context c, String pkg) {
        if (WA.equals(pkg)) return p(c).getBoolean(K_APP_WA, true);
        if (WB.equals(pkg)) return p(c).getBoolean(K_APP_WB, true);
        return false;
    }

    static void setApps(Context c, boolean wa, boolean wb) {
        p(c).edit().putBoolean(K_APP_WA, wa).putBoolean(K_APP_WB, wb).putBoolean(K_CHOSEN, true).apply();
    }

    static boolean appsChosen(Context c) { return p(c).getBoolean(K_CHOSEN, false); }

    // ---------- التشخيص ----------
    static final String K_DIAG = "diag", K_CONN = "last_conn";

    static void addDiag(Context c, String line) {
        try {
            JSONArray old;
            try { old = new JSONArray(p(c).getString(K_DIAG, "[]")); } catch (Exception e) { old = new JSONArray(); }
            JSONArray now = new JSONArray();
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("m", line);
            now.put(o);
            for (int i = 0; i < old.length() && i < 14; i++) now.put(old.get(i));
            p(c).edit().putString(K_DIAG, now.toString()).apply();
        } catch (Exception ignored) { }
    }

    static JSONArray diag(Context c) {
        try { return new JSONArray(p(c).getString(K_DIAG, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    static void clearDiag(Context c) { p(c).edit().putString(K_DIAG, "[]").apply(); }

    static void setLastConnected(Context c, long t) { p(c).edit().putLong(K_CONN, t).apply(); }
    static long lastConnected(Context c) { return p(c).getLong(K_CONN, 0); }
}
