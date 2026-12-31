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
  static Main active;
  static String scanStatus = "", status = "";
  SharedPreferences p, slips;
  LinearLayout body;
  TextView heading, subStatus, memberPill, slipBadge;
  View[] navPills = new View[4];
  ImageView[] navIcons = new ImageView[4];
  TextView[] navLabels = new TextView[4];
  int entryFilter = 0, lastInboxCount = 0, entryLimit = 100;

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
    return names(p);
  }

  String[] names(SharedPreferences prefs) {
    try {
      JSONArray data = new JSONArray(prefs.getString("names", "[\"ฉัน\",\"เพื่อน\"]"));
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
    boolean isHub = false;
    if ("harngun".equals(uri.getScheme())
        && ("join".equals(uri.getHost()) || "hub".equals(uri.getHost()))
        && uri.getPathSegments().size() == 2) {
      isHub = "hub".equals(uri.getHost());
      deployment = uri.getPathSegments().get(0);
      code = uri.getPathSegments().get(1);
    } else if ("https".equals(uri.getScheme())
        && "script.google.com".equals(uri.getHost())
        && uri.getPath().matches("/macros/s/[a-zA-Z0-9_-]+/exec")) {
      deployment = uri.getPathSegments().get(2);
      String hubParam = uri.getQueryParameter("hub");
      if (hubParam != null && !hubParam.isEmpty()) {
        isHub = true;
        code = hubParam;
      } else {
        code = uri.getQueryParameter("join");
      }
    }
    if (!deployment.matches("[a-zA-Z0-9_-]+") || code == null || !code.matches("[a-f0-9-]{72}")) {
      toast(t("ลิงก์ไม่ถูกต้อง", "Invalid link"));
      return;
    }
    String url = "https://script.google.com/macros/s/" + deployment + "/exec", ticket = code;
    boolean hubLink = isHub;
    new AlertDialog.Builder(this)
        .setTitle(
            hubLink
                ? t("เชื่อมต่อ Personal Hub", "Connect Personal Hub")
                : t("เข้ากลุ่มจดกัน", "Join JotGun group"))
        .setMessage(
            hubLink
                ? t(
                    "เชื่อม Personal Hub เพื่อสร้างหลายกลุ่ม เลือกโฟลเดอร์ Google Drive และแยกไฟล์ชีตได้จากในแอป",
                    "Connect Personal Hub to create multiple groups, choose Google Drive folders, and manage separate sheets in-app")
                : t(
                    "ยืนยันคำเชิญจากเจ้าของกลุ่มที่คุณรู้จักเพื่อเชื่อมกับ Google Sheets",
                    "Confirm the invite from a group owner you know to connect to Google Sheets"))
        .setPositiveButton(
            hubLink ? t("เชื่อมต่อ", "Connect") : t("เข้าร่วม", "Join"),
            (d, w) ->
                task(
                    () -> {
                      String result =
                          hubLink
                              ? Sync.joinHub(getApplicationContext(), url, ticket)
                              : Sync.joinGroup(getApplicationContext(), url, ticket);
                      runOnUiThread(
                          () -> {
                            p = Groups.prefs(this, Groups.activeId(this));
                            entryLimit = 100;
                            render();
                          });
                      return result;
                    }))
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void paste() {
    LinearLayout l = col();
    EditText link =
        field(l, t("วางลิงก์เชิญกลุ่ม หรือ ลิงก์ Personal Hub", "Paste group invite or Hub link"), "");
    new AlertDialog.Builder(this)
        .setTitle(t("วางลิงก์เชื่อมต่อ", "Paste link"))
        .setView(l)
        .setPositiveButton(t("เปิดลิงก์", "Open link"), (d, w) -> accept(Uri.parse(str(link))))
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void openGroupSwitcher() {
    LinearLayout l = col();
    String curId = Groups.activeId(this);
    List<Groups.Entry> all = Groups.list(this);
    AlertDialog[] dlgRef = {null};
    for (Groups.Entry g : all) {
      boolean active = g.id.equals(curId);
      LinearLayout item = row();
      item.setPadding(dp(12), dp(11), dp(12), dp(11));
      style(item, active ? 0xffcdeee4 : 0xfff4f8f6, 18, active ? 0xff006b5b : 0xffe3ece8);
      TextView nm = new TextView(this);
      nm.setText((active ? "✓  " : "") + g.name);
      nm.setTextSize(14.5f);
      nm.setTextColor(active ? 0xff005144 : 0xff141d1a);
      nm.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
      item.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
      badge(
          item,
          g.isLocal ? t("ในเครื่อง", "Local") : "Sheets",
          g.isLocal ? 0xffe8f1ed : 0xffe6f4ef,
          g.isLocal ? 0xff46534e : 0xff006b5b);
      item.setOnClickListener(
          v -> {
            if (syncing) {
              toast(t("รอซิงก์เสร็จก่อน", "Please wait for sync to finish"));
              return;
            }
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            Groups.setActive(this, g.id);
            p = Groups.prefs(this, g.id);
            status = "";
            entryLimit = 100;
            render();
            sync();
          });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
      lp.setMargins(0, dp(3), 0, dp(5));
      l.addView(item, lp);
    }
    button(
        l,
        t("＋ สร้างกลุ่มใหม่", "＋ Create new group"),
        () -> {
          if (dlgRef[0] != null) dlgRef[0].dismiss();
          if (Groups.hasHub(this)) createGroupDialog();
          else setupHubWizard();
        });
    tonalButton(
        l,
        t("วางลิงก์เชิญ / ลิงก์ Hub", "Paste invite / Hub link"),
        () -> {
          if (dlgRef[0] != null) dlgRef[0].dismiss();
          paste();
        });
    ScrollView sv = new ScrollView(this);
    sv.addView(l);
    dlgRef[0] =
        new AlertDialog.Builder(this)
            .setTitle(t("สลับกลุ่ม / โหมดใช้งาน", "Switch group"))
            .setView(sv)
            .setNegativeButton(t("ปิด", "Close"), null)
            .show();
  }

  void setupHubWizard() {
    LinearLayout l = col();
    muted(
        l,
        t(
            "ตั้งค่า Personal Hub แค่ครั้งเดียว หลังจากนั้นสร้างได้หลายกลุ่ม เลือกโฟลเดอร์ Google Drive เก็บชีตแยกไฟล์ และปิดรอบขึ้นชีตใหม่ได้จากในแอปเลย:\n\n"
                + "1. เปิด script.google.com วาง backend/Code.gs รุ่นล่าสุดแล้วบันทึก\n"
                + "2. กด Deploy → New deployment → Web app (Execute as Me / Anyone)\n"
                + "3. เลือกฟังก์ชัน setupHub แล้วกด Run (ระบบจะส่งลิงก์เข้า Gmail ของคุณ)\n"
                + "4. แตะลิงก์ในอีเมล หรือคัดลอกมาวางด้านล่าง",
            "Set up Personal Hub once to create unlimited groups, choose Google Drive folders, and roll over sheets from the app:\n\n"
                + "1. Open script.google.com, paste the latest backend/Code.gs and Save\n"
                + "2. Deploy → New deployment → Web app (Execute as Me / Anyone)\n"
                + "3. Run function setupHub (sends a one-time link to your Gmail)\n"
                + "4. Tap the email link or paste it below"),
        13);
    button(
        l,
        t("เปิด Apps Script", "Open Apps Script"),
        () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://script.google.com/"))));
    tonalButton(l, t("วางลิงก์ Personal Hub", "Paste Hub link"), this::paste);
    if (Groups.hasHub(this))
      subtleButton(
          l,
          t("ยกเลิกการเชื่อม Hub", "Disconnect Hub"),
          () -> {
            Groups.clearHub(this);
            render();
            toast(t("ยกเลิกการเชื่อม Hub แล้ว", "Hub disconnected"));
          });
    ScrollView sv = new ScrollView(this);
    sv.addView(l);
    new AlertDialog.Builder(this)
        .setTitle(t("ตั้งค่า Personal Hub", "Personal Hub setup"))
        .setView(sv)
        .setNegativeButton(t("ปิด", "Close"), null)
        .show();
  }

  void createGroupDialog() {
    toast(t("กำลังโหลดโฟลเดอร์ Google Drive…", "Loading Google Drive folders…"));
    network.execute(
        () -> {
          List<String[]> folders;
          try {
            folders = Sync.listFolders(getApplicationContext());
          } catch (Exception e) {
            folders = Collections.singletonList(new String[] {"root", "My Drive"});
          }
          List<String[]> finalFolders = folders;
          runOnUiThread(
              () -> {
                if (isDestroyed() || isFinishing()) return;
                LinearLayout l = col();
                EditText gName =
                    field(l, t("ชื่อกลุ่ม (จะเป็นชื่อไฟล์ Google Sheets)", "Group name (Sheet title)"), "");
                gName.setHint(t("เช่น ค่าบ้าน, ทริปญี่ปุ่น", "e.g. Home, Japan Trip"));
                EditText ownerName = field(l, t("ชื่อของคุณในกลุ่มนี้", "Your name in this group"), member());
                String[] fIds = new String[finalFolders.size()];
                String[] fNames = new String[finalFolders.size()];
                for (int i = 0; i < finalFolders.size(); i++) {
                  fIds[i] = finalFolders.get(i)[0];
                  fNames[i] = finalFolders.get(i)[1];
                }
                Spinner folderSpin =
                    select(
                        l,
                        t("โฟลเดอร์ Google Drive ที่เก็บชีต", "Google Drive folder"),
                        fIds,
                        fNames,
                        fIds[0]);
                AlertDialog dlg =
                    new AlertDialog.Builder(this)
                        .setTitle(t("สร้างกลุ่มใหม่", "Create new group"))
                        .setView(l)
                        .setPositiveButton(t("สร้างกลุ่ม", "Create"), null)
                        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
                        .show();
                dlg.getButton(-1)
                    .setOnClickListener(
                        v -> {
                          String gn = str(gName), on = str(ownerName);
                          if (gn.isEmpty() || gn.length() > 60) {
                            gName.setError(t("กรอกชื่อกลุ่มไม่เกิน 60 ตัว", "Enter group name (max 60 chars)"));
                            return;
                          }
                          if (!on.matches("[\\p{L}\\p{M}][\\p{L}\\p{M}\\p{N} ._-]{0,29}")) {
                            ownerName.setError(
                                t("ขึ้นต้นด้วยตัวอักษร ไม่เกิน 30 ตัว", "Start with a letter, up to 30 chars"));
                            return;
                          }
                          String fId = fIds[folderSpin.getSelectedItemPosition()];
                          dlg.dismiss();
                          task(
                              () -> {
                                String res = Sync.createGroup(getApplicationContext(), gn, on, fId);
                                runOnUiThread(
                                    () -> {
                                      p = Groups.prefs(this, Groups.activeId(this));
                                      entryLimit = 100;
                                      render();
                                    });
                                return res;
                              });
                        });
              });
        });
  }

  void rolloverDialog() {
    LinearLayout l = col();
    muted(
        l,
        t(
            "ระบบจะเก็บชีตเดิมเป็น Archive ในโฟลเดอร์เดิม สร้างไฟล์ Google Sheets ใหม่ (รองรับ 5,000 รายการ) แชร์ให้สมาชิกเดิมครบทุกคน และสลับชีตให้แอปของทุกคนอัตโนมัติ",
            "Archives the current sheet in the same folder, creates a fresh 5,000-row sheet shared with all members, and auto-switches everyone's app."),
        13);
    String curName = Groups.active(this).name;
    EditText nextName = field(l, t("ชื่อชีตใหม่", "New sheet name"), curName);
    CheckBox carry = new CheckBox(this);
    carry.setText(t("ยกยอดค้างที่ยังไม่เคลียร์ไปชีตใหม่ด้วย", "Carry forward unsettled balances"));
    carry.setChecked(true);
    l.addView(carry);
    new AlertDialog.Builder(this)
        .setTitle(t("ปิดรอบ / ขึ้นชีตใหม่", "Close period & new sheet"))
        .setView(l)
        .setPositiveButton(
            t("ขึ้นชีตใหม่เลย", "Roll over now"),
            (d, w) -> {
              String nn = str(nextName).isEmpty() ? curName : str(nextName);
              boolean cf = carry.isChecked();
              task(() -> Sync.rollover(p, nn, cf));
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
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

  TextView badge(ViewGroup l, String text, int bg, int fg) {
    TextView tv = new TextView(this);
    tv.setText(text);
    tv.setTextSize(12);
    tv.setTextColor(fg);
    tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tv.setPadding(dp(10), dp(4), dp(10), dp(4));
    style(tv, bg, 16, 0);
    if (l instanceof LinearLayout) {
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
      lp.setMargins(0, 0, dp(6), 0);
      l.addView(tv, lp);
    } else {
      l.addView(tv, new ViewGroup.LayoutParams(-2, -2));
    }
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
    return member(p);
  }

  String member(SharedPreferences prefs) {
    return prefs.getString("member", names(prefs)[0]);
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  public void onCreate(Bundle b) {
    super.onCreate(b);
    SharedPreferences mode = getSharedPreferences("mode", 0);
    I18n.en = "en".equals(mode.getString("lang", "th"));
    Groups.migrate(this);
    slips = Groups.slips(this);
    p = Groups.prefs(this, Groups.activeId(this));
    if (Groups.LOCAL_ID.equals(Groups.activeId(this)) && !p.getBoolean("namedV4", false)) {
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
    memberPill.setOnClickListener(v -> openGroupSwitcher());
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
      String mime = getIntent().getType();
      getIntent().setData(null);
      if (uri != null && "content".equals(uri.getScheme()) && isPdfUri(uri, mime)) {
        tab = 1;
        importPdf(uri);
      } else {
        accept(uri);
      }
    }
    if (Intent.ACTION_SEND.equals(getIntent().getAction())) {
      Uri u = getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
      String mime = getIntent().getType();
      if (u != null && "content".equals(u.getScheme())) {
        tab = 1;
        if (isPdfUri(u, mime)) importPdf(u);
        else scan(u);
      }
    }
  }

  boolean isPdfUri(Uri u, String explicitMime) {
    if (u == null) return false;
    if ("application/pdf".equalsIgnoreCase(explicitMime)) return true;
    try {
      String resolved = getContentResolver().getType(u);
      if ("application/pdf".equalsIgnoreCase(resolved)) return true;
    } catch (Exception ignored) {
    }
    return PdfVault.fileName(this, u).toLowerCase(Locale.ROOT).endsWith(".pdf");
  }

  public void onResume() {
    super.onResume();
    active = this;
    render();
    sync();
    scan(null);
    timer.postDelayed(poll, 30000);
  }

  public void onPause() {
    if (active == this) active = null;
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
      if (scanning || !slips.contains("since")) return;
      if (!canReadGallery(this)) {
        scanStatus = t("ต้องอนุญาตอ่านรูปก่อน", "Allow photo access first");
        render();
        return;
      }
    }
    SharedPreferences slipPrefs = slips;
    scanning = true;
    scanStatus = t("กำลังอ่านรูป…", "Scanning images…");
    render();
    photos.execute(
        () -> {
          try {
            scanStatus = Photos.scan(getApplicationContext(), slipPrefs, u);
          } catch (Throwable e) {
            scanStatus =
                t(
                    "อ่านรูปบางรายการไม่ได้ ลองเลือกรูปเอง",
                    "Could not read some images. Try picking an image manually.");
          } finally {
            timer.post(
                () -> {
                  scanning = false;
                  Main cur = active;
                  if (cur != null) cur.render();
                  else render();
                });
          }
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
    if (r == 1) scan(i.getData());
    else if (r == 3) importPdf(i.getData());
  }

  String baht(long n) {
    return String.format(Locale.US, "฿%,.2f", java.math.BigDecimal.valueOf(n, 2));
  }

  void render() {
    if (isDestroyed() || isFinishing()) return;
    boolean groupMode = p.contains("sheet");
    if (groupMode && !p.getString("groupName", "").isEmpty())
      Groups.updateName(this, Groups.activeId(this), p.getString("groupName", ""));
    Groups.Entry activeGroup = Groups.active(this);
    heading.setText(t("จดกัน", "JotGun"));
    String currentStatus = status.isEmpty() ? t("ข้อมูลในเครื่อง", "Local data") : status;
    subStatus.setText("● " + currentStatus + (syncing ? t(" • กำลังซิงก์", " • Syncing") : ""));
    memberPill.setText(member() + " • " + activeGroup.name + " ▾");
    body.removeAllViews();
    try {
      Map<String, JSONObject> all = new LinkedHashMap<>();
      JSONArray cache = new JSONArray(p.getString("cache", "[]"));
      for (int i = 0; i < cache.length(); i++) {
        JSONObject r = cache.getJSONObject(i);
        all.put(r.getString("id"), r);
      }
      List<JSONObject> inbox = new ArrayList<>();
      for (String k : slips.getAll().keySet()) {
        if (k.startsWith("photo-") && !slips.getString(k, "").isEmpty())
          inbox.add(new JSONObject(slips.getString(k, "")));
      }
      int pending = 0;
      for (String k : p.getAll().keySet()) {
        if (k.startsWith("out-")) {
          all.put(k.substring(4), new JSONObject(p.getString(k, "")));
          pending++;
        }
      }
      inbox.sort(
          (a, b) -> {
            int cmp = b.optString("date").compareTo(a.optString("date"));
            if (cmp != 0) return cmp;
            long ta =
                a.optLong(
                    "ts",
                    new File(getFilesDir(), a.optString("photo") + ".jpg").lastModified() / 1000);
            long tb =
                b.optLong(
                    "ts",
                    new File(getFilesDir(), b.optString("photo") + ".jpg").lastModified() / 1000);
            return Long.compare(tb, ta);
          });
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
        badge(settleTile, t("เคลียร์ยอด", "Settle up"), 0xfffef1df, 0xffb25e09);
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
                    ? t("เคลียร์ครบแล้ว", "All settled")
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
                      : t("โอนคืนตามนี้", "Suggested transfers"),
                  15);
          st.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          for (long[] tr : transfers) {
            String fromWho = roster[(int) tr[0]], toWho = roster[(int) tr[1]];
            String trAmt = java.math.BigDecimal.valueOf(tr[2], 2).toPlainString();
            LinearLayout item = row();
            item.setPadding(dp(12), dp(10), dp(10), dp(10));
            style(item, 0xfff4f8f6, 18, 0);
            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            TextView who = new TextView(this);
            who.setText(fromWho + " → " + toWho);
            who.setTextSize(14);
            who.setTextColor(0xff141d1a);
            who.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            infoCol.addView(who, -2, -2);
            TextView amt = new TextView(this);
            amt.setText(baht(tr[2]));
            amt.setTextSize(13);
            amt.setTextColor(0xff006b5b);
            amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            infoCol.addView(amt, -2, -2);
            item.addView(infoCol, new LinearLayout.LayoutParams(0, -2, 1));
            chipButton(
                item,
                t("โอนคืนแล้ว", "Settle"),
                0xffcdeee4,
                0xff005144,
                () -> {
                  try {
                    edit(
                        new JSONObject()
                            .put("type", "settlement")
                            .put("paid_by", fromWho)
                            .put("split", toWho)
                            .put("amount", trAmt)
                            .put("description", t("คืนเงิน " + toWho, "Settle with " + toWho))
                            .put("payment_method", "โอนเงิน"));
                  } catch (Exception ignored) {
                  }
                });
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(-1, -2);
            iLp.setMargins(0, dp(4), 0, dp(4));
            d.addView(item, iLp);
          }
          if (pending > 0)
            muted(
                d,
                t("รอส่งขึ้นชีต " + pending + " รายการ", pending + " pending upload"),
                12);
        }
        int maxRows = p.getInt("maxRows", 500);
        if (groupMode
            && p.getBoolean("owner", false)
            && !p.getString("hubGroup", "").isEmpty()
            && rows.size() >= (int) (maxRows * 0.85)) {
          LinearLayout warn = card();
          badge(warn, t("ชีตใกล้เต็ม", "Sheet nearly full"), 0xfffef1df, 0xffb25e09);
          muted(
              warn,
              t(
                  "ใช้งานไปแล้ว " + rows.size() + " / " + maxRows + " รายการ แนะนำปิดรอบและขึ้นชีตใหม่",
                  "Used " + rows.size() + " / " + maxRows + " entries. Consider rolling over to a new sheet."),
              13);
          tonalButton(warn, t("ปิดรอบ / ขึ้นชีตใหม่", "Close period & new sheet"), this::rolloverDialog);
        }
        button(body, t("＋ เพิ่มรายการใหม่", "＋ Add new entry"), () -> edit(new JSONObject()));
      } else if (tab == 1) {
        LinearLayout ctrl = card();
        LinearLayout top = row();
        TextView title = new TextView(this);
        title.setText(t("รอยืนยัน " + inbox.size() + " รูป", "Pending review (" + inbox.size() + ")"));
        title.setTextSize(17);
        title.setTextColor(0xff141d1a);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (slips.contains("since")) badge(top, t("อัตโนมัติ: เปิด", "Auto: On"), 0xffe6f4ef, 0xff006b5b);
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
            t("📄 นำเข้า PDF บัตร", "📄 Import Card PDF"),
            0xffefe8fb,
            0xff6246b0,
            () ->
                startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("application/pdf")
                        .addCategory(Intent.CATEGORY_OPENABLE),
                    3));
        chipButton(
            actions,
            t("ตรวจอัตโนมัติ / สิทธิ์", "Auto-scan / Access"),
            0xffe8f1ed,
            0xff1f332d,
            () ->
                new AlertDialog.Builder(this)
                    .setTitle(t("อ่านรูปในเครื่องตั้งแต่เมื่อไร", "Scan device photos since"))
                    .setItems(
                        new String[] {t("วันนี้", "Today"), t("ย้อนหลัง 7 วัน", "Last 7 days")},
                        (d, i) -> {
                          slips
                              .edit()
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
                "อ่านอัลบั้มสลิปธนาคารไทยอัตโนมัติ (K PLUS, SCB, ttb, MAKE, BBL, KMA, Krungthai, MyMo, TrueMoney ฯลฯ)",
                "Auto-scans Thai bank slip albums (K PLUS, SCB, ttb, MAKE, BBL, KMA, Krungthai, MyMo, TrueMoney, etc.)"),
            12);
        if (slips.contains("since")) {
          muted(
              ctrl,
              t("เริ่มตรวจ ", "Scanning since ")
                  + Instant.ofEpochSecond(slips.getLong("since", 0))
                      .atZone(ZoneId.systemDefault())
                      .toLocalDate(),
              12);
          if (checkSelfPermission(permission())
              != android.content.pm.PackageManager.PERMISSION_GRANTED)
            muted(
                ctrl,
                canReadGallery(this)
                    ? t(
                        "Android ให้ดูเฉพาะรูปที่เลือก • กดเพิ่มสิทธิ์แล้วเลือก \"อนุญาตทั้งหมด\" เพื่ออ่านสลิปใหม่อัตโนมัติ",
                        "Android only allows selected photos • Tap Auto-scan / Access and choose \"Allow all\" to scan new slips automatically")
                    : t(
                        "ยังไม่มีสิทธิ์อ่านคลังรูป • กดตรวจอัตโนมัติ / สิทธิ์",
                        "No gallery permission • Tap Auto-scan / Access"),
                12);
          LinearLayout scanBtns = row();
          tonalButton(scanBtns, t("ตรวจเพิ่ม", "Scan now"), () -> scan(null));
          subtleButton(
              scanBtns,
              t("หยุดอัตโนมัติ", "Stop auto"),
              () -> {
                slips.edit().remove("since").apply();
                render();
              });
          ctrl.addView(scanBtns, -1, -2);
        }
        if (inbox.isEmpty()) {
          LinearLayout empty = card();
          TextView emptyTv = muted(empty, t("ไม่มีสลิปรอยืนยันแล้ว", "All slips reviewed"), 13.5f);
          emptyTv.setGravity(Gravity.CENTER);
        }
        for (JSONObject r : inbox) {
          LinearLayout c = card();
          LinearLayout head = row();
          String bName = bankLabel(r.optString("bank"));
          badge(head, bName.isEmpty() ? "SLIP" : bName, 0xffefe8fb, 0xff6246b0);
          if (r.optBoolean("ai", false))
            badge(head, "AI ✨", 0xffe6f4ef, 0xff006b5b);
          TextView dt = new TextView(this);
          dt.setText(r.optString("date"));
          dt.setTextSize(12);
          dt.setTextColor(0xff55635d);
          dt.setGravity(Gravity.END);
          head.addView(dt, new LinearLayout.LayoutParams(0, -2, 1));
          c.addView(head, -1, -2);
          LinearLayout midRow = row();
          midRow.setPadding(0, dp(6), 0, dp(4));
          String dest = r.optString("destination");
          TextView destTv = new TextView(this);
          destTv.setText(
              dest.isEmpty()
                  ? t("รอระบุชื่อร้าน / ปลายทาง", "Tap to add merchant / recipient")
                  : t("จ่ายให้: ", "To: ") + dest);
          destTv.setTextSize(14);
          destTv.setTextColor(dest.isEmpty() ? 0xff55635d : 0xff141d1a);
          destTv.setTypeface(Typeface.DEFAULT, dest.isEmpty() ? Typeface.NORMAL : Typeface.BOLD);
          midRow.addView(destTv, new LinearLayout.LayoutParams(0, -2, 1));
          TextView amt = new TextView(this);
          amt.setText(r.optString("amount").isEmpty() ? "—" : "฿" + r.optString("amount"));
          amt.setTextSize(17);
          amt.setTextColor(0xff141d1a);
          amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          midRow.addView(amt, -2, -2);
          c.addView(midRow, -1, -2);
          LinearLayout btnRow = row();
          tonalButton(btnRow, t("ตรวจและบันทึก", "Review & save"), () -> edit(r));
          subtleButton(
              btnRow,
              t("ข้าม", "Skip"),
              () -> {
                String id = r.optString("photo");
                slips.edit().putString(id, "").apply();
                new File(getFilesDir(), id + ".jpg").delete();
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
          t("คืนเงิน", "Settle"),
          t("โอนเอง", "Transfer")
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
                entryLimit = 100;
                render();
              });
        }
        chipButton(filters, t("รีเฟรช", "Refresh"), 0xffcdeee4, 0xff005144, this::sync);
        filterScroll.addView(filters);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-1, -2);
        fLp.setMargins(0, 0, 0, dp(10));
        body.addView(filterScroll, fLp);
        List<JSONObject> filtered = new ArrayList<>();
        for (JSONObject r : rows) {
          String type = r.optString("type");
          if (entryFilter == 1 && !"expense".equals(type)) continue;
          if (entryFilter == 2 && !"settlement".equals(type)) continue;
          if (entryFilter == 3 && !"transfer".equals(type)) continue;
          filtered.add(r);
        }
        int shown = Math.min(entryLimit, filtered.size());
        for (int idx = 0; idx < shown; idx++) {
          JSONObject r = filtered.get(idx);
          String type = r.optString("type");
          String id = r.getString("id");
          LinearLayout c = card();
          LinearLayout top = row();
          TextView desc = new TextView(this);
          desc.setText(r.optString("description"));
          desc.setTextSize(15.5f);
          desc.setTextColor(0xff141d1a);
          desc.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          top.addView(desc, new LinearLayout.LayoutParams(0, -2, 1));
          TextView amt = new TextView(this);
          amt.setText(baht(cents(r.getString("amount"))));
          amt.setTextSize(15.5f);
          amt.setTextColor("settlement".equals(type) ? 0xff006b5b : 0xff141d1a);
          amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          top.addView(amt, -2, -2);
          c.addView(top, -1, -2);
          LinearLayout metaRow = row();
          metaRow.setPadding(0, dp(5), 0, dp(2));
          String catName = r.optString("category");
          if ("settlement".equals(type))
            badge(metaRow, t("คืนเงิน", "Settle"), 0xfffef1df, 0xffb25e09);
          else if ("transfer".equals(type))
            badge(metaRow, t("โอนเอง", "Transfer"), 0xffe8f1ed, 0xff46534e);
          else if (!catName.isEmpty())
            badge(metaRow, catName, 0xffe6f4ef, 0xff006b5b);
          TextView subMeta = new TextView(this);
          subMeta.setText(
              r.optString("date")
                  + " • "
                  + r.optString("paid_by")
                  + t(" จ่าย • ", " paid • ")
                  + describe(r));
          subMeta.setTextSize(12.5f);
          subMeta.setTextColor(0xff55635d);
          metaRow.addView(subMeta, new LinearLayout.LayoutParams(0, -2, 1));
          c.addView(metaRow, -1, -2);
          muted(
              c,
              r.optString("source")
                  + (r.optString("payment_method").isEmpty()
                      ? ""
                      : " • " + methodLabel(r.optString("payment_method")))
                  + (r.optString("bank").isEmpty() ? "" : " • " + bankLabel(r.optString("bank")))
                  + (r.optString("status").equals("void") ? t(" • ยกเลิก", " • Void") : ""),
              12);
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
                        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
                        .show());
          else if (p.contains("out-" + id) && p.contains("url"))
            muted(c, t("รอส่งขึ้นชีต", "Pending sync"), 12);
          else c.setOnClickListener(v -> edit(r));
        }
        if (shown < filtered.size()) {
          tonalButton(
              body,
              t(
                  "แสดงเพิ่ม (อีก " + (filtered.size() - shown) + " รายการ)",
                  "Load more (" + (filtered.size() - shown) + " remaining)"),
              () -> {
                entryLimit += 100;
                render();
              });
        }
      } else {
        LinearLayout gen = card();
        TextView genTitle = line(gen, t("ทั่วไป", "General"), 15);
        genTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tonalButton(gen, t("ภาษา • ไทย", "Language • English"), this::chooseLanguage);
        muted(
            gen,
            groupMode
                ? t("กลุ่มปัจจุบัน: ", "Current group: ") + activeGroup.name
                : t(
                    "โหมดส่วนตัว • รายการจะเก็บในเครื่องนี้เท่านั้น",
                    "Local mode • Private entries stay on this device"),
            13);
        LinearLayout modeRow = row();
        subtleButton(modeRow, t("สลับกลุ่ม", "Switch group"), this::openGroupSwitcher);
        if (p.contains("sheet"))
          subtleButton(
              modeRow,
              t("เปิด Google Sheets", "Open Sheets"),
              () ->
                  startActivity(
                      new Intent(
                          Intent.ACTION_VIEW,
                          Uri.parse(
                              "https://docs.google.com/spreadsheets/d/"
                                  + p.getString("sheet", "")
                                  + "/edit"))));
        gen.addView(modeRow, -1, -2);

        // Personal Hub Multi-Group & Rollover Card
        LinearLayout hubCard = card();
        LinearLayout hubHead = row();
        TextView hubTitle = new TextView(this);
        hubTitle.setText(t("Personal Hub (หลายกลุ่ม)", "Personal Hub (Multi-group)"));
        hubTitle.setTextSize(15);
        hubTitle.setTextColor(0xff141d1a);
        hubTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        hubHead.addView(hubTitle, new LinearLayout.LayoutParams(0, -2, 1));
        boolean hubOn = Groups.hasHub(this);
        badge(
            hubHead,
            hubOn ? t("เชื่อมต่อแล้ว ✨", "Connected ✨") : t("ยังไม่ตั้งค่า", "Not set up"),
            hubOn ? 0xffe6f4ef : 0xffe8f1ed,
            hubOn ? 0xff006b5b : 0xff55635d);
        hubCard.addView(hubHead, -1, -2);
        muted(
            hubCard,
            t(
                "สร้างหลายกลุ่ม แยกไฟล์ Google Sheets เลือกโฟลเดอร์ Google Drive เอง และปิดรอบขึ้นชีตใหม่ได้จากในแอป",
                "Create multiple groups with separate Google Sheets in your chosen Drive folder, and roll over sheets in-app."),
            12.5f);
        LinearLayout hubBtns = row();
        if (hubOn)
          button(hubBtns, t("＋ สร้างกลุ่มใหม่", "＋ New group"), this::createGroupDialog);
        tonalButton(
            hubBtns,
            hubOn ? t("จัดการ Hub", "Manage Hub") : t("ตั้งค่า Personal Hub", "Set up Personal Hub"),
            this::setupHubWizard);
        hubCard.addView(hubBtns, -1, -2);
        if (groupMode) {
          int maxR = p.getInt("maxRows", 500);
          muted(
              hubCard,
              t(
                  "ขนาดชีตปัจจุบัน: " + rows.size() + " / " + maxR + " รายการ",
                  "Current sheet capacity: " + rows.size() + " / " + maxR + " entries"),
              12.5f);
          if (p.getBoolean("owner", false) && !p.getString("hubGroup", "").isEmpty())
            subtleButton(
                hubCard, t("ปิดรอบ / ขึ้นชีตใหม่", "Close period & new sheet"), this::rolloverDialog);
          try {
            JSONArray arch = new JSONArray(p.getString("archives", "[]"));
            if (arch.length() > 0) {
              muted(hubCard, t("ชีตเก่าย้อนหลัง (Archive):", "Archived sheets:"), 12);
              for (int i = 0; i < arch.length(); i++) {
                JSONObject a = arch.getJSONObject(i);
                String aId = a.optString("sheetId"), aName = a.optString("name");
                if (aId.isEmpty()) continue;
                subtleButton(
                    hubCard,
                    "📄 " + aName,
                    () ->
                        startActivity(
                            new Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://docs.google.com/spreadsheets/d/" + aId + "/edit"))));
              }
            }
          } catch (Exception ignored) {
          }
        }

        // Hybrid Smart Slip OCR (Offline + Optional Gemini Vision API)
        LinearLayout aiCard = card();
        LinearLayout aiHead = row();
        TextView aiTitle = new TextView(this);
        aiTitle.setText(t("อ่านสลิปอัจฉริยะ (Hybrid)", "Smart Slip OCR (Hybrid)"));
        aiTitle.setTextSize(15);
        aiTitle.setTextColor(0xff141d1a);
        aiTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        aiHead.addView(aiTitle, new LinearLayout.LayoutParams(0, -2, 1));
        boolean aiOn = Gemini.isEnabled(this);
        badge(
            aiHead,
            aiOn ? t("เปิด AI ✨", "AI On ✨") : t("ออฟไลน์เท่านั้น", "Offline only"),
            aiOn ? 0xffefe8fb : 0xffe8f1ed,
            aiOn ? 0xff6246b0 : 0xff55635d);
        aiCard.addView(aiHead, -1, -2);
        muted(
            aiCard,
            t(
                "โหมดพื้นฐานอ่านแบบออฟไลน์ (Bounding Box + ปรับภาพ) หากใส่ Gemini API Key แอปจะช่วยอ่านชื่อร้าน/ปลายทางและเดาหมวดได้แม่นขึ้นมาก (เข้ารหัสเก็บในเครื่อง)",
                "Offline OCR (Bounding Box + contrast) is always active. Add an optional Gemini API Key for high-accuracy merchant & category detection (encrypted on device)."),
            12.5f);
        LinearLayout aiBtns = row();
        if (Gemini.hasKey(this))
          tonalButton(
              aiBtns,
              aiOn ? t("ปิด AI ชั่วคราว", "Pause AI") : t("เปิดใช้ AI ✨", "Enable AI ✨"),
              () -> {
                Gemini.setEnabled(this, !aiOn);
                render();
              });
        button(
            aiBtns,
            Gemini.hasKey(this)
                ? t("เปลี่ยน Gemini API Key", "Update API Key")
                : t("ตั้งค่า Gemini API Key", "Set Gemini API Key"),
            this::configureGemini);
        aiCard.addView(aiBtns, -1, -2);

        LinearLayout pdfCard = card();
        LinearLayout pdfHead = row();
        TextView pdfTitle = new TextView(this);
        pdfTitle.setText(t("รหัสผ่าน PDF บัตรเครดิต", "Credit card PDF passwords"));
        pdfTitle.setTextSize(15);
        pdfTitle.setTextColor(0xff141d1a);
        pdfTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        pdfHead.addView(pdfTitle, new LinearLayout.LayoutParams(0, -2, 1));
        List<PdfVault.SavedPassword> savedPwds = PdfVault.listPasswords(this);
        badge(
            pdfHead,
            savedPwds.size() + t(" รหัสที่จำไว้", " saved"),
            savedPwds.isEmpty() ? 0xffe8f1ed : 0xffefe8fb,
            savedPwds.isEmpty() ? 0xff46534e : 0xff6246b0);
        pdfCard.addView(pdfHead, -1, -2);
        muted(
            pdfCard,
            t(
                "จำรหัสเปิดใบแจ้งยอด KBank, KTC, ttb, Krungsri แบบเข้ารหัสในเครื่อง (Android KeyStore)",
                "Remembers KBank, KTC, ttb, Krungsri PDF passwords encrypted on-device (Android KeyStore)"),
            12);
        for (PdfVault.SavedPassword sp : savedPwds) {
          LinearLayout pRow = row();
          pRow.setPadding(dp(10), dp(7), dp(10), dp(7));
          style(pRow, 0xfff4f8f6, 14, 0);
          TextView pLbl = new TextView(this);
          pLbl.setText(
              sp.bank
                  + (sp.label.equals(sp.bank) ? "" : " • " + sp.label)
                  + "  ••••••••");
          pLbl.setTextSize(13);
          pLbl.setTextColor(0xff141d1a);
          pRow.addView(pLbl, new LinearLayout.LayoutParams(0, -2, 1));
          TextView del = new TextView(this);
          del.setText(t("ลบ", "Remove"));
          del.setTextSize(12);
          del.setTextColor(0xffba1a1a);
          del.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          del.setOnClickListener(
              v -> {
                PdfVault.deletePassword(this, sp.id);
                render();
              });
          pRow.addView(del, -2, -2);
          LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, -2);
          pLp.setMargins(0, dp(4), 0, dp(2));
          pdfCard.addView(pRow, pLp);
        }
        LinearLayout pdfBtns = row();
        tonalButton(pdfBtns, t("＋ เพิ่มรหัสผ่าน", "＋ Add password"), this::addPdfPasswordDialog);
        Map<String, String> skippedPlans = PdfVault.skippedPlanLabels(this);
        if (!skippedPlans.isEmpty()) {
          subtleButton(
              pdfBtns,
              t("แผนผ่อนที่ข้าม (" + skippedPlans.size() + ")", "Skipped plans (" + skippedPlans.size() + ")"),
              this::manageSkippedPlansDialog);
        }
        pdfCard.addView(pdfBtns, -1, -2);

        LinearLayout catCard = card();
        LinearLayout catHead = row();
        TextView catTitle = new TextView(this);
        catTitle.setText(
            groupMode ? t("หมวดหมู่ของกลุ่ม", "Group categories") : t("หมวดหมู่ส่วนตัว", "Local categories"));
        catTitle.setTextSize(15);
        catTitle.setTextColor(0xff141d1a);
        catTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        catHead.addView(catTitle, new LinearLayout.LayoutParams(0, -2, 1));
        badge(catHead, categories().size() + t(" หมวด", " items"), 0xffe6f4ef, 0xff006b5b);
        catCard.addView(catHead, -1, -2);
        FlowLayout catPreview = new FlowLayout(this);
        catPreview.setPadding(0, dp(6), 0, dp(4));
        for (String cname : categories()) {
          TextView pill = new TextView(this);
          pill.setText(cname);
          pill.setTextSize(12);
          pill.setTextColor(0xff3f4d47);
          pill.setPadding(dp(10), dp(4), dp(10), dp(4));
          style(pill, 0xfff4f8f6, 16, 0xffe3ece8);
          catPreview.addView(pill);
        }
        catCard.addView(catPreview, -1, -2);
        button(catCard, t("จัดการหมวดหมู่", "Manage categories"), this::manageCategories);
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
                at == 0
                    ? t("รอซิงก์หมวดหมู่", "Pending category sync")
                    : t("รับล่าสุด ", "Last synced ")
                        + new java.text.SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)
                            .format(new Date(at));
          }
          muted(catCard, info, 12);
          subtleButton(
              catCard,
              t("ซิงก์อีกครั้ง", "Sync again"),
              () -> {
                sync();
                render();
              });
        }

        LinearLayout memCard = card();
        LinearLayout memHead = row();
        TextView memTitle = new TextView(this);
        memTitle.setText(t("สมาชิก", "Members"));
        memTitle.setTextSize(15);
        memTitle.setTextColor(0xff141d1a);
        memTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        memHead.addView(memTitle, new LinearLayout.LayoutParams(0, -2, 1));
        badge(memHead, names().length + " / 5", 0xffe8f1ed, 0xff46534e);
        memCard.addView(memHead, -1, -2);
        String[] mems = names();
        for (int i = 0; i < mems.length; i++) {
          String name = mems[i];
          LinearLayout mRow = row();
          mRow.setPadding(dp(10), dp(8), dp(10), dp(8));
          style(mRow, 0xfff4f8f6, 16, 0);
          TextView av = new TextView(this);
          av.setText(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT));
          av.setTextSize(13);
          av.setTextColor(0xffffffff);
          av.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          av.setGravity(Gravity.CENTER);
          style(av, RING_COLORS[i % RING_COLORS.length], 16, 0);
          LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(30), dp(30));
          avLp.setMargins(0, 0, dp(10), 0);
          mRow.addView(av, avLp);
          TextView mn = new TextView(this);
          mn.setText(name);
          mn.setTextSize(14);
          mn.setTextColor(0xff141d1a);
          mn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          mRow.addView(mn, new LinearLayout.LayoutParams(0, -2, 1));
          if (p.getBoolean("owner", false)) {
            TextView ren = new TextView(this);
            ren.setText(t("เปลี่ยนชื่อ", "Rename"));
            ren.setTextSize(12);
            ren.setTextColor(0xff006b5b);
            ren.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            mRow.addView(ren, -2, -2);
            mRow.setOnClickListener(v -> invite(name));
          }
          LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(-1, -2);
          mLp.setMargins(0, dp(4), 0, dp(4));
          memCard.addView(mRow, mLp);
        }
        if (!p.contains("sheet"))
          subtleButton(memCard, t("ตั้งชื่อในเครื่อง", "Edit local names"), this::localNames);
        LinearLayout invRow = row();
        if (p.getBoolean("owner", false))
          button(
              invRow,
              names().length == 5
                  ? t("ส่งคำเชิญซ้ำ", "Resend invite")
                  : t("เชิญสมาชิก", "Invite"),
              () -> invite(""));
        tonalButton(invRow, t("วางลิงก์เชิญ", "Paste link"), this::paste);
        memCard.addView(invRow, -1, -2);

        LinearLayout about = card();
        muted(
            about,
            t(
                "รูปอยู่ในเครื่องเท่านั้น (ยกเว้นเมื่อเปิดโหมด AI อ่านสลิป) • แชร์ข้อมูลรายการผ่านชีตเมื่อเชื่อมต่อแล้ว\n"
                    + "Slip = อ่านสลิป  •  App = กรอกเอง  •  Sheet = เพิ่มในชีต",
                "Images stay on device (unless AI slip mode is enabled) • Entries sync via Sheets\n"
                    + "Slip = Scanned  •  App = Manual  •  Sheet = Added in Sheet"),
            12.5f);
      }
    } catch (Exception e) {
      line(body, t("ตรวจข้อมูลรายการในชีต", "Check entry data in Google Sheets"), 15);
    }
  }

  List<String> categories() {
    return categories(p);
  }

  List<String> categories(SharedPreferences prefs) {
    return categories(prefs, prefs.getString("groupCategories", "[]"));
  }

  List<String> categories(String base) {
    return categories(p, base);
  }

  List<String> categories(SharedPreferences prefs, String base) {
    try {
      JSONArray shared = new JSONArray(base);
      List<String> values = new ArrayList<>();
      for (int i = 0; i < shared.length(); i++) values.add(shared.getString(i));
      if (!values.isEmpty()) return values;
    } catch (JSONException ignored) {
    }

    return new ArrayList<>(
        Arrays.asList(
            prefs.getString("categories", "อาหาร\nเดินทาง\nของใช้\nที่พัก\nสุขภาพ\nช้อปปิ้ง\nอื่น ๆ")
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

  final class FlowLayout extends ViewGroup {
    final int hGap = dp(6), vGap = dp(6);

    FlowLayout(Context c) {
      super(c);
    }

    protected void onMeasure(int wSpec, int hSpec) {
      int maxW = MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight();
      int x = 0, y = 0, rowH = 0;
      for (int i = 0; i < getChildCount(); i++) {
        View ch = getChildAt(i);
        if (ch.getVisibility() == GONE) continue;
        measureChild(
            ch,
            MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int cw = ch.getMeasuredWidth(), cH = ch.getMeasuredHeight();
        if (x > 0 && x + cw > maxW) {
          y += rowH + vGap;
          x = 0;
          rowH = 0;
        }
        x += cw + hGap;
        rowH = Math.max(rowH, cH);
      }
      setMeasuredDimension(
          MeasureSpec.getSize(wSpec),
          resolveSize(y + rowH + getPaddingTop() + getPaddingBottom(), hSpec));
    }

    protected void onLayout(boolean changed, int l, int t, int r, int b) {
      int maxW = r - l - getPaddingLeft() - getPaddingRight();
      int x = getPaddingLeft(), y = getPaddingTop(), rowH = 0;
      for (int i = 0; i < getChildCount(); i++) {
        View ch = getChildAt(i);
        if (ch.getVisibility() == GONE) continue;
        int cw = ch.getMeasuredWidth(), cH = ch.getMeasuredHeight();
        if (x > getPaddingLeft() && x + cw > getPaddingLeft() + maxW) {
          y += rowH + vGap;
          x = getPaddingLeft();
          rowH = 0;
        }
        ch.layout(x, y, x + cw, y + cH);
        x += cw + hGap;
        rowH = Math.max(rowH, cH);
      }
    }
  }

  void configureGemini() {
    LinearLayout l = col();
    muted(
        l,
        t(
            "รับ API Key ฟรีได้ที่ aistudio.google.com • คีย์จะถูกเข้ารหัสเก็บในเครื่องนี้เท่านั้น (เว้นว่างแล้วกดบันทึกเพื่อลบคีย์)",
            "Get a free API key at aistudio.google.com • Stored encrypted on this device only (leave blank and save to remove)."),
        12.5f);
    EditText input = field(l, "Gemini API Key", Gemini.loadKey(this));
    input.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    new AlertDialog.Builder(this)
        .setTitle(t("ตั้งค่า Gemini AI อ่านสลิป", "Gemini AI Slip OCR"))
        .setView(l)
        .setPositiveButton(
            t("บันทึก", "Save"),
            (d, w) -> {
              try {
                Gemini.saveKey(this, str(input));
                toast(
                    Gemini.isEnabled(this)
                        ? t("บันทึก Gemini API Key และเปิดโหมด AI แล้ว ✨", "Saved Gemini API Key & enabled AI ✨")
                        : t("ลบ Gemini API Key แล้ว (ใช้ออฟไลน์)", "Removed Gemini API Key (offline mode)"));
                render();
                if (Gemini.isEnabled(this)) scan(null);
              } catch (Exception ex) {
                toast(t("บันทึกคีย์ไม่สำเร็จ", "Failed to save key"));
              }
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  String formatDisplayDate(String iso) {
    try {
      LocalDate d = LocalDate.parse(iso);
      String[] thM = {
        "ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.",
        "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค."
      };
      String[] enM = {
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
      };
      return I18n.en
          ? enM[d.getMonthValue() - 1] + " " + d.getDayOfMonth() + ", " + d.getYear()
          : d.getDayOfMonth() + " " + thM[d.getMonthValue() - 1] + " " + d.getYear();
    } catch (Exception e) {
      return iso;
    }
  }

  TextView m3Chip(FlowLayout parent, String label, boolean active, Runnable onClick) {
    TextView tv = new TextView(this);
    tv.setText((active ? "✓ " : "") + label);
    tv.setTextSize(12.5f);
    tv.setTextColor(active ? 0xff005144 : 0xff3f4d47);
    tv.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
    tv.setPadding(dp(12), dp(7), dp(12), dp(7));
    style(tv, active ? 0xffcdeee4 : 0xfff4f8f6, 18, active ? 0xff006b5b : 0xffdce6e2);
    tv.setOnClickListener(v -> onClick.run());
    parent.addView(tv);
    return tv;
  }

  LinearLayout sheetCard(LinearLayout parent) {
    LinearLayout c = col();
    style(c, 0xffffffff, 24, 0xffe3ece8);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(0, 0, 0, dp(12));
    parent.addView(c, lp);
    return c;
  }

  void edit(JSONObject r) {
    boolean slip = r.has("photo"), existing = r.has("id");
    String origin = source(r.optString("source"), slip);
    Dialog dlg = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
    if (dlg.getWindow() != null)
      dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(0xfff4f8f6);
    root.setOnApplyWindowInsetsListener(
        (view, insets) -> {
          view.setPadding(
              insets.getSystemWindowInsetLeft(),
              insets.getSystemWindowInsetTop(),
              insets.getSystemWindowInsetRight(),
              insets.getSystemWindowInsetBottom());
          return insets.consumeSystemWindowInsets();
        });

    // Top Material 3 App Bar
    LinearLayout topBar = row();
    topBar.setPadding(dp(14), dp(12), dp(14), dp(10));
    TextView backBtn = new TextView(this);
    backBtn.setText("←");
    backBtn.setTextSize(18);
    backBtn.setTextColor(0xff005144);
    backBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    backBtn.setGravity(Gravity.CENTER);
    style(backBtn, 0xffe6f1ec, 18, 0);
    backBtn.setOnClickListener(v -> dlg.dismiss());
    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(38), dp(38));
    bLp.setMargins(0, 0, dp(10), 0);
    topBar.addView(backBtn, bLp);

    LinearLayout tCol = new LinearLayout(this);
    tCol.setOrientation(LinearLayout.VERTICAL);
    TextView hTitle = new TextView(this);
    hTitle.setText(
        slip
            ? t("ตรวจสลิป", "Review slip")
            : existing ? t("แก้ไขรายการ", "Edit entry") : t("เพิ่มรายการใหม่", "Add new entry"));
    hTitle.setTextSize(17.5f);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(this);
    hSub.setText(t("ตรวจยอดและหมวดก่อนบันทึก", "Check amount & category before saving"));
    hSub.setTextSize(11.5f);
    hSub.setTextColor(0xff55635d);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));

    boolean[] aiParsed = {r.optBoolean("ai", false)};
    TextView sourcePill =
        badge(
            topBar,
            slip
                ? (aiParsed[0] ? t("จากสลิป • AI ✨", "Slip • AI ✨") : t("จากสลิป", "From slip"))
                : "Sheet".equals(origin) ? t("จากชีต", "Sheet") : t("กรอกเอง", "Manual"),
            slip ? 0xffefe8fb : 0xffe6f4ef,
            slip ? 0xff6246b0 : 0xff006b5b);
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(this);
    LinearLayout l = col();
    l.setPadding(dp(14), dp(4), dp(14), dp(14));
    sv.addView(l);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    String receipt = slip ? r.optString("photo") : p.getString("receipt-" + r.optString("id"), "");
    TextView[] aiBtnHolder = {null};
    if (!receipt.isEmpty()) {
      FrameLayout previewBox = new FrameLayout(this);
      style(previewBox, 0xffe9f2ee, 24, 0xffdce6e2);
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
      zoomHint.setPadding(dp(10), dp(5), dp(10), dp(5));
      style(zoomHint, 0xb3141d1a, 16, 0);
      FrameLayout.LayoutParams zLp =
          new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
      zLp.setMargins(dp(10), dp(10), dp(10), dp(10));
      previewBox.addView(zoomHint, zLp);
      if (Gemini.isEnabled(this)) {
        TextView aiBtn = new TextView(this);
        aiBtn.setText(t("✨ อ่านซ้ำด้วย AI", "✨ AI re-scan"));
        aiBtn.setTextSize(11.5f);
        aiBtn.setTextColor(0xff005144);
        aiBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        aiBtn.setPadding(dp(12), dp(5), dp(12), dp(5));
        style(aiBtn, 0xf0ffffff, 16, 0xffcdeee4);
        FrameLayout.LayoutParams aLp =
            new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        aLp.setMargins(dp(10), dp(10), dp(10), dp(10));
        previewBox.addView(aiBtn, aLp);
        aiBtnHolder[0] = aiBtn;
      }
      previewBox.setOnClickListener(v -> viewSlip(receipt));
      LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, dp(220));
      pLp.setMargins(0, 0, 0, dp(12));
      l.addView(previewBox, pLp);
    }

    // === Card 1: Core Details (Target Group -> Description -> Amount -> Destination -> Category -> Date) ===
    LinearLayout coreCard = sheetCard(l);
    SharedPreferences[] targetPrefs = {p};
    String[] targetGroupId = {Groups.activeId(this)};
    List<Groups.Entry> allGroups = Groups.list(this);
    FlowLayout targetGroupChips = null;
    if (slip && allGroups.size() > 1) {
      TextView grpLbl = line(coreCard, t("บันทึกลง", "Save to"), 12.5f);
      grpLbl.setTextColor(0xff46534e);
      grpLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      targetGroupChips = new FlowLayout(this);
      targetGroupChips.setPadding(0, dp(2), 0, dp(8));
      coreCard.addView(targetGroupChips, -1, -2);
    }
    FlowLayout targetGroupChipsFinal = targetGroupChips;
    String initialDest =
        r.optString("destination", targetPrefs[0].getString("dest:" + r.optString("id"), ""));
    String defaultDesc =
        r.optString(
            "description",
            !initialDest.isEmpty()
                ? initialDest.split(" • ", 2)[0]
                : (slip ? t("โอนเงิน", "Transfer") : ""));
    EditText title = field(coreCard, t("ชื่อรายการ", "Title"), defaultDesc);
    title.setHint(t("เช่น กาแฟ, ข้าวเที่ยง", "e.g. Coffee, Lunch"));

    TextView amtLbl = line(coreCard, t("ยอดเงิน (บาท)", "Amount (THB)"), 12.5f);
    amtLbl.setTextColor(0xff46534e);
    amtLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    LinearLayout amtWrap = row();
    amtWrap.setPadding(dp(12), dp(4), dp(12), dp(4));
    style(amtWrap, 0xfff7faf8, 16, 0xffd9e5e0);
    TextView bahtPrefix = new TextView(this);
    bahtPrefix.setText("฿");
    bahtPrefix.setTextSize(20);
    bahtPrefix.setTextColor(0xff006b5b);
    bahtPrefix.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    bahtPrefix.setPadding(0, 0, dp(8), 0);
    amtWrap.addView(bahtPrefix, -2, -2);
    EditText amount = new EditText(this);
    amount.setSingleLine();
    amount.setText(r.optString("amount"));
    amount.setHint("0.00");
    amount.setTextSize(22);
    amount.setTextColor(0xff141d1a);
    amount.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    amount.setBackground(null);
    amount.setPadding(0, dp(6), 0, dp(6));
    amount.setInputType(8194);
    amtWrap.addView(amount, new LinearLayout.LayoutParams(0, -2, 1));
    LinearLayout.LayoutParams amtLp = new LinearLayout.LayoutParams(-1, -2);
    amtLp.setMargins(0, 0, 0, dp(8));
    coreCard.addView(amtWrap, amtLp);

    LinearLayout destHdr = row();
    TextView destLbl = new TextView(this);
    destLbl.setText(t("จ่ายให้ / ร้านค้า", "Paid to / Merchant"));
    destLbl.setTextSize(12.5f);
    destLbl.setTextColor(0xff46534e);
    destLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    destHdr.addView(destLbl, new LinearLayout.LayoutParams(0, -2, 1));
    TextView destPriv = new TextView(this);
    destPriv.setText(t("เก็บในเครื่องเท่านั้น", "Device only"));
    destPriv.setTextSize(11);
    destPriv.setTextColor(0xff6b7b75);
    destHdr.addView(destPriv, -2, -2);
    destHdr.setPadding(dp(4), dp(4), dp(4), dp(2));
    coreCard.addView(destHdr, -1, -2);
    EditText destination = new EditText(this);
    destination.setSingleLine();
    destination.setText(initialDest);
    destination.setTextSize(15);
    destination.setTextColor(0xff141d1a);
    destination.setPadding(dp(12), dp(10), dp(12), dp(10));
    style(destination, 0xfff7faf8, 16, 0xffd9e5e0);
    LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
    dLp.setMargins(0, 0, 0, dp(8));
    coreCard.addView(destination, dLp);

    // Category Chips
    List<String> choices = categories(targetPrefs[0]);
    String[] selectedCat = {r.optString("category", "")};
    if (!selectedCat[0].isEmpty() && !choices.contains(selectedCat[0])) choices.add(selectedCat[0]);
    LinearLayout catHdr = row();
    catHdr.setPadding(dp(4), dp(4), dp(4), dp(4));
    TextView catLbl = new TextView(this);
    catLbl.setText(t("หมวดหมู่", "Category"));
    catLbl.setTextSize(12.5f);
    catLbl.setTextColor(0xff46534e);
    catLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    catHdr.addView(catLbl, new LinearLayout.LayoutParams(0, -2, 1));
    TextView catHint = badge(catHdr, "", 0xffe6f4ef, 0xff006b5b);
    catHint.setVisibility(View.GONE);
    coreCard.addView(catHdr, -1, -2);
    FlowLayout catChips = new FlowLayout(this);
    catChips.setPadding(0, dp(2), 0, dp(6));
    coreCard.addView(catChips, -1, -2);

    Runnable[] renderCatChips = {null};
    renderCatChips[0] =
        () -> {
          catChips.removeAllViews();
          for (String cName : choices) {
            boolean act = cName.equals(selectedCat[0]);
            m3Chip(
                catChips,
                cName,
                act,
                () -> {
                  selectedCat[0] = act ? "" : cName;
                  catHint.setVisibility(View.GONE);
                  renderCatChips[0].run();
                });
          }
        };

    Runnable suggest =
        () -> {
          String key = destinationKey(str(destination));
          String saved = key.isEmpty() ? "" : targetPrefs[0].getString("defaultCat:" + key, "");
          if (!saved.isEmpty() && choices.contains(saved)) {
            selectedCat[0] = saved;
            catHint.setText(t("✨ จำจากร้านนี้", "✨ Auto-matched"));
            catHint.setVisibility(View.VISIBLE);
          } else if (selectedCat[0].isEmpty()) {
            catHint.setVisibility(View.GONE);
          }
          renderCatChips[0].run();
        };
    if (!existing) suggest.run();
    else renderCatChips[0].run();
    destination.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable value) {
            suggest.run();
          }
        });

    // Compact Tappable Date Row
    String[] dateIso = {
      r.optString("date").isEmpty() ? LocalDate.now().toString() : r.optString("date")
    };
    TextView dateLbl = line(coreCard, t("วันที่ทำรายการ", "Date"), 12.5f);
    dateLbl.setTextColor(0xff46534e);
    dateLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    LinearLayout dateRow = row();
    dateRow.setPadding(dp(14), dp(10), dp(10), dp(10));
    style(dateRow, 0xfff7faf8, 16, 0xffd9e5e0);
    TextView dateDisplay = new TextView(this);
    dateDisplay.setText(formatDisplayDate(dateIso[0]));
    dateDisplay.setTextSize(15);
    dateDisplay.setTextColor(0xff141d1a);
    dateDisplay.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    dateRow.addView(dateDisplay, new LinearLayout.LayoutParams(0, -2, 1));
    badge(dateRow, t("เปลี่ยนวันที่", "Change"), 0xffe6f4ef, 0xff006b5b);
    dateRow.setOnClickListener(
        v -> {
          LocalDate day;
          try {
            day = LocalDate.parse(dateIso[0]);
          } catch (Exception ex) {
            day = LocalDate.now();
          }
          new DatePickerDialog(
                  this,
                  (view, y, m, d) -> {
                    dateIso[0] = LocalDate.of(y, m + 1, d).toString();
                    dateDisplay.setText(formatDisplayDate(dateIso[0]));
                  },
                  day.getYear(),
                  day.getMonthValue() - 1,
                  day.getDayOfMonth())
              .show();
        });
    coreCard.addView(dateRow, -1, -2);

    // === Card 2: Type (Segmented Pill), Payer (Chips), Split / Receiver (Chips + live math) ===
    LinearLayout splitCard = sheetCard(l);
    TextView typeLbl = line(splitCard, t("ประเภท", "Type"), 12.5f);
    typeLbl.setTextColor(0xff46534e);
    typeLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);

    boolean billPayHint =
        slip
            && !existing
            && r.optString("type").isEmpty()
            && Rules.isCreditCardBillPayment(initialDest, defaultDesc);
    int[] typeIdx = {
      (r.optString("type").equals("transfer") || billPayHint)
          ? 2
          : r.optString("type").equals("settlement") ? 1 : 0
    };
    LinearLayout segWrap = row();
    segWrap.setPadding(dp(4), dp(4), dp(4), dp(4));
    style(segWrap, 0xffeaf2ee, 22, 0);
    String[] segLabels = {t("ค่าใช้จ่าย", "Expense"), t("คืนเงิน", "Settle"), t("โอนเอง", "Transfer")};
    TextView[] segBtns = new TextView[3];
    for (int i = 0; i < 3; i++) {
      TextView sb = new TextView(this);
      sb.setText(segLabels[i]);
      sb.setTextSize(13);
      sb.setGravity(Gravity.CENTER);
      sb.setPadding(dp(6), dp(9), dp(6), dp(9));
      segBtns[i] = sb;
      segWrap.addView(sb, new LinearLayout.LayoutParams(0, -2, 1));
    }
    LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(-1, -2);
    segLp.setMargins(0, 0, 0, dp(10));
    splitCard.addView(segWrap, segLp);

    String[][] rosterRef = {names(targetPrefs[0])};
    List<String> ids = new ArrayList<>(Arrays.asList(rosterRef[0]));
    String[] selectedPayer = {
      ids.contains(r.optString("paid_by")) ? r.optString("paid_by") : member(targetPrefs[0])
    };
    Set<String> splitSet = new LinkedHashSet<>();
    if (existing || !r.optString("split").isEmpty()) {
      for (String s : r.optString("split").split(",")) if (ids.contains(s)) splitSet.add(s);
    }
    if (splitSet.isEmpty()) splitSet.addAll(ids);
    String[] selectedRecv = {
      r.optString("type").equals("settlement") && ids.contains(r.optString("split"))
          ? r.optString("split")
          : (ids.size() > 1 && selectedPayer[0].equals(ids.get(0)) ? ids.get(1) : ids.get(0))
    };

    TextView payerLbl = line(splitCard, t("คนจ่าย", "Paid by"), 12.5f);
    payerLbl.setTextColor(0xff46534e);
    payerLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout payerChips = new FlowLayout(this);
    payerChips.setPadding(0, dp(2), 0, dp(8));
    splitCard.addView(payerChips, -1, -2);

    LinearLayout sharesSec = new LinearLayout(this);
    sharesSec.setOrientation(LinearLayout.VERTICAL);
    LinearLayout splitHdr = row();
    splitHdr.setPadding(dp(4), dp(2), dp(4), dp(4));
    TextView splitLbl = new TextView(this);
    splitLbl.setText(t("ใครหารบ้าง", "Split with"));
    splitLbl.setTextSize(12.5f);
    splitLbl.setTextColor(0xff46534e);
    splitLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    splitHdr.addView(splitLbl, new LinearLayout.LayoutParams(0, -2, 1));
    TextView splitCalc = badge(splitHdr, "", 0xffe6f4ef, 0xff006b5b);
    sharesSec.addView(splitHdr, -1, -2);
    FlowLayout splitChips = new FlowLayout(this);
    sharesSec.addView(splitChips, -1, -2);
    splitCard.addView(sharesSec, -1, -2);

    LinearLayout recvSec = new LinearLayout(this);
    recvSec.setOrientation(LinearLayout.VERTICAL);
    TextView recvLbl = line(recvSec, t("คืนเงินให้", "Paid to"), 12.5f);
    recvLbl.setTextColor(0xff46534e);
    recvLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout recvChips = new FlowLayout(this);
    recvSec.addView(recvChips, -1, -2);
    splitCard.addView(recvSec, -1, -2);

    TextView selfBanner = new TextView(this);
    selfBanner.setTextSize(12.5f);
    selfBanner.setTextColor(0xff23433b);
    selfBanner.setPadding(dp(12), dp(10), dp(12), dp(10));
    style(selfBanner, 0xfff0f7f4, 16, 0xffcdeee4);
    splitCard.addView(selfBanner, -1, -2);

    // === Card 3: Payment Method (Chips), Bank (Spinner), Note, Void ===
    LinearLayout payCard = sheetCard(l);
    TextView methLbl = line(payCard, t("จ่ายด้วย", "Paid via"), 12.5f);
    methLbl.setTextColor(0xff46534e);
    methLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    String[] selectedMethod = {r.optString("payment_method", slip ? "โอนเงิน" : "")};
    String[] priorMethod = {selectedMethod[0]};
    FlowLayout methodChips = new FlowLayout(this);
    methodChips.setPadding(0, dp(2), 0, dp(6));
    payCard.addView(methodChips, -1, -2);

    LinearLayout bankSec = new LinearLayout(this);
    bankSec.setOrientation(LinearLayout.VERTICAL);
    Spinner bank =
        select(
            bankSec,
            t("ธนาคารที่ใช้โอน", "Source bank"),
            banks,
            bankLabels(banks),
            r.optString("bank"));
    payCard.addView(bankSec, -1, -2);

    EditText note = field(payCard, t("หมายเหตุ (ไม่บังคับ)", "Note (optional)"), r.optString("note"));
    note.setHint(t("เพิ่มโน้ตสั้น ๆ...", "Add a short note..."));
    CheckBox cancel = new CheckBox(this);
    cancel.setText(t("ยกเลิกรายการ", "Void entry"));
    cancel.setChecked(r.optString("status").equals("void"));
    if (existing) payCard.addView(cancel);

    // === Sticky Bottom Action Bar ===
    LinearLayout bottomBar = row();
    bottomBar.setBackgroundColor(0xffffffff);
    bottomBar.setPadding(dp(14), dp(10), dp(14), dp(12));
    View divider = new View(this);
    divider.setBackgroundColor(0xffdce7e2);
    root.addView(divider, -1, Math.max(1, dp(1)));
    Button cancelBtn = subtleButton(bottomBar, t("ยกเลิก", "Cancel"), dlg::dismiss);
    cancelBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
    ((LinearLayout.LayoutParams) cancelBtn.getLayoutParams()).setMargins(0, 0, dp(8), 0);
    Button saveBtn = button(bottomBar, t("บันทึกรายการ", "Save entry"), () -> {});
    root.addView(bottomBar, -1, -2);

    Runnable[] refreshForm = {null};
    Runnable updateAmounts =
        () -> {
          long cVal = 0;
          try {
            cVal = cents(str(amount));
          } catch (Exception ignored) {
          }
          int n = Math.max(1, splitSet.size());
          splitCalc.setText(
              cVal > 0
                  ? t("หาร " + n + " คน • คนละ " + baht(cVal / n), "Split " + n + " • " + baht(cVal / n) + " each")
                  : t("หาร " + n + " คน", "Split " + n));
          saveBtn.setText(
              cVal > 0
                  ? t("บันทึก " + baht(cVal), "Save " + baht(cVal))
                  : t("บันทึกรายการ", "Save entry"));
        };

    refreshForm[0] =
        () -> {
          if (targetGroupChipsFinal != null) {
            targetGroupChipsFinal.removeAllViews();
            for (Groups.Entry ge : allGroups) {
              boolean act = ge.id.equals(targetGroupId[0]);
              m3Chip(
                  targetGroupChipsFinal,
                  (ge.isLocal ? "👤 " : "👥 ") + ge.name,
                  act,
                  () -> {
                    if (act) return;
                    targetGroupId[0] = ge.id;
                    targetPrefs[0] = Groups.prefs(this, ge.id);
                    List<String> newCats = categories(targetPrefs[0]);
                    choices.clear();
                    choices.addAll(newCats);
                    if (!selectedCat[0].isEmpty() && !choices.contains(selectedCat[0]))
                      selectedCat[0] = "";
                    rosterRef[0] = names(targetPrefs[0]);
                    ids.clear();
                    ids.addAll(Arrays.asList(rosterRef[0]));
                    selectedPayer[0] = member(targetPrefs[0]);
                    splitSet.clear();
                    splitSet.addAll(ids);
                    selectedRecv[0] =
                        ids.size() > 1 && selectedPayer[0].equals(ids.get(0))
                            ? ids.get(1)
                            : ids.get(0);
                    suggest.run();
                    refreshForm[0].run();
                  });
            }
          }
          for (int i = 0; i < 3; i++) {
            boolean act = i == typeIdx[0];
            style(segBtns[i], act ? 0xff006b5b : 0x00000000, 18, 0);
            segBtns[i].setTextColor(act ? 0xffffffff : 0xff3b4b45);
            segBtns[i].setTypeface(Typeface.DEFAULT, act ? Typeface.BOLD : Typeface.NORMAL);
          }
          payerChips.removeAllViews();
          for (String id : ids) {
            m3Chip(
                payerChips,
                id,
                id.equals(selectedPayer[0]),
                () -> {
                  selectedPayer[0] = id;
                  if (selectedRecv[0].equals(id) && ids.size() > 1) {
                    for (String other : ids)
                      if (!other.equals(id)) {
                        selectedRecv[0] = other;
                        break;
                      }
                  }
                  refreshForm[0].run();
                });
          }
          splitChips.removeAllViews();
          for (String id : ids) {
            boolean act = splitSet.contains(id);
            m3Chip(
                splitChips,
                id,
                act,
                () -> {
                  if (act && splitSet.size() > 1) splitSet.remove(id);
                  else splitSet.add(id);
                  refreshForm[0].run();
                });
          }
          recvChips.removeAllViews();
          for (String id : ids) {
            if (id.equals(selectedPayer[0])) continue;
            m3Chip(
                recvChips,
                id,
                id.equals(selectedRecv[0]),
                () -> {
                  selectedRecv[0] = id;
                  refreshForm[0].run();
                });
          }
          selfBanner.setText(
              billPayHint
                  ? t(
                      "ตรวจพบสลิปจ่ายบิลบัตรเครดิต • แนะนำตั้งเป็นโอนเองเพื่อไม่ให้นับซ้ำกับรายการรูดบัตร",
                      "Credit card bill payment detected • Suggested as Transfer to avoid double-counting card charges")
                  : t(
                      "ย้ายเงินระหว่างบัญชีของ " + selectedPayer[0] + " • ไม่นับรวมในรายจ่ายและยอดค้าง",
                      "Own-account transfer for " + selectedPayer[0] + " • Excluded from expenses and balances"));
          sharesSec.setVisibility(typeIdx[0] == 0 ? View.VISIBLE : View.GONE);
          recvSec.setVisibility(typeIdx[0] == 1 ? View.VISIBLE : View.GONE);
          selfBanner.setVisibility(typeIdx[0] == 2 ? View.VISIBLE : View.GONE);

          methodChips.removeAllViews();
          String[] mLabels = methodLabels(methods);
          for (int i = 1; i < methods.length; i++) {
            String key = methods[i];
            String lbl = mLabels[i];
            boolean act = key.equals(selectedMethod[0]);
            m3Chip(
                methodChips,
                lbl,
                act,
                () -> {
                  if (typeIdx[0] == 2) return;
                  selectedMethod[0] = act ? "" : key;
                  priorMethod[0] = selectedMethod[0];
                  refreshForm[0].run();
                });
          }
          boolean isCash = "เงินสด".equals(selectedMethod[0]);
          bankSec.setVisibility(isCash ? View.GONE : View.VISIBLE);
          if (isCash) bank.setSelection(0);
          updateAmounts.run();
        };

    for (int i = 0; i < 3; i++) {
      int idx = i;
      segBtns[i].setOnClickListener(
          v -> {
            if (idx == 2) {
              priorMethod[0] = selectedMethod[0];
              selectedMethod[0] = "โอนเงิน";
              if (str(title).isEmpty()) title.setHint(t("โอนระหว่างบัญชี", "Own-account transfer"));
            } else {
              if (typeIdx[0] == 2) selectedMethod[0] = priorMethod[0];
              title.setHint(t("เช่น กาแฟ, ข้าวเที่ยง", "e.g. Coffee, Lunch"));
            }
            typeIdx[0] = idx;
            refreshForm[0].run();
          });
    }

    amount.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable s) {
            updateAmounts.run();
          }
        });

    if (aiBtnHolder[0] != null) {
      aiBtnHolder[0].setOnClickListener(
          v -> {
            aiBtnHolder[0].setEnabled(false);
            aiBtnHolder[0].setText(t("✨ กำลังอ่าน...", "✨ Reading..."));
            List<String> catsSnapshot = new ArrayList<>(choices);
            network.execute(
                () -> {
                  try {
                    Bitmap bmp =
                        Photos.decode(
                            getApplicationContext(),
                            Uri.fromFile(new File(getFilesDir(), receipt + ".jpg")),
                            1600);
                    JSONObject ai;
                    try {
                      ai = Gemini.parseSlip(getApplicationContext(), bmp, catsSnapshot);
                    } finally {
                      bmp.recycle();
                    }
                    runOnUiThread(
                        () -> {
                          aiBtnHolder[0].setEnabled(true);
                          aiBtnHolder[0].setText(t("✨ อ่านซ้ำด้วย AI", "✨ AI re-scan"));
                          if (!dlg.isShowing()) return;
                          if (!ai.optString("amount").isEmpty())
                            amount.setText(ai.optString("amount"));
                          if (!ai.optString("destination").isEmpty())
                            destination.setText(ai.optString("destination"));
                          if (!ai.optString("description").isEmpty())
                            title.setText(ai.optString("description"));
                          else if (!ai.optString("destination").isEmpty())
                            title.setText(ai.optString("destination"));
                          if (!ai.optString("date").isEmpty()) {
                            dateIso[0] = ai.optString("date");
                            dateDisplay.setText(formatDisplayDate(dateIso[0]));
                          }
                          if (!ai.optString("bank").isEmpty()) {
                            int bPos = Arrays.asList(banks).indexOf(ai.optString("bank"));
                            if (bPos >= 0) bank.setSelection(bPos);
                          }
                          if (!ai.optString("category").isEmpty()
                              && choices.contains(ai.optString("category"))) {
                            selectedCat[0] = ai.optString("category");
                            catHint.setText(t("✨ แนะนำโดย AI", "✨ Suggested by AI"));
                            catHint.setVisibility(View.VISIBLE);
                            renderCatChips[0].run();
                          }
                          aiParsed[0] = true;
                          sourcePill.setText(t("จากสลิป • AI ✨", "Slip • AI ✨"));
                          toast(t("✨ AI อ่านสลิปเรียบร้อย", "✨ AI parsed slip"));
                        });
                  } catch (Exception ex) {
                    String err = ex.getMessage() == null ? "" : " (" + ex.getMessage() + ")";
                    runOnUiThread(
                        () -> {
                          aiBtnHolder[0].setEnabled(true);
                          aiBtnHolder[0].setText(t("✨ อ่านซ้ำด้วย AI", "✨ AI re-scan"));
                          toast(
                              t("เรียก AI ไม่สำเร็จ", "AI failed") + err);
                        });
                  }
                });
          });
    }

    refreshForm[0].run();
    dlg.setContentView(root);
    dlg.show();

    if (p.contains("sheet")) {
      SharedPreferences prefs = p;
      SharedPreferences.OnSharedPreferenceChangeListener listener =
          (source, key) -> {
            if (!"groupCategories".equals(key) || !dlg.isShowing() || targetPrefs[0] != prefs)
              return;
            List<String> updated = categories(prefs);
            if (!selectedCat[0].isEmpty() && !updated.contains(selectedCat[0]))
              updated.add(selectedCat[0]);
            if (!choices.equals(updated)) {
              choices.clear();
              choices.addAll(updated);
              renderCatChips[0].run();
              catHint.setText(t("อัปเดตหมวดจากกลุ่มแล้ว", "Categories updated"));
              catHint.setVisibility(View.VISIBLE);
            }
          };
      prefs.registerOnSharedPreferenceChangeListener(listener);
      listener.onSharedPreferenceChanged(prefs, "groupCategories");
      dlg.setOnDismissListener(d -> prefs.unregisterOnSharedPreferenceChangeListener(listener));
      if (System.currentTimeMillis() - prefs.getLong("categoriesReceived", 0) > 15000) sync();
    }

    saveBtn.setOnClickListener(
        v -> {
          try {
            LocalDate day = LocalDate.parse(dateIso[0]);
            if (day.getYear() < 2000 || day.getYear() > 2100) throw new Exception();
            boolean selfTransfer = typeIdx[0] == 2;
            if (selfTransfer && str(title).isEmpty())
              title.setText(t("โอนระหว่างบัญชี", "Own-account transfer"));
            if (str(title).isEmpty()
                || str(title).length() > 200
                || str(destination).length() > 200
                || str(note).length() > 2000) throw new Exception();
            String id = r.optString("id", UUID.randomUUID().toString());
            boolean repay = typeIdx[0] == 1;
            SharedPreferences dst = targetPrefs[0];
            if (!Arrays.equals(rosterRef[0], names(dst))) {
              toast(
                  t(
                      "รายชื่อเปลี่ยน กรุณาเปิดรายการใหม่",
                      "Member list changed. Please reopen this entry."));
              return;
            }
            String paid = selectedPayer[0], split = "";
            if (selfTransfer) split = paid;
            else if (repay) {
              split = selectedRecv[0];
              if (split.equals(paid)) {
                toast(t("ผู้รับต้องต่างจากผู้จ่าย", "Recipient must differ from payer"));
                return;
              }
            } else {
              for (String mId : ids)
                if (splitSet.contains(mId)) split += (split.isEmpty() ? "" : ",") + mId;
              if (split.isEmpty()) {
                toast(t("เลือกคนหารอย่างน้อย 1 คน", "Select at least 1 person to split with"));
                return;
              }
            }
            if (slip && slips.getString(r.optString("photo"), "").isEmpty()) {
              toast(t("สลิปนี้จัดการแล้ว", "This slip was already processed"));
              dlg.dismiss();
              return;
            }
            String methodVal = selfTransfer ? "โอนเงิน" : selectedMethod[0];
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
                    .put("category", selectedCat[0])
                    .put("note", str(note))
                    .put("payment_method", methodVal)
                    .put(
                        "bank",
                        "เงินสด".equals(methodVal) ? "" : banks[bank.getSelectedItemPosition()])
                    .put("source", origin)
                    .put("status", cancel.isChecked() ? "void" : "active")
                    .put("version", r.optString("version"))
                    .put("change", UUID.randomUUID().toString());
            SharedPreferences.Editor e = dst.edit().putString("out-" + id, j.toString());
            if (slip) e.putString("receipt-" + id, r.optString("photo"));
            String destKey = destinationKey(str(destination));
            e.putString("dest:" + id, str(destination));
            if (!destKey.isEmpty() && !cancel.isChecked() && !repay && !selfTransfer) {
              String category = j.getString("category");
              if (category.isEmpty()) e.remove("defaultCat:" + destKey);
              else e.putString("defaultCat:" + destKey, category);
            }
            if (!e.commit()) throw new IOException();
            if (slip && !slips.edit().putString(r.optString("photo"), "").commit())
              throw new IOException();
            if (!targetGroupId[0].equals(Groups.activeId(this))) {
              Groups.setActive(this, targetGroupId[0]);
              p = dst;
              status = "";
              entryLimit = 100;
            }
            dlg.dismiss();
            render();
            sync();
            toast(t("บันทึกแล้ว", "Saved"));
          } catch (Exception ex) {
            toast(
                t(
                    "กรุณาตรวจชื่อรายการ ยอดเงิน และวันที่",
                    "Please check title, amount, and date"));
          }
        });
  }

  // ==================== Credit Card PDF e-Statement Import ====================

  void addPdfPasswordDialog() {
    LinearLayout l = col();
    l.setPadding(dp(18), dp(14), dp(18), dp(8));
    muted(
        l,
        t(
            "รหัสผ่านจะถูกเข้ารหัสด้วย Android KeyStore เก็บไว้ในเครื่องเท่านั้น",
            "Passwords are encrypted with Android KeyStore and stored on-device only."),
        12.5f);
    TextView bLbl = line(l, t("ธนาคาร / บัตร", "Bank / Card"), 12.5f);
    bLbl.setTextColor(0xff46534e);
    bLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    String[] chosenBank = {PdfVault.CARD_ISSUERS[0]};
    FlowLayout bChips = new FlowLayout(this);
    l.addView(bChips, -1, -2);
    Runnable[] drawBanks = {null};
    drawBanks[0] =
        () -> {
          bChips.removeAllViews();
          for (String b : PdfVault.CARD_ISSUERS) {
            m3Chip(
                bChips,
                b,
                b.equals(chosenBank[0]),
                () -> {
                  chosenBank[0] = b;
                  drawBanks[0].run();
                });
          }
        };
    drawBanks[0].run();

    EditText labelInput = field(l, t("ป้ายกำกับ (ไม่บังคับ)", "Label (optional)"), "");
    labelInput.setHint(t("เช่น บัตรหลัก, วันเกิด", "e.g. Main card, DOB"));
    EditText pwdInput = field(l, t("รหัสผ่านเปิดไฟล์ PDF", "PDF password"), "");
    pwdInput.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    CheckBox showPwd = new CheckBox(this);
    showPwd.setText(t("แสดงรหัสผ่าน", "Show password"));
    showPwd.setOnCheckedChangeListener(
        (btn, checked) -> {
          pwdInput.setInputType(
              checked
                  ? (android.text.InputType.TYPE_CLASS_TEXT
                      | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                  : (android.text.InputType.TYPE_CLASS_TEXT
                      | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD));
          pwdInput.setSelection(pwdInput.getText().length());
        });
    l.addView(showPwd);

    new AlertDialog.Builder(this)
        .setTitle(t("เพิ่มรหัสผ่าน PDF", "Add PDF password"))
        .setView(l)
        .setPositiveButton(
            t("บันทึก", "Save"),
            (d, w) -> {
              String raw = str(pwdInput);
              if (raw.isEmpty()) {
                toast(t("กรุณากรอกรหัสผ่าน", "Please enter a password"));
                return;
              }
              try {
                PdfVault.savePassword(this, chosenBank[0], str(labelInput), raw);
                toast(t("บันทึกรหัสผ่านแล้ว", "Password saved"));
                render();
              } catch (Exception ex) {
                toast(t("บันทึกรหัสผ่านไม่สำเร็จ", "Could not save password"));
              }
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void manageSkippedPlansDialog() {
    Map<String, String> plans = PdfVault.skippedPlanLabels(this);
    if (plans.isEmpty()) {
      toast(t("ไม่มีแผนผ่อนที่ข้ามไว้", "No skipped installment plans"));
      return;
    }
    LinearLayout l = col();
    l.setPadding(dp(18), dp(12), dp(18), dp(8));
    muted(
        l,
        t(
            "รายการผ่อนเหล่านี้จะถูกติ๊กออกอัตโนมัติในรอบบิลถัดไป เพราะนับยอดเต็มไปแล้ว แตะลบหากต้องการนำเข้าใหม่",
            "These installment plans auto-skip in future PDFs because the full amount was already recorded. Tap remove to re-enable."),
        12.5f);
    Dialog[] holder = {null};
    for (Map.Entry<String, String> en : plans.entrySet()) {
      LinearLayout r = row();
      r.setPadding(dp(10), dp(8), dp(10), dp(8));
      style(r, 0xfff4f8f6, 14, 0);
      TextView tv = new TextView(this);
      tv.setText(en.getValue());
      tv.setTextSize(13);
      tv.setTextColor(0xff141d1a);
      r.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));
      TextView del = new TextView(this);
      del.setText(t("ลบ", "Remove"));
      del.setTextSize(12);
      del.setTextColor(0xffba1a1a);
      del.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      del.setOnClickListener(
          v -> {
            PdfVault.removeSkippedFullPlan(this, en.getKey());
            if (holder[0] != null) holder[0].dismiss();
            render();
            if (!PdfVault.skippedPlanLabels(this).isEmpty()) manageSkippedPlansDialog();
          });
      r.addView(del, -2, -2);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
      lp.setMargins(0, dp(4), 0, dp(4));
      l.addView(r, lp);
    }
    ScrollView sv = new ScrollView(this);
    sv.addView(l);
    holder[0] =
        new AlertDialog.Builder(this)
            .setTitle(t("แผนผ่อนที่นับยอดเต็มไปแล้ว", "Skipped installment plans"))
            .setView(sv)
            .setPositiveButton(t("ปิด", "Close"), null)
            .show();
  }

  void importPdf(Uri uri) {
    if (uri == null) return;
    String name = PdfVault.fileName(this, uri);
    AlertDialog loading =
        new AlertDialog.Builder(this)
            .setTitle(t("กำลังเปิดไฟล์ PDF", "Opening PDF"))
            .setMessage(name + "\n" + t("กำลังลองปลดล็อกด้วยรหัสที่จำไว้…", "Trying saved passwords…"))
            .setCancelable(false)
            .show();
    photos.execute(
        () -> {
          try {
            byte[] bytes = PdfVault.readUriBytes(getApplicationContext(), uri);
            PdfVault.UnlockResult res =
                PdfVault.unlock(getApplicationContext(), bytes, name, null);
            runOnUiThread(
                () -> {
                  if (loading.isShowing()) loading.dismiss();
                  if (isFinishing() || isDestroyed()) return;
                  if (res.unlocked) {
                    parseAndReviewPdf(bytes, name, res);
                  } else if (res.needsPassword) {
                    promptPdfPassword(bytes, name, res.matchedBank, false);
                  } else {
                    toast(t("เปิดไฟล์ PDF ไม่ได้", "Could not open PDF file"));
                  }
                });
          } catch (Throwable ex) {
            runOnUiThread(
                () -> {
                  if (loading.isShowing()) loading.dismiss();
                  toast(
                      t("อ่านไฟล์ PDF ไม่สำเร็จ", "Failed to read PDF")
                          + (ex.getMessage() == null ? "" : " (" + ex.getMessage() + ")"));
                });
          }
        });
  }

  void promptPdfPassword(
      byte[] pdfBytes, String fileName, String hintedIssuer, boolean wrongAttempt) {
    LinearLayout l = col();
    l.setPadding(dp(18), dp(12), dp(18), dp(8));
    muted(l, fileName, 12.5f);
    if (wrongAttempt) {
      TextView err = line(l, t("รหัสผ่านไม่ถูกต้อง กรุณาลองใหม่", "Wrong password, please try again"), 13);
      err.setTextColor(0xffba1a1a);
      err.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    }
    EditText pwdInput = field(l, t("รหัสผ่านเปิดไฟล์ PDF", "PDF password"), "");
    pwdInput.setHint(t("เช่น วันเกิด DDMMYYYY หรือเลขบัตร", "e.g. DOB DDMMYYYY"));
    pwdInput.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    CheckBox showPwd = new CheckBox(this);
    showPwd.setText(t("แสดงรหัสผ่าน", "Show password"));
    showPwd.setOnCheckedChangeListener(
        (btn, checked) -> {
          pwdInput.setInputType(
              checked
                  ? (android.text.InputType.TYPE_CLASS_TEXT
                      | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                  : (android.text.InputType.TYPE_CLASS_TEXT
                      | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD));
          pwdInput.setSelection(pwdInput.getText().length());
        });
    l.addView(showPwd);

    TextView bLbl = line(l, t("ธนาคารของบัตร", "Card bank"), 12.5f);
    bLbl.setTextColor(0xff46534e);
    bLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    String initialBank = PdfVault.CARD_ISSUERS[0];
    if (hintedIssuer != null && !hintedIssuer.isEmpty()) {
      for (String b : PdfVault.CARD_ISSUERS) {
        if (b.equalsIgnoreCase(hintedIssuer)) {
          initialBank = b;
          break;
        }
      }
    }
    String[] chosenBank = {initialBank};
    FlowLayout bChips = new FlowLayout(this);
    l.addView(bChips, -1, -2);
    Runnable[] drawBanks = {null};
    drawBanks[0] =
        () -> {
          bChips.removeAllViews();
          for (String b : PdfVault.CARD_ISSUERS) {
            m3Chip(
                bChips,
                b,
                b.equals(chosenBank[0]),
                () -> {
                  chosenBank[0] = b;
                  drawBanks[0].run();
                });
          }
        };
    drawBanks[0].run();

    CheckBox remember = new CheckBox(this);
    remember.setText(t("จำรหัสผ่านนี้ไว้ (เข้ารหัสในเครื่อง)", "Remember password (encrypted on-device)"));
    remember.setChecked(true);
    l.addView(remember);

    new AlertDialog.Builder(this)
        .setTitle(t("ปลดล็อกใบแจ้งยอด PDF", "Unlock PDF statement"))
        .setView(l)
        .setPositiveButton(
            t("ปลดล็อก", "Unlock"),
            (d, w) -> {
              String entered = str(pwdInput);
              if (entered.isEmpty()) {
                promptPdfPassword(pdfBytes, fileName, chosenBank[0], true);
                return;
              }
              AlertDialog trying =
                  new AlertDialog.Builder(this)
                      .setMessage(t("กำลังปลดล็อก PDF…", "Unlocking PDF…"))
                      .setCancelable(false)
                      .show();
              photos.execute(
                  () -> {
                    try {
                      PdfVault.UnlockResult res =
                          PdfVault.unlock(getApplicationContext(), pdfBytes, fileName, entered);
                      if (res.unlocked && remember.isChecked()) {
                        try {
                          String detected =
                              Statements.detectCardIssuer(res.extractedText, fileName);
                          String saveBank = !detected.isEmpty() ? detected : chosenBank[0];
                          PdfVault.savePassword(
                              getApplicationContext(), saveBank, saveBank, entered);
                        } catch (Exception ignored) {
                        }
                      }
                      runOnUiThread(
                          () -> {
                            if (trying.isShowing()) trying.dismiss();
                            if (isFinishing() || isDestroyed()) return;
                            if (res.unlocked) {
                              parseAndReviewPdf(pdfBytes, fileName, res);
                            } else {
                              promptPdfPassword(pdfBytes, fileName, chosenBank[0], true);
                            }
                          });
                    } catch (Throwable ex) {
                      runOnUiThread(
                          () -> {
                            if (trying.isShowing()) trying.dismiss();
                            toast(t("ปลดล็อก PDF ไม่สำเร็จ", "Failed to unlock PDF"));
                          });
                    }
                  });
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  List<Statements.ExistingEntry> collectAllExistingEntries() {
    List<Statements.ExistingEntry> list = new ArrayList<>();
    for (Groups.Entry ge : Groups.list(this)) {
      SharedPreferences gp = Groups.prefs(this, ge.id);
      Map<String, JSONObject> merged = new LinkedHashMap<>();
      try {
        JSONArray cache = new JSONArray(gp.getString("cache", "[]"));
        for (int i = 0; i < cache.length(); i++) {
          JSONObject r = cache.getJSONObject(i);
          merged.put(r.optString("id"), r);
        }
      } catch (Exception ignored) {
      }
      for (String k : gp.getAll().keySet()) {
        if (!k.startsWith("out-")) continue;
        try {
          JSONObject r = new JSONObject(gp.getString(k, ""));
          merged.put(r.optString("id"), r);
        } catch (Exception ignored) {
        }
      }
      for (JSONObject r : merged.values()) {
        if ("void".equals(r.optString("status"))) continue;
        if (!"expense".equals(r.optString("type", "expense"))) continue;
        long cVal = 0;
        try {
          cVal = cents(r.optString("amount"));
        } catch (Exception ignored) {
        }
        if (cVal <= 0) continue;
        String desc = r.optString("description");
        String dest = gp.getString("dest:" + r.optString("id"), "");
        if (!dest.isEmpty() && !desc.toLowerCase(Locale.ROOT).contains(dest.toLowerCase(Locale.ROOT)))
          desc = desc + " " + dest;
        list.add(
            new Statements.ExistingEntry(
                r.optString("id"),
                ge.id,
                ge.name,
                r.optString("date"),
                cVal,
                desc,
                r.optString("bank"),
                r.optString("payment_method"),
                r.optString("note")));
      }
    }
    // Also include pending unconfirmed slips in shared inbox.
    for (String k : slips.getAll().keySet()) {
      if (!k.startsWith("photo-")) continue;
      String raw = slips.getString(k, "");
      if (raw.isEmpty()) continue;
      try {
        JSONObject r = new JSONObject(raw);
        long cVal = 0;
        try {
          cVal = cents(r.optString("amount"));
        } catch (Exception ignored) {
        }
        if (cVal <= 0) continue;
        String desc = r.optString("description", r.optString("destination", ""));
        list.add(
            new Statements.ExistingEntry(
                k,
                "__slip__",
                t("คิวสลิป", "Slip queue"),
                r.optString("date"),
                cVal,
                desc,
                r.optString("bank"),
                r.optString("payment_method"),
                ""));
      } catch (Exception ignored) {
      }
    }
    return list;
  }

  void parseAndReviewPdf(byte[] pdfBytes, String fileName, PdfVault.UnlockResult unlocked) {
    boolean aiReady = Gemini.isEnabled(this);
    AlertDialog loading =
        new AlertDialog.Builder(this)
            .setTitle(t("กำลังอ่านใบแจ้งยอด", "Parsing statement"))
            .setMessage(
                aiReady
                    ? t(
                        "✨ กำลังใช้ Gemini AI อ่านรายการทั้งหมด (" + unlocked.pageCount + " หน้า)…",
                        "✨ Reading all transactions with Gemini AI (" + unlocked.pageCount + " pages)…")
                    : t(
                        "กำลังดึงรายการจากไฟล์ PDF แบบออฟไลน์…",
                        "Extracting transactions offline from PDF…"))
            .setCancelable(false)
            .show();

    List<Statements.ExistingEntry> existingSnapshot = collectAllExistingEntries();
    String detectedIssuerHint =
        !Statements.detectCardIssuer(unlocked.extractedText, fileName).isEmpty()
            ? Statements.detectCardIssuer(unlocked.extractedText, fileName)
            : unlocked.matchedBank;
    String prefGroupId = PdfVault.lastGroupForIssuer(this, detectedIssuerHint);
    if (prefGroupId.isEmpty() || !Groups.find(this, prefGroupId).id.equals(prefGroupId))
      prefGroupId = Groups.activeId(this);
    String initialGroupId = prefGroupId;
    List<String> catsSnapshot = categories(Groups.prefs(this, initialGroupId));

    network.execute(
        () -> {
          String issuer = detectedIssuerHint;
          List<Statements.Item> parsed = new ArrayList<>();
          boolean usedAi = false;
          String aiErr = "";
          if (aiReady) {
            try {
              Gemini.StatementResult sr =
                  Gemini.parseStatement(
                      getApplicationContext(),
                      unlocked.decryptedPdfBytes,
                      unlocked.extractedText,
                      fileName,
                      catsSnapshot);
              if (!sr.issuer.isEmpty()) issuer = sr.issuer;
              parsed = sr.items;
              usedAi = true;
            } catch (Exception ex) {
              aiErr = ex.getMessage() == null ? "AI error" : ex.getMessage();
            }
          }
          if (parsed.isEmpty()) {
            parsed =
                Statements.parseOfflineText(
                    unlocked.extractedText, fileName, LocalDate.now().getYear());
            if (issuer.isEmpty()) issuer = Statements.detectCardIssuer(unlocked.extractedText, fileName);
          }
          // Auto-fill category from local destination memory when empty.
          SharedPreferences gp = Groups.prefs(getApplicationContext(), initialGroupId);
          for (Statements.Item it : parsed) {
            if (it.category.isEmpty()) {
              String dk = destinationKey(it.description);
              String saved = dk.isEmpty() ? "" : gp.getString("defaultCat:" + dk, "");
              if (!saved.isEmpty() && catsSnapshot.contains(saved)) it.category = saved;
            }
          }
          Statements.ReconcileSummary summary =
              Statements.reconcile(
                  parsed,
                  existingSnapshot,
                  PdfVault.importedFingerprints(getApplicationContext()),
                  PdfVault.skippedFullPlans(getApplicationContext()));
          String finalIssuer = issuer.isEmpty() ? t("บัตรเครดิต", "Credit Card") : issuer;
          boolean finalUsedAi = usedAi;
          String finalAiErr = aiErr;
          runOnUiThread(
              () -> {
                if (loading.isShowing()) loading.dismiss();
                if (isFinishing() || isDestroyed()) return;
                if (summary.results.isEmpty()) {
                  toast(
                      t("ไม่พบรายการในใบแจ้งยอดนี้", "No transactions found in this PDF")
                          + (finalAiErr.isEmpty() ? "" : " (" + finalAiErr + ")"));
                  return;
                }
                if (!finalUsedAi && !finalAiErr.isEmpty()) {
                  toast(t("เรียก AI ไม่สำเร็จ สลับใช้ออฟไลน์แล้ว", "AI failed; used offline parser"));
                }
                reviewPdfStatement(fileName, finalIssuer, finalUsedAi, initialGroupId, summary);
              });
        });
  }

  void reviewPdfStatement(
      String fileName,
      String issuer,
      boolean usedAi,
      String initialGroupId,
      Statements.ReconcileSummary summary) {
    Dialog dlg = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
    if (dlg.getWindow() != null)
      dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(0xfff4f8f6);
    root.setOnApplyWindowInsetsListener(
        (view, insets) -> {
          view.setPadding(
              insets.getSystemWindowInsetLeft(),
              insets.getSystemWindowInsetTop(),
              insets.getSystemWindowInsetRight(),
              insets.getSystemWindowInsetBottom());
          return insets.consumeSystemWindowInsets();
        });

    // Top Material 3 Bar
    LinearLayout topBar = row();
    topBar.setPadding(dp(14), dp(12), dp(14), dp(10));
    TextView backBtn = new TextView(this);
    backBtn.setText("←");
    backBtn.setTextSize(18);
    backBtn.setTextColor(0xff005144);
    backBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    backBtn.setGravity(Gravity.CENTER);
    style(backBtn, 0xffe6f1ec, 18, 0);
    backBtn.setOnClickListener(v -> dlg.dismiss());
    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(38), dp(38));
    bLp.setMargins(0, 0, dp(10), 0);
    topBar.addView(backBtn, bLp);

    LinearLayout tCol = new LinearLayout(this);
    tCol.setOrientation(LinearLayout.VERTICAL);
    TextView hTitle = new TextView(this);
    hTitle.setText(t("ใบแจ้งยอด • ", "Statement • ") + issuer);
    hTitle.setTextSize(17.5f);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(this);
    hSub.setText(fileName);
    hSub.setTextSize(11.5f);
    hSub.setTextColor(0xff55635d);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));
    badge(
        topBar,
        usedAi ? "AI ✨" : t("ออฟไลน์", "Offline"),
        usedAi ? 0xffefe8fb : 0xffe6f4ef,
        usedAi ? 0xff6246b0 : 0xff006b5b);
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(this);
    LinearLayout listBody = col();
    listBody.setPadding(dp(14), dp(4), dp(14), dp(16));
    sv.addView(listBody);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    // Sticky Bottom Bar
    View divider = new View(this);
    divider.setBackgroundColor(0xffdce7e2);
    root.addView(divider, -1, Math.max(1, dp(1)));
    LinearLayout bottomBar = row();
    bottomBar.setBackgroundColor(0xffffffff);
    bottomBar.setPadding(dp(14), dp(10), dp(14), dp(12));
    Button cancelBtn = subtleButton(bottomBar, t("ยกเลิก", "Cancel"), dlg::dismiss);
    cancelBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
    ((LinearLayout.LayoutParams) cancelBtn.getLayoutParams()).setMargins(0, 0, dp(8), 0);
    Button saveBtn = button(bottomBar, t("บันทึกรายการ", "Save"), () -> {});
    root.addView(bottomBar, -1, -2);

    // State for Target Group, Payer, and Per-Item Splits
    List<Groups.Entry> allGroups = Groups.list(this);
    String[] targetGroupId = {initialGroupId};
    SharedPreferences[] targetPrefs = {Groups.prefs(this, targetGroupId[0])};
    List<String> ids = new ArrayList<>(Arrays.asList(names(targetPrefs[0])));
    String[] selectedPayer = {member(targetPrefs[0])};
    Map<Statements.MatchResult, Set<String>> itemSplits = new IdentityHashMap<>();
    Runnable resetItemSplits =
        () -> {
          itemSplits.clear();
          for (Statements.MatchResult mr : summary.results)
            itemSplits.put(mr, new LinkedHashSet<>(ids));
        };
    resetItemSplits.run();
    List<String> groupCats = new ArrayList<>(categories(targetPrefs[0]));

    // Config Card
    LinearLayout cfgCard = sheetCard(listBody);
    FlowLayout groupChips = new FlowLayout(this);
    if (allGroups.size() > 1) {
      TextView grpLbl = line(cfgCard, t("บันทึกลง", "Save to"), 12.5f);
      grpLbl.setTextColor(0xff46534e);
      grpLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      groupChips.setPadding(0, dp(2), 0, dp(8));
      cfgCard.addView(groupChips, -1, -2);
    }
    TextView payLbl = line(cfgCard, t("คนจ่าย (เจ้าของบัตร)", "Paid by (cardholder)"), 12.5f);
    payLbl.setTextColor(0xff46534e);
    payLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout payerChips = new FlowLayout(this);
    payerChips.setPadding(0, dp(2), 0, dp(6));
    cfgCard.addView(payerChips, -1, -2);

    int newCnt = 0, dupCnt = 0, reviewCnt = 0;
    for (Statements.MatchResult mr : summary.results) {
      if (Statements.STATUS_NEW.equals(mr.status)) newCnt++;
      else if (Statements.STATUS_NEAR_DUPLICATE.equals(mr.status)
          || Statements.STATUS_INST_FULL_FOUND.equals(mr.status)) reviewCnt++;
      else dupCnt++;
    }
    FlowLayout statPills = new FlowLayout(this);
    statPills.setPadding(0, dp(4), 0, dp(4));
    badge(statPills, t("ใหม่ " + newCnt, "New " + newCnt), 0xffe6f4ef, 0xff006b5b);
    if (reviewCnt > 0)
      badge(statPills, t("ต้องตรวจ " + reviewCnt, "Review " + reviewCnt), 0xfffff3e0, 0xffb25000);
    if (dupCnt > 0)
      badge(statPills, t("ซ้ำ/คัดออก " + dupCnt, "Dup/Skip " + dupCnt), 0xffebefed, 0xff55635d);
    cfgCard.addView(statPills, -1, -2);
    if (summary.cancelledConvertCount > 0) {
      muted(
          cfgCard,
          t(
              "ตัดคู่หักล้างแปลงผ่อน (+/−) อัตโนมัติแล้ว " + summary.cancelledConvertCount + " คู่",
              "Auto-cancelled " + summary.cancelledConvertCount + " installment conversion pair(s)"),
          12);
    }

    LinearLayout itemsContainer = new LinearLayout(this);
    itemsContainer.setOrientation(LinearLayout.VERTICAL);
    listBody.addView(itemsContainer, -1, -2);

    Runnable[] refreshAll = {null};
    Runnable updateFooter =
        () -> {
          int addCount = 0, actionCount = 0;
          long totalAdd = 0;
          for (Statements.MatchResult mr : summary.results) {
            if (Statements.ACTION_ADD.equals(mr.action)
                || Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action)) {
              addCount++;
              actionCount++;
              totalAdd += mr.item.cents;
            } else if (Statements.ACTION_UPDATE_AMOUNT.equals(mr.action)
                || Statements.ACTION_MARK_FULL_SKIP.equals(mr.action)) {
              actionCount++;
            }
          }
          if (addCount > 0) {
            saveBtn.setText(
                t(
                    "บันทึก " + addCount + " รายการ • " + baht(totalAdd),
                    "Save " + addCount + " • " + baht(totalAdd)));
          } else if (actionCount > 0) {
            saveBtn.setText(t("ยืนยัน " + actionCount + " รายการ", "Apply " + actionCount));
          } else {
            saveBtn.setText(t("ไม่มีรายการที่เลือก", "Nothing selected"));
          }
        };

    refreshAll[0] =
        () -> {
          if (allGroups.size() > 1) {
            groupChips.removeAllViews();
            for (Groups.Entry ge : allGroups) {
              boolean act = ge.id.equals(targetGroupId[0]);
              m3Chip(
                  groupChips,
                  (ge.isLocal ? "👤 " : "👥 ") + ge.name,
                  act,
                  () -> {
                    if (act) return;
                    targetGroupId[0] = ge.id;
                    targetPrefs[0] = Groups.prefs(this, ge.id);
                    ids.clear();
                    ids.addAll(Arrays.asList(names(targetPrefs[0])));
                    selectedPayer[0] = member(targetPrefs[0]);
                    resetItemSplits.run();
                    groupCats.clear();
                    groupCats.addAll(categories(targetPrefs[0]));
                    refreshAll[0].run();
                  });
            }
          }
          payerChips.removeAllViews();
          for (String mId : ids) {
            m3Chip(
                payerChips,
                mId,
                mId.equals(selectedPayer[0]),
                () -> {
                  selectedPayer[0] = mId;
                  refreshAll[0].run();
                });
          }

          itemsContainer.removeAllViews();
          Runnable refreshKeepScroll =
              () -> {
                int sy = sv.getScrollY();
                refreshAll[0].run();
                sv.post(() -> sv.scrollTo(0, sy));
              };
          for (Statements.MatchResult mr : summary.results) {
            LinearLayout card = sheetCard(itemsContainer);
            boolean activeAction = !Statements.ACTION_SKIP.equals(mr.action);
            if (!activeAction) card.setAlpha(0.72f);

            Runnable openEditor =
                () ->
                    editPdfStatementItem(
                        mr, ids, groupCats, itemSplits, refreshKeepScroll);
            card.setOnClickListener(v -> openEditor.run());

            LinearLayout top = row();
            CheckBox cb = new CheckBox(this);
            cb.setChecked(
                Statements.ACTION_ADD.equals(mr.action)
                    || Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action));
            cb.setOnClickListener(
                v -> {
                  if (cb.isChecked()) {
                    mr.action =
                        Statements.STATUS_INST_FULL_FOUND.equals(mr.status)
                            ? Statements.ACTION_VOID_FULL_AND_ADD
                            : Statements.ACTION_ADD;
                    mr.selected = true;
                  } else {
                    mr.action = Statements.ACTION_SKIP;
                    mr.selected = false;
                  }
                  refreshKeepScroll.run();
                });
            top.addView(cb, -2, -2);

            String bText;
            int bBg, bFg;
            if (Statements.STATUS_NEW.equals(mr.status)) {
              if (mr.item.instCur > 0 && mr.item.instTotal >= 2) {
                bText = t("ผ่อน " + mr.item.instCur + "/" + mr.item.instTotal, "Inst " + mr.item.instCur + "/" + mr.item.instTotal);
                bBg = 0xffefe8fb;
                bFg = 0xff6246b0;
              } else {
                bText = t("ใหม่", "New");
                bBg = 0xffe6f4ef;
                bFg = 0xff006b5b;
              }
            } else if (Statements.STATUS_INST_FULL_FOUND.equals(mr.status)) {
              bText = t("พบยอดเต็มเดิม", "Full amt found");
              bBg = 0xfffff3e0;
              bFg = 0xffb25000;
            } else if (Statements.STATUS_NEAR_DUPLICATE.equals(mr.status)) {
              bText = t("ยอดต่างเล็กน้อย", "Near match");
              bBg = 0xfffff3e0;
              bFg = 0xffb25000;
            } else if (Statements.STATUS_INST_PLAN_SKIPPED.equals(mr.status)) {
              bText = t("นับยอดเต็มแล้ว", "Full counted");
              bBg = 0xffebefed;
              bFg = 0xff55635d;
            } else if (Statements.STATUS_PAYMENT_OR_CREDIT.equals(mr.status)) {
              bText = mr.item.isPayment ? t("ชำระบิลบัตร", "Bill pay") : t("คืนเงิน/เครดิต", "Refund");
              bBg = 0xffebefed;
              bFg = 0xff55635d;
            } else {
              bText = t("ซ้ำแล้ว", "Duplicate");
              bBg = 0xffebefed;
              bFg = 0xff55635d;
            }
            badge(top, bText, bBg, bFg);

            TextView dt = new TextView(this);
            dt.setText(mr.item.date);
            dt.setTextSize(11.5f);
            dt.setTextColor(0xff55635d);
            dt.setPadding(dp(6), 0, dp(6), 0);
            top.addView(dt, new LinearLayout.LayoutParams(0, -2, 1));

            TextView amt = new TextView(this);
            amt.setText((mr.item.isCredit ? "-" : "") + baht(mr.item.cents));
            amt.setTextSize(15.5f);
            amt.setTextColor(mr.item.isCredit ? 0xff006b5b : 0xff141d1a);
            amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            top.addView(amt, -2, -2);
            card.addView(top, -1, -2);

            TextView desc = line(card, mr.item.description, 14);
            desc.setTypeface(Typeface.DEFAULT, Typeface.BOLD);

            // Inline category pill (tappable to change) + note + Edit button
            LinearLayout metaRow = row();
            metaRow.setPadding(0, dp(4), 0, dp(2));
            String catLabel =
                mr.item.category.isEmpty()
                    ? t("＋ เลือกหมวด", "＋ Category")
                    : mr.item.category + " ▾";
            TextView catPill =
                badge(
                    metaRow,
                    catLabel,
                    mr.item.category.isEmpty() ? 0xfff0f5f2 : 0xffe6f4ef,
                    mr.item.category.isEmpty() ? 0xff55635d : 0xff006b5b);
            catPill.setOnClickListener(
                v -> {
                  List<String> opts = new ArrayList<>();
                  opts.add(t("ไม่ระบุ", "None"));
                  opts.addAll(groupCats);
                  new AlertDialog.Builder(this)
                      .setTitle(mr.item.description)
                      .setItems(
                          opts.toArray(new String[0]),
                          (d, idx) -> {
                            mr.item.category = idx == 0 ? "" : opts.get(idx);
                            refreshKeepScroll.run();
                          })
                      .show();
                });
            TextView nt = new TextView(this);
            nt.setText(mr.item.note.isEmpty() ? "" : "  " + mr.item.note);
            nt.setTextSize(11.5f);
            nt.setTextColor(0xff55635d);
            nt.setSingleLine();
            nt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            metaRow.addView(nt, new LinearLayout.LayoutParams(0, -2, 1));
            TextView editLbl = new TextView(this);
            editLbl.setText(t("แก้ไข ✎", "Edit ✎"));
            editLbl.setTextSize(12);
            editLbl.setTextColor(0xff006b5b);
            editLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            editLbl.setPadding(dp(8), dp(2), dp(2), dp(2));
            editLbl.setOnClickListener(v -> openEditor.run());
            metaRow.addView(editLbl, -2, -2);
            card.addView(metaRow, -1, -2);

            // Per-item split selector (independent per transaction)
            if (ids.size() > 1 && !mr.item.isPayment && !mr.item.isCredit) {
              Set<String> rowSplit = itemSplits.get(mr);
              if (rowSplit == null || rowSplit.isEmpty()) {
                rowSplit = new LinkedHashSet<>(ids);
                itemSplits.put(mr, rowSplit);
              }
              Set<String> rowSplitFinal = rowSplit;
              LinearLayout spHdr = row();
              spHdr.setPadding(0, dp(6), 0, dp(2));
              TextView spRowLbl = new TextView(this);
              spRowLbl.setText(t("ใครหารบ้าง", "Split with"));
              spRowLbl.setTextSize(11.5f);
              spRowLbl.setTextColor(0xff55635d);
              spRowLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              spHdr.addView(spRowLbl, new LinearLayout.LayoutParams(0, -2, 1));
              TextView spShareInfo = new TextView(this);
              spShareInfo.setTextSize(11.5f);
              spShareInfo.setTextColor(0xff006b5b);
              spShareInfo.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              spHdr.addView(spShareInfo, -2, -2);
              card.addView(spHdr, -1, -2);

              FlowLayout rowSplitChips = new FlowLayout(this);
              rowSplitChips.setPadding(0, dp(2), 0, dp(2));
              card.addView(rowSplitChips, -1, -2);

              Runnable[] drawRowSplit = {null};
              drawRowSplit[0] =
                  () -> {
                    rowSplitChips.removeAllViews();
                    for (String mId : ids) {
                      boolean act = rowSplitFinal.contains(mId);
                      m3Chip(
                          rowSplitChips,
                          mId,
                          act,
                          () -> {
                            if (act && rowSplitFinal.size() > 1) rowSplitFinal.remove(mId);
                            else rowSplitFinal.add(mId);
                            drawRowSplit[0].run();
                          });
                    }
                    int n = Math.max(1, rowSplitFinal.size());
                    spShareInfo.setText(
                        n == 1
                            ? t("ไม่หาร (จ่ายคนเดียว)", "No split")
                            : t(
                                "หาร " + n + " คน • คนละ " + baht(mr.item.cents / n),
                                "Split " + n + " • " + baht(mr.item.cents / n) + " each"));
                  };
              drawRowSplit[0].run();
            }

            String reason = I18n.en ? mr.reasonEn : mr.reasonTh;
            if (!reason.isEmpty()) muted(card, reason, 12);

            // Special 1-tap action chips for NEAR_DUPLICATE (e.g. FX rate difference)
            if (Statements.STATUS_NEAR_DUPLICATE.equals(mr.status) && mr.matched != null) {
              FlowLayout acts = new FlowLayout(this);
              acts.setPadding(0, dp(6), 0, 0);
              m3Chip(
                  acts,
                  t("ข้าม", "Skip"),
                  Statements.ACTION_SKIP.equals(mr.action),
                  () -> {
                    mr.action = Statements.ACTION_SKIP;
                    mr.selected = false;
                    refreshKeepScroll.run();
                  });
              if (!"__slip__".equals(mr.matched.groupId)) {
                m3Chip(
                    acts,
                    t("อัปเดตยอดเดิมเป็น " + baht(mr.item.cents), "Update to " + baht(mr.item.cents)),
                    Statements.ACTION_UPDATE_AMOUNT.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_UPDATE_AMOUNT;
                      mr.selected = true;
                      refreshKeepScroll.run();
                    });
              }
              m3Chip(
                  acts,
                  t("เพิ่มใหม่", "Add new"),
                  Statements.ACTION_ADD.equals(mr.action),
                  () -> {
                    mr.action = Statements.ACTION_ADD;
                    mr.selected = true;
                    refreshKeepScroll.run();
                  });
              card.addView(acts, -1, -2);
            }

            // Special 1-tap action chips for INST_FULL_FOUND (Installment 01/N matching full amount)
            if (Statements.STATUS_INST_FULL_FOUND.equals(mr.status) && mr.matched != null) {
              FlowLayout acts = new FlowLayout(this);
              acts.setPadding(0, dp(6), 0, 0);
              if (!"__slip__".equals(mr.matched.groupId)) {
                m3Chip(
                    acts,
                    t("เปลี่ยนเป็นลงรายเดือน", "Switch to monthly"),
                    Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_VOID_FULL_AND_ADD;
                      mr.selected = true;
                      refreshKeepScroll.run();
                    });
              }
              m3Chip(
                  acts,
                  t("นับยอดเต็มไปแล้ว (ข้ามทุกงวด)", "Full counted (skip all)"),
                  Statements.ACTION_MARK_FULL_SKIP.equals(mr.action),
                  () -> {
                    mr.action = Statements.ACTION_MARK_FULL_SKIP;
                    mr.selected = false;
                    refreshKeepScroll.run();
                  });
              m3Chip(
                  acts,
                  t("เพิ่มใหม่", "Add new"),
                  Statements.ACTION_ADD.equals(mr.action),
                  () -> {
                    mr.action = Statements.ACTION_ADD;
                    mr.selected = true;
                    refreshKeepScroll.run();
                  });
              card.addView(acts, -1, -2);
            }
          }
          updateFooter.run();
        };

    saveBtn.setOnClickListener(
        v -> {
          try {
            SharedPreferences dst = targetPrefs[0];
            String paid = selectedPayer[0];

            SharedPreferences.Editor ed = dst.edit();
            Set<String> extraSyncGroups = new LinkedHashSet<>();
            List<String> fpsToRecord = new ArrayList<>();
            int savedCnt = 0, updatedCnt = 0, voidedCnt = 0, skippedPlansCnt = 0;

            for (Statements.MatchResult mr : summary.results) {
              if (Statements.ACTION_SKIP.equals(mr.action)) continue;

              if (Statements.ACTION_MARK_FULL_SKIP.equals(mr.action)) {
                String lbl =
                    mr.item.description
                        + " ("
                        + baht(mr.item.cents)
                        + " × "
                        + mr.item.instTotal
                        + t(" งวด)", " mos)");
                PdfVault.addSkippedFullPlan(this, mr.item.instPlanKey, lbl);
                fpsToRecord.add(mr.item.fingerprint);
                skippedPlansCnt++;
                continue;
              }

              if (Statements.ACTION_UPDATE_AMOUNT.equals(mr.action) && mr.matched != null) {
                if (mutateExistingEntry(mr.matched.groupId, mr.matched.id, mr.item.amount, false)) {
                  extraSyncGroups.add(mr.matched.groupId);
                  fpsToRecord.add(mr.item.fingerprint);
                  updatedCnt++;
                }
                continue;
              }

              if (Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action) && mr.matched != null) {
                if (mutateExistingEntry(mr.matched.groupId, mr.matched.id, null, true)) {
                  extraSyncGroups.add(mr.matched.groupId);
                  voidedCnt++;
                }
              }

              if (Statements.ACTION_ADD.equals(mr.action)
                  || Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action)) {
                String id = UUID.randomUUID().toString();
                String bankVal = mr.item.bank;
                if (!Arrays.asList(banks).contains(bankVal)) bankVal = "อื่น ๆ";
                Set<String> rowSplit = itemSplits.get(mr);
                String split = "";
                if (rowSplit != null) {
                  for (String mId : ids)
                    if (rowSplit.contains(mId)) split += (split.isEmpty() ? "" : ",") + mId;
                }
                if (split.isEmpty()) split = paid;
                JSONObject j =
                    new JSONObject()
                        .put("id", id)
                        .put("date", mr.item.date)
                        .put("description", mr.item.description)
                        .put("amount", mr.item.amount)
                        .put("paid_by", paid)
                        .put("split", split)
                        .put("type", "expense")
                        .put("category", mr.item.category)
                        .put("note", mr.item.note)
                        .put("payment_method", "บัตรเครดิต")
                        .put("bank", bankVal)
                        .put("source", "App")
                        .put("status", "active")
                        .put("version", "")
                        .put("change", UUID.randomUUID().toString());
                ed.putString("out-" + id, j.toString());
                ed.putString("dest:" + id, mr.item.description);
                String dk = destinationKey(mr.item.description);
                if (!dk.isEmpty() && !mr.item.category.isEmpty())
                  ed.putString("defaultCat:" + dk, mr.item.category);
                fpsToRecord.add(mr.item.fingerprint);
                savedCnt++;
              }
            }

            if (savedCnt == 0 && updatedCnt == 0 && skippedPlansCnt == 0) {
              toast(t("ยังไม่ได้เลือกรายการ", "No items selected"));
              return;
            }
            if (savedCnt > 0 && !ed.commit()) throw new IOException();
            PdfVault.recordImportedFingerprints(this, fpsToRecord);
            PdfVault.setLastGroupForIssuer(this, issuer, targetGroupId[0]);

            if (!targetGroupId[0].equals(Groups.activeId(this))) {
              Groups.setActive(this, targetGroupId[0]);
              p = dst;
              status = "";
              entryLimit = 100;
            }
            dlg.dismiss();
            tab = 2; // Jump to Entries to see imported transactions
            render();
            sync();
            for (String gid : extraSyncGroups) {
              if (!gid.equals(targetGroupId[0]) && !Groups.LOCAL_ID.equals(gid)) {
                SharedPreferences gp = Groups.prefs(this, gid);
                if (gp.contains("url")) network.execute(() -> { try { Sync.run(gp); } catch (Exception ignored) {} });
              }
            }
            StringBuilder msg = new StringBuilder();
            if (savedCnt > 0) msg.append(t("บันทึก " + savedCnt + " รายการ", "Saved " + savedCnt));
            if (voidedCnt > 0)
              msg.append(msg.length() > 0 ? " • " : "")
                  .append(t("ยกเลิกยอดเต็ม " + voidedCnt, "Voided " + voidedCnt));
            if (updatedCnt > 0)
              msg.append(msg.length() > 0 ? " • " : "")
                  .append(t("อัปเดตยอด " + updatedCnt, "Updated " + updatedCnt));
            if (skippedPlansCnt > 0)
              msg.append(msg.length() > 0 ? " • " : "")
                  .append(t("จำแผนผ่อน " + skippedPlansCnt, "Remembered " + skippedPlansCnt + " plan(s)"));
            toast(msg.toString());
          } catch (Exception ex) {
            toast(t("บันทึกไม่สำเร็จ กรุณาลองใหม่", "Save failed, please try again"));
          }
        });

    refreshAll[0].run();
    dlg.setContentView(root);
    dlg.show();
  }

  void editPdfStatementItem(
      Statements.MatchResult mr,
      List<String> ids,
      List<String> groupCats,
      Map<Statements.MatchResult, Set<String>> itemSplits,
      Runnable onSaved) {
    Dialog dlg = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
    if (dlg.getWindow() != null)
      dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(0xfff4f8f6);
    root.setOnApplyWindowInsetsListener(
        (view, insets) -> {
          view.setPadding(
              insets.getSystemWindowInsetLeft(),
              insets.getSystemWindowInsetTop(),
              insets.getSystemWindowInsetRight(),
              insets.getSystemWindowInsetBottom());
          return insets.consumeSystemWindowInsets();
        });

    LinearLayout topBar = row();
    topBar.setPadding(dp(14), dp(12), dp(14), dp(10));
    TextView backBtn = new TextView(this);
    backBtn.setText("←");
    backBtn.setTextSize(18);
    backBtn.setTextColor(0xff005144);
    backBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    backBtn.setGravity(Gravity.CENTER);
    style(backBtn, 0xffe6f1ec, 18, 0);
    backBtn.setOnClickListener(v -> dlg.dismiss());
    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(38), dp(38));
    bLp.setMargins(0, 0, dp(10), 0);
    topBar.addView(backBtn, bLp);

    LinearLayout tCol = new LinearLayout(this);
    tCol.setOrientation(LinearLayout.VERTICAL);
    TextView hTitle = new TextView(this);
    hTitle.setText(t("แก้ไขรายการบัตรเครดิต", "Edit card entry"));
    hTitle.setTextSize(17.5f);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(this);
    hSub.setText(t("แก้ชื่อรายการ หมวดหมู่ คนหาร และหมายเหตุ", "Edit title, category, split & note"));
    hSub.setTextSize(11.5f);
    hSub.setTextColor(0xff55635d);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));
    badge(
        topBar,
        mr.item.cardBrand.isEmpty() ? t("บัตรเครดิต", "Credit card") : mr.item.cardBrand,
        0xffefe8fb,
        0xff6246b0);
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(this);
    LinearLayout l = col();
    l.setPadding(dp(14), dp(4), dp(14), dp(14));
    sv.addView(l);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    // Card 1: Title, Amount, Category, Date
    LinearLayout coreCard = sheetCard(l);
    EditText title = field(coreCard, t("ชื่อรายการ", "Title"), mr.item.description);
    title.setHint(t("เช่น กาแฟ, ซื้อของเข้าบ้าน", "e.g. Coffee, Groceries"));

    TextView amtLbl = line(coreCard, t("ยอดเงิน (บาท)", "Amount (THB)"), 12.5f);
    amtLbl.setTextColor(0xff46534e);
    amtLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    LinearLayout amtWrap = row();
    amtWrap.setPadding(dp(12), dp(4), dp(12), dp(4));
    style(amtWrap, 0xfff7faf8, 16, 0xffd9e5e0);
    TextView bahtPrefix = new TextView(this);
    bahtPrefix.setText("฿");
    bahtPrefix.setTextSize(20);
    bahtPrefix.setTextColor(0xff006b5b);
    bahtPrefix.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    bahtPrefix.setPadding(0, 0, dp(8), 0);
    amtWrap.addView(bahtPrefix, -2, -2);
    EditText amount = new EditText(this);
    amount.setSingleLine();
    amount.setText(mr.item.amount);
    amount.setHint("0.00");
    amount.setTextSize(22);
    amount.setTextColor(0xff141d1a);
    amount.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    amount.setBackground(null);
    amount.setPadding(0, dp(6), 0, dp(6));
    amount.setInputType(8194);
    amtWrap.addView(amount, new LinearLayout.LayoutParams(0, -2, 1));
    LinearLayout.LayoutParams amtLp = new LinearLayout.LayoutParams(-1, -2);
    amtLp.setMargins(0, 0, 0, dp(8));
    coreCard.addView(amtWrap, amtLp);

    List<String> choices = new ArrayList<>(groupCats);
    String[] selectedCat = {mr.item.category};
    if (!selectedCat[0].isEmpty() && !choices.contains(selectedCat[0])) choices.add(selectedCat[0]);
    TextView catLbl = line(coreCard, t("หมวดหมู่", "Category"), 12.5f);
    catLbl.setTextColor(0xff46534e);
    catLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout catChips = new FlowLayout(this);
    catChips.setPadding(0, dp(2), 0, dp(6));
    coreCard.addView(catChips, -1, -2);
    Runnable[] renderCats = {null};
    renderCats[0] =
        () -> {
          catChips.removeAllViews();
          for (String cName : choices) {
            boolean act = cName.equals(selectedCat[0]);
            m3Chip(
                catChips,
                cName,
                act,
                () -> {
                  selectedCat[0] = act ? "" : cName;
                  renderCats[0].run();
                });
          }
        };
    renderCats[0].run();

    String[] dateIso = {
      mr.item.date.isEmpty() ? LocalDate.now().toString() : mr.item.date
    };
    TextView dateLbl = line(coreCard, t("วันที่ทำรายการ", "Date"), 12.5f);
    dateLbl.setTextColor(0xff46534e);
    dateLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    LinearLayout dateRow = row();
    dateRow.setPadding(dp(14), dp(10), dp(10), dp(10));
    style(dateRow, 0xfff7faf8, 16, 0xffd9e5e0);
    TextView dateDisplay = new TextView(this);
    dateDisplay.setText(formatDisplayDate(dateIso[0]));
    dateDisplay.setTextSize(15);
    dateDisplay.setTextColor(0xff141d1a);
    dateDisplay.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    dateRow.addView(dateDisplay, new LinearLayout.LayoutParams(0, -2, 1));
    badge(dateRow, t("เปลี่ยนวันที่", "Change"), 0xffe6f4ef, 0xff006b5b);
    dateRow.setOnClickListener(
        v -> {
          LocalDate day;
          try {
            day = LocalDate.parse(dateIso[0]);
          } catch (Exception ex) {
            day = LocalDate.now();
          }
          new DatePickerDialog(
                  this,
                  (view, y, m, d) -> {
                    dateIso[0] = LocalDate.of(y, m + 1, d).toString();
                    dateDisplay.setText(formatDisplayDate(dateIso[0]));
                  },
                  day.getYear(),
                  day.getMonthValue() - 1,
                  day.getDayOfMonth())
              .show();
        });
    coreCard.addView(dateRow, -1, -2);

    // Card 2: Split (when multiple members)
    Set<String> editSplit =
        new LinkedHashSet<>(
            itemSplits.containsKey(mr) && !itemSplits.get(mr).isEmpty() ? itemSplits.get(mr) : ids);
    TextView[] splitCalcRef = {null};
    Runnable updateSplitMath =
        () -> {
          if (splitCalcRef[0] == null) return;
          long cVal = 0;
          try {
            cVal = cents(str(amount));
          } catch (Exception ignored) {
          }
          int n = Math.max(1, editSplit.size());
          splitCalcRef[0].setText(
              n == 1
                  ? t("ไม่หาร (จ่ายคนเดียว)", "No split")
                  : (cVal > 0
                      ? t(
                          "หาร " + n + " คน • คนละ " + baht(cVal / n),
                          "Split " + n + " • " + baht(cVal / n) + " each")
                      : t("หาร " + n + " คน", "Split " + n)));
        };
    if (ids.size() > 1 && !mr.item.isPayment && !mr.item.isCredit) {
      LinearLayout splitCard = sheetCard(l);
      LinearLayout spHdr = row();
      spHdr.setPadding(dp(4), dp(2), dp(4), dp(4));
      TextView spLbl = new TextView(this);
      spLbl.setText(t("ใครหารบ้าง", "Split with"));
      spLbl.setTextSize(12.5f);
      spLbl.setTextColor(0xff46534e);
      spLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      spHdr.addView(spLbl, new LinearLayout.LayoutParams(0, -2, 1));
      splitCalcRef[0] = badge(spHdr, "", 0xffe6f4ef, 0xff006b5b);
      splitCard.addView(spHdr, -1, -2);
      FlowLayout spChips = new FlowLayout(this);
      splitCard.addView(spChips, -1, -2);
      Runnable[] renderSp = {null};
      renderSp[0] =
          () -> {
            spChips.removeAllViews();
            for (String mId : ids) {
              boolean act = editSplit.contains(mId);
              m3Chip(
                  spChips,
                  mId,
                  act,
                  () -> {
                    if (act && editSplit.size() > 1) editSplit.remove(mId);
                    else editSplit.add(mId);
                    renderSp[0].run();
                  });
            }
            updateSplitMath.run();
          };
      renderSp[0].run();
    }

    // Card 3: Note
    LinearLayout noteCard = sheetCard(l);
    EditText note = field(noteCard, t("หมายเหตุ (ไม่บังคับ)", "Note (optional)"), mr.item.note);
    note.setHint(t("เพิ่มโน้ตสั้น ๆ...", "Add a short note..."));

    amount.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable s) {
            updateSplitMath.run();
          }
        });

    View divider = new View(this);
    divider.setBackgroundColor(0xffdce7e2);
    root.addView(divider, -1, Math.max(1, dp(1)));
    LinearLayout bottomBar = row();
    bottomBar.setBackgroundColor(0xffffffff);
    bottomBar.setPadding(dp(14), dp(10), dp(14), dp(12));
    Button cancelBtn = subtleButton(bottomBar, t("ยกเลิก", "Cancel"), dlg::dismiss);
    cancelBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
    ((LinearLayout.LayoutParams) cancelBtn.getLayoutParams()).setMargins(0, 0, dp(8), 0);
    button(
        bottomBar,
        t("บันทึกการแก้ไข", "Save changes"),
        () -> {
          try {
            LocalDate day = LocalDate.parse(dateIso[0]);
            if (day.getYear() < 2000 || day.getYear() > 2100) throw new Exception();
            String newTitle = str(title);
            String newNote = str(note);
            if (newTitle.isEmpty() || newTitle.length() > 200 || newNote.length() > 2000)
              throw new Exception();
            long newCents = cents(str(amount));
            if (newCents <= 0) throw new Exception();
            mr.item.description = newTitle;
            mr.item.cents = newCents;
            mr.item.amount = java.math.BigDecimal.valueOf(newCents, 2).toPlainString();
            mr.item.date = day.toString();
            mr.item.category = selectedCat[0];
            mr.item.note = newNote;
            if (!editSplit.isEmpty()) itemSplits.put(mr, new LinkedHashSet<>(editSplit));
            dlg.dismiss();
            onSaved.run();
          } catch (Exception ex) {
            toast(
                t(
                    "กรุณาตรวจชื่อรายการ ยอดเงิน และวันที่",
                    "Please check title, amount, and date"));
          }
        });
    root.addView(bottomBar, -1, -2);

    dlg.setContentView(root);
    dlg.show();
  }

  boolean mutateExistingEntry(String groupId, String entryId, String newAmount, boolean voidEntry) {
    if (groupId == null || groupId.isEmpty() || "__slip__".equals(groupId)) return false;
    SharedPreferences gp = Groups.prefs(this, groupId);
    JSONObject target = null;
    String outRaw = gp.getString("out-" + entryId, "");
    if (!outRaw.isEmpty()) {
      try {
        target = new JSONObject(outRaw);
      } catch (Exception ignored) {
      }
    }
    if (target == null) {
      try {
        JSONArray cache = new JSONArray(gp.getString("cache", "[]"));
        for (int i = 0; i < cache.length(); i++) {
          JSONObject r = cache.getJSONObject(i);
          if (entryId.equals(r.optString("id"))) {
            target = r;
            break;
          }
        }
      } catch (Exception ignored) {
      }
    }
    if (target == null) return false;
    try {
      if (newAmount != null && !newAmount.isEmpty()) target.put("amount", newAmount);
      if (voidEntry) target.put("status", "void");
      target.put("change", UUID.randomUUID().toString());
      return gp.edit().putString("out-" + entryId, target.toString()).commit();
    } catch (Exception ex) {
      return false;
    }
  }
}
