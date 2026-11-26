package app.glyphflow;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class Ticker extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    ToyService service = (ToyService) context;
    if (intent != null && Intent.ACTION_USER_PRESENT.equals(intent.getAction())) {
      service.onUserPresent();
    } else {
      service.tick();
    }
  }
}
