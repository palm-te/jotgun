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
            l.getOrientation() == LinearLayout.HORIZONTAL ? 0 : -1, -2, l.getOrientation() == LinearLayout.HORIZONTAL ? 1 : 0);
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
    String[] labels = options.clone();
    for (int i = 0; i < labels.length; i++) if (labels[i].isEmpty()) labels[i] = "— ไม่ระบุ —";
    Spinner s = new Spinner(this);
    s.setAdapter(
        new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, labels));
    s.setSelection(Math.max(0, Arrays.asList(options).indexOf(current)));
    l.addView(s, -1, dp(48));
    return s;
  }

  String str(EditText e) {
    return e.getText().toString().trim();
  }

  String member() {
    return p.getString("member", "A");
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  public void onCreate(Bundle b) {
    super.onCreate(b);
    p = getSharedPreferences("ledger", 0);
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
    line(root, "หารกัน   /   " + member(), 24);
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

  String permission() {
    return Build.VERSION.SDK_INT >= 33
        ? "android.permission.READ_MEDIA_IMAGES"
        : "android.permission.READ_EXTERNAL_STORAGE";
  }

  String partial = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED";

  void scan(Uri u) {
    if (u == null) {
      if (scanning || !p.contains("since")) return;
      if (checkSelfPermission(permission()) != android.content.pm.PackageManager.PERMISSION_GRANTED
          && (Build.VERSION.SDK_INT < 34 || checkSelfPermission(partial) != android.content.pm.PackageManager.PERMISSION_GRANTED)) {
        scanStatus = "ต้องอนุญาตอ่านรูปก่อน";
        return;
      }
    }
    scanning = true;
    scanStatus = "กำลังอ่านรูป…";
    render();
    photos.execute(
        () -> {
          try {
            Photos.scan(getApplicationContext(), p, u);
            scanStatus = "ตรวจเสร็จแล้ว • ตรวจต่อได้ครั้งละ 30 รูป";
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
    if (code == RESULT_OK && i != null && i.getData() != null) scan(i.getData());
  }

  String baht(long n) {
    return String.format(Locale.US, "฿%,.2f", java.math.BigDecimal.valueOf(n, 2));
  }

  void render() {
    if (isDestroyed() || isFinishing()) return;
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
        long total = 0, a = 0, debt = 0, month = 0;
        for (JSONObject r : rows) {
          if (r.optString("status").equals("void")) continue;
          long n = cents(r.getString("amount"));
          boolean payer = r.optString("paid_by").equals("A");
          if (r.optString("type").equals("settlement")) {
            debt += payer ? n : -n;
            continue;
          }
          long part = share(n, r.optString("split"));
          total += n;
          a += part;
          debt += (payer ? n : 0) - part;
          if (r.optString("date").startsWith(YearMonth.now().toString())) month += n;
        }
        LinearLayout hero = card();
        style(hero, 0xff153e37);
        line(hero, "ค่าใช้จ่ายเดือนนี้", 15).setTextColor(0xffccf5af);
        line(hero, baht(month), 32).setTextColor(-1);
        line(
                hero,
                "ทุกเดือน   " + baht(total) + "\nA   " + baht(a) + "     B   " + baht(total - a),
                15)
            .setTextColor(-1);
        LinearLayout d = card();
        line(
            d,
            debt == 0
                ? "ไม่มีเงินค้างกัน"
                : (debt > 0 ? "B ต้องคืน A   " : "A ต้องคืน B   ") + baht(Math.abs(debt)),
            20);
        line(d, "ทุกเดือน • รวมรายการรอส่ง " + pending + " รายการ", 13);
        button(body, "＋ เพิ่มรายการ / คืนเงิน", () -> edit(new JSONObject()));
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
        if (p.contains("since")) {
          line(body, "ตรวจเฉพาะรูปที่ Android อนุญาต", 13);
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
                new File(getFilesDir(), id + ".jpg").delete();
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
                  + (r.optString("type").equals("settlement") ? "คืนเงิน" : r.optString("split"))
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
        button(body, "สมาชิก " + member() + " • ตั้งค่าการเชื่อมต่อ", this::settings);
        button(body, "ซิงก์อีกครั้ง", this::sync);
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

  void settings() {
    LinearLayout l = col();
    Spinner m = select(l, "สมาชิก", new String[] {"A", "B"}, member());
    EditText url = field(l, "URL ของ Apps Script", p.getString("url", "")),
        key = field(l, "รหัสสมาชิก • เว้นว่างเพื่อใช้เดิม", "");
    key.setInputType(129);
    ScrollView settingsForm = new ScrollView(this);
    settingsForm.addView(l);
    new AlertDialog.Builder(this)
        .setView(settingsForm)
        .setPositiveButton(
            "บันทึก",
            (d, i) -> {
              try {
                if (syncing) {
                  toast("รอซิงก์เสร็จก่อน");
                  return;
                }
                SharedPreferences.Editor e =
                    p.edit().putString("member", m.getSelectedItem().toString());
                if (!str(url).isEmpty()) {
                  if (!str(url).matches("https://script\\.google\\.com/macros/s/[\\w-]+/exec"))
                    throw new Exception();
                  if (!str(key).isEmpty()) e.putString("key", Sync.secret(str(key), true));
                  else if (!str(url).equals(p.getString("url", ""))) throw new Exception();
                  e.putString("url", str(url));
                } else e.remove("url").remove("key");
                e.apply();
                status = "ข้อมูลในเครื่อง";
                recreate();
              } catch (Exception ex) {
                toast("ตรวจ URL และรหัสสมาชิก");
              }
            })
        .setNegativeButton("กลับ", null)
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
            new String[] {"ค่าใช้จ่าย", "คืนเงิน"},
            r.optString("type").equals("settlement") ? "คืนเงิน" : "ค่าใช้จ่าย");
    EditText title = field(l, "รายการ", r.optString("description", slip ? "โอนเงิน" : "")),
        amount = field(l, "จำนวนเงิน (บาท)", r.optString("amount")),
        date = field(l, "วันที่ ค.ศ. YYYY-MM-DD", r.optString("date", LocalDate.now().toString()));
    amount.setInputType(8194);
    Spinner payer = select(l, "ผู้จ่าย", new String[] {"A", "B"}, r.optString("paid_by", member()));
    Spinner split =
        select(
            l,
            "ของใคร • HALF หารครึ่ง (คืนเงินไม่ใช้ช่องนี้)",
            new String[] {"HALF", "A", "B"},
            r.optString("split", "HALF"));
    Spinner method =
        select(l, "วิธีจ่าย", methods, r.optString("payment_method", slip ? "โอนเงิน" : ""));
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
    EditText cat = field(l, "หมวด", r.optString("category")),
        note = field(l, "หมายเหตุ", r.optString("note"));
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
    dlg.getButton(-1)
        .setOnClickListener(
            v -> {
              try {
                LocalDate day = LocalDate.parse(str(date));
                if (day.getYear() < 2000 || day.getYear() > 2100) throw new Exception();
                if (str(title).isEmpty()
                    || str(title).length() > 200
                    || str(cat).length() > 60
                    || str(note).length() > 2000) throw new Exception();
                String id = r.optString("id", UUID.randomUUID().toString());
                boolean repay = type.getSelectedItemPosition() == 1;
                JSONObject j =
                    new JSONObject()
                        .put("id", id)
                        .put("date", day.toString())
                        .put("description", str(title))
                        .put(
                            "amount",
                            java.math.BigDecimal.valueOf(cents(str(amount)), 2).toPlainString())
                        .put("paid_by", payer.getSelectedItem())
                        .put("split", repay ? "" : split.getSelectedItem())
                        .put("type", repay ? "settlement" : "expense")
                        .put("category", str(cat))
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
