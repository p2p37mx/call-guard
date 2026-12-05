package com.ali.callguard;

import android.app.Notification;
import android.app.PendingIntent;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * يقرا إشعارات الواتساب. أول ما تجي مكالمة واردة (من أي أحد: محفوظ أو غريب)
 * يرفضها تلقائياً، إلا إذا المتصل موجود بقائمة الاستثناءات.
 */
public class CallListener extends NotificationListenerService {

    static final String[] DECLINE_WORDS = {
            "decline", "reject", "ignore",
            "رفض", "تجاهل", "reddet", "rechazar", "refuser"
    };
    static final String[] ANSWER_WORDS = {
            "answer", "accept", "رد", "إجابة", "اجابة", "قبول", "الرد", "join", "انضمام"
    };
    static final String[] HANGUP_WORDS = {
            "hang up", "end call", "إنهاء", "انهاء", "speaker", "mute", "كتم", "مكبر", "سماعة"
    };

    static final String[] CALLBACK_WORDS = {
            "call back", "callback", "message", "معاودة", "رسالة", "اتصال", "reply", "mark"
    };

    // ثوابت CallStyle الخاصة بأندرويد 12+ (نكتبها كنص حتى تشتغل على كل الإصدارات)
    static final String EXTRA_CALL_TYPE = "android.callType";
    static final String EXTRA_DECLINE = "android.declineIntent";
    static final int CALL_INCOMING = 1, CALL_ONGOING = 2, CALL_SCREENING = 3;

    private final Map<String, Long> handled = new HashMap<>();

    @Override
    public void onListenerConnected() {
        Store.setLastConnected(this, System.currentTimeMillis());
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try { handle(sbn); } catch (Throwable t) {
            Store.addDiag(this, "خطأ: " + t);
        }
    }

