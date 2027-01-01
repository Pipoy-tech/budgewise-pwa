package com.pipoytech.alkhelper;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.Base64;
import android.widget.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;

public class MainActivity extends Activity {
  static final String APP_URL = "https://pipoy-tech.github.io/budgewise-pwa/";
  private TextView status;
  private Button send;

  @Override public void onCreate(Bundle saved) {
    super.onCreate(saved);
    int pad = (int) (24 * getResources().getDisplayMetrics().density);
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(pad, pad, pad, pad);
    TextView about = new TextView(this);
    about.setTextSize(16);
    about.setText("Reads money notifications from your bank and e-wallet apps so you can add them to Alkansya. OTPs are skipped. Alkansya asks you to confirm, or records them for you if you turn that on.\n\nIf Android says \"Restricted setting\": open Settings, Apps, Alkansya Helper, tap the three dots, then Allow restricted settings.");
    status = new TextView(this);
    status.setTextSize(18);
    status.setPadding(0, pad, 0, pad);
    Button allow = new Button(this);
    allow.setText("Allow notification access");
    allow.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
    send = new Button(this);
    send.setOnClickListener(v -> send());
    box.addView(about);
    box.addView(status);
    box.addView(allow);
    box.addView(send);
    ScrollView scroll = new ScrollView(this);
    scroll.setFitsSystemWindows(true);
    scroll.addView(box);
    setContentView(scroll);
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
      requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    handle(getIntent());
  }

  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handle(i); }

  @Override protected void onResume() { super.onResume(); refresh(); }

  private void handle(Intent i) { if (i.getBooleanExtra("send", false)) { i.removeExtra("send"); send(); } }

  private JSONArray pending() {
    try { return new JSONArray(getSharedPreferences("bank", MODE_PRIVATE).getString("list", "[]")); }
    catch (Exception e) { return new JSONArray(); }
  }

  private void refresh() {
    String on = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
    int n = pending().length();
    status.setText((on != null && on.contains(getPackageName() + "/") ? "Access is on." : "Access is off.") + " Waiting: " + n);
    send.setText("Add to Alkansya (" + n + ")");
    send.setEnabled(n > 0);
  }

  // A private id lets Alkansya tell this helper's links apart from anyone else's
  private String payload(JSONArray list) {
    SharedPreferences p = getSharedPreferences("id", MODE_PRIVATE);
    String id = p.getString("id", null);
    if (id == null) { id = java.util.UUID.randomUUID().toString(); p.edit().putString("id", id).apply(); }
    return "{\"id\":\"" + id + "\",\"list\":" + list.toString() + "}";
  }

  private void send() {
    JSONArray list = pending();
    if (list.length() == 0) return;
    String code = Base64.encodeToString(payload(list).getBytes(StandardCharsets.UTF_8), Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(APP_URL + "#notif=" + code));
    // Chrome holds the installed app's data, so open there first
    try { startActivity(new Intent(view).setPackage("com.android.chrome")); }
    catch (ActivityNotFoundException e) {
      try { startActivity(view); } catch (ActivityNotFoundException x) { status.setText("No browser found."); return; }
    }
    getSharedPreferences("bank", MODE_PRIVATE).edit().remove("list").apply();
    refresh();
  }
}
