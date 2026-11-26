package app.glyphflow;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;

public class PaymentAccessibilityService extends AccessibilityService {
  private static final int MAX_NODES = 60;
  private String lastLoggedSignature = "";
  private long lastLoggedAt;

  @Override
  public void onAccessibilityEvent(AccessibilityEvent event) {
    if (event == null) return;
    int type = event.getEventType();
    if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
      return;
    }
    CharSequence pkgCs = event.getPackageName();
    if (pkgCs == null) return;
    String pkg = pkgCs.toString();
    String cls = event.getClassName() != null ? event.getClassName().toString() : "";

    boolean isGms = "com.google.android.gms".equals(pkg);
    boolean isWallet = "com.google.android.apps.walletnfcrel".equals(pkg);
    if (!isGms && !isWallet) return;

    boolean isTapWindow = cls.contains("TapActivity") || cls.contains("WalletTransactionDetailsActivity");
    StringBuilder textBuf = new StringBuilder();
    AccessibilityNodeInfo root = getRootInActiveWindow();
    if (root != null) {
      collectText(root, textBuf, new int[] {0});
    }
    String text = textBuf.toString();
    String lower = text.toLowerCase(Locale.ROOT);

    boolean hasConfirmText = containsAny(lower,
        "оплата", "оплачено", "успішно", "готово", "списан", "підтвердж",
        "done", "paid", "payment", "approved", "success", "completed", "thank you");

    if (isTapWindow && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        && Weather.prefs(this).getBoolean(Weather.TAP_ACTIVITY_TRIGGER, true)) {
      PaymentMonitor.trigger(this, "ACC", pkg, shortClass(cls) + (text.isEmpty() ? "" : " • " + trim(text)));
      return;
    }

    if ((isTapWindow || isWallet) && hasConfirmText) {
      PaymentMonitor.trigger(this, "ACC", pkg, shortClass(cls) + " • " + trim(text));
      return;
    }

    // Diagnostic logging (deduped) so user can inspect what Wallet exposes during tap
    if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
      String sig = pkg + ":" + cls;
      long now = System.currentTimeMillis();
      if (!sig.equals(lastLoggedSignature) || now - lastLoggedAt > 3000) {
        lastLoggedSignature = sig;
        lastLoggedAt = now;
        PaymentMonitor.logOnly(this, "ACC", pkg, "win=" + shortClass(cls) + (text.isEmpty() ? "" : " txt=" + trim(text)));
      }
    }
  }

  @Override
  public void onInterrupt() {}

  private static void collectText(AccessibilityNodeInfo node, StringBuilder out, int[] count) {
    if (node == null || count[0] >= MAX_NODES || out.length() > 220) return;
    count[0]++;
    appendPart(out, node.getText());
    appendPart(out, node.getContentDescription());
    int children = node.getChildCount();
    for (int i = 0; i < children && count[0] < MAX_NODES && out.length() <= 220; i++) {
      AccessibilityNodeInfo child = node.getChild(i);
      if (child != null) collectText(child, out, count);
    }
  }

  private static void appendPart(StringBuilder out, CharSequence cs) {
    if (cs == null) return;
    String s = cs.toString().trim();
    if (s.isEmpty()) return;
    if (out.length() > 0) out.append(" | ");
    out.append(s);
  }

  private static boolean containsAny(String haystack, String... needles) {
    for (String n : needles) {
      if (haystack.contains(n)) return true;
    }
    return false;
  }

  private static String shortClass(String cls) {
    int dot = cls.lastIndexOf('.');
    return dot >= 0 && dot + 1 < cls.length() ? cls.substring(dot + 1) : cls;
  }

  private static String trim(String s) {
    return s.length() > 80 ? s.substring(0, 80) + "…" : s;
  }
}
