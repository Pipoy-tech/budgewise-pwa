package com.pipoytech.alkhelper;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.service.notification.*;
import java.util.regex.Pattern;
import org.json.*;

/** Keeps only money notifications from bank and e-wallet apps. Nothing is sent anywhere from here. */
public class BankListener extends NotificationListenerService {
  static final Pattern BANKS = Pattern.compile("(?i)\\b(maribank|seabank|gotyme|gcash|maya|bpi|bdo|unionbank|landbank|metrobank|rcbc|security ?bank|china ?bank|pnb|cimb|tonik|uno ?bank|shopeepay|grab|coins\\.ph)\\b");
  static final Pattern MONEY = Pattern.compile("(^|[^A-Za-z])(PHP|\u20b1|P)\\s?\\d");
  static final Pattern SECRET = Pattern.compile("(?i)\\b(otp|one[- ]time|verification code|passcode|password)\\b");

  @Override public void onNotificationPosted(StatusBarNotification sbn) {
    try {
      Notification n = sbn.getNotification();
      if ((n.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_ONGOING_EVENT)) != 0) return;
      String app = String.valueOf(getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(sbn.getPackageName(), 0)));
      if (!BANKS.matcher(app).find()) return;
      Bundle e = n.extras;
      CharSequence big = e.getCharSequence(Notification.EXTRA_BIG_TEXT);
      CharSequence body = big != null ? big : e.getCharSequence(Notification.EXTRA_TEXT);
      String title = String.valueOf(e.getCharSequence(Notification.EXTRA_TITLE, ""));
      String text = body == null ? "" : body.toString();
      String all = title + " " + text;
      if (SECRET.matcher(all).find() || !MONEY.matcher(all).find()) return;
      add(app, title, text, sbn.getPostTime());
    } catch (Exception ignored) { }
  }

  private synchronized void add(String app, String title, String text, long time) throws JSONException {
    SharedPreferences p = getSharedPreferences("bank", MODE_PRIVATE);
    JSONArray list = new JSONArray(p.getString("list", "[]"));
    for (int i = 0; i < list.length(); i++) {
      JSONObject o = list.getJSONObject(i);
      if (o.getString("a").equals(app) && o.getString("x").equals(text) && time - o.getLong("w") < 60000) return;
    }
    list.put(new JSONObject().put("a", app).put("t", title).put("x", text).put("w", time));
    while (list.length() > 20) list.remove(0);
    p.edit().putString("list", list.toString()).apply();
    tell(list.length());
  }

  private void tell(int count) {
    NotificationManager m = getSystemService(NotificationManager.class);
    m.createNotificationChannel(new NotificationChannel("add", "Transactions to add", NotificationManager.IMPORTANCE_DEFAULT));
    PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).putExtra("send", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    m.notify(1, new Notification.Builder(this, "add").setSmallIcon(android.R.drawable.ic_input_add)
        .setContentTitle(count + (count == 1 ? " transaction" : " transactions") + " to add")
        .setContentText("Tap to review in Alkansya").setContentIntent(open).setAutoCancel(true).build());
  }
}
