package th.co.harngun;

import static th.co.harngun.I18n.*;
import static th.co.harngun.Rules.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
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
  static String scanStatus = "", status = "";
  SharedPreferences p;
  LinearLayout body;
  TextView heading, subStatus, memberPill, slipBadge;
  View[] navPills = new View[4];
  ImageView[] navIcons = new ImageView[4];
  TextView[] navLabels = new TextView[4];
  int entryFilter = 0, lastInboxCount = 0;

  static final int[] RING_COLORS = {0xff00897b, 0xff7e57c2, 0xffef6c00, 0xff1e88e5, 0xffd81b60};

  static final class DonutRingView extends View {
    final long[] values;
    final String centerMain, centerSub;

    DonutRingView(Context c, long[] values, String centerMain, String centerSub) {
      super(c);
      this.values = values;
      this.centerMain = centerMain;
      this.centerSub = centerSub;
    }

    protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float d = getResources().getDisplayMetrics().density;
      float stroke = 14 * d;
      float size = Math.min(getWidth(), getHeight()) - stroke - 8 * d;
      if (size <= 0) return;
      float left = (getWidth() - size) / 2f, top = (getHeight() - size) / 2f;
      RectF oval = new RectF(left, top, left + size, top + size);
      Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
      track.setStyle(Paint.Style.STROKE);
      track.setStrokeWidth(stroke);
      track.setColor(0xffe9f0ed);
      canvas.drawOval(oval, track);
      long sum = 0;
      for (long v : values) if (v > 0) sum += v;
      if (sum > 0) {
        Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(stroke);
        arc.setStrokeCap(Paint.Cap.ROUND);
        float start = -90f;
        int nonZero = 0;
        for (long v : values) if (v > 0) nonZero++;
        float gap = nonZero > 1 ? 6f : 0f;
        for (int i = 0; i < values.length; i++) {
          if (values[i] <= 0) continue;
          float sweep = Math.max(4f, 360f * values[i] / sum - gap);
          arc.setColor(RING_COLORS[i % RING_COLORS.length]);
          canvas.drawArc(oval, start + gap / 2f, sweep, false, arc);
          start += 360f * values[i] / sum;
        }
      }
      Paint mainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
      mainPaint.setColor(0xff141d1a);
      mainPaint.setTextSize(21 * d);
      mainPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
      mainPaint.setTextAlign(Paint.Align.CENTER);
      float cy = getHeight() / 2f;
      canvas.drawText(centerMain, getWidth() / 2f, cy + 4 * d, mainPaint);
      Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
      subPaint.setColor(0xff55635d);
      subPaint.setTextSize(11.5f * d);
      subPaint.setTextAlign(Paint.Align.CENTER);
      canvas.drawText(centerSub, getWidth() / 2f, cy + 23 * d, subPaint);
    }
  }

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
    if ("transfer".equals(row.optString("type")))
      return t("Transfer • ย้ายเงินระหว่างบัญชีตัวเอง", "Transfer • Own accounts");
    return (row.optString("type").equals("settlement") ? t("คืนให้ ", "Paid back ") : "")
        + row.optString("split").replace(",", " + ");
  }

  void task(Callable<String> work) {
    if (syncing) {
      toast(t("รอประมวลผลเสร็จก่อน", "Please wait for the current task to finish"));
      return;
    }
    syncing = true;
    network.execute(
        () -> {
          try {
            status = work.call();
          } catch (Exception e) {
            status =
                t(
                    "เชื่อมต่อไม่สำเร็จ กรุณาตรวจอินเทอร์เน็ตและสิทธิ์",
                    "Connection failed. Please check internet and permissions.");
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
    EditText name = field(l, t("ชื่อสมาชิก", "Member name"), previous);
    EditText email =
        adding
            ? field(
                l,
                t(
                    "Gmail ที่จะได้รับสิทธิ์แก้ไขชีตและลิงก์เข้าแอป",
                    "Gmail to receive sheet edit access & app invite link"),
                "")
            : null;
    if (adding) email.setInputType(33);
    AlertDialog d =
        new AlertDialog.Builder(this)
            .setView(l)
            .setTitle(
                adding
                    ? t("เชิญสมาชิก / ส่งซ้ำ", "Invite / Resend invite")
                    : t("เปลี่ยนชื่อรวมถึงรายการเดิม", "Rename member & past entries"))
            .setPositiveButton(
                adding ? t("แชร์และส่งอีเมล", "Share & send email") : t("บันทึก", "Save"), null)
            .setNegativeButton(t("กลับ", "Cancel"), null)
            .show();
    d.getButton(-1)
        .setOnClickListener(
            v -> {
              String n = str(name), address = adding ? str(email).toLowerCase(Locale.ROOT) : "";
              if (!n.matches("[\\p{L}\\p{M}][\\p{L}\\p{M}\\p{N} ._-]{0,29}")) {
                name.setError(
                    t(
                        "ใช้ชื่อที่ขึ้นต้นด้วยตัวอักษร ไม่เกิน 30 ตัว",
                        "Start with a letter, up to 30 characters"));
                return;
              }
              if (adding && !address.matches("[a-z0-9][a-z0-9._+-]*@gmail[.]com")) {
                email.setError(t("ตรวจ Gmail", "Check Gmail address"));
                return;
              }
              if (syncing) {
                toast(t("กรุณารอซิงก์เสร็จ", "Please wait for sync to finish"));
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
      toast(t("ลิงก์เชิญไม่ถูกต้อง", "Invalid invite link"));
      return;
    }
    String url = "https://script.google.com/macros/s/" + deployment + "/exec", ticket = code;
    if (getSharedPreferences("shared", 0).contains("sheet")
        && !url.equals(getSharedPreferences("shared", 0).getString("url", ""))) {
      toast(t("เชื่อมกับกลุ่มอื่นแล้ว", "Already linked to another group"));
      return;
    }

    new AlertDialog.Builder(this)
        .setTitle(t("เข้ากลุ่มจดกัน", "Join JotGun group"))
        .setMessage(
            t(
                "ยืนยันคำเชิญจากเจ้าของกลุ่มที่คุณรู้จักเพื่อเชื่อมกับ Google Sheets",
                "Confirm the invite from a group owner you know to connect to Google Sheets"))
        .setPositiveButton(
            t("เข้าร่วม", "Join"),
            (d, w) ->
                task(
                    () -> {
                      SharedPreferences shared = getSharedPreferences("shared", 0);
                      String result = Sync.join(shared, url, ticket);
                      if (shared.contains("sheet")
                          && shared.getBoolean("linked", false)
                          && !result.equals(Sync.joinExpired())) {
                        getSharedPreferences("mode", 0).edit().putBoolean("group", true).apply();
                        runOnUiThread(
                            () -> {
                              p = shared;
                              render();
                            });
                      }
                      return result;
                    }))
        .setNegativeButton(t("กลับ", "Cancel"), null)
        .show();
  }

  void paste() {
    LinearLayout l = col();
    EditText link = field(l, t("วางลิงก์จากอีเมลเชิญ", "Paste link from invite email"), "");
    new AlertDialog.Builder(this)
        .setView(l)
        .setPositiveButton(t("เปิดลิงก์", "Open link"), (d, w) -> accept(Uri.parse(str(link))))
        .setNegativeButton(t("กลับ", "Cancel"), null)
        .show();
  }

  void localNames() {
    LinearLayout l = col();
    String[] original = names();
    EditText[] fields = new EditText[5];
    for (int i = 0; i < 5; i++)
      fields[i] =
          field(
              l,
              i == 0 ? t("ชื่อของฉัน", "My name") : t("ชื่อเพื่อน " + i, "Friend " + i + " name"),
              i < original.length ? original[i] : "");
    ScrollView sv = new ScrollView(this);
    sv.addView(l);
    new AlertDialog.Builder(this)
        .setTitle(t("ชื่อในเครื่อง", "Local names"))
        .setView(sv)
        .setPositiveButton(
            t("บันทึก", "Save"),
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
                toast(t("ตั้งชื่อให้ครบและไม่ซ้ำกัน", "Enter valid, unique names"));
              }
            })
        .setNegativeButton(t("กลับ", "Cancel"), null)
        .show();
  }

  void chooseLanguage() {
    new AlertDialog.Builder(this)
        .setTitle(t("เลือกภาษา / Language", "Language / เลือกภาษา"))
        .setSingleChoiceItems(
            new String[] {"ไทย", "English"},
            I18n.en ? 1 : 0,
            (d, which) -> {
              boolean nextEn = which == 1;
              if (nextEn != I18n.en) {
                I18n.en = nextEn;
                getSharedPreferences("mode", 0)
                    .edit()
                    .putString("lang", nextEn ? "en" : "th")
                    .apply();
                status = "";
                scanStatus = "";
                updateNavLabels();
                render();
              }
              d.dismiss();
            })
        .setNegativeButton(t("กลับ", "Cancel"), null)
        .show();
  }

  void updateNavLabels() {
    String[] tabs = {
      t("ภาพรวม", "Overview"),
      t("สลิป", "Slips"),
      t("รายการ", "Entries"),
      t("ตั้งค่า", "Settings")
    };
    for (int i = 0; i < 4; i++) {
      if (navLabels[i] == null) continue;
      navLabels[i].setText(tabs[i]);
      boolean active = i == tab;
      style(navPills[i], active ? 0xffcdeee4 : 0x00000000, 16, 0);
      navIcons[i].setColorFilter(active ? 0xff005144 : 0xff46534e);
      navLabels[i].setTextColor(active ? 0xff005144 : 0xff46534e);
      navLabels[i].setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
    }
    if (slipBadge != null) {
      slipBadge.setVisibility(lastInboxCount > 0 ? View.VISIBLE : View.GONE);
      slipBadge.setText(lastInboxCount > 99 ? "99+" : String.valueOf(lastInboxCount));
    }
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
    l.setPadding(dp(16), dp(12), dp(16), dp(12));
    return l;
  }

  LinearLayout row() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.HORIZONTAL);
    l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  void style(View v, int color) {
    style(v, color, 22, 0);
  }

  void style(View v, int color, int radiusDp, int strokeColor) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radiusDp));
    if (strokeColor != 0) d.setStroke(Math.max(1, dp(1)), strokeColor);
    v.setBackground(d);
  }

  TextView line(LinearLayout l, String s, float size) {
    TextView t = new TextView(this);
    t.setTextSize(size);
    t.setTextColor(0xff141d1a);
    t.setText(s);
    t.setPadding(dp(4), dp(5), dp(4), dp(5));
    l.addView(t, -1, -2);
    return t;
  }

  TextView muted(LinearLayout l, String s, float size) {
    TextView tv = line(l, s, size);
    tv.setTextColor(0xff55635d);
    return tv;
  }

  TextView badge(LinearLayout l, String text, int bg, int fg) {
    TextView tv = new TextView(this);
    tv.setText(text);
    tv.setTextSize(12);
    tv.setTextColor(fg);
    tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tv.setPadding(dp(10), dp(4), dp(10), dp(4));
    style(tv, bg, 16, 0);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.setMargins(0, 0, dp(6), 0);
    l.addView(tv, lp);
    return tv;
  }

  Button button(LinearLayout l, String s, Runnable r) {
    return pillButton(l, s, 0xff006b5b, 0xffffffff, r);
  }

  Button tonalButton(LinearLayout l, String s, Runnable r) {
    return pillButton(l, s, 0xffcdeee4, 0xff005144, r);
  }

  Button subtleButton(LinearLayout l, String s, Runnable r) {
    return pillButton(l, s, 0xffe8f1ed, 0xff283530, r);
  }

  Button pillButton(LinearLayout l, String s, int bg, int fg, Runnable r) {
    Button b = new Button(this);
    b.setText(s);
    b.setTextSize(13.5f);
    b.setPadding(dp(14), dp(10), dp(14), dp(10));
    b.setMinimumHeight(dp(42));
    b.setMinHeight(dp(42));
    b.setAllCaps(false);
    b.setTextColor(fg);
    b.setStateListAnimator(null);
    style(b, bg, 22, 0);
    b.setOnClickListener(v -> r.run());
    boolean horiz = l.getOrientation() == LinearLayout.HORIZONTAL;
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(horiz ? 0 : -1, -2, horiz ? 1 : 0);
    lp.setMargins(dp(3), dp(5), dp(3), dp(5));
    l.addView(b, lp);
    return b;
  }

  Button chipButton(LinearLayout l, String s, int bg, int fg, Runnable r) {
    Button b = new Button(this);
    b.setText(s);
    b.setTextSize(13);
    b.setPadding(dp(14), dp(7), dp(14), dp(7));
    b.setMinimumHeight(dp(36));
    b.setMinHeight(dp(36));
    b.setMinWidth(0);
    b.setMinimumWidth(0);
    b.setAllCaps(false);
    b.setTextColor(fg);
    b.setStateListAnimator(null);
    style(b, bg, 18, bg == 0xffffffff ? 0xffdce6e2 : 0);
    b.setOnClickListener(v -> r.run());
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.setMargins(0, dp(3), dp(8), dp(3));
    l.addView(b, lp);
    return b;
  }

  LinearLayout card() {
    LinearLayout c = col();
    style(c, 0xffffffff, 24, 0xffe3ece8);
    body.addView(c, -1, -2);
    body.addView(new View(this), 1, dp(12));
    return c;
  }

  EditText field(LinearLayout l, String label, String value) {
    TextView lbl = line(l, label, 12.5f);
    lbl.setTextColor(0xff46534e);
    lbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    EditText e = new EditText(this);
    e.setSingleLine();
    e.setText(value);
    e.setTextSize(16);
    e.setTextColor(0xff141d1a);
    e.setPadding(dp(12), dp(10), dp(12), dp(10));
    style(e, 0xffffffff, 14, 0xffd4e0db);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(0, 0, 0, dp(6));
    l.addView(e, lp);
    return e;
  }

  Spinner select(LinearLayout l, String title, String[] options, String current) {
    return select(l, title, options, null, current);
  }

  Spinner select(LinearLayout l, String title, String[] options, String[] labels, String current) {
    TextView lbl = line(l, title, 12.5f);
    lbl.setTextColor(0xff46534e);
    lbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    Spinner s = new Spinner(this);
    setOptions(s, options, labels, current);
    style(s, 0xffffffff, 14, 0xffd4e0db);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
    lp.setMargins(0, 0, 0, dp(6));
    l.addView(s, lp);
    return s;
  }

  void setOptions(Spinner s, String[] options, String current) {
    setOptions(s, options, null, current);
  }

  void setOptions(Spinner s, String[] options, String[] customLabels, String current) {
    String[] labels = customLabels != null ? customLabels.clone() : options.clone();
    for (int i = 0; i < labels.length; i++) if (labels[i].isEmpty()) labels[i] = emptyOption();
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
    SharedPreferences mode = getSharedPreferences("mode", 0);
    I18n.en = "en".equals(mode.getString("lang", "th"));
    p = getSharedPreferences(mode.getBoolean("group", false) ? "shared" : "ledger", 0);
    if (!mode.getBoolean("group", false) && !p.getBoolean("namedV4", false)) {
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
        toast(t("ตรวจรายการเก่าก่อนใช้งาน", "Review old entries before use"));
      }
    }
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setOnApplyWindowInsetsListener(
        (view, insets) -> {
          view.setPadding(
              insets.getSystemWindowInsetLeft(),
              insets.getSystemWindowInsetTop(),
              insets.getSystemWindowInsetRight(),
              insets.getSystemWindowInsetBottom());
          return insets.consumeSystemWindowInsets();
        });
    root.setBackgroundColor(0xfff4f8f6);
    LinearLayout header = row();
    header.setPadding(dp(16), dp(12), dp(16), dp(8));
    ImageView logo = new ImageView(this);
    logo.setImageResource(R.drawable.jotgun);
    logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
    style(logo, 0xffdff5ed, 12, 0);
    logo.setClipToOutline(true);
    LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(40), dp(40));
    logoLp.setMargins(0, 0, dp(10), 0);
    header.addView(logo, logoLp);
    LinearLayout titleCol = new LinearLayout(this);
    titleCol.setOrientation(LinearLayout.VERTICAL);
    heading = new TextView(this);
    heading.setText(t("จดกัน", "JotGun"));
    heading.setTextSize(19);
    heading.setTextColor(0xff141d1a);
    heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    titleCol.addView(heading, -1, -2);
    subStatus = new TextView(this);
    subStatus.setTextSize(12);
    subStatus.setTextColor(0xff006b5b);
    titleCol.addView(subStatus, -1, -2);
    header.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1));
    memberPill = new TextView(this);
    memberPill.setTextSize(12.5f);
    memberPill.setTextColor(0xff005144);
    memberPill.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    memberPill.setPadding(dp(12), dp(6), dp(12), dp(6));
    style(memberPill, 0xffe6f1ec, 18, 0);
    memberPill.setOnClickListener(
        v -> {
          tab = 3;
          render();
          scroll.scrollTo(0, 0);
        });
    header.addView(memberPill, -2, -2);
    root.addView(header, -1, -2);
    scroll = new ScrollView(this);
    body = col();
    body.setPadding(dp(14), dp(4), dp(14), dp(16));
    scroll.addView(body);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    View navDivider = new View(this);
    navDivider.setBackgroundColor(0xffdce7e2);
    root.addView(navDivider, -1, Math.max(1, dp(1)));
    LinearLayout nav = row();
    nav.setBackgroundColor(0xffedf4f1);
    nav.setPadding(dp(8), dp(8), dp(8), dp(10));
    root.addView(nav, -1, -2);
    int[] iconRes = {
      R.drawable.ic_nav_overview,
      R.drawable.ic_nav_slips,
      R.drawable.ic_nav_entries,
      R.drawable.ic_nav_settings
    };
    for (int i = 0; i < 4; i++) {
      int x = i;
      LinearLayout item = new LinearLayout(this);
      item.setOrientation(LinearLayout.VERTICAL);
      item.setGravity(Gravity.CENTER_HORIZONTAL);
      item.setPadding(dp(2), dp(2), dp(2), dp(2));
      FrameLayout iconWrap = new FrameLayout(this);
      FrameLayout pill = new FrameLayout(this);
      navPills[i] = pill;
      ImageView ic = new ImageView(this);
      ic.setImageResource(iconRes[i]);
      ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
      navIcons[i] = ic;
      pill.addView(ic, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
      iconWrap.addView(pill, new FrameLayout.LayoutParams(dp(64), dp(32), Gravity.CENTER));
      if (i == 1) {
        slipBadge = new TextView(this);
        slipBadge.setTextSize(10);
        slipBadge.setTextColor(0xffffffff);
        slipBadge.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        slipBadge.setGravity(Gravity.CENTER);
        slipBadge.setPadding(dp(4), 0, dp(4), 0);
        slipBadge.setMinWidth(dp(18));
        style(slipBadge, 0xff6246b0, 9, 0);
        slipBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams bLp =
            new FrameLayout.LayoutParams(-2, dp(18), Gravity.TOP | Gravity.END);
        bLp.setMargins(0, 0, dp(8), 0);
        iconWrap.addView(slipBadge, bLp);
      }
      item.addView(iconWrap, new LinearLayout.LayoutParams(dp(72), dp(34)));
      TextView lbl = new TextView(this);
      lbl.setTextSize(12);
      lbl.setGravity(Gravity.CENTER);
      lbl.setPadding(0, dp(3), 0, 0);
      navLabels[i] = lbl;
      item.addView(lbl, -2, -2);
      item.setOnClickListener(
          v -> {
            tab = x;
            render();
            scroll.scrollTo(0, 0);
          });
      nav.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
    }
    updateNavLabels();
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
            status =
                t(
                    "ยังไม่ซิงก์ • ตรวจอินเทอร์เน็ตและการตั้งค่า",
                    "Not synced • Check internet and settings");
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
        scanStatus =
            t(
                "ต้องอนุญาตอ่านรูปหรือเลือกโฟลเดอร์สลิปก่อน",
                "Allow photo access or select a slip folder first");
        render();
        return;
      }
    }
    SharedPreferences prefs = p;
    scanning = true;
    scanStatus = t("กำลังอ่านรูป…", "Scanning images…");
    render();
    photos.execute(
        () -> {
          try {
            scanStatus = Photos.scan(getApplicationContext(), prefs, u);
          } catch (Exception | LinkageError e) {
            scanStatus =
                t(
                    "อ่านรูปบางรายการไม่ได้ ลองเลือกรูปเอง",
                    "Could not read some images. Try picking an image manually.");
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
        toast(t("ให้สิทธิ์อ่านโฟลเดอร์นี้ไม่ได้", "Cannot grant read access to this folder"));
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
    boolean groupMode = p.contains("sheet");
    heading.setText(t("จดกัน", "JotGun"));
    String currentStatus = status.isEmpty() ? t("ข้อมูลในเครื่อง", "Local data") : status;
    subStatus.setText("● " + currentStatus + (syncing ? t(" • กำลังซิงก์", " • Syncing") : ""));
    memberPill.setText(member() + (groupMode ? t(" • กลุ่ม", " • Group") : t(" • ในเครื่อง", " • Local")));
    body.removeAllViews();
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
      lastInboxCount = inbox.size();
      updateNavLabels();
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
        String[] roster = names();
        LinearLayout hero = card();
        LinearLayout heroTop = row();
        TextView heroTitle = new TextView(this);
        heroTitle.setText(t("ค่าใช้จ่ายเดือนนี้", "This month's expenses"));
        heroTitle.setTextSize(15);
        heroTitle.setTextColor(0xff141d1a);
        heroTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heroTop.addView(heroTitle, new LinearLayout.LayoutParams(0, -2, 1));
        badge(heroTop, YearMonth.now().toString(), 0xffe6f4ef, 0xff006b5b);
        hero.addView(heroTop, -1, -2);
        DonutRingView ring =
            new DonutRingView(
                this,
                group.costs,
                baht(month),
                t("สะสม ", "All time ") + baht(total));
        LinearLayout.LayoutParams ringLp = new LinearLayout.LayoutParams(dp(186), dp(186));
        ringLp.gravity = Gravity.CENTER_HORIZONTAL;
        ringLp.setMargins(0, dp(8), 0, dp(8));
        hero.addView(ring, ringLp);
        HorizontalScrollView memberScroll = new HorizontalScrollView(this);
        memberScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout memberRow = row();
        for (int i = 0; i < roster.length; i++) {
          if (roster[i].isEmpty() && group.costs[i] == 0) continue;
          LinearLayout tile = new LinearLayout(this);
          tile.setOrientation(LinearLayout.VERTICAL);
          tile.setGravity(Gravity.CENTER);
          tile.setPadding(dp(12), dp(8), dp(12), dp(8));
          style(tile, 0xfff4f8f6, 16, 0xffe3ece8);
          LinearLayout nameRow = row();
          View dot = new View(this);
          style(dot, RING_COLORS[i % RING_COLORS.length], 6, 0);
          LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
          dotLp.setMargins(0, 0, dp(5), 0);
          nameRow.addView(dot, dotLp);
          TextView nm = new TextView(this);
          nm.setText(roster[i]);
          nm.setTextSize(12);
          nm.setTextColor(0xff46534e);
          nameRow.addView(nm, -2, -2);
          tile.addView(nameRow, -2, -2);
          TextView val = new TextView(this);
          val.setText(baht(group.costs[i]));
          val.setTextSize(13);
          val.setTextColor(0xff141d1a);
          val.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          tile.addView(val, -2, -2);
          LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, -2);
          tLp.setMargins(0, 0, dp(8), 0);
          memberRow.addView(tile, tLp);
        }
        memberScroll.addView(memberRow);
        hero.addView(memberScroll, -1, -2);

        List<long[]> transfers = group.transfers();
        long settleTotal = 0;
        for (long[] tr : transfers) settleTotal += tr[2];
        LinearLayout metrics = row();
        LinearLayout slipTile = col();
        style(slipTile, 0xffffffff, 24, 0xffe3ece8);
        slipTile.setOnClickListener(
            v -> {
              tab = 1;
              render();
              scroll.scrollTo(0, 0);
            });
        badge(slipTile, t("สลิปรอยืนยัน", "Pending slips"), 0xffefe8fb, 0xff6246b0);
        TextView slipNum = line(slipTile, inbox.size() + t(" ใบ", " slips"), 20);
        slipNum.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView slipGo = line(slipTile, t("แตะเพื่อตรวจสอบ →", "Tap to review →"), 12);
        slipGo.setTextColor(0xff6246b0);
        LinearLayout.LayoutParams mLeft = new LinearLayout.LayoutParams(0, -2, 1);
        mLeft.setMargins(0, 0, dp(6), dp(12));
        metrics.addView(slipTile, mLeft);

        LinearLayout settleTile = col();
        style(settleTile, 0xffffffff, 24, 0xffe3ece8);
        badge(settleTile, t("เคลียร์หนี้สุทธิ", "Net settlement"), 0xfffef1df, 0xffb25e09);
        TextView settleNum =
            line(
                settleTile,
                transfers.isEmpty() ? t("ครบแล้ว", "Settled") : baht(settleTotal),
                20);
        settleNum.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView settleSub =
            line(
                settleTile,
                transfers.isEmpty()
                    ? t("ไม่มีเงินค้างกัน", "All settled up")
                    : transfers.size() + t(" รายการค้าง", " transfer(s)"),
                12);
        settleSub.setTextColor(0xffb25e09);
        LinearLayout.LayoutParams mRight = new LinearLayout.LayoutParams(0, -2, 1);
        mRight.setMargins(dp(6), 0, 0, dp(12));
        metrics.addView(settleTile, mRight);
        body.addView(metrics, -1, -2);

        if (!transfers.isEmpty() || pending > 0) {
          LinearLayout d = card();
          TextView st =
              line(
                  d,
                  transfers.isEmpty()
                      ? t("สถานะซิงก์", "Sync status")
                      : t("แนะนำการคืนเงินสุทธิ", "Suggested net settlements"),
                  15);
          st.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          for (long[] tr : transfers) {
            LinearLayout item = row();
            item.setPadding(dp(12), dp(10), dp(12), dp(10));
            style(item, 0xfff4f8f6, 16, 0);
            TextView who = new TextView(this);
            who.setText(roster[(int) tr[0]] + " → " + roster[(int) tr[1]]);
            who.setTextSize(14);
            who.setTextColor(0xff141d1a);
            who.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            item.addView(who, new LinearLayout.LayoutParams(0, -2, 1));
            TextView amt = new TextView(this);
            amt.setText(baht(tr[2]));
            amt.setTextSize(14);
            amt.setTextColor(0xff006b5b);
            amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            item.addView(amt, -2, -2);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(-1, -2);
            iLp.setMargins(0, dp(4), 0, dp(4));
            d.addView(item, iLp);
          }
          muted(
              d,
              t(
                  "ทุกเดือน • รวมรายการรอส่ง " + pending + " รายการ",
                  "All time • " + pending + " pending upload"),
              12);
        }
        button(body, t("＋ เพิ่มรายการ", "＋ Add entry"), () -> edit(new JSONObject()));
      } else if (tab == 1) {
        LinearLayout ctrl = card();
        LinearLayout top = row();
        TextView title = new TextView(this);
        title.setText(t("รอยืนยัน " + inbox.size() + " รูป", "Pending review (" + inbox.size() + ")"));
        title.setTextSize(17);
        title.setTextColor(0xff141d1a);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (p.contains("since")) badge(top, t("อัตโนมัติ: เปิด", "Auto: On"), 0xffe6f4ef, 0xff006b5b);
        ctrl.addView(top, -1, -2);
        if (!scanStatus.isEmpty()) muted(ctrl, scanStatus, 13);
        HorizontalScrollView actionsScroll = new HorizontalScrollView(this);
        actionsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = row();
        chipButton(
            actions,
            t("＋ เลือกรูปสลิป", "＋ Pick slip"),
            0xff006b5b,
            0xffffffff,
            () ->
                startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE),
                    1));
        chipButton(
            actions,
            p.contains("slipFolder")
                ? t("เปลี่ยนโฟลเดอร์สลิป", "Change folder")
                : t("เลือกโฟลเดอร์สลิป เช่น SCB", "Select slip folder"),
            0xffe8f1ed,
            0xff1f332d,
            () ->
                startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                        .addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    3));
        chipButton(
            actions,
            t("ตรวจอัตโนมัติ / เพิ่มสิทธิ์", "Auto-scan / Permission"),
            0xffe8f1ed,
            0xff1f332d,
            () ->
                new AlertDialog.Builder(this)
                    .setTitle(t("อ่านรูปในเครื่องตั้งแต่เมื่อไร", "Scan device photos since"))
                    .setItems(
                        new String[] {t("วันนี้", "Today"), t("ย้อนหลัง 7 วัน", "Last 7 days")},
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
        actionsScroll.addView(actions);
        LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(-1, -2);
        asLp.setMargins(0, dp(6), 0, dp(4));
        ctrl.addView(actionsScroll, asLp);
        muted(
            ctrl,
            t(
                "เลือกเฉพาะโฟลเดอร์สลิป • รูปทุกใบในโฟลเดอร์โดยตรงที่อยู่ในช่วงตรวจจะเข้าคิวให้ยืนยัน",
                "Choose a slip folder only • All direct images in range will be queued for review"),
            12);
        if (p.contains("slipFolder")) {
          muted(
              ctrl,
              t("โฟลเดอร์ที่เลือก • ", "Selected folder • ")
                  + Uri.parse(p.getString("slipFolder", "")).getLastPathSegment(),
              12);
          subtleButton(
              ctrl,
              t("ยกเลิกการเลือกโฟลเดอร์", "Clear selected folder"),
              () -> {
                String old = p.getString("slipFolder", "");
                p.edit().remove("slipFolder").apply();
                releaseFolder(old);
                render();
              });
        }
        if (p.contains("since")) {
          muted(
              ctrl,
              t("เริ่มตรวจ ", "Scanning since ")
                  + Instant.ofEpochSecond(p.getLong("since", 0))
                      .atZone(ZoneId.systemDefault())
                      .toLocalDate(),
              12);
          if (checkSelfPermission(permission())
              != android.content.pm.PackageManager.PERMISSION_GRANTED)
            muted(
                ctrl,
                canReadGallery(this)
                    ? t(
                        "Android ให้ดูเฉพาะรูปที่เลือก • เพิ่มสิทธิ์หรือเลือกโฟลเดอร์สลิป",
                        "Android only allows selected photos • Add permission or pick a slip folder")
                    : t(
                        "ไม่มีสิทธิ์คลังรูป • ตรวจได้เฉพาะโฟลเดอร์ที่เลือก",
                        "No gallery permission • Scanning selected folder only"),
                12);
          LinearLayout scanBtns = row();
          tonalButton(scanBtns, t("ตรวจต่อ", "Scan more"), () -> scan(null));
          subtleButton(
              scanBtns,
              t("หยุดตรวจอัตโนมัติ", "Stop auto-scan"),
              () -> {
                p.edit().remove("since").apply();
                render();
              });
          ctrl.addView(scanBtns, -1, -2);
        }
        for (JSONObject r : inbox) {
          LinearLayout c = card();
          LinearLayout head = row();
          String bName = bankLabel(r.optString("bank"));
          badge(
              head,
              bName.isEmpty() ? "SLIP" : bName,
              0xffefe8fb,
              0xff6246b0);
          TextView amt = new TextView(this);
          amt.setText(
              (r.optString("amount").isEmpty() ? "—" : "฿" + r.optString("amount"))
                  + (r.optString("date").isEmpty() ? "" : "  •  " + r.optString("date")));
          amt.setTextSize(16);
          amt.setTextColor(0xff141d1a);
          amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          head.addView(amt, new LinearLayout.LayoutParams(0, -2, 1));
          c.addView(head, -1, -2);
          String dest = r.optString("destination");
          if (!dest.isEmpty()) muted(c, t("ปลายทาง: ", "To: ") + dest, 13);
          LinearLayout btnRow = row();
          tonalButton(btnRow, t("ตรวจรูปและยืนยัน", "Review & confirm"), () -> edit(r));
          subtleButton(
              btnRow,
              t("ข้ามรูปนี้", "Skip"),
              () -> {
                String id = r.optString("photo");
                p.edit().putString(id, "").apply();
                if (!getSharedPreferences(p.contains("sheet") ? "ledger" : "shared", 0)
                    .contains(id)) new File(getFilesDir(), id + ".jpg").delete();
                render();
              });
          c.addView(btnRow, -1, -2);
        }
      } else if (tab == 2) {
        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filters = row();
        String[] filterLabels = {
          t("ทั้งหมด", "All"),
          t("ค่าใช้จ่าย", "Expense"),
          t("คืนเงิน", "Settlement"),
          "Transfer"
        };
        for (int i = 0; i < filterLabels.length; i++) {
          int idx = i;
          boolean active = entryFilter == idx;
          chipButton(
              filters,
              filterLabels[i],
              active ? 0xff006b5b : 0xffffffff,
              active ? 0xffffffff : 0xff3f4d47,
              () -> {
                entryFilter = idx;
                render();
              });
        }
        chipButton(filters, t("รีเฟรช", "Refresh"), 0xffcdeee4, 0xff005144, this::sync);
        filterScroll.addView(filters);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-1, -2);
        fLp.setMargins(0, 0, 0, dp(10));
        body.addView(filterScroll, fLp);
        for (JSONObject r : rows) {
          String type = r.optString("type");
          if (entryFilter == 1 && !"expense".equals(type)) continue;
          if (entryFilter == 2 && !"settlement".equals(type)) continue;
          if (entryFilter == 3 && !"transfer".equals(type)) continue;
          String id = r.getString("id");
          LinearLayout c = card();
          LinearLayout top = row();
          TextView desc = new TextView(this);
          desc.setText(r.optString("description"));
          desc.setTextSize(16);
          desc.setTextColor(0xff141d1a);
          desc.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          top.addView(desc, new LinearLayout.LayoutParams(0, -2, 1));
          TextView amt = new TextView(this);
          amt.setText(baht(cents(r.getString("amount"))));
          amt.setTextSize(16);
          amt.setTextColor("settlement".equals(type) ? 0xff006b5b : 0xff141d1a);
          amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          top.addView(amt, -2, -2);
          c.addView(top, -1, -2);
          String catName = r.optString("category");
          muted(
              c,
              r.optString("date")
                  + " • "
                  + r.optString("paid_by")
                  + t(" จ่าย • ", " paid • ")
                  + describe(r)
                  + "\n"
                  + r.optString("source")
                  + (catName.isEmpty() ? "" : " • " + catName)
                  + (r.optString("payment_method").isEmpty()
                      ? ""
                      : " • " + methodLabel(r.optString("payment_method")))
                  + (r.optString("bank").isEmpty() ? "" : " • " + bankLabel(r.optString("bank")))
                  + (r.optString("status").equals("void") ? t(" • ยกเลิก", " • Void") : ""),
              13);
          if (p.getBoolean("conflict-" + id, false))
            pillButton(
                c,
                t("ข้อมูลชนกัน • ตรวจสอบ", "Conflict • Review"),
                0xfffde8e8,
                0xffb42318,
                () ->
                    new AlertDialog.Builder(this)
                        .setMessage(
                            t(
                                "ทิ้งการแก้ในเครื่องและใช้ข้อมูลล่าสุดจากชีต?",
                                "Discard local edits and use the latest data from Google Sheets?"))
                        .setPositiveButton(
                            t("ใช้ชีต", "Use Sheet"),
                            (d, i) -> {
                              p.edit().remove("out-" + id).remove("conflict-" + id).apply();
                              render();
                            })
                        .setNegativeButton(t("กลับ", "Cancel"), null)
                        .show());
          else if (p.contains("out-" + id) && p.contains("url"))
            muted(c, t("รอส่ง", "Pending sync"), 12);
          else subtleButton(c, t("ดู / แก้ไข", "View / Edit"), () -> edit(r));
        }
      } else {
        LinearLayout gen = card();
        TextView genTitle = line(gen, t("ทั่วไป", "General"), 15);
        genTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tonalButton(gen, t("ภาษา • ไทย", "Language • English"), this::chooseLanguage);
        muted(
            gen,
            groupMode
                ? t("กลุ่ม Google Sheets", "Google Sheets group")
                : t(
                    "ใช้ในเครื่อง • รายการส่วนตัวจะไม่ถูกส่งเข้ากลุ่ม",
                    "Local mode • Private entries stay on this device"),
            13);
        if (getSharedPreferences("shared", 0).contains("sheet"))
          subtleButton(
              gen,
              groupMode
                  ? t("ดูรายการส่วนตัวในเครื่อง", "Switch to local entries")
                  : t("กลับเข้ากลุ่ม", "Back to group"),
              () -> {
                if (syncing || scanning) {
                  toast(t("รอประมวลผลเสร็จก่อน", "Please wait for the current task to finish"));
                  return;
                }
                getSharedPreferences("mode", 0).edit().putBoolean("group", !groupMode).commit();
                recreate();
              });
        if (p.contains("sheet"))
          subtleButton(
              gen,
              t("เปิด Google Sheets", "Open Google Sheets"),
              () ->
                  startActivity(
                      new Intent(
                          Intent.ACTION_VIEW,
                          Uri.parse(
                              "https://docs.google.com/spreadsheets/d/"
                                  + p.getString("sheet", "")
                                  + "/edit"))));

        LinearLayout catCard = card();
        TextView catTitle = line(catCard, t("หมวดหมู่", "Categories"), 15);
        catTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button(
            catCard,
            (groupMode
                    ? t("จัดการหมวดของกลุ่ม", "Manage group categories")
                    : t("จัดการหมวดส่วนตัว", "Manage local categories"))
                + " • "
                + categories().size()
                + t(" หมวด", " items"),
            this::manageCategories);
        if (groupMode) {
          String base = p.getString("groupCategories", null);
          String info;
          if (!p.getBoolean("categoryApi", base != null)) {
            info =
                p.contains("categoryApi")
                    ? t(
                        "สคริปต์ไม่ส่งหมวด • ให้เจ้าของอัปเดต Code.gs และ Deploy เวอร์ชันใหม่ใน Web"
                            + " app เดิม",
                        "Script does not send categories • Owner must update Code.gs and deploy a"
                            + " new version in the same Web app")
                    : t("ยังไม่ได้รับหมวด • กดซิงก์อีกครั้ง", "Categories not received yet • Tap Sync again");
          } else if ("[]".equals(base)) {
            info =
                t(
                    "ยังไม่มีหมวดกลาง • สมาชิกคนใดก็ได้เปิดจัดการหมวดของกลุ่มแล้วบันทึก",
                    "No shared categories yet • Any member can open group categories and save");
          } else {
            long at = p.getLong("categoriesReceived", 0);
            info =
                t("หมวดกลุ่ม • ", "Group categories • ")
                    + (at == 0
                        ? t("รอซิงก์", "Pending sync")
                        : t("รับล่าสุด ", "Last synced ")
                            + new java.text.SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)
                                .format(new Date(at)))
                    + "\n"
                    + String.join(" • ", categories());
          }
          muted(catCard, info, 13);
          subtleButton(
              catCard,
              t("ซิงก์อีกครั้ง", "Sync again"),
              () -> {
                sync();
                render();
              });
        }

        LinearLayout memCard = card();
        TextView memTitle = line(memCard, t("สมาชิก ", "Members ") + names().length + " / 5", 15);
        memTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        for (String name : names()) {
          if (p.getBoolean("owner", false))
            subtleButton(memCard, t("เปลี่ยนชื่อ • ", "Rename • ") + name, () -> invite(name));
          else line(memCard, "• " + name, 14);
        }
        if (!p.contains("sheet"))
          subtleButton(memCard, t("ตั้งชื่อในเครื่อง", "Edit local names"), this::localNames);
        if (p.getBoolean("owner", false))
          button(
              memCard,
              names().length == 5
                  ? t("ส่งคำเชิญซ้ำ", "Resend invite")
                  : t("เชิญสมาชิกด้วย Gmail", "Invite member via Gmail"),
              () -> invite(""));
        tonalButton(memCard, t("วางลิงก์เชิญ", "Paste invite link"), this::paste);

        LinearLayout about = card();
        muted(
            about,
            t(
                "รูปอยู่ในเครื่องเท่านั้น • แชร์ข้อมูลรายการผ่านชีตเมื่อเชื่อมต่อแล้ว\n"
                    + "Slip = อ่านสลิป\n"
                    + "App = กรอกเองในแอป\n"
                    + "Sheet = เพิ่มตรงในชีต",
                "Images stay on this device only • Entries sync via Sheets when linked\n"
                    + "Slip = Scanned from slip\n"
                    + "App = Added in app\n"
                    + "Sheet = Added directly in Sheet"),
            13);
      }
    } catch (Exception e) {
      line(body, t("ตรวจข้อมูลรายการในชีต", "Check entry data in Google Sheets"), 15);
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
      toast(
          t(
              "ให้เจ้าของอัปเดต Apps Script แล้วซิงก์อีกครั้ง",
              "Ask the owner to update Apps Script and sync again"));
      return;
    }
    LinearLayout l = col();
    line(
        l,
        t(
            "หนึ่งหมวดต่อบรรทัด • เพิ่ม ลบ หรือเปลี่ยนชื่อได้ รายการที่บันทึกแล้วจะเก็บชื่อเดิม",
            "One category per line • Add, remove, or rename. Saved entries keep their original"
                + " name."),
        14);
    EditText input = new EditText(this);
    if (group)
      line(
          l,
          t(
                  "สมาชิกทุกคนเพิ่มหมวดได้ • ใช้ร่วมกันสูงสุด 40 หมวด",
                  "Any member can manage categories • Up to 40 shared categories")
              + ("[]".equals(base)
                  ? t(
                      "\nบันทึกครั้งแรกเพื่อใช้รายการนี้ทั้งกลุ่ม",
                      "\nSave once to share this initial list with the group")
                  : ""),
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
            t(
                "เพิ่มชื่อหมวดเดิมจากเครื่องนี้เพื่อตรวจก่อนแชร์",
                "Import local categories from this device to review"),
            () -> {
              Set<String> merged = new LinkedHashSet<>(Arrays.asList(str(input).split("\n")));
              merged.addAll(old);
              input.setText(String.join("\n", merged));
              toast(
                  t(
                      "ตรวจชื่อหมวดก่อนบันทึก • ทุกคนในกลุ่มจะเห็นชื่อเหล่านี้",
                      "Review names before saving • Everyone in the group will see them"));
            });
    }
    ScrollView form = new ScrollView(this);
    form.addView(l);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(
                group
                    ? t("จัดการหมวดของกลุ่ม", "Manage group categories")
                    : t("จัดการหมวดในเครื่อง", "Manage local categories"))
            .setView(form)
            .setPositiveButton(t("บันทึก", "Save"), null)
            .setNegativeButton(t("กลับ", "Cancel"), null)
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
              toast(t("อัปเดตหมวดจากกลุ่มแล้ว", "Categories updated from group"));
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
                  input.setError(
                      t(
                          "กรอกชื่อไม่ซ้ำ ไม่เกิน 60 ตัวอักษร",
                          "Enter unique names up to 60 characters"));
                  return;
                }
              }
              if (unique.isEmpty()) {
                input.setError(t("เพิ่มอย่างน้อยหนึ่งหมวด", "Add at least one category"));
                return;
              }
              if (group) {
                if (unique.size() > 40) {
                  input.setError(t("สูงสุด 40 หมวด", "Maximum 40 categories"));
                  return;
                }
                if (syncing) {
                  toast(t("กรุณารอซิงก์เสร็จ", "Please wait for sync to finish"));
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
                      String result = outcome.message();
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

  void viewSlip(String receipt) {
    try {
      Bitmap bmp =
          Photos.decode(this, Uri.fromFile(new File(getFilesDir(), receipt + ".jpg")), 2400);
      Dialog viewer = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
      FrameLayout root = new FrameLayout(this);
      root.setBackgroundColor(0xff0e1513);
      ScrollView sv = new ScrollView(this);
      sv.setFillViewport(true);
      HorizontalScrollView hsv = new HorizontalScrollView(this);
      hsv.setFillViewport(true);
      ImageView full = new ImageView(this);
      full.setImageBitmap(bmp);
      full.setScaleType(ImageView.ScaleType.FIT_CENTER);
      full.setAdjustViewBounds(true);
      boolean[] zoomed = {false};
      int screenW = getResources().getDisplayMetrics().widthPixels;
      int screenH = getResources().getDisplayMetrics().heightPixels;
      full.setLayoutParams(new FrameLayout.LayoutParams(screenW, screenH));
      full.setOnClickListener(
          v -> {
            zoomed[0] = !zoomed[0];
            int factor = zoomed[0] ? 2 : 1;
            full.setLayoutParams(new FrameLayout.LayoutParams(screenW * factor, screenH * factor));
            full.requestLayout();
          });
      hsv.addView(full);
      sv.addView(hsv);
      root.addView(sv, -1, -1);
      TextView close = new TextView(this);
      close.setText(t("✕ ปิด • แตะรูปเพื่อซูม", "✕ Close • Tap image to zoom"));
      close.setTextSize(13);
      close.setTextColor(0xffffffff);
      close.setPadding(dp(16), dp(10), dp(16), dp(10));
      style(close, 0xcc141d1a, 20, 0x55ffffff);
      close.setOnClickListener(v -> viewer.dismiss());
      FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
      cLp.setMargins(dp(16), dp(40), dp(16), dp(16));
      root.addView(close, cLp);
      viewer.setContentView(root);
      viewer.show();
    } catch (Exception e) {
      toast(t("เปิดรูปไม่ได้", "Unable to open image"));
    }
  }

  void edit(JSONObject r) {
    boolean slip = r.has("photo"), existing = r.has("id");
    String origin = source(r.optString("source"), slip);
    LinearLayout l = col();
    l.setBackgroundColor(0xfff4f8f6);
    ScrollView sv = new ScrollView(this);
    sv.addView(l);
    String receipt = slip ? r.optString("photo") : p.getString("receipt-" + r.optString("id"), "");
    if (!receipt.isEmpty()) {
      FrameLayout previewBox = new FrameLayout(this);
      style(previewBox, 0xffeef4f1, 20, 0xffdce6e2);
      previewBox.setClipToOutline(true);
      ImageView iv = new ImageView(this);
      iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
      try {
        iv.setImageBitmap(
            Photos.decode(this, Uri.fromFile(new File(getFilesDir(), receipt + ".jpg")), 1200));
      } catch (Exception e) {
        toast(t("เปิดรูปไม่ได้", "Unable to open image"));
      }
      previewBox.addView(iv, -1, dp(220));
      TextView zoomHint = new TextView(this);
      zoomHint.setText(t("แตะเพื่อขยาย", "Tap to zoom"));
      zoomHint.setTextSize(11.5f);
      zoomHint.setTextColor(0xffffffff);
      zoomHint.setPadding(dp(10), dp(4), dp(10), dp(4));
      style(zoomHint, 0xb3141d1a, 14, 0);
      FrameLayout.LayoutParams zLp =
          new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
      zLp.setMargins(dp(10), dp(10), dp(10), dp(10));
      previewBox.addView(zoomHint, zLp);
      previewBox.setOnClickListener(v -> viewSlip(receipt));
      LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, dp(220));
      pLp.setMargins(0, 0, 0, dp(6));
      l.addView(previewBox, pLp);
      muted(
          l,
          t("ตรวจยอด วันที่ และธนาคารผู้โอนก่อนบันทึก", "Verify amount, date, and sender bank before saving"),
          12.5f);
    }
    EditText title =
            field(l, t("รายการ", "Description"), r.optString("description", slip ? t("โอนเงิน", "Transfer") : "")),
        amount = field(l, t("จำนวนเงิน (บาท)", "Amount (THB)"), r.optString("amount"));
    amount.setInputType(8194);
    EditText destination =
        field(
            l,
            t(
                "ปลายทาง • ชื่อร้านหรือผู้รับ (จำในเครื่องเท่านั้น)",
                "Destination • Merchant or recipient (device only)"),
            r.optString("destination", p.getString("dest:" + r.optString("id"), "")));
    List<String> choices = categories();
    choices.add(0, "");
    String current = r.optString("category");
    if (!choices.contains(current)) choices.add(current);
    Spinner cat = select(l, t("หมวด", "Category"), choices.toArray(new String[0]), current);
    TextView hint = line(l, "", 12);
    Runnable suggest =
        () -> {
          String key = destinationKey(str(destination));
          String saved = key.isEmpty() ? "" : p.getString("defaultCat:" + key, "");
          int match = choices.indexOf(saved);
          cat.setSelection(Math.max(0, match));
          hint.setText(
              match > 0
                  ? t(
                      "ใช้หมวดล่าสุดของปลายทางนี้ • เปลี่ยนได้",
                      "Using last category for this destination • Editable")
                  : t(
                      "เลือกหมวดเพื่อจำไว้สำหรับปลายทางนี้",
                      "Select a category to remember for this destination"));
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
    EditText date =
        field(
            l,
            t("วันที่ ค.ศ. YYYY-MM-DD", "Date (YYYY-MM-DD)"),
            r.optString("date", LocalDate.now().toString()));
    button(l, t("เลือกวันที่จากปฏิทิน", "Pick date from calendar"), () -> chooseDate(date));
    String[] typeOptions = {
      t("ค่าใช้จ่าย", "Expense"),
      t("คืนเงิน", "Settlement"),
      t("Transfer • โอนให้ตัวเอง", "Transfer • Own accounts")
    };
    Spinner type =
        select(
            l,
            t("ประเภท", "Type"),
            typeOptions,
            r.optString("type").equals("transfer")
                ? typeOptions[2]
                : r.optString("type").equals("settlement") ? typeOptions[1] : typeOptions[0]);
    List<String> ids = new ArrayList<>(), labels = new ArrayList<>();
    String[] roster = names();
    String previous = r.optString("paid_by", member());
    boolean wasRepay = r.optString("type").equals("settlement");
    List<String> participants = Arrays.asList(r.optString("split").split(","));
    String target = wasRepay ? r.optString("split") : "";
    ids.addAll(Arrays.asList(roster));
    labels.addAll(ids);
    String[] options = labels.toArray(new String[0]);
    Spinner payer = select(l, t("ผู้จ่าย", "Paid by"), options, previous);
    LinearLayout shares = col(), receivers = col();
    l.addView(shares);
    l.addView(receivers);
    line(shares, t("เลือกคนรับผิดชอบ • หารเท่ากัน", "Split equally among"), 15);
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
            t("ผู้รับเงินคืน", "Paid to"),
            options,
            target.isEmpty()
                ? options[options.length > 1 && previous.equals(options[0]) ? 1 : 0]
                : target);
    LinearLayout self = col();
    l.addView(self);
    TextView selfName = line(self, "", 16);
    line(
        self,
        t(
            "ย้ายเงินระหว่างบัญชีตัวเอง ไม่รวมในรายจ่ายและยอดค้าง",
            "Move money between your own accounts. Excluded from expenses and balances."),
        14);
    Runnable updateReceiver =
        () -> selfName.setText(t("ผู้รับ • ", "Recipient • ") + payer.getSelectedItem().toString());
    updateReceiver.run();
    payer.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(AdapterView<?> parent) {}

          public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
            updateReceiver.run();
          }
        });
    Spinner method =
        select(
            l,
            t("วิธีจ่าย", "Payment method"),
            methods,
            methodLabels(methods),
            r.optString("payment_method", slip ? "โอนเงิน" : ""));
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
            if (pos == 2 && str(title).isEmpty())
              title.setHint(t("โอนระหว่างบัญชี", "Own-account transfer"));
            else title.setHint("");
            shares.setVisibility(pos == 0 ? View.VISIBLE : View.GONE);
            receivers.setVisibility(pos == 1 ? View.VISIBLE : View.GONE);
          }
        });

    Spinner bank =
        select(
            l,
            slip
                ? t("ธนาคารต้นทาง • ตรวจคำแนะนำจากสลิป", "Source bank • Verify slip suggestion")
                : t("ธนาคารต้นทาง", "Source bank"),
            banks,
            bankLabels(banks),
            r.optString("bank"));
    method.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(AdapterView<?> v) {}

          public void onItemSelected(AdapterView<?> v, View child, int pos, long id) {
            bank.setEnabled(pos != 1);
            if (pos == 1) bank.setSelection(0);
          }
        });
    EditText note = field(l, t("หมายเหตุ", "Note"), r.optString("note"));
    CheckBox cancel = new CheckBox(this);
    cancel.setText(t("ยกเลิกรายการ", "Void entry"));
    cancel.setChecked(r.optString("status").equals("void"));
    if (existing) l.addView(cancel);
    AlertDialog dlg =
        new AlertDialog.Builder(this)
            .setTitle(t("ที่มา • ", "Source • ") + origin)
            .setView(sv)
            .setPositiveButton(t("ยืนยัน", "Confirm"), null)
            .setNegativeButton(t("กลับ", "Cancel"), null)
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
              hint.setText(
                  t(
                      "อัปเดตหมวดจากกลุ่มแล้ว • ตรวจหมวดก่อนยืนยัน",
                      "Categories updated from group • Review before confirming"));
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
                if (selfTransfer && str(title).isEmpty())
                  title.setText(t("โอนระหว่างบัญชี", "Own-account transfer"));
                if (str(title).isEmpty()
                    || str(title).length() > 200
                    || str(destination).length() > 200
                    || str(note).length() > 2000) throw new Exception();
                String id = r.optString("id", UUID.randomUUID().toString());
                boolean repay = type.getSelectedItemPosition() == 1;
                if (!Arrays.equals(roster, names())) {
                  toast(t("รายชื่อเปลี่ยน กรุณาเปิดรายการใหม่", "Member list changed. Please reopen this entry."));
                  return;
                }
                String paid = ids.get(payer.getSelectedItemPosition()), split = "";
                if (selfTransfer) split = paid;
                else if (repay) {
                  split = ids.get(receiver.getSelectedItemPosition());
                  if (split.equals(paid)) {
                    toast(t("ผู้รับต้องต่างจากผู้จ่าย", "Recipient must differ from payer"));
                    return;
                  }
                } else {
                  for (int i = 0; i < ids.size(); i++)
                    if (checks.get(i).isChecked())
                      split += (split.isEmpty() ? "" : ",") + ids.get(i);
                  if (split.isEmpty()) {
                    toast(t("เลือกคนรับผิดชอบอย่างน้อย 1 คน", "Select at least 1 person to split with"));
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
                  toast(t("สลิปนี้จัดการแล้ว", "This slip was already processed"));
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
                toast(t("บันทึกแล้ว", "Saved"));
              } catch (Exception ex) {
                toast(
                    t(
                        "ตรวจชื่อรายการ ยอดเงินและวันที่ ค.ศ. เช่น 2026-10-06",
                        "Check description, amount, and date (e.g. 2026-10-06)"));
              }
            });
  }
}
