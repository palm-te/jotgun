package th.co.harngun;

import static th.co.harngun.Rules.*;

import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class Main extends Activity {
  static final ExecutorService photos = Executors.newSingleThreadExecutor(),
      network = Executors.newSingleThreadExecutor();
  static boolean scanning, syncing;
  static String scanStatus = "", status = "ข้อมูลในเครื่อง";
  SharedPreferences p;
  LinearLayout body;
  TextView heading;

  String[] names() {
    try {
      JSONArray data = new JSONArray(p.getString("names", "[\"ฉัน\",\"เพื่อน\"]"));
      String[] values = new String[data.length()];
      for (int i = 0; i < values.length; i++) values[i] = data.getString(i);
      return values;
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }

  String describe(JSONObject row) {
    if ("transfer".equals(row.optString("type"))) return "Transfer • ย้ายเงินระหว่างบัญชีตัวเอง";
    return (row.optString("type").equals("settlement") ? "คืนให้ " : "")
        + row.optString("split").replace(",", " + ");
  }

  void task(Callable<String> work) {
    if (syncing) {
      toast("รอประมวลผลเสร็จก่อน");
      return;
    }
    syncing = true;
    network.execute(
        () -> {
          try {
            status = work.call();
          } catch (Exception e) {
            status = "เชื่อมต่อไม่สำเร็จ กรุณาตรวจอินเทอร์เน็ตและสิทธิ์";
          }
          runOnUiThread(
              () -> {
                syncing = false;
                render();
                toast(status);
              });
        });
  }

  void invite(String previous) {
    LinearLayout l = col();
    boolean adding = previous.isEmpty();
    EditText name = field(l, "ชื่อสมาชิก", previous);
    EditText email = adding ? field(l, "Gmail ที่จะได้รับสิทธิ์แก้ไขชีตและลิงก์เข้าแอป", "") : null;
    if (adding) email.setInputType(33);
    AlertDialog d =
        new AlertDialog.Builder(this)
            .setView(l)
            .setTitle(adding ? "เชิญสมาชิก / ส่งซ้ำ" : "เปลี่ยนชื่อรวมถึงรายการเดิม")
            .setPositiveButton(adding ? "แชร์และส่งอีเมล" : "บันทึก", null)
            .setNegativeButton("กลับ", null)
            .show();
    d.getButton(-1)
        .setOnClickListener(
            v -> {
              String n = str(name), address = adding ? str(email).toLowerCase(Locale.ROOT) : "";
              if (!n.matches("[\\p{L}\\p{M}][\\p{L}\\p{M}\\p{N} ._-]{0,29}")) {
                name.setError("ใช้ชื่อที่ขึ้นต้นด้วยตัวอักษร ไม่เกิน 30 ตัว");
                return;
              }
              if (adding && !address.matches("[a-z0-9][a-z0-9._+-]*@gmail[.]com")) {
                email.setError("ตรวจ Gmail");
                return;
              }
              if (syncing) {
                toast("กรุณารอซิงก์เสร็จ");
                return;
              }
              d.dismiss();
              task(
                  () ->
                      Sync.request(
                          p,
                          new JSONObject()
                              .put("action", adding ? "invite" : "rename")
                              .put("previous", previous)
                              .put("name", n)
                              .put("email", address)));
            });
  }

  void accept(Uri uri) {
    if (uri == null) return;
    String deployment = "", code = "";
    if ("harngun".equals(uri.getScheme())
        && "join".equals(uri.getHost())
        && uri.getPathSegments().size() == 2) {
      deployment = uri.getPathSegments().get(0);
      code = uri.getPathSegments().get(1);
    } else if ("https".equals(uri.getScheme())
        && "script.google.com".equals(uri.getHost())
        && uri.getPath().matches("/macros/s/[a-zA-Z0-9_-]+/exec")) {
      deployment = uri.getPathSegments().get(2);
      code = uri.getQueryParameter("join");
    }
    if (!deployment.matches("[a-zA-Z0-9_-]+") || code == null || !code.matches("[a-f0-9-]{72}")) {
      toast("ลิงก์เชิญไม่ถูกต้อง");
      return;
    }
    String url = "https://script.google.com/macros/s/" + deployment + "/exec", ticket = code;
    if (getSharedPreferences("shared", 0).contains("sheet")
        && !url.equals(getSharedPreferences("shared", 0).getString("url", ""))) {
      toast("เชื่อมกับกลุ่มอื่นแล้ว");
      return;
    }

    new AlertDialog.Builder(this)
        .setTitle("เข้ากลุ่มจดกัน")
        .setMessage("ยืนยันคำเชิญจากเจ้าของกลุ่มที่คุณรู้จักเพื่อเชื่อมกับ Google Sheets")
        .setPositiveButton(
            "เข้าร่วม",
            (d, w) ->
                task(
                    () -> {
                      SharedPreferences shared = getSharedPreferences("shared", 0);
                      String result = Sync.join(shared, url, ticket);
                      if (shared.contains("sheet")
                          && shared.getBoolean("linked", false)
                          && !result.startsWith("ลิงก์")) {
                        getSharedPreferences("mode", 0).edit().putBoolean("group", true).apply();
                        runOnUiThread(
                            () -> {
                              p = shared;
                              render();
                            });
                      }
                      return result;
                    }))
        .setNegativeButton("กลับ", null)
        .show();
  }

  void paste() {
    LinearLayout l = col();
    EditText link = field(l, "วางลิงก์จากอีเมลเชิญ", "");
    new AlertDialog.Builder(this)
        .setView(l)
        .setPositiveButton("เปิดลิงก์", (d, w) -> accept(Uri.parse(str(link))))
        .setNegativeButton("กลับ", null)
        .show();
  }

  void localNames() {
    LinearLayout l = col();
    String[] original = names();
    EditText[] fields = new EditText[5];
    for (int i = 0; i < 5; i++)
      fields[i] =
          field(
              l, i == 0 ? "ชื่อของฉัน" : "ชื่อเพื่อน " + i, i < original.length ? original[i] : "");
    ScrollView sv = new ScrollView(this);
    sv.addView(l);
    new AlertDialog.Builder(this)
        .setTitle("ชื่อในเครื่อง")
        .setView(sv)
        .setPositiveButton(
            "บันทึก",
            (d, w) -> {
              try {
                JSONArray next = new JSONArray(), before = new JSONArray(Arrays.asList(original));
                Set<String> seen = new HashSet<>();
                for (int i = 0; i < 5; i++) {
                  String n = str(fields[i]);
                  if (n.isEmpty() && i >= original.length) continue;
                  if (!n.matches("[\\p{L}\\p{M}][\\p{L}\\p{M}\\p{N} ._-]{0,29}")
                      || !seen.add(n.toLowerCase(Locale.ROOT))) throw new Exception();
                  next.put(n);
                }
                SharedPreferences.Editor e = p.edit();
                for (String k : p.getAll().keySet())
                  if (k.startsWith("out-")) {
                    JSONObject r = new JSONObject(p.getString(k, ""));
                    Sync.remap(r, before, next);
                    e.putString(k, r.toString());
                  }
                e.putString("names", next.toString())
                    .putString("member", next.getString(0))
                    .apply();
                render();
              } catch (Exception ex) {
                toast("ตั้งชื่อให้ครบและไม่ซ้ำกัน");
              }
            })
        .setNegativeButton("กลับ", null)
        .show();
  }

  ScrollView scroll;
  int tab = 0;
  Handler timer = new Handler(Looper.getMainLooper());
  Runnable poll =
      new Runnable() {
        public void run() {
          sync();
          timer.postDelayed(this, 30000);
        }
      };

  int dp(int v) {
    return Math.round(v * getResources().getDisplayMetrics().density);
  }

  LinearLayout col() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setPadding(dp(16), dp(10), dp(16), dp(12));
    return l;
  }

  void style(View v, int color) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(16));
    v.setBackground(d);
  }

  TextView line(LinearLayout l, String s, int size) {
    TextView t = new TextView(this);
    t.setTextSize(size);
    t.setTextColor(0xff163f39);
    t.setText(s);
    t.setPadding(dp(6), dp(7), dp(6), dp(7));
    l.addView(t, -1, -2);
    return t;
  }

  void button(LinearLayout l, String s, Runnable r) {
    Button b = new Button(this);
    b.setText(s);
    b.setTextSize(14);
    b.setPadding(dp(3), dp(7), dp(3), dp(7));
    b.setAllCaps(false);
    b.setTextColor(0xffffffff);
    style(b, 0xff117965);
    b.setOnClickListener(v -> r.run());
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(
            l.getOrientation() == LinearLayout.HORIZONTAL ? 0 : -1,
            -2,
            l.getOrientation() == LinearLayout.HORIZONTAL ? 1 : 0);
    lp.setMargins(4, 7, 4, 7);
    l.addView(b, lp);
  }

  LinearLayout card() {
    LinearLayout c = col();
    style(c, 0xffffffff);
    body.addView(c, -1, -2);
    body.addView(new View(this), 1, dp(12));
    return c;
  }

  EditText field(LinearLayout l, String label, String value) {
    line(l, label, 13);
    EditText e = new EditText(this);
    e.setSingleLine();
    e.setText(value);
    e.setTextSize(17);
    l.addView(e, -1, -2);
    return e;
  }

  Spinner select(LinearLayout l, String title, String[] options, String current) {
    line(l, title, 14);
    Spinner s = new Spinner(this);
    setOptions(s, options, current);
    l.addView(s, -1, dp(48));
    return s;
  }

  void setOptions(Spinner s, String[] options, String current) {
    String[] labels = options.clone();
    for (int i = 0; i < labels.length; i++) if (labels[i].isEmpty()) labels[i] = "— ไม่ระบุ —";
    s.setAdapter(
        new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, labels));
    s.setSelection(Math.max(0, Arrays.asList(options).indexOf(current)));
  }

  String str(EditText e) {
    return e.getText().toString().trim();
  }

  String member() {
    return p.getString("member", names()[0]);
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  public void onCreate(Bundle b) {
    super.onCreate(b);
    p =
        getSharedPreferences(
            getSharedPreferences("mode", 0).getBoolean("group", false) ? "shared" : "ledger", 0);
    if (!getSharedPreferences("mode", 0).getBoolean("group", false)
        && !p.getBoolean("namedV4", false)) {
      try {
        SharedPreferences.Editor e =
            p.edit().remove("url").remove("key").remove("member").remove("sheet").remove("cache");
        String firstName = p.getString("member", "A").equals("B") ? "เพื่อน" : "ฉัน";
        String otherName = firstName.equals("ฉัน") ? "เพื่อน" : "ฉัน";
        for (String k : p.getAll().keySet())
          if (k.startsWith("out-")) {
            JSONObject row = new JSONObject(p.getString(k, ""));
            boolean first = row.optString("paid_by").equals("A");
            String split = row.optString("split");
            row.put("paid_by", first ? firstName : otherName)
                .put(
                    "split",
                    row.optString("type").equals("settlement")
                        ? (first ? otherName : firstName)
                        : split.equals("HALF")
                            ? firstName + "," + otherName
                            : split.equals("A") ? firstName : otherName);
            e.putString(k, row.toString());
          }
        e.putBoolean("namedV4", true).commit();
      } catch (Exception ex) {
        toast("ตรวจรายการเก่าก่อนใช้งาน");
      }
    }
    LinearLayout root = col();
    root.setOnApplyWindowInsetsListener(
        (view, insets) -> {
          view.setPadding(
              dp(6) + insets.getSystemWindowInsetLeft(),
              insets.getSystemWindowInsetTop(),
              dp(6) + insets.getSystemWindowInsetRight(),
              insets.getSystemWindowInsetBottom());
          return insets.consumeSystemWindowInsets();
        });
    root.setBackgroundColor(0xfff3f7f2);
    heading = line(root, getString(R.string.app_name), 22);
    scroll = new ScrollView(this);
    body = col();
    scroll.addView(body);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout nav = new LinearLayout(this);
    root.addView(nav);
    String[] tabs = {"ภาพรวม", "สลิป", "รายการ", "ตั้งค่า"};
    for (int i = 0; i < 4; i++) {
      int x = i;
      button(
          nav,
          tabs[i],
          () -> {
            tab = x;
            render();
            scroll.scrollTo(0, 0);
          });
    }
    setContentView(root);
    if (Intent.ACTION_VIEW.equals(getIntent().getAction())) {
      Uri uri = getIntent().getData();
      getIntent().setData(null);
      accept(uri);
    }
    if (Intent.ACTION_SEND.equals(getIntent().getAction())) {
      Uri u = getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
      if (u != null && "content".equals(u.getScheme())) {
        tab = 1;
        scan(u);
      }
    }
  }

  public void onResume() {
    super.onResume();
    render();
    sync();
    scan(null);
    timer.postDelayed(poll, 30000);
  }

  public void onPause() {
    timer.removeCallbacks(poll);
    super.onPause();
  }

  void sync() {
    if (syncing || !p.contains("url")) return;
    syncing = true;
    network.execute(
        () -> {
          try {
            status = Sync.run(p);
          } catch (Exception e) {
            status = "ยังไม่ซิงก์ • ตรวจอินเทอร์เน็ตและการตั้งค่า";
          }
          runOnUiThread(
              () -> {
                syncing = false;
                render();
              });
        });
  }

  static String permission() {
    return Build.VERSION.SDK_INT >= 33
        ? "android.permission.READ_MEDIA_IMAGES"
        : "android.permission.READ_EXTERNAL_STORAGE";
  }

  static final String partial = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED";

  static boolean canReadGallery(Context c) {
    return c.checkSelfPermission(permission())
            == android.content.pm.PackageManager.PERMISSION_GRANTED
        || (Build.VERSION.SDK_INT >= 34
            && c.checkSelfPermission(partial)
                == android.content.pm.PackageManager.PERMISSION_GRANTED);
  }

  void scan(Uri u) {
    if (u == null) {
      if (scanning || !p.contains("since")) return;
      if (!canReadGallery(this) && !p.contains("slipFolder")) {
        scanStatus = "ต้องอนุญาตอ่านรูปหรือเลือกโฟลเดอร์สลิปก่อน";
        render();
        return;
      }
    }
    SharedPreferences prefs = p;
    scanning = true;
    scanStatus = "กำลังอ่านรูป…";
    render();
    photos.execute(
        () -> {
          try {
            scanStatus = Photos.scan(getApplicationContext(), prefs, u);
          } catch (Exception | LinkageError e) {
            scanStatus = "อ่านรูปบางรายการไม่ได้ ลองเลือกรูปเอง";
          }
          runOnUiThread(
              () -> {
                scanning = false;
                render();
              });
        });
  }

  public void onRequestPermissionsResult(int r, String[] a, int[] results) {
    super.onRequestPermissionsResult(r, a, results);
    scan(null);
    render();
  }

  protected void onActivityResult(int r, int code, Intent i) {
    super.onActivityResult(r, code, i);
    if (code != RESULT_OK || i == null || i.getData() == null) return;
    if (r == 3) {
      try {
        Uri tree = i.getData();
        getContentResolver()
            .takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        String old = p.getString("slipFolder", "");
        p.edit()
            .putString("slipFolder", tree.toString())
            .putLong(
                "since",
                p.getLong(
                    "since",
                    LocalDate.now()
                        .minusDays(7)
                        .atStartOfDay(ZoneId.systemDefault())
                        .toEpochSecond()))
            .apply();
        if (!old.equals(tree.toString())) releaseFolder(old);
        scan(null);
      } catch (SecurityException e) {
        toast("ให้สิทธิ์อ่านโฟลเดอร์นี้ไม่ได้");
      }
    } else if (r == 1) scan(i.getData());
  }

  void releaseFolder(String old) {
    if (old.isEmpty()
        || old.equals(
            getSharedPreferences(p.contains("sheet") ? "ledger" : "shared", 0)
                .getString("slipFolder", ""))) return;
    try {
      getContentResolver()
          .releasePersistableUriPermission(Uri.parse(old), Intent.FLAG_GRANT_READ_URI_PERMISSION);
    } catch (SecurityException ignored) {
    }
  }

  String baht(long n) {
    return String.format(Locale.US, "฿%,.2f", java.math.BigDecimal.valueOf(n, 2));
  }

  void render() {
    if (isDestroyed() || isFinishing()) return;
    heading.setText(
        getString(R.string.app_name) + "   /   " + member() + (p.contains("sheet") ? " • กลุ่ม" : " • ในเครื่อง"));
    body.removeAllViews();
    line(body, status + (syncing ? " • กำลังซิงก์" : ""), 13);
    try {
      Map<String, JSONObject> all = new LinkedHashMap<>();
      JSONArray cache = new JSONArray(p.getString("cache", "[]"));
      for (int i = 0; i < cache.length(); i++) {
        JSONObject r = cache.getJSONObject(i);
        all.put(r.getString("id"), r);
      }
      List<JSONObject> inbox = new ArrayList<>();
      int pending = 0;
      for (String k : p.getAll().keySet()) {
        if (k.startsWith("photo-") && !p.getString(k, "").isEmpty())
          inbox.add(new JSONObject(p.getString(k, "")));
        if (k.startsWith("out-")) {
          all.put(k.substring(4), new JSONObject(p.getString(k, "")));
          pending++;
        }
      }
      List<JSONObject> rows = new ArrayList<>(all.values());
      rows.sort((a, b) -> b.optString("date").compareTo(a.optString("date")));
      if (tab == 0) {
        long total = 0, month = 0;
        Group group = new Group(names());
        for (JSONObject r : rows) {
          if (r.optString("status").equals("void")) continue;
          long n = cents(r.getString("amount"));
          if (!group.record(n, r.getString("paid_by"), r.getString("split"), r.getString("type")))
            continue;
          total += n;
          if (r.optString("date").startsWith(YearMonth.now().toString())) month += n;
        }
        LinearLayout hero = card();
        style(hero, 0xff153e37);
        line(hero, "ค่าใช้จ่ายเดือนนี้", 15).setTextColor(0xffccf5af);
        line(hero, baht(month), 32).setTextColor(-1);
        line(hero, "ทุกเดือน   " + baht(total), 16).setTextColor(-1);
        String[] roster = names();
        for (int i = 0; i < roster.length; i++)
          if (!roster[i].isEmpty() || group.costs[i] != 0)
            line(hero, roster[i] + "   " + baht(group.costs[i]), 15).setTextColor(-1);
        LinearLayout d = card();
        List<long[]> transfers = group.transfers();
        line(d, transfers.isEmpty() ? "ไม่มีเงินค้างกัน" : "แนะนำการคืนเงินสุทธิ", 18);
        for (long[] tr : transfers)
          line(d, roster[(int) tr[0]] + " → " + roster[(int) tr[1]] + "   " + baht(tr[2]), 16);
        line(d, "ทุกเดือน • รวมรายการรอส่ง " + pending + " รายการ", 13);
        button(body, "＋ เพิ่มรายการ", () -> edit(new JSONObject()));
        button(
            body,
            "ตรวจสลิปรอยืนยัน  " + inbox.size(),
            () -> {
              tab = 1;
              render();
            });
      } else if (tab == 1) {
        line(body, "รอยืนยัน  " + inbox.size() + " รูป", 23);
        line(body, scanStatus, 13);
        button(
            body,
            "เลือกรูปสลิป",
            () ->
                startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE),
                    1));
        button(
            body,
            "เปิดตรวจรูปเมื่อเข้าแอป / เพิ่มสิทธิ์",
            () ->
                new AlertDialog.Builder(this)
                    .setTitle("อ่านรูปในเครื่องตั้งแต่เมื่อไร")
                    .setItems(
                        new String[] {"วันนี้", "ย้อนหลัง 7 วัน"},
                        (d, i) -> {
                          p.edit()
                              .putLong(
                                  "since",
                                  LocalDate.now()
                                      .minusDays(i * 7)
                                      .atStartOfDay(ZoneId.systemDefault())
                                      .toEpochSecond())
                              .apply();
                          requestPermissions(
                              Build.VERSION.SDK_INT >= 34
                                  ? new String[] {permission(), partial}
                                  : new String[] {permission()},
                              2);
                        })
                    .show());
        button(
            body,
            p.contains("slipFolder") ? "เปลี่ยนโฟลเดอร์สลิป" : "เลือกโฟลเดอร์สลิป เช่น SCB",
            () ->
                startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                        .addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    3));
        line(
            body,
            "เลือกเฉพาะโฟลเดอร์สลิป • รูปทุกใบในโฟลเดอร์โดยตรงที่อยู่ในช่วงตรวจจะเข้าคิวให้ยืนยัน",
            13);
        if (p.contains("slipFolder")) {
          line(
              body,
              "โฟลเดอร์ที่เลือก • " + Uri.parse(p.getString("slipFolder", "")).getLastPathSegment(),
              13);
          button(
              body,
              "ยกเลิกการเลือกโฟลเดอร์",
              () -> {
                String old = p.getString("slipFolder", "");
                p.edit().remove("slipFolder").apply();
                releaseFolder(old);
                render();
              });
        }
        if (p.contains("since")) {
          line(
              body,
              "เริ่มตรวจ "
                  + Instant.ofEpochSecond(p.getLong("since", 0))
                      .atZone(ZoneId.systemDefault())
                      .toLocalDate(),
              13);
          if (checkSelfPermission(permission())
              != android.content.pm.PackageManager.PERMISSION_GRANTED)
            line(
                body,
                canReadGallery(this)
                    ? "Android ให้ดูเฉพาะรูปที่เลือก • เพิ่มสิทธิ์หรือเลือกโฟลเดอร์สลิป"
                    : "ไม่มีสิทธิ์คลังรูป • ตรวจได้เฉพาะโฟลเดอร์ที่เลือก",
                13);
          button(body, "ตรวจต่อ", () -> scan(null));
          button(
              body,
              "หยุดตรวจอัตโนมัติ",
              () -> {
                p.edit().remove("since").apply();
                render();
              });
        }
        for (JSONObject r : inbox) {
          LinearLayout c = card();
          line(
              c,
              r.optString("bank") + "  " + r.optString("amount") + " บาท   " + r.optString("date"),
              17);
          button(c, "ตรวจรูปและยืนยัน", () -> edit(r));
          button(
              c,
              "ข้ามรูปนี้",
              () -> {
                String id = r.optString("photo");
                p.edit().putString(id, "").apply();
                if (!getSharedPreferences(p.contains("sheet") ? "ledger" : "shared", 0)
                    .contains(id)) new File(getFilesDir(), id + ".jpg").delete();
                render();
              });
        }
      } else if (tab == 2) {
        button(body, "รีเฟรช Google Sheets", this::sync);
        for (JSONObject r : rows) {
          String id = r.getString("id");
          LinearLayout c = card();
          line(c, r.optString("description") + "   " + baht(cents(r.getString("amount"))), 18);
          line(
              c,
              r.optString("date")
                  + " • "
                  + r.optString("paid_by")
                  + " จ่าย • "
                  + describe(r)
                  + "\n"
                  + r.optString("source")
                  + "   "
                  + r.optString("payment_method")
                  + "   "
                  + r.optString("bank")
                  + (r.optString("status").equals("void") ? " • ยกเลิก" : ""),
              14);
          if (p.getBoolean("conflict-" + id, false))
            button(
                c,
                "ข้อมูลชนกัน • ตรวจสอบ",
                () ->
                    new AlertDialog.Builder(this)
                        .setMessage("ทิ้งการแก้ในเครื่องและใช้ข้อมูลล่าสุดจากชีต?")
                        .setPositiveButton(
                            "ใช้ชีต",
                            (d, i) -> {
                              p.edit().remove("out-" + id).remove("conflict-" + id).apply();
                              render();
                            })
                        .setNegativeButton("กลับ", null)
                        .show());
          else if (p.contains("out-" + id) && p.contains("url")) line(c, "รอส่ง", 13);
          else button(c, "ดู / แก้ไข", () -> edit(r));
        }
      } else {
        line(body, "ตั้งค่าเครื่องนี้", 22);
        boolean groupMode = p.contains("sheet");
        button(
            body,
            (groupMode ? "จัดการหมวดของกลุ่ม" : "จัดการหมวดส่วนตัว")
                + " • "
                + categories().size()
                + " หมวด",
            this::manageCategories);
        if (groupMode) {
          String base = p.getString("groupCategories", null);
          String info;
          if (!p.getBoolean("categoryApi", base != null)) {
            info =
                p.contains("categoryApi")
                    ? "สคริปต์ไม่ส่งหมวด • ให้เจ้าของอัปเดต Code.gs และ Deploy เวอร์ชันใหม่ใน Web"
                        + " app เดิม"
                    : "ยังไม่ได้รับหมวด • กดซิงก์อีกครั้ง";
          } else if ("[]".equals(base)) {
            info = "ยังไม่มีหมวดกลาง • สมาชิกคนใดก็ได้เปิดจัดการหมวดของกลุ่มแล้วบันทึก";
          } else {
            long at = p.getLong("categoriesReceived", 0);
            info =
                "หมวดกลุ่ม • "
                    + (at == 0
                        ? "รอซิงก์"
                        : "รับล่าสุด "
                            + new java.text.SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)
                                .format(new Date(at)))
                    + "\n"
                    + String.join(" • ", categories());
          }
          line(body, info, 14);
          button(
              body,
              "ซิงก์อีกครั้ง",
              () -> {
                sync();
                render();
              });
        }
        line(
            body,
            groupMode ? "กลุ่ม Google Sheets" : "ใช้ในเครื่อง • รายการส่วนตัวจะไม่ถูกส่งเข้ากลุ่ม",
            14);
        if (getSharedPreferences("shared", 0).contains("sheet"))
          button(
              body,
              groupMode ? "ดูรายการส่วนตัวในเครื่อง" : "กลับเข้ากลุ่ม",
              () -> {
                if (syncing || scanning) {
                  toast("รอประมวลผลเสร็จก่อน");
                  return;
                }
                getSharedPreferences("mode", 0).edit().putBoolean("group", !groupMode).commit();
                recreate();
              });
        if (p.contains("sheet"))
          button(
              body,
              "เปิด Google Sheets",
              () ->
                  startActivity(
                      new Intent(
                          Intent.ACTION_VIEW,
                          Uri.parse(
                              "https://docs.google.com/spreadsheets/d/"
                                  + p.getString("sheet", "")
                                  + "/edit"))));
        line(body, "สมาชิก " + names().length + " / 5", 18);
        for (String name : names()) {
          if (p.getBoolean("owner", false))
            button(body, "เปลี่ยนชื่อ • " + name, () -> invite(name));
          else line(body, name, 16);
        }
        if (!p.contains("sheet")) button(body, "ตั้งชื่อในเครื่อง", this::localNames);
        if (p.getBoolean("owner", false))
          button(
              body,
              names().length == 5 ? "ส่งคำเชิญซ้ำ" : "เชิญสมาชิกด้วย Gmail",
              () -> invite(""));
        button(body, "วางลิงก์เชิญ", this::paste);

        line(
            body,
            "รูปอยู่ในเครื่องเท่านั้น • แชร์ข้อมูลรายการผ่านชีตเมื่อเชื่อมต่อแล้ว\n"
                + "Slip = อ่านสลิป\n"
                + "App = กรอกเองในแอป\n"
                + "Sheet = เพิ่มตรงในชีต",
            15);
      }
    } catch (Exception e) {
      line(body, "ตรวจข้อมูลรายการในชีต", 15);
    }
  }

  List<String> categories() {
    return categories(p.getString("groupCategories", "[]"));
  }

  List<String> categories(String base) {
    try {
      JSONArray shared = new JSONArray(base);
      List<String> values = new ArrayList<>();
      for (int i = 0; i < shared.length(); i++) values.add(shared.getString(i));
      if (!values.isEmpty()) return values;
    } catch (JSONException ignored) {
    }

    return new ArrayList<>(
        Arrays.asList(
            p.getString("categories", "อาหาร\nเดินทาง\nของใช้\nที่พัก\nสุขภาพ\nช้อปปิ้ง\nอื่น ๆ")
                .split("\n")));
  }

  void manageCategories() {
    SharedPreferences prefs = p;
    boolean group = prefs.contains("sheet");
    String base = prefs.getString("groupCategories", null);
    if (group && (base == null || !prefs.getBoolean("categoryApi", true))) {
      toast("ให้เจ้าของอัปเดต Apps Script แล้วซิงก์อีกครั้ง");
      return;
    }
    LinearLayout l = col();
    line(
        l,
        "หนึ่งหมวดต่อบรรทัด • เพิ่ม ลบ หรือเปลี่ยนชื่อได้ รายการที่บันทึกแล้วจะเก็บชื่อเดิม",
        14);
    EditText input = new EditText(this);
    if (group)
      line(
          l,
          "สมาชิกทุกคนเพิ่มหมวดได้ • ใช้ร่วมกันสูงสุด 40 หมวด"
              + ("[]".equals(base) ? "\nบันทึกครั้งแรกเพื่อใช้รายการนี้ทั้งกลุ่ม" : ""),
          14);
    input.setText(String.join("\n", categories(group ? base : "[]")));
    input.setMinLines(6);
    input.setGravity(Gravity.TOP);
    l.addView(input, -1, -2);
    if (group) {
      Set<String> old = new LinkedHashSet<>();
      for (SharedPreferences source :
          new SharedPreferences[] {prefs, getSharedPreferences("ledger", 0)}) {
        String local = source.getString("categories", "");
        if (!local.isEmpty()) old.addAll(Arrays.asList(local.split("\n")));
      }
      old.removeAll(categories(base));
      if (!old.isEmpty())
        button(
            l,
            "เพิ่มชื่อหมวดเดิมจากเครื่องนี้เพื่อตรวจก่อนแชร์",
            () -> {
              Set<String> merged = new LinkedHashSet<>(Arrays.asList(str(input).split("\n")));
              merged.addAll(old);
              input.setText(String.join("\n", merged));
              toast("ตรวจชื่อหมวดก่อนบันทึก • ทุกคนในกลุ่มจะเห็นชื่อเหล่านี้");
            });
    }
    ScrollView form = new ScrollView(this);
    form.addView(l);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(group ? "จัดการหมวดของกลุ่ม" : "จัดการหมวดในเครื่อง")
            .setView(form)
            .setPositiveButton("บันทึก", null)
            .setNegativeButton("กลับ", null)
            .show();
    String[] editingBase = {base};
    String[] initial = {str(input)};
    if (group) {
      SharedPreferences.OnSharedPreferenceChangeListener listener =
          (source, key) -> {
            if (!"groupCategories".equals(key) || !dialog.isShowing() || !input.isEnabled()) return;
            String latest = prefs.getString("groupCategories", null);
            if (latest == null || latest.equals(editingBase[0])) return;
            if (str(input).equals(initial[0])) {
              editingBase[0] = latest;
              initial[0] = String.join("\n", categories(latest));
              input.setText(initial[0]);
              toast("อัปเดตหมวดจากกลุ่มแล้ว");
            }
          };
      prefs.registerOnSharedPreferenceChangeListener(listener);
      dialog.setOnDismissListener(d -> prefs.unregisterOnSharedPreferenceChangeListener(listener));
      listener.onSharedPreferenceChanged(prefs, "groupCategories");
    }
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              Set<String> unique = new LinkedHashSet<>();
              for (String raw : str(input).split("\n")) {
                String name = raw.trim();
                if (name.isEmpty()) continue;
                if (name.length() > 60 || !unique.add(name)) {
                  input.setError("กรอกชื่อไม่ซ้ำ ไม่เกิน 60 ตัวอักษร");
                  return;
                }
              }
              if (unique.isEmpty()) {
                input.setError("เพิ่มอย่างน้อยหนึ่งหมวด");
                return;
              }
              if (group) {
                if (unique.size() > 40) {
                  input.setError("สูงสุด 40 หมวด");
                  return;
                }
                if (syncing) {
                  toast("กรุณารอซิงก์เสร็จ");
                  return;
                }
                dialog.setCancelable(false);
                dialog.getButton(-1).setEnabled(false);
                dialog.getButton(-2).setEnabled(false);
                input.setEnabled(false);
                syncing = true;
                network.execute(
                    () -> {
                      Sync.CategoryResult message;
                      try {
                        message = Sync.saveCategories(prefs, editingBase[0], new JSONArray(unique));
                      } catch (Exception ex) {
                        message = Sync.CategoryResult.UNKNOWN;
                      }
                      Sync.CategoryResult outcome = message;
                      String result = outcome.message;
                      runOnUiThread(
                          () -> {
                            syncing = false;
                            status = result;
                            if (isDestroyed() || isFinishing()) return;
                            if (outcome == Sync.CategoryResult.SAVED) {
                              dialog.dismiss();
                              toast(result);
                            } else {
                              dialog.setCancelable(true);
                              boolean stale =
                                  !editingBase[0].equals(prefs.getString("groupCategories", null));
                              dialog.getButton(-1).setEnabled(!stale);
                              dialog.getButton(-2).setEnabled(true);
                              input.setEnabled(true);
                              input.setError(result);
                              input.requestFocus();
                            }
                            render();
                          });
                    });
                return;
              }
              SharedPreferences.Editor edit =
                  p.edit().putString("categories", String.join("\n", unique));
              for (String key : p.getAll().keySet())
                if (key.startsWith("defaultCat:") && !unique.contains(p.getString(key, "")))
                  edit.remove(key);
              edit.apply();
              dialog.dismiss();
              render();
            });
  }

  void chooseDate(EditText date) {
    LocalDate day;
    try {
      day = LocalDate.parse(str(date));
    } catch (Exception e) {
      day = LocalDate.now();
    }
    new DatePickerDialog(
            this,
            (v, y, m, d) -> date.setText(LocalDate.of(y, m + 1, d).toString()),
            day.getYear(),
            day.getMonthValue() - 1,
            day.getDayOfMonth())
        .show();
  }

  void edit(JSONObject r) {
    boolean slip = r.has("photo"), existing = r.has("id");
    String origin = source(r.optString("source"), slip);
    LinearLayout l = col();
    ScrollView sv = new ScrollView(this);
    sv.addView(l);
    String receipt = slip ? r.optString("photo") : p.getString("receipt-" + r.optString("id"), "");
    if (!receipt.isEmpty()) {
      ImageView iv = new ImageView(this);
      try {
        iv.setImageBitmap(
            Photos.decode(this, Uri.fromFile(new File(getFilesDir(), receipt + ".jpg")), 1200));
      } catch (Exception e) {
        toast("เปิดรูปไม่ได้");
      }
      l.addView(iv, -1, dp(300));
      line(l, "ตรวจยอด วันที่ และธนาคารผู้โอนก่อนบันทึก", 14);
    }
    Spinner type =
        select(
            l,
            "ประเภท",
            new String[] {"ค่าใช้จ่าย", "คืนเงิน", "Transfer • โอนให้ตัวเอง"},
            r.optString("type").equals("transfer")
                ? "Transfer • โอนให้ตัวเอง"
                : r.optString("type").equals("settlement") ? "คืนเงิน" : "ค่าใช้จ่าย");
    EditText title = field(l, "รายการ", r.optString("description", slip ? "โอนเงิน" : "")),
        amount = field(l, "จำนวนเงิน (บาท)", r.optString("amount")),
        date = field(l, "วันที่ ค.ศ. YYYY-MM-DD", r.optString("date", LocalDate.now().toString()));
    amount.setInputType(8194);
    button(l, "เลือกวันที่จากปฏิทิน", () -> chooseDate(date));
    List<String> ids = new ArrayList<>(), labels = new ArrayList<>();
    String[] roster = names();
    String previous = r.optString("paid_by", member());
    boolean wasRepay = r.optString("type").equals("settlement");
    List<String> participants = Arrays.asList(r.optString("split").split(","));
    String target = wasRepay ? r.optString("split") : "";
    ids.addAll(Arrays.asList(roster));
    labels.addAll(ids);
    String[] options = labels.toArray(new String[0]);
    Spinner payer = select(l, "ผู้จ่าย", options, previous);
    LinearLayout shares = col(), receivers = col();
    l.addView(shares);
    l.addView(receivers);
    line(shares, "เลือกคนรับผิดชอบ • หารเท่ากัน", 15);
    List<CheckBox> checks = new ArrayList<>();
    for (String id : ids) {
      CheckBox box = new CheckBox(this);
      box.setText(id);
      box.setChecked(!existing || participants.contains(id));
      checks.add(box);
      shares.addView(box);
    }
    Spinner receiver =
        select(
            receivers,
            "ผู้รับเงินคืน",
            options,
            target.isEmpty()
                ? options[options.length > 1 && previous.equals(options[0]) ? 1 : 0]
                : target);
    LinearLayout self = col();
    l.addView(self);
    TextView selfName = line(self, "", 16);
    line(self, "ย้ายเงินระหว่างบัญชีตัวเอง ไม่รวมในรายจ่ายและยอดค้าง", 14);
    Runnable updateReceiver =
        () -> selfName.setText("ผู้รับ • " + payer.getSelectedItem().toString());
    updateReceiver.run();
    payer.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(AdapterView<?> parent) {}

          public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
            updateReceiver.run();
          }
        });
    EditText destination =
        field(
            l,
            "ปลายทาง • ชื่อร้านหรือผู้รับ (จำในเครื่องเท่านั้น)",
            r.optString("destination", p.getString("dest:" + r.optString("id"), "")));
    List<String> choices = categories();
    choices.add(0, "");
    String current = r.optString("category");
    if (!choices.contains(current)) choices.add(current);
    Spinner cat = select(l, "หมวด", choices.toArray(new String[0]), current);
    TextView hint = line(l, "", 12);
    Runnable suggest =
        () -> {
          String key = destinationKey(str(destination));
          String saved = key.isEmpty() ? "" : p.getString("defaultCat:" + key, "");
          int match = choices.indexOf(saved);
          cat.setSelection(Math.max(0, match));
          hint.setText(
              match > 0
                  ? "ใช้หมวดล่าสุดของปลายทางนี้ • เปลี่ยนได้"
                  : "เลือกหมวดเพื่อจำไว้สำหรับปลายทางนี้");
        };
    if (!existing) suggest.run();
    destination.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable value) {
            suggest.run();
          }
        });
    Spinner method =
        select(l, "วิธีจ่าย", methods, r.optString("payment_method", slip ? "โอนเงิน" : ""));
    int[] priorMethod = {method.getSelectedItemPosition()};
    type.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(AdapterView<?> parent) {}

          public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
            if (pos == 2) {
              priorMethod[0] = method.getSelectedItemPosition();
              method.setSelection(Arrays.asList(methods).indexOf("โอนเงิน"));
            } else if (!method.isEnabled()) method.setSelection(priorMethod[0]);
            method.setEnabled(pos != 2);
            self.setVisibility(pos == 2 ? View.VISIBLE : View.GONE);
            if (pos == 2 && str(title).isEmpty()) title.setHint("โอนระหว่างบัญชี");
            else title.setHint("");
            shares.setVisibility(pos == 0 ? View.VISIBLE : View.GONE);
            receivers.setVisibility(pos == 1 ? View.VISIBLE : View.GONE);
          }
        });

    Spinner bank =
        select(
            l,
            slip ? "ธนาคารต้นทาง • ตรวจคำแนะนำจากสลิป" : "ธนาคารต้นทาง",
            banks,
            r.optString("bank"));
    method.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(AdapterView<?> v) {}

          public void onItemSelected(AdapterView<?> v, View child, int pos, long id) {
            bank.setEnabled(pos != 1);
            if (pos == 1) bank.setSelection(0);
          }
        });
    EditText note = field(l, "หมายเหตุ", r.optString("note"));
    CheckBox cancel = new CheckBox(this);
    cancel.setText("ยกเลิกรายการ");
    cancel.setChecked(r.optString("status").equals("void"));
    if (existing) l.addView(cancel);
    AlertDialog dlg =
        new AlertDialog.Builder(this)
            .setTitle("ที่มา • " + origin)
            .setView(sv)
            .setPositiveButton("ยืนยัน", null)
            .setNegativeButton("กลับ", null)
            .create();
    dlg.show();
    if (p.contains("sheet")) {
      SharedPreferences prefs = p;
      SharedPreferences.OnSharedPreferenceChangeListener listener =
          (source, key) -> {
            if (!"groupCategories".equals(key) || !dlg.isShowing()) return;
            int pos = cat.getSelectedItemPosition();
            String selected = pos >= 0 && pos < choices.size() ? choices.get(pos) : current;
            List<String> updated = categories();
            updated.add(0, "");
            if (!updated.contains(selected)) updated.add(selected);
            if (!choices.equals(updated)) {
              choices.clear();
              choices.addAll(updated);
              setOptions(cat, choices.toArray(new String[0]), selected);
              hint.setText("อัปเดตหมวดจากกลุ่มแล้ว • ตรวจหมวดก่อนยืนยัน");
            }
          };
      prefs.registerOnSharedPreferenceChangeListener(listener);
      listener.onSharedPreferenceChanged(prefs, "groupCategories");
      dlg.setOnDismissListener(d -> prefs.unregisterOnSharedPreferenceChangeListener(listener));
      if (System.currentTimeMillis() - prefs.getLong("categoriesReceived", 0) > 15000) sync();
    }
    dlg.getButton(-1)
        .setOnClickListener(
            v -> {
              try {
                LocalDate day = LocalDate.parse(str(date));
                if (day.getYear() < 2000 || day.getYear() > 2100) throw new Exception();
                boolean selfTransfer = type.getSelectedItemPosition() == 2;
                if (selfTransfer && str(title).isEmpty()) title.setText("โอนระหว่างบัญชี");
                if (str(title).isEmpty()
                    || str(title).length() > 200
                    || str(destination).length() > 200
                    || str(note).length() > 2000) throw new Exception();
                String id = r.optString("id", UUID.randomUUID().toString());
                boolean repay = type.getSelectedItemPosition() == 1;
                if (!Arrays.equals(roster, names())) {
                  toast("รายชื่อเปลี่ยน กรุณาเปิดรายการใหม่");
                  return;
                }
                String paid = ids.get(payer.getSelectedItemPosition()), split = "";
                if (selfTransfer) split = paid;
                else if (repay) {
                  split = ids.get(receiver.getSelectedItemPosition());
                  if (split.equals(paid)) {
                    toast("ผู้รับต้องต่างจากผู้จ่าย");
                    return;
                  }
                } else {
                  for (int i = 0; i < ids.size(); i++)
                    if (checks.get(i).isChecked())
                      split += (split.isEmpty() ? "" : ",") + ids.get(i);
                  if (split.isEmpty()) {
                    toast("เลือกคนรับผิดชอบอย่างน้อย 1 คน");
                    return;
                  }
                }
                JSONObject j =
                    new JSONObject()
                        .put("id", id)
                        .put("date", day.toString())
                        .put("description", str(title))
                        .put(
                            "amount",
                            java.math.BigDecimal.valueOf(cents(str(amount)), 2).toPlainString())
                        .put("paid_by", paid)
                        .put("split", split)
                        .put("type", selfTransfer ? "transfer" : repay ? "settlement" : "expense")
                        .put("category", choices.get(cat.getSelectedItemPosition()))
                        .put("note", str(note))
                        .put("payment_method", methods[method.getSelectedItemPosition()])
                        .put(
                            "bank",
                            method.getSelectedItemPosition() == 1
                                ? ""
                                : banks[bank.getSelectedItemPosition()])
                        .put("source", origin)
                        .put("status", cancel.isChecked() ? "void" : "active")
                        .put("version", r.optString("version"))
                        .put("change", UUID.randomUUID().toString());
                SharedPreferences.Editor e = p.edit().putString("out-" + id, j.toString());
                if (slip && p.getString(r.optString("photo"), "").isEmpty()) {
                  toast("สลิปนี้จัดการแล้ว");
                  dlg.dismiss();
                  return;
                }
                if (slip)
                  e.putString(r.optString("photo"), "")
                      .putString("receipt-" + id, r.optString("photo"));
                String destKey = destinationKey(str(destination));
                e.putString("dest:" + id, str(destination));
                if (!destKey.isEmpty() && !cancel.isChecked() && !repay && !selfTransfer) {
                  String category = j.getString("category");
                  if (category.isEmpty()) e.remove("defaultCat:" + destKey);
                  else e.putString("defaultCat:" + destKey, category);
                }
                if (!e.commit()) throw new IOException();
                dlg.dismiss();
                render();
                sync();
                toast("บันทึกแล้ว");
              } catch (Exception ex) {
                toast("ตรวจชื่อรายการ ยอดเงินและวันที่ ค.ศ. เช่น 2026-10-06");
              }
            });
  }
}
