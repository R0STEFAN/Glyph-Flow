package app.glyphflow;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.Locale;

public class PaymentNotificationListener extends NotificationListenerService {
  @Override
  public void onNotificationPosted(StatusBarNotification sbn) {
    if (sbn == null) return;
    String pkg = sbn.getPackageName();
    if (pkg == null || getPackageName().equals(pkg)) return;

    Notification notif = sbn.getNotification();
    if (notif == null) return;

    // Ignore persistent foreground service banners and group summary headers
    if ((notif.flags & Notification.FLAG_ONGOING_EVENT) != 0
        || (notif.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
      return;
    }

    String channel = notif.getChannelId() != null ? notif.getChannelId() : "";
    Bundle extras = notif.extras;
    String title = extras != null && extras.getCharSequence(Notification.EXTRA_TITLE) != null
        ? extras.getCharSequence(Notification.EXTRA_TITLE).toString() : "";
    String text = extras != null && extras.getCharSequence(Notification.EXTRA_TEXT) != null
        ? extras.getCharSequence(Notification.EXTRA_TEXT).toString() : "";
    String combined = (title + " " + text).trim();
    String lower = combined.toLowerCase(Locale.ROOT);

    if (isPaymentPackage(pkg)) {
      if (containsAny(lower, "відхил", "недостат", "declined", "failed", "код ", "otp", "пароль", "вхід")) {
        PaymentMonitor.logOnly(this, "NOTIF", pkg, "ignored(" + channel + "): " + trim(combined));
        return;
      }

      boolean channelMatch =
          ("com.ftband.mono".equals(pkg) && "charge_off".equals(channel))
          || ("com.google.android.apps.walletnfcrel".equals(pkg) && "tapandpay.transactions.low".equals(channel))
          || ("com.google.android.gms".equals(pkg) && "gms.pay_default".equals(channel));

      boolean textMatch = containsAny(lower,
          "оплата", "покупка", "списан", "термінал", "paid", "purchase", "spent", "payment", "₴", "uah");

      if (channelMatch || (textMatch && !"com.google.android.gms".equals(pkg))) {
        PaymentMonitor.trigger(this, "NOTIF", pkg, (channel.isEmpty() ? "" : channel + " • ") + trim(combined));
        return;
      }
    }

    // Check user-selected custom app notification rules
    AppRulesStore.AppRule rule = AppRulesStore.findEnabled(this, pkg);
    if (rule != null) {
      String summary = combined.isEmpty() ? "notification" : trim(combined);
      PaymentMonitor.triggerAppNotification(this, pkg, rule.label(), rule.animId(), rule.durationMs(), summary);
    } else if (isPaymentPackage(pkg) && !combined.isEmpty()) {
      PaymentMonitor.logOnly(this, "NOTIF", pkg, "seen(" + channel + "): " + trim(combined));
    }
  }

  private static boolean isPaymentPackage(String pkg) {
    return "com.ftband.mono".equals(pkg)
        || "com.google.android.apps.walletnfcrel".equals(pkg)
        || "com.google.android.gms".equals(pkg)
        || "ua.privatbank.ap24".equals(pkg)
        || "ua.com.abank".equals(pkg)
        || "ua.novapay.novapaymobile".equals(pkg);
  }

  private static boolean containsAny(String haystack, String... needles) {
    for (String n : needles) {
      if (haystack.contains(n)) return true;
    }
    return false;
  }

  private static String trim(String s) {
    return s.length() > 70 ? s.substring(0, 70) + "…" : s;
  }
}