    private void handle(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (!Store.isWhatsApp(pkg)) return;

        Notification n = sbn.getNotification();
        if (n == null) return;
        Bundle ex = n.extras == null ? new Bundle() : n.extras;

        String title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
        String text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
        String textLow = text.toLowerCase();
        String channel = n.getChannelId() == null ? "" : n.getChannelId().toLowerCase();
        int callType = ex.getInt(EXTRA_CALL_TYPE, 0);
        PendingIntent declineExtra = null;
        Parcelable pd = ex.getParcelable(EXTRA_DECLINE);
        if (pd instanceof PendingIntent) declineExtra = (PendingIntent) pd;

        Notification.Action[] actions = n.actions == null ? new Notification.Action[0] : n.actions;

        boolean incomingText = textLow.contains("incoming") || text.contains("وارد");
        boolean callChannel = channel.contains("call") || channel.contains("voip");
        boolean isCall = Notification.CATEGORY_CALL.equals(n.category)
                || callType != 0 || incomingText || callChannel;
        if (!isCall) return;

        // مكالمة فائتة → لا نلمسها أبداً (حتى ما نضغط "معاودة الاتصال" بالغلط)
        if ("missed_call".equals(n.category) || textLow.contains("missed") || text.contains("فائت")
                || text.contains("لم يتم الرد")) return;
        boolean strongCall = Notification.CATEGORY_CALL.equals(n.category)
                || callType == CALL_INCOMING || incomingText;

        // ---- تشخيص: نسجل كل إشعار مكالمة يوصل ----
        StringBuilder acts = new StringBuilder();
        for (Notification.Action a : actions) {
            if (a != null && a.title != null) { if (acts.length() > 0) acts.append(" | "); acts.append(a.title); }
        }
        String diagHead = (pkg.endsWith("w4b") ? "أعمال" : "عادي")
                + " • cat=" + n.category + " • type=" + callType + " • ch=" + channel
                + "\nالعنوان: " + title + "\nالنص: " + text
                + "\nالأزرار: " + acts + (declineExtra != null ? " • [declineIntent]" : "");

        // ---- مكالمة جارية أو صادرة؟ نتركها ----
        boolean ongoing = callType == CALL_ONGOING;
        if (!ongoing && callType != CALL_INCOMING && declineExtra == null) {
            for (Notification.Action a : actions) {
                if (a != null && a.title != null && hasAny(a.title.toString(), HANGUP_WORDS)
                        && !hasAny(a.title.toString(), DECLINE_WORDS)) { ongoing = true; break; }
            }
        }
        if (ongoing) return;

        // ---- نلگه زر الرفض ----
        PendingIntent decline = declineExtra;
        if (decline == null) {
            for (Notification.Action a : actions) {
                if (a != null && a.title != null && a.actionIntent != null
                        && hasAny(a.title.toString(), DECLINE_WORDS)) { decline = a.actionIntent; break; }
            }
        }
        boolean hasCallback = false;
        for (Notification.Action a : actions)
            if (a != null && a.title != null && hasAny(a.title.toString(), CALLBACK_WORDS)) hasCallback = true;
        if (decline == null && strongCall && !hasCallback && actions.length == 2) {
            // احتياط: الزر اللي مو "رد"
            for (Notification.Action a : actions) {
                if (a != null && a.title != null && a.actionIntent != null
                        && !hasAny(a.title.toString(), ANSWER_WORDS)) { decline = a.actionIntent; break; }
            }
        }

        // منع التكرار (الواتساب يحدّث نفس الإشعار)
        long now = System.currentTimeMillis();
        cleanup(now);
        Long prev = handled.get(sbn.getKey());
        // نفس المكالمة: نعيد الرفض إذا بعدها ترن (بعد 3 ثواني)، بس ما نكرر السجل
        boolean repeat = prev != null && now - prev < 30_000;
        if (repeat && now - prev < 3_000) return;

        String caller = title.isEmpty() ? "غير معروف" : title;
        String type = (textLow.contains("video") || text.contains("فيديو")) ? "فيديو" : "صوتية";

        if (!Store.isOn(this)) { Store.addDiag(this, diagHead + "\n← طافي، ما سوّيت شي"); return; }
        if (!Store.appSelected(this, pkg)) { Store.addDiag(this, diagHead + "\n← هذا الواتساب مو مختار"); return; }

        if (Store.isException(this, caller)) {
            if (repeat) return;
            handled.put(sbn.getKey(), now);
            Store.addLog(this, caller, type, "allowed");
            Store.addDiag(this, diagHead + "\n← مستثنى، خليته يمر");
            return;
        }

        if (!strongCall && declineExtra == null && decline == null) return;
        if (decline == null) {
            Store.addDiag(this, diagHead + "\n← ❌ ما لگيت زر الرفض");
            return;
        }

        try {
            decline.send();
            handled.put(sbn.getKey(), now);
            if (!repeat) {
                Store.addLog(this, caller, type, "rejected");
                Store.addDiag(this, diagHead + "\n← ✅ انرفضت");
            }
        } catch (PendingIntent.CanceledException e) {
            Store.addDiag(this, diagHead + "\n← ❌ فشل الرفض: " + e.getMessage());
        }
    }

    /** المكالمة خلصت والإشعار انشال → المكالمة الجاية تنعامل كمكالمة جديدة */
    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn != null && Store.isWhatsApp(sbn.getPackageName())) handled.remove(sbn.getKey());
    }

    private void cleanup(long now) {
        Iterator<Map.Entry<String, Long>> it = handled.entrySet().iterator();
        while (it.hasNext()) if (now - it.next().getValue() > 60_000) it.remove();
    }

    static boolean hasAny(String s, String[] words) {
        String low = s.toLowerCase().trim();
        for (String w : words) {
            if (w.equals("رد")) { if (low.equals(w)) return true; }
            else if (low.contains(w)) return true;
        }
        return false;
    }

    static String str(CharSequence cs) { return cs == null ? "" : cs.toString().trim(); }
}
