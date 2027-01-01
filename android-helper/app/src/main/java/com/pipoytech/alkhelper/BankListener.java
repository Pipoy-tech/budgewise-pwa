package com.pipoytech.alkhelper;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.service.notification.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.json.*;

/** Keeps only money notifications from bank and e-wallet apps. Nothing is sent anywhere from here. */
public class BankListener extends NotificationListenerService {
  static final Pattern BANKS = Pattern.compile("(?i)\\b(maribank|seabank|gotyme|gcash|maya|bpi|bdo|unionbank|landbank|metrobank|rcbc|security ?bank|china ?bank|pnb|cimb|tonik|uno ?bank|shopeepay|grab|coins\\.ph)\\b");
  static final Pattern MONEY = Pattern.compile("(^|[^A-Za-z])(PHP|\u20b1|P)\\s?\\d");
  static final Pattern SECRET = Pattern.compile("(?i)\\b(otp|one[- ]time|verification code|passcode|password)\\b");

  static final String ORIGIN = "https://pipoy-tech.github.io";
  static final int PORT = 47615;
  private static final Object LOCK = new Object();
  private ServerSocket server;

  /** A private id lets Alkansya and this helper recognise each other. */
  static String id(Context c) {
    SharedPreferences p = c.getSharedPreferences("id", MODE_PRIVATE);
    String id = p.getString("id", null);
    if (id == null) { id = java.util.UUID.randomUUID().toString(); p.edit().putString("id", id).apply(); }
    return id;
  }

  @Override public void onListenerConnected() { serve(); }
  @Override public void onDestroy() { stop(); super.onDestroy(); }

  private synchronized void stop() {
    try { if (server != null) server.close(); } catch (IOException ignored) { }
    server = null;
  }

  /** Listens on this phone only. Answers only Alkansya's web address, and only with the right id. */
  private synchronized void serve() {
    if (server != null) return;
    try {
      server = new ServerSocket(PORT, 8, InetAddress.getByName("127.0.0.1"));
    } catch (IOException e) { return; }
    final ServerSocket s = server;
    new Thread(() -> {
      while (!s.isClosed()) {
        try (Socket client = s.accept()) { client.setSoTimeout(3000); answer(client); }
        catch (Exception ignored) { }
      }
    }).start();
  }

  private void answer(Socket client) throws Exception {
    BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
    String first = in.readLine();
    if (first == null || first.length() > 500) return;
    String origin = "", line;
    for (int i = 0; i < 60 && (line = in.readLine()) != null && !line.isEmpty(); i++)
      if (line.regionMatches(true, 0, "Origin:", 0, 7)) origin = line.substring(7).trim();
    String[] part = first.split(" ");
    if (part.length < 2 || !ORIGIN.equals(origin)) return;
    android.net.Uri u = android.net.Uri.parse(part[1]);
    String body = "";
    String status = "204 No Content";
    if (part[0].equals("GET") && id(this).equals(u.getQueryParameter("id"))) {
      SharedPreferences p = getSharedPreferences("bank", MODE_PRIVATE);
      synchronized (LOCK) {
        JSONArray list = new JSONArray(p.getString("list", "[]"));
        if ("/pending".equals(u.getPath())) {
          body = new JSONObject().put("id", id(this)).put("list", list).toString();
          status = "200 OK";
        } else if ("/done".equals(u.getPath())) {
          long upTo = Long.parseLong(u.getQueryParameter("w"));
          JSONArray left = new JSONArray();
          for (int i = 0; i < list.length(); i++) if (list.getJSONObject(i).getLong("w") > upTo) left.put(list.get(i));
          p.edit().putString("list", left.toString()).apply();
          if (left.length() == 0) getSystemService(NotificationManager.class).cancel(1);
        }
      }
    }
    byte[] out = body.getBytes(StandardCharsets.UTF_8);
    String head = "HTTP/1.1 " + status + "\r\nAccess-Control-Allow-Origin: " + ORIGIN
        + "\r\nAccess-Control-Allow-Private-Network: true\r\nVary: Origin\r\nCache-Control: no-store\r\nContent-Type: application/json\r\nContent-Length: "
        + out.length + "\r\nConnection: close\r\n\r\n";
    client.getOutputStream().write(head.getBytes(StandardCharsets.UTF_8));
    client.getOutputStream().write(out);
  }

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
      serve();
      synchronized (LOCK) { add(app, title, text, sbn.getPostTime()); }
    } catch (Exception ignored) { }
  }

  private void add(String app, String title, String text, long time) throws JSONException {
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
