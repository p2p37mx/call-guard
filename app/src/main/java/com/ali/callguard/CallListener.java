package com.ali.callguard;

import android.app.Notification;
import android.app.PendingIntent;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * يقرا إشعارات الواتساب. أول ما تجي مكالمة واردة يضغط زر "رفض" تلقائياً،
 * إلا إذا المتصل موجود بقائمة الاستثناءات.
 */
public class CallListener extends NotificationListenerService {

    static final String[] PKGS = {"com.whatsapp", "com.whatsapp.w4b"};

    static final String[] DECLINE_WORDS = {
            "decline", "reject", "ignore", "dismiss",
            "رفض", "تجاهل", "رد برفض", "reddet", "rechazar", "refuser"
    };
    static final String[] ANSWER_WORDS = {
            "answer", "accept", "رد", "إجابة", "اجابة", "قبول", "الرد"
    };
    static final String[] HANGUP_WORDS = {
            "hang up", "end", "إنهاء", "انهاء", "إغلاق", "اغلاق", "speaker", "mute", "كتم", "مكبر"
    };

    /** حتى ما نتعامل ويا نفس المكالمة أكثر من مرة (الواتساب يحدّث الإشعار) */
    private final Map<String, Long> handled = new HashMap<>();

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try { handle(sbn); } catch (Throwable ignored) { }
    }

    private void handle(StatusBarNotification sbn) {
        if (!isWhatsApp(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null || n.actions == null || n.actions.length == 0) return;

        Bundle ex = n.extras;
        String title = str(ex == null ? null : ex.getCharSequence(Notification.EXTRA_TITLE));
        String text = str(ex == null ? null : ex.getCharSequence(Notification.EXTRA_TEXT));
        String textLow = text.toLowerCase();

        boolean incomingText = textLow.contains("incoming") || text.contains("وارد");
        boolean isCall = Notification.CATEGORY_CALL.equals(n.category) || incomingText;
        if (!isCall) return;

        // مكالمة جارية (فيها زر إنهاء) → نتركها
        for (Notification.Action a : n.actions) {
            if (a != null && a.title != null && hasAny(a.title.toString(), HANGUP_WORDS)
                    && !hasAny(a.title.toString(), DECLINE_WORDS)) {
                return;
            }
        }

        Notification.Action decline = findDecline(n.actions, incomingText);
        if (decline == null || decline.actionIntent == null) return;

        // منع التكرار
        long now = System.currentTimeMillis();
        cleanup(now);
        Long prev = handled.get(sbn.getKey());
        if (prev != null && now - prev < 45_000) return;
        handled.put(sbn.getKey(), now);

        String type = (textLow.contains("video") || text.contains("فيديو")) ? "فيديو" : "صوتية";
        String caller = title.isEmpty() ? "غير معروف" : title;

        if (!Store.isOn(this)) return;

        if (Store.isException(this, caller)) {
            Store.addLog(this, caller, type, "allowed");
            return;
        }

        try {
            decline.actionIntent.send();
            Store.addLog(this, caller, type, "rejected");
        } catch (PendingIntent.CanceledException e) {
            handled.remove(sbn.getKey());
        }
    }

    private Notification.Action findDecline(Notification.Action[] actions, boolean incomingText) {
        for (Notification.Action a : actions) {
            if (a != null && a.title != null && hasAny(a.title.toString(), DECLINE_WORDS)) return a;
        }
        // احتياط: إذا مكالمة واردة واضحة بس الزر بلغة ثانية → الزر اللي مو "رد"
        if (incomingText && actions.length == 2) {
            for (Notification.Action a : actions) {
                if (a != null && a.title != null && !hasAny(a.title.toString(), ANSWER_WORDS)) return a;
            }
        }
        return null;
    }

    private void cleanup(long now) {
        Iterator<Map.Entry<String, Long>> it = handled.entrySet().iterator();
        while (it.hasNext()) if (now - it.next().getValue() > 120_000) it.remove();
    }

    static boolean isWhatsApp(String pkg) {
        for (String p : PKGS) if (p.equals(pkg)) return true;
        return false;
    }

    static boolean hasAny(String s, String[] words) {
        String low = s.toLowerCase().trim();
        for (String w : words) {
            if (w.equals("رد") || w.equals("end")) { // كلمات قصيرة: لازم تطابق كاملة
                if (low.equals(w)) return true;
            } else if (low.contains(w)) return true;
        }
        return false;
    }

    static String str(CharSequence cs) { return cs == null ? "" : cs.toString().trim(); }
}
