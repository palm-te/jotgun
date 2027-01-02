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
  static final String MONTH_ALL = "ALL";
  static final String FILTER_NONE = "__NONE__";
  int entryFilter = 0, lastInboxCount = 0, entryLimit = 100, settingsCatTab = 0, monthSwipeAnimDir = 0;
  boolean overviewGroupScope = false;
  String selectedMonth = "",
      entryMonthFilter = "",
      entryCategoryFilter = "",
      entryMethodFilter = "",
      entryMemberFilter = "";

  static final int[] RING_COLORS = {0xff00897b, 0xff7e57c2, 0xffef6c00, 0xff1e88e5, 0xffd81b60};
  static final int[] BOTANICAL_RING = {0xff006b5b, 0xff3e9c8b, 0xffd98a4e, 0xff5b7ea6, 0xffb9c8c3};
  static final int[] CAT_PALETTE = {
    0xff00897b, 0xff7e57c2, 0xffd81b60, 0xff1e88e5, 0xffef6c00, 0xff00acc1, 0xff5c6bc0, 0xff6d7f78
  };

  static final class DonutRingView extends View {
    final long[] values;
    final int[] colors;
    final String centerMain, centerSub;
    final int subColor;
    final boolean compact;

    DonutRingView(Context c, long[] values, String centerMain, String centerSub) {
      this(c, values, RING_COLORS, centerMain, centerSub, 0xff55635d, false);
    }

    DonutRingView(
        Context c,
        long[] values,
        int[] colors,
        String centerMain,
        String centerSub,
        int subColor,
        boolean compact) {
      super(c);
      this.values = values;
      this.colors = colors != null && colors.length > 0 ? colors : RING_COLORS;
      this.centerMain = centerMain;
      this.centerSub = centerSub;
      this.subColor = subColor;
      this.compact = compact;
    }

    protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float d = getResources().getDisplayMetrics().density;
      float stroke = (compact ? 11.5f : 14f) * d;
      float pad = (compact ? 6f : 8f) * d;
      float size = Math.min(getWidth(), getHeight()) - stroke - pad;
      if (size <= 0) return;
      float left = (getWidth() - size) / 2f, top = (getHeight() - size) / 2f;
      RectF oval = new RectF(left, top, left + size, top + size);
      Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
      track.setStyle(Paint.Style.STROKE);
      track.setStrokeWidth(stroke);
      track.setColor(0xffedf3f0);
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
        float gap = nonZero > 1 ? (compact ? 10f : 6f) : 0f;
        for (int i = 0; i < values.length; i++) {
          if (values[i] <= 0) continue;
          float rawSweep = 360f * values[i] / sum;
          float sweep = Math.max(3f, rawSweep - gap);
          arc.setColor(colors[i % colors.length]);
          canvas.drawArc(oval, start + gap / 2f, sweep, false, arc);
          start += rawSweep;
        }
      }
      Paint mainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
      mainPaint.setColor(0xff141d1a);
      float mainSp =
          compact
              ? (centerMain.length() >= 10 ? 12.5f : centerMain.length() >= 8 ? 14f : 15.5f)
              : 21f;
      mainPaint.setTextSize(mainSp * d);
      mainPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
      mainPaint.setTextAlign(Paint.Align.CENTER);
      float cy = getHeight() / 2f;
      boolean hasSub = centerSub != null && !centerSub.isEmpty();
      canvas.drawText(centerMain, getWidth() / 2f, cy + (hasSub ? (compact ? 2 * d : 4 * d) : 5 * d), mainPaint);
      if (hasSub) {
        Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        subPaint.setColor(subColor);
        subPaint.setTextSize((compact ? 10.5f : 11.5f) * d);
        if (compact) subPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        subPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(centerSub, getWidth() / 2f, cy + (compact ? 17 * d : 23 * d), subPaint);
      }
    }
  }

  static final class SwipeLinearLayout extends LinearLayout {
    final int touchSlop;
    final float maxShift, triggerDist;
    final java.util.function.IntPredicate onSwipe;
    final Runnable onTap;
    float startRawX, startRawY;
    boolean locked;

    SwipeLinearLayout(Context c, java.util.function.IntPredicate onSwipe, Runnable onTap) {
      super(c);
      setOrientation(HORIZONTAL);
      setGravity(Gravity.CENTER_VERTICAL);
      float d = c.getResources().getDisplayMetrics().density;
      this.touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
      this.maxShift = 48 * d;
      this.triggerDist = 40 * d;
      this.onSwipe = onSwipe;
      this.onTap = onTap;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
      int act = ev.getActionMasked();
      if (act == MotionEvent.ACTION_DOWN) {
        startRawX = ev.getRawX();
        startRawY = ev.getRawY();
        locked = false;
        return false;
      } else if (act == MotionEvent.ACTION_MOVE) {
        float dx = ev.getRawX() - startRawX;
        float dy = ev.getRawY() - startRawY;
        if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
          locked = true;
          if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
          return true;
        }
        return false;
      } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
        locked = false;
        return false;
      }
      return false;
    }

    @Override
    public boolean performClick() {
      super.performClick();
      return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
      int act = ev.getActionMasked();
      if (act == MotionEvent.ACTION_DOWN) {
        startRawX = ev.getRawX();
        startRawY = ev.getRawY();
        locked = false;
        return true;
      } else if (act == MotionEvent.ACTION_MOVE) {
        float dx = ev.getRawX() - startRawX;
        float dy = ev.getRawY() - startRawY;
        if (!locked && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
          locked = true;
          if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (locked) {
          setTranslationX(Math.max(-maxShift, Math.min(maxShift, dx * 0.35f)));
          return true;
        }
        return true;
      } else if (act == MotionEvent.ACTION_UP) {
        float dx = ev.getRawX() - startRawX;
        float dy = ev.getRawY() - startRawY;
        if (locked) {
          locked = false;
          boolean changed = false;
          if (Math.abs(dx) > triggerDist) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (onSwipe != null) changed = onSwipe.test(dx > 0 ? -1 : 1);
          }
          if (!changed) animate().translationX(0f).setDuration(140).start();
          return true;
        }
        if (getTranslationX() != 0f) animate().translationX(0f).setDuration(140).start();
        if (Math.abs(dx) <= touchSlop && Math.abs(dy) <= touchSlop) {
          performClick();
          if (onTap != null) onTap.run();
        }
        return true;
      } else if (act == MotionEvent.ACTION_CANCEL) {
        locked = false;
        animate().translationX(0f).setDuration(120).start();
        return true;
      }
      return super.onTouchEvent(ev);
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

  String formatSplitDisplay(String split) {
    if (split == null || split.isEmpty()) return "";
    if (!Group.isCustomSplit(split)) return split.replace(",", " + ");
    StringBuilder sb = new StringBuilder();
    for (String raw : split.split(",")) {
      String p = raw.trim();
      int eq = p.lastIndexOf('=');
      if (sb.length() > 0) sb.append(" + ");
      if (eq > 0 && eq < p.length() - 1) {
        String nm = p.substring(0, eq).trim();
        String amt = p.substring(eq + 1).trim();
        if (amt.endsWith(".00")) amt = amt.substring(0, amt.length() - 3);
        sb.append(nm).append(" ฿").append(amt);
      } else {
        sb.append(p);
      }
    }
    return sb.toString();
  }

  String describe(JSONObject row) {
    String kind = row.optString("type");
    if ("opening".equals(kind))
      return t("ยอดยกมา • ", "Opening balance • ") + formatSplitDisplay(row.optString("split"));
    if ("transfer".equals(kind)) return t("โอนระหว่างบัญชี", "Own transfer");
    if ("income".equals(kind)) return t("รายรับ", "Income");
    return (kind.equals("settlement") ? t("คืนให้ ", "Paid back ") : "")
        + formatSplitDisplay(row.optString("split"));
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
            .setNegativeButton(t("ยกเลิก", "Cancel"), null)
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
                    "เชื่อม Personal Hub เพื่อสร้างหลายกลุ่ม เลือกโฟลเดอร์ Google Drive"
                        + " และแยกไฟล์ชีตได้จากในแอป",
                    "Connect Personal Hub to create multiple groups, choose Google Drive folders,"
                        + " and manage separate sheets in-app")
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
        field(
            l,
            t("วางลิงก์เชิญกลุ่ม หรือ ลิงก์ Personal Hub", "Paste group invite or Hub link"),
            "");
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
            resetViewFilters();
            render();
            sync();
          });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
      lp.setMargins(0, dp(3), 0, dp(5));
      l.addView(item, lp);
    }
    button(
        l,
        t("＋ สร้างกลุ่ม", "＋ New group"),
        () -> {
          if (dlgRef[0] != null) dlgRef[0].dismiss();
          if (Groups.hasHub(this)) createGroupDialog();
          else setupHubWizard();
        });
    tonalButton(
        l,
        t("วางลิงก์", "Paste link"),
        () -> {
          if (dlgRef[0] != null) dlgRef[0].dismiss();
          paste();
        });
    ScrollView sv = new ScrollView(this);
    sv.addView(l);
    dlgRef[0] =
        new AlertDialog.Builder(this)
            .setTitle(t("สลับกลุ่ม", "Switch group"))
            .setView(sv)
            .setNegativeButton(t("ปิด", "Close"), null)
            .show();
  }

  void setupHubWizard() {
    LinearLayout l = col();
    muted(
        l,
        t(
            "ตั้งค่า Personal Hub แค่ครั้งเดียว หลังจากนั้นสร้างได้หลายกลุ่ม เลือกโฟลเดอร์ Google"
                + " Drive เก็บชีตแยกไฟล์ และปิดรอบขึ้นชีตใหม่ได้จากในแอปเลย:\n\n"
                + "1. เปิด script.google.com วาง backend/Code.gs รุ่นล่าสุดแล้วบันทึก\n"
                + "2. กด Deploy → New deployment → Web app (Execute as Me / Anyone)\n"
                + "3. เลือกฟังก์ชัน setupHub แล้วกด Run (ระบบจะส่งลิงก์เข้า Gmail ของคุณ)\n"
                + "4. แตะลิงก์ในอีเมล หรือคัดลอกมาวางด้านล่าง",
            "Set up Personal Hub once to create unlimited groups, choose Google Drive folders, and"
                + " roll over sheets from the app:\n\n"
                + "1. Open script.google.com, paste the latest backend/Code.gs and Save\n"
                + "2. Deploy → New deployment → Web app (Execute as Me / Anyone)\n"
                + "3. Run function setupHub (sends a one-time link to your Gmail)\n"
                + "4. Tap the email link or paste it below"),
        13);
    button(
        l,
        t("เปิด Apps Script", "Open Apps Script"),
        () ->
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://script.google.com/"))));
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
                    field(
                        l,
                        t("ชื่อกลุ่ม (จะเป็นชื่อไฟล์ Google Sheets)", "Group name (Sheet title)"),
                        "");
                gName.setHint(t("เช่น ค่าบ้าน, ทริปญี่ปุ่น", "e.g. Home, Japan Trip"));
                EditText ownerName =
                    field(l, t("ชื่อของคุณในกลุ่มนี้", "Your name in this group"), member());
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
                            gName.setError(
                                t(
                                    "กรอกชื่อกลุ่มไม่เกิน 60 ตัว",
                                    "Enter group name (max 60 chars)"));
                            return;
                          }
                          if (!on.matches("[\\p{L}\\p{M}][\\p{L}\\p{M}\\p{N} ._-]{0,29}")) {
                            ownerName.setError(
                                t(
                                    "ขึ้นต้นด้วยตัวอักษร ไม่เกิน 30 ตัว",
                                    "Start with a letter, up to 30 chars"));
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
            "ระบบจะเก็บชีตเดิมเป็น Archive ในโฟลเดอร์เดิม สร้างไฟล์ Google Sheets ใหม่ (รองรับ"
                + " 5,000 รายการ) แชร์ให้สมาชิกเดิมครบทุกคน และสลับชีตให้แอปของทุกคนอัตโนมัติ",
            "Archives the current sheet in the same folder, creates a fresh 5,000-row sheet shared"
                + " with all members, and auto-switches everyone's app."),
        13);
    String curName = Groups.active(this).name;
    EditText nextName = field(l, t("ชื่อชีตใหม่", "New sheet name"), curName);
    CheckBox carry = new CheckBox(this);
    carry.setText(t("ยกยอดค้างที่ยังไม่เคลียร์ไปชีตใหม่ด้วย", "Carry forward unsettled balances"));
    carry.setChecked(true);
    l.addView(carry);
    new AlertDialog.Builder(this)
        .setTitle(t("ขึ้นชีตใหม่", "New sheet"))
        .setView(l)
        .setPositiveButton(
            t("ขึ้นชีตใหม่เลย", "Roll over now"),
            (d, w) -> {
              String nn = str(nextName).isEmpty() ? curName : str(nextName);
              boolean cf = carry.isChecked();
              SharedPreferences prefs = p;
              if (Sync.hasPending(prefs)) {
                toast(t("ซิงก์และแก้ข้อขัดแย้งก่อน", "Sync and resolve pending changes first"));
                return;
              }
              task(
                  () -> {
                    JSONObject preview =
                        Sync.send(prefs, new JSONObject().put("action", "previewRollover"));
                    if (!preview.optBoolean("ok"))
                      return t(
                          "ตรวจแถวผิดปกติหรืออัปเดต Code.gs",
                          "Check invalid rows or update Code.gs");
                    StringBuilder info =
                        new StringBuilder(t("จำนวนรายการ ", "Entries ") + preview.getInt("count"));
                    JSONArray transfers = preview.getJSONArray("transfers");
                    for (int i = 0; i < transfers.length(); i++) {
                      JSONObject tr = transfers.getJSONObject(i);
                      info.append("\n")
                          .append(
                              tr.getString("from")
                                  + " → "
                                  + tr.getString("to")
                                  + " ฿"
                                  + tr.getString("amount"));
                    }
                    info.append(
                        cf
                            ? t("\nยกยอดค้างไปด้วย", "\nCarry balances")
                            : t("\nไม่ยกยอด", "\nDo not carry balances"));
                    String revision = preview.getString("revision");
                    runOnUiThread(
                        () -> {
                          if (!isFinishing() && !isDestroyed() && p == prefs)
                            new AlertDialog.Builder(this)
                                .setTitle(t("ตรวจยอดก่อนปิดรอบ", "Review closing balances"))
                                .setMessage(info)
                                .setNegativeButton(t("กลับ", "Back"), null)
                                .setPositiveButton(
                                    t("ยืนยัน", "Confirm"),
                                    (x, y) -> task(() -> Sync.rollover(prefs, nn, cf, revision)))
                                .show();
                        });
                    return t("ตรวจยอดก่อนยืนยัน", "Review before confirming");
                  });
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void recoverSheetDialog() {
    int localCount = 0;
    try {
      Set<String> ids = new HashSet<>();
      JSONArray cache = new JSONArray(p.getString("cache", "[]"));
      for (int i = 0; i < cache.length(); i++) {
        String rid = cache.getJSONObject(i).optString("id");
        if (!rid.isEmpty()) ids.add(rid);
      }
      for (String k : p.getAll().keySet()) {
        if (k.startsWith("out-")) {
          String rid = new JSONObject(p.getString(k, "")).optString("id");
          if (!rid.isEmpty()) ids.add(rid);
        }
      }
      localCount = ids.size();
    } catch (Exception ignored) {
    }
    LinearLayout l = col();
    muted(
        l,
        t(
            "ใช้เมื่อไฟล์ Google Sheets เดิมค้างหรือเปิดไม่ได้ (503)\n\n"
                + "ระบบจะสร้างชีตใหม่สะอาด (5,000 แถว ไม่มีแท็บ Calc) แชร์ให้สมาชิกเดิมครบทุกคน"
                + " อัปโหลดข้อมูลทั้งหมดที่มีในเครื่องนี้ ("
                + localCount
                + " รายการ) ขึ้นชีตใหม่"
                + " และสลับให้สมาชิกทุกคนซิงก์ต่อได้ทันทีโดยไม่ต้องส่งลิงก์เชิญใหม่",
            "Use if the current Google Sheet is stuck or fails to open (503).\n\n"
                + "Creates a clean 5,000-row sheet (no Calc tab) shared with all existing members,"
                + " uploads all "
                + localCount
                + " local records from this device, and auto-switches everyone without"
                + " re-inviting."),
        13);
    String curName = Groups.active(this).name;
    EditText nextName = field(l, t("ชื่อชีตใหม่", "New sheet name"), curName);
    muted(
        l,
        t(
            "หมายเหตุ: ต้องอัปเดตและ Deploy ไฟล์ Code.gs รุ่น 0.10.2+ ก่อนกดกู้ชีต",
            "Note: Requires deploying Code.gs v0.10.2+ first."),
        12);
    new AlertDialog.Builder(this)
        .setTitle(t("🛠 กู้ชีตใหม่จากข้อมูลในเครื่อง", "🛠 Recover sheet from device"))
        .setView(l)
        .setPositiveButton(
            t("กู้ชีตใหม่เลย", "Recover now"),
            (d, w) -> {
              String nn = str(nextName).isEmpty() ? curName : str(nextName);
              if (syncing) {
                toast(t("กำลังซิงก์", "Syncing"));
                return;
              }
              SharedPreferences prefs = p;
              LinearLayout content = col();
              TextView count = line(content, t("ตรวจสำเนาในเครื่อง", "Checking local backup"), 15);
              ProgressBar bar =
                  new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
              content.addView(bar, -1, dp(16));
              AlertDialog progress =
                  new AlertDialog.Builder(this)
                      .setTitle(t("กำลังกู้ข้อมูล", "Restoring"))
                      .setView(content)
                      .setCancelable(false)
                      .show();
              task(
                  () -> {
                    try {
                      return Sync.recoverSheet(
                          prefs,
                          nn,
                          (n, total) ->
                              runOnUiThread(
                                  () -> {
                                    count.setText(n + " / " + total);
                                    bar.setMax(total);
                                    bar.setProgress(n);
                                  }));
                    } finally {
                      runOnUiThread(progress::dismiss);
                    }
                  });
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void migrateLegacyDialog() {
    LinearLayout l = col();
    muted(
        l,
        t(
            "ย้ายกลุ่มเดิมเข้าสู่ Personal Hub โดยใช้ไฟล์ Google Sheets เดิม"
                + " ข้อมูลและหมวดหมู่เดิมอยู่ครบ 100%"
                + " สมาชิกทุกคนใช้งานต่อได้ทันทีโดยไม่ต้องส่งลิงก์เชิญใหม่\n\n"
                + "ปลดล็อก: ขึ้นชีตใหม่เมื่อใกล้เต็ม 5,000 แถว, สร้างหลายกลุ่ม และเลือกโฟลเดอร์"
                + " Google Drive",
            "Moves this legacy group into Personal Hub using your exact same Google Sheet. All data"
                + " and categories stay intact, and members continue syncing automatically with no"
                + " re-invite needed.\n\n"
                + "Unlocks: in-app sheet rollover at 5,000 rows, multiple groups, and Drive folder"
                + " selection."),
        13);
    String curName = Groups.active(this).name;
    EditText nameField = field(l, t("ชื่อกลุ่ม", "Group name"), curName);
    muted(
        l,
        t(
            "หมายเหตุ: ต้องอัปเดตและ Deploy ไฟล์ Code.gs รุ่นล่าสุด (0.5.9+) ก่อนกดย้าย",
            "Note: Requires deploying the latest Code.gs (0.5.9+) first."),
        12);
    new AlertDialog.Builder(this)
        .setTitle(t("ย้ายเข้า Personal Hub", "Move to Personal Hub"))
        .setView(l)
        .setPositiveButton(
            t("ย้ายเลย", "Move now"),
            (d, w) -> {
              String nn = str(nameField).isEmpty() ? curName : str(nameField);
              task(() -> Sync.migrateLegacyToHub(this, p, nn));
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void renameGroupDialog() {
    LinearLayout l = col();
    muted(
        l,
        t(
            "ชื่อกลุ่มใหม่จะซิงก์ไปแสดงบนเครื่องสมาชิกทุกคนในกลุ่มอัตโนมัติ",
            "The new group name will sync to all group members automatically."),
        13);
    String curName = Groups.active(this).name;
    EditText nameField = field(l, t("ชื่อกลุ่มใหม่", "New group name"), curName);
    CheckBox renameFile = new CheckBox(this);
    renameFile.setText(
        t("เปลี่ยนชื่อไฟล์ Google Sheets ตามด้วย", "Also rename Google Sheets file"));
    renameFile.setChecked(true);
    l.addView(renameFile);
    new AlertDialog.Builder(this)
        .setTitle(t("เปลี่ยนชื่อกลุ่ม", "Rename group"))
        .setView(l)
        .setPositiveButton(
            t("บันทึก", "Save"),
            (d, w) -> {
              String nn = str(nameField);
              if (nn.isEmpty()) {
                toast(t("กรุณากรอกชื่อกลุ่ม", "Please enter a group name"));
                return;
              }
              boolean alsoSheet = renameFile.isChecked();
              task(() -> Sync.renameGroup(this, p, nn, alsoSheet));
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
        .setTitle(t("แก้ไขชื่อ", "Edit names"))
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
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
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
        .setNegativeButton(t("ปิด", "Close"), null)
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

  void setStartIcon(TextView tv, int resId, int tintColor, int sizeDp) {
    android.graphics.drawable.Drawable d = getDrawable(resId);
    if (d == null) return;
    d = d.mutate();
    d.setTint(tintColor);
    int px = dp(sizeDp);
    d.setBounds(0, 0, px, px);
    tv.setCompoundDrawablesRelative(d, null, null, null);
    tv.setCompoundDrawablePadding(dp(5));
    tv.setGravity(Gravity.CENTER_VERTICAL);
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
            conflictOnly = false;
            render();
            scroll.scrollTo(0, 0);
          });
      nav.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
    }
    updateNavLabels();
    setContentView(root);
    handleIncomingIntent(getIntent());
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    if (intent == null) return;
    setIntent(intent);
    handleIncomingIntent(intent);
  }

  void handleIncomingIntent(Intent intent) {
    if (intent == null) return;
    String action = intent.getAction();
    if (Intent.ACTION_VIEW.equals(action)) {
      Uri uri = intent.getData();
      String mime = intent.getType();
      intent.setData(null);
      intent.setAction(null);
      if (uri != null
          && ("content".equals(uri.getScheme()) || "file".equals(uri.getScheme()))
          && isPdfUri(uri, mime)) {
        tab = 1;
        render();
        importPdf(uri);
      } else {
        accept(uri);
      }
      return;
    }
    if (Intent.ACTION_SEND.equals(action)) {
      Uri u = intent.getParcelableExtra(Intent.EXTRA_STREAM);
      if (u == null && intent.getClipData() != null && intent.getClipData().getItemCount() > 0) {
        u = intent.getClipData().getItemAt(0).getUri();
      }
      String mime = intent.getType();
      intent.removeExtra(Intent.EXTRA_STREAM);
      intent.setAction(null);
      if (u != null && ("content".equals(u.getScheme()) || "file".equals(u.getScheme()))) {
        tab = 1;
        render();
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
    for (Groups.Entry entry : Groups.list(this))
      if (!entry.isLocal) RetryJob.schedule(this, entry.id, Groups.prefs(this, entry.id));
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
    if (!p.contains("url")) return;
    String group = Groups.activeId(this);
    SharedPreferences prefs = p;
    RetryJob.schedule(this, group, prefs);
    if (syncing) return;
    syncing = true;
    network.execute(
        () -> {
          try {
            String result = Sync.run(prefs);
            if (p == prefs) status = result;
            String remoteName = prefs.getString("groupName", "");
            if (!remoteName.isEmpty())
              Groups.updateName(getApplicationContext(), group, remoteName);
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

  File pendingReceiptFile;
  Runnable pendingReceiptDismiss;

  void launchReceiptCamera(Runnable onCapturedDismiss) {
    try {
      File out = ReceiptProvider.prepareCaptureFile(this);
      Uri outUri = ReceiptProvider.uriForFile(this, out);
      Intent intent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
      intent.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, outUri);
      intent.addFlags(
          Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
      List<android.content.pm.ResolveInfo> handlers =
          getPackageManager()
              .queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
      if (handlers == null || handlers.isEmpty()) {
        toast(t("ไม่พบแอปกล้องในเครื่อง", "No camera app available"));
        return;
      }
      for (android.content.pm.ResolveInfo ri : handlers) {
        grantUriPermission(
            ri.activityInfo.packageName,
            outUri,
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
      }
      pendingReceiptFile = out;
      pendingReceiptDismiss = onCapturedDismiss;
      startActivityForResult(intent, 6);
    } catch (Exception ex) {
      toast(t("เปิดกล้องไม่สำเร็จ", "Unable to open camera"));
    }
  }

  void processCapturedReceipt(File capFile) {
    if (capFile == null || !capFile.exists() || capFile.length() == 0) {
      toast(t("ไม่พบรูปที่ถ่าย กรุณาลองใหม่", "No photo captured, please try again"));
      return;
    }
    boolean useAi = Gemini.isEnabled(this);
    AlertDialog prog =
        new AlertDialog.Builder(this)
            .setTitle(
                useAi
                    ? t("📷 กำลังอ่านใบเสร็จด้วย AI...", "📷 Reading receipt with AI...")
                    : t("📷 กำลังประมวลผลใบเสร็จ...", "📷 Processing receipt..."))
            .setMessage(
                useAi
                    ? t(
                        "กำลังดึงยอดรวม ร้านค้า วิธีจ่าย และรายการอาหาร",
                        "Extracting total, merchant, payment method, and line items")
                    : t(
                        "กำลังบันทึกรูปใบเสร็จ (เปิด Gemini AI ในตั้งค่าเพื่ออ่านรายการอัตโนมัติ)",
                        "Saving receipt photo (enable Gemini AI in Settings for auto line-item"
                            + " extraction)"))
            .setCancelable(false)
            .show();
    List<String> catsSnapshot = categories();
    network.execute(
        () -> {
          String photoId = "photo-rcpt-" + UUID.randomUUID().toString().substring(0, 12);
          JSONObject parsed = new JSONObject();
          boolean aiOk = false;
          String aiErr = "";
          try {
            Uri capUri = ReceiptProvider.uriForFile(getApplicationContext(), capFile);
            Bitmap bmp = Photos.decode(getApplicationContext(), capUri, 1600);
            try {
              // Save a normalized JPEG copy under app filesDir so preview & zoom work permanently.
              File dest = new File(getFilesDir(), photoId + ".jpg");
              try (FileOutputStream fos = new FileOutputStream(dest)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, fos);
              }
              if (useAi) {
                try {
                  parsed = Gemini.parseReceipt(getApplicationContext(), bmp, catsSnapshot);
                  aiOk = true;
                } catch (Exception ex) {
                  aiErr = ex.getMessage() == null ? "" : ex.getMessage();
                }
              }
            } finally {
              bmp.recycle();
            }
          } catch (Exception ex) {
            aiErr = ex.getMessage() == null ? "" : ex.getMessage();
          } finally {
            capFile.delete();
          }
          try {
            parsed.put("photo", photoId);
            parsed.put("receipt", true);
            parsed.put("source", "App");
            if (parsed.optString("date").isEmpty()) parsed.put("date", LocalDate.now().toString());
            slips.edit().putString(photoId, parsed.toString()).apply();
          } catch (Exception ignored) {
          }
          JSONObject finalParsed = parsed;
          boolean finalAiOk = aiOk;
          String finalErr = aiErr;
          runOnUiThread(
              () -> {
                if (prog.isShowing()) prog.dismiss();
                render();
                if (finalAiOk) {
                  int itemCnt =
                      finalParsed.optJSONArray("items") == null
                          ? 0
                          : finalParsed.optJSONArray("items").length();
                  toast(
                      itemCnt > 0
                          ? t(
                              "✨ AI อ่านใบเสร็จแล้ว (" + itemCnt + " รายการย่อย)",
                              "✨ AI parsed receipt (" + itemCnt + " line items)")
                          : t("✨ AI อ่านใบเสร็จเรียบร้อย", "✨ AI parsed receipt"));
                } else if (useAi && !finalErr.isEmpty()) {
                  toast(t("เรียก AI ไม่สำเร็จ กรอกข้อมูลเองได้เลย", "AI failed; fill in manually"));
                }
                edit(finalParsed);
              });
        });
  }

  protected void onActivityResult(int r, int code, Intent i) {
    super.onActivityResult(r, code, i);
    if (r == 6) {
      File cap = pendingReceiptFile;
      Runnable dismissPrev = pendingReceiptDismiss;
      pendingReceiptFile = null;
      pendingReceiptDismiss = null;
      if (code == RESULT_OK && cap != null && cap.exists() && cap.length() > 0) {
        if (dismissPrev != null) dismissPrev.run();
        processCapturedReceipt(cap);
      } else if (cap != null) {
        cap.delete();
      }
      return;
    }
    if (code != RESULT_OK || i == null || i.getData() == null) return;
    if (r == 1) scan(i.getData());
    else if (r == 3) importPdf(i.getData());
    else if (r == 4) writeBackupFile(i.getData(), false);
    else if (r == 5) writeBackupFile(i.getData(), true);
  }

  private static String csvCell(String s) {
    String v = s == null ? "" : s;
    if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r"))
      return "\"" + v.replace("\"", "\"\"") + "\"";
    return v;
  }

  void exportBackupDialog() {
    String gName = Groups.active(this).name;
    String safeName = gName.replaceAll("[^\\p{L}\\p{N}_-]+", "_");
    if (safeName.isEmpty()) safeName = "JotGun";
    String today = LocalDate.now().toString();
    String[] opts = {
      t(
          "📊 ส่งออกเป็น CSV (เปิดใน Excel / Google Sheets)",
          "📊 Export as CSV (Excel / Google Sheets)"),
      t("📦 ส่งออกเป็น JSON (ข้อมูลสำรองครบถ้วน)", "📦 Export as JSON (Full backup snapshot)")
    };
    String finalSafe = safeName;
    new AlertDialog.Builder(this)
        .setTitle(t("📤 ส่งออกไฟล์สำรอง • ", "📤 Export backup • ") + gName)
        .setItems(
            opts,
            (d, which) -> {
              boolean asJson = which == 1;
              Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
              intent.addCategory(Intent.CATEGORY_OPENABLE);
              intent.setType(asJson ? "application/json" : "text/csv");
              intent.putExtra(
                  Intent.EXTRA_TITLE,
                  "JotGun-" + finalSafe + "-" + today + (asJson ? ".json" : ".csv"));
              startActivityForResult(intent, asJson ? 5 : 4);
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void writeBackupFile(Uri uri, boolean asJson) {
    try {
      Map<String, JSONObject> all = new LinkedHashMap<>();
      JSONArray cache = new JSONArray(p.getString("cache", "[]"));
      for (int i = 0; i < cache.length(); i++) {
        JSONObject r = cache.getJSONObject(i);
        String rid = r.optString("id");
        if (!rid.isEmpty()) all.put(rid, r);
      }
      for (String k : p.getAll().keySet()) {
        if (k.startsWith("out-")) {
          JSONObject r = new JSONObject(p.getString(k, ""));
          String rid = r.optString("id");
          if (!rid.isEmpty()) all.put(rid, r);
        }
      }
      List<JSONObject> rows = new ArrayList<>(all.values());
      rows.sort((a, b) -> b.optString("date").compareTo(a.optString("date")));

      byte[] payload;
      if (asJson) {
        JSONObject snap = new JSONObject();
        snap.put("app", "JotGun");
        snap.put("exported_at", Instant.now().toString());
        snap.put("group", Groups.active(this).name);
        snap.put("members", new JSONArray(Arrays.asList(names())));
        snap.put("categories", new JSONArray(categories()));
        snap.put("income_categories", new JSONArray(incomeCategories()));
        JSONArray recArr = new JSONArray();
        for (JSONObject r : rows) recArr.put(r);
        snap.put("records", recArr);
        payload = snap.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8);
      } else {
        String[] cols = {
          "id", "date", "type", "description", "amount", "paid_by", "split",
          "category", "note", "status", "updated_at", "payment_method", "bank", "source"
        };
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // UTF-8 BOM for Thai compatibility in Excel
        sb.append(String.join(",", cols)).append("\r\n");
        for (JSONObject r : rows) {
          for (int c = 0; c < cols.length; c++) {
            if (c > 0) sb.append(',');
            sb.append(csvCell(r.optString(cols[c], "")));
          }
          sb.append("\r\n");
        }
        payload = sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
      }
      try (OutputStream out = getContentResolver().openOutputStream(uri)) {
        if (out == null) throw new IOException("Cannot open output stream");
        out.write(payload);
      }
      toast(
          t(
              "✓ ส่งออก " + rows.size() + " รายการเรียบร้อย (" + (asJson ? "JSON" : "CSV") + ")",
              "✓ Exported " + rows.size() + " records (" + (asJson ? "JSON" : "CSV") + ")"));
    } catch (Exception ex) {
      toast(t("ส่งออกไฟล์สำรองไม่สำเร็จ", "Failed to export backup"));
    }
  }

  String baht(long n) {
    return String.format(Locale.US, "฿%,.2f", java.math.BigDecimal.valueOf(n, 2));
  }

  boolean conflictOnly = false;

  void resetViewFilters() {
    conflictOnly = false;
    selectedMonth = "";
    entryMonthFilter = "";
    entryCategoryFilter = "";
    entryMethodFilter = "";
    entryMemberFilter = "";
    entryFilter = 0;
    entryLimit = 100;
  }

  String activeMonth() {
    return selectedMonth.isEmpty() ? YearMonth.now().toString() : selectedMonth;
  }

  static final String[] MONTHS_TH = {
    "ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.",
    "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค."
  };
  static final String[] MONTHS_EN = {
    "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
  };

  String monthLabel(String ym) {
    if (MONTH_ALL.equals(ym)) return t("ทั้งหมด", "All time");
    try {
      YearMonth parsed = YearMonth.parse(ym);
      int idx = parsed.getMonthValue() - 1;
      return (I18n.en ? MONTHS_EN[idx] : MONTHS_TH[idx]) + " " + parsed.getYear();
    } catch (Exception ignored) {
      return ym;
    }
  }

  String monthShortLabel(String ym) {
    if (MONTH_ALL.equals(ym)) return t("รวม", "All");
    try {
      YearMonth parsed = YearMonth.parse(ym);
      int idx = parsed.getMonthValue() - 1;
      return I18n.en ? MONTHS_EN[idx] : MONTHS_TH[idx];
    } catch (Exception ignored) {
      return ym;
    }
  }

  String shortAmount(long centsVal) {
    double val = centsVal / 100.0;
    if (val >= 1_000_000)
      return String.format(Locale.US, "%.1fM", val / 1_000_000.0).replace(".0M", "M");
    if (val >= 1_000) return String.format(Locale.US, "%.1fk", val / 1_000.0).replace(".0k", "k");
    return String.valueOf(Math.round(val));
  }

  List<String> availableMonths(List<JSONObject> rows) {
    TreeSet<String> set = new TreeSet<>(Collections.reverseOrder());
    set.add(YearMonth.now().toString());
    for (JSONObject r : rows) {
      if ("void".equals(r.optString("status"))) continue;
      String kind = r.optString("type");
      if (!"expense".equals(kind) && !"income".equals(kind)) continue;
      String d = r.optString("date");
      if (d.length() >= 7 && d.charAt(4) == '-') {
        String ym = d.substring(0, 7);
        try {
          YearMonth.parse(ym);
          set.add(ym);
        } catch (Exception ignored) {
        }
      }
    }
    return new ArrayList<>(set);
  }

  int methodColor(String method) {
    if ("บัตรเครดิต".equals(method)) return 0xff7e57c2;
    if ("โอนเงิน".equals(method)) return 0xff00897b;
    if ("เงินสด".equals(method)) return 0xffef6c00;
    if ("กระเป๋าเงินดิจิทัล".equals(method)) return 0xff1e88e5;
    if ("บัตรเดบิต".equals(method)) return 0xff00acc1;
    return 0xff6b7b75;
  }

  int methodBg(String method) {
    if ("บัตรเครดิต".equals(method)) return 0xffefe8fb;
    if ("โอนเงิน".equals(method)) return 0xffe6f4ef;
    if ("เงินสด".equals(method)) return 0xfffff3e0;
    if ("กระเป๋าเงินดิจิทัล".equals(method)) return 0xffe7f2fc;
    if ("บัตรเดบิต".equals(method)) return 0xffe0f7fa;
    return 0xffeef3f1;
  }

  String methodIcon(String method) {
    if ("บัตรเครดิต".equals(method) || "บัตรเดบิต".equals(method)) return "💳";
    if ("โอนเงิน".equals(method)) return "🏦";
    if ("เงินสด".equals(method)) return "💵";
    if ("กระเป๋าเงินดิจิทัล".equals(method)) return "📱";
    return "•••";
  }

  void openMonthPicker(
      List<JSONObject> rows, String scope, java.util.function.Consumer<String> onPick) {
    List<String> months = availableMonths(rows);
    months.add(MONTH_ALL);
    String curM = activeMonth();
    String nowYm = YearMonth.now().toString();
    Map<String, Long> totals = new HashMap<>();
    Map<String, Set<String>> catSets = new HashMap<>();
    long allTot = 0;
    Set<String> allCats = new HashSet<>();
    for (JSONObject r : rows) {
      if ("void".equals(r.optString("status"))) continue;
      if (!"expense".equals(r.optString("type"))) continue;
      long amt;
      try {
        amt = cents(r.optString("amount", "0"));
      } catch (Exception ignored) {
        continue;
      }
      long part = Group.shareOf(amt, r.optString("split"), scope);
      if (part <= 0) continue;
      String d = r.optString("date");
      String ym = d.length() >= 7 ? d.substring(0, 7) : "";
      String cKey = r.optString("category").trim();
      if (cKey.isEmpty()) cKey = FILTER_NONE;
      allTot += part;
      allCats.add(cKey);
      if (!ym.isEmpty()) {
        totals.put(ym, totals.getOrDefault(ym, 0L) + part);
        catSets.computeIfAbsent(ym, k -> new HashSet<>()).add(cKey);
      }
    }
    totals.put(MONTH_ALL, allTot);
    catSets.put(MONTH_ALL, allCats);

    LinearLayout l = col();
    AlertDialog[] dlgRef = {null};
    for (String ym : months) {
      boolean on = ym.equals(curM);
      LinearLayout item = row();
      item.setPadding(dp(14), dp(11), dp(14), dp(11));
      style(item, on ? 0xffe6f4ef : 0xfff7faf8, 18, on ? 0xff006b5b : 0xffe3ece8);
      LinearLayout leftCol = new LinearLayout(this);
      leftCol.setOrientation(LinearLayout.VERTICAL);
      TextView title = new TextView(this);
      String lbl = monthLabel(ym) + (ym.equals(nowYm) ? t(" • เดือนนี้", " • Now") : "");
      title.setText(lbl);
      title.setTextSize(14.5f);
      title.setTextColor(on ? 0xff005144 : 0xff141d1a);
      title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      leftCol.addView(title, -2, -2);
      TextView sub = new TextView(this);
      int cCnt = catSets.containsKey(ym) ? catSets.get(ym).size() : 0;
      sub.setText(
          MONTH_ALL.equals(ym)
              ? t("รวมทุกเดือน", "All months combined")
              : cCnt + t(" หมวด", " categories"));
      sub.setTextSize(12);
      sub.setTextColor(0xff55635d);
      leftCol.addView(sub, -2, -2);
      item.addView(leftCol, new LinearLayout.LayoutParams(0, -2, 1));

      TextView amtTv = new TextView(this);
      amtTv.setText(baht(totals.getOrDefault(ym, 0L)) + (on ? "  ✓" : ""));
      amtTv.setTextSize(14);
      amtTv.setTextColor(on ? 0xff006b5b : 0xff141d1a);
      amtTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      item.addView(amtTv, -2, -2);

      item.setOnClickListener(
          v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            onPick.accept(ym);
          });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
      lp.setMargins(0, dp(3), 0, dp(5));
      l.addView(item, lp);
    }
    ScrollView sv = new ScrollView(this);
    sv.addView(l);
    dlgRef[0] =
        new AlertDialog.Builder(this)
            .setTitle(t("เลือกเดือน", "Select month"))
            .setView(sv)
            .setNegativeButton(t("ปิด", "Close"), null)
            .show();
  }

  List<JSONObject> loadRows() {
    List<JSONObject> out = new ArrayList<>();
    try {
      out.addAll(new LedgerRepository(p).visible());
    } catch (JSONException ignored) {
    }
    out.sort((a, b) -> b.optString("date").compareTo(a.optString("date")));
    return out;
  }

  void openFilteredEntries(
      String month, String catFilter, String methodFilter, String scope, Runnable onChanged) {
    openFilteredEntries(month, catFilter, methodFilter, scope, "expense", onChanged);
  }

  void openFilteredEntries(
      String month,
      String catFilter,
      String methodFilter,
      String scope,
      String entryType,
      Runnable onChanged) {
    boolean isInc = "income".equals(entryType);
    Dialog dlg = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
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

    String titleText =
        !catFilter.isEmpty()
            ? (FILTER_NONE.equals(catFilter) ? t("ไม่ระบุหมวด", "No category") : catFilter)
            : (FILTER_NONE.equals(methodFilter)
                ? (isInc ? t("ไม่ระบุช่องทาง", "No channel") : t("ไม่ระบุวิธีจ่าย", "No method"))
                : methodLabel(methodFilter));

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
    hTitle.setText(titleText);
    hTitle.setTextSize(17);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(this);
    hSub.setTextSize(12);
    hSub.setTextColor(0xff55635d);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));

    TextView totalBadge =
        badge(
            topBar,
            "",
            isInc ? 0xffe6f5ee : 0xffe6f4ef,
            isInc ? 0xff0f8a5f : 0xff006b5b);
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(this);
    LinearLayout listBody = new LinearLayout(this);
    listBody.setOrientation(LinearLayout.VERTICAL);
    listBody.setPadding(dp(14), dp(4), dp(14), dp(20));
    sv.addView(listBody);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    Runnable[] rebuildList = {null};
    rebuildList[0] =
        () -> {
          listBody.removeAllViews();
          List<JSONObject> latest = loadRows();
          List<JSONObject> matched = new ArrayList<>();
          long totalShare = 0;
          for (JSONObject r : latest) {
            if ("void".equals(r.optString("status"))) continue;
            if (!entryType.equals(r.optString("type"))) continue;
            if (!MONTH_ALL.equals(month) && !r.optString("date").startsWith(month)) continue;
            if (!catFilter.isEmpty()) {
              String cv = r.optString("category").trim();
              if (FILTER_NONE.equals(catFilter) ? !cv.isEmpty() : !catFilter.equals(cv)) continue;
            }
            if (!methodFilter.isEmpty()) {
              String mv = r.optString("payment_method").trim();
              if (FILTER_NONE.equals(methodFilter) ? !mv.isEmpty() : !methodFilter.equals(mv))
                continue;
            }
            long fullAmt;
            try {
              fullAmt = cents(r.optString("amount", "0"));
            } catch (Exception ignored) {
              continue;
            }
            long share =
                isInc
                    ? Group.incomeOf(fullAmt, r.optString("paid_by"), scope)
                    : Group.shareOf(fullAmt, r.optString("split"), scope);
            if (share <= 0) continue;
            matched.add(r);
            totalShare += share;
          }

          List<String> subParts = new ArrayList<>();
          subParts.add(monthLabel(month));
          if (scope != null && !scope.isEmpty()) subParts.add(scope);
          subParts.add(matched.size() + t(" รายการ", " entries"));
          hSub.setText(String.join(" • ", subParts));
          totalBadge.setText((isInc ? "+" : "") + baht(totalShare));

          if (matched.isEmpty()) {
            LinearLayout empty = sheetCard(listBody);
            TextView emptyTv =
                muted(empty, t("ไม่มีรายการในกลุ่มนี้แล้ว", "No entries left here"), 13.5f);
            emptyTv.setGravity(Gravity.CENTER);
            return;
          }

          for (JSONObject r : matched) {
            String id = r.optString("id");
            long fullAmt = 0;
            try {
              fullAmt = cents(r.optString("amount", "0"));
            } catch (Exception ignored) {
            }
            long shareAmt =
                isInc
                    ? Group.incomeOf(fullAmt, r.optString("paid_by"), scope)
                    : Group.shareOf(fullAmt, r.optString("split"), scope);
            boolean showSplitSub = !isInc && scope != null && !scope.isEmpty() && shareAmt != fullAmt;

            LinearLayout c = sheetCard(listBody);
            LinearLayout top = row();
            TextView desc = new TextView(this);
            desc.setText(r.optString("description"));
            desc.setTextSize(15.5f);
            desc.setTextColor(0xff141d1a);
            desc.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            top.addView(desc, new LinearLayout.LayoutParams(0, -2, 1));

            LinearLayout amtCol = new LinearLayout(this);
            amtCol.setOrientation(LinearLayout.VERTICAL);
            amtCol.setGravity(Gravity.END);
            TextView amt = new TextView(this);
            amt.setText((isInc ? "+" : "") + baht(shareAmt));
            amt.setTextSize(15.5f);
            amt.setTextColor(isInc ? 0xff0f8a5f : 0xff141d1a);
            amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            amtCol.addView(amt, -2, -2);
            if (showSplitSub) {
              TextView fullTv = new TextView(this);
              fullTv.setText(t("จาก " + baht(fullAmt), "of " + baht(fullAmt)));
              fullTv.setTextSize(11.5f);
              fullTv.setTextColor(0xff6b7b75);
              amtCol.addView(fullTv, -2, -2);
            }
            top.addView(amtCol, -2, -2);
            c.addView(top, -1, -2);

            LinearLayout metaRow = row();
            metaRow.setPadding(0, dp(5), 0, dp(2));
            String catName = r.optString("category");
            if (!catName.isEmpty())
              badge(metaRow, catName, isInc ? 0xffe6f5ee : 0xffe6f4ef, isInc ? 0xff0f8a5f : 0xff006b5b);
            TextView subMeta = new TextView(this);
            subMeta.setText(
                isInc
                    ? (r.optString("date")
                        + " • "
                        + t("เข้าบัญชี ", "To ")
                        + r.optString("paid_by"))
                    : (r.optString("date")
                        + " • "
                        + r.optString("paid_by")
                        + t(" จ่าย • ", " paid • ")
                        + describe(r)));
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
                    + (p.contains("out-" + id) && p.contains("url")
                        ? t(" • รอซิงก์", " • Pending sync")
                        : ""),
                12);

            if (!p.getBoolean("conflict-" + id, false)
                && !(p.contains("out-" + id) && p.contains("url"))) {
              c.setOnClickListener(
                  v ->
                      edit(
                          r,
                          () -> {
                            int sy = sv.getScrollY();
                            rebuildList[0].run();
                            sv.post(() -> sv.scrollTo(0, sy));
                            if (onChanged != null) onChanged.run();
                          }));
            }
          }
        };

    rebuildList[0].run();
    dlg.setContentView(root);
    dlg.show();
  }

  void openExpenseAnalytics(List<JSONObject> initialRows, String initialScope) {
    openExpenseAnalytics(initialRows, initialScope, 0);
  }

  // initialMode: 0 = Expense, 1 = Income, 2 = Cash Flow
  void openExpenseAnalytics(List<JSONObject> initialRows, String initialScope, int initialMode) {
    Dialog dlg = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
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

    String[] scopeRef = {initialScope == null ? "" : initialScope};
    int[] modeRef = {initialMode};
    String[] roster = names();
    List<String> members = new ArrayList<>();
    for (String nm : roster) if (nm != null && !nm.trim().isEmpty()) members.add(nm);
    Groups.Entry activeGroup = Groups.active(this);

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
    hTitle.setText(t("วิเคราะห์การเงิน", "Insights"));
    hTitle.setTextSize(17);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(this);
    hSub.setText(activeGroup.name);
    hSub.setTextSize(12);
    hSub.setTextColor(0xff55635d);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));

    // Month Stepper ‹ 2026-12 ▾ ›
    LinearLayout stepper = row();
    stepper.setPadding(dp(4), dp(3), dp(4), dp(3));
    style(stepper, 0xffe6f4ef, 18, 0);
    TextView prevBtn = new TextView(this);
    prevBtn.setText("‹");
    prevBtn.setTextSize(17);
    prevBtn.setTextColor(0xff006b5b);
    prevBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    prevBtn.setGravity(Gravity.CENTER);
    stepper.addView(prevBtn, dp(28), dp(28));
    TextView monthPillTv = new TextView(this);
    monthPillTv.setTextSize(12.5f);
    monthPillTv.setTextColor(0xff006b5b);
    monthPillTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    monthPillTv.setPadding(dp(5), dp(3), dp(5), dp(3));
    stepper.addView(monthPillTv, -2, -2);
    TextView nextBtn = new TextView(this);
    nextBtn.setText("›");
    nextBtn.setTextSize(17);
    nextBtn.setTextColor(0xff006b5b);
    nextBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    nextBtn.setGravity(Gravity.CENTER);
    stepper.addView(nextBtn, dp(28), dp(28));
    topBar.addView(stepper, -2, -2);
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(this);
    LinearLayout content = new LinearLayout(this);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(14), dp(4), dp(14), dp(20));
    sv.addView(content);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    Runnable[] rebuild = {null};
    Runnable refreshKeepScroll =
        () -> {
          int sy = sv.getScrollY();
          rebuild[0].run();
          sv.post(() -> sv.scrollTo(0, sy));
        };
    rebuild[0] =
        () -> {
          content.removeAllViews();
          List<JSONObject> rows = loadRows();
          List<String> allMonths = availableMonths(rows);
          List<String> stepperMonths = new ArrayList<>(allMonths);
          stepperMonths.add(MONTH_ALL);
          String curM = activeMonth();
          String scope = scopeRef[0];
          int mode = modeRef[0];
          boolean isCashFlow = mode == 2;
          boolean isIncMode = mode == 1;

          int stepIdx = stepperMonths.indexOf(curM);
          monthPillTv.setText((MONTH_ALL.equals(curM) ? t("ทั้งหมด", "All") : curM) + " ▾");
          prevBtn.setAlpha(stepIdx >= 0 && stepIdx < stepperMonths.size() - 1 ? 1f : 0.3f);
          nextBtn.setAlpha(stepIdx > 0 ? 1f : 0.3f);
          prevBtn.setOnClickListener(
              v -> {
                if (stepIdx >= 0 && stepIdx < stepperMonths.size() - 1) {
                  selectedMonth = stepperMonths.get(stepIdx + 1);
                  rebuild[0].run();
                }
              });
          nextBtn.setOnClickListener(
              v -> {
                if (stepIdx > 0) {
                  selectedMonth = stepperMonths.get(stepIdx - 1);
                  rebuild[0].run();
                }
              });
          monthPillTv.setOnClickListener(
              v ->
                  openMonthPicker(
                      rows,
                      scope,
                      picked -> {
                        selectedMonth = picked;
                        rebuild[0].run();
                      }));

          // 1. Scope Selector (All | Palm | Kun)
          int scopeAccent = isIncMode ? 0xff0f8a5f : 0xff006b5b;
          int scopeTrack = isIncMode ? 0xffc6ebd9 : 0xffcdeee4;
          if (!scope.isEmpty() && !isIncMode) {
            int mIdx = members.indexOf(scope);
            if (mIdx >= 0) {
              scopeAccent = RING_COLORS[mIdx % RING_COLORS.length];
              scopeTrack = (scopeAccent & 0x00ffffff) | 0x33000000;
            }
          }
          if (members.size() >= 2) {
            LinearLayout segWrap = row();
            segWrap.setPadding(dp(4), dp(4), dp(4), dp(4));
            style(segWrap, 0xffe6f1ec, 18, 0);
            List<String> scopeOpts = new ArrayList<>();
            scopeOpts.add("");
            scopeOpts.addAll(members);
            boolean useEqual = scopeOpts.size() <= 3;
            for (int i = 0; i < scopeOpts.size(); i++) {
              String opt = scopeOpts.get(i);
              boolean on = opt.equals(scope);
              int activeBg = opt.isEmpty() ? 0xff006b5b : RING_COLORS[(i - 1) % RING_COLORS.length];
              TextView seg = new TextView(this);
              seg.setText(opt.isEmpty() ? t("ทั้งหมด", "All") : opt);
              seg.setTextSize(13);
              seg.setGravity(Gravity.CENTER);
              seg.setSingleLine();
              seg.setPadding(dp(12), dp(8), dp(12), dp(8));
              seg.setTextColor(on ? 0xffffffff : 0xff3b4b45);
              seg.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              style(seg, on ? activeBg : 0x00000000, 14, 0);
              seg.setOnClickListener(
                  v -> {
                    scopeRef[0] = opt;
                    rebuild[0].run();
                  });
              LinearLayout.LayoutParams sLp =
                  useEqual
                      ? new LinearLayout.LayoutParams(0, -2, 1)
                      : new LinearLayout.LayoutParams(-2, -2);
              sLp.setMargins(dp(2), 0, dp(2), 0);
              segWrap.addView(seg, sLp);
            }
            if (useEqual) {
              LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-1, -2);
              swLp.setMargins(0, 0, 0, dp(8));
              content.addView(segWrap, swLp);
            } else {
              HorizontalScrollView hs = new HorizontalScrollView(this);
              hs.setHorizontalScrollBarEnabled(false);
              hs.addView(segWrap);
              LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-1, -2);
              swLp.setMargins(0, 0, 0, dp(8));
              content.addView(hs, swLp);
            }
          }

          // 2. Mode Switcher (Cash Flow | Expense | Income)
          LinearLayout modeWrap = row();
          modeWrap.setPadding(dp(4), dp(4), dp(4), dp(4));
          style(modeWrap, 0xffffffff, 18, 0xffdfebe6);
          int[] modeCodes = {2, 0, 1};
          String[] modeLabels = {
            t("กระแสเงินสด", "Cash Flow"), t("รายจ่าย", "Expense"), t("รายรับ", "Income")
          };
          for (int i = 0; i < modeCodes.length; i++) {
            int mc = modeCodes[i];
            boolean on = mode == mc;
            TextView mb = new TextView(this);
            mb.setText(modeLabels[i]);
            mb.setTextSize(12.5f);
            mb.setGravity(Gravity.CENTER);
            mb.setSingleLine();
            mb.setPadding(dp(8), dp(7), dp(8), dp(7));
            mb.setTextColor(on ? 0xffffffff : 0xff46534e);
            mb.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            style(mb, on ? (mc == 1 ? 0xff0f8a5f : 0xff006b5b) : 0x00000000, 14, 0);
            mb.setOnClickListener(
                v -> {
                  modeRef[0] = mc;
                  rebuild[0].run();
                });
            modeWrap.addView(mb, new LinearLayout.LayoutParams(0, -2, 1));
          }
          LinearLayout.LayoutParams mwLp = new LinearLayout.LayoutParams(-1, -2);
          mwLp.setMargins(0, 0, 0, dp(10));
          content.addView(modeWrap, mwLp);

          // Compute aggregates for BOTH Expense & Income in one pass
          long expScopeTotal = 0, expGroupTotal = 0, incScopeTotal = 0, incGroupTotal = 0;
          Map<String, Long> monthExpTotals = new HashMap<>();
          Map<String, Long> monthIncTotals = new HashMap<>();
          Map<String, Long> catAmounts = new LinkedHashMap<>();
          Map<String, Integer> catCounts = new HashMap<>();
          Map<String, Long> methodAmounts = new LinkedHashMap<>();
          Map<String, Integer> methodCounts = new HashMap<>();
          int totalMatchedCount = 0;

          for (JSONObject r : rows) {
            if ("void".equals(r.optString("status"))) continue;
            String kind = r.optString("type");
            if (!"expense".equals(kind) && !"income".equals(kind)) continue;
            long amt;
            try {
              amt = cents(r.optString("amount", "0"));
            } catch (Exception ignored) {
              continue;
            }
            String d = r.optString("date");
            String ym = d.length() >= 7 ? d.substring(0, 7) : "";
            boolean inPeriod = MONTH_ALL.equals(curM) || ym.equals(curM);
            if ("expense".equals(kind)) {
              long part = Group.shareOf(amt, r.optString("split"), scope);
              if (!ym.isEmpty() && part > 0)
                monthExpTotals.put(ym, monthExpTotals.getOrDefault(ym, 0L) + part);
              if (inPeriod) {
                expGroupTotal += amt;
                if (part > 0) {
                  expScopeTotal += part;
                  if (mode == 0) {
                    totalMatchedCount++;
                    String cKey = r.optString("category").trim();
                    if (cKey.isEmpty()) cKey = FILTER_NONE;
                    catAmounts.put(cKey, catAmounts.getOrDefault(cKey, 0L) + part);
                    catCounts.put(cKey, catCounts.getOrDefault(cKey, 0) + 1);
                    String mKey = r.optString("payment_method").trim();
                    if (mKey.isEmpty()) mKey = FILTER_NONE;
                    methodAmounts.put(mKey, methodAmounts.getOrDefault(mKey, 0L) + part);
                    methodCounts.put(mKey, methodCounts.getOrDefault(mKey, 0) + 1);
                  }
                }
              }
            } else {
              long part = Group.incomeOf(amt, r.optString("paid_by"), scope);
              if (!ym.isEmpty() && part > 0)
                monthIncTotals.put(ym, monthIncTotals.getOrDefault(ym, 0L) + part);
              if (inPeriod) {
                incGroupTotal += amt;
                if (part > 0) {
                  incScopeTotal += part;
                  if (mode == 1) {
                    totalMatchedCount++;
                    String cKey = r.optString("category").trim();
                    if (cKey.isEmpty()) cKey = FILTER_NONE;
                    catAmounts.put(cKey, catAmounts.getOrDefault(cKey, 0L) + part);
                    catCounts.put(cKey, catCounts.getOrDefault(cKey, 0) + 1);
                    String mKey = r.optString("payment_method").trim();
                    if (mKey.isEmpty()) mKey = FILTER_NONE;
                    methodAmounts.put(mKey, methodAmounts.getOrDefault(mKey, 0L) + part);
                    methodCounts.put(mKey, methodCounts.getOrDefault(mKey, 0) + 1);
                  }
                }
              }
            }
          }

          // Compute 6-month anchor window
          YearMonth latestYm = YearMonth.now();
          if (!allMonths.isEmpty()) {
            try {
              YearMonth topYm = YearMonth.parse(allMonths.get(0));
              if (topYm.isAfter(latestYm)) latestYm = topYm;
            } catch (Exception ignored) {
            }
          }
          YearMonth anchorYm = latestYm;
          if (!MONTH_ALL.equals(curM)) {
            try {
              YearMonth selYm = YearMonth.parse(curM);
              if (selYm.isBefore(latestYm.minusMonths(5)) || selYm.isAfter(latestYm)) {
                anchorYm = selYm;
              }
            } catch (Exception ignored) {
            }
          }
          List<String> sixYms = new ArrayList<>();
          for (int k = 5; k >= 0; k--) sixYms.add(anchorYm.minusMonths(k).toString());

          if (isCashFlow) {
            long netVal = incScopeTotal - expScopeTotal;
            int saveRate = incScopeTotal > 0 ? (int) Math.round(netVal * 100.0 / incScopeTotal) : 0;

            // Hero Net Savings Card
            LinearLayout cfCard = col();
            style(cfCard, 0xffffffff, 24, 0xffe3ece8);
            LinearLayout cfTop = row();
            TextView cfLbl = new TextView(this);
            cfLbl.setText(
                scope.isEmpty()
                    ? t("เงินเหลือเก็บ • ", "Net savings • ") + monthLabel(curM)
                    : t("เงินเหลือเก็บของ ", "Net savings • ") + scope + " • " + monthLabel(curM));
            cfLbl.setTextSize(12.5f);
            cfLbl.setTextColor(0xff55635d);
            cfLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            cfTop.addView(cfLbl, new LinearLayout.LayoutParams(0, -2, 1));
            if (incScopeTotal > 0) {
              badge(
                  cfTop,
                  netVal >= 0
                      ? t("ออมได้ " + saveRate + "%", "Saved " + saveRate + "%")
                      : t("เกินรายรับ", "Deficit"),
                  netVal >= 0 ? 0xffe6f5ee : 0xfffff0ec,
                  netVal >= 0 ? 0xff0f8a5f : 0xffc63d24);
            }
            cfCard.addView(cfTop, -1, -2);

            TextView cfBig = new TextView(this);
            cfBig.setText((netVal > 0 ? "+" : (netVal < 0 ? "-" : "")) + baht(Math.abs(netVal)));
            cfBig.setTextSize(28);
            cfBig.setTextColor(netVal >= 0 ? 0xff006b5b : 0xffc63d24);
            cfBig.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            cfBig.setPadding(0, dp(4), 0, dp(10));
            cfCard.addView(cfBig, -1, -2);

            LinearLayout cfBoxes = row();
            LinearLayout incBox = col();
            incBox.setPadding(dp(12), dp(10), dp(12), dp(10));
            style(incBox, 0xffedf8f3, 16, 0);
            incBox.setOnClickListener(
                v -> {
                  modeRef[0] = 1;
                  rebuild[0].run();
                });
            TextView ibLbl = line(incBox, t("รายรับ", "Income"), 12);
            ibLbl.setTextColor(0xff3f5e53);
            TextView ibVal = line(incBox, "+" + baht(incScopeTotal), 15);
            ibVal.setTextColor(0xff0f8a5f);
            ibVal.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(0, -2, 1);
            ibLp.setMargins(0, 0, dp(5), 0);
            cfBoxes.addView(incBox, ibLp);

            LinearLayout expBox = col();
            expBox.setPadding(dp(12), dp(10), dp(12), dp(10));
            style(expBox, 0xfff4f7f6, 16, 0);
            expBox.setOnClickListener(
                v -> {
                  modeRef[0] = 0;
                  rebuild[0].run();
                });
            TextView ebLbl =
                line(
                    expBox,
                    scope.isEmpty()
                        ? t("รายจ่าย", "Expense")
                        : t("รายจ่าย (หลังหาร)", "Expense (share)"),
                    12);
            ebLbl.setTextColor(0xff4b5a55);
            TextView ebVal = line(expBox, baht(expScopeTotal), 15);
            ebVal.setTextColor(0xff141d1a);
            ebVal.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            LinearLayout.LayoutParams ebLp = new LinearLayout.LayoutParams(0, -2, 1);
            ebLp.setMargins(dp(5), 0, 0, 0);
            cfBoxes.addView(expBox, ebLp);
            cfCard.addView(cfBoxes, -1, -2);
            LinearLayout.LayoutParams cfLp = new LinearLayout.LayoutParams(-1, -2);
            cfLp.setMargins(0, 0, 0, dp(12));
            content.addView(cfCard, cfLp);

            // 6-Month Paired Income vs Expense Bar Chart
            LinearLayout pairCard = col();
            style(pairCard, 0xffffffff, 24, 0xffe3ece8);
            LinearLayout pHdr = row();
            TextView pTitle = new TextView(this);
            pTitle.setText(t("รายรับ vs รายจ่าย 6 เดือน", "Income vs Expense (6 mo)"));
            pTitle.setTextSize(14);
            pTitle.setTextColor(0xff141d1a);
            pTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            pHdr.addView(pTitle, new LinearLayout.LayoutParams(0, -2, 1));
            badge(pHdr, t("รับ", "In"), 0xffe6f5ee, 0xff0f8a5f);
            badge(pHdr, t("จ่าย", "Out"), 0xffe8efed, 0xff1f3b34);
            pairCard.addView(pHdr, -1, -2);

            long maxPair = 1;
            for (String ym : sixYms) {
              long iv = monthIncTotals.getOrDefault(ym, 0L);
              long ev = monthExpTotals.getOrDefault(ym, 0L);
              if (iv > maxPair) maxPair = iv;
              if (ev > maxPair) maxPair = ev;
            }
            LinearLayout pairBars = row();
            pairBars.setGravity(Gravity.BOTTOM);
            pairBars.setPadding(0, dp(12), 0, dp(2));
            for (String ym : sixYms) {
              long iv = monthIncTotals.getOrDefault(ym, 0L);
              long ev = monthExpTotals.getOrDefault(ym, 0L);
              boolean sel = ym.equals(curM);
              int ih =
                  iv <= 0
                      ? dp(4)
                      : Math.max(dp(10), (int) Math.round(dp(82) * (iv / (double) maxPair)));
              int eh =
                  ev <= 0
                      ? dp(4)
                      : Math.max(dp(10), (int) Math.round(dp(82) * (ev / (double) maxPair)));

              LinearLayout mCol = new LinearLayout(this);
              mCol.setOrientation(LinearLayout.VERTICAL);
              mCol.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);

              LinearLayout duo = row();
              duo.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
              View bIn = new View(this);
              style(bIn, sel ? 0xff0f8a5f : 0xff8dd1b5, 6, 0);
              LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(dp(13), ih);
              biLp.setMargins(0, 0, dp(3), 0);
              duo.addView(bIn, biLp);

              View bOut = new View(this);
              style(bOut, sel ? 0xff1f3b34 : 0xffb4c5bf, 6, 0);
              duo.addView(bOut, new LinearLayout.LayoutParams(dp(13), eh));

              mCol.addView(duo, -2, -2);
              TextView mTv = new TextView(this);
              mTv.setText(monthShortLabel(ym));
              mTv.setTextSize(12);
              mTv.setPadding(0, dp(6), 0, 0);
              mTv.setTextColor(sel ? 0xff006b5b : 0xff55635d);
              mTv.setTypeface(Typeface.DEFAULT, sel ? Typeface.BOLD : Typeface.NORMAL);
              mCol.addView(mTv, -2, -2);
              mCol.setOnClickListener(
                  v -> {
                    selectedMonth = ym;
                    rebuild[0].run();
                  });
              pairBars.addView(mCol, new LinearLayout.LayoutParams(0, dp(116), 1));
            }
            pairCard.addView(pairBars, -1, -2);
            muted(
                pairCard,
                t(
                    "แตะที่เดือนเพื่อเปลี่ยนช่วงเวลา"
                        + " หรือแตะกล่องรายรับ/รายจ่ายด้านบนเพื่อดูแยกหมวด",
                    "Tap any month to switch period, or tap Income/Expense above for breakdowns."),
                12);
            content.addView(pairCard, -1, -2);
            return;
          }

          long scopeTotal = isIncMode ? incScopeTotal : expScopeTotal;
          long groupTotal = isIncMode ? incGroupTotal : expGroupTotal;
          Map<String, Long> monthScopeTotals = isIncMode ? monthIncTotals : monthExpTotals;
          String activeTypeStr = isIncMode ? "income" : "expense";

          // Split/personal notice when viewing an individual member
          if (!scope.isEmpty()) {
            int sharePct = groupTotal > 0 ? (int) Math.round(scopeTotal * 100.0 / groupTotal) : 0;
            TextView notice = new TextView(this);
            notice.setText(
                isIncMode
                    ? t(
                        "รายรับของ " + scope + " • " + sharePct + "% ของกลุ่ม",
                        scope + "'s income • " + sharePct + "% of group")
                    : t(
                        "ยอดหลังหารของ " + scope + " • " + sharePct + "% ของกลุ่ม",
                        scope + "'s split share • " + sharePct + "% of group"));
            notice.setTextSize(12.5f);
            notice.setTextColor(isIncMode ? 0xff0c724e : 0xff4f3596);
            notice.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            notice.setPadding(dp(14), dp(9), dp(14), dp(9));
            style(notice, isIncMode ? 0xffe6f5ee : 0xffefe8fb, 16, 0);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-1, -2);
            nLp.setMargins(0, 0, 0, dp(10));
            content.addView(notice, nLp);
          }

          // CARD A: Total + MoM + 6-Month Bar Chart
          LinearLayout cardA = col();
          style(cardA, 0xffffffff, 24, 0xffe3ece8);
          LinearLayout aTop = row();
          LinearLayout aLeft = new LinearLayout(this);
          aLeft.setOrientation(LinearLayout.VERTICAL);
          TextView aLbl = new TextView(this);
          aLbl.setText(
              isIncMode
                  ? (scope.isEmpty()
                      ? t("รายรับรวม • ", "Total income • ") + monthLabel(curM)
                      : t("รายรับ ", "Income ") + scope + " • " + monthLabel(curM))
                  : (scope.isEmpty()
                      ? t("ยอดรวม • ", "Total • ") + monthLabel(curM)
                      : t("รายจ่าย ", "") + scope + " • " + monthLabel(curM)));
          aLbl.setTextSize(12.5f);
          aLbl.setTextColor(0xff55635d);
          aLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          aLeft.addView(aLbl, -2, -2);
          TextView aTot = new TextView(this);
          aTot.setText((isIncMode ? "+" : "") + baht(scopeTotal));
          aTot.setTextSize(26);
          aTot.setTextColor(isIncMode ? 0xff0f8a5f : 0xff141d1a);
          aTot.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          aLeft.addView(aTot, -2, -2);
          aTop.addView(aLeft, new LinearLayout.LayoutParams(0, -2, 1));

          String momSubTxt;
          if (!MONTH_ALL.equals(curM)) {
            YearMonth curYm = null;
            try {
              curYm = YearMonth.parse(curM);
            } catch (Exception ignored) {
            }
            if (curYm != null) {
              String prevYmStr = curYm.minusMonths(1).toString();
              long prevVal = monthScopeTotals.getOrDefault(prevYmStr, 0L);
              if (prevVal > 0) {
                long diff = scopeTotal - prevVal;
                double pct = (diff * 100.0) / prevVal;
                boolean up = diff > 0;
                boolean good = isIncMode ? up : !up;
                badge(
                    aTop,
                    (up ? "▲ +" : "▼ ") + String.format(Locale.US, "%.1f%%", pct),
                    good ? 0xffe6f4ef : 0xfffff0ec,
                    good ? 0xff006b5b : 0xffc63d24);
                momSubTxt =
                    up
                        ? t(
                            "เพิ่ม " + baht(Math.abs(diff)) + " จาก " + monthShortLabel(prevYmStr),
                            "+" + baht(Math.abs(diff)) + " vs " + monthShortLabel(prevYmStr))
                        : t(
                            "ลด " + baht(Math.abs(diff)) + " จาก " + monthShortLabel(prevYmStr),
                            "-" + baht(Math.abs(diff)) + " vs " + monthShortLabel(prevYmStr));
              } else {
                badge(aTop, t("เดือนแรก", "First"), 0xffe6f4ef, 0xff006b5b);
                momSubTxt = t("ยังไม่มีข้อมูลเดือนก่อนหน้า", "No prior month data");
              }
            } else {
              momSubTxt = "";
            }
          } else {
            int mCnt = Math.max(1, allMonths.size());
            badge(aTop, t("รวม " + mCnt + " เดือน", mCnt + " months"), 0xffe6f4ef, 0xff006b5b);
            momSubTxt =
                t(
                    "เฉลี่ย " + baht(scopeTotal / mCnt) + " / เดือน",
                    "Avg " + baht(scopeTotal / mCnt) + " / mo");
          }
          cardA.addView(aTop, -1, -2);
          if (!momSubTxt.isEmpty()) muted(cardA, momSubTxt, 12.5f);

          // Divider + 6-Month Bar Chart
          View divA = new View(this);
          divA.setBackgroundColor(0xffedf3f0);
          LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
          dLp.setMargins(0, dp(10), 0, dp(10));
          cardA.addView(divA, dLp);

          LinearLayout trendHdr = row();
          TextView trendTitle = new TextView(this);
          trendTitle.setText(t("ย้อนหลัง 6 เดือน", "Last 6 months"));
          trendTitle.setTextSize(12.5f);
          trendTitle.setTextColor(0xff46534e);
          trendTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          trendHdr.addView(trendTitle, new LinearLayout.LayoutParams(0, -2, 1));
          TextView trendHint = new TextView(this);
          trendHint.setText(t("แตะเพื่อเลือก", "Tap to view"));
          trendHint.setTextSize(12);
          trendHint.setTextColor(0xff6b7b75);
          trendHdr.addView(trendHint, -2, -2);
          cardA.addView(trendHdr, -1, -2);

          long maxSix = 1;
          for (String y : sixYms) {
            long v = monthScopeTotals.getOrDefault(y, 0L);
            if (v > maxSix) maxSix = v;
          }
          LinearLayout barsRow = row();
          barsRow.setGravity(Gravity.BOTTOM);
          barsRow.setPadding(0, dp(10), 0, dp(2));
          for (String ym : sixYms) {
            long val = monthScopeTotals.getOrDefault(ym, 0L);
            boolean sel = ym.equals(curM);
            int barH =
                val <= 0
                    ? dp(6)
                    : Math.max(dp(12), (int) Math.round(dp(74) * (val / (double) maxSix)));
            LinearLayout colBar = new LinearLayout(this);
            colBar.setOrientation(LinearLayout.VERTICAL);
            colBar.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            TextView topVal = new TextView(this);
            topVal.setText(val > 0 ? shortAmount(val) : "0");
            topVal.setTextSize(11);
            topVal.setSingleLine();
            topVal.setTextColor(sel ? scopeAccent : 0xff6b7b75);
            topVal.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            colBar.addView(topVal, -2, -2);
            View bar = new View(this);
            style(bar, sel ? scopeAccent : scopeTrack, 9, 0);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(28), barH);
            barLp.setMargins(0, dp(4), 0, dp(5));
            colBar.addView(bar, barLp);
            TextView mTv = new TextView(this);
            mTv.setText(monthShortLabel(ym));
            mTv.setTextSize(12);
            mTv.setTextColor(sel ? scopeAccent : 0xff55635d);
            mTv.setTypeface(Typeface.DEFAULT, sel ? Typeface.BOLD : Typeface.NORMAL);
            colBar.addView(mTv, -2, -2);
            colBar.setOnClickListener(
                v -> {
                  selectedMonth = ym;
                  rebuild[0].run();
                });
            barsRow.addView(colBar, new LinearLayout.LayoutParams(0, dp(122), 1));
          }
          cardA.addView(barsRow, -1, -2);
          LinearLayout.LayoutParams cALp = new LinearLayout.LayoutParams(-1, -2);
          cALp.setMargins(0, 0, 0, dp(12));
          content.addView(cardA, cALp);

          // CARD B: Category Horizontal Bar Chart
          LinearLayout cardB = col();
          style(cardB, 0xffffffff, 24, 0xffe3ece8);
          List<Map.Entry<String, Long>> sortedCats = new ArrayList<>(catAmounts.entrySet());
          sortedCats.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
          LinearLayout bHdr = row();
          LinearLayout bTitles = new LinearLayout(this);
          bTitles.setOrientation(LinearLayout.VERTICAL);
          TextView bTitle = new TextView(this);
          bTitle.setText(
              isIncMode
                  ? t("รายรับตามหมวดหมู่", "Income by category")
                  : t("ตามหมวดหมู่", "By category"));
          bTitle.setTextSize(15.5f);
          bTitle.setTextColor(0xff141d1a);
          bTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          bTitles.addView(bTitle, -2, -2);
          TextView bSub = new TextView(this);
          bSub.setText(t("แตะเพื่อดูรายการ", "Tap to filter"));
          bSub.setTextSize(12);
          bSub.setTextColor(0xff55635d);
          bTitles.addView(bSub, -2, -2);
          bHdr.addView(bTitles, new LinearLayout.LayoutParams(0, -2, 1));
          badge(bHdr, sortedCats.size() + t(" หมวด", " items"), 0xffe6f4ef, 0xff006b5b);
          cardB.addView(bHdr, -1, -2);

          if (sortedCats.isEmpty()) {
            muted(
                cardB,
                isIncMode
                    ? t("ยังไม่มีรายรับในช่วงนี้", "No income in this period")
                    : t("ยังไม่มีรายจ่ายในช่วงนี้", "No expenses in this period"),
                13);
          } else {
            long maxCat = Math.max(1L, sortedCats.get(0).getValue());
            for (int i = 0; i < sortedCats.size(); i++) {
              String cKey = sortedCats.get(i).getKey();
              long cVal = sortedCats.get(i).getValue();
              int cCnt = catCounts.getOrDefault(cKey, 0);
              int pct = scopeTotal > 0 ? (int) Math.round(cVal * 100.0 / scopeTotal) : 0;
              float wPct = Math.max(6f, (float) (cVal * 100.0 / maxCat));
              int cCol = CAT_PALETTE[i % CAT_PALETTE.length];
              String cDisplay = FILTER_NONE.equals(cKey) ? t("ไม่ระบุ", "None") : cKey;

              LinearLayout rowBox = new LinearLayout(this);
              rowBox.setOrientation(LinearLayout.VERTICAL);
              rowBox.setPadding(dp(4), dp(7), dp(4), dp(7));
              LinearLayout info = row();
              View dot = new View(this);
              style(dot, cCol, 6, 0);
              LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(9), dp(9));
              dotLp.setMargins(0, 0, dp(7), 0);
              info.addView(dot, dotLp);
              TextView nameTv = new TextView(this);
              nameTv.setText(cDisplay + "  " + cCnt);
              nameTv.setTextSize(13);
              nameTv.setTextColor(0xff141d1a);
              nameTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              info.addView(nameTv, new LinearLayout.LayoutParams(0, -2, 1));
              TextView valTv = new TextView(this);
              valTv.setText((isIncMode ? "+" : "") + baht(cVal));
              valTv.setTextSize(13);
              valTv.setTextColor(isIncMode ? 0xff0f8a5f : 0xff141d1a);
              valTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              info.addView(valTv, -2, -2);
              TextView pctTv = new TextView(this);
              pctTv.setText(pct + "%");
              pctTv.setTextSize(11.5f);
              pctTv.setTextColor(0xff46534e);
              pctTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              pctTv.setPadding(dp(7), dp(2), dp(7), dp(2));
              style(pctTv, 0xffeef5f2, 12, 0);
              LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-2, -2);
              pLp.setMargins(dp(6), 0, 0, 0);
              info.addView(pctTv, pLp);
              rowBox.addView(info, -1, -2);

              LinearLayout track = new LinearLayout(this);
              track.setOrientation(LinearLayout.HORIZONTAL);
              track.setWeightSum(100f);
              style(track, 0xffedf4f1, 6, 0);
              View fill = new View(this);
              style(fill, cCol, 6, 0);
              track.addView(fill, new LinearLayout.LayoutParams(0, dp(9), wPct));
              if (wPct < 100f)
                track.addView(new View(this), new LinearLayout.LayoutParams(0, dp(9), 100f - wPct));
              LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(-1, dp(9));
              trLp.setMargins(0, dp(6), 0, 0);
              rowBox.addView(track, trLp);

              rowBox.setOnClickListener(
                  v ->
                      openFilteredEntries(curM, cKey, "", scope, activeTypeStr, refreshKeepScroll));
              cardB.addView(rowBox, -1, -2);
            }
          }
          LinearLayout.LayoutParams cBLp = new LinearLayout.LayoutParams(-1, -2);
          cBLp.setMargins(0, 0, 0, dp(12));
          content.addView(cardB, cBLp);

          // CARD C: Payment Method / Channel Breakdown
          LinearLayout cardC = col();
          style(cardC, 0xffffffff, 24, 0xffe3ece8);
          List<Map.Entry<String, Long>> sortedPay = new ArrayList<>(methodAmounts.entrySet());
          sortedPay.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
          LinearLayout cHdr = row();
          LinearLayout cTitles = new LinearLayout(this);
          cTitles.setOrientation(LinearLayout.VERTICAL);
          TextView cTitle = new TextView(this);
          cTitle.setText(
              isIncMode ? t("ตามช่องทางรับเงิน", "By channel") : t("ตามวิธีจ่าย", "By payment"));
          cTitle.setTextSize(15.5f);
          cTitle.setTextColor(0xff141d1a);
          cTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          cTitles.addView(cTitle, -2, -2);
          TextView cSub = new TextView(this);
          cSub.setText(t("แตะเพื่อดูรายการ", "Tap to filter"));
          cSub.setTextSize(12);
          cSub.setTextColor(0xff55635d);
          cTitles.addView(cSub, -2, -2);
          cHdr.addView(cTitles, new LinearLayout.LayoutParams(0, -2, 1));
          badge(cHdr, totalMatchedCount + t(" รายการ", " entries"), 0xffefe8fb, 0xff6246b0);
          cardC.addView(cHdr, -1, -2);

          if (sortedPay.isEmpty()) {
            muted(
                cardC,
                isIncMode
                    ? t("ยังไม่มีรายรับในช่วงนี้", "No income in this period")
                    : t("ยังไม่มีรายจ่ายในช่วงนี้", "No expenses in this period"),
                13);
          } else {
            LinearLayout stacked = new LinearLayout(this);
            stacked.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < sortedPay.size(); i++) {
              String mKey = sortedPay.get(i).getKey();
              long mVal = sortedPay.get(i).getValue();
              float segW = scopeTotal > 0 ? Math.max(4f, (float) (mVal * 100.0 / scopeTotal)) : 1f;
              View seg = new View(this);
              GradientDrawable gd = new GradientDrawable();
              gd.setColor(methodColor(mKey));
              float r = dp(6);
              if (sortedPay.size() == 1) gd.setCornerRadius(r);
              else if (i == 0) gd.setCornerRadii(new float[] {r, r, 0, 0, 0, 0, r, r});
              else if (i == sortedPay.size() - 1)
                gd.setCornerRadii(new float[] {0, 0, r, r, r, r, 0, 0});
              seg.setBackground(gd);
              LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(0, dp(11), segW);
              if (i > 0) segLp.setMargins(dp(2), 0, 0, 0);
              stacked.addView(seg, segLp);
            }
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(-1, dp(11));
            stLp.setMargins(0, dp(10), 0, dp(10));
            cardC.addView(stacked, stLp);

            for (Map.Entry<String, Long> entry : sortedPay) {
              String mKey = entry.getKey();
              long mVal = entry.getValue();
              int mCnt = methodCounts.getOrDefault(mKey, 0);
              int pct = scopeTotal > 0 ? (int) Math.round(mVal * 100.0 / scopeTotal) : 0;
              String mDisp = FILTER_NONE.equals(mKey) ? t("ไม่ระบุ", "None") : methodLabel(mKey);

              LinearLayout pmRow = row();
              pmRow.setPadding(dp(10), dp(9), dp(12), dp(9));
              style(pmRow, 0xfff7faf8, 16, 0);
              TextView ico = new TextView(this);
              ico.setText(methodIcon(mKey));
              ico.setTextSize(15);
              ico.setGravity(Gravity.CENTER);
              style(ico, methodBg(mKey), 12, 0);
              LinearLayout.LayoutParams icoLp = new LinearLayout.LayoutParams(dp(34), dp(34));
              icoLp.setMargins(0, 0, dp(10), 0);
              pmRow.addView(ico, icoLp);

              LinearLayout pmMid = new LinearLayout(this);
              pmMid.setOrientation(LinearLayout.VERTICAL);
              TextView pmName = new TextView(this);
              pmName.setText(mDisp);
              pmName.setTextSize(13);
              pmName.setTextColor(0xff141d1a);
              pmName.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              pmMid.addView(pmName, -2, -2);
              TextView pmSub = new TextView(this);
              pmSub.setText(mCnt + t(" รายการ • ", " entries • ") + pct + "%");
              pmSub.setTextSize(12);
              pmSub.setTextColor(0xff6b7b75);
              pmMid.addView(pmSub, -2, -2);
              pmRow.addView(pmMid, new LinearLayout.LayoutParams(0, -2, 1));

              TextView pmAmt = new TextView(this);
              pmAmt.setText((isIncMode ? "+" : "") + baht(mVal));
              pmAmt.setTextSize(14);
              pmAmt.setTextColor(isIncMode ? 0xff0f8a5f : 0xff141d1a);
              pmAmt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              pmRow.addView(pmAmt, -2, -2);

              pmRow.setOnClickListener(
                  v ->
                      openFilteredEntries(curM, "", mKey, scope, activeTypeStr, refreshKeepScroll));
              LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(-1, -2);
              prLp.setMargins(0, dp(3), 0, dp(3));
              cardC.addView(pmRow, prLp);
            }
          }
          content.addView(cardC, -1, -2);
        };

    rebuild[0].run();
    dlg.setOnDismissListener(d -> render());
    dlg.setContentView(root);
    dlg.show();
  }

  String shortThaiDate(LocalDate d) {
    if (d == null) return "";
    String[] thM = {
      "ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.", "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.",
      "ธ.ค."
    };
    String[] enM = {
      "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };
    int m = Math.max(1, Math.min(12, d.getMonthValue())) - 1;
    return d.getDayOfMonth() + " " + t(thM[m], enM[m]) + " " + d.getYear();
  }

  List<Recurring.Rule> loadRecurringRules(SharedPreferences prefs) {
    List<Recurring.Rule> list = new ArrayList<>();
    try {
      JSONArray arr = new JSONArray(prefs.getString("recurring_rules", "[]"));
      for (int i = 0; i < arr.length(); i++) {
        JSONObject o = arr.getJSONObject(i);
        Recurring.Rule r = new Recurring.Rule();
        r.id = o.optString("id", "");
        r.type = o.optString("type", "expense");
        r.description = o.optString("description", "");
        r.amount = o.optString("amount", "");
        r.category = o.optString("category", "");
        r.paidBy = o.optString("paid_by", "");
        r.split = o.optString("split", "");
        r.paymentMethod = o.optString("payment_method", "โอนเงิน");
        r.bank = o.optString("bank", "");
        r.note = o.optString("note", "");
        r.dayOfMonth = Recurring.clampDay(o.optInt("day_of_month", 1));
        r.endOfMonth = o.optBoolean("end_of_month", false);
        r.autoPost = o.optBoolean("auto_post", true);
        r.totalInstallments = Math.max(0, o.optInt("total_installments", 0));
        r.nextInstallment = Math.max(1, o.optInt("next_installment", 1));
        r.startMonth = o.optString("start_month", "");
        r.lastPostedMonth = o.optString("last_posted_month", "");
        r.enabled = o.optBoolean("enabled", true);
        if (!r.id.isEmpty()) list.add(r);
      }
    } catch (Exception ignored) {
    }
    return list;
  }

  void saveRecurringRules(SharedPreferences prefs, List<Recurring.Rule> rules) {
    try {
      JSONArray arr = new JSONArray();
      for (Recurring.Rule r : rules) {
        JSONObject o = new JSONObject();
        o.put("id", r.id);
        o.put("type", r.type);
        o.put("description", r.description);
        o.put("amount", r.amount);
        o.put("category", r.category);
        o.put("paid_by", r.paidBy);
        o.put("split", r.split);
        o.put("payment_method", r.paymentMethod);
        o.put("bank", r.bank);
        o.put("note", r.note);
        o.put("day_of_month", Recurring.clampDay(r.dayOfMonth));
        o.put("end_of_month", r.endOfMonth);
        o.put("auto_post", r.autoPost);
        o.put("total_installments", Math.max(0, r.totalInstallments));
        o.put("next_installment", Math.max(1, r.nextInstallment));
        o.put("start_month", r.startMonth == null ? "" : r.startMonth);
        o.put("last_posted_month", r.lastPostedMonth == null ? "" : r.lastPostedMonth);
        o.put("enabled", r.enabled);
        arr.put(o);
      }
      prefs.edit().putString("recurring_rules", arr.toString()).apply();
    } catch (Exception ignored) {
    }
  }

  JSONObject buildRecurringRecord(Recurring.DueItem item, SharedPreferences prefs) throws Exception {
    String[] roster = names(prefs);
    List<String> rosterList = Arrays.asList(roster);
    String payer = rosterList.contains(item.rule.paidBy) ? item.rule.paidBy : member(prefs);
    String splitVal = item.rule.split;
    if ("income".equals(item.rule.type) || "transfer".equals(item.rule.type)) {
      splitVal = payer;
    } else if (splitVal == null || splitVal.isEmpty()) {
      splitVal = payer;
    }
    return new JSONObject()
        .put("id", item.recordId)
        .put("date", item.date.toString())
        .put("type", item.rule.type)
        .put("description", item.formattedDescription)
        .put("amount", item.rule.amount)
        .put("paid_by", payer)
        .put("split", splitVal)
        .put("category", item.rule.category)
        .put("note", item.rule.note)
        .put("status", "active")
        .put("payment_method", item.rule.paymentMethod)
        .put("bank", item.rule.bank)
        .put("source", "App");
  }

  void markRecurringConfirmedByRecordId(SharedPreferences prefs, String recId) {
    if (!Recurring.isRecurringRecordId(recId)) return;
    // Format: rec_<ruleId>_YYYY-MM
    int lastUs = recId.lastIndexOf('_');
    if (lastUs <= 4 || lastUs + 1 >= recId.length()) return;
    String ruleId = recId.substring(4, lastUs);
    String ymStr = recId.substring(lastUs + 1);
    YearMonth ym;
    try {
      ym = YearMonth.parse(ymStr);
    } catch (Exception ignored) {
      return;
    }
    List<Recurring.Rule> rules = loadRecurringRules(prefs);
    boolean dirty = false;
    for (Recurring.Rule r : rules) {
      if (r.id.equals(ruleId)) {
        if (r.lastPostedMonth == null
            || r.lastPostedMonth.isEmpty()
            || ymStr.compareTo(r.lastPostedMonth) > 0) {
          Recurring.markHandled(r, ym, true);
          dirty = true;
        }
        break;
      }
    }
    if (dirty) saveRecurringRules(prefs, rules);
  }

  List<Recurring.DueItem> processRecurringAutoAndPending(Map<String, JSONObject> all) {
    List<Recurring.Rule> rules = loadRecurringRules(p);
    if (rules.isEmpty()) return Collections.emptyList();
    List<Recurring.DueItem> due = Recurring.evaluateDue(rules, LocalDate.now(), all.keySet());
    List<Recurring.DueItem> confirmQueue = new ArrayList<>();
    int autoPosted = 0;
    SharedPreferences.Editor ed = p.edit();
    for (Recurring.DueItem item : due) {
      if (item.rule.autoPost) {
        try {
          JSONObject rec = buildRecurringRecord(item, p);
          rec.put("_sheet", p.getString("sheet", null));
          ed.putString("out-" + item.recordId, rec.toString());
          all.put(item.recordId, rec);
          Recurring.markHandled(item.rule, item.month, true);
          autoPosted++;
        } catch (Exception ignored) {
        }
      } else {
        confirmQueue.add(item);
      }
    }
    if (autoPosted > 0) {
      ed.apply();
      saveRecurringRules(p, rules);
      toast(
          t(
              "✓ ลงรายการประจำอัตโนมัติแล้ว " + autoPosted + " รายการ",
              "✓ Auto-posted " + autoPosted + " recurring entries"));
      if (p.contains("sheet")) sync();
    }
    return confirmQueue;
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
      if (p.contains("recoveryJob")) {
        LinearLayout box = card();
        line(
            box,
            t("กู้ข้อมูลค้างอยู่ • ", "Recovery paused • ") + p.getInt("recoveryOffset", 0),
            15);
        tonalButton(box, t("กู้ชีตต่อ", "Resume recovery"), this::recoverSheetDialog);
        subtleButton(
            box,
            t("ยกเลิกและเก็บสำเนาไว้", "Cancel and retain backup"),
            () -> {
              if (!syncing) {
                p.edit().remove("recoveryJob").remove("recoveryOffset").apply();
                render();
              }
            });
      }
      if (tab == 3) {
        for (String key : p.getAll().keySet())
          if (key.startsWith("held-out-")) {
            JSONObject held = new JSONObject(p.getString(key, ""));
            LinearLayout box = card();
            line(
                box,
                t("สำเนาในเครื่อง • ", "Local copy • ")
                    + held.optString("date")
                    + " • "
                    + held.optString("description")
                    + " ฿"
                    + held.optString("amount"),
                14);
            muted(
                box,
                held.optString("paid_by")
                    + " • "
                    + held.optString("split")
                    + " • "
                    + held.optString("note"),
                13);
          }
      }
      if (p.contains("periodTarget")) {
        LinearLayout box = card();
        line(
            box,
            t("เปลี่ยนชีตแล้ว • ยังไม่ส่งรายการรอบเดิม", "Sheet changed • Old entries are on hold"),
            15);
        for (String key : p.getAll().keySet())
          if (key.startsWith("out-")) {
            JSONObject item = new JSONObject(p.getString(key, ""));
            String target = p.getString("periodTarget", "");
            line(
                box,
                item.optString("date")
                    + " • "
                    + item.optString("description")
                    + " ฿"
                    + item.optString("amount"),
                14);
            if (target.equals(item.optString("_sheet"))) continue;
            if (item.optString("version").isEmpty())
              tonalButton(
                  box,
                  t("อนุญาตส่งเข้ารอบใหม่", "Allow in new period"),
                  () -> {
                    if (syncing) return;
                    try {
                      item.put("_sheet", target);
                      p.edit().putString(key, item.toString()).apply();
                      sync();
                    } catch (Exception ignored) {
                    }
                  });
            subtleButton(
                box,
                t("เก็บแยกในเครื่อง", "Keep local copy only"),
                () -> {
                  if (syncing) return;
                  p.edit()
                      .putString("held-" + key, item.toString())
                      .remove(key)
                      .remove("conflict-" + item.optString("id"))
                      .apply();
                  sync();
                });
          }
      }
      List<Recurring.DueItem> dueConfirm =
          p.contains("recoveryJob") || p.contains("periodTarget")
              ? Collections.emptyList()
              : processRecurringAutoAndPending(all);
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
      List<PdfVault.DraftStatement> pdfDrafts = PdfVault.listDrafts(this);
      int pdfPendingTotal = 0;
      for (PdfVault.DraftStatement ds : pdfDrafts) pdfPendingTotal += ds.pendingCount();
      lastInboxCount = inbox.size() + pdfPendingTotal + dueConfirm.size();
      updateNavLabels();
      List<JSONObject> rows = new ArrayList<>(all.values());
      rows.sort((a, b) -> b.optString("date").compareTo(a.optString("date")));
      if (tab == 0) {
        String[] roster = names();
        String curM = activeMonth();
        String meName = member();
        boolean multiMember = roster.length > 1;
        String activeScope = (!multiMember || !overviewGroupScope) ? meName : "";
        String prevYmStr = "";
        if (!MONTH_ALL.equals(curM)) {
          try {
            prevYmStr = YearMonth.parse(curM).minusMonths(1).toString();
          } catch (Exception ignored) {
          }
        }
        long scopeExpTotal = 0, prevScopeExpTotal = 0, scopeIncome = 0;
        Map<String, Long> catAmounts = new HashMap<>();
        Group allTimeGroup = new Group(roster);
        for (JSONObject r : rows) {
          if (r.optString("status").equals("void")) continue;
          long n = cents(r.getString("amount"));
          String paidBy = r.getString("paid_by");
          String split = r.getString("split");
          String kind = r.getString("type");
          boolean isExp = allTimeGroup.record(n, paidBy, split, kind);
          String d = r.optString("date");
          String ym = d.length() >= 7 ? d.substring(0, 7) : "";
          boolean inPeriod = MONTH_ALL.equals(curM) || ym.equals(curM);
          if ("income".equals(kind)) {
            if (inPeriod) {
              scopeIncome += Group.incomeOf(n, paidBy, activeScope);
            }
            continue;
          }
          if (!isExp) continue;
          long part = Group.shareOf(n, split, activeScope);
          if (part <= 0) continue;
          if (inPeriod) {
            scopeExpTotal += part;
            String cKey = r.optString("category").trim();
            if (cKey.isEmpty()) cKey = FILTER_NONE;
            catAmounts.put(cKey, catAmounts.getOrDefault(cKey, 0L) + part);
          } else if (!prevYmStr.isEmpty() && ym.equals(prevYmStr)) {
            prevScopeExpTotal += part;
          }
        }

        List<Map.Entry<String, Long>> sortedCats = new ArrayList<>(catAmounts.entrySet());
        sortedCats.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));

        LinearLayout hero = card();
        LinearLayout heroTop = row();
        TextView heroTitle = new TextView(this);
        String nowYm = YearMonth.now().toString();
        heroTitle.setText(
            activeScope.isEmpty()
                ? t("รายจ่ายรวมกลุ่ม", "Group expenses")
                : t("รายจ่ายของ " + activeScope, activeScope + "'s expenses"));
        heroTitle.setTextSize(15.5f);
        heroTitle.setTextColor(0xff141d1a);
        heroTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heroTop.addView(heroTitle, new LinearLayout.LayoutParams(0, -2, 1));

        // Clean ‹ 2027-01 › month pill (tap center to open month picker; tap ‹ / › or swipe chart to step months)
        String oldestYm = nowYm;
        for (JSONObject r : rows) {
          String d = r.optString("date");
          if (d.length() >= 7) {
            String ym = d.substring(0, 7);
            if (ym.compareTo(oldestYm) < 0) oldestYm = ym;
          }
        }
        String finalOldestYm = oldestYm;
        boolean canPrevMonth = MONTH_ALL.equals(curM) || curM.compareTo(finalOldestYm) > 0;
        boolean canNextMonth = !MONTH_ALL.equals(curM) && curM.compareTo(nowYm) < 0;
        java.util.function.IntPredicate stepOverviewMonth =
            delta -> {
              if (delta < 0) {
                if (MONTH_ALL.equals(curM)) {
                  selectedMonth = nowYm;
                } else {
                  if (curM.compareTo(finalOldestYm) <= 0) {
                    toast(t("ถึงเดือนเก่าสุดที่มีข้อมูลแล้ว", "Reached earliest month with data"));
                    return false;
                  }
                  try {
                    selectedMonth = YearMonth.parse(curM).minusMonths(1).toString();
                  } catch (Exception ignored) {
                    return false;
                  }
                }
                monthSwipeAnimDir = -1;
                render();
                return true;
              } else if (delta > 0) {
                if (MONTH_ALL.equals(curM) || curM.compareTo(nowYm) >= 0) {
                  toast(t("อยู่เดือนปัจจุบันแล้ว", "Already at current month"));
                  return false;
                }
                try {
                  String nxt = YearMonth.parse(curM).plusMonths(1).toString();
                  selectedMonth = nxt.compareTo(nowYm) > 0 ? nowYm : nxt;
                } catch (Exception ignored) {
                  return false;
                }
                monthSwipeAnimDir = 1;
                render();
                return true;
              }
              return false;
            };

        LinearLayout monthPill = row();
        monthPill.setPadding(dp(4), dp(2), dp(4), dp(2));
        style(monthPill, 0xffe6f4ef, 18, 0);

        TextView prevArrow = new TextView(this);
        prevArrow.setText("‹");
        prevArrow.setTextSize(16);
        prevArrow.setTextColor(canPrevMonth ? 0xff005144 : 0xff9cb5ac);
        prevArrow.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        prevArrow.setGravity(Gravity.CENTER);
        prevArrow.setPadding(dp(8), dp(2), dp(6), dp(2));
        prevArrow.setOnClickListener(
            v -> {
              v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
              stepOverviewMonth.test(-1);
            });
        monthPill.addView(prevArrow, -2, -2);

        TextView monthCenter = new TextView(this);
        monthCenter.setText(MONTH_ALL.equals(curM) ? t("ทั้งหมด", "All") : curM);
        monthCenter.setTextSize(12);
        monthCenter.setTextColor(0xff006b5b);
        monthCenter.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        monthCenter.setPadding(dp(4), dp(4), dp(4), dp(4));
        monthCenter.setOnClickListener(
            v ->
                openMonthPicker(
                    rows,
                    activeScope,
                    picked -> {
                      selectedMonth = picked;
                      render();
                    }));
        monthPill.addView(monthCenter, -2, -2);

        TextView nextArrow = new TextView(this);
        nextArrow.setText("›");
        nextArrow.setTextSize(16);
        nextArrow.setTextColor(canNextMonth ? 0xff005144 : 0xff9cb5ac);
        nextArrow.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        nextArrow.setGravity(Gravity.CENTER);
        nextArrow.setPadding(dp(6), dp(2), dp(8), dp(2));
        nextArrow.setOnClickListener(
            v -> {
              v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
              stepOverviewMonth.test(1);
            });
        monthPill.addView(nextArrow, -2, -2);
        heroTop.addView(monthPill, -2, -2);
        hero.addView(heroTop, -1, -2);

        // Scope toggle ([Me | Group]) + MoM delta badge
        boolean hasMom = !MONTH_ALL.equals(curM) && prevScopeExpTotal > 0;
        int momPct =
            hasMom
                ? (int) Math.round(((scopeExpTotal - prevScopeExpTotal) * 100.0) / prevScopeExpTotal)
                : 0;
        boolean momUp = hasMom && scopeExpTotal > prevScopeExpTotal;
        String momShort =
            hasMom
                ? (momUp ? "▲ " + momPct + "%" : "▼ " + Math.abs(momPct) + "%")
                : (MONTH_ALL.equals(curM) ? t("ทุกเดือน", "All time") : "");
        int momSubColor = hasMom ? (momUp ? 0xffc63d32 : 0xff0f8a5f) : 0xff5c6b66;

        if (multiMember || hasMom) {
          LinearLayout scopeBar = row();
          LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(-1, -2);
          sbLp.setMargins(0, dp(8), 0, dp(2));
          if (multiMember) {
            LinearLayout scopeSeg = row();
            scopeSeg.setPadding(dp(2), dp(2), dp(2), dp(2));
            style(scopeSeg, 0xfff3f7f5, 16, 0xffe0eae6);

            TextView meBtn = new TextView(this);
            meBtn.setText(meName);
            meBtn.setTextSize(11.5f);
            meBtn.setPadding(dp(11), dp(4), dp(11), dp(4));
            meBtn.setTypeface(Typeface.DEFAULT, !overviewGroupScope ? Typeface.BOLD : Typeface.NORMAL);
            meBtn.setTextColor(!overviewGroupScope ? 0xffffffff : 0xff55635d);
            style(meBtn, !overviewGroupScope ? 0xff006b5b : 0x00000000, 14, 0);
            meBtn.setOnClickListener(
                v -> {
                  if (overviewGroupScope) {
                    overviewGroupScope = false;
                    render();
                  }
                });
            scopeSeg.addView(meBtn, -2, -2);

            TextView grpBtn = new TextView(this);
            grpBtn.setText(t("กลุ่ม", "Group"));
            grpBtn.setTextSize(11.5f);
            grpBtn.setPadding(dp(11), dp(4), dp(11), dp(4));
            grpBtn.setTypeface(Typeface.DEFAULT, overviewGroupScope ? Typeface.BOLD : Typeface.NORMAL);
            grpBtn.setTextColor(overviewGroupScope ? 0xffffffff : 0xff55635d);
            style(grpBtn, overviewGroupScope ? 0xff006b5b : 0x00000000, 14, 0);
            grpBtn.setOnClickListener(
                v -> {
                  if (!overviewGroupScope) {
                    overviewGroupScope = true;
                    render();
                  }
                });
            scopeSeg.addView(grpBtn, -2, -2);
            scopeBar.addView(scopeSeg, -2, -2);
          }
          scopeBar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
          if (hasMom) {
            badge(
                scopeBar,
                momShort + t(" จากเดือนก่อน", " vs last mo"),
                momUp ? 0xfffdeceb : 0xffe5f7ef,
                momUp ? 0xffc63d32 : 0xff0f8a5f);
          }
          hero.addView(scopeBar, sbLp);
        }

        // Build Top-3 + "อื่นๆ (+N)" rollup (max 4 visible items, max 4 slices)
        int catCount = sortedCats.size();
        int shownSlots = Math.min(4, catCount);
        boolean hasOtherRollup = catCount > 4;
        long[] sliceVals = new long[shownSlots];
        int[] sliceCols = new int[shownSlots];
        String[] slotLabels = new String[shownSlots];
        String[] slotKeys = new String[shownSlots];
        if (!hasOtherRollup) {
          for (int i = 0; i < shownSlots; i++) {
            String k = sortedCats.get(i).getKey();
            sliceVals[i] = sortedCats.get(i).getValue();
            sliceCols[i] = BOTANICAL_RING[i];
            slotKeys[i] = k;
            slotLabels[i] = FILTER_NONE.equals(k) ? t("ไม่ระบุ", "None") : k;
          }
        } else {
          for (int i = 0; i < 3; i++) {
            String k = sortedCats.get(i).getKey();
            sliceVals[i] = sortedCats.get(i).getValue();
            sliceCols[i] = BOTANICAL_RING[i];
            slotKeys[i] = k;
            slotLabels[i] = FILTER_NONE.equals(k) ? t("ไม่ระบุ", "None") : k;
          }
          long restSum = 0;
          for (int i = 3; i < catCount; i++) restSum += sortedCats.get(i).getValue();
          sliceVals[3] = restSum;
          sliceCols[3] = BOTANICAL_RING[4];
          slotKeys[3] = "";
          slotLabels[3] = t("อื่นๆ (+" + (catCount - 3) + ")", "Other (+" + (catCount - 3) + ")");
        }

        // Compact Side-by-Side Body: Rounded Botanical Donut (Left) + Top Category List (Right)
        SwipeLinearLayout chartRow =
            new SwipeLinearLayout(
                this,
                stepOverviewMonth,
                () -> openExpenseAnalytics(rows, activeScope, 0));
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(-1, -2);
        crLp.setMargins(0, dp(10), 0, dp(4));

        String compactCenterAmt =
            (scopeExpTotal % 100 == 0 || scopeExpTotal >= 100000)
                ? "฿" + String.format(Locale.US, "%,d", Math.round(scopeExpTotal / 100.0))
                : baht(scopeExpTotal);
        DonutRingView ring =
            new DonutRingView(
                this,
                sliceVals,
                sliceCols,
                compactCenterAmt,
                momShort,
                momSubColor,
                true);
        LinearLayout.LayoutParams ringLp = new LinearLayout.LayoutParams(dp(124), dp(124));
        ringLp.setMargins(0, 0, dp(14), 0);
        chartRow.addView(ring, ringLp);

        LinearLayout catCol = new LinearLayout(this);
        catCol.setOrientation(LinearLayout.VERTICAL);
        if (shownSlots == 0) {
          TextView emptyTv = new TextView(this);
          emptyTv.setText(t("ยังไม่มีรายจ่ายในช่วงนี้", "No expenses in this period"));
          emptyTv.setTextSize(13);
          emptyTv.setTextColor(0xff6b7b75);
          catCol.addView(emptyTv, -1, -2);
        } else {
          for (int i = 0; i < shownSlots; i++) {
            final String slotKey = slotKeys[i];
            final boolean isOtherSlot = hasOtherRollup && i == 3;
            int pct = scopeExpTotal > 0 ? (int) Math.round(sliceVals[i] * 100.0 / scopeExpTotal) : 0;
            String shortAmt =
                (sliceVals[i] % 100 == 0 || sliceVals[i] >= 100000)
                    ? "฿" + String.format(Locale.US, "%,d", Math.round(sliceVals[i] / 100.0))
                    : baht(sliceVals[i]);

            LinearLayout cRow = row();
            cRow.setPadding(dp(2), dp(5), dp(2), dp(5));
            cRow.setOnClickListener(
                v -> {
                  if (isOtherSlot) {
                    openExpenseAnalytics(rows, activeScope, 0);
                  } else {
                    openFilteredEntries(curM, slotKey, "", activeScope, "expense", this::render);
                  }
                });
            View dot = new View(this);
            style(dot, sliceCols[i], 6, 0);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
            dotLp.setMargins(0, 0, dp(7), 0);
            cRow.addView(dot, dotLp);

            TextView nm = new TextView(this);
            nm.setText(slotLabels[i]);
            nm.setTextSize(12.5f);
            nm.setTextColor(0xff141d1a);
            nm.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            nm.setSingleLine(true);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            cRow.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));

            TextView valTv = new TextView(this);
            valTv.setText(shortAmt);
            valTv.setTextSize(12.5f);
            valTv.setTextColor(0xff141d1a);
            valTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            valTv.setPadding(dp(6), 0, 0, 0);
            cRow.addView(valTv, -2, -2);

            TextView pctTv = new TextView(this);
            pctTv.setText(pct + "%");
            pctTv.setTextSize(11);
            pctTv.setTextColor(0xff6b7b75);
            pctTv.setPadding(dp(4), 0, 0, 0);
            cRow.addView(pctTv, -2, -2);

            catCol.addView(cRow, -1, -2);
          }
        }
        chartRow.addView(catCol, new LinearLayout.LayoutParams(0, -2, 1));

        if (monthSwipeAnimDir != 0) {
          chartRow.setTranslationX(monthSwipeAnimDir > 0 ? dp(28) : -dp(28));
          chartRow.setAlpha(0.35f);
          chartRow.animate().translationX(0f).alpha(1f).setDuration(190).start();
          monthSwipeAnimDir = 0;
        }
        hero.addView(chartRow, crLp);

        // Clean footer row: scope hint (left) + "รายละเอียด →" CTA (right)
        View footDiv = new View(this);
        footDiv.setBackgroundColor(0xffedf3f0);
        LinearLayout.LayoutParams fdLp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        fdLp.setMargins(0, dp(8), 0, dp(8));
        hero.addView(footDiv, fdLp);

        LinearLayout footRow = row();
        TextView scopeHint = new TextView(this);
        scopeHint.setText(
            activeScope.isEmpty()
                ? t(
                    "รวมทุกคนในกลุ่ม • ปัดซ้าย-ขวาเปลี่ยนเดือน",
                    "Whole group • Swipe to change month")
                : t(
                    "เฉพาะส่วนที่ฉันรับผิดชอบ • ปัดเปลี่ยนเดือน",
                    "Your share • Swipe to change month"));
        scopeHint.setTextSize(11.5f);
        scopeHint.setTextColor(0xff6b7b75);
        scopeHint.setSingleLine(true);
        scopeHint.setEllipsize(android.text.TextUtils.TruncateAt.END);
        footRow.addView(scopeHint, new LinearLayout.LayoutParams(0, -2, 1));

        TextView detailLink = new TextView(this);
        detailLink.setText(t("รายละเอียด →", "Details →"));
        detailLink.setTextSize(12.5f);
        detailLink.setTextColor(0xff006b5b);
        detailLink.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        detailLink.setPadding(dp(8), dp(2), 0, dp(2));
        detailLink.setOnClickListener(v -> openExpenseAnalytics(rows, activeScope, 0));
        footRow.addView(detailLink, -2, -2);
        hero.addView(footRow, -1, -2);

        // Auto-hide Compact 3-Column Cash Flow Strip (visible whenever active scope has income)
        if (scopeIncome > 0) {
          View cfDiv = new View(this);
          cfDiv.setBackgroundColor(0xffedf3f0);
          LinearLayout.LayoutParams cdLp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
          cdLp.setMargins(0, dp(8), 0, dp(10));
          hero.addView(cfDiv, cdLp);

          long netFlow = scopeIncome - scopeExpTotal;
          int savePct = (int) Math.round(netFlow * 100.0 / scopeIncome);
          LinearLayout cfStrip = row();

          LinearLayout cIn = new LinearLayout(this);
          cIn.setOrientation(LinearLayout.VERTICAL);
          cIn.setGravity(Gravity.CENTER);
          cIn.setPadding(dp(6), dp(8), dp(6), dp(8));
          style(cIn, 0xffedf8f3, 14, 0);
          cIn.setOnClickListener(v -> openExpenseAnalytics(rows, activeScope, 1));
          TextView cInL = line(cIn, t("รายรับ", "Income"), 11.5f);
          cInL.setTextColor(0xff3f5e53);
          cInL.setGravity(Gravity.CENTER);
          TextView cInV = line(cIn, "+" + baht(scopeIncome), 12.5f);
          cInV.setTextColor(0xff0f8a5f);
          cInV.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          cInV.setSingleLine();
          cInV.setGravity(Gravity.CENTER);
          LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(0, -2, 1);
          inLp.setMargins(0, 0, dp(4), 0);
          cfStrip.addView(cIn, inLp);

          LinearLayout cOut = new LinearLayout(this);
          cOut.setOrientation(LinearLayout.VERTICAL);
          cOut.setGravity(Gravity.CENTER);
          cOut.setPadding(dp(6), dp(8), dp(6), dp(8));
          style(cOut, 0xfff4f7f6, 14, 0);
          cOut.setOnClickListener(v -> openExpenseAnalytics(rows, activeScope, 0));
          TextView cOutL = line(cOut, t("รายจ่าย", "Expense"), 11.5f);
          cOutL.setTextColor(0xff4b5a55);
          cOutL.setGravity(Gravity.CENTER);
          TextView cOutV = line(cOut, baht(scopeExpTotal), 12.5f);
          cOutV.setTextColor(0xff141d1a);
          cOutV.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          cOutV.setSingleLine();
          cOutV.setGravity(Gravity.CENTER);
          LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(0, -2, 1);
          outLp.setMargins(dp(2), 0, dp(2), 0);
          cfStrip.addView(cOut, outLp);

          LinearLayout cNet = new LinearLayout(this);
          cNet.setOrientation(LinearLayout.VERTICAL);
          cNet.setGravity(Gravity.CENTER);
          cNet.setPadding(dp(6), dp(8), dp(6), dp(8));
          style(cNet, netFlow >= 0 ? 0xffe6f4ef : 0xfffff0ec, 14, 0);
          cNet.setOnClickListener(v -> openExpenseAnalytics(rows, activeScope, 2));
          TextView cNetL =
              line(
                  cNet,
                  netFlow >= 0
                      ? t("คงเหลือ " + savePct + "%", "Saved " + savePct + "%")
                      : t("เกินรายรับ", "Deficit"),
                  11.5f);
          cNetL.setTextColor(netFlow >= 0 ? 0xff005144 : 0xffc63d24);
          cNetL.setGravity(Gravity.CENTER);
          TextView cNetV =
              line(
                  cNet,
                  (netFlow > 0 ? "+" : (netFlow < 0 ? "-" : "")) + baht(Math.abs(netFlow)),
                  12.5f);
          cNetV.setTextColor(netFlow >= 0 ? 0xff006b5b : 0xffc63d24);
          cNetV.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          cNetV.setSingleLine();
          cNetV.setGravity(Gravity.CENTER);
          LinearLayout.LayoutParams netLp = new LinearLayout.LayoutParams(0, -2, 1);
          netLp.setMargins(dp(4), 0, 0, 0);
          cfStrip.addView(cNet, netLp);

          hero.addView(cfStrip, -1, -2);
        }

        // Approach A: Single-row compact Pending Slips banner
        LinearLayout slipBanner = card();
        slipBanner.setOrientation(LinearLayout.HORIZONTAL);
        slipBanner.setGravity(Gravity.CENTER_VERTICAL);
        slipBanner.setPadding(dp(14), dp(12), dp(14), dp(12));
        slipBanner.setOnClickListener(
            v -> {
              tab = 1;
              render();
              scroll.scrollTo(0, 0);
            });
        TextView sIco = new TextView(this);
        sIco.setText("🧾");
        sIco.setTextSize(16);
        sIco.setGravity(Gravity.CENTER);
        style(sIco, 0xffefe8fb, 14, 0);
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        siLp.setMargins(0, 0, dp(10), 0);
        slipBanner.addView(sIco, siLp);
        LinearLayout sMid = new LinearLayout(this);
        sMid.setOrientation(LinearLayout.VERTICAL);
        TextView sHead = new TextView(this);
        if (!dueConfirm.isEmpty() && (pdfPendingTotal > 0 || !inbox.isEmpty())) {
          sHead.setText(
              t(
                  "รายการประจำรอยืนยัน "
                      + dueConfirm.size()
                      + " • สลิป "
                      + (inbox.size() + pdfPendingTotal),
                  dueConfirm.size()
                      + " recurring due • "
                      + (inbox.size() + pdfPendingTotal)
                      + " slips"));
        } else if (!dueConfirm.isEmpty()) {
          sHead.setText(
              t(
                  "รายการประจำถึงกำหนด " + dueConfirm.size() + " รายการ",
                  dueConfirm.size() + " recurring due"));
        } else if (pdfPendingTotal > 0 && !inbox.isEmpty()) {
          sHead.setText(
              t(
                  "สลิป " + inbox.size() + " ใบ • บิลบัตร " + pdfPendingTotal + " รายการ",
                  inbox.size() + " slips • " + pdfPendingTotal + " bill items"));
        } else if (pdfPendingTotal > 0) {
          sHead.setText(
              t(
                  "บิลบัตรค้างตรวจ " + pdfPendingTotal + " รายการ",
                  "Pending card bill (" + pdfPendingTotal + ")"));
        } else {
          sHead.setText(
              t("สลิปรอตรวจ " + inbox.size() + " ใบ", "Pending slips (" + inbox.size() + ")"));
        }
        sHead.setTextSize(14.5f);
        sHead.setTextColor(0xff141d1a);
        sHead.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        sMid.addView(sHead, -2, -2);
        TextView sSub = new TextView(this);
        sSub.setText(
            !dueConfirm.isEmpty()
                ? t("แตะเพื่อยืนยันยอดและบันทึกเข้าชีต", "Tap to confirm amount and post to sheet")
                : (pdfPendingTotal > 0
                    ? t(
                        "แตะเพื่อทำต่อจากจุดเดิมหรือตรวจสลิป",
                        "Tap to resume bill review or check slips")
                    : t("แตะเพื่อตรวจสอบหรือนำเข้า PDF", "Tap to review slips or import PDF")));
        sSub.setTextSize(12);
        sSub.setTextColor(0xff55635d);
        sMid.addView(sSub, -2, -2);
        slipBanner.addView(sMid, new LinearLayout.LayoutParams(0, -2, 1));
        badge(slipBanner, t("ตรวจสอบ →", "Review →"), 0xffefe8fb, 0xff6246b0);

        // Approach A + 1: Unified "ยอดรอเคลียร์" card with clean tappable rows
        List<long[]> transfers = allTimeGroup.transfers();
        long settleTotal = 0;
        for (long[] tr : transfers) settleTotal += tr[2];
        if (!transfers.isEmpty()) {
          LinearLayout d = card();
          LinearLayout stHdr = row();
          TextView st = new TextView(this);
          st.setText(t("ยอดรอเคลียร์", "Balances to settle"));
          st.setTextSize(15);
          st.setTextColor(0xff141d1a);
          st.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          stHdr.addView(st, new LinearLayout.LayoutParams(0, -2, 1));
          String badgeTxt =
              transfers.size() == 1
                  ? t("1 รายการ", "1 item")
                  : t(
                      transfers.size() + " รายการ • " + baht(settleTotal),
                      transfers.size() + " items • " + baht(settleTotal));
          badge(stHdr, badgeTxt, 0xfffef1df, 0xffb25e09);
          d.addView(stHdr, -1, -2);
          for (long[] tr : transfers) {
            String fromWho = roster[(int) tr[0]], toWho = roster[(int) tr[1]];
            String trAmt = java.math.BigDecimal.valueOf(tr[2], 2).toPlainString();
            LinearLayout item = row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(14), dp(12), dp(12), dp(12));
            style(item, 0xfff4f8f6, 16, 0xffe4eeea);
            item.setOnClickListener(
                v -> {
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
            TextView who = new TextView(this);
            who.setText(fromWho + " → " + toWho);
            who.setTextSize(14);
            who.setTextColor(0xff141d1a);
            who.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            item.addView(who, new LinearLayout.LayoutParams(0, -2, 1));

            TextView amt = new TextView(this);
            amt.setText(baht(tr[2]));
            amt.setTextSize(14.5f);
            amt.setTextColor(0xff006b5b);
            amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            item.addView(amt, -2, -2);

            TextView chev = new TextView(this);
            chev.setText("›");
            chev.setTextSize(18);
            chev.setTextColor(0xff7b8d87);
            chev.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            chev.setPadding(dp(8), 0, 0, 0);
            item.addView(chev, -2, -2);

            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(-1, -2);
            iLp.setMargins(0, dp(8), 0, dp(2));
            d.addView(item, iLp);
          }
          TextView tapHint = new TextView(this);
          tapHint.setText(t("แตะรายการเพื่อบันทึกการคืนเงิน", "Tap a row to record settlement"));
          tapHint.setTextSize(11.5f);
          tapHint.setTextColor(0xff6b7b75);
          tapHint.setGravity(Gravity.CENTER);
          tapHint.setPadding(0, dp(6), 0, 0);
          d.addView(tapHint, -1, -2);
          if (pending > 0)
            muted(d, t("รอซิงก์ " + pending + " รายการ", pending + " pending sync"), 12);
        } else {
          LinearLayout settledCard = card();
          LinearLayout okRow = row();
          TextView okIcon = new TextView(this);
          okIcon.setText("✓");
          okIcon.setTextSize(13);
          okIcon.setTextColor(0xff006b5b);
          okIcon.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          okIcon.setGravity(Gravity.CENTER);
          style(okIcon, 0xffe6f4ef, 14, 0);
          LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(dp(28), dp(28));
          okLp.setMargins(0, 0, dp(8), 0);
          okRow.addView(okIcon, okLp);
          TextView okLbl = new TextView(this);
          okLbl.setText(t("โอนคืนครบแล้ว", "All settled"));
          okLbl.setTextSize(14);
          okLbl.setTextColor(0xff141d1a);
          okLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          okRow.addView(okLbl, new LinearLayout.LayoutParams(0, -2, 1));
          TextView okSub = new TextView(this);
          okSub.setText(
              pending > 0
                  ? t("รอซิงก์ " + pending + " รายการ", pending + " pending sync")
                  : t("ไม่มียอดค้าง", "No balance due"));
          okSub.setTextSize(12);
          okSub.setTextColor(0xff55635d);
          okRow.addView(okSub, -2, -2);
          settledCard.addView(okRow, -1, -2);
        }
        int maxRows = p.getInt("maxRows", 500);
        if (groupMode
            && p.getBoolean("owner", false)
            && rows.size() >= (int) (maxRows * 0.85)) {
          boolean isHubGrp = !p.getString("hubGroup", "").isEmpty();
          LinearLayout warn = card();
          badge(warn, t("ชีตใกล้เต็ม", "Sheet nearly full"), 0xfffef1df, 0xffb25e09);
          muted(
              warn,
              t(
                  "ใช้ไปแล้ว " + rows.size() + " / " + maxRows + " รายการ แนะนำขึ้นชีตใหม่",
                  "Used "
                      + rows.size()
                      + " / "
                      + maxRows
                      + " entries. Consider rolling over to a new sheet."),
              13);
          if (isHubGrp) {
            tonalButton(warn, t("ขึ้นชีตใหม่", "New sheet"), this::rolloverDialog);
          } else {
            tonalButton(
                warn,
                t("อัปเกรดเพื่อขึ้นชีตใหม่", "Upgrade to roll over"),
                this::migrateLegacyDialog);
          }
        }
        // Dual Quick-Add CTA: + Expense | + Income
        LinearLayout addRow = row();
        Button addExpBtn =
            button(addRow, t("＋ เพิ่มรายจ่าย", "＋ Add expense"), () -> edit(new JSONObject()));
        LinearLayout.LayoutParams aeLp = new LinearLayout.LayoutParams(0, -2, 1);
        aeLp.setMargins(0, dp(4), dp(5), dp(4));
        addExpBtn.setLayoutParams(aeLp);
        Button addIncBtn =
            pillButton(
                addRow,
                t("＋ เพิ่มรายรับ", "＋ Add income"),
                0xffe3f5ec,
                0xff0b714e,
                () -> {
                  try {
                    edit(new JSONObject().put("type", "income"));
                  } catch (Exception ignored) {
                  }
                });
        LinearLayout.LayoutParams aiLp = new LinearLayout.LayoutParams(0, -2, 1);
        aiLp.setMargins(dp(5), dp(4), 0, dp(4));
        addIncBtn.setLayoutParams(aiLp);
        body.addView(addRow, -1, -2);
      } else if (tab == 1) {
        LinearLayout ctrl = card();
        LinearLayout top = row();
        TextView title = new TextView(this);
        title.setText(t("รอตรวจ " + inbox.size() + " ใบ", inbox.size() + " to review"));
        title.setTextSize(17);
        title.setTextColor(0xff141d1a);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (slips.contains("since"))
          badge(top, t("สแกนอัตโนมัติ", "Auto-scan on"), 0xffe6f4ef, 0xff006b5b);
        ctrl.addView(top, -1, -2);
        if (!scanStatus.isEmpty()) muted(ctrl, scanStatus, 13);
        HorizontalScrollView actionsScroll = new HorizontalScrollView(this);
        actionsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = row();
        Button scanRcptBtn =
            chipButton(
                actions,
                t("ถ่ายใบเสร็จ", "Scan receipt"),
                0xff006b5b,
                0xffffffff,
                () -> launchReceiptCamera(null));
        setStartIcon(scanRcptBtn, R.drawable.ic_receipt_scan, 0xffffffff, 16);
        chipButton(
            actions,
            t("＋ เลือกรูป", "＋ Pick slip"),
            0xffe6f4ef,
            0xff005144,
            () ->
                startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE),
                    1));
        Button cardPdfBtn =
            chipButton(
                actions,
                t("บิลบัตร PDF", "Card PDF"),
                0xffefe8fb,
                0xff6246b0,
                () ->
                    startActivityForResult(
                        new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .setType("application/pdf")
                            .addCategory(Intent.CATEGORY_OPENABLE),
                        3));
        setStartIcon(cardPdfBtn, R.drawable.ic_card_pdf, 0xff6246b0, 16);
        chipButton(
            actions,
            t("ตั้งค่าสแกน", "Scan settings"),
            0xffe8f1ed,
            0xff1f332d,
            () -> {
              boolean bankOnly = slips.getBoolean("bankAlbumsOnly", false);
              String[] opts = {
                t("เริ่มสแกนตั้งแต่วันนี้", "Scan photos since today"),
                t("เริ่มสแกนย้อนหลัง 7 วัน", "Scan photos from last 7 days"),
                (bankOnly ? "✓ " : "   ")
                    + t(
                        "เฉพาะอัลบั้มธนาคาร (กันแคปหน้าจอหลุด)",
                        "Bank albums only (skip screenshots)"),
                (!bankOnly ? "✓ " : "   ")
                    + t(
                        "ทุกรูปในเครื่อง (รวม Screenshots)",
                        "All device photos (incl. Screenshots)")
              };
              new AlertDialog.Builder(this)
                  .setTitle(t("ตั้งค่าการสแกนสลิป", "Slip scan settings"))
                  .setItems(
                      opts,
                      (d, i) -> {
                        if (i == 0 || i == 1) {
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
                        } else {
                          boolean nextBankOnly = (i == 2);
                          slips.edit().putBoolean("bankAlbumsOnly", nextBankOnly).apply();
                          toast(
                              nextBankOnly
                                  ? t(
                                      "ตั้งเป็นสแกนเฉพาะอัลบั้มธนาคารแล้ว",
                                      "Set to scan bank albums only")
                                  : t(
                                      "ตั้งเป็นสแกนทุกรูปในเครื่องแล้ว",
                                      "Set to scan all device photos"));
                          render();
                        }
                      })
                  .show();
            });
        actionsScroll.addView(actions);
        LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(-1, -2);
        asLp.setMargins(0, dp(6), 0, dp(4));
        ctrl.addView(actionsScroll, asLp);
        muted(
            ctrl,
            t(
                "สแกนสลิปธนาคารไทยอัตโนมัติ หรือแชร์ PDF บิลบัตรเครดิตจากแอปธนาคาร / Gmail เข้า"
                    + " จดกัน ได้เลย",
                "Auto-scans Thai bank slips, or share credit card PDFs directly from bank apps /"
                    + " Gmail to JotGun"),
            12);
        if (slips.contains("since")) {
          boolean bankOnlyNow = slips.getBoolean("bankAlbumsOnly", false);
          muted(
              ctrl,
              t("เริ่มสแกน ", "Since ")
                  + Instant.ofEpochSecond(slips.getLong("since", 0))
                      .atZone(ZoneId.systemDefault())
                      .toLocalDate()
                  + (bankOnlyNow
                      ? t(" • เฉพาะอัลบั้มธนาคาร", " • Bank albums only")
                      : t(" • ทุกรูปในเครื่อง", " • All photos")),
              12);
          if (checkSelfPermission(permission())
              != android.content.pm.PackageManager.PERMISSION_GRANTED)
            muted(
                ctrl,
                canReadGallery(this)
                    ? t(
                        "Android ให้ดูเฉพาะรูปที่เลือก • กดตั้งค่าสแกนแล้วเลือก \"อนุญาตทั้งหมด\""
                            + " เพื่อสแกนอัตโนมัติ",
                        "Android only allows selected photos • Tap Scan settings and choose \"Allow"
                            + " all\" to auto-scan new slips")
                    : t(
                        "ยังไม่มีสิทธิ์อ่านคลังรูป • กดตั้งค่าสแกน",
                        "No gallery permission • Tap Scan settings"),
                12);
          LinearLayout scanBtns = row();
          tonalButton(scanBtns, t("สแกนเพิ่ม", "Scan now"), () -> scan(null));
          subtleButton(
              scanBtns,
              t("ปิดอัตโนมัติ", "Turn off"),
              () -> {
                slips.edit().remove("since").apply();
                render();
              });
          ctrl.addView(scanBtns, -1, -2);
        }
        if (!dueConfirm.isEmpty()) {
          TextView recHdr =
              line(
                  body,
                  t(
                      "รายการประจำถึงกำหนด (" + dueConfirm.size() + ")",
                      "Recurring due (" + dueConfirm.size() + ")"),
                  12.5f);
          recHdr.setTextColor(0xff006b5b);
          recHdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          recHdr.setPadding(dp(4), dp(4), dp(4), dp(2));
          for (Recurring.DueItem item : dueConfirm) {
            boolean isInc = "income".equals(item.rule.type);
            boolean isTrf = "transfer".equals(item.rule.type);
            int bg = isInc ? 0xffe5f7ef : isTrf ? 0xffeceffe : 0xfffdeceb;
            int fg = isInc ? 0xff0f8a5f : isTrf ? 0xff3b5ccc : 0xffc63d32;
            String ico = isInc ? "↙" : isTrf ? "⇄" : "↗";
            String sign = isInc ? "+" : isTrf ? "" : "-";

            LinearLayout rc = card();
            LinearLayout topR = row();
            TextView lead = new TextView(this);
            lead.setText(ico);
            lead.setTextSize(16);
            lead.setTextColor(fg);
            lead.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            lead.setGravity(Gravity.CENTER);
            style(lead, bg, 12, 0);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(dp(36), dp(36));
            lLp.setMargins(0, 0, dp(10), 0);
            topR.addView(lead, lLp);

            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView nm = new TextView(this);
            nm.setText(item.formattedDescription);
            nm.setTextSize(14.5f);
            nm.setTextColor(0xff141d1a);
            nm.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            mid.addView(nm, -1, -2);
            TextView sub = new TextView(this);
            sub.setText(
                t("กำหนด ", "Due ")
                    + shortThaiDate(item.date)
                    + (item.rule.category.isEmpty() ? "" : " • " + item.rule.category));
            sub.setTextSize(12);
            sub.setTextColor(0xff55635d);
            mid.addView(sub, -1, -2);
            topR.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));

            TextView av = new TextView(this);
            try {
              av.setText(sign + baht(cents(item.rule.amount)));
            } catch (Exception ignored) {
              av.setText(sign + "฿" + item.rule.amount);
            }
            av.setTextSize(14.5f);
            av.setTextColor(fg);
            av.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            topR.addView(av, -2, -2);
            rc.addView(topR, -1, -2);

            LinearLayout actRow = row();
            LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(-1, -2);
            arLp.setMargins(0, dp(8), 0, 0);
            chipButton(
                actRow,
                t("ยืนยัน / แก้ยอด", "Confirm / Edit"),
                0xff006b5b,
                0xffffffff,
                () -> {
                  try {
                    edit(buildRecurringRecord(item, p));
                  } catch (Exception ignored) {
                  }
                });
            chipButton(
                actRow,
                t("ข้ามเดือนนี้", "Skip month"),
                0xffe8f1ed,
                0xff46534e,
                () -> {
                  List<Recurring.Rule> rules = loadRecurringRules(p);
                  for (Recurring.Rule rr : rules) {
                    if (rr.id.equals(item.rule.id)) {
                      Recurring.markHandled(rr, item.month, false);
                      break;
                    }
                  }
                  saveRecurringRules(p, rules);
                  toast(t("ข้ามรายการประจำเดือนนี้แล้ว", "Skipped for this month"));
                  render();
                });
            rc.addView(actRow, arLp);
          }
        }
        if (!pdfDrafts.isEmpty()) {
          TextView draftHdr =
              line(body, t("บิลบัตรเครดิตค้างตรวจ", "Saved card bill drafts"), 12.5f);
          draftHdr.setTextColor(0xff46534e);
          draftHdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          draftHdr.setPadding(dp(4), dp(4), dp(4), dp(2));
          for (PdfVault.DraftStatement ds : pdfDrafts) {
            int pend = ds.pendingCount();
            int sav = ds.savedCount();
            int actionable = pend + sav;
            int pct = actionable == 0 ? 100 : Math.round((sav * 100f) / actionable);
            long pendSum = ds.pendingCents();

            LinearLayout dc = card();
            style(dc, 0xfff8fdfb, 22, 0xffb7dfd2);
            dc.setPadding(dp(14), dp(12), dp(14), dp(12));

            LinearLayout dTop = row();
            TextView dIco = new TextView(this);
            dIco.setText("📄");
            dIco.setTextSize(16);
            dIco.setGravity(Gravity.CENTER);
            style(dIco, 0xffe6f4ef, 14, 0);
            LinearLayout.LayoutParams icoLp = new LinearLayout.LayoutParams(dp(36), dp(36));
            icoLp.setMargins(0, 0, dp(10), 0);
            dTop.addView(dIco, icoLp);

            LinearLayout dTitleCol = new LinearLayout(this);
            dTitleCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout dTitleRow = row();
            TextView dTitle = new TextView(this);
            dTitle.setText(t("บิลบัตร • ", "Card bill • ") + ds.issuer);
            dTitle.setTextSize(14.5f);
            dTitle.setTextColor(0xff141d1a);
            dTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            dTitleRow.addView(dTitle, -2, -2);
            badge(
                dTitleRow,
                ds.usedAi ? "AI ✨" : t("ออฟไลน์", "Offline"),
                ds.usedAi ? 0xffefe8fb : 0xffe6f4ef,
                ds.usedAi ? 0xff6246b0 : 0xff006b5b);
            dTitleCol.addView(dTitleRow, -1, -2);
            TextView dFile = new TextView(this);
            dFile.setText(ds.fileName);
            dFile.setTextSize(11.5f);
            dFile.setTextColor(0xff55635d);
            dFile.setSingleLine();
            dFile.setEllipsize(android.text.TextUtils.TruncateAt.END);
            dTitleCol.addView(dFile, -1, -2);
            dTop.addView(dTitleCol, new LinearLayout.LayoutParams(0, -2, 1));

            TextView dPct = new TextView(this);
            dPct.setText(pct + "%");
            dPct.setTextSize(12);
            dPct.setTextColor(0xff006b5b);
            dPct.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            dPct.setPadding(dp(4), 0, dp(6), 0);
            dTop.addView(dPct, -2, -2);

            TextView dDel = new TextView(this);
            dDel.setText("✕");
            dDel.setTextSize(13);
            dDel.setTextColor(0xff6b7a74);
            dDel.setPadding(dp(6), dp(4), dp(4), dp(4));
            dDel.setOnClickListener(
                v -> {
                  if (pend == 0) {
                    PdfVault.deleteDraft(this, ds.id);
                    render();
                  } else {
                    new AlertDialog.Builder(this)
                        .setTitle(t("ลบบิลค้างตรวจนี้?", "Remove this bill draft?"))
                        .setMessage(
                            t(
                                "ยังมีรายการรอตรวจอีก "
                                    + pend
                                    + " รายการ (รายการที่บันทึกไปแล้วจะไม่ถูกลบ)",
                                pend
                                    + " item(s) still pending review (already saved entries will"
                                    + " remain intact)."))
                        .setPositiveButton(
                            t("ลบคิวนี้", "Remove"),
                            (d, w) -> {
                              PdfVault.deleteDraft(this, ds.id);
                              render();
                            })
                        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
                        .show();
                  }
                });
            dTop.addView(dDel, -2, -2);
            dc.addView(dTop, -1, -2);

            // Progress bar
            LinearLayout barTrack = new LinearLayout(this);
            barTrack.setOrientation(LinearLayout.HORIZONTAL);
            style(barTrack, 0xffe3efe9, 6, 0);
            LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(-1, dp(7));
            btLp.setMargins(0, dp(8), 0, dp(6));
            View barFill = new View(this);
            style(barFill, 0xff006b5b, 6, 0);
            barTrack.addView(barFill, new LinearLayout.LayoutParams(0, -1, Math.max(0.001f, pct)));
            if (pct < 100) {
              View barRest = new View(this);
              barTrack.addView(barRest, new LinearLayout.LayoutParams(0, -1, 100 - pct));
            }
            dc.addView(barTrack, btLp);

            LinearLayout dMeta = row();
            TextView dLeft = new TextView(this);
            dLeft.setText(
                pend > 0
                    ? t(
                        "เหลือรอตรวจ " + pend + " / " + actionable + " รายการ",
                        pend + " / " + actionable + " pending")
                    : t(
                        "✓ ตรวจครบแล้ว • บันทึก " + sav + " รายการ",
                        "✓ Completed • Saved " + sav));
            dLeft.setTextSize(12);
            dLeft.setTextColor(pend > 0 ? 0xff364540 : 0xff006b5b);
            dLeft.setTypeface(Typeface.DEFAULT, pend > 0 ? Typeface.NORMAL : Typeface.BOLD);
            dMeta.addView(dLeft, new LinearLayout.LayoutParams(0, -2, 1));
            if (pend > 0) {
              TextView dAmt = new TextView(this);
              dAmt.setText(baht(pendSum));
              dAmt.setTextSize(12.5f);
              dAmt.setTextColor(0xff006b5b);
              dAmt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              dMeta.addView(dAmt, -2, -2);
            }
            dc.addView(dMeta, -1, -2);

            LinearLayout dBtns = row();
            dBtns.setPadding(0, dp(8), 0, 0);
            Button resumeListBtn =
                button(
                    dBtns,
                    pend > 0
                        ? t("ทำต่อ (ลิสต์) →", "Resume list →")
                        : t("ดูสรุปบิล", "View summary"),
                    () -> reviewPdfDraft(ds, false));
            if (pend > 0) {
              ((LinearLayout.LayoutParams) resumeListBtn.getLayoutParams())
                  .setMargins(0, 0, dp(8), 0);
              Button focusBtn =
                  tonalButton(
                      dBtns,
                      t("⚡ ทีละใบ", "⚡ Focus"),
                      () -> reviewPdfDraft(ds, true));
              focusBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
            }
            dc.addView(dBtns, -1, -2);
          }
          if (!inbox.isEmpty()) {
            TextView slipHdr =
                line(
                    body,
                    t(
                        "สลิปรูปภาพรอตรวจ (" + inbox.size() + " ใบ)",
                        "Pending slip photos (" + inbox.size() + ")"),
                    12.5f);
            slipHdr.setTextColor(0xff46534e);
            slipHdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            slipHdr.setPadding(dp(4), dp(6), dp(4), dp(2));
          }
        }
        if (inbox.isEmpty() && pdfDrafts.isEmpty()) {
          LinearLayout empty = card();
          TextView emptyTv = muted(empty, t("ไม่มีสลิปรอตรวจ", "All caught up"), 13.5f);
          emptyTv.setGravity(Gravity.CENTER);
        }
        List<Statements.ExistingEntry> savedOnlyForDup = new ArrayList<>();
        if (!inbox.isEmpty()) {
          for (Statements.ExistingEntry e : collectAllExistingEntries()) {
            if (!"__slip__".equals(e.groupId)) savedOnlyForDup.add(e);
          }
        }
        for (JSONObject r : inbox) {
          LinearLayout c = card();
          LinearLayout head = row();
          boolean isRcpt = r.optBoolean("receipt", false);
          String bName = bankLabel(r.optString("bank"));
          if (isRcpt) {
            badge(head, t("🧾 ใบเสร็จ", "🧾 Receipt"), 0xffe6f4ef, 0xff006b5b);
          } else {
            badge(head, bName.isEmpty() ? "SLIP" : bName, 0xffefe8fb, 0xff6246b0);
          }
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
          String dest = r.optString("destination", r.optString("description", ""));
          TextView destTv = new TextView(this);
          destTv.setText(
              dest.isEmpty()
                  ? t("ยังไม่ระบุร้านค้า", "Add merchant")
                  : (isRcpt ? dest : t("จ่ายให้: ", "To: ") + dest));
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
          long slipCents = 0;
          try {
            if (!r.optString("amount").isEmpty()) slipCents = cents(r.optString("amount"));
          } catch (Exception ignored) {
          }
          Statements.ExistingEntry dupMatch =
              slipCents > 0
                  ? Statements.findDuplicateCandidate(
                      r.optString("date"),
                      slipCents,
                      dest,
                      r.optString("payment_method"),
                      r.optString("photo"),
                      savedOnlyForDup)
                  : null;
          if (dupMatch != null) {
            TextView dupNote = new TextView(this);
            dupNote.setText(
                t(
                    "⚠ อาจซ้ำกับที่บันทึกแล้ว: "
                        + dupMatch.description
                        + " ("
                        + dupMatch.date
                        + ")",
                    "⚠ Possible duplicate of: "
                        + dupMatch.description
                        + " ("
                        + dupMatch.date
                        + ")"));
            dupNote.setTextSize(11.5f);
            dupNote.setTextColor(0xff9c4a00);
            dupNote.setPadding(dp(10), dp(6), dp(10), dp(6));
            style(dupNote, 0xfffff4e3, 12, 0xfff5d7a8);
            LinearLayout.LayoutParams dnLp = new LinearLayout.LayoutParams(-1, -2);
            dnLp.setMargins(0, dp(2), 0, dp(6));
            c.addView(dupNote, dnLp);
          }
          LinearLayout btnRow = row();
          tonalButton(btnRow, t("ตรวจสอบ", "Review"), () -> edit(r));
          subtleButton(
              btnRow,
              dupMatch != null ? t("ข้าม (ซ้ำ)", "Skip dup") : t("ข้าม", "Skip"),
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
          t("↗ รายจ่าย", "↗ Expense"),
          t("↙ รายรับ", "↙ Income"),
          t("↩ คืนเงิน", "↩ Settle"),
          t("⇄ โอนเอง", "⇄ Transfer")
        };
        int[] filterColors = {0xff006b5b, 0xffc63d32, 0xff0f8a5f, 0xffb85d00, 0xff3b5ccc};
        for (int i = 0; i < filterLabels.length; i++) {
          int idx = i;
          boolean active = entryFilter == idx;
          int actBg = filterColors[idx];
          chipButton(
              filters,
              filterLabels[i],
              active ? actBg : 0xffffffff,
              active ? 0xffffffff : 0xff3f4d47,
              () -> {
                entryFilter = idx;
                conflictOnly = false;
                entryLimit = 100;
                render();
              });
        }
        chipButton(filters, t("รีเฟรช", "Refresh"), 0xffcdeee4, 0xff005144, this::sync);
        filterScroll.addView(filters);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-1, -2);
        fLp.setMargins(0, 0, 0, dp(10));
        body.addView(filterScroll, fLp);

        boolean hasDrill =
            !entryMonthFilter.isEmpty()
                || !entryCategoryFilter.isEmpty()
                || !entryMethodFilter.isEmpty()
                || !entryMemberFilter.isEmpty();
        if (hasDrill) {
          List<String> parts = new ArrayList<>();
          if (!entryCategoryFilter.isEmpty())
            parts.add(
                FILTER_NONE.equals(entryCategoryFilter)
                    ? t("ไม่ระบุหมวด", "No category")
                    : entryCategoryFilter);
          if (!entryMethodFilter.isEmpty())
            parts.add(
                FILTER_NONE.equals(entryMethodFilter)
                    ? t("ไม่ระบุวิธีจ่าย", "No method")
                    : methodLabel(entryMethodFilter));
          if (!entryMonthFilter.isEmpty()) parts.add(monthLabel(entryMonthFilter));
          if (!entryMemberFilter.isEmpty()) parts.add(entryMemberFilter);
          LinearLayout banner = row();
          banner.setPadding(dp(14), dp(10), dp(10), dp(10));
          style(banner, 0xff005144, 18, 0);
          TextView bTxt = new TextView(this);
          bTxt.setText(t("กรอง: ", "Filter: ") + String.join(" • ", parts));
          bTxt.setTextSize(12.5f);
          bTxt.setTextColor(0xffffffff);
          bTxt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          banner.addView(bTxt, new LinearLayout.LayoutParams(0, -2, 1));
          TextView clearBtn = new TextView(this);
          clearBtn.setText("✕");
          clearBtn.setTextSize(14);
          clearBtn.setTextColor(0xffffffff);
          clearBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          clearBtn.setPadding(dp(10), dp(3), dp(10), dp(3));
          style(clearBtn, 0x33ffffff, 14, 0);
          clearBtn.setOnClickListener(
              v -> {
                entryMonthFilter = "";
                entryCategoryFilter = "";
                entryMethodFilter = "";
                entryMemberFilter = "";
                entryFilter = 0;
                entryLimit = 100;
                render();
              });
          banner.addView(clearBtn, -2, -2);
          LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, -2);
          bLp.setMargins(0, 0, 0, dp(10));
          body.addView(banner, bLp);
        }

        if (conflictOnly)
          subtleButton(
              body,
              t("แสดงทั้งหมด", "Show all"),
              () -> {
                conflictOnly = false;
                render();
              });
        List<JSONObject> filtered = new ArrayList<>();
        for (JSONObject r : rows) {
          if (conflictOnly && !p.getBoolean("conflict-" + r.optString("id"), false)) continue;
          String type = r.optString("type");
          if (entryFilter == 1 && !"expense".equals(type)) continue;
          if (entryFilter == 2 && !"income".equals(type)) continue;
          if (entryFilter == 3 && !"settlement".equals(type)) continue;
          if (entryFilter == 4 && !"transfer".equals(type)) continue;
          if (hasDrill && "void".equals(r.optString("status"))) continue;
          if (!entryMonthFilter.isEmpty() && !r.optString("date").startsWith(entryMonthFilter))
            continue;
          if (!entryCategoryFilter.isEmpty()) {
            String catVal = r.optString("category").trim();
            if (FILTER_NONE.equals(entryCategoryFilter)
                ? !catVal.isEmpty()
                : !entryCategoryFilter.equals(catVal)) continue;
          }
          if (!entryMethodFilter.isEmpty()) {
            String pmVal = r.optString("payment_method").trim();
            if (FILTER_NONE.equals(entryMethodFilter)
                ? !pmVal.isEmpty()
                : !entryMethodFilter.equals(pmVal)) continue;
          }
          if (!entryMemberFilter.isEmpty()
              && !Group.splitMembers(r.optString("split")).contains(entryMemberFilter)) continue;
          filtered.add(r);
        }
        if (filtered.isEmpty()) {
          LinearLayout empty = card();
          TextView emptyTv =
              muted(empty, t("ไม่พบรายการที่ตรงกับตัวกรอง", "No matching entries"), 13.5f);
          emptyTv.setGravity(Gravity.CENTER);
        }
        int shown = Math.min(entryLimit, filtered.size());
        for (int idx = 0; idx < shown; idx++) {
          JSONObject r = filtered.get(idx);
          String type = r.optString("type");
          boolean isInc = "income".equals(type);
          boolean opening = "opening".equals(type);
          boolean isSettle = opening || "settlement".equals(type);
          boolean isTrans = "transfer".equals(type);
          String id = r.getString("id");

          // Material Design 3 Semantic Color System (Style A: Clean Tonal Icon)
          String typeIcon = isInc ? "↙" : (isSettle ? "↩" : (isTrans ? "⇄" : "↗"));
          int typeFg =
              isInc
                  ? 0xff0f8a5f
                  : (isSettle ? 0xffb85d00 : (isTrans ? 0xff3b5ccc : 0xffc63d32));
          int typeBg =
              isInc
                  ? 0xffe5f7ef
                  : (isSettle ? 0xfffff2df : (isTrans ? 0xffeceffe : 0xfffdeceb));
          String amtSign = isInc ? "+" : ((!isSettle && !isTrans) ? "-" : "");

          LinearLayout c = card();
          LinearLayout outer = new LinearLayout(this);
          outer.setOrientation(LinearLayout.HORIZONTAL);
          outer.setGravity(Gravity.TOP);

          // Leading 38dp M3 Tonal Icon Container
          TextView leadIcon = new TextView(this);
          leadIcon.setText(typeIcon);
          leadIcon.setTextSize(17);
          leadIcon.setTextColor(typeFg);
          leadIcon.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          leadIcon.setGravity(Gravity.CENTER);
          style(leadIcon, typeBg, 14, 0);
          LinearLayout.LayoutParams liLp = new LinearLayout.LayoutParams(dp(38), dp(38));
          liLp.setMargins(0, dp(2), dp(11), 0);
          outer.addView(leadIcon, liLp);

          LinearLayout rightCol = new LinearLayout(this);
          rightCol.setOrientation(LinearLayout.VERTICAL);

          LinearLayout top = row();
          TextView desc = new TextView(this);
          desc.setText(r.optString("description"));
          desc.setTextSize(15);
          desc.setTextColor(0xff141d1a);
          desc.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          desc.setSingleLine();
          desc.setEllipsize(android.text.TextUtils.TruncateAt.END);
          top.addView(desc, new LinearLayout.LayoutParams(0, -2, 1));
          TextView amt = new TextView(this);
          amt.setText(amtSign + baht(cents(r.getString("amount"))));
          amt.setTextSize(15);
          amt.setTextColor(typeFg);
          amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          amt.setPadding(dp(8), 0, 0, 0);
          top.addView(amt, -2, -2);
          rightCol.addView(top, -1, -2);

          LinearLayout metaRow = row();
          metaRow.setPadding(0, dp(4), 0, dp(2));
          String catName = r.optString("category");
          if (isInc)
            badge(
                metaRow,
                catName.isEmpty() ? t("รายรับ", "Income") : t("รายรับ • ", "Income • ") + catName,
                typeBg,
                typeFg);
          else if (opening) badge(metaRow, t("ยอดยกมา", "Opening balance"), typeBg, typeFg);
          else if (isSettle) badge(metaRow, t("คืนเงิน", "Settle"), typeBg, typeFg);
          else if (isTrans) badge(metaRow, t("โอนเอง", "Transfer"), typeBg, typeFg);
          else
            badge(metaRow, catName.isEmpty() ? t("รายจ่าย", "Expense") : catName, typeBg, typeFg);
          if (Recurring.isRecurringRecordId(r.optString("id"))) {
            boolean isFuture = r.optString("date").compareTo(LocalDate.now().toString()) > 0;
            badge(
                metaRow,
                isFuture ? t("↻ ล่วงหน้า", "↻ Upcoming") : t("↻ ประจำ", "↻ Recurring"),
                isFuture ? 0xffe6f4ef : 0xffedf4f1,
                isFuture ? 0xff006b5b : 0xff46534e);
          }
          TextView subMeta = new TextView(this);
          subMeta.setText(
              isInc
                  ? (r.optString("date") + " • " + t("เข้าบัญชี ", "To ") + r.optString("paid_by"))
                  : (r.optString("date")
                      + " • "
                      + r.optString("paid_by")
                      + t(" จ่าย • ", " paid • ")
                      + describe(r)));
          subMeta.setTextSize(12);
          subMeta.setTextColor(0xff55635d);
          subMeta.setSingleLine();
          subMeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
          metaRow.addView(subMeta, new LinearLayout.LayoutParams(0, -2, 1));
          rightCol.addView(metaRow, -1, -2);

          muted(
              rightCol,
              r.optString("source")
                  + (r.optString("payment_method").isEmpty()
                      ? ""
                      : " • " + methodLabel(r.optString("payment_method")))
                  + (r.optString("bank").isEmpty() ? "" : " • " + bankLabel(r.optString("bank")))
                  + (r.optString("status").equals("void") ? t(" • ยกเลิก", " • Void") : ""),
              11.5f);
          outer.addView(rightCol, new LinearLayout.LayoutParams(0, -2, 1));
          c.addView(outer, -1, -2);
          if (opening) continue;
          if (p.getBoolean("conflict-" + id, false)) {
            JSONObject remote = null;
            for (int i = 0; i < cache.length(); i++) {
              JSONObject candidate = cache.getJSONObject(i);
              if (id.equals(candidate.optString("id"))) {
                remote = candidate;
                break;
              }
            }
            String sheetInfo =
                remote == null
                    ? t("ไม่พบรายการในชีต", "Missing on Sheet")
                    : remote.optString("description")
                        + " • ฿"
                        + remote.optString("amount")
                        + " • "
                        + remote.optString("date")
                        + " • "
                        + remote.optString("paid_by")
                        + " • "
                        + remote.optString("split")
                        + " • "
                        + remote.optString("note");
            muted(c, t("ข้อมูลในชีต • ", "Sheet • ") + sheetInfo, 13);
            pillButton(
                c,
                t("ข้อมูลขัดแย้ง • ตรวจ", "Conflict • Review"),
                0xfffde8e8,
                0xffb42318,
                () ->
                    new AlertDialog.Builder(this)
                        .setMessage(
                            t(
                                "เก็บสำเนาในตั้งค่าและใช้ข้อมูลล่าสุดจากชีต?",
                                "Keep a copy in Settings and use the latest Sheet data?"))
                        .setPositiveButton(
                            t("ใช้ชีต", "Use Sheet"),
                            (d, i) -> {
                              p.edit()
                                  .putString("held-out-" + id, r.toString())
                                  .remove("out-" + id)
                                  .remove("conflict-" + id)
                                  .apply();
                              render();
                            })
                        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
                        .show());
          } else if (p.contains("out-" + id) && p.contains("url"))
            muted(c, t("รอซิงก์", "Pending sync"), 12);
          else c.setOnClickListener(v -> edit(r));
        }
        if (shown < filtered.size()) {
          tonalButton(
              body,
              t(
                  "ดูเพิ่ม (" + (filtered.size() - shown) + ")",
                  "Load more (" + (filtered.size() - shown) + ")"),
              () -> {
                entryLimit += 100;
                render();
              });
        }
      } else {
        // 1. Unified Group Management Card (Top Card: Active Group + Members + Google Sheets & Actions)
        LinearLayout grpCard = card();
        LinearLayout grpHead = row();
        TextView grpTitle = new TextView(this);
        grpTitle.setText(t("จัดการกลุ่ม", "Group Management"));
        grpTitle.setTextSize(15.5f);
        grpTitle.setTextColor(0xff141d1a);
        grpTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        grpHead.addView(grpTitle, new LinearLayout.LayoutParams(0, -2, 1));
        boolean hubOn = Groups.hasHub(this);
        badge(
            grpHead,
            hubOn
                ? t("เชื่อมต่อแล้ว", "Connected")
                : (groupMode ? t("เชื่อมชีตแล้ว", "Sheet linked") : t("โหมดส่วนตัว", "Local mode")),
            (hubOn || groupMode) ? 0xffe6f4ef : 0xffe8f1ed,
            (hubOn || groupMode) ? 0xff006b5b : 0xff55635d);
        grpCard.addView(grpHead, -1, -2);

        // Active group summary box
        LinearLayout gBox = row();
        gBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        style(gBox, 0xfff4faf7, 16, 0xffe3efea);
        LinearLayout gLeft = new LinearLayout(this);
        gLeft.setOrientation(LinearLayout.VERTICAL);
        TextView gSub = line(gLeft, t("กลุ่มปัจจุบัน", "Current group"), 11.5f);
        gSub.setTextColor(0xff55635d);
        TextView gName = line(gLeft, activeGroup.name, 14.5f);
        gName.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        gBox.addView(gLeft, new LinearLayout.LayoutParams(0, -2, 1));
        if (groupMode) {
          int maxR = p.getInt("maxRows", 500);
          LinearLayout gRight = new LinearLayout(this);
          gRight.setOrientation(LinearLayout.VERTICAL);
          gRight.setGravity(Gravity.END);
          TextView uLbl = line(gRight, t("ความจุชีต", "Sheet usage"), 11.5f);
          uLbl.setTextColor(0xff55635d);
          uLbl.setGravity(Gravity.END);
          TextView uVal =
              line(gRight, rows.size() + " / " + maxR + t(" รายการ", " rows"), 12.5f);
          uVal.setTextColor(0xff006b5b);
          uVal.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          uVal.setGravity(Gravity.END);
          gBox.addView(gRight, -2, -2);
        }
        LinearLayout.LayoutParams gbLp = new LinearLayout.LayoutParams(-1, -2);
        gbLp.setMargins(0, dp(8), 0, dp(6));
        grpCard.addView(gBox, gbLp);

        LinearLayout grpPrimary = row();
        if (hubOn) button(grpPrimary, t("＋ สร้างกลุ่ม", "＋ New group"), this::createGroupDialog);
        tonalButton(grpPrimary, t("สลับกลุ่ม", "Switch group"), this::openGroupSwitcher);
        grpCard.addView(grpPrimary, -1, -2);

        // Divider + Members inside Group Management
        View divMem = new View(this);
        divMem.setBackgroundColor(0xffe8f0ec);
        LinearLayout.LayoutParams dmLp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        dmLp.setMargins(0, dp(10), 0, dp(8));
        grpCard.addView(divMem, dmLp);

        LinearLayout memHead = row();
        TextView memTitle = new TextView(this);
        memTitle.setText(t("สมาชิกในกลุ่ม", "Members"));
        memTitle.setTextSize(13);
        memTitle.setTextColor(0xff46534e);
        memTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        memHead.addView(memTitle, new LinearLayout.LayoutParams(0, -2, 1));
        badge(memHead, names().length + " / 5", 0xffe8f1ed, 0xff46534e);
        grpCard.addView(memHead, -1, -2);

        String[] mems = names();
        FlowLayout memFlow = new FlowLayout(this);
        memFlow.setPadding(0, dp(6), 0, dp(4));
        for (int i = 0; i < mems.length; i++) {
          String name = mems[i];
          LinearLayout chip = row();
          chip.setPadding(dp(5), dp(5), dp(11), dp(5));
          style(chip, 0xfff4f8f6, 20, 0xffe1ece7);
          TextView av = new TextView(this);
          av.setText(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT));
          av.setTextSize(11.5f);
          av.setTextColor(0xffffffff);
          av.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          av.setGravity(Gravity.CENTER);
          style(av, RING_COLORS[i % RING_COLORS.length], 12, 0);
          LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(24), dp(24));
          avLp.setMargins(0, 0, dp(6), 0);
          chip.addView(av, avLp);
          TextView mn = new TextView(this);
          mn.setText(name + (p.getBoolean("owner", false) ? "  ✎" : ""));
          mn.setTextSize(13);
          mn.setTextColor(0xff141d1a);
          mn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          chip.addView(mn, -2, -2);
          if (p.getBoolean("owner", false)) chip.setOnClickListener(v -> invite(name));
          memFlow.addView(chip);
        }
        grpCard.addView(memFlow, -1, -2);

        LinearLayout invRow = row();
        if (p.getBoolean("owner", false))
          tonalButton(
              invRow,
              names().length == 5
                  ? t("ส่งคำเชิญซ้ำ", "Resend invite")
                  : t("＋ เชิญสมาชิก", "＋ Invite"),
              () -> invite(""));
        else if (!p.contains("sheet"))
          tonalButton(invRow, t("แก้ไขชื่อ", "Edit names"), this::localNames);
        subtleButton(invRow, t("วางลิงก์เชิญ", "Paste invite link"), this::paste);
        grpCard.addView(invRow, -1, -2);

        // Divider + Google Sheets & Group Maintenance
        View divSh = new View(this);
        divSh.setBackgroundColor(0xffe8f0ec);
        LinearLayout.LayoutParams dsLp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        dsLp.setMargins(0, dp(10), 0, dp(8));
        grpCard.addView(divSh, dsLp);

        TextView shSub =
            line(grpCard, t("Google Sheets & ตั้งค่ากลุ่ม", "Google Sheets & Group Settings"), 13);
        shSub.setTextColor(0xff46534e);
        shSub.setTypeface(Typeface.DEFAULT, Typeface.BOLD);

        if (p.contains("sheet") || (groupMode && p.getBoolean("owner", false))) {
          LinearLayout shRow1 = row();
          if (p.contains("sheet"))
            subtleButton(
                shRow1,
                t("เปิดชีต", "Open Sheet"),
                () ->
                    startActivity(
                        new Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse(
                                "https://docs.google.com/spreadsheets/d/"
                                    + p.getString("sheet", "")
                                    + "/edit"))));
          if (groupMode && p.getBoolean("owner", false) && !p.getString("hubGroup", "").isEmpty())
            subtleButton(shRow1, t("เปลี่ยนชื่อกลุ่ม", "Rename group"), this::renameGroupDialog);
          grpCard.addView(shRow1, -1, -2);
        }

        LinearLayout shRow2 = row();
        if (groupMode && p.getBoolean("owner", false)) {
          if (!p.getString("hubGroup", "").isEmpty()) {
            subtleButton(shRow2, t("ขึ้นชีตใหม่", "New sheet"), this::rolloverDialog);
          } else {
            tonalButton(
                shRow2,
                t("อัปเกรดระบบกลุ่ม", "Upgrade group"),
                this::migrateLegacyDialog);
          }
        }
        subtleButton(
            shRow2,
            hubOn ? t("ตั้งค่าเชื่อมต่อ", "Connection") : t("เชื่อมชีต", "Connect Sheets"),
            this::setupHubWizard);
        grpCard.addView(shRow2, -1, -2);

        LinearLayout shRow3 = row();
        subtleButton(shRow3, t("สำรองข้อมูล", "Export backup"), this::exportBackupDialog);
        if (groupMode && p.getBoolean("owner", false)) {
          subtleButton(shRow3, t("กู้ชีตใหม่", "Recover sheet"), this::recoverSheetDialog);
        }
        grpCard.addView(shRow3, -1, -2);
        if (groupMode) {
          LinearLayout syncCard = card();
          int max = p.getInt("maxRows", 500), count = p.getInt("remoteCount", cache.length());
          int conflicts = 0;
          for (String k : p.getAll().keySet())
            if (k.startsWith("conflict-") && p.contains("out-" + k.substring(9))) conflicts++;
          JSONArray bad = new JSONArray(p.getString("badRows", "[]"));
          long last = p.getLong("lastSync", 0);
          boolean ok = p.getBoolean("syncOk", false);
          line(syncCard, t("การซิงก์ข้อมูล", "Sync status"), 18);
          badge(
              syncCard,
              syncing
                  ? t("กำลังซิงก์", "Syncing")
                  : ok ? t("เชื่อมต่อแล้ว", "Connected") : t("รอการเชื่อมต่อ", "Waiting for sync"),
              ok ? 0xffedf8f3 : 0xfffff4e3,
              ok ? 0xff10654a : 0xff955500);
          muted(
              syncCard,
              t("สำเร็จล่าสุด • ", "Last success • ")
                  + (last == 0
                      ? "—"
                      : new java.text.SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)
                          .format(new Date(last))),
              13);
          line(syncCard, t("รายการบนชีต ", "Sheet entries ") + count + " / " + max, 15);
          ProgressBar usage =
              new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
          usage.setMax(max);
          usage.setProgress(count);
          syncCard.addView(usage, -1, dp(14));
          line(
              syncCard,
              t("รอส่ง ", "Pending ")
                  + Math.max(0, pending - conflicts)
                  + t(" • ขัดแย้ง ", " • Conflicts ")
                  + conflicts
                  + t(" • แถวผิดปกติ ", " • Invalid rows ")
                  + bad.length(),
              14);
          if (bad.length() > 0) muted(syncCard, bad.toString(), 13);
          if (conflicts > 0)
            subtleButton(
                syncCard,
                t("ดูรายการขัดแย้ง", "Review conflicts"),
                () -> {
                  tab = 2;
                  resetViewFilters();
                  conflictOnly = true;
                  render();
                  scroll.scrollTo(0, 0);
                });
          if (!ok && p.contains("retryAt"))
            muted(
                syncCard,
                t("ลองอัตโนมัติหลัง ", "Retry after ")
                    + new java.text.SimpleDateFormat("HH:mm:ss", Locale.US)
                        .format(new Date(p.getLong("retryAt", 0))),
                13);
          tonalButton(
              syncCard,
              t("ซิงก์ตอนนี้", "Sync now"),
              () -> {
                sync();
                render();
              });
          subtleButton(
              syncCard,
              t("ตรวจข้อมูลทั้งหมด", "Full check"),
              () -> {
                if (syncing) {
                  toast(t("กำลังซิงก์", "Syncing"));
                  return;
                }
                p.edit().remove("cursor").remove("fullCheck").apply();
                sync();
                render();
              });
        }

        if (groupMode) {
          try {
            JSONArray arch = new JSONArray(p.getString("archives", "[]"));
            if (arch.length() > 0) {
              muted(grpCard, t("ชีตเก่า", "Archive"), 12);
              for (int i = 0; i < arch.length(); i++) {
                JSONObject a = arch.getJSONObject(i);
                String aId = a.optString("sheetId"), aName = a.optString("name");
                if (aId.isEmpty()) continue;
                subtleButton(
                    grpCard,
                    aName,
                    () ->
                        startActivity(
                            new Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(
                                    "https://docs.google.com/spreadsheets/d/" + aId + "/edit"))));
              }
            }
          } catch (Exception ignored) {
          }
        }

        // 2. Categories Card (Dual Tabs: Expense Categories | Income Categories)
        LinearLayout catCard = card();
        boolean showIncCats = settingsCatTab == 1;
        List<String> expCatList = categories();
        List<String> incCatList = incomeCategories();
        List<String> activeCatList = showIncCats ? incCatList : expCatList;

        LinearLayout catHead = row();
        TextView catTitle = new TextView(this);
        catTitle.setText(t("หมวดหมู่", "Categories"));
        catTitle.setTextSize(15);
        catTitle.setTextColor(0xff141d1a);
        catTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        catHead.addView(catTitle, new LinearLayout.LayoutParams(0, -2, 1));
        badge(
            catHead,
            activeCatList.size() + t(" หมวด", " items"),
            showIncCats ? 0xffe6f5ee : 0xffe6f4ef,
            showIncCats ? 0xff0f8a5f : 0xff006b5b);
        catCard.addView(catHead, -1, -2);

        LinearLayout catSeg = row();
        catSeg.setPadding(dp(4), dp(4), dp(4), dp(4));
        style(catSeg, 0xffeef5f2, 18, 0);
        String[] catTabLabels = {
          t("หมวดรายจ่าย (" + expCatList.size() + ")", "Expense (" + expCatList.size() + ")"),
          t("หมวดรายรับ (" + incCatList.size() + ")", "Income (" + incCatList.size() + ")")
        };
        for (int i = 0; i < 2; i++) {
          int idx = i;
          boolean on = settingsCatTab == idx;
          TextView ct = new TextView(this);
          ct.setText(catTabLabels[i]);
          ct.setTextSize(12.5f);
          ct.setGravity(Gravity.CENTER);
          ct.setPadding(dp(6), dp(7), dp(6), dp(7));
          ct.setTextColor(on ? (idx == 1 ? 0xff0f8a5f : 0xff141d1a) : 0xff55635d);
          ct.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          style(ct, on ? 0xffffffff : 0x00000000, 14, 0);
          ct.setOnClickListener(
              v -> {
                settingsCatTab = idx;
                render();
              });
          catSeg.addView(ct, new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(-1, -2);
        csLp.setMargins(0, dp(8), 0, dp(4));
        catCard.addView(catSeg, csLp);

        FlowLayout catPreview = new FlowLayout(this);
        catPreview.setPadding(0, dp(4), 0, dp(4));
        for (String cname : activeCatList) {
          TextView pill = new TextView(this);
          pill.setText(cname);
          pill.setTextSize(12);
          pill.setTextColor(showIncCats ? 0xff0c724e : 0xff3f4d47);
          pill.setPadding(dp(10), dp(4), dp(10), dp(4));
          style(
              pill,
              showIncCats ? 0xffedf8f3 : 0xfff4f8f6,
              16,
              showIncCats ? 0xffcdeadd : 0xffe3ece8);
          catPreview.addView(pill);
        }
        catCard.addView(catPreview, -1, -2);
        pillButton(
            catCard,
            showIncCats
                ? t("แก้ไขหมวดรายรับ", "Edit income categories")
                : t("แก้ไขหมวดรายจ่าย", "Edit expense categories"),
            showIncCats ? 0xff0f8a5f : 0xff006b5b,
            0xffffffff,
            () -> manageCategories(showIncCats));
        if (groupMode) {
          String baseKey = showIncCats ? "groupIncomeCategories" : "groupCategories";
          String apiKey = showIncCats ? "incomeCategoryApi" : "categoryApi";
          String recvKey = showIncCats ? "incomeCategoriesReceived" : "categoriesReceived";
          String base = p.getString(baseKey, null);
          String info;
          if (!p.getBoolean(apiKey, base != null)) {
            info =
                p.contains(apiKey)
                    ? t(
                        "สคริปต์ไม่ส่งหมวด • ให้เจ้าของอัปเดต Code.gs และ Deploy เวอร์ชันใหม่ใน Web"
                            + " app เดิม",
                        "Script does not send categories • Owner must update Code.gs and deploy a"
                            + " new version in the same Web app")
                    : t(
                        "ยังไม่ได้รับหมวด • กดซิงก์อีกครั้ง",
                        "Categories not received yet • Tap Sync again");
          } else if ("[]".equals(base)) {
            info =
                t(
                    "ยังไม่มีหมวดกลาง • สมาชิกคนใดก็ได้เปิดแก้ไขหมวดแล้วบันทึก",
                    "No shared categories yet • Any member can edit categories and save");
          } else {
            long at = p.getLong(recvKey, 0);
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

        // 3. Hybrid Smart Slip OCR (Offline + Optional Gemini Vision API)
        LinearLayout aiCard = card();
        LinearLayout aiHead = row();
        TextView aiTitle = new TextView(this);
        aiTitle.setText(t("อ่านสลิปด้วย AI", "AI Slip Scan"));
        aiTitle.setTextSize(15);
        aiTitle.setTextColor(0xff141d1a);
        aiTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        aiHead.addView(aiTitle, new LinearLayout.LayoutParams(0, -2, 1));
        boolean aiOn = Gemini.isEnabled(this);
        badge(
            aiHead,
            aiOn ? t("เปิด AI ✨", "AI On ✨") : t("ออฟไลน์", "Offline"),
            aiOn ? 0xffefe8fb : 0xffe8f1ed,
            aiOn ? 0xff6246b0 : 0xff55635d);
        aiCard.addView(aiHead, -1, -2);
        muted(
            aiCard,
            t(
                "อ่านแบบออฟไลน์ได้เสมอ หากใส่ Gemini API Key"
                    + " จะช่วยอ่านชื่อร้านและเดาหมวดได้แม่นขึ้น (เข้ารหัสเก็บในเครื่อง)",
                "Offline OCR is always active. Add an optional Gemini API Key for high-accuracy"
                    + " merchant & category detection (encrypted on device)."),
            12.5f);
        LinearLayout aiBtns = row();
        if (Gemini.hasKey(this))
          tonalButton(
              aiBtns,
              aiOn ? t("ปิด AI ชั่วคราว", "Pause AI") : t("เปิด AI ✨", "Enable AI ✨"),
              () -> {
                Gemini.setEnabled(this, !aiOn);
                render();
              });
        button(
            aiBtns,
            Gemini.hasKey(this)
                ? t("เปลี่ยน API Key", "Update API Key")
                : t("ตั้งค่า API Key", "Set API Key"),
            this::configureGemini);
        aiCard.addView(aiBtns, -1, -2);

        // 3.5 Recurring Entries Card
        LinearLayout recCard = card();
        List<Recurring.Rule> recRules = loadRecurringRules(p);
        int activeRecCount = 0;
        for (Recurring.Rule rr : recRules) if (rr.enabled && !Recurring.isCompleted(rr)) activeRecCount++;
        LinearLayout recHead = row();
        TextView recTitle = new TextView(this);
        recTitle.setText(t("รายการประจำอัตโนมัติ", "Recurring entries"));
        recTitle.setTextSize(15);
        recTitle.setTextColor(0xff141d1a);
        recTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        recHead.addView(recTitle, new LinearLayout.LayoutParams(0, -2, 1));
        badge(
            recHead,
            activeRecCount > 0
                ? t(activeRecCount + " รายการ", activeRecCount + " active")
                : t("ยังไม่ตั้งค่า", "None"),
            activeRecCount > 0 ? 0xffe6f4ef : 0xffe8f1ed,
            activeRecCount > 0 ? 0xff006b5b : 0xff46534e);
        recCard.addView(recHead, -1, -2);
        muted(
            recCard,
            t(
                "ตั้งเงินเดือน ผ่อนรถ หรือค่าใช้จ่ายประจำ"
                    + " (เลือกลงอัตโนมัติต้นเดือนหรือรอยืนยันเมื่อถึงวัน)",
                "Schedule salary, installments, or fixed bills (auto-post monthly or confirm when"
                    + " due)"),
            12);
        LinearLayout recBtnRow = row();
        tonalButton(
            recBtnRow,
            t("จัดการรายการประจำ →", "Manage recurring →"),
            this::openRecurringManager);
        recCard.addView(recBtnRow, -1, -2);
        recCard.setOnClickListener(v -> openRecurringManager());

        // 4. PDF Passwords Card
        LinearLayout pdfCard = card();
        LinearLayout pdfHead = row();
        TextView pdfTitle = new TextView(this);
        pdfTitle.setText(t("รหัสผ่าน PDF", "PDF Passwords"));
        pdfTitle.setTextSize(15);
        pdfTitle.setTextColor(0xff141d1a);
        pdfTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        pdfHead.addView(pdfTitle, new LinearLayout.LayoutParams(0, -2, 1));
        List<PdfVault.SavedPassword> savedPwds = PdfVault.listPasswords(this);
        badge(
            pdfHead,
            t("จำไว้ " + savedPwds.size() + " รหัส", savedPwds.size() + " saved"),
            savedPwds.isEmpty() ? 0xffe8f1ed : 0xffefe8fb,
            savedPwds.isEmpty() ? 0xff46534e : 0xff6246b0);
        pdfCard.addView(pdfHead, -1, -2);
        muted(
            pdfCard,
            t(
                "จำรหัสเปิดไฟล์ PDF บิลบัตรเครดิตแบบเข้ารหัสในเครื่อง (Android KeyStore)",
                "Remembers credit card PDF passwords encrypted on-device (Android KeyStore)"),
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
              t(
                  "แผนผ่อนที่ข้าม (" + skippedPlans.size() + ")",
                  "Skipped plans (" + skippedPlans.size() + ")"),
              this::manageSkippedPlansDialog);
        }
        pdfCard.addView(pdfBtns, -1, -2);

        // 5. Language Card (Cleanly at bottom!)
        LinearLayout langCard = card();
        LinearLayout langRow = row();
        LinearLayout langLeft = new LinearLayout(this);
        langLeft.setOrientation(LinearLayout.VERTICAL);
        TextView langTitle = line(langLeft, t("ภาษา", "Language"), 14.5f);
        langTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView langSub = line(langLeft, t("เปลี่ยนภาษาแอป", "App display language"), 12);
        langSub.setTextColor(0xff55635d);
        langRow.addView(langLeft, new LinearLayout.LayoutParams(0, -2, 1));
        chipButton(
            langRow,
            t("ไทย ▾", "English ▾"),
            0xffe8f3ee,
            0xff005144,
            this::chooseLanguage);
        langCard.addView(langRow, -1, -2);

        LinearLayout about = card();
        muted(
            about,
            t(
                "รูปอยู่ในเครื่องเท่านั้น (ยกเว้นเมื่อเปิดโหมด AI อ่านสลิป) •"
                    + " แชร์ข้อมูลรายการผ่านชีตเมื่อเชื่อมต่อแล้ว\n"
                    + "Slip = สแกนสลิป  •  App = กรอกเอง  •  Sheet = เพิ่มในชีต",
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
            prefs
                .getString("categories", "อาหาร\nเดินทาง\nของใช้\nที่พัก\nสุขภาพ\nช้อปปิ้ง\nอื่น ๆ")
                .split("\n")));
  }

  static final String DEFAULT_INCOME_CATEGORIES =
      "เงินเดือน\nโบนัส\nรายได้เสริม\nดอกเบี้ย/ปันผล\nเงินคืน\nอื่น ๆ";

  List<String> incomeCategories() {
    return incomeCategories(p);
  }

  List<String> incomeCategories(SharedPreferences prefs) {
    return incomeCategories(prefs, prefs.getString("groupIncomeCategories", "[]"));
  }

  List<String> incomeCategories(String base) {
    return incomeCategories(p, base);
  }

  List<String> incomeCategories(SharedPreferences prefs, String base) {
    try {
      JSONArray shared = new JSONArray(base);
      List<String> values = new ArrayList<>();
      for (int i = 0; i < shared.length(); i++) values.add(shared.getString(i));
      if (!values.isEmpty()) return values;
    } catch (JSONException ignored) {
    }
    return new ArrayList<>(
        Arrays.asList(prefs.getString("incomeCategories", DEFAULT_INCOME_CATEGORIES).split("\n")));
  }

  void manageCategories() {
    manageCategories(false);
  }

  void manageCategories(boolean forIncome) {
    SharedPreferences prefs = p;
    boolean group = prefs.contains("sheet");
    String groupKey = forIncome ? "groupIncomeCategories" : "groupCategories";
    String apiKey = forIncome ? "incomeCategoryApi" : "categoryApi";
    String localKey = forIncome ? "incomeCategories" : "categories";
    String base = prefs.getString(groupKey, null);
    if (group && (base == null || !prefs.getBoolean(apiKey, true))) {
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
    List<String> curList =
        forIncome ? incomeCategories(group ? base : "[]") : categories(group ? base : "[]");
    input.setText(String.join("\n", curList));
    input.setMinLines(6);
    input.setGravity(Gravity.TOP);
    l.addView(input, -1, -2);
    if (group && !forIncome) {
      Set<String> old = new LinkedHashSet<>();
      for (SharedPreferences source :
          new SharedPreferences[] {prefs, getSharedPreferences("ledger", 0)}) {
        String local = source.getString(localKey, "");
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
                forIncome
                    ? t("แก้ไขหมวดรายรับ", "Edit income categories")
                    : t("แก้ไขหมวดรายจ่าย", "Edit expense categories"))
            .setView(form)
            .setPositiveButton(t("บันทึก", "Save"), null)
            .setNegativeButton(t("ยกเลิก", "Cancel"), null)
            .show();
    String[] editingBase = {base};
    String[] initial = {str(input)};
    if (group) {
      SharedPreferences.OnSharedPreferenceChangeListener listener =
          (source, key) -> {
            if (!groupKey.equals(key) || !dialog.isShowing() || !input.isEnabled()) return;
            String latest = prefs.getString(groupKey, null);
            if (latest == null || latest.equals(editingBase[0])) return;
            if (str(input).equals(initial[0])) {
              editingBase[0] = latest;
              initial[0] =
                  String.join("\n", forIncome ? incomeCategories(latest) : categories(latest));
              input.setText(initial[0]);
              toast(t("อัปเดตหมวดจากกลุ่มแล้ว", "Categories updated from group"));
            }
          };
      prefs.registerOnSharedPreferenceChangeListener(listener);
      dialog.setOnDismissListener(d -> prefs.unregisterOnSharedPreferenceChangeListener(listener));
      listener.onSharedPreferenceChanged(prefs, groupKey);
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
                        message =
                            Sync.saveCategories(
                                prefs, editingBase[0], new JSONArray(unique), forIncome);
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
                                  !editingBase[0].equals(prefs.getString(groupKey, null));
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
                  p.edit().putString(localKey, String.join("\n", unique));
              if (!forIncome) {
                for (String key : p.getAll().keySet())
                  if (key.startsWith("defaultCat:") && !unique.contains(p.getString(key, "")))
                    edit.remove(key);
              }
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
            "รับ API Key ฟรีได้ที่ aistudio.google.com • คีย์จะถูกเข้ารหัสเก็บในเครื่องนี้เท่านั้น"
                + " (เว้นว่างแล้วกดบันทึกเพื่อลบคีย์)",
            "Get a free API key at aistudio.google.com • Stored encrypted on this device only"
                + " (leave blank and save to remove)."),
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
                        ? t(
                            "บันทึก Gemini API Key และเปิดโหมด AI แล้ว ✨",
                            "Saved Gemini API Key & enabled AI ✨")
                        : t(
                            "ลบ Gemini API Key แล้ว (ใช้ออฟไลน์)",
                            "Removed Gemini API Key (offline mode)"));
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

  void openRecurringManager() {
    Dialog dlg = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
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

    Runnable[] rebuild = {null};
    LinearLayout topBar = row();
    topBar.setPadding(dp(14), dp(12), dp(14), dp(10));
    TextView backBtn = new TextView(this);
    backBtn.setText("←");
    backBtn.setTextSize(19);
    backBtn.setTextColor(0xff141d1a);
    backBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    backBtn.setGravity(Gravity.CENTER);
    style(backBtn, 0xffffffff, 16, 0xffe0eae6);
    backBtn.setOnClickListener(v -> dlg.dismiss());
    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(38), dp(38));
    bLp.setMargins(0, 0, dp(10), 0);
    topBar.addView(backBtn, bLp);

    LinearLayout titleCol = new LinearLayout(this);
    titleCol.setOrientation(LinearLayout.VERTICAL);
    TextView hdr = new TextView(this);
    hdr.setText(t("รายการประจำอัตโนมัติ", "Recurring entries"));
    hdr.setTextSize(17);
    hdr.setTextColor(0xff141d1a);
    hdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    titleCol.addView(hdr, -2, -2);
    TextView subHdr = new TextView(this);
    subHdr.setText(t("เก็บกฎในเครื่อง • กันลงซ้ำอัตโนมัติ", "Stored on-device • Auto deduped"));
    subHdr.setTextSize(11.5f);
    subHdr.setTextColor(0xff55635d);
    titleCol.addView(subHdr, -2, -2);
    topBar.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1));

    chipButton(
        topBar,
        t("＋ เพิ่ม", "＋ Add"),
        0xff006b5b,
        0xffffffff,
        () -> openRecurringEditor(null, () -> rebuild[0].run()));
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(this);
    LinearLayout content = new LinearLayout(this);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(14), dp(4), dp(14), dp(24));
    sv.addView(content, -1, -2);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    rebuild[0] =
        () -> {
          content.removeAllViews();
          List<Recurring.Rule> rules = loadRecurringRules(p);
          long incSum = 0, expSum = 0;
          for (Recurring.Rule r : rules) {
            if (!r.enabled || Recurring.isCompleted(r)) continue;
            try {
              long amtC = cents(r.amount);
              if ("income".equals(r.type)) incSum += amtC;
              else if ("expense".equals(r.type)) expSum += amtC;
            } catch (Exception ignored) {
            }
          }

          // Summary card
          LinearLayout sumCard = sheetCard(content);
          LinearLayout sumRow = row();
          LinearLayout incBox = new LinearLayout(this);
          incBox.setOrientation(LinearLayout.VERTICAL);
          incBox.setPadding(dp(12), dp(10), dp(12), dp(10));
          style(incBox, 0xffe5f7ef, 16, 0);
          TextView incL = line(incBox, t("↙ รายรับประจำ/เดือน", "↙ Monthly income"), 11.5f);
          incL.setTextColor(0xff3f5e53);
          TextView incV = line(incBox, "+" + baht(incSum), 16f);
          incV.setTextColor(0xff0f8a5f);
          incV.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, -2, 1);
          ilp.setMargins(0, 0, dp(4), 0);
          sumRow.addView(incBox, ilp);

          LinearLayout expBox = new LinearLayout(this);
          expBox.setOrientation(LinearLayout.VERTICAL);
          expBox.setPadding(dp(12), dp(10), dp(12), dp(10));
          style(expBox, 0xfffdeceb, 16, 0);
          TextView expL = line(expBox, t("↗ รายจ่ายประจำ/เดือน", "↗ Monthly expense"), 11.5f);
          expL.setTextColor(0xff6b4b48);
          TextView expV = line(expBox, "-" + baht(expSum), 16f);
          expV.setTextColor(0xffc63d32);
          expV.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, -2, 1);
          elp.setMargins(dp(4), 0, 0, 0);
          sumRow.addView(expBox, elp);
          sumCard.addView(sumRow, -1, -2);

          if (rules.isEmpty()) {
            LinearLayout emp = sheetCard(content);
            TextView et = line(emp, t("ยังไม่มีรายการประจำ", "No recurring rules yet"), 15f);
            et.setTextColor(0xff141d1a);
            et.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            muted(
                emp,
                t(
                    "กด \"＋ เพิ่ม\" ด้านบน เพื่อตั้งเงินเดือน ผ่อนรถ ค่าเน็ต"
                        + " หรือรายการที่โอนอัตโนมัติทุกเดือน",
                    "Tap \"＋ Add\" above to schedule salary, car installments, or monthly bills"),
                12.5f);
            return;
          }

          rules.sort(
              (a, b) -> {
                boolean ac = a.enabled && !Recurring.isCompleted(a);
                boolean bc = b.enabled && !Recurring.isCompleted(b);
                if (ac != bc) return ac ? -1 : 1;
                int da = a.endOfMonth ? 32 : a.dayOfMonth;
                int db = b.endOfMonth ? 32 : b.dayOfMonth;
                return Integer.compare(da, db);
              });

          LocalDate today = LocalDate.now();
          for (Recurring.Rule r : rules) {
            boolean isInc = "income".equals(r.type);
            boolean isTrf = "transfer".equals(r.type);
            boolean completed = Recurring.isCompleted(r);
            int bg = isInc ? 0xffe5f7ef : isTrf ? 0xffeceffe : 0xfffdeceb;
            int fg = isInc ? 0xff0f8a5f : isTrf ? 0xff3b5ccc : 0xffc63d32;
            String ico = isInc ? "↙" : isTrf ? "⇄" : "↗";
            String sign = isInc ? "+" : isTrf ? "" : "-";

            LinearLayout rc = sheetCard(content);
            if (!r.enabled || completed) rc.setAlpha(0.65f);

            LinearLayout topR = row();
            topR.setOnClickListener(v -> openRecurringEditor(r, () -> rebuild[0].run()));
            TextView lead = new TextView(this);
            lead.setText(ico);
            lead.setTextSize(16);
            lead.setTextColor(fg);
            lead.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            lead.setGravity(Gravity.CENTER);
            style(lead, bg, 12, 0);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(dp(38), dp(38));
            lLp.setMargins(0, 0, dp(10), 0);
            topR.addView(lead, lLp);

            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView nm = new TextView(this);
            nm.setText(r.description);
            nm.setTextSize(15);
            nm.setTextColor(0xff141d1a);
            nm.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            mid.addView(nm, -1, -2);
            String dayStr =
                r.endOfMonth
                    ? t("วันสิ้นเดือน", "End of month")
                    : t("ทุกวันที่ " + r.dayOfMonth, "Day " + r.dayOfMonth);
            String modeStr =
                r.autoPost
                    ? t("อัตโนมัติต้นเดือน", "Auto-post")
                    : t("รอยืนยันเมื่อถึงวัน", "Confirm when due");
            TextView meta = new TextView(this);
            meta.setText(dayStr + " • " + modeStr);
            meta.setTextSize(11.5f);
            meta.setTextColor(0xff55635d);
            mid.addView(meta, -1, -2);
            topR.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));

            TextView av = new TextView(this);
            try {
              av.setText(sign + baht(cents(r.amount)));
            } catch (Exception ignored) {
              av.setText(sign + "฿" + r.amount);
            }
            av.setTextSize(15);
            av.setTextColor(fg);
            av.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            topR.addView(av, -2, -2);
            rc.addView(topR, -1, -2);

            if (r.totalInstallments > 0) {
              LinearLayout progBox = new LinearLayout(this);
              progBox.setOrientation(LinearLayout.VERTICAL);
              progBox.setPadding(dp(10), dp(8), dp(10), dp(8));
              style(progBox, 0xfff4f8f6, 12, 0);
              LinearLayout pHead = row();
              int doneCount = Math.min(r.totalInstallments, Math.max(0, r.nextInstallment - 1));
              int remain = Math.max(0, r.totalInstallments - doneCount);
              TextView pLeft = new TextView(this);
              pLeft.setText(
                  completed
                      ? t(
                          "ผ่อนครบแล้ว ✓ (" + r.totalInstallments + "/" + r.totalInstallments + ")",
                          "Completed ✓ (" + r.totalInstallments + "/" + r.totalInstallments + ")")
                      : t(
                          "งวดถัดไป " + r.nextInstallment + " / " + r.totalInstallments,
                          "Next " + r.nextInstallment + " / " + r.totalInstallments));
              pLeft.setTextSize(11.5f);
              pLeft.setTextColor(0xff005144);
              pLeft.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              pHead.addView(pLeft, new LinearLayout.LayoutParams(0, -2, 1));
              TextView pRight = new TextView(this);
              pRight.setText(
                  completed
                      ? t("จบแล้ว", "Done")
                      : t("เหลือ " + remain + " งวด", remain + " left"));
              pRight.setTextSize(11.5f);
              pRight.setTextColor(0xff5c6b66);
              pHead.addView(pRight, -2, -2);
              progBox.addView(pHead, -1, -2);

              LinearLayout track = new LinearLayout(this);
              track.setOrientation(LinearLayout.HORIZONTAL);
              track.setWeightSum(100f);
              style(track, 0xffdce7e3, 6, 0);
              float pctW = Math.min(100f, Math.max(2f, (doneCount * 100f) / r.totalInstallments));
              View fill = new View(this);
              style(fill, 0xff006b5b, 6, 0);
              track.addView(fill, new LinearLayout.LayoutParams(0, dp(6), pctW));
              if (pctW < 100f)
                track.addView(new View(this), new LinearLayout.LayoutParams(0, dp(6), 100f - pctW));
              LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, dp(6));
              tLp.setMargins(0, dp(5), 0, 0);
              progBox.addView(track, tLp);

              LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(-1, -2);
              pbLp.setMargins(0, dp(8), 0, 0);
              rc.addView(progBox, pbLp);
            }

            View div = new View(this);
            div.setBackgroundColor(0xffeef4f1);
            LinearLayout.LayoutParams dvLp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
            dvLp.setMargins(0, dp(9), 0, dp(8));
            rc.addView(div, dvLp);

            LinearLayout foot = row();
            YearMonth nextYm = Recurring.nextDueMonth(r, today);
            String nextLabel =
                completed
                    ? t("ครบกำหนดแล้ว", "Completed")
                    : (nextYm != null
                        ? t("ถัดไป ", "Next ")
                            + shortThaiDate(
                                Recurring.scheduledDate(nextYm, r.dayOfMonth, r.endOfMonth))
                        : "");
            badge(foot, nextLabel, 0xffe6f4ef, 0xff006b5b);
            foot.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));

            if (!completed && nextYm != null) {
              chipButton(
                  foot,
                  t("ลงงวดนี้เลย", "Post now"),
                  0xfff4f8f6,
                  0xff141d1a,
                  () -> {
                    try {
                      LocalDate sched = Recurring.scheduledDate(nextYm, r.dayOfMonth, r.endOfMonth);
                      String recId = Recurring.recordId(r.id, nextYm);
                      int inst = r.totalInstallments > 0 ? r.nextInstallment : 0;
                      String desc =
                          Recurring.formattedDescription(r.description, inst, r.totalInstallments);
                      Recurring.DueItem dueNow =
                          new Recurring.DueItem(r, nextYm, sched, recId, inst, desc);
                      edit(buildRecurringRecord(dueNow, p), () -> rebuild[0].run());
                    } catch (Exception ignored) {
                    }
                  });
            }
            if (!completed) {
              chipButton(
                  foot,
                  r.enabled ? t("เปิดอยู่", "On") : t("หยุดพัก", "Paused"),
                  r.enabled ? 0xffcdeee4 : 0xffe8f1ed,
                  r.enabled ? 0xff005144 : 0xff5c6b66,
                  () -> {
                    List<Recurring.Rule> allRules = loadRecurringRules(p);
                    for (Recurring.Rule item : allRules) {
                      if (item.id.equals(r.id)) {
                        item.enabled = !item.enabled;
                        break;
                      }
                    }
                    saveRecurringRules(p, allRules);
                    rebuild[0].run();
                  });
            }
            rc.addView(foot, -1, -2);
          }
        };

    rebuild[0].run();
    dlg.setOnDismissListener(d -> render());
    dlg.setContentView(root);
    dlg.show();
  }

  void openRecurringEditor(Recurring.Rule existing, Runnable onChanged) {
    boolean isEdit = existing != null;
    Recurring.Rule draft = new Recurring.Rule();
    if (isEdit) {
      draft.id = existing.id;
      draft.type = existing.type;
      draft.description = existing.description;
      draft.amount = existing.amount;
      draft.category = existing.category;
      draft.paidBy = existing.paidBy;
      draft.split = existing.split;
      draft.paymentMethod = existing.paymentMethod;
      draft.bank = existing.bank;
      draft.note = existing.note;
      draft.dayOfMonth = existing.dayOfMonth;
      draft.endOfMonth = existing.endOfMonth;
      draft.autoPost = existing.autoPost;
      draft.totalInstallments = existing.totalInstallments;
      draft.nextInstallment = existing.nextInstallment;
      draft.startMonth = existing.startMonth;
      draft.lastPostedMonth = existing.lastPostedMonth;
      draft.enabled = existing.enabled;
    } else {
      draft.id = Recurring.newRuleId();
      draft.paidBy = member();
      draft.split = member();
      draft.dayOfMonth = LocalDate.now().getDayOfMonth();
      draft.startMonth = YearMonth.now().toString();
    }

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
    backBtn.setTextSize(19);
    backBtn.setTextColor(0xff141d1a);
    backBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    backBtn.setGravity(Gravity.CENTER);
    style(backBtn, 0xffffffff, 16, 0xffe0eae6);
    backBtn.setOnClickListener(v -> dlg.dismiss());
    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(38), dp(38));
    bLp.setMargins(0, 0, dp(10), 0);
    topBar.addView(backBtn, bLp);

    TextView hdr = new TextView(this);
    hdr.setText(
        isEdit
            ? t("แก้ไขรายการประจำ", "Edit recurring rule")
            : t("เพิ่มรายการประจำ", "Add recurring rule"));
    hdr.setTextSize(17);
    hdr.setTextColor(0xff141d1a);
    hdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    topBar.addView(hdr, new LinearLayout.LayoutParams(0, -2, 1));

    if (isEdit) {
      chipButton(
          topBar,
          t("ลบ", "Delete"),
          0xfffdeceb,
          0xffc63d32,
          () ->
              new AlertDialog.Builder(this)
                  .setTitle(t("ลบรายการประจำนี้?", "Delete this recurring rule?"))
                  .setMessage(
                      t(
                          "รายการที่บันทึกไปแล้วในชีตจะไม่ถูกลบ",
                          "Entries already posted to the sheet will not be deleted"))
                  .setPositiveButton(
                      t("ลบ", "Delete"),
                      (d, w) -> {
                        List<Recurring.Rule> allRules = loadRecurringRules(p);
                        allRules.removeIf(x -> x.id.equals(existing.id));
                        saveRecurringRules(p, allRules);
                        dlg.dismiss();
                        if (onChanged != null) onChanged.run();
                      })
                  .setNegativeButton(t("ยกเลิก", "Cancel"), null)
                  .show());
    }
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(this);
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setPadding(dp(14), dp(4), dp(14), dp(24));
    sv.addView(l, -1, -2);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    // Card 1: Type, Title, Amount, Category
    LinearLayout c1 = sheetCard(l);
    String[] typeCodes = {"expense", "income", "transfer"};
    String[] typeLabels = {
      t("↗ รายจ่าย", "↗ Expense"), t("↙ รายรับ", "↙ Income"), t("⇄ โอนเอง", "⇄ Transfer")
    };
    int[] typeColors = {0xffc63d32, 0xff0f8a5f, 0xff3b5ccc};
    TextView[] typeBtns = new TextView[3];
    LinearLayout typeSeg = row();
    typeSeg.setPadding(dp(4), dp(4), dp(4), dp(4));
    style(typeSeg, 0xffeef5f2, 18, 0);
    for (int i = 0; i < 3; i++) {
      TextView tb = new TextView(this);
      tb.setText(typeLabels[i]);
      tb.setTextSize(12.5f);
      tb.setGravity(Gravity.CENTER);
      tb.setPadding(dp(6), dp(8), dp(6), dp(8));
      typeBtns[i] = tb;
      typeSeg.addView(tb, new LinearLayout.LayoutParams(0, -2, 1));
    }
    LinearLayout.LayoutParams tsLp = new LinearLayout.LayoutParams(-1, -2);
    tsLp.setMargins(0, 0, 0, dp(10));
    c1.addView(typeSeg, tsLp);

    EditText titleEt = field(c1, t("ชื่อรายการ", "Title"), draft.description);
    titleEt.setHint(t("เช่น ผ่อนรถ, เงินเดือน, ค่าเน็ต", "e.g. Car loan, Salary, Internet"));
    EditText amtEt = field(c1, t("ยอดเงิน (บาท)", "Amount (THB)"), draft.amount);
    amtEt.setInputType(8194);
    amtEt.setHint("0.00");

    TextView catLbl = line(c1, t("หมวดหมู่", "Category"), 12.5f);
    catLbl.setTextColor(0xff46534e);
    catLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout catFlow = new FlowLayout(this);
    catFlow.setPadding(0, dp(4), 0, dp(4));
    c1.addView(catFlow, -1, -2);

    // Card 2: Schedule (Free day 1-31 / EOM, Mode, Installments, Live Preview)
    LinearLayout c2 = sheetCard(l);
    TextView schLbl =
        line(
            c2,
            t("ลงทุกวันที่ (เลือกได้อิสระ 1–31)", "Day of month (1–31 or End of month)"),
            12.5f);
    schLbl.setTextColor(0xff46534e);
    schLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);

    LinearLayout dayRow = row();
    LinearLayout dayStepper = row();
    dayStepper.setPadding(dp(6), dp(4), dp(6), dp(4));
    style(dayStepper, 0xfff4f8f6, 14, 0xffd9e5e0);
    TextView dayMinus = new TextView(this);
    dayMinus.setText("−");
    dayMinus.setTextSize(17);
    dayMinus.setTextColor(0xff005144);
    dayMinus.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    dayMinus.setGravity(Gravity.CENTER);
    style(dayMinus, 0xffffffff, 10, 0);
    dayStepper.addView(dayMinus, new LinearLayout.LayoutParams(dp(30), dp(30)));

    EditText dayEt = new EditText(this);
    dayEt.setSingleLine();
    dayEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    dayEt.setGravity(Gravity.CENTER);
    dayEt.setTextSize(15);
    dayEt.setTextColor(0xff141d1a);
    dayEt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    dayEt.setBackground(null);
    dayEt.setText(String.valueOf(draft.dayOfMonth));
    dayStepper.addView(dayEt, new LinearLayout.LayoutParams(0, -2, 1));

    TextView dayPlus = new TextView(this);
    dayPlus.setText("+");
    dayPlus.setTextSize(17);
    dayPlus.setTextColor(0xff005144);
    dayPlus.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    dayPlus.setGravity(Gravity.CENTER);
    style(dayPlus, 0xffffffff, 10, 0);
    dayStepper.addView(dayPlus, new LinearLayout.LayoutParams(dp(30), dp(30)));
    LinearLayout.LayoutParams dsLp = new LinearLayout.LayoutParams(0, -2, 1);
    dsLp.setMargins(0, 0, dp(8), 0);
    dayRow.addView(dayStepper, dsLp);

    TextView eomBtn = new TextView(this);
    eomBtn.setText(t("วันสิ้นเดือน", "End of month"));
    eomBtn.setTextSize(12.5f);
    eomBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    eomBtn.setPadding(dp(12), dp(9), dp(12), dp(9));
    dayRow.addView(eomBtn, -2, -2);
    LinearLayout.LayoutParams drLp = new LinearLayout.LayoutParams(-1, -2);
    drLp.setMargins(0, dp(4), 0, dp(6));
    c2.addView(dayRow, drLp);

    FlowLayout quickDays = new FlowLayout(this);
    int[] qDayVals = {1, 5, 10, 15, 20, 25, 28};
    TextView[] qDayBtns = new TextView[qDayVals.length];
    for (int i = 0; i < qDayVals.length; i++) {
      TextView qd = new TextView(this);
      qd.setText(String.valueOf(qDayVals[i]));
      qd.setTextSize(12);
      qd.setPadding(dp(10), dp(5), dp(10), dp(5));
      qDayBtns[i] = qd;
      quickDays.addView(qd);
    }
    c2.addView(quickDays, -1, -2);

    TextView modeLbl = line(c2, t("วิธีลงรายการในแต่ละเดือน", "Posting mode"), 12.5f);
    modeLbl.setTextColor(0xff46534e);
    modeLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    modeLbl.setPadding(0, dp(8), 0, dp(4));
    LinearLayout modeSeg = row();
    modeSeg.setPadding(dp(4), dp(4), dp(4), dp(4));
    style(modeSeg, 0xffeef5f2, 18, 0);
    TextView autoModeBtn = new TextView(this);
    autoModeBtn.setText(t("ลงอัตโนมัติ (ต้นเดือน)", "Auto-post (1st of mo)"));
    autoModeBtn.setTextSize(12);
    autoModeBtn.setGravity(Gravity.CENTER);
    autoModeBtn.setPadding(dp(6), dp(8), dp(6), dp(8));
    modeSeg.addView(autoModeBtn, new LinearLayout.LayoutParams(0, -2, 1));
    TextView confModeBtn = new TextView(this);
    confModeBtn.setText(t("รอยืนยันเมื่อถึงวัน", "Confirm on due date"));
    confModeBtn.setTextSize(12);
    confModeBtn.setGravity(Gravity.CENTER);
    confModeBtn.setPadding(dp(6), dp(8), dp(6), dp(8));
    modeSeg.addView(confModeBtn, new LinearLayout.LayoutParams(0, -2, 1));
    c2.addView(modeSeg, -1, -2);

    TextView instLbl = line(c2, t("จำนวนงวด", "Installments"), 12.5f);
    instLbl.setTextColor(0xff46534e);
    instLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    instLbl.setPadding(0, dp(10), 0, dp(4));
    boolean[] limitedMode = {draft.totalInstallments > 0};
    LinearLayout instSeg = row();
    instSeg.setPadding(dp(4), dp(4), dp(4), dp(4));
    style(instSeg, 0xffeef5f2, 18, 0);
    TextView foreverBtn = new TextView(this);
    foreverBtn.setText(t("ทำซ้ำเรื่อยๆ", "Repeat forever"));
    foreverBtn.setTextSize(12.5f);
    foreverBtn.setGravity(Gravity.CENTER);
    foreverBtn.setPadding(dp(6), dp(8), dp(6), dp(8));
    instSeg.addView(foreverBtn, new LinearLayout.LayoutParams(0, -2, 1));
    TextView limitedBtn = new TextView(this);
    limitedBtn.setText(t("จำกัดจำนวนงวด", "Fixed installments"));
    limitedBtn.setTextSize(12.5f);
    limitedBtn.setGravity(Gravity.CENTER);
    limitedBtn.setPadding(dp(6), dp(8), dp(6), dp(8));
    instSeg.addView(limitedBtn, new LinearLayout.LayoutParams(0, -2, 1));
    c2.addView(instSeg, -1, -2);

    LinearLayout instInputs = row();
    LinearLayout.LayoutParams iiLp = new LinearLayout.LayoutParams(-1, -2);
    iiLp.setMargins(0, dp(8), 0, 0);
    LinearLayout curCol = new LinearLayout(this);
    curCol.setOrientation(LinearLayout.VERTICAL);
    EditText curInstEt =
        field(
            curCol,
            t("งวดถัดไป (งวดที่)", "Next installment #"),
            (isEdit && draft.totalInstallments > 0)
                ? String.valueOf(Math.max(1, draft.nextInstallment))
                : "");
    curInstEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    curInstEt.setHint(t("เช่น 1, 13", "e.g. 1, 13"));
    LinearLayout.LayoutParams ccl = new LinearLayout.LayoutParams(0, -2, 1);
    ccl.setMargins(0, 0, dp(6), 0);
    instInputs.addView(curCol, ccl);

    LinearLayout maxCol = new LinearLayout(this);
    maxCol.setOrientation(LinearLayout.VERTICAL);
    EditText maxInstEt =
        field(
            maxCol,
            t("จำนวนงวดทั้งหมด", "Total installments"),
            (isEdit && draft.totalInstallments > 0) ? String.valueOf(draft.totalInstallments) : "");
    maxInstEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    maxInstEt.setHint(t("เช่น 48", "e.g. 48"));
    LinearLayout.LayoutParams mcl = new LinearLayout.LayoutParams(0, -2, 1);
    mcl.setMargins(dp(6), 0, 0, 0);
    instInputs.addView(maxCol, mcl);
    c2.addView(instInputs, iiLp);

    TextView previewTv = new TextView(this);
    previewTv.setTextSize(12);
    previewTv.setTextColor(0xff005144);
    previewTv.setPadding(dp(12), dp(9), dp(12), dp(9));
    style(previewTv, 0xffe6f4ef, 14, 0xffc6e6dc);
    LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(-1, -2);
    pvLp.setMargins(0, dp(10), 0, 0);
    c2.addView(previewTv, pvLp);

    // Card 3: Payer / Split & Payment Method / Bank / Note
    LinearLayout c3 = sheetCard(l);
    List<String> ids = new ArrayList<>(Arrays.asList(names()));
    TextView payerLbl = line(c3, t("คนจ่าย", "Paid by"), 12.5f);
    payerLbl.setTextColor(0xff46534e);
    payerLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout payerFlow = new FlowLayout(this);
    payerFlow.setPadding(0, dp(2), 0, dp(8));
    c3.addView(payerFlow, -1, -2);

    LinearLayout splitSec = new LinearLayout(this);
    splitSec.setOrientation(LinearLayout.VERTICAL);
    long initCents = 0;
    try {
      initCents = cents(draft.amount);
    } catch (Exception ignored) {
    }
    SplitController splitCtrl =
        new SplitController(
            splitSec,
            ids,
            initCents,
            draft.split,
            () -> {
              try {
                return cents(str(amtEt));
              } catch (Exception ignored) {
                return 0L;
              }
            });
    c3.addView(splitSec, -1, -2);

    TextView methLbl = line(c3, t("ช่องทาง", "Method"), 12.5f);
    methLbl.setTextColor(0xff46534e);
    methLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout methFlow = new FlowLayout(this);
    methFlow.setPadding(0, dp(2), 0, dp(8));
    c3.addView(methFlow, -1, -2);

    EditText noteEt = field(c3, t("หมายเหตุ (ไม่บังคับ)", "Note (optional)"), draft.note);

    Runnable[] refreshEditor = {null};
    refreshEditor[0] =
        () -> {
          boolean isExp = "expense".equals(draft.type);
          boolean isInc = "income".equals(draft.type);
          for (int i = 0; i < 3; i++) {
            boolean act = typeCodes[i].equals(draft.type);
            style(typeBtns[i], act ? typeColors[i] : 0x00000000, 14, 0);
            typeBtns[i].setTextColor(act ? 0xffffffff : 0xff46534e);
            typeBtns[i].setTypeface(Typeface.DEFAULT, act ? Typeface.BOLD : Typeface.NORMAL);
          }

          catLbl.setVisibility((isExp || isInc) ? View.VISIBLE : View.GONE);
          catFlow.setVisibility((isExp || isInc) ? View.VISIBLE : View.GONE);
          catFlow.removeAllViews();
          if (isExp || isInc) {
            List<String> cats = isInc ? incomeCategories() : categories();
            for (String cName : cats) {
              m3Chip(
                  catFlow,
                  cName,
                  cName.equals(draft.category),
                  () -> {
                    draft.category = cName.equals(draft.category) ? "" : cName;
                    refreshEditor[0].run();
                  });
            }
          }

          dayStepper.setAlpha(draft.endOfMonth ? 0.45f : 1f);
          style(
              eomBtn,
              draft.endOfMonth ? 0xff006b5b : 0xfff4f8f6,
              14,
              draft.endOfMonth ? 0 : 0xffd9e5e0);
          eomBtn.setTextColor(draft.endOfMonth ? 0xffffffff : 0xff141d1a);
          for (int i = 0; i < qDayVals.length; i++) {
            boolean on = !draft.endOfMonth && qDayVals[i] == draft.dayOfMonth;
            style(qDayBtns[i], on ? 0xffcdeee4 : 0xffffffff, 14, on ? 0xff006b5b : 0xffe0eae6);
            qDayBtns[i].setTextColor(on ? 0xff005144 : 0xff5c6b66);
            qDayBtns[i].setTypeface(Typeface.DEFAULT, on ? Typeface.BOLD : Typeface.NORMAL);
          }

          style(autoModeBtn, draft.autoPost ? 0xff006b5b : 0x00000000, 14, 0);
          autoModeBtn.setTextColor(draft.autoPost ? 0xffffffff : 0xff46534e);
          autoModeBtn.setTypeface(
              Typeface.DEFAULT, draft.autoPost ? Typeface.BOLD : Typeface.NORMAL);
          style(confModeBtn, !draft.autoPost ? 0xff006b5b : 0x00000000, 14, 0);
          confModeBtn.setTextColor(!draft.autoPost ? 0xffffffff : 0xff46534e);
          confModeBtn.setTypeface(
              Typeface.DEFAULT, !draft.autoPost ? Typeface.BOLD : Typeface.NORMAL);

          style(foreverBtn, !limitedMode[0] ? 0xff006b5b : 0x00000000, 14, 0);
          foreverBtn.setTextColor(!limitedMode[0] ? 0xffffffff : 0xff46534e);
          foreverBtn.setTypeface(
              Typeface.DEFAULT, !limitedMode[0] ? Typeface.BOLD : Typeface.NORMAL);
          style(limitedBtn, limitedMode[0] ? 0xff006b5b : 0x00000000, 14, 0);
          limitedBtn.setTextColor(limitedMode[0] ? 0xffffffff : 0xff46534e);
          limitedBtn.setTypeface(
              Typeface.DEFAULT, limitedMode[0] ? Typeface.BOLD : Typeface.NORMAL);
          instInputs.setVisibility(limitedMode[0] ? View.VISIBLE : View.GONE);

          payerLbl.setText(isInc ? t("เข้าบัญชีใคร", "Received by") : t("คนจ่าย", "Paid by"));
          payerFlow.removeAllViews();
          for (String id : ids) {
            m3Chip(
                payerFlow,
                id,
                id.equals(draft.paidBy),
                () -> {
                  draft.paidBy = id;
                  refreshEditor[0].run();
                });
          }
          splitSec.setVisibility(isExp ? View.VISIBLE : View.GONE);

          methFlow.removeAllViews();
          String[] mLabels = methodLabels(methods);
          for (int i = 1; i < methods.length; i++) {
            String key = methods[i];
            m3Chip(
                methFlow,
                mLabels[i],
                key.equals(draft.paymentMethod),
                () -> {
                  draft.paymentMethod = key;
                  refreshEditor[0].run();
                });
          }

          // Live preview with exact date!
          int curI = 1, maxI = 0;
          if (limitedMode[0]) {
            try {
              curI = Math.max(1, Integer.parseInt(str(curInstEt)));
            } catch (Exception ignored) {
            }
            try {
              maxI = Math.max(1, Integer.parseInt(str(maxInstEt)));
            } catch (Exception ignored) {
            }
          }
          String sampleTitle =
              Recurring.formattedDescription(
                  str(titleEt).isEmpty() ? t("รายการประจำ", "Recurring item") : str(titleEt),
                  maxI > 0 ? curI : 0,
                  maxI);
          YearMonth nextYm = Recurring.nextDueMonth(draft, LocalDate.now());
          if (nextYm == null) nextYm = YearMonth.now();
          LocalDate nextDate = Recurring.scheduledDate(nextYm, draft.dayOfMonth, draft.endOfMonth);
          String modeNote =
              draft.autoPost
                  ? t(
                      "ลงอัตโนมัติต้นเดือน (รวมใน Chart ทันที)",
                      "Auto-posts at start of month (included in Chart)")
                  : t(
                      "แจ้งรอยืนยันเมื่อถึงวันที่ " + shortThaiDate(nextDate),
                      "Prompts to confirm on " + shortThaiDate(nextDate));
          previewTv.setText(
              t("ตัวอย่างรอบถัดไป: ", "Next preview: ")
                  + sampleTitle
                  + "\n"
                  + t("• วันที่ลงรายการ: ", "• Entry date: ")
                  + shortThaiDate(nextDate)
                  + "\n• "
                  + modeNote);
        };

    for (int i = 0; i < 3; i++) {
      final String tc = typeCodes[i];
      typeBtns[i].setOnClickListener(
          v -> {
            draft.type = tc;
            draft.category = "";
            refreshEditor[0].run();
          });
    }
    dayMinus.setOnClickListener(
        v -> {
          draft.endOfMonth = false;
          draft.dayOfMonth = Recurring.clampDay(draft.dayOfMonth - 1);
          dayEt.setText(String.valueOf(draft.dayOfMonth));
          refreshEditor[0].run();
        });
    dayPlus.setOnClickListener(
        v -> {
          draft.endOfMonth = false;
          draft.dayOfMonth = Recurring.clampDay(draft.dayOfMonth + 1);
          dayEt.setText(String.valueOf(draft.dayOfMonth));
          refreshEditor[0].run();
        });
    eomBtn.setOnClickListener(
        v -> {
          draft.endOfMonth = !draft.endOfMonth;
          refreshEditor[0].run();
        });
    for (int i = 0; i < qDayVals.length; i++) {
      final int qv = qDayVals[i];
      qDayBtns[i].setOnClickListener(
          v -> {
            draft.endOfMonth = false;
            draft.dayOfMonth = qv;
            dayEt.setText(String.valueOf(qv));
            refreshEditor[0].run();
          });
    }
    autoModeBtn.setOnClickListener(
        v -> {
          draft.autoPost = true;
          refreshEditor[0].run();
        });
    confModeBtn.setOnClickListener(
        v -> {
          draft.autoPost = false;
          refreshEditor[0].run();
        });
    foreverBtn.setOnClickListener(
        v -> {
          limitedMode[0] = false;
          refreshEditor[0].run();
        });
    limitedBtn.setOnClickListener(
        v -> {
          limitedMode[0] = true;
          refreshEditor[0].run();
        });

    android.text.TextWatcher liveWatch =
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
          public void onTextChanged(CharSequence s, int st, int b, int c) {}
          public void afterTextChanged(android.text.Editable s) {
            try {
              int parsed = Integer.parseInt(str(dayEt));
              if (parsed >= 1 && parsed <= 31) {
                draft.dayOfMonth = parsed;
                draft.endOfMonth = false;
              }
            } catch (Exception ignored) {
            }
            refreshEditor[0].run();
          }
        };
    dayEt.addTextChangedListener(liveWatch);
    titleEt.addTextChangedListener(liveWatch);
    curInstEt.addTextChangedListener(liveWatch);
    maxInstEt.addTextChangedListener(liveWatch);

    TextView saveBtn = new TextView(this);
    saveBtn.setText(t("บันทึกรายการประจำ", "Save recurring rule"));
    saveBtn.setTextSize(15);
    saveBtn.setTextColor(0xffffffff);
    saveBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    saveBtn.setGravity(Gravity.CENTER);
    saveBtn.setPadding(dp(16), dp(13), dp(16), dp(13));
    style(saveBtn, 0xff006b5b, 22, 0);
    saveBtn.setOnClickListener(
        v -> {
          String tName = str(titleEt);
          if (tName.isEmpty()) {
            toast(t("กรอกชื่อรายการ", "Enter a title"));
            return;
          }
          long amtCents;
          String amtStr;
          try {
            amtCents = cents(str(amtEt));
            if (amtCents <= 0) throw new IllegalArgumentException();
            amtStr = java.math.BigDecimal.valueOf(amtCents, 2).toPlainString();
          } catch (Exception ex) {
            toast(t("กรอกยอดเงินให้ถูกต้อง", "Enter a valid amount"));
            return;
          }
          try {
            draft.dayOfMonth = Recurring.clampDay(Integer.parseInt(str(dayEt)));
          } catch (Exception ignored) {
          }
          draft.description = tName;
          draft.amount = amtStr;
          draft.note = str(noteEt);
          if ("expense".equals(draft.type)) {
            String[] splitErr = {""};
            String sp = splitCtrl.buildSplitOrError(amtCents, splitErr);
            if (sp.isEmpty()) {
              toast(
                  splitErr[0].isEmpty()
                      ? t("เลือกผู้ร่วมหาร", "Select split members")
                      : splitErr[0]);
              return;
            }
            draft.split = sp;
          } else {
            draft.split = draft.paidBy;
          }
          if (limitedMode[0]) {
            int curI = 1, maxI = 12;
            try {
              curI = Math.max(1, Integer.parseInt(str(curInstEt)));
            } catch (Exception ignored) {
            }
            try {
              maxI = Math.max(1, Integer.parseInt(str(maxInstEt)));
            } catch (Exception ignored) {
            }
            draft.totalInstallments = maxI;
            draft.nextInstallment = curI;
            draft.enabled = curI <= maxI;
          } else {
            draft.totalInstallments = 0;
            draft.nextInstallment = 1;
          }
          if (draft.startMonth == null || draft.startMonth.isEmpty()) {
            draft.startMonth = YearMonth.now().toString();
          }
          List<Recurring.Rule> allRules = loadRecurringRules(p);
          boolean replaced = false;
          for (int i = 0; i < allRules.size(); i++) {
            if (allRules.get(i).id.equals(draft.id)) {
              allRules.set(i, draft);
              replaced = true;
              break;
            }
          }
          if (!replaced) allRules.add(draft);
          saveRecurringRules(p, allRules);
          toast(t("บันทึกรายการประจำเรียบร้อย", "Recurring rule saved"));
          dlg.dismiss();
          if (onChanged != null) onChanged.run();
        });
    LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(-1, -2);
    svLp.setMargins(0, dp(4), 0, dp(12));
    l.addView(saveBtn, svLp);

    refreshEditor[0].run();
    dlg.setContentView(root);
    dlg.show();
  }

  void edit(JSONObject r) {
    edit(r, null);
  }

  void edit(JSONObject r, Runnable onSaved) {
    if ("opening".equals(r.optString("type"))) {
      toast(t("ยอดยกมา • ดูในชีต", "Opening balance • View in Sheets"));
      return;
    }
    boolean slip = r.has("photo"), existing = r.has("id");
    boolean isReceipt = r.optBoolean("receipt", false);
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
        isReceipt
            ? t("ตรวจใบเสร็จ", "Review receipt")
            : slip
                ? t("ตรวจสลิป", "Review slip")
                : existing ? t("แก้ไขรายการ", "Edit entry") : t("เพิ่มรายการ", "Add entry"));
    hTitle.setTextSize(17.5f);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(this);
    hSub.setText(t("ตรวจข้อมูลก่อนบันทึก", "Check before saving"));
    hSub.setTextSize(11.5f);
    hSub.setTextColor(0xff55635d);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));

    boolean[] aiParsed = {r.optBoolean("ai", false)};
    TextView sourcePill;
    if (!slip && !existing) {
      sourcePill =
          badge(topBar, t("ถ่ายใบเสร็จ", "Scan receipt"), 0xff006b5b, 0xffffffff);
      sourcePill.setPadding(dp(11), dp(6), dp(11), dp(6));
      setStartIcon(sourcePill, R.drawable.ic_receipt_scan, 0xffffffff, 15);
      sourcePill.setOnClickListener(v -> launchReceiptCamera(dlg::dismiss));
    } else {
      sourcePill =
          badge(
              topBar,
              isReceipt
                  ? (aiParsed[0]
                      ? t("ใบเสร็จ • AI ✨", "Receipt • AI ✨")
                      : t("จากใบเสร็จ", "Receipt"))
                  : slip
                      ? (aiParsed[0]
                          ? t("จากสลิป • AI ✨", "Slip • AI ✨")
                          : t("จากสลิป", "From slip"))
                      : "Sheet".equals(origin) ? t("จากชีต", "Sheet") : t("กรอกเอง", "Manual"),
              isReceipt ? 0xffe6f4ef : (slip ? 0xffefe8fb : 0xffe6f4ef),
              isReceipt ? 0xff006b5b : (slip ? 0xff6246b0 : 0xff006b5b));
    }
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
        aiBtn.setText(t("✨ อ่านด้วย AI", "✨ Scan with AI"));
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
      pLp.setMargins(0, 0, 0, dp(10));
      l.addView(previewBox, pLp);
    }

    if (isReceipt && r.optBoolean("is_installment", false)) {
      TextView instWarn = new TextView(this);
      instWarn.setText(
          t(
              "💡 ใบเสร็จนี้ดูเหมือนรายการผ่อนชำระ • หากตั้งใจนำเข้าค่างวดรายเดือนจากบิลบัตร PDF"
                  + " อยู่แล้ว ไม่ควรบันทึกยอดเต็มซ้ำที่นี่",
              "💡 This receipt looks like an installment plan • If you plan to import monthly"
                  + " installments from your card PDF statement, avoid recording the full total"
                  + " here."));
      instWarn.setTextSize(12);
      instWarn.setTextColor(0xff9c4a00);
      instWarn.setPadding(dp(12), dp(9), dp(12), dp(9));
      style(instWarn, 0xfffff4e3, 16, 0xfff5d7a8);
      LinearLayout.LayoutParams iwLp = new LinearLayout.LayoutParams(-1, -2);
      iwLp.setMargins(0, 0, 0, dp(10));
      l.addView(instWarn, iwLp);
    }

    LinearLayout dupBannerHost = new LinearLayout(this);
    dupBannerHost.setOrientation(LinearLayout.VERTICAL);
    dupBannerHost.setVisibility(View.GONE);
    LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(-1, -2);
    dbLp.setMargins(0, 0, 0, dp(10));
    l.addView(dupBannerHost, dbLp);
    List<Statements.ExistingEntry> existingForDupCheck =
        (slip && !existing) ? collectAllExistingEntries() : Collections.emptyList();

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

    boolean billPayHint =
        slip
            && !existing
            && r.optString("type").isEmpty()
            && Rules.isCreditCardBillPayment(initialDest, defaultDesc);
    // 0 = expense, 1 = settlement, 2 = transfer, 3 = income
    int[] typeIdx = {
      "income".equals(r.optString("type"))
          ? 3
          : (r.optString("type").equals("transfer") || billPayHint)
              ? 2
              : r.optString("type").equals("settlement") ? 1 : 0
    };

    // Unified 1x4 Type selector: at top of coreCard for manual entries, or in splitCard for slips
    TextView[] segBtns = new TextView[4];
    String[] segLabels = {
      t("↗ รายจ่าย", "↗ Expense"),
      t("↩ คืนเงิน", "↩ Settle"),
      t("⇄ โอนเอง", "⇄ Transfer"),
      t("↙ รายรับ", "↙ Income")
    };
    int[] segOrder = {0, 3, 1, 2};
    java.util.function.Consumer<LinearLayout> addTypeBar1x4 =
        host -> {
          LinearLayout segWrap = row();
          segWrap.setPadding(dp(4), dp(4), dp(4), dp(4));
          style(segWrap, 0xffeaf2ee, 18, 0);
          for (int code : segOrder) {
            TextView sb = new TextView(this);
            sb.setText(segLabels[code]);
            sb.setTextSize(11.5f);
            sb.setSingleLine(true);
            sb.setGravity(Gravity.CENTER);
            sb.setPadding(dp(2), dp(9), dp(2), dp(9));
            segBtns[code] = sb;
            segWrap.addView(sb, new LinearLayout.LayoutParams(0, -2, 1));
          }
          LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(-1, -2);
          segLp.setMargins(0, 0, 0, dp(10));
          host.addView(segWrap, segLp);
        };
    if (!slip) addTypeBar1x4.accept(coreCard);

    EditText title = field(coreCard, t("ชื่อรายการ", "Title"), defaultDesc);
    title.setHint(
        typeIdx[0] == 3
            ? t("เช่น เงินเดือน, โบนัส, ปันผล", "e.g. Salary, Bonus, Dividend")
            : t("เช่น กาแฟ, ข้าวเที่ยง", "e.g. Coffee, Lunch"));

    TextView amtLbl = line(coreCard, t("ยอดเงิน", "Amount"), 12.5f);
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
    destLbl.setText(t("ร้านค้า / ปลายทาง", "Merchant"));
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

    // Category Chips (dynamically switches between Expense and Income category sets!)
    List<String> choices =
        new ArrayList<>(
            typeIdx[0] == 3 ? incomeCategories(targetPrefs[0]) : categories(targetPrefs[0]));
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

    Runnable reloadCategories =
        () -> {
          boolean incMode = typeIdx[0] == 3;
          List<String> nextList =
              incMode ? incomeCategories(targetPrefs[0]) : categories(targetPrefs[0]);
          choices.clear();
          choices.addAll(nextList);
          if (!selectedCat[0].isEmpty() && !choices.contains(selectedCat[0])) {
            selectedCat[0] = "";
          }
          renderCatChips[0].run();
        };

    Runnable suggest =
        () -> {
          if (typeIdx[0] == 3) {
            catHint.setVisibility(View.GONE);
            renderCatChips[0].run();
            return;
          }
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
    TextView dateLbl = line(coreCard, t("วันที่", "Date"), 12.5f);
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
    badge(dateRow, t("เปลี่ยน", "Change"), 0xffe6f4ef, 0xff006b5b);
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

    // === Card 2: Payer/Receiver, Split (plus 1x4 Type bar when reviewing a slip) ===
    LinearLayout splitCard = sheetCard(l);
    if (slip) {
      TextView typeLbl = line(splitCard, t("ประเภท", "Type"), 12.5f);
      typeLbl.setTextColor(0xff46534e);
      typeLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      addTypeBar1x4.accept(splitCard);
    }

    String[][] rosterRef = {names(targetPrefs[0])};
    List<String> ids = new ArrayList<>(Arrays.asList(rosterRef[0]));
    String[] selectedPayer = {
      ids.contains(r.optString("paid_by")) ? r.optString("paid_by") : member(targetPrefs[0])
    };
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

    LinearLayout receiptItemsBox = new LinearLayout(this);
    receiptItemsBox.setOrientation(LinearLayout.VERTICAL);
    receiptItemsBox.setVisibility(View.GONE);
    LinearLayout.LayoutParams riLp = new LinearLayout.LayoutParams(-1, -2);
    riLp.setMargins(0, 0, 0, dp(8));
    sharesSec.addView(receiptItemsBox, riLp);
    JSONArray[] receiptItemsRef = {r.optJSONArray("items")};
    int[][] receiptItemAssignRef = {null};
    String[] receiptScRef = {r.optString("service_charge", "")};
    String[] receiptVatRef = {r.optString("vat", "")};

    long initialAmtCents = 0;
    try {
      initialAmtCents = cents(str(amount));
    } catch (Exception ignored) {
    }
    SplitController splitCtrl =
        new SplitController(
            sharesSec,
            ids,
            initialAmtCents,
            (existing || !r.optString("split").isEmpty()) ? r.optString("split") : "",
            () -> {
              try {
                return cents(str(amount));
              } catch (Exception ignored) {
                return 0L;
              }
            });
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
    String[] selectedMethod = {
      r.optString("payment_method", (slip && !isReceipt) ? "โอนเงิน" : "")
    };
    String[] priorMethod = {selectedMethod[0]};
    FlowLayout methodChips = new FlowLayout(this);
    methodChips.setPadding(0, dp(2), 0, dp(6));
    payCard.addView(methodChips, -1, -2);

    LinearLayout bankSec = new LinearLayout(this);
    bankSec.setOrientation(LinearLayout.VERTICAL);
    Spinner bank =
        select(
            bankSec,
            t("ธนาคาร", "Bank"),
            banks,
            bankLabels(banks),
            r.optString("bank"));
    payCard.addView(bankSec, -1, -2);

    EditText note = field(payCard, t("หมายเหตุ", "Note"), r.optString("note"));
    note.setHint(t("เพิ่มโน้ตสั้น ๆ...", "Add a short note..."));
    CheckBox cancel = new CheckBox(this);
    cancel.setText(t("ยกเลิกรายการ", "Void entry"));
    cancel.setChecked(r.optString("status").equals("void"));
    if (existing) payCard.addView(cancel);

    // === Optional Recurring Shortcut Card (for new Expense / Income entries) ===
    LinearLayout recShortcutCard = sheetCard(l);
    recShortcutCard.setVisibility(!existing ? View.VISIBLE : View.GONE);
    CheckBox recEnableCb = new CheckBox(this);
    recEnableCb.setText(t("ตั้งเป็นรายการประจำทุกเดือน", "Repeat monthly"));
    recEnableCb.setTextSize(14);
    recEnableCb.setTextColor(0xff141d1a);
    recEnableCb.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    recShortcutCard.addView(recEnableCb, -1, -2);

    LinearLayout recFieldsBox = new LinearLayout(this);
    recFieldsBox.setOrientation(LinearLayout.VERTICAL);
    recFieldsBox.setVisibility(View.GONE);
    int initRecDay = LocalDate.now().getDayOfMonth();
    try {
      initRecDay = LocalDate.parse(dateIso[0]).getDayOfMonth();
    } catch (Exception ignored) {
    }
    int[] recDayRef = {Recurring.clampDay(initRecDay)};
    boolean[] recEomRef = {false};
    boolean[] recAutoRef = {true};
    boolean[] recLimitedRef = {false};

    TextView rDayLbl = line(recFieldsBox, t("ลงทุกวันที่", "Day of month"), 12f);
    rDayLbl.setTextColor(0xff46534e);
    rDayLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    rDayLbl.setPadding(0, dp(4), 0, dp(2));

    LinearLayout rDayRow = row();
    LinearLayout rDayStep = row();
    rDayStep.setPadding(dp(6), dp(3), dp(6), dp(3));
    style(rDayStep, 0xfff4f8f6, 14, 0xffd9e5e0);
    TextView rDayMin = new TextView(this);
    rDayMin.setText("−");
    rDayMin.setTextSize(16);
    rDayMin.setTextColor(0xff005144);
    rDayMin.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    rDayMin.setGravity(Gravity.CENTER);
    style(rDayMin, 0xffffffff, 10, 0);
    rDayStep.addView(rDayMin, new LinearLayout.LayoutParams(dp(28), dp(28)));

    EditText rDayEt = new EditText(this);
    rDayEt.setSingleLine();
    rDayEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    rDayEt.setGravity(Gravity.CENTER);
    rDayEt.setTextSize(14);
    rDayEt.setTextColor(0xff141d1a);
    rDayEt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    rDayEt.setBackground(null);
    rDayEt.setText(String.valueOf(recDayRef[0]));
    rDayStep.addView(rDayEt, new LinearLayout.LayoutParams(0, -2, 1));

    TextView rDayPls = new TextView(this);
    rDayPls.setText("+");
    rDayPls.setTextSize(16);
    rDayPls.setTextColor(0xff005144);
    rDayPls.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    rDayPls.setGravity(Gravity.CENTER);
    style(rDayPls, 0xffffffff, 10, 0);
    rDayStep.addView(rDayPls, new LinearLayout.LayoutParams(dp(28), dp(28)));
    LinearLayout.LayoutParams rdsLp = new LinearLayout.LayoutParams(0, -2, 1);
    rdsLp.setMargins(0, 0, dp(8), 0);
    rDayRow.addView(rDayStep, rdsLp);

    TextView rEomBtn = new TextView(this);
    rEomBtn.setText(t("วันสิ้นเดือน", "End of month"));
    rEomBtn.setTextSize(12);
    rEomBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    rEomBtn.setPadding(dp(11), dp(8), dp(11), dp(8));
    rDayRow.addView(rEomBtn, -2, -2);
    LinearLayout.LayoutParams rdrLp = new LinearLayout.LayoutParams(-1, -2);
    rdrLp.setMargins(0, dp(2), 0, dp(8));
    recFieldsBox.addView(rDayRow, rdrLp);

    LinearLayout rModeSeg = row();
    rModeSeg.setPadding(dp(4), dp(4), dp(4), dp(4));
    style(rModeSeg, 0xffeef5f2, 16, 0);
    TextView rAutoBtn = new TextView(this);
    rAutoBtn.setText(t("ลงอัตโนมัติ (ต้นเดือน)", "Auto-post (1st)"));
    rAutoBtn.setTextSize(11.5f);
    rAutoBtn.setGravity(Gravity.CENTER);
    rAutoBtn.setPadding(dp(6), dp(7), dp(6), dp(7));
    rModeSeg.addView(rAutoBtn, new LinearLayout.LayoutParams(0, -2, 1));
    TextView rConfBtn = new TextView(this);
    rConfBtn.setText(t("รอยืนยันเมื่อถึงวัน", "Confirm when due"));
    rConfBtn.setTextSize(11.5f);
    rConfBtn.setGravity(Gravity.CENTER);
    rConfBtn.setPadding(dp(6), dp(7), dp(6), dp(7));
    rModeSeg.addView(rConfBtn, new LinearLayout.LayoutParams(0, -2, 1));
    recFieldsBox.addView(rModeSeg, -1, -2);

    LinearLayout rInstSeg = row();
    rInstSeg.setPadding(dp(4), dp(4), dp(4), dp(4));
    style(rInstSeg, 0xffeef5f2, 16, 0);
    TextView rForeverBtn = new TextView(this);
    rForeverBtn.setText(t("ทำซ้ำเรื่อยๆ", "Repeat forever"));
    rForeverBtn.setTextSize(11.5f);
    rForeverBtn.setGravity(Gravity.CENTER);
    rForeverBtn.setPadding(dp(6), dp(7), dp(6), dp(7));
    rInstSeg.addView(rForeverBtn, new LinearLayout.LayoutParams(0, -2, 1));
    TextView rLimitedBtn = new TextView(this);
    rLimitedBtn.setText(t("จำกัดจำนวนงวด", "Fixed installments"));
    rLimitedBtn.setTextSize(11.5f);
    rLimitedBtn.setGravity(Gravity.CENTER);
    rLimitedBtn.setPadding(dp(6), dp(7), dp(6), dp(7));
    rInstSeg.addView(rLimitedBtn, new LinearLayout.LayoutParams(0, -2, 1));
    LinearLayout.LayoutParams risLp = new LinearLayout.LayoutParams(-1, -2);
    risLp.setMargins(0, dp(8), 0, 0);
    recFieldsBox.addView(rInstSeg, risLp);

    LinearLayout rInstRow = row();
    rInstRow.setVisibility(View.GONE);
    LinearLayout.LayoutParams rirLp = new LinearLayout.LayoutParams(-1, -2);
    rirLp.setMargins(0, dp(8), 0, 0);
    LinearLayout rCurCol = new LinearLayout(this);
    rCurCol.setOrientation(LinearLayout.VERTICAL);
    EditText rCurInstEt = field(rCurCol, t("งวดนี้ (งวดที่)", "This installment #"), "");
    rCurInstEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    rCurInstEt.setHint(t("เช่น 1, 13", "e.g. 1, 13"));
    LinearLayout.LayoutParams rccl = new LinearLayout.LayoutParams(0, -2, 1);
    rccl.setMargins(0, 0, dp(6), 0);
    rInstRow.addView(rCurCol, rccl);

    LinearLayout rMaxCol = new LinearLayout(this);
    rMaxCol.setOrientation(LinearLayout.VERTICAL);
    EditText rMaxInstEt = field(rMaxCol, t("จำนวนงวดทั้งหมด", "Total installments"), "");
    rMaxInstEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    rMaxInstEt.setHint(t("เช่น 48", "e.g. 48"));
    LinearLayout.LayoutParams rmcl = new LinearLayout.LayoutParams(0, -2, 1);
    rmcl.setMargins(dp(6), 0, 0, 0);
    rInstRow.addView(rMaxCol, rmcl);
    recFieldsBox.addView(rInstRow, rirLp);

    TextView rNoteTv = new TextView(this);
    rNoteTv.setTextSize(11.5f);
    rNoteTv.setTextColor(0xff005144);
    rNoteTv.setPadding(dp(10), dp(7), dp(10), dp(7));
    style(rNoteTv, 0xffe6f4ef, 12, 0xffc6e6dc);
    LinearLayout.LayoutParams rntLp = new LinearLayout.LayoutParams(-1, -2);
    rntLp.setMargins(0, dp(8), 0, 0);
    recFieldsBox.addView(rNoteTv, rntLp);
    recShortcutCard.addView(recFieldsBox, -1, -2);

    Runnable updateRecShortcut =
        () -> {
          rDayStep.setAlpha(recEomRef[0] ? 0.45f : 1f);
          style(rEomBtn, recEomRef[0] ? 0xff006b5b : 0xfff4f8f6, 12, recEomRef[0] ? 0 : 0xffd9e5e0);
          rEomBtn.setTextColor(recEomRef[0] ? 0xffffffff : 0xff141d1a);
          style(rAutoBtn, recAutoRef[0] ? 0xff006b5b : 0x00000000, 12, 0);
          rAutoBtn.setTextColor(recAutoRef[0] ? 0xffffffff : 0xff46534e);
          rAutoBtn.setTypeface(Typeface.DEFAULT, recAutoRef[0] ? Typeface.BOLD : Typeface.NORMAL);
          style(rConfBtn, !recAutoRef[0] ? 0xff006b5b : 0x00000000, 12, 0);
          rConfBtn.setTextColor(!recAutoRef[0] ? 0xffffffff : 0xff46534e);
          rConfBtn.setTypeface(Typeface.DEFAULT, !recAutoRef[0] ? Typeface.BOLD : Typeface.NORMAL);

          style(rForeverBtn, !recLimitedRef[0] ? 0xff006b5b : 0x00000000, 12, 0);
          rForeverBtn.setTextColor(!recLimitedRef[0] ? 0xffffffff : 0xff46534e);
          rForeverBtn.setTypeface(
              Typeface.DEFAULT, !recLimitedRef[0] ? Typeface.BOLD : Typeface.NORMAL);
          style(rLimitedBtn, recLimitedRef[0] ? 0xff006b5b : 0x00000000, 12, 0);
          rLimitedBtn.setTextColor(recLimitedRef[0] ? 0xffffffff : 0xff46534e);
          rLimitedBtn.setTypeface(
              Typeface.DEFAULT, recLimitedRef[0] ? Typeface.BOLD : Typeface.NORMAL);
          rInstRow.setVisibility(recLimitedRef[0] ? View.VISIBLE : View.GONE);

          LocalDate thisDay = LocalDate.now();
          try {
            thisDay = LocalDate.parse(dateIso[0]);
          } catch (Exception ignored) {
          }
          LocalDate nextMonthDate =
              Recurring.scheduledDate(
                  YearMonth.from(thisDay).plusMonths(1), recDayRef[0], recEomRef[0]);
          String modeTxt =
              recAutoRef[0] ? t("ลงอัตโนมัติ ", "Auto-posts ") : t("รอยืนยัน ", "Confirm on ");
          int curI = 1, maxI = 0;
          if (recLimitedRef[0]) {
            try {
              if (!str(rCurInstEt).isEmpty()) curI = Math.max(1, Integer.parseInt(str(rCurInstEt)));
            } catch (Exception ignored) {
            }
            try {
              if (!str(rMaxInstEt).isEmpty()) maxI = Math.max(0, Integer.parseInt(str(rMaxInstEt)));
            } catch (Exception ignored) {
            }
          }
          if (recLimitedRef[0] && maxI > 0) {
            if (curI >= maxI) {
              rNoteTv.setText(
                  t(
                      "✓ งวดนี้ ("
                          + curI
                          + "/"
                          + maxI
                          + ") ลงวันที่ "
                          + shortThaiDate(thisDay)
                          + "\n• เป็นงวดสุดท้าย ไม่สร้างรอบถัดไป",
                      "✓ This ("
                          + curI
                          + "/"
                          + maxI
                          + ") on "
                          + shortThaiDate(thisDay)
                          + "\n• Final installment, won't repeat"));
            } else {
              rNoteTv.setText(
                  t(
                      "✓ งวดนี้ ("
                          + curI
                          + "/"
                          + maxI
                          + ") ลงวันที่ "
                          + shortThaiDate(thisDay)
                          + "\n• งวดถัดไป ("
                          + (curI + 1)
                          + "/"
                          + maxI
                          + ") "
                          + modeTxt
                          + shortThaiDate(nextMonthDate),
                      "✓ This ("
                          + curI
                          + "/"
                          + maxI
                          + ") on "
                          + shortThaiDate(thisDay)
                          + "\n• Next ("
                          + (curI + 1)
                          + "/"
                          + maxI
                          + ") "
                          + modeTxt
                          + shortThaiDate(nextMonthDate)));
            }
          } else if (recLimitedRef[0]) {
            rNoteTv.setText(
                t(
                    "กรอกจำนวนงวดทั้งหมด (เช่น 48) • เว้นช่องงวดนี้ว่างจะเริ่มนับเป็นงวดที่ 1",
                    "Enter total installments (e.g. 48) • Blank starts at installment 1"));
          } else {
            rNoteTv.setText(
                t(
                    "✓ งวดนี้ลงวันที่ "
                        + shortThaiDate(thisDay)
                        + "\n• รอบถัดไป "
                        + modeTxt
                        + shortThaiDate(nextMonthDate)
                        + " (ทำซ้ำเรื่อยๆ)",
                    "✓ This entry on "
                        + shortThaiDate(thisDay)
                        + "\n• Next "
                        + modeTxt
                        + shortThaiDate(nextMonthDate)
                        + " (repeats monthly)"));
          }
        };

    recEnableCb.setOnCheckedChangeListener(
        (b, checked) -> {
          recFieldsBox.setVisibility(checked ? View.VISIBLE : View.GONE);
          if (checked) updateRecShortcut.run();
        });
    rDayMin.setOnClickListener(
        v -> {
          recEomRef[0] = false;
          recDayRef[0] = Recurring.clampDay(recDayRef[0] - 1);
          rDayEt.setText(String.valueOf(recDayRef[0]));
          updateRecShortcut.run();
        });
    rDayPls.setOnClickListener(
        v -> {
          recEomRef[0] = false;
          recDayRef[0] = Recurring.clampDay(recDayRef[0] + 1);
          rDayEt.setText(String.valueOf(recDayRef[0]));
          updateRecShortcut.run();
        });
    rEomBtn.setOnClickListener(
        v -> {
          recEomRef[0] = !recEomRef[0];
          updateRecShortcut.run();
        });
    rAutoBtn.setOnClickListener(
        v -> {
          recAutoRef[0] = true;
          updateRecShortcut.run();
        });
    rConfBtn.setOnClickListener(
        v -> {
          recAutoRef[0] = false;
          updateRecShortcut.run();
        });
    rForeverBtn.setOnClickListener(
        v -> {
          recLimitedRef[0] = false;
          updateRecShortcut.run();
        });
    rLimitedBtn.setOnClickListener(
        v -> {
          recLimitedRef[0] = true;
          updateRecShortcut.run();
        });
    android.text.TextWatcher recShortcutWatch =
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
          public void onTextChanged(CharSequence s, int st, int b, int c) {}
          public void afterTextChanged(android.text.Editable s) {
            try {
              int d = Integer.parseInt(str(rDayEt));
              if (d >= 1 && d <= 31) {
                recDayRef[0] = d;
                recEomRef[0] = false;
              }
            } catch (Exception ignored) {
            }
            if (recEnableCb.isChecked()) updateRecShortcut.run();
          }
        };
    rDayEt.addTextChangedListener(recShortcutWatch);
    rCurInstEt.addTextChangedListener(recShortcutWatch);
    rMaxInstEt.addTextChangedListener(recShortcutWatch);
    dateDisplay.addTextChangedListener(recShortcutWatch);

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
    Button saveBtn = button(bottomBar, t("บันทึก", "Save"), () -> {});
    root.addView(bottomBar, -1, -2);

    Runnable[] refreshForm = {null};
    Runnable updateAmounts =
        () -> {
          long cVal = 0;
          try {
            cVal = cents(str(amount));
          } catch (Exception ignored) {
          }
          boolean isInc = typeIdx[0] == 3;
          splitCtrl.updateMath();
          if (isInc) {
            saveBtn.setText(
                cVal > 0
                    ? t("บันทึกรายรับ +" + baht(cVal), "Save income +" + baht(cVal))
                    : t("บันทึกรายรับ", "Save income"));
          } else {
            saveBtn.setText(
                cVal > 0
                    ? t("บันทึก " + baht(cVal), "Save " + baht(cVal))
                    : t("บันทึก", "Save"));
          }
        };

    java.util.function.IntConsumer selectType =
        idx -> {
          boolean wasInc = typeIdx[0] == 3;
          boolean nowInc = idx == 3;
          if (idx == 2) {
            priorMethod[0] = selectedMethod[0];
            selectedMethod[0] = "โอนเงิน";
            if (str(title).isEmpty()) title.setHint(t("โอนระหว่างบัญชี", "Own-account transfer"));
          } else {
            if (typeIdx[0] == 2) selectedMethod[0] = priorMethod[0];
            title.setHint(
                nowInc
                    ? t("เช่น เงินเดือน, โบนัส, ปันผล", "e.g. Salary, Bonus, Dividend")
                    : t("เช่น กาแฟ, ข้าวเที่ยง", "e.g. Coffee, Lunch"));
          }
          typeIdx[0] = idx;
          if (wasInc != nowInc) {
            reloadCategories.run();
            if (!nowInc && !existing) suggest.run();
          }
          refreshForm[0].run();
        };

    for (int i = 0; i < 4; i++) {
      int idx = i;
      segBtns[i].setOnClickListener(v -> selectType.accept(idx));
    }

    refreshForm[0] =
        () -> {
          boolean isInc = typeIdx[0] == 3;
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
                    reloadCategories.run();
                    rosterRef[0] = names(targetPrefs[0]);
                    ids.clear();
                    ids.addAll(Arrays.asList(rosterRef[0]));
                    selectedPayer[0] = member(targetPrefs[0]);
                    long curAmt = 0;
                    try {
                      curAmt = cents(str(amount));
                    } catch (Exception ignored) {
                    }
                    splitCtrl.resetRoster(ids, curAmt, "");
                    selectedRecv[0] =
                        ids.size() > 1 && selectedPayer[0].equals(ids.get(0))
                            ? ids.get(1)
                            : ids.get(0);
                    suggest.run();
                    refreshForm[0].run();
                  });
            }
          }
          int[] segActColors = {0xffc63d32, 0xffb85d00, 0xff3b5ccc, 0xff0f8a5f};
          for (int i = 0; i < 4; i++) {
            boolean act = i == typeIdx[0];
            int actBg = segActColors[i];
            style(segBtns[i], act ? actBg : 0x00000000, 14, 0);
            segBtns[i].setTextColor(act ? 0xffffffff : 0xff3b4b45);
            segBtns[i].setTypeface(Typeface.DEFAULT, act ? Typeface.BOLD : Typeface.NORMAL);
          }

          // Visual feedback for Income vs Expense
          if (!slip && !existing) {
            hTitle.setText(isInc ? t("เพิ่มรายรับ", "Add income") : t("เพิ่มรายการ", "Add entry"));
          }
          bahtPrefix.setText(isInc ? "+฿" : "฿");
          bahtPrefix.setTextColor(isInc ? 0xff0f8a5f : 0xff006b5b);
          amount.setTextColor(isInc ? 0xff0f8a5f : 0xff141d1a);
          style(amtWrap, isInc ? 0xfff3fbf7 : 0xfff7faf8, 16, isInc ? 0xff0f8a5f : 0xffd9e5e0);
          destLbl.setText(
              isInc ? t("ที่มา / ผู้โอน", "Source / From") : t("ร้านค้า / ปลายทาง", "Merchant"));
          catLbl.setText(
              isInc ? t("หมวดหมู่รายรับ", "Income category") : t("หมวดหมู่", "Category"));
          payerLbl.setText(isInc ? t("เข้าบัญชีใคร", "Received by") : t("คนจ่าย", "Paid by"));
          methLbl.setText(isInc ? t("รับทาง", "Received via") : t("จ่ายด้วย", "Paid via"));
          style(saveBtn, isInc ? 0xff0f8a5f : 0xff006b5b, 20, 0);
          boolean showCats = typeIdx[0] == 0 || typeIdx[0] == 3;
          catHdr.setVisibility(showCats ? View.VISIBLE : View.GONE);
          catChips.setVisibility(showCats ? View.VISIBLE : View.GONE);
          recShortcutCard.setVisibility((!existing && showCats) ? View.VISIBLE : View.GONE);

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
          if (isInc) {
            selfBanner.setText(
                t(
                    "✓ บันทึกเป็นรายรับส่วนตัวของ "
                        + selectedPayer[0]
                        + " • ไม่กระทบยอด \"ยอดรอเคลียร์\"",
                    "✓ Saved as personal income for "
                        + selectedPayer[0]
                        + " • Does not affect group settlements"));
            style(selfBanner, 0xffedf8f3, 16, 0xffbde5d2);
            selfBanner.setTextColor(0xff0c724e);
          } else {
            selfBanner.setText(
                billPayHint
                    ? t(
                        "ตรวจพบสลิปจ่ายบิลบัตรเครดิต •"
                            + " แนะนำตั้งเป็นโอนเองเพื่อไม่ให้นับซ้ำกับรายการรูดบัตร",
                        "Credit card bill payment detected • Suggested as Transfer to avoid"
                            + " double-counting card charges")
                    : t(
                        "ย้ายเงินระหว่างบัญชีของ "
                            + selectedPayer[0]
                            + " • ไม่นับรวมในรายจ่ายและยอดค้าง",
                        "Own-account transfer for "
                            + selectedPayer[0]
                            + " • Excluded from expenses and balances"));
            style(selfBanner, 0xfff0f7f4, 16, 0xffcdeee4);
            selfBanner.setTextColor(0xff23433b);
          }
          sharesSec.setVisibility(typeIdx[0] == 0 ? View.VISIBLE : View.GONE);
          recvSec.setVisibility(typeIdx[0] == 1 ? View.VISIBLE : View.GONE);
          selfBanner.setVisibility((typeIdx[0] == 2 || typeIdx[0] == 3) ? View.VISIBLE : View.GONE);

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

    Runnable[] renderReceiptItems = {null};
    renderReceiptItems[0] =
        () -> {
          receiptItemsBox.removeAllViews();
          JSONArray itemsArr = receiptItemsRef[0];
          if (itemsArr == null || itemsArr.length() == 0 || ids.size() < 2) {
            receiptItemsBox.setVisibility(View.GONE);
            return;
          }
          if (receiptItemAssignRef[0] == null
              || receiptItemAssignRef[0].length != itemsArr.length()) {
            receiptItemAssignRef[0] = new int[itemsArr.length()];
          }
          int[] assigns = receiptItemAssignRef[0];
          receiptItemsBox.setVisibility(View.VISIBLE);
          style(receiptItemsBox, 0xfff5fbf8, 16, 0xffcdeee4);
          receiptItemsBox.setPadding(dp(10), dp(8), dp(10), dp(8));

          LinearLayout hdrR = row();
          TextView hdrT = new TextView(this);
          hdrT.setText(
              t(
                  "✨ รายการจากใบเสร็จ (" + itemsArr.length() + ") • แตะชื่อเพื่อแยกรายคน",
                  "✨ Receipt items (" + itemsArr.length() + ") • Tap to assign"));
          hdrT.setTextSize(12);
          hdrT.setTextColor(0xff005144);
          hdrT.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          hdrR.addView(hdrT, new LinearLayout.LayoutParams(0, -2, 1));
          receiptItemsBox.addView(hdrR, -1, -2);

          if (!receiptScRef[0].isEmpty() || !receiptVatRef[0].isEmpty()) {
            StringBuilder svInfo = new StringBuilder();
            if (!receiptScRef[0].isEmpty()) svInfo.append("SC ฿").append(receiptScRef[0]);
            if (!receiptVatRef[0].isEmpty()) {
              if (svInfo.length() > 0) svInfo.append(" • ");
              svInfo.append("VAT ฿").append(receiptVatRef[0]);
            }
            TextView svTv =
                muted(
                    receiptItemsBox,
                    svInfo.toString() + t(" (เฉลี่ยตามสัดส่วนอัตโนมัติ)", " (auto-prorated)"),
                    11);
            svTv.setPadding(0, dp(2), 0, dp(4));
          }

          int[] memberBgs = {
            0xffe6f4ef, 0xffefe8fb, 0xfffff3e0, 0xffe8f0fe, 0xfffce8ec, 0xffe0f2f1
          };
          int[] memberFgs = {
            0xff006b5b, 0xff6246b0, 0xffb25000, 0xff1a56db, 0xffad1457, 0xff00695c
          };

          for (int k = 0; k < itemsArr.length(); k++) {
            JSONObject itObj = itemsArr.optJSONObject(k);
            if (itObj == null) continue;
            int itemIdx = k;
            String itemName = itObj.optString("name");
            long itemCents = itObj.optLong("cents", 0);
            if (itemCents <= 0) {
              try {
                itemCents = cents(itObj.optString("amount"));
              } catch (Exception ignored) {
              }
            }
            int assigned = assigns[itemIdx];
            if (assigned > ids.size()) assigned = 0;

            LinearLayout itemRow = row();
            itemRow.setPadding(0, dp(4), 0, dp(4));
            TextView nmTv = new TextView(this);
            nmTv.setText(itemName);
            nmTv.setTextSize(12.5f);
            nmTv.setTextColor(0xff141d1a);
            nmTv.setSingleLine();
            nmTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            itemRow.addView(nmTv, new LinearLayout.LayoutParams(0, -2, 1));

            TextView prTv = new TextView(this);
            prTv.setText(baht(itemCents));
            prTv.setTextSize(12.5f);
            prTv.setTextColor(0xff3b4b45);
            prTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            prTv.setPadding(dp(6), 0, dp(8), 0);
            itemRow.addView(prTv, -2, -2);

            String pillTxt = assigned == 0 ? t("หารกัน", "Shared") : ids.get(assigned - 1);
            int pBg = memberBgs[assigned % memberBgs.length];
            int pFg = memberFgs[assigned % memberFgs.length];
            TextView whoPill = badge(itemRow, pillTxt + " ▾", pBg, pFg);
            whoPill.setOnClickListener(
                v -> {
                  assigns[itemIdx] = (assigns[itemIdx] + 1) % (ids.size() + 1);
                  Map<String, Long> personalMap = new LinkedHashMap<>();
                  for (int j = 0; j < itemsArr.length(); j++) {
                    int a = assigns[j];
                    if (a >= 1 && a <= ids.size()) {
                      JSONObject jo = itemsArr.optJSONObject(j);
                      if (jo == null) continue;
                      long ic = jo.optLong("cents", 0);
                      if (ic <= 0) {
                        try {
                          ic = cents(jo.optString("amount"));
                        } catch (Exception ignored) {
                        }
                      }
                      if (ic > 0) {
                        String mem = ids.get(a - 1);
                        personalMap.put(mem, personalMap.getOrDefault(mem, 0L) + ic);
                      }
                    }
                  }
                  splitCtrl.applyReceiptItems(personalMap);
                  renderReceiptItems[0].run();
                });
            receiptItemsBox.addView(itemRow, -1, -2);
          }

          LinearLayout footRow = row();
          footRow.setPadding(0, dp(4), 0, 0);
          TextView copyNoteBtn =
              badge(
                  footRow,
                  t("📝 ใส่รายการในโน้ต", "📝 Copy items to note"),
                  0xffffffff,
                  0xff005144);
          copyNoteBtn.setOnClickListener(
              v -> {
                StringBuilder sb = new StringBuilder();
                for (int j = 0; j < itemsArr.length(); j++) {
                  JSONObject jo = itemsArr.optJSONObject(j);
                  if (jo == null) continue;
                  if (sb.length() > 0) sb.append(", ");
                  sb.append(jo.optString("name")).append(" ").append(jo.optString("amount"));
                }
                String curN = str(note);
                String addN = sb.toString();
                if (!addN.isEmpty()) {
                  note.setText(curN.isEmpty() ? addN : curN + "\n" + addN);
                  toast(t("คัดลอกรายการลงหมายเหตุแล้ว", "Items copied to note"));
                }
              });
          receiptItemsBox.addView(footRow, -1, -2);
        };

    Runnable refreshDupBanner =
        () -> {
          dupBannerHost.removeAllViews();
          if (!slip || existing || existingForDupCheck.isEmpty()) {
            dupBannerHost.setVisibility(View.GONE);
            return;
          }
          long curAmtCents = 0;
          try {
            if (!str(amount).isEmpty()) curAmtCents = cents(str(amount));
          } catch (Exception ignored) {
          }
          if (curAmtCents <= 0) {
            dupBannerHost.setVisibility(View.GONE);
            return;
          }
          final long finalAmtCents = curAmtCents;
          Statements.ExistingEntry match =
              Statements.findDuplicateCandidate(
                  dateIso[0],
                  finalAmtCents,
                  str(title),
                  selectedMethod[0],
                  r.optString("photo"),
                  existingForDupCheck);
          if (match == null) {
            dupBannerHost.setVisibility(View.GONE);
            return;
          }
          dupBannerHost.setVisibility(View.VISIBLE);
          style(dupBannerHost, 0xfffff4e3, 18, 0xfff5d7a8);
          dupBannerHost.setPadding(dp(12), dp(10), dp(12), dp(10));
          TextView dHdr = new TextView(this);
          dHdr.setText(
              "__slip__".equals(match.groupId)
                  ? t("⚠ พบสลิปยอดเท่ากันในคิวรอตรวจ", "⚠ Matching slip found in queue")
                  : t("⚠ พบรายการยอดเท่ากันที่บันทึกไว้แล้ว", "⚠ Matching saved entry found"));
          dHdr.setTextSize(12.5f);
          dHdr.setTextColor(0xff9c4a00);
          dHdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          dupBannerHost.addView(dHdr, -1, -2);

          TextView dSub = new TextView(this);
          dSub.setText(
              match.description
                  + " • "
                  + baht(match.cents)
                  + " • "
                  + match.date
                  + " ["
                  + match.groupName
                  + "]");
          dSub.setTextSize(11.5f);
          dSub.setTextColor(0xff6b4a1f);
          dSub.setPadding(0, dp(2), 0, dp(6));
          dupBannerHost.addView(dSub, -1, -2);

          LinearLayout actRow = row();
          chipButton(
              actRow,
              t("✕ ข้าม (ซ้ำ)", "✕ Skip dup"),
              0xffffffff,
              0xff9c4a00,
              () -> {
                String pid = r.optString("photo");
                slips.edit().putString(pid, "").apply();
                new File(getFilesDir(), pid + ".jpg").delete();
                dlg.dismiss();
                render();
                toast(t("ข้ามรายการซ้ำแล้ว", "Duplicate skipped"));
              });
          if (!"__slip__".equals(match.groupId)) {
            chipButton(
                actRow,
                t("🔗 รวมเข้าตัวเดิม", "🔗 Merge into existing"),
                0xff006b5b,
                0xffffffff,
                () -> {
                  try {
                    SharedPreferences gp = Groups.prefs(this, match.groupId);
                    JSONObject existObj = null;
                    String outRaw = gp.getString("out-" + match.id, "");
                    if (!outRaw.isEmpty()) existObj = new JSONObject(outRaw);
                    if (existObj == null) {
                      JSONArray cache = new JSONArray(gp.getString("cache", "[]"));
                      for (int ci = 0; ci < cache.length(); ci++) {
                        JSONObject cj = cache.getJSONObject(ci);
                        if (match.id.equals(cj.optString("id"))) {
                          existObj = cj;
                          break;
                        }
                      }
                    }
                    if (existObj == null) {
                      toast(t("ไม่พบรายการเดิม", "Original entry not found"));
                      return;
                    }
                    String[] splitErr = {""};
                    String mergedSplit =
                        typeIdx[0] == 0 ? splitCtrl.buildSplitOrError(finalAmtCents, splitErr) : "";
                    if (!mergedSplit.isEmpty() && Group.isCustomSplit(mergedSplit)) {
                      existObj.put("split", mergedSplit);
                    }
                    if (!str(note).isEmpty()) {
                      String oldNote = existObj.optString("note", "");
                      existObj.put(
                          "note", oldNote.isEmpty() ? str(note) : oldNote + " | " + str(note));
                    }
                    existObj.put("change", UUID.randomUUID().toString());
                    SharedPreferences.Editor ged = gp.edit();
                    ged.putString("out-" + match.id, existObj.toString());
                    String pid = r.optString("photo");
                    if (!pid.isEmpty()) {
                      ged.putString("receipt-" + match.id, pid);
                      slips.edit().putString(pid, "").apply();
                    }
                    ged.apply();
                    dlg.dismiss();
                    render();
                    if (match.groupId.equals(Groups.activeId(this))) sync();
                    toast(
                        t(
                            "รวมรายละเอียดใบเสร็จเข้าตัวเดิมแล้ว",
                            "Merged receipt into existing entry"));
                  } catch (Exception ex) {
                    toast(t("รวมรายการไม่สำเร็จ", "Failed to merge"));
                  }
                });
          }
          dupBannerHost.addView(actRow, -1, -2);
        };

    amount.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable s) {
            updateAmounts.run();
            refreshDupBanner.run();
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
                      ai =
                          isReceipt
                              ? Gemini.parseReceipt(getApplicationContext(), bmp, catsSnapshot)
                              : Gemini.parseSlip(getApplicationContext(), bmp, catsSnapshot);
                    } finally {
                      bmp.recycle();
                    }
                    runOnUiThread(
                        () -> {
                          aiBtnHolder[0].setEnabled(true);
                          aiBtnHolder[0].setText(t("✨ อ่านด้วย AI", "✨ Scan with AI"));
                          if (!dlg.isShowing()) return;
                          for (String k : new String[] {"reference", "time"})
                            if (!ai.optString(k).isEmpty())
                              try {
                                r.put(k, ai.optString(k));
                              } catch (JSONException ignored) {
                              }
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
                          if (!ai.optString("payment_method").isEmpty()) {
                            selectedMethod[0] = ai.optString("payment_method");
                            priorMethod[0] = selectedMethod[0];
                          }
                          if (!ai.optString("category").isEmpty()
                              && choices.contains(ai.optString("category"))) {
                            selectedCat[0] = ai.optString("category");
                            catHint.setText(t("✨ แนะนำโดย AI", "✨ Suggested by AI"));
                            catHint.setVisibility(View.VISIBLE);
                            renderCatChips[0].run();
                          }
                          if (isReceipt) {
                            receiptItemsRef[0] = ai.optJSONArray("items");
                            receiptItemAssignRef[0] = null;
                            receiptScRef[0] = ai.optString("service_charge", "");
                            receiptVatRef[0] = ai.optString("vat", "");
                            renderReceiptItems[0].run();
                          }
                          aiParsed[0] = true;
                          sourcePill.setText(
                              isReceipt
                                  ? t("ใบเสร็จ • AI ✨", "Receipt • AI ✨")
                                  : t("จากสลิป • AI ✨", "Slip • AI ✨"));
                          refreshForm[0].run();
                          refreshDupBanner.run();
                          toast(
                              isReceipt
                                  ? t("✨ AI อ่านใบเสร็จเรียบร้อย", "✨ AI parsed receipt")
                                  : t("✨ AI อ่านสลิปเรียบร้อย", "✨ AI parsed slip"));
                        });
                  } catch (Exception ex) {
                    String err = ex.getMessage() == null ? "" : " (" + ex.getMessage() + ")";
                    runOnUiThread(
                        () -> {
                          aiBtnHolder[0].setEnabled(true);
                          aiBtnHolder[0].setText(t("✨ อ่านด้วย AI", "✨ Scan with AI"));
                          toast(t("เรียก AI ไม่สำเร็จ", "AI failed") + err);
                        });
                  }
                });
          });
    }

    refreshForm[0].run();
    renderReceiptItems[0].run();
    refreshDupBanner.run();
    dlg.setContentView(root);
    dlg.show();

    if (p.contains("sheet")) {
      SharedPreferences prefs = p;
      SharedPreferences.OnSharedPreferenceChangeListener listener =
          (source, key) -> {
            String watchKey = typeIdx[0] == 3 ? "groupIncomeCategories" : "groupCategories";
            if (!watchKey.equals(key) || !dlg.isShowing() || targetPrefs[0] != prefs) return;
            List<String> updated =
                typeIdx[0] == 3 ? incomeCategories(prefs) : categories(prefs);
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
      listener.onSharedPreferenceChanged(
          prefs, typeIdx[0] == 3 ? "groupIncomeCategories" : "groupCategories");
      dlg.setOnDismissListener(d -> prefs.unregisterOnSharedPreferenceChangeListener(listener));
      if (System.currentTimeMillis() - prefs.getLong("categoriesReceived", 0) > 15000) sync();
    }

    String[] approvedDuplicate = {""};
    saveBtn.setOnClickListener(
        v -> {
          try {
            LocalDate day = LocalDate.parse(dateIso[0]);
            if (day.getYear() < 2000 || day.getYear() > 2100) throw new Exception();
            boolean selfTransfer = typeIdx[0] == 2;
            boolean isInc = typeIdx[0] == 3;
            if (selfTransfer && str(title).isEmpty())
              title.setText(t("โอนระหว่างบัญชี", "Own-account transfer"));
            if (str(title).isEmpty()
                || str(title).length() > 200
                || str(destination).length() > 200
                || str(note).length() > 2000) throw new Exception();
            String id = r.optString("id", UUID.randomUUID().toString());
            boolean repay = typeIdx[0] == 1;
            SharedPreferences dst = targetPrefs[0];
            if (dst.contains("recoveryJob") || dst.contains("periodTarget")) {
              toast(
                  t(
                      "ตรวจการกู้คืนหรือรายการต่างรอบก่อน",
                      "Resolve recovery or held entries first"));
              return;
            }
            if (!Arrays.equals(rosterRef[0], names(dst))) {
              toast(
                  t(
                      "รายชื่อเปลี่ยน กรุณาเปิดรายการใหม่",
                      "Member list changed. Please reopen this entry."));
              return;
            }
            String paid = selectedPayer[0], split = "";
            if (selfTransfer || isInc) split = paid;
            else if (repay) {
              split = selectedRecv[0];
              if (split.equals(paid)) {
                toast(t("ผู้รับต้องต่างจากผู้จ่าย", "Recipient must differ from payer"));
                return;
              }
            } else {
              String[] splitErr = {""};
              split = splitCtrl.buildSplitOrError(cents(str(amount)), splitErr);
              if (split.isEmpty()) {
                toast(splitErr[0]);
                return;
              }
            }
            if (slip && slips.getString(r.optString("photo"), "").isEmpty()) {
              toast(t("สลิปนี้จัดการแล้ว", "This slip was already processed"));
              dlg.dismiss();
              return;
            }
            String methodVal = selfTransfer ? "โอนเงิน" : selectedMethod[0];
            String savedType =
                isInc ? "income" : (selfTransfer ? "transfer" : (repay ? "settlement" : "expense"));
            String savedBank =
                "เงินสด".equals(methodVal) ? "" : banks[bank.getSelectedItemPosition()];
            String savedCat = (repay || selfTransfer) ? "" : selectedCat[0];
            String savedAmt = java.math.BigDecimal.valueOf(cents(str(amount)), 2).toPlainString();
            String savedDesc = str(title);
            String saveId = id;
            if (slip && !existing && "expense".equals(savedType)) {
              String evidence =
                  Rules.slipId(
                      r.optString("photo"),
                      savedBank,
                      r.optString("reference"),
                      day.toString(),
                      r.optString("time"),
                      savedAmt,
                      str(destination));
              JSONObject match =
                  new LedgerRepository(dst)
                      .duplicate(
                          evidence,
                          day.toString(),
                          savedAmt,
                          savedBank,
                          str(destination),
                          savedDesc);
              String confirmation = evidence + targetGroupId[0] + savedAmt + savedDesc + day;
              if (match != null && !confirmation.equals(approvedDuplicate[0])) {
                LinearLayout warning = col();
                warning.setPadding(dp(24), dp(18), dp(24), dp(20));
                line(warning, t("พบรายการที่อาจซ้ำ", "Possible duplicate"), 20);
                line(
                    warning,
                    match.optString("description") + " • ฿" + match.optString("amount"),
                    17);
                muted(
                    warning,
                    match.optString("date")
                        + " • "
                        + match.optString("bank")
                        + " • "
                        + match.optString("paid_by"),
                    14);
                Dialog sheet = new Dialog(this);
                sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
                style(warning, 0xffffffff, 24, 0xffe3ece8);
                tonalButton(
                    warning,
                    t("ดูรายการเดิม", "View previous entry"),
                    () ->
                        new AlertDialog.Builder(this)
                            .setTitle(match.optString("description"))
                            .setMessage(
                                describe(match)
                                    + "\n"
                                    + match.optString("category")
                                    + " • "
                                    + match.optString("payment_method")
                                    + "\n"
                                    + match.optString("note"))
                            .setPositiveButton(t("ปิด", "Close"), null)
                            .show());
                subtleButton(
                    warning,
                    t("ยืนยันบันทึกแยก", "Save separately"),
                    () -> {
                      sheet.dismiss();
                      approvedDuplicate[0] = confirmation;
                      saveBtn.performClick();
                    });
                subtleButton(warning, t("ยกเลิก", "Cancel"), sheet::dismiss);
                sheet.setContentView(warning);
                sheet.show();
                sheet.getWindow().setGravity(Gravity.BOTTOM);
                sheet.getWindow().setLayout(-1, -2);
                sheet.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                return;
              }
              approvedDuplicate[0] = "";
              saveId =
                  evidence
                      + (match == null ? "" : "_" + UUID.randomUUID().toString().substring(0, 12));
            }
            Recurring.Rule createdRule = null;
            if (!existing && recEnableCb.isChecked() && (typeIdx[0] == 0 || typeIdx[0] == 3)) {
              int curI = 1, maxI = 0;
              if (recLimitedRef[0]) {
                try {
                  if (!str(rCurInstEt).isEmpty())
                    curI = Math.max(1, Integer.parseInt(str(rCurInstEt)));
                } catch (Exception ignored) {
                }
                try {
                  if (!str(rMaxInstEt).isEmpty())
                    maxI = Math.max(0, Integer.parseInt(str(rMaxInstEt)));
                } catch (Exception ignored) {
                }
                if (maxI <= 0) {
                  toast(t("กรอกจำนวนงวดทั้งหมด", "Enter total installments"));
                  return;
                }
              }
              int chosenDay = recDayRef[0];
              try {
                chosenDay = Recurring.clampDay(Integer.parseInt(str(rDayEt)));
              } catch (Exception ignored) {
              }
              if (maxI > 0) savedDesc = Recurring.formattedDescription(str(title), curI, maxI);
              String newRuleId = Recurring.newRuleId();
              YearMonth entryYm = YearMonth.from(day);
              saveId = Recurring.recordId(newRuleId, entryYm);
              if (maxI == 0 || curI < maxI) {
                createdRule = new Recurring.Rule();
                createdRule.id = newRuleId;
                createdRule.type = savedType;
                createdRule.description = str(title);
                createdRule.amount = savedAmt;
                createdRule.category = savedCat;
                createdRule.paidBy = paid;
                createdRule.split = split;
                createdRule.paymentMethod = methodVal;
                createdRule.bank = savedBank;
                createdRule.note = str(note);
                createdRule.dayOfMonth = chosenDay;
                createdRule.endOfMonth = recEomRef[0];
                createdRule.autoPost = recAutoRef[0];
                createdRule.totalInstallments = maxI;
                createdRule.nextInstallment = maxI > 0 ? curI + 1 : 1;
                createdRule.startMonth = entryYm.toString();
                createdRule.lastPostedMonth = entryYm.toString();
                createdRule.enabled = true;
              }
            }
            JSONObject j =
                new JSONObject()
                    .put("id", saveId)
                    .put("date", day.toString())
                    .put("description", savedDesc)
                    .put("amount", savedAmt)
                    .put("paid_by", paid)
                    .put("split", split)
                    .put("type", savedType)
                    .put("category", savedCat)
                    .put("note", str(note))
                    .put("payment_method", methodVal)
                    .put("bank", savedBank)
                    .put("source", origin)
                    .put("status", cancel.isChecked() ? "void" : "active")
                    .put("version", r.optString("version"))
                    .put("change", UUID.randomUUID().toString());
            j.put("_sheet", dst.getString("sheet", null));
            SharedPreferences.Editor e = dst.edit().putString("out-" + saveId, j.toString());
            if (slip) e.putString("receipt-" + saveId, r.optString("photo"));
            String destKey = destinationKey(str(destination));
            e.putString("dest:" + saveId, str(destination));
            if (!destKey.isEmpty() && !cancel.isChecked() && !repay && !selfTransfer && !isInc) {
              String category = j.getString("category");
              if (category.isEmpty()) e.remove("defaultCat:" + destKey);
              else e.putString("defaultCat:" + destKey, category);
            }
            if (!e.commit()) throw new IOException();
            if (createdRule != null) {
              List<Recurring.Rule> rList = loadRecurringRules(dst);
              rList.add(createdRule);
              saveRecurringRules(dst, rList);
            } else if (existing && Recurring.isRecurringRecordId(saveId)) {
              markRecurringConfirmedByRecordId(dst, saveId);
            }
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
            if (onSaved != null) onSaved.run();
            sync();
            toast(
                createdRule != null
                    ? t("บันทึกและตั้งเป็นรายการประจำแล้ว", "Saved & scheduled monthly")
                    : t("บันทึกแล้ว", "Saved"));
          } catch (Exception ex) {
            toast(
                t("กรุณาตรวจชื่อรายการ ยอดเงิน และวันที่", "Please check title, amount, and date"));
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
            "รายการผ่อนเหล่านี้จะถูกติ๊กออกอัตโนมัติในรอบบิลถัดไป เพราะนับยอดเต็มไปแล้ว"
                + " แตะลบหากต้องการนำเข้าใหม่",
            "These installment plans auto-skip in future PDFs because the full amount was already"
                + " recorded. Tap remove to re-enable."),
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
            .setMessage(
                name + "\n" + t("กำลังลองปลดล็อกด้วยรหัสที่จำไว้…", "Trying saved passwords…"))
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
      TextView err =
          line(l, t("รหัสผ่านไม่ถูกต้อง กรุณาลองใหม่", "Wrong password, please try again"), 13);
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
    remember.setText(
        t("จำรหัสผ่านนี้ไว้ (เข้ารหัสในเครื่อง)", "Remember password (encrypted on-device)"));
    remember.setChecked(true);
    l.addView(remember);

    new AlertDialog.Builder(this)
        .setTitle(t("ใส่รหัสไฟล์ PDF", "Unlock PDF"))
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
            .setTitle(t("กำลังอ่านไฟล์ PDF", "Parsing PDF"))
            .setMessage(
                aiReady
                    ? t(
                        "✨ กำลังใช้ Gemini AI อ่านรายการทั้งหมด (" + unlocked.pageCount + " หน้า)…",
                        "✨ Reading all transactions with Gemini AI ("
                            + unlocked.pageCount
                            + " pages)…")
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
          Statements.StatementTotals stmtTotals = null;
          Statements.ChecksumReport checksum = null;
          boolean usedAi = false;
          String aiErr = "";
          if (aiReady) {
            try {
              Gemini.StatementResult sr =
                  Gemini.parseStatement(
                      getApplicationContext(),
                      unlocked.decryptedPdfBytes,
                      unlocked.extractedText,
                      unlocked.structuredText,
                      fileName,
                      catsSnapshot);
              if (!sr.issuer.isEmpty()) issuer = sr.issuer;
              parsed = sr.items;
              stmtTotals = sr.totals;
              checksum = sr.checksum;
              usedAi = true;
            } catch (Exception ex) {
              aiErr = ex.getMessage() == null ? "AI error" : ex.getMessage();
            }
          }
          if (parsed.isEmpty()) {
            parsed =
                Statements.parseOfflineCombined(
                    unlocked.extractedText,
                    unlocked.structuredText,
                    fileName,
                    LocalDate.now().getYear());
            if (issuer.isEmpty())
              issuer = Statements.detectCardIssuer(unlocked.extractedText, fileName);
            stmtTotals =
                Statements.extractStatementTotals(unlocked.extractedText, unlocked.structuredText);
            checksum = Statements.verifyChecksum(parsed, stmtTotals);
          } else if (stmtTotals == null) {
            stmtTotals =
                Statements.extractStatementTotals(unlocked.extractedText, unlocked.structuredText);
            checksum = Statements.verifyChecksum(parsed, stmtTotals);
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
          summary.statementTotals = stmtTotals;
          summary.checksum = checksum;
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
                  toast(
                      t("เรียก AI ไม่สำเร็จ สลับใช้ออฟไลน์แล้ว", "AI failed; used offline parser"));
                }
                SharedPreferences initPrefs = Groups.prefs(this, initialGroupId);
                List<String> initMembers = Arrays.asList(names(initPrefs));
                PdfVault.DraftStatement ds =
                    PdfVault.createDraft(
                        this,
                        fileName,
                        finalIssuer,
                        finalUsedAi,
                        initialGroupId,
                        member(initPrefs),
                        initMembers,
                        summary);
                render();
                reviewPdfDraft(ds, false);
              });
        });
  }

  private String formatDraftSplitSummary(
      PdfVault.DraftEntry de, List<String> ids) {
    if (ids.size() <= 1 || de.mr.item.isPayment || de.mr.item.isCredit)
      return t("จ่ายคนเดียว", "Solo");
    if (de.customSplit != null
        && !de.customSplit.isEmpty()
        && Group.isCustomSplit(de.customSplit)
        && Group.parseSplitShares(de.mr.item.cents, de.customSplit) != null) {
      return formatSplitDisplay(de.customSplit);
    }
    int n = 0;
    for (String mId : ids) if (de.splitMembers.contains(mId)) n++;
    if (n <= 0) n = ids.size();
    return n == 1
        ? t("จ่ายคนเดียว", "Solo")
        : t("หาร " + n + " คน", "Split " + n);
  }

  private String commitDraftEntries(
      PdfVault.DraftStatement ds,
      List<PdfVault.DraftEntry> batch,
      String targetGroupId,
      String targetGroupName,
      String paid,
      List<String> ids) {
    if (batch == null || batch.isEmpty()) return "";
    try {
      SharedPreferences dst = Groups.prefs(this, targetGroupId);
      SharedPreferences.Editor ed = dst.edit();
      Set<String> extraSyncGroups = new LinkedHashSet<>();
      List<String> fpsToRecord = new ArrayList<>();
      int savedCnt = 0, updatedCnt = 0, voidedCnt = 0, skippedPlansCnt = 0;

      for (PdfVault.DraftEntry de : batch) {
        if (!PdfVault.REVIEW_PENDING.equals(de.reviewState)) continue;
        Statements.MatchResult mr = de.mr;
        if (Statements.ACTION_SKIP.equals(mr.action)) {
          mr.action =
              Statements.STATUS_INST_FULL_FOUND.equals(mr.status)
                  ? Statements.ACTION_VOID_FULL_AND_ADD
                  : Statements.ACTION_ADD;
        }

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
          de.reviewState = PdfVault.REVIEW_SAVED;
          de.checked = false;
          de.savedGroupName = t("จำแผนผ่อน", "Plan skipped");
          skippedPlansCnt++;
          continue;
        }

        if (Statements.ACTION_UPDATE_AMOUNT.equals(mr.action) && mr.matched != null) {
          if (mutateExistingEntry(mr.matched.groupId, mr.matched.id, mr.item.amount, false)) {
            extraSyncGroups.add(mr.matched.groupId);
            fpsToRecord.add(mr.item.fingerprint);
            de.reviewState = PdfVault.REVIEW_SAVED;
            de.checked = false;
            de.savedGroupName = t("อัปเดตยอด", "Updated");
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
          String split = "";
          if (de.customSplit != null
              && !de.customSplit.isEmpty()
              && Group.isCustomSplit(de.customSplit)
              && Group.parseSplitShares(mr.item.cents, de.customSplit) != null) {
            split = de.customSplit;
          } else {
            for (String mId : ids)
              if (de.splitMembers.contains(mId)) split += (split.isEmpty() ? "" : ",") + mId;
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
          j.put("_sheet", dst.getString("sheet", null));
          ed.putString("out-" + id, j.toString());
          ed.putString("dest:" + id, mr.item.description);
          String dk = destinationKey(mr.item.description);
          if (!dk.isEmpty() && !mr.item.category.isEmpty())
            ed.putString("defaultCat:" + dk, mr.item.category);
          fpsToRecord.add(mr.item.fingerprint);
          de.reviewState = PdfVault.REVIEW_SAVED;
          de.checked = false;
          de.savedGroupName = targetGroupName;
          savedCnt++;
        }
      }

      if (savedCnt == 0 && updatedCnt == 0 && skippedPlansCnt == 0) return "";
      if (savedCnt > 0 && !ed.commit()) throw new IOException();
      PdfVault.recordImportedFingerprints(this, fpsToRecord);
      PdfVault.setLastGroupForIssuer(this, ds.issuer, targetGroupId);
      PdfVault.saveDraft(this, ds);

      if (targetGroupId.equals(Groups.activeId(this))) {
        sync();
      } else if (!Groups.LOCAL_ID.equals(targetGroupId) && dst.contains("url")) {
        network.execute(
            () -> {
              try {
                RetryJob.schedule(this, targetGroupId, dst);
                Sync.run(dst);
              } catch (Exception ignored) {
              }
            });
      }
      for (String gid : extraSyncGroups) {
        if (!gid.equals(targetGroupId) && !Groups.LOCAL_ID.equals(gid)) {
          SharedPreferences gp = Groups.prefs(this, gid);
          if (gp.contains("url"))
            network.execute(
                () -> {
                  try {
                    RetryJob.schedule(this, gid, gp);
                    Sync.run(gp);
                  } catch (Exception ignored) {
                  }
                });
        }
      }

      StringBuilder msg = new StringBuilder();
      if (savedCnt > 0)
        msg.append(
            t(
                "✓ บันทึก " + savedCnt + " รายการเข้า \"" + targetGroupName + "\"",
                "✓ Saved " + savedCnt + " to \"" + targetGroupName + "\""));
      if (voidedCnt > 0)
        msg.append(msg.length() > 0 ? " • " : "")
            .append(t("ยกเลิกยอดเต็ม " + voidedCnt, "Voided " + voidedCnt));
      if (updatedCnt > 0)
        msg.append(msg.length() > 0 ? " • " : "")
            .append(t("อัปเดตยอด " + updatedCnt, "Updated " + updatedCnt));
      if (skippedPlansCnt > 0)
        msg.append(msg.length() > 0 ? " • " : "")
            .append(
                t("จำแผนผ่อน " + skippedPlansCnt, "Remembered " + skippedPlansCnt + " plan(s)"));
      return msg.toString();
    } catch (Exception ex) {
      toast(t("บันทึกไม่สำเร็จ กรุณาลองใหม่", "Save failed, please try again"));
      return "";
    }
  }

  void reviewPdfDraft(PdfVault.DraftStatement ds, boolean startFocusMode) {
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

    // Target Group, Payer, and Categories state
    List<Groups.Entry> allGroups = Groups.list(this);
    Groups.Entry initGroup = Groups.find(this, ds.targetGroupId);
    if (initGroup == null || !initGroup.id.equals(ds.targetGroupId)) {
      initGroup = Groups.find(this, Groups.activeId(this));
      ds.targetGroupId = initGroup.id;
    }
    Groups.Entry[] targetGroup = {initGroup};
    SharedPreferences[] targetPrefs = {Groups.prefs(this, initGroup.id)};
    List<String> ids = new ArrayList<>(Arrays.asList(names(targetPrefs[0])));
    String[] selectedPayer = {
      (ds.payer != null && ids.contains(ds.payer)) ? ds.payer : member(targetPrefs[0])
    };
    ds.payer = selectedPayer[0];
    List<String> groupCats = new ArrayList<>(categories(targetPrefs[0]));

    // Ensure every pending entry has valid member defaults for current group
    Runnable normalizeEntrySplitsForGroup =
        () -> {
          for (PdfVault.DraftEntry de : ds.entries) {
            if (!PdfVault.REVIEW_PENDING.equals(de.reviewState)) continue;
            Set<String> valid = new LinkedHashSet<>();
            for (String m : ids) if (de.splitMembers.contains(m)) valid.add(m);
            de.splitMembers.clear();
            if (valid.isEmpty()) de.splitMembers.addAll(ids);
            else de.splitMembers.addAll(valid);
            if (!de.customSplit.isEmpty()) {
              List<String> csMem = Group.splitMembers(de.customSplit);
              boolean ok = !csMem.isEmpty();
              for (String m : csMem) if (!ids.contains(m)) ok = false;
              if (!ok) de.customSplit = "";
            }
          }
        };
    normalizeEntrySplitsForGroup.run();

    // Hybrid Mode & Filter State
    boolean[] focusMode = {startFocusMode && ds.pendingCount() > 0};
    String[] listTab = {PdfVault.REVIEW_PENDING};
    String[] searchQuery = {""};
    String[] promptMerchantKey = {""};
    String[] promptMerchantDesc = {""};
    String[] promptCategory = {""};
    int[] promptCount = {0};
    boolean[] deletedOnClose = {false};

    Runnable switchGroupTo =
        () -> {
          targetPrefs[0] = Groups.prefs(this, targetGroup[0].id);
          ds.targetGroupId = targetGroup[0].id;
          ids.clear();
          ids.addAll(Arrays.asList(names(targetPrefs[0])));
          selectedPayer[0] = member(targetPrefs[0]);
          ds.payer = selectedPayer[0];
          groupCats.clear();
          groupCats.addAll(categories(targetPrefs[0]));
          normalizeEntrySplitsForGroup.run();
          PdfVault.saveDraft(this, ds);
        };

    // --- Top Material 3 Bar ---
    LinearLayout topBar = row();
    topBar.setPadding(dp(14), dp(12), dp(14), dp(8));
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
    hTitle.setTextSize(16.5f);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(this);
    hSub.setTextSize(11.5f);
    hSub.setTextColor(0xff55635d);
    hSub.setSingleLine();
    hSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));

    TextView modeToggleBtn = new TextView(this);
    modeToggleBtn.setTextSize(12);
    modeToggleBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    modeToggleBtn.setPadding(dp(12), dp(7), dp(12), dp(7));
    topBar.addView(modeToggleBtn, -2, -2);
    root.addView(topBar, -1, -2);

    // --- Compact Fixed Header Area (Progress, Checksum, Group/Payer, Tabs, Search, Smart Rule Banner) ---
    LinearLayout headerArea = new LinearLayout(this);
    headerArea.setOrientation(LinearLayout.VERTICAL);
    headerArea.setPadding(dp(14), 0, dp(14), dp(4));
    root.addView(headerArea, -1, -2);

    LinearLayout progressBox = new LinearLayout(this);
    progressBox.setOrientation(LinearLayout.VERTICAL);
    progressBox.setPadding(dp(12), dp(8), dp(12), dp(8));
    style(progressBox, 0xffffffff, 18, 0xffdceae4);
    headerArea.addView(progressBox, -1, -2);

    LinearLayout tabsContainer = new LinearLayout(this);
    tabsContainer.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(-1, -2);
    tcLp.setMargins(0, dp(8), 0, dp(6));
    headerArea.addView(tabsContainer, tcLp);

    // Persistent Search + Select All row (kept outside rebuilt list so keyboard never drops!)
    LinearLayout searchRow = row();
    EditText searchInput = new EditText(this);
    searchInput.setSingleLine();
    searchInput.setHint(t("🔍 ค้นหาชื่อร้าน หรือหมวด...", "🔍 Search merchant or category..."));
    searchInput.setTextSize(12.5f);
    searchInput.setTextColor(0xff141d1a);
    searchInput.setHintTextColor(0xff788781);
    searchInput.setPadding(dp(12), dp(7), dp(12), dp(7));
    style(searchInput, 0xffffffff, 18, 0xffd6e4de);
    searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, -2, 1));
    TextView selectAllBtn = new TextView(this);
    selectAllBtn.setTextSize(11.5f);
    selectAllBtn.setTextColor(0xff364540);
    selectAllBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    selectAllBtn.setPadding(dp(10), dp(8), dp(10), dp(8));
    style(selectAllBtn, 0xffffffff, 18, 0xffd6e4de);
    LinearLayout.LayoutParams saLp = new LinearLayout.LayoutParams(-2, -2);
    saLp.setMargins(dp(6), 0, 0, 0);
    searchRow.addView(selectAllBtn, saLp);
    LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(-1, -2);
    srLp.setMargins(0, 0, 0, dp(4));
    headerArea.addView(searchRow, srLp);

    // Same-Merchant Smart Rule Banner
    LinearLayout merchantBanner = row();
    merchantBanner.setPadding(dp(12), dp(8), dp(10), dp(8));
    style(merchantBanner, 0xffefe8fb, 16, 0xffd6c7f5);
    LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(-1, -2);
    mbLp.setMargins(0, dp(2), 0, dp(4));
    merchantBanner.setVisibility(View.GONE);
    headerArea.addView(merchantBanner, mbLp);

    // --- Scrollable Main Body ---
    ScrollView sv = new ScrollView(this);
    LinearLayout bodyContainer = new LinearLayout(this);
    bodyContainer.setOrientation(LinearLayout.VERTICAL);
    bodyContainer.setPadding(dp(14), dp(4), dp(14), dp(16));
    sv.addView(bodyContainer);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    // --- Context-Aware Sticky Bottom Bar ---
    View divider = new View(this);
    divider.setBackgroundColor(0xffdce7e2);
    root.addView(divider, -1, Math.max(1, dp(1)));
    LinearLayout bottomArea = new LinearLayout(this);
    bottomArea.setOrientation(LinearLayout.VERTICAL);
    bottomArea.setBackgroundColor(0xffffffff);
    bottomArea.setPadding(dp(14), dp(8), dp(14), dp(12));
    root.addView(bottomArea, -1, -2);

    Runnable[] renderAll = {null};
    Runnable renderKeepScroll =
        () -> {
          int sy = sv.getScrollY();
          renderAll[0].run();
          sv.post(() -> sv.scrollTo(0, sy));
        };

    // Helper: trigger Same-Merchant Category Rule Banner if other pending items share merchant
    java.util.function.BiConsumer<PdfVault.DraftEntry, String> maybeTriggerMerchantRule =
        (sourceEntry, newCat) -> {
          if (newCat == null || newCat.isEmpty()) return;
          String dk = destinationKey(sourceEntry.mr.item.description);
          if (dk.isEmpty()) return;
          int matches = 0;
          for (PdfVault.DraftEntry other : ds.entries) {
            if (other == sourceEntry || !PdfVault.REVIEW_PENDING.equals(other.reviewState)) continue;
            if (dk.equals(destinationKey(other.mr.item.description))
                && !newCat.equals(other.mr.item.category)) {
              matches++;
            }
          }
          if (matches > 0) {
            promptMerchantKey[0] = dk;
            promptMerchantDesc[0] = sourceEntry.mr.item.description;
            promptCategory[0] = newCat;
            promptCount[0] = matches;
          }
        };

    // Helper: open full editPdfStatementItem synced with DraftEntry
    java.util.function.Consumer<PdfVault.DraftEntry> openFullEditor =
        de -> {
          Map<Statements.MatchResult, Set<String>> tmpSp = new IdentityHashMap<>();
          Map<Statements.MatchResult, String> tmpCs = new IdentityHashMap<>();
          tmpSp.put(de.mr, new LinkedHashSet<>(de.splitMembers));
          if (de.customSplit != null && !de.customSplit.isEmpty())
            tmpCs.put(de.mr, de.customSplit);
          String prevCat = de.mr.item.category;
          editPdfStatementItem(
              de.mr,
              ids,
              groupCats,
              tmpSp,
              tmpCs,
              () -> {
                de.splitMembers.clear();
                Set<String> updatedSp = tmpSp.get(de.mr);
                if (updatedSp != null && !updatedSp.isEmpty()) de.splitMembers.addAll(updatedSp);
                else de.splitMembers.addAll(ids);
                String updatedCs = tmpCs.get(de.mr);
                de.customSplit = updatedCs == null ? "" : updatedCs;
                if (!de.mr.item.category.equals(prevCat)) {
                  maybeTriggerMerchantRule.accept(de, de.mr.item.category);
                }
                PdfVault.saveDraft(this, ds);
                renderKeepScroll.run();
              });
        };

    searchInput.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable s) {
            String next = s == null ? "" : s.toString();
            if (!next.equals(searchQuery[0])) {
              searchQuery[0] = next;
              renderAll[0].run();
            }
          }
        });

    modeToggleBtn.setOnClickListener(
        v -> {
          if (!focusMode[0] && ds.pendingCount() == 0) {
            toast(t("ไม่มีรายการรอตรวจแล้ว", "No pending items left"));
            return;
          }
          focusMode[0] = !focusMode[0];
          PdfVault.saveDraft(this, ds);
          renderAll[0].run();
          sv.post(() -> sv.scrollTo(0, 0));
        });

    renderAll[0] =
        () -> {
          List<PdfVault.DraftEntry> pendingList = new ArrayList<>();
          List<PdfVault.DraftEntry> savedList = new ArrayList<>();
          List<PdfVault.DraftEntry> skippedList = new ArrayList<>();
          long pendSum = 0;
          for (PdfVault.DraftEntry de : ds.entries) {
            if (PdfVault.REVIEW_PENDING.equals(de.reviewState)) {
              pendingList.add(de);
              pendSum += de.mr.item.cents;
            } else if (PdfVault.REVIEW_SAVED.equals(de.reviewState)) {
              savedList.add(de);
            } else {
              skippedList.add(de);
            }
          }
          int pendCnt = pendingList.size();
          int savCnt = savedList.size();
          int skipCnt = skippedList.size();
          int actionable = pendCnt + savCnt;
          int pct = actionable == 0 ? 100 : Math.round((savCnt * 100f) / actionable);

          // Top bar text & toggle pill
          if (focusMode[0]) {
            hTitle.setText(t("⚡ ตรวจทีละใบ • ", "⚡ Focus • ") + ds.issuer);
            hSub.setText(
                pendCnt > 0
                    ? t(
                        "ใบที่ "
                            + (Math.min(ds.focusIndex, pendCnt - 1) + 1)
                            + " จาก "
                            + pendCnt
                            + " ที่รอตรวจ (ทำแล้ว "
                            + savCnt
                            + "/"
                            + actionable
                            + ")",
                        "Item "
                            + (Math.min(ds.focusIndex, pendCnt - 1) + 1)
                            + " of "
                            + pendCnt
                            + " pending ("
                            + savCnt
                            + "/"
                            + actionable
                            + " done)")
                    : t("ตรวจครบทุกรายการแล้ว", "All items reviewed"));
            modeToggleBtn.setText(t("☰ ดูลิสต์", "☰ List"));
            modeToggleBtn.setTextColor(0xff005144);
            style(modeToggleBtn, 0xffffffff, 18, 0xffcfe0d9);
          } else {
            hTitle.setText(t("บิลบัตร • ", "Card bill • ") + ds.issuer);
            hSub.setText(t("Auto-save คิวค้างไว้ตลอด • ", "Auto-saved draft • ") + ds.fileName);
            modeToggleBtn.setText(t("⚡ ตรวจทีละใบ", "⚡ Focus"));
            if (pendCnt > 0) {
              modeToggleBtn.setTextColor(0xffffffff);
              style(modeToggleBtn, 0xff006b5b, 18, 0);
            } else {
              modeToggleBtn.setTextColor(0xff889891);
              style(modeToggleBtn, 0xffe3ece8, 18, 0);
            }
          }

          // Progress + Checksum + Group/Payer Compact Box
          progressBox.removeAllViews();
          if (focusMode[0]) {
            LinearLayout barTrack = new LinearLayout(this);
            barTrack.setOrientation(LinearLayout.HORIZONTAL);
            style(barTrack, 0xffe3efe9, 6, 0);
            View barFill = new View(this);
            style(barFill, 0xff006b5b, 6, 0);
            barTrack.addView(barFill, new LinearLayout.LayoutParams(0, -1, Math.max(0.001f, pct)));
            if (pct < 100) {
              barTrack.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 100 - pct));
            }
            progressBox.setPadding(0, dp(2), 0, dp(2));
            progressBox.setBackground(null);
            progressBox.addView(barTrack, -1, dp(6));
          } else {
            progressBox.setPadding(dp(12), dp(8), dp(12), dp(8));
            style(progressBox, 0xffffffff, 18, 0xffdceae4);
            LinearLayout pTop = row();
            TextView pLbl = new TextView(this);
            pLbl.setText(
                t(
                    "ตรวจแล้ว " + savCnt + "/" + actionable + " • เหลือ " + pendCnt + " รายการ",
                    "Done " + savCnt + "/" + actionable + " • " + pendCnt + " left"));
            pLbl.setTextSize(12);
            pLbl.setTextColor(0xff141d1a);
            pLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            pTop.addView(pLbl, new LinearLayout.LayoutParams(0, -2, 1));
            TextView pSumTv = new TextView(this);
            pSumTv.setText(baht(pendSum));
            pSumTv.setTextSize(12.5f);
            pSumTv.setTextColor(0xff006b5b);
            pSumTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            pTop.addView(pSumTv, -2, -2);
            progressBox.addView(pTop, -1, -2);

            LinearLayout barTrack = new LinearLayout(this);
            barTrack.setOrientation(LinearLayout.HORIZONTAL);
            style(barTrack, 0xffe3efe9, 6, 0);
            LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(-1, dp(6));
            btLp.setMargins(0, dp(6), 0, dp(6));
            View barFill = new View(this);
            style(barFill, 0xff006b5b, 6, 0);
            barTrack.addView(barFill, new LinearLayout.LayoutParams(0, -1, Math.max(0.001f, pct)));
            if (pct < 100) {
              barTrack.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 100 - pct));
            }
            progressBox.addView(barTrack, btLp);

            LinearLayout pBot = row();
            Statements.ChecksumReport rep =
                Statements.recalculateChecksumFromMatches(
                    ds.allMatchResults(), ds.statementTotals, ds.checksum);
            TextView csTv = new TextView(this);
            if (rep != null && rep.isAvailable()) {
              if (rep.isMatched()) {
                csTv.setText(t("✓ ยอดตรงบิล 100%", "✓ Matches bill 100%"));
                csTv.setTextColor(0xff006b5b);
              } else {
                String sign = rep.diffCents >= 0 ? "+" : "-";
                csTv.setText(
                    t(
                        "⚠ ต่างจากบิล " + sign + baht(Math.abs(rep.diffCents)),
                        "⚠ Diff " + sign + baht(Math.abs(rep.diffCents))));
                csTv.setTextColor(0xff9a4400);
              }
            } else {
              csTv.setText(ds.usedAi ? "AI ✨" : t("ออฟไลน์", "Offline"));
              csTv.setTextColor(0xff55635d);
            }
            csTv.setTextSize(11.5f);
            csTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            pBot.addView(csTv, new LinearLayout.LayoutParams(0, -2, 1));

            // Compact Target Group & Payer pills
            if (allGroups.size() > 1) {
              TextView grpPill =
                  badge(
                      pBot,
                      t("ลง: ", "To: ")
                          + (targetGroup[0].isLocal ? "👤 " : "👥 ")
                          + targetGroup[0].name
                          + " ▾",
                      0xffe6f4ef,
                      0xff005144);
              grpPill.setOnClickListener(
                  v -> {
                    String[] gLabels = new String[allGroups.size()];
                    for (int i = 0; i < allGroups.size(); i++) {
                      Groups.Entry ge = allGroups.get(i);
                      gLabels[i] = (ge.isLocal ? "👤 " : "👥 ") + ge.name;
                    }
                    new AlertDialog.Builder(this)
                        .setTitle(t("เลือกกลุ่มปลายทาง", "Choose target group"))
                        .setItems(
                            gLabels,
                            (d, idx) -> {
                              targetGroup[0] = allGroups.get(idx);
                              switchGroupTo.run();
                              toast(
                                  t(
                                      "สลับปลายทางเป็น \"" + targetGroup[0].name + "\"",
                                      "Target switched to \"" + targetGroup[0].name + "\""));
                              renderAll[0].run();
                            })
                        .show();
                  });
            }
            if (ids.size() > 1) {
              TextView payPill =
                  badge(
                      pBot, t("จ่าย: ", "By: ") + selectedPayer[0] + " ▾", 0xfff0f5f2, 0xff364540);
              payPill.setOnClickListener(
                  v ->
                      new AlertDialog.Builder(this)
                          .setTitle(t("ใครเป็นคนจ่ายบิลนี้", "Paid by"))
                          .setItems(
                              ids.toArray(new String[0]),
                              (d, idx) -> {
                                selectedPayer[0] = ids.get(idx);
                                ds.payer = selectedPayer[0];
                                PdfVault.saveDraft(this, ds);
                                renderAll[0].run();
                              })
                          .show());
            }
            progressBox.addView(pBot, -1, -2);
            if (ds.cancelledConvertCount > 0) {
              muted(
                  progressBox,
                  t(
                      "ตัดคู่หักล้างแปลงผ่อน (+/−) อัตโนมัติแล้ว "
                          + ds.cancelledConvertCount
                          + " คู่",
                      "Auto-cancelled "
                          + ds.cancelledConvertCount
                          + " installment conversion pair(s)"),
                  11);
            }
          }

          // Same-Merchant Smart Rule Banner
          merchantBanner.removeAllViews();
          if (!promptMerchantKey[0].isEmpty()
              && !promptCategory[0].isEmpty()
              && promptCount[0] > 0) {
            merchantBanner.setVisibility(View.VISIBLE);
            TextView mbTxt = new TextView(this);
            mbTxt.setText(
                t(
                    "✨ พบ \"" + promptMerchantDesc[0] + "\" อีก " + promptCount[0] + " รายการ",
                    "✨ " + promptCount[0] + " more \"" + promptMerchantDesc[0] + "\" found"));
            mbTxt.setTextSize(11.5f);
            mbTxt.setTextColor(0xff452e87);
            mbTxt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            merchantBanner.addView(mbTxt, new LinearLayout.LayoutParams(0, -2, 1));
            TextView mbApply =
                badge(
                    merchantBanner,
                    t(
                        "ใช้ \"" + promptCategory[0] + "\" ทั้งหมด",
                        "Apply \"" + promptCategory[0] + "\""),
                    0xff6246b0,
                    0xffffffff);
            mbApply.setOnClickListener(
                v -> {
                  int applied = 0;
                  for (PdfVault.DraftEntry de : ds.entries) {
                    if (PdfVault.REVIEW_PENDING.equals(de.reviewState)
                        && promptMerchantKey[0].equals(destinationKey(de.mr.item.description))) {
                      de.mr.item.category = promptCategory[0];
                      applied++;
                    }
                  }
                  String cApplied = promptCategory[0];
                  promptMerchantKey[0] = "";
                  promptCount[0] = 0;
                  PdfVault.saveDraft(this, ds);
                  toast(
                      t(
                          "ตั้งหมวด \"" + cApplied + "\" ให้ " + applied + " รายการแล้ว",
                          "Set \"" + cApplied + "\" for " + applied + " items"));
                  renderKeepScroll.run();
                });
            TextView mbClose = new TextView(this);
            mbClose.setText("✕");
            mbClose.setTextSize(13);
            mbClose.setTextColor(0xff6246b0);
            mbClose.setPadding(dp(6), dp(2), dp(2), dp(2));
            mbClose.setOnClickListener(
                v -> {
                  promptMerchantKey[0] = "";
                  promptCount[0] = 0;
                  renderAll[0].run();
                });
            merchantBanner.addView(mbClose, -2, -2);
          } else {
            merchantBanner.setVisibility(View.GONE);
          }

          // Toggle list-only controls
          tabsContainer.setVisibility(focusMode[0] ? View.GONE : View.VISIBLE);
          searchRow.setVisibility(focusMode[0] ? View.GONE : View.VISIBLE);

          bodyContainer.removeAllViews();
          bottomArea.removeAllViews();

          // ================= FOCUS MODE =================
          if (focusMode[0]) {
            if (pendCnt == 0) {
              LinearLayout doneCard = sheetCard(bodyContainer);
              doneCard.setGravity(Gravity.CENTER_HORIZONTAL);
              doneCard.setPadding(dp(20), dp(28), dp(20), dp(24));
              TextView emo = new TextView(this);
              emo.setText("🎉");
              emo.setTextSize(36);
              emo.setGravity(Gravity.CENTER);
              doneCard.addView(emo, -2, -2);
              TextView dt =
                  line(
                      doneCard,
                      t("เคลียร์บิล " + ds.issuer + " ครบแล้ว!", ds.issuer + " bill complete!"),
                      17);
              dt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              dt.setGravity(Gravity.CENTER);
              TextView dsSub =
                  muted(
                      doneCard,
                      t(
                          "บันทึกแล้ว "
                              + savCnt
                              + " รายการ • ข้าม "
                              + skipCnt
                              + " รายการ\nข้อมูลกำลังซิงก์เข้า Google Sheets อัตโนมัติ",
                          "Saved "
                              + savCnt
                              + " • Skipped "
                              + skipCnt
                              + "\nSyncing automatically to Google Sheets"),
                      12.5f);
              dsSub.setGravity(Gravity.CENTER);
              LinearLayout doneBtns = row();
              doneBtns.setPadding(0, dp(12), 0, 0);
              Button removeDraftBtn =
                  button(
                      doneBtns,
                      t("ปิดบิลนี้ (ลบออกจากคิว)", "Close & clear draft"),
                      () -> {
                        deletedOnClose[0] = true;
                        PdfVault.deleteDraft(this, ds.id);
                        dlg.dismiss();
                      });
              ((LinearLayout.LayoutParams) removeDraftBtn.getLayoutParams())
                  .setMargins(0, 0, dp(8), 0);
              subtleButton(
                  doneBtns,
                  t("ดูสรุป", "Summary"),
                  () -> {
                    focusMode[0] = false;
                    listTab[0] = PdfVault.REVIEW_SAVED;
                    renderAll[0].run();
                  });
              doneCard.addView(doneBtns, -1, -2);
              bottomArea.setVisibility(View.GONE);
              return;
            }

            bottomArea.setVisibility(View.VISIBLE);
            if (ds.focusIndex >= pendCnt) ds.focusIndex = 0;
            PdfVault.DraftEntry cur = pendingList.get(ds.focusIndex);
            Statements.MatchResult mr = cur.mr;

            LinearLayout fCard = sheetCard(bodyContainer);
            // Row 1: status badge + date + detailed edit link
            LinearLayout fTop = row();
            String bText;
            int bBg, bFg;
            if (Statements.STATUS_NEW.equals(mr.status)) {
              if (mr.item.instCur > 0 && mr.item.instTotal >= 2) {
                bText =
                    t(
                        "ผ่อน " + mr.item.instCur + "/" + mr.item.instTotal,
                        "Inst " + mr.item.instCur + "/" + mr.item.instTotal);
                bBg = 0xffefe8fb;
                bFg = 0xff6246b0;
              } else {
                bText = t("ใหม่", "New");
                bBg = 0xffe6f4ef;
                bFg = 0xff006b5b;
              }
            } else if (Statements.STATUS_INST_FULL_FOUND.equals(mr.status)) {
              bText = t("มียอดเต็มแล้ว", "Full found");
              bBg = 0xfffff3e0;
              bFg = 0xffb25000;
            } else if (Statements.STATUS_NEAR_DUPLICATE.equals(mr.status)) {
              bText = t("ยอดใกล้เคียง", "Near match");
              bBg = 0xfffff3e0;
              bFg = 0xffb25000;
            } else {
              bText = t("รอตรวจ", "Pending");
              bBg = 0xffe6f4ef;
              bFg = 0xff006b5b;
            }
            badge(fTop, bText, bBg, bFg);
            TextView fDate = new TextView(this);
            fDate.setText("📅 " + mr.item.date);
            fDate.setTextSize(12);
            fDate.setTextColor(0xff55635d);
            fDate.setPadding(dp(8), 0, dp(8), 0);
            fTop.addView(fDate, new LinearLayout.LayoutParams(0, -2, 1));
            TextView fEdit = new TextView(this);
            fEdit.setText(t("แก้ไขละเอียด ✎", "Full edit ✎"));
            fEdit.setTextSize(12);
            fEdit.setTextColor(0xff006b5b);
            fEdit.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            fEdit.setOnClickListener(v -> openFullEditor.accept(cur));
            fTop.addView(fEdit, -2, -2);
            fCard.addView(fTop, -1, -2);

            // Highlighted Amount + Editable Title Box
            LinearLayout heroBox = new LinearLayout(this);
            heroBox.setOrientation(LinearLayout.VERTICAL);
            heroBox.setGravity(Gravity.CENTER_HORIZONTAL);
            heroBox.setPadding(dp(12), dp(12), dp(12), dp(10));
            style(heroBox, 0xfff4faf7, 18, 0xffdceae4);
            LinearLayout.LayoutParams hbLp = new LinearLayout.LayoutParams(-1, -2);
            hbLp.setMargins(0, dp(8), 0, dp(10));
            TextView amtBig = new TextView(this);
            amtBig.setText((mr.item.isCredit ? "-" : "") + baht(mr.item.cents));
            amtBig.setTextSize(28);
            amtBig.setTextColor(0xff005144);
            amtBig.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            amtBig.setGravity(Gravity.CENTER);
            heroBox.addView(amtBig, -1, -2);

            EditText titleEd = new EditText(this);
            titleEd.setText(mr.item.description);
            titleEd.setTextSize(15);
            titleEd.setTextColor(0xff141d1a);
            titleEd.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            titleEd.setGravity(Gravity.CENTER);
            titleEd.setBackground(null);
            titleEd.setPadding(dp(4), dp(4), dp(4), dp(2));
            titleEd.addTextChangedListener(
                new android.text.TextWatcher() {
                  public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                  public void onTextChanged(CharSequence s, int start, int before, int count) {}

                  public void afterTextChanged(android.text.Editable s) {
                    mr.item.description = s == null ? "" : s.toString().trim();
                  }
                });
            heroBox.addView(titleEd, -1, -2);
            String reason = I18n.en ? mr.reasonEn : mr.reasonTh;
            if (!reason.isEmpty()) {
              TextView rTv = new TextView(this);
              rTv.setText(reason);
              rTv.setTextSize(11.5f);
              rTv.setTextColor(0xff9a4400);
              rTv.setGravity(Gravity.CENTER);
              heroBox.addView(rTv, -1, -2);
            } else if (!mr.item.note.isEmpty()) {
              TextView nTv = new TextView(this);
              nTv.setText(mr.item.note);
              nTv.setTextSize(11.5f);
              nTv.setTextColor(0xff55635d);
              nTv.setGravity(Gravity.CENTER);
              heroBox.addView(nTv, -1, -2);
            }
            fCard.addView(heroBox, hbLp);

            // Special Reconciliation Action Chips inside Focus Card if applicable
            if (Statements.STATUS_NEAR_DUPLICATE.equals(mr.status) && mr.matched != null) {
              FlowLayout acts = new FlowLayout(this);
              acts.setPadding(0, 0, 0, dp(8));
              if (!"__slip__".equals(mr.matched.groupId)) {
                m3Chip(
                    acts,
                    t("อัปเดตเป็น " + baht(mr.item.cents), "Update to " + baht(mr.item.cents)),
                    Statements.ACTION_UPDATE_AMOUNT.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_UPDATE_AMOUNT;
                      PdfVault.saveDraft(this, ds);
                      renderAll[0].run();
                    });
              }
              m3Chip(
                  acts,
                  t("เพิ่มเป็นรายการใหม่", "Add as new"),
                  Statements.ACTION_ADD.equals(mr.action),
                  () -> {
                    mr.action = Statements.ACTION_ADD;
                    PdfVault.saveDraft(this, ds);
                    renderAll[0].run();
                  });
              fCard.addView(acts, -1, -2);
            } else if (Statements.STATUS_INST_FULL_FOUND.equals(mr.status) && mr.matched != null) {
              FlowLayout acts = new FlowLayout(this);
              acts.setPadding(0, 0, 0, dp(8));
              if (!"__slip__".equals(mr.matched.groupId)) {
                m3Chip(
                    acts,
                    t("ลงรายเดือน (ยกเลิกยอดเต็ม)", "Monthly (void full)"),
                    Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_VOID_FULL_AND_ADD;
                      PdfVault.saveDraft(this, ds);
                      renderAll[0].run();
                    });
              }
              m3Chip(
                  acts,
                  t("ข้ามทุกงวด", "Skip all installments"),
                  Statements.ACTION_MARK_FULL_SKIP.equals(mr.action),
                  () -> {
                    mr.action = Statements.ACTION_MARK_FULL_SKIP;
                    PdfVault.saveDraft(this, ds);
                    renderAll[0].run();
                  });
              m3Chip(
                  acts,
                  t("เพิ่มใหม่", "Add new"),
                  Statements.ACTION_ADD.equals(mr.action),
                  () -> {
                    mr.action = Statements.ACTION_ADD;
                    PdfVault.saveDraft(this, ds);
                    renderAll[0].run();
                  });
              fCard.addView(acts, -1, -2);
            }

            // Target Group Selector (1-tap per item!)
            if (allGroups.size() > 1) {
              TextView gl = line(fCard, t("บันทึกลงกลุ่ม", "Save to group"), 12);
              gl.setTextColor(0xff46534e);
              gl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              FlowLayout gChips = new FlowLayout(this);
              gChips.setPadding(0, dp(2), 0, dp(8));
              for (Groups.Entry ge : allGroups) {
                boolean act = ge.id.equals(targetGroup[0].id);
                m3Chip(
                    gChips,
                    (ge.isLocal ? "👤 " : "👥 ") + ge.name,
                    act,
                    () -> {
                      if (act) return;
                      targetGroup[0] = ge;
                      switchGroupTo.run();
                      renderAll[0].run();
                    });
              }
              fCard.addView(gChips, -1, -2);
            }

            // Category Chips (1-tap!)
            TextView cl = line(fCard, t("หมวดหมู่", "Category"), 12);
            cl.setTextColor(0xff46534e);
            cl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            FlowLayout cChips = new FlowLayout(this);
            cChips.setPadding(0, dp(2), 0, dp(8));
            for (String cName : groupCats) {
              boolean act = cName.equals(mr.item.category);
              m3Chip(
                  cChips,
                  cName,
                  act,
                  () -> {
                    mr.item.category = act ? "" : cName;
                    if (!mr.item.category.isEmpty())
                      maybeTriggerMerchantRule.accept(cur, mr.item.category);
                    PdfVault.saveDraft(this, ds);
                    renderAll[0].run();
                  });
            }
            fCard.addView(cChips, -1, -2);

            // Split Selector (when multi-member group)
            if (ids.size() > 1 && !mr.item.isPayment && !mr.item.isCredit) {
              LinearLayout spHdr = row();
              TextView spL = new TextView(this);
              spL.setText(t("ใครหารบ้าง", "Split with"));
              spL.setTextSize(12);
              spL.setTextColor(0xff46534e);
              spL.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              spHdr.addView(spL, new LinearLayout.LayoutParams(0, -2, 1));
              TextView spInfo = new TextView(this);
              spInfo.setText(formatDraftSplitSummary(cur, ids));
              spInfo.setTextSize(11.5f);
              spInfo.setTextColor(0xff006b5b);
              spInfo.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              spHdr.addView(spInfo, -2, -2);
              fCard.addView(spHdr, -1, -2);

              FlowLayout sChips = new FlowLayout(this);
              sChips.setPadding(0, dp(2), 0, dp(4));
              for (String mId : ids) {
                boolean act = cur.splitMembers.contains(mId);
                m3Chip(
                    sChips,
                    mId,
                    act,
                    () -> {
                      cur.customSplit = "";
                      if (act && cur.splitMembers.size() > 1) cur.splitMembers.remove(mId);
                      else cur.splitMembers.add(mId);
                      PdfVault.saveDraft(this, ds);
                      renderAll[0].run();
                    });
              }
              m3Chip(
                  sChips,
                  t("แบ่งไม่เท่ากัน...", "Custom..."),
                  !cur.customSplit.isEmpty(),
                  () -> openFullEditor.accept(cur));
              fCard.addView(sChips, -1, -2);

              // Payer row when multiple members
              TextView pl = line(fCard, t("คนจ่าย", "Paid by"), 12);
              pl.setTextColor(0xff46534e);
              pl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              FlowLayout pChips = new FlowLayout(this);
              pChips.setPadding(0, dp(2), 0, dp(2));
              for (String mId : ids) {
                m3Chip(
                    pChips,
                    mId,
                    mId.equals(selectedPayer[0]),
                    () -> {
                      selectedPayer[0] = mId;
                      ds.payer = mId;
                      PdfVault.saveDraft(this, ds);
                      renderAll[0].run();
                    });
              }
              fCard.addView(pChips, -1, -2);
            }

            // One-Handed 3-Action Bottom Bar
            LinearLayout fBar = row();
            Button skipBtn =
                subtleButton(
                    fBar,
                    t("ข้าม", "Skip"),
                    () -> {
                      cur.reviewState = PdfVault.REVIEW_SKIPPED;
                      cur.mr.action = Statements.ACTION_SKIP;
                      cur.checked = false;
                      PdfVault.saveDraft(this, ds);
                      toast(t("ข้าม \"" + cur.mr.item.description + "\" แล้ว", "Skipped"));
                      renderAll[0].run();
                      sv.post(() -> sv.scrollTo(0, 0));
                    });
            skipBtn.setTextColor(0xffa32820);
            style(skipBtn, 0xfffdeeed, 20, 0);
            skipBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
            ((LinearLayout.LayoutParams) skipBtn.getLayoutParams()).setMargins(0, 0, dp(6), 0);

            Button deferBtn =
                subtleButton(
                    fBar,
                    t("ไว้ก่อน →", "Later →"),
                    () -> {
                      if (pendCnt <= 1) {
                        toast(t("เหลือรายการนี้รายการเดียวในคิว", "Only 1 pending item left"));
                        return;
                      }
                      ds.focusIndex = (ds.focusIndex + 1) % pendCnt;
                      PdfVault.saveDraft(this, ds);
                      renderAll[0].run();
                      sv.post(() -> sv.scrollTo(0, 0));
                    });
            deferBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
            ((LinearLayout.LayoutParams) deferBtn.getLayoutParams()).setMargins(0, 0, dp(6), 0);

            button(
                fBar,
                t("✓ บันทึก & ถัดไป", "✓ Save & Next"),
                () -> {
                  if (cur.mr.item.description.trim().isEmpty()) {
                    toast(t("กรุณากรอกชื่อรายการ", "Please enter a title"));
                    return;
                  }
                  String resMsg =
                      commitDraftEntries(
                          ds,
                          Collections.singletonList(cur),
                          targetGroup[0].id,
                          targetGroup[0].name,
                          selectedPayer[0],
                          ids);
                  if (!resMsg.isEmpty()) toast(resMsg);
                  renderAll[0].run();
                  sv.post(() -> sv.scrollTo(0, 0));
                });
            bottomArea.addView(fBar, -1, -2);
            return;
          }

          // ================= SMART COMPACT LIST MODE =================
          // Render Status Tabs
          tabsContainer.removeAllViews();
          String[][] tabSpecs = {
            {PdfVault.REVIEW_PENDING, t("รอตรวจ (" + pendCnt + ")", "Pending (" + pendCnt + ")")},
            {PdfVault.REVIEW_SAVED, t("บันทึกแล้ว (" + savCnt + ")", "Saved (" + savCnt + ")")},
            {PdfVault.REVIEW_SKIPPED, t("ข้าม (" + skipCnt + ")", "Skipped (" + skipCnt + ")")}
          };
          for (int i = 0; i < tabSpecs.length; i++) {
            String key = tabSpecs[i][0];
            boolean act = key.equals(listTab[0]);
            TextView tv = new TextView(this);
            tv.setText(tabSpecs[i][1]);
            tv.setTextSize(12);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(6), dp(7), dp(6), dp(7));
            tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            tv.setTextColor(act ? 0xffffffff : 0xff364540);
            style(tv, act ? 0xff006b5b : 0xffffffff, 18, act ? 0 : 0xffd5e4de);
            tv.setOnClickListener(
                v -> {
                  listTab[0] = key;
                  renderAll[0].run();
                  sv.post(() -> sv.scrollTo(0, 0));
                });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) lp.setMargins(dp(6), 0, 0, 0);
            tabsContainer.addView(tv, lp);
          }

          List<PdfVault.DraftEntry> sourceList =
              PdfVault.REVIEW_PENDING.equals(listTab[0])
                  ? pendingList
                  : (PdfVault.REVIEW_SAVED.equals(listTab[0]) ? savedList : skippedList);
          String qLow = searchQuery[0].trim().toLowerCase(Locale.ROOT);
          List<PdfVault.DraftEntry> visible = new ArrayList<>();
          for (PdfVault.DraftEntry de : sourceList) {
            if (qLow.isEmpty()
                || de.mr.item.description.toLowerCase(Locale.ROOT).contains(qLow)
                || de.mr.item.category.toLowerCase(Locale.ROOT).contains(qLow)
                || de.mr.item.note.toLowerCase(Locale.ROOT).contains(qLow)) {
              visible.add(de);
            }
          }

          // Select All button state
          if (PdfVault.REVIEW_PENDING.equals(listTab[0]) && !visible.isEmpty()) {
            selectAllBtn.setVisibility(View.VISIBLE);
            boolean allChecked = true;
            for (PdfVault.DraftEntry de : visible) if (!de.checked) allChecked = false;
            boolean finalAllChecked = allChecked;
            selectAllBtn.setText(
                finalAllChecked ? t("ยกเลิกเลือก", "Clear") : t("เลือกหมด", "Select all"));
            selectAllBtn.setOnClickListener(
                v -> {
                  for (PdfVault.DraftEntry de : visible) de.checked = !finalAllChecked;
                  PdfVault.saveDraft(this, ds);
                  renderKeepScroll.run();
                });
          } else {
            selectAllBtn.setVisibility(View.GONE);
          }

          if (visible.isEmpty()) {
            if (PdfVault.REVIEW_PENDING.equals(listTab[0]) && pendCnt == 0) {
              LinearLayout doneCard = sheetCard(bodyContainer);
              doneCard.setGravity(Gravity.CENTER_HORIZONTAL);
              doneCard.setPadding(dp(18), dp(22), dp(18), dp(20));
              TextView emo = new TextView(this);
              emo.setText("🎉");
              emo.setTextSize(32);
              doneCard.addView(emo, -2, -2);
              TextView dt =
                  line(
                      doneCard,
                      t(
                          "ตรวจบิล " + ds.issuer + " ครบทุกรายการแล้ว!",
                          ds.issuer + " bill complete!"),
                      15.5f);
              dt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              dt.setGravity(Gravity.CENTER);
              TextView dSub =
                  muted(
                      doneCard,
                      t(
                          "บันทึกแล้ว " + savCnt + " รายการ • ข้าม " + skipCnt + " รายการ",
                          "Saved " + savCnt + " • Skipped " + skipCnt),
                      12.5f);
              dSub.setGravity(Gravity.CENTER);
              LinearLayout doneBtns = row();
              doneBtns.setPadding(0, dp(10), 0, 0);
              Button closeDraftBtn =
                  button(
                      doneBtns,
                      t("ปิดบิลนี้ (ลบออกจากคิว)", "Close & clear draft"),
                      () -> {
                        deletedOnClose[0] = true;
                        PdfVault.deleteDraft(this, ds.id);
                        dlg.dismiss();
                      });
              ((LinearLayout.LayoutParams) closeDraftBtn.getLayoutParams())
                  .setMargins(0, 0, dp(8), 0);
              subtleButton(doneBtns, t("กลับหน้าสลิป", "Back to Slips"), dlg::dismiss);
              doneCard.addView(doneBtns, -1, -2);
            } else {
              TextView emp =
                  muted(bodyContainer, t("ไม่พบรายการในแท็บนี้", "No items in this tab"), 13);
              emp.setGravity(Gravity.CENTER);
              emp.setPadding(0, dp(28), 0, dp(28));
            }
          } else {
            for (PdfVault.DraftEntry de : visible) {
              Statements.MatchResult mr = de.mr;
              boolean isPend = PdfVault.REVIEW_PENDING.equals(de.reviewState);
              boolean isSav = PdfVault.REVIEW_SAVED.equals(de.reviewState);

              LinearLayout card = sheetCard(bodyContainer);
              card.setPadding(dp(12), dp(9), dp(12), dp(9));
              if (isPend && de.checked) style(card, 0xfff8fdfb, 20, 0xff006b5b);
              else if (!isPend) card.setAlpha(0.84f);

              if (isPend) card.setOnClickListener(v -> openFullEditor.accept(de));

              // Row 1: Checkbox (or icon) + date + status badge + amount
              LinearLayout r1 = row();
              if (isPend) {
                CheckBox cb = new CheckBox(this);
                cb.setChecked(de.checked);
                cb.setOnClickListener(
                    v -> {
                      de.checked = cb.isChecked();
                      PdfVault.saveDraft(this, ds);
                      renderKeepScroll.run();
                    });
                r1.addView(cb, -2, -2);
              } else {
                TextView ico = new TextView(this);
                ico.setText(isSav ? "✅" : "⏭");
                ico.setTextSize(13);
                ico.setPadding(dp(4), 0, dp(6), 0);
                r1.addView(ico, -2, -2);
              }

              TextView dt = new TextView(this);
              dt.setText(mr.item.date);
              dt.setTextSize(11.5f);
              dt.setTextColor(0xff55635d);
              dt.setPadding(dp(2), 0, dp(6), 0);
              r1.addView(dt, -2, -2);

              String bText;
              int bBg, bFg;
              if (isSav) {
                bText =
                    de.savedGroupName.isEmpty()
                        ? t("บันทึกแล้ว", "Saved")
                        : t("ลง ", "In ") + de.savedGroupName;
                bBg = 0xffe6f4ef;
                bFg = 0xff006b5b;
              } else if (Statements.STATUS_NEW.equals(mr.status)) {
                if (mr.item.instCur > 0 && mr.item.instTotal >= 2) {
                  bText =
                      t(
                          "ผ่อน " + mr.item.instCur + "/" + mr.item.instTotal,
                          "Inst " + mr.item.instCur + "/" + mr.item.instTotal);
                  bBg = 0xffefe8fb;
                  bFg = 0xff6246b0;
                } else {
                  bText = t("ใหม่", "New");
                  bBg = 0xffe6f4ef;
                  bFg = 0xff006b5b;
                }
              } else if (Statements.STATUS_INST_FULL_FOUND.equals(mr.status)) {
                bText = t("มียอดเต็มแล้ว", "Full found");
                bBg = 0xfffff3e0;
                bFg = 0xffb25000;
              } else if (Statements.STATUS_NEAR_DUPLICATE.equals(mr.status)) {
                bText = t("ยอดใกล้เคียง", "Near match");
                bBg = 0xfffff3e0;
                bFg = 0xffb25000;
              } else if (Statements.STATUS_INST_PLAN_SKIPPED.equals(mr.status)) {
                bText = t("นับยอดเต็มแล้ว", "Full counted");
                bBg = 0xffebefed;
                bFg = 0xff55635d;
              } else if (Statements.STATUS_PAYMENT_OR_CREDIT.equals(mr.status)) {
                bText = mr.item.isPayment ? t("จ่ายบิลบัตร", "Bill pay") : t("เงินคืน", "Refund");
                bBg = 0xffebefed;
                bFg = 0xff55635d;
              } else {
                bText = t("ซ้ำ/ข้าม", "Skipped");
                bBg = 0xffebefed;
                bFg = 0xff55635d;
              }
              badge(r1, bText, bBg, bFg);

              View spacer = new View(this);
              r1.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));

              TextView amt = new TextView(this);
              amt.setText((mr.item.isCredit ? "-" : "") + baht(mr.item.cents));
              amt.setTextSize(15);
              amt.setTextColor(mr.item.isCredit ? 0xff006b5b : 0xff141d1a);
              amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              r1.addView(amt, -2, -2);
              card.addView(r1, -1, -2);

              // Row 2: Description + optional note/reason
              TextView desc = line(card, mr.item.description, 13.5f);
              desc.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              String reason = I18n.en ? mr.reasonEn : mr.reasonTh;
              String subTxt = !reason.isEmpty() ? reason : mr.item.note;
              if (!subTxt.isEmpty()) {
                TextView stv = muted(card, subTxt, 11.5f);
                stv.setSingleLine();
                stv.setEllipsize(android.text.TextUtils.TruncateAt.END);
              }

              // Row 3: Compact Inline Pills (Category, Split summary, Edit, 1-Tap Save / Restore)
              LinearLayout r3 = row();
              r3.setPadding(0, dp(5), 0, dp(1));
              if (isPend) {
                String catLbl =
                    mr.item.category.isEmpty() ? t("＋ หมวด", "＋ Cat") : mr.item.category + " ▾";
                TextView catPill =
                    badge(
                        r3,
                        catLbl,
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
                                String picked = idx == 0 ? "" : opts.get(idx);
                                mr.item.category = picked;
                                if (!picked.isEmpty()) maybeTriggerMerchantRule.accept(de, picked);
                                PdfVault.saveDraft(this, ds);
                                renderKeepScroll.run();
                              })
                          .show();
                    });

                if (ids.size() > 1 && !mr.item.isPayment && !mr.item.isCredit) {
                  TextView spPill =
                      badge(
                          r3,
                          formatDraftSplitSummary(de, ids) + " ▾",
                          !de.customSplit.isEmpty() ? 0xffefe8fb : 0xfff0f5f2,
                          !de.customSplit.isEmpty() ? 0xff6246b0 : 0xff364540);
                  spPill.setOnClickListener(
                      v -> {
                        // Quick cycle: All <-> Solo (tap card or ✎ for 4-mode custom split)
                        de.customSplit = "";
                        if (de.splitMembers.size() > 1) {
                          de.splitMembers.clear();
                          de.splitMembers.add(selectedPayer[0]);
                        } else {
                          de.splitMembers.clear();
                          de.splitMembers.addAll(ids);
                        }
                        PdfVault.saveDraft(this, ds);
                        renderKeepScroll.run();
                      });
                }

                r3.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));

                TextView editBtn = new TextView(this);
                editBtn.setText("✎");
                editBtn.setTextSize(14);
                editBtn.setTextColor(0xff55635d);
                editBtn.setPadding(dp(8), dp(2), dp(8), dp(2));
                editBtn.setOnClickListener(v -> openFullEditor.accept(de));
                r3.addView(editBtn, -2, -2);

                TextView quickSave = badge(r3, t("✓ บันทึก", "✓ Save"), 0xffe6f4ef, 0xff006b5b);
                quickSave.setOnClickListener(
                    v -> {
                      String resMsg =
                          commitDraftEntries(
                              ds,
                              Collections.singletonList(de),
                              targetGroup[0].id,
                              targetGroup[0].name,
                              selectedPayer[0],
                              ids);
                      if (!resMsg.isEmpty()) toast(resMsg);
                      renderKeepScroll.run();
                    });
              } else if (isSav) {
                if (!mr.item.category.isEmpty())
                  badge(r3, mr.item.category, 0xffe6f4ef, 0xff006b5b);
                TextView spInfo = new TextView(this);
                spInfo.setText("  " + formatDraftSplitSummary(de, ids));
                spInfo.setTextSize(11.5f);
                spInfo.setTextColor(0xff55635d);
                r3.addView(spInfo, -2, -2);
              } else {
                TextView skInfo = new TextView(this);
                skInfo.setText(t("ไม่นำเข้า", "Not imported"));
                skInfo.setTextSize(11.5f);
                skInfo.setTextColor(0xff64746e);
                r3.addView(skInfo, new LinearLayout.LayoutParams(0, -2, 1));
                TextView restoreBtn = new TextView(this);
                restoreBtn.setText(t("↩ นำกลับมาตรวจ", "↩ Restore"));
                restoreBtn.setTextSize(12);
                restoreBtn.setTextColor(0xff006b5b);
                restoreBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                restoreBtn.setOnClickListener(
                    v -> {
                      de.reviewState = PdfVault.REVIEW_PENDING;
                      de.mr.action = Statements.ACTION_ADD;
                      de.checked = true;
                      PdfVault.saveDraft(this, ds);
                      toast(t("ย้ายกลับไปแท็บ \"รอตรวจ\" แล้ว", "Moved back to Pending"));
                      renderKeepScroll.run();
                    });
                r3.addView(restoreBtn, -2, -2);
              }
              card.addView(r3, -1, -2);

              // Special reconciliation 1-tap action chips (only for pending NEAR_DUPLICATE /
              // INST_FULL_FOUND)
              if (isPend
                  && Statements.STATUS_NEAR_DUPLICATE.equals(mr.status)
                  && mr.matched != null) {
                FlowLayout acts = new FlowLayout(this);
                acts.setPadding(0, dp(4), 0, 0);
                if (!"__slip__".equals(mr.matched.groupId)) {
                  m3Chip(
                      acts,
                      t("อัปเดตเป็น " + baht(mr.item.cents), "Update to " + baht(mr.item.cents)),
                      Statements.ACTION_UPDATE_AMOUNT.equals(mr.action),
                      () -> {
                        mr.action = Statements.ACTION_UPDATE_AMOUNT;
                        de.checked = true;
                        PdfVault.saveDraft(this, ds);
                        renderKeepScroll.run();
                      });
                }
                m3Chip(
                    acts,
                    t("เพิ่มใหม่", "Add new"),
                    Statements.ACTION_ADD.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_ADD;
                      de.checked = true;
                      PdfVault.saveDraft(this, ds);
                      renderKeepScroll.run();
                    });
                m3Chip(
                    acts,
                    t("ข้าม", "Skip"),
                    false,
                    () -> {
                      de.reviewState = PdfVault.REVIEW_SKIPPED;
                      mr.action = Statements.ACTION_SKIP;
                      de.checked = false;
                      PdfVault.saveDraft(this, ds);
                      renderKeepScroll.run();
                    });
                card.addView(acts, -1, -2);
              }
              if (isPend
                  && Statements.STATUS_INST_FULL_FOUND.equals(mr.status)
                  && mr.matched != null) {
                FlowLayout acts = new FlowLayout(this);
                acts.setPadding(0, dp(4), 0, 0);
                if (!"__slip__".equals(mr.matched.groupId)) {
                  m3Chip(
                      acts,
                      t("ลงรายเดือน", "Monthly"),
                      Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action),
                      () -> {
                        mr.action = Statements.ACTION_VOID_FULL_AND_ADD;
                        de.checked = true;
                        PdfVault.saveDraft(this, ds);
                        renderKeepScroll.run();
                      });
                }
                m3Chip(
                    acts,
                    t("ข้ามทุกงวด", "Skip all"),
                    Statements.ACTION_MARK_FULL_SKIP.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_MARK_FULL_SKIP;
                      de.checked = true;
                      PdfVault.saveDraft(this, ds);
                      renderKeepScroll.run();
                    });
                m3Chip(
                    acts,
                    t("เพิ่มใหม่", "Add new"),
                    Statements.ACTION_ADD.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_ADD;
                      de.checked = true;
                      PdfVault.saveDraft(this, ds);
                      renderKeepScroll.run();
                    });
                card.addView(acts, -1, -2);
              }
            }
          }

          // Context-Aware Sticky Bottom Bar for List Mode
          if (PdfVault.REVIEW_PENDING.equals(listTab[0]) && pendCnt > 0) {
            bottomArea.setVisibility(View.VISIBLE);
            List<PdfVault.DraftEntry> checkedEntries = new ArrayList<>();
            long checkedSum = 0;
            for (PdfVault.DraftEntry de : pendingList) {
              if (de.checked) {
                checkedEntries.add(de);
                checkedSum += de.mr.item.cents;
              }
            }
            if (!checkedEntries.isEmpty()) {
              HorizontalScrollView bulkScroll = new HorizontalScrollView(this);
              bulkScroll.setHorizontalScrollBarEnabled(false);
              LinearLayout bulkRow = row();
              TextView bLbl = new TextView(this);
              bLbl.setText(t("ตั้งค่าทีเดียว:", "Bulk:"));
              bLbl.setTextSize(11.5f);
              bLbl.setTextColor(0xff55635d);
              bLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              bLbl.setPadding(0, 0, dp(6), 0);
              bulkRow.addView(bLbl, -2, -2);

              chipButton(
                  bulkRow,
                  t("🏷 หมวด", "🏷 Category"),
                  0xfff0f5f2,
                  0xff141d1a,
                  () -> {
                    List<String> opts = new ArrayList<>();
                    opts.add(t("ไม่ระบุ", "None"));
                    opts.addAll(groupCats);
                    new AlertDialog.Builder(this)
                        .setTitle(
                            t(
                                "ตั้งหมวดหมู่ (" + checkedEntries.size() + " รายการ)",
                                "Set category (" + checkedEntries.size() + " items)"))
                        .setItems(
                            opts.toArray(new String[0]),
                            (d, idx) -> {
                              String picked = idx == 0 ? "" : opts.get(idx);
                              for (PdfVault.DraftEntry de : checkedEntries)
                                de.mr.item.category = picked;
                              PdfVault.saveDraft(this, ds);
                              renderKeepScroll.run();
                            })
                        .show();
                  });
              if (ids.size() > 1) {
                chipButton(
                    bulkRow,
                    t("👤 คนเดียว", "👤 Solo"),
                    0xfff0f5f2,
                    0xff141d1a,
                    () -> {
                      for (PdfVault.DraftEntry de : checkedEntries) {
                        de.customSplit = "";
                        de.splitMembers.clear();
                        de.splitMembers.add(selectedPayer[0]);
                      }
                      PdfVault.saveDraft(this, ds);
                      renderKeepScroll.run();
                    });
                chipButton(
                    bulkRow,
                    t("👥 หารหมด", "👥 Split all"),
                    0xfff0f5f2,
                    0xff141d1a,
                    () -> {
                      for (PdfVault.DraftEntry de : checkedEntries) {
                        de.customSplit = "";
                        de.splitMembers.clear();
                        de.splitMembers.addAll(ids);
                      }
                      PdfVault.saveDraft(this, ds);
                      renderKeepScroll.run();
                    });
              }
              chipButton(
                  bulkRow,
                  t("⏭ ข้าม", "⏭ Skip"),
                  0xfffdeeed,
                  0xffa32820,
                  () -> {
                    for (PdfVault.DraftEntry de : checkedEntries) {
                      de.reviewState = PdfVault.REVIEW_SKIPPED;
                      de.mr.action = Statements.ACTION_SKIP;
                      de.checked = false;
                    }
                    PdfVault.saveDraft(this, ds);
                    toast(
                        t(
                            "ย้าย " + checkedEntries.size() + " รายการไปแท็บ \"ข้าม\" แล้ว",
                            "Moved " + checkedEntries.size() + " to Skipped"));
                    renderKeepScroll.run();
                  });
              bulkScroll.addView(bulkRow);
              LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(-1, -2);
              bsLp.setMargins(0, 0, 0, dp(8));
              bottomArea.addView(bulkScroll, bsLp);

              LinearLayout saveRow = row();
              button(
                  saveRow,
                  t(
                      "บันทึกที่เลือก "
                          + checkedEntries.size()
                          + " รายการ • "
                          + baht(checkedSum)
                          + " → "
                          + targetGroup[0].name,
                      "Save "
                          + checkedEntries.size()
                          + " • "
                          + baht(checkedSum)
                          + " → "
                          + targetGroup[0].name),
                  () -> {
                    String resMsg =
                        commitDraftEntries(
                            ds,
                            checkedEntries,
                            targetGroup[0].id,
                            targetGroup[0].name,
                            selectedPayer[0],
                            ids);
                    if (!resMsg.isEmpty()) toast(resMsg);
                    renderKeepScroll.run();
                  });
              bottomArea.addView(saveRow, -1, -2);
            } else {
              LinearLayout hintRow = row();
              TextView hTxt = new TextView(this);
              hTxt.setText(t("ติ๊กรายการเพื่อบันทึกเป็นชุด หรือ", "Check items to batch-save, or"));
              hTxt.setTextSize(12);
              hTxt.setTextColor(0xff55635d);
              hintRow.addView(hTxt, new LinearLayout.LayoutParams(0, -2, 1));
              Button goFocus =
                  button(
                      hintRow,
                      t("⚡ ตรวจทีละใบ →", "⚡ Focus mode →"),
                      () -> {
                        focusMode[0] = true;
                        renderAll[0].run();
                        sv.post(() -> sv.scrollTo(0, 0));
                      });
              goFocus.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
              bottomArea.addView(hintRow, -1, -2);
            }
          } else {
            bottomArea.setVisibility(View.GONE);
          }
        };

    dlg.setOnDismissListener(
        d -> {
          if (!deletedOnClose[0]) {
            PdfVault.saveDraft(this, ds);
            if (ds.pendingCount() > 0) {
              toast(
                  t(
                      "บันทึกคิวบิลค้างไว้อัตโนมัติแล้ว • กลับมาทำต่อได้",
                      "Draft saved automatically • resume anytime"));
            }
          }
          render();
        });

    renderAll[0].run();
    dlg.setContentView(root);
    dlg.show();
  }

  void editPdfStatementItem(
      Statements.MatchResult mr,
      List<String> ids,
      List<String> groupCats,
      Map<Statements.MatchResult, Set<String>> itemSplits,
      Map<Statements.MatchResult, String> itemCustomSplits,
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
    hTitle.setText(t("แก้ไขรายการ", "Edit entry"));
    hTitle.setTextSize(17.5f);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(this);
    hSub.setText(t("ตรวจข้อมูลก่อนบันทึก", "Check before saving"));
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

    TextView amtLbl = line(coreCard, t("ยอดเงิน", "Amount"), 12.5f);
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
    TextView dateLbl = line(coreCard, t("วันที่", "Date"), 12.5f);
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
    badge(dateRow, t("เปลี่ยน", "Change"), 0xffe6f4ef, 0xff006b5b);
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

    // Card 2: Split (4 modes when multiple members)
    SplitController[] pdfSplitCtrl = {null};
    if (ids.size() > 1 && !mr.item.isPayment && !mr.item.isCredit) {
      LinearLayout splitCard = sheetCard(l);
      String existingItemSplit = itemCustomSplits.get(mr);
      if (existingItemSplit == null || existingItemSplit.isEmpty()) {
        Set<String> eqSet =
            itemSplits.containsKey(mr) && !itemSplits.get(mr).isEmpty()
                ? itemSplits.get(mr)
                : new LinkedHashSet<>(ids);
        StringBuilder sb = new StringBuilder();
        for (String mId : ids) {
          if (eqSet.contains(mId)) {
            if (sb.length() > 0) sb.append(',');
            sb.append(mId);
          }
        }
        existingItemSplit = sb.toString();
      }
      pdfSplitCtrl[0] =
          new SplitController(
              splitCard,
              ids,
              mr.item.cents,
              existingItemSplit,
              () -> {
                try {
                  return cents(str(amount));
                } catch (Exception ignored) {
                  return 0L;
                }
              });
    }

    // Card 3: Note
    LinearLayout noteCard = sheetCard(l);
    EditText note = field(noteCard, t("หมายเหตุ", "Note"), mr.item.note);
    note.setHint(t("เพิ่มโน้ตสั้น ๆ...", "Add a short note..."));

    amount.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable s) {
            if (pdfSplitCtrl[0] != null) pdfSplitCtrl[0].updateMath();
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
        t("บันทึก", "Save"),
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
            String builtSplit = "";
            if (pdfSplitCtrl[0] != null) {
              String[] splitErr = {""};
              builtSplit = pdfSplitCtrl[0].buildSplitOrError(newCents, splitErr);
              if (builtSplit.isEmpty()) {
                toast(splitErr[0]);
                return;
              }
            }
            mr.item.description = newTitle;
            mr.item.cents = newCents;
            mr.item.amount = java.math.BigDecimal.valueOf(newCents, 2).toPlainString();
            mr.item.date = day.toString();
            mr.item.category = selectedCat[0];
            mr.item.note = newNote;
            if (!builtSplit.isEmpty()) {
              if (Group.isCustomSplit(builtSplit)) {
                itemCustomSplits.put(mr, builtSplit);
                itemSplits.put(mr, new LinkedHashSet<>(Group.splitMembers(builtSplit)));
              } else {
                itemCustomSplits.remove(mr);
                itemSplits.put(mr, new LinkedHashSet<>(Group.splitMembers(builtSplit)));
              }
            }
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
      if (newAmount != null && !newAmount.isEmpty()) {
        String oldSplit = target.optString("split");
        if (Group.isCustomSplit(oldSplit)) {
          long oldC = 0, newC = 0;
          try {
            oldC = cents(target.optString("amount"));
          } catch (Exception ignored) {
          }
          try {
            newC = cents(newAmount);
          } catch (Exception ignored) {
          }
          if (newC > 0) {
            target.put("split", Group.rescaleCustomSplit(oldSplit, oldC, newC));
          }
        }
        target.put("amount", newAmount);
      }
      if (voidEntry) target.put("status", "void");
      target.put("change", UUID.randomUUID().toString());
      return gp.edit().putString("out-" + entryId, target.toString()).commit();
    } catch (Exception ex) {
      return false;
    }
  }

  /**
   * Reusable 4-mode split editor: Equal | Exact Baht | Percent (%) | Items + Shared (SC/VAT).
   * Outputs either equal comma-separated names ("Palm,Kun") or cent-exact canonical custom splits
   * ("Palm=300.00,Kun=200.00").
   */
  final class SplitController {
    static final int MODE_EQUAL = 0;
    static final int MODE_EXACT = 1;
    static final int MODE_PERCENT = 2;
    static final int MODE_SHARED = 3;

    final List<String> roster = new ArrayList<>();
    final Set<String> selected = new LinkedHashSet<>();
    final Map<String, String> exactInputs = new LinkedHashMap<>();
    final Map<String, String> pctInputs = new LinkedHashMap<>();
    final Map<String, String> itemInputs = new LinkedHashMap<>();
    final Map<String, EditText> liveFields = new LinkedHashMap<>();
    final Map<String, TextView> livePreviews = new LinkedHashMap<>();
    final Set<String> touched = new HashSet<>();

    int mode = MODE_EQUAL;
    boolean sharedProportional = true;
    boolean internalEdit = false;

    final TextView badgeView;
    final FlowLayout memberChips;
    final FlowLayout modeChips;
    final LinearLayout customBox;
    TextView sharedInfoView;
    final java.util.function.LongSupplier totalSupplier;

    SplitController(
        LinearLayout container,
        List<String> initialRoster,
        long initialTotalCents,
        String initialSplit,
        java.util.function.LongSupplier totalSupplier) {
      this.totalSupplier = totalSupplier;

      LinearLayout hdr = row();
      hdr.setPadding(dp(4), dp(2), dp(4), dp(4));
      TextView lbl = new TextView(Main.this);
      lbl.setText(t("ใครหารบ้าง", "Split with"));
      lbl.setTextSize(12.5f);
      lbl.setTextColor(0xff46534e);
      lbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      hdr.addView(lbl, new LinearLayout.LayoutParams(0, -2, 1));
      this.badgeView = badge(hdr, "", 0xffe6f4ef, 0xff006b5b);
      container.addView(hdr, -1, -2);

      this.memberChips = new FlowLayout(Main.this);
      container.addView(memberChips, -1, -2);

      this.modeChips = new FlowLayout(Main.this);
      modeChips.setPadding(0, dp(4), 0, dp(2));
      container.addView(modeChips, -1, -2);

      this.customBox = new LinearLayout(Main.this);
      customBox.setOrientation(LinearLayout.VERTICAL);
      LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(-1, -2);
      cbLp.setMargins(0, dp(4), 0, dp(2));
      container.addView(customBox, cbLp);

      resetRoster(initialRoster, initialTotalCents, initialSplit);
    }

    void resetRoster(List<String> newRoster, long totalCents, String existingSplit) {
      roster.clear();
      if (newRoster != null) roster.addAll(newRoster);
      selected.clear();
      exactInputs.clear();
      pctInputs.clear();
      itemInputs.clear();
      touched.clear();
      mode = MODE_EQUAL;
      sharedProportional = true;

      if (existingSplit != null && !existingSplit.trim().isEmpty()) {
        if (Group.isCustomSplit(existingSplit)) {
          for (String raw : existingSplit.split(",")) {
            String part = raw.trim();
            int eq = part.lastIndexOf('=');
            if (eq > 0 && eq < part.length() - 1) {
              String nm = part.substring(0, eq).trim();
              String val = part.substring(eq + 1).trim();
              if (roster.contains(nm)) {
                selected.add(nm);
                exactInputs.put(nm, val);
              }
            }
          }
          if (selected.size() >= 2) mode = MODE_EXACT;
        } else {
          for (String s : existingSplit.split(",")) {
            String nm = s.trim();
            if (roster.contains(nm)) selected.add(nm);
          }
        }
      }
      if (selected.isEmpty()) selected.addAll(roster);
      rebuildAll();
    }

    void applyReceiptItems(Map<String, Long> personalCentsByMember) {
      if (roster.size() < 2) return;
      if (selected.size() < 2) {
        selected.clear();
        selected.addAll(roster);
      }
      boolean anyPersonal = false;
      itemInputs.clear();
      for (String m : roster) {
        long c = personalCentsByMember.getOrDefault(m, 0L);
        if (c > 0) {
          anyPersonal = true;
          selected.add(m);
          itemInputs.put(m, fmtPlain(c));
        } else {
          itemInputs.put(m, "");
        }
      }
      if (anyPersonal) {
        mode = MODE_SHARED;
        sharedProportional = true;
      } else {
        mode = MODE_EQUAL;
      }
      rebuildAll();
    }

    List<String> orderedSelected() {
      List<String> out = new ArrayList<>();
      for (String m : roster) if (selected.contains(m)) out.add(m);
      return out;
    }

    private long parseCentsOrZero(String s) {
      if (s == null || s.trim().isEmpty()) return 0;
      String raw = s.trim().replace(",", "");
      if (!raw.matches("\\d+(?:\\.\\d{1,2})?")) return -1;
      try {
        long c = new java.math.BigDecimal(raw).movePointRight(2).longValueExact();
        return (c < 0 || c >= 100000000000L) ? -1 : c;
      } catch (Exception ignored) {
        return -1;
      }
    }

    private double parseDoubleOrNeg(String s) {
      if (s == null || s.trim().isEmpty()) return 0;
      try {
        double v = Double.parseDouble(s.trim().replace(",", ""));
        return (Double.isNaN(v) || Double.isInfinite(v) || v < 0) ? -1 : v;
      } catch (Exception ignored) {
        return -1;
      }
    }

    private String fmtPlain(long c) {
      return java.math.BigDecimal.valueOf(Math.max(0, c), 2).toPlainString();
    }

    private String fmtPct(double v) {
      if (Math.abs(v - Math.rint(v)) < 0.005) return String.valueOf(Math.round(v));
      return String.format(Locale.US, "%.2f", v);
    }

    private void seedModeDefaults(int newMode) {
      List<String> sel = orderedSelected();
      int n = sel.size();
      if (n < 2) return;
      touched.clear();
      if (newMode == MODE_EXACT) {
        boolean hasAny = false;
        for (String m : sel) if (!exactInputs.getOrDefault(m, "").trim().isEmpty()) hasAny = true;
        if (!hasAny) {
          long tot = Math.max(0, totalSupplier.getAsLong());
          for (int i = 0; i < n; i++) {
            long part = tot / n + (i < tot % n ? 1 : 0);
            exactInputs.put(sel.get(i), tot > 0 ? fmtPlain(part) : "");
          }
        }
      } else if (newMode == MODE_PERCENT) {
        boolean hasAny = false;
        for (String m : sel) if (!pctInputs.getOrDefault(m, "").trim().isEmpty()) hasAny = true;
        if (!hasAny) {
          long baseBp = 10000L / n;
          long rem = 10000L % n;
          for (int i = 0; i < n; i++) {
            double p = (baseBp + (i < rem ? 1 : 0)) / 100.0;
            pctInputs.put(sel.get(i), fmtPct(p));
          }
        }
      }
    }

    void rebuildAll() {
      memberChips.removeAllViews();
      for (String id : roster) {
        boolean act = selected.contains(id);
        m3Chip(
            memberChips,
            id,
            act,
            () -> {
              if (act && selected.size() > 1) selected.remove(id);
              else selected.add(id);
              if (selected.size() < 2) mode = MODE_EQUAL;
              touched.clear();
              rebuildAll();
            });
      }

      modeChips.removeAllViews();
      if (selected.size() >= 2) {
        modeChips.setVisibility(View.VISIBLE);
        String[] labels = {
          t("เท่ากัน", "Equal"),
          t("ระบุยอด ฿", "Exact ฿"),
          t("เปอร์เซ็นต์ %", "Percent %"),
          t("แยกของ+ส่วนกลาง", "Items+Shared")
        };
        for (int i = 0; i < labels.length; i++) {
          int mIdx = i;
          m3Chip(
              modeChips,
              labels[i],
              mode == mIdx,
              () -> {
                if (mode == mIdx) return;
                mode = mIdx;
                seedModeDefaults(mIdx);
                rebuildAll();
              });
        }
      } else {
        modeChips.setVisibility(View.GONE);
      }

      rebuildCustomFields();
      updateMath();
    }

    private void rebuildCustomFields() {
      customBox.removeAllViews();
      liveFields.clear();
      livePreviews.clear();
      sharedInfoView = null;
      List<String> sel = orderedSelected();
      if (mode == MODE_EQUAL || sel.size() < 2) {
        customBox.setVisibility(View.GONE);
        return;
      }
      customBox.setVisibility(View.VISIBLE);
      customBox.setPadding(dp(10), dp(8), dp(10), dp(8));
      style(customBox, 0xfff5faf8, 14, 0xffd7e7e0);

      if (mode == MODE_SHARED) {
        sharedInfoView = new TextView(Main.this);
        sharedInfoView.setTextSize(12);
        sharedInfoView.setTextColor(0xff005144);
        sharedInfoView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        sharedInfoView.setPadding(dp(2), 0, dp(2), dp(4));
        customBox.addView(sharedInfoView, -1, -2);

        FlowLayout shToggle = new FlowLayout(Main.this);
        shToggle.setPadding(0, 0, 0, dp(4));
        m3Chip(
            shToggle,
            t("ตามสัดส่วน (SC/VAT)", "Proportional (SC/VAT)"),
            sharedProportional,
            () -> {
              if (!sharedProportional) {
                sharedProportional = true;
                rebuildCustomFields();
                updateMath();
              }
            });
        m3Chip(
            shToggle,
            t("หารส่วนกลางเท่ากัน", "Split shared evenly"),
            !sharedProportional,
            () -> {
              if (sharedProportional) {
                sharedProportional = false;
                rebuildCustomFields();
                updateMath();
              }
            });
        customBox.addView(shToggle, -1, -2);

        TextView hint = new TextView(Main.this);
        hint.setText(
            t(
                "ใส่ยอดของแต่ละคน ส่วนต่างที่เหลือระบบจะบวกเพิ่มให้ครบยอดบิลอัตโนมัติ",
                "Enter each person's subtotal; remaining SC/VAT or shared items are added"
                    + " automatically."));
        hint.setTextSize(11);
        hint.setTextColor(0xff55635d);
        hint.setPadding(dp(2), 0, dp(2), dp(6));
        customBox.addView(hint, -1, -2);
      }

      Map<String, String> store =
          mode == MODE_EXACT ? exactInputs : (mode == MODE_PERCENT ? pctInputs : itemInputs);

      for (String mId : sel) {
        LinearLayout r = row();
        r.setPadding(dp(2), dp(4), dp(2), dp(4));

        TextView nameTv = new TextView(Main.this);
        nameTv.setText(mId);
        nameTv.setTextSize(13.5f);
        nameTv.setTextColor(0xff141d1a);
        nameTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        r.addView(nameTv, new LinearLayout.LayoutParams(0, -2, 1));

        if (mode == MODE_PERCENT || mode == MODE_SHARED) {
          TextView pv = new TextView(Main.this);
          pv.setTextSize(12);
          pv.setTextColor(0xff006b5b);
          pv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          pv.setPadding(dp(4), 0, dp(8), 0);
          r.addView(pv, -2, -2);
          livePreviews.put(mId, pv);
        }

        EditText et = new EditText(Main.this);
        et.setInputType(
            android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        et.setText(store.getOrDefault(mId, ""));
        et.setHint(mode == MODE_PERCENT ? "0" : "0.00");
        et.setTextSize(14);
        et.setTextColor(0xff141d1a);
        et.setGravity(Gravity.END);
        et.setSingleLine();
        et.setPadding(dp(10), dp(6), dp(10), dp(6));
        style(et, 0xffffffff, 10, 0xffc6d7d0);
        int fieldW = mode == MODE_PERCENT ? dp(74) : dp(104);
        r.addView(et, new LinearLayout.LayoutParams(fieldW, -2));

        TextView unit = new TextView(Main.this);
        unit.setText(mode == MODE_PERCENT ? " %" : " ฿");
        unit.setTextSize(13);
        unit.setTextColor(0xff46534e);
        r.addView(unit, -2, -2);

        et.addTextChangedListener(
            new android.text.TextWatcher() {
              public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

              public void onTextChanged(CharSequence s, int start, int before, int count) {}

              public void afterTextChanged(android.text.Editable s) {
                if (internalEdit) return;
                store.put(mId, s.toString().trim());
                touched.add(mId);
                autoFillRemaining(mId);
                updateMath();
              }
            });
        liveFields.put(mId, et);
        customBox.addView(r, -1, -2);
      }
    }

    private void autoFillRemaining(String editedMember) {
      List<String> sel = orderedSelected();
      int n = sel.size();
      if (n < 2) return;
      if (mode == MODE_EXACT) {
        long tot = totalSupplier.getAsLong();
        if (tot <= 0) return;
        String target = findAutoFillTarget(sel, editedMember);
        if (target == null) return;
        long sumOthers = 0;
        for (String m : sel) {
          if (m.equals(target)) continue;
          long c = parseCentsOrZero(exactInputs.get(m));
          if (c < 0) return;
          sumOthers += c;
        }
        long rem = Math.max(0, tot - sumOthers);
        String nextText = fmtPlain(rem);
        exactInputs.put(target, nextText);
        EditText tf = liveFields.get(target);
        if (tf != null && !nextText.equals(tf.getText().toString())) {
          internalEdit = true;
          tf.setText(nextText);
          internalEdit = false;
        }
      } else if (mode == MODE_PERCENT) {
        String target = findAutoFillTarget(sel, editedMember);
        if (target == null) return;
        double sumOthers = 0;
        for (String m : sel) {
          if (m.equals(target)) continue;
          double v = parseDoubleOrNeg(pctInputs.get(m));
          if (v < 0) return;
          sumOthers += v;
        }
        double rem = Math.max(0, 100.0 - sumOthers);
        String nextText = fmtPct(rem);
        pctInputs.put(target, nextText);
        EditText tf = liveFields.get(target);
        if (tf != null && !nextText.equals(tf.getText().toString())) {
          internalEdit = true;
          tf.setText(nextText);
          internalEdit = false;
        }
      }
    }

    private String findAutoFillTarget(List<String> sel, String editedMember) {
      if (sel.size() == 2) {
        return sel.get(0).equals(editedMember) ? sel.get(1) : sel.get(0);
      }
      String untouched = null;
      int untouchedCnt = 0;
      for (String m : sel) {
        if (!touched.contains(m)) {
          untouched = m;
          untouchedCnt++;
        }
      }
      return untouchedCnt == 1 && !editedMember.equals(untouched) ? untouched : null;
    }

    private void setBadge(String text, int bg, int fg) {
      badgeView.setText(text);
      style(badgeView, bg, 12, 0);
      badgeView.setTextColor(fg);
    }

    void updateMath() {
      long tot = Math.max(0, totalSupplier.getAsLong());
      List<String> sel = orderedSelected();
      int n = Math.max(1, sel.size());
      if (mode == MODE_EQUAL || n < 2) {
        setBadge(
            n == 1
                ? t("จ่ายคนเดียว", "Solo")
                : (tot > 0
                    ? t(
                        "หาร " + n + " คน • คนละ " + baht(tot / n),
                        "Split " + n + " • " + baht(tot / n) + " each")
                    : t("หาร " + n + " คน", "Split " + n)),
            0xffe6f4ef,
            0xff006b5b);
        return;
      }

      if (mode == MODE_EXACT) {
        long sum = 0;
        boolean bad = false;
        for (String m : sel) {
          long c = parseCentsOrZero(exactInputs.get(m));
          if (c < 0) bad = true;
          else sum += c;
        }
        if (bad || tot <= 0) {
          setBadge(t("ระบุยอดแต่ละคน", "Enter amounts"), 0xffe8f1ed, 0xff46534e);
        } else if (sum == tot) {
          setBadge(t("✓ ครบ " + baht(tot), "✓ Full " + baht(tot)), 0xffe6f4ef, 0xff006b5b);
        } else if (sum < tot) {
          setBadge(t("ขาด " + baht(tot - sum), "Left " + baht(tot - sum)), 0xfffff3e0, 0xffb25000);
        } else {
          setBadge(t("เกิน " + baht(sum - tot), "Over " + baht(sum - tot)), 0xfffdecea, 0xffba1a1a);
        }
      } else if (mode == MODE_PERCENT) {
        double[] pcts = new double[n];
        double sumP = 0;
        boolean bad = false;
        for (int i = 0; i < n; i++) {
          double v = parseDoubleOrNeg(pctInputs.get(sel.get(i)));
          if (v < 0) bad = true;
          else {
            pcts[i] = v;
            sumP += v;
          }
        }
        long[] calc = (!bad && tot > 0) ? Group.splitByPercent(tot, pcts) : null;
        for (int i = 0; i < n; i++) {
          TextView pv = livePreviews.get(sel.get(i));
          if (pv != null) pv.setText(calc != null ? "→ " + baht(calc[i]) : "");
        }
        if (bad) {
          setBadge(t("ตรวจ %", "Check %"), 0xfffdecea, 0xffba1a1a);
        } else if (Math.abs(sumP - 100.0) <= 0.05) {
          setBadge(t("✓ ครบ 100%", "✓ 100%"), 0xffe6f4ef, 0xff006b5b);
        } else if (sumP < 100.0) {
          setBadge(
              t("ขาด " + fmtPct(100.0 - sumP) + "%", "Left " + fmtPct(100.0 - sumP) + "%"),
              0xfffff3e0,
              0xffb25000);
        } else {
          setBadge(
              t("เกิน " + fmtPct(sumP - 100.0) + "%", "Over " + fmtPct(sumP - 100.0) + "%"),
              0xfffdecea,
              0xffba1a1a);
        }
      } else if (mode == MODE_SHARED) {
        long[] pers = new long[n];
        long pSum = 0;
        boolean bad = false;
        for (int i = 0; i < n; i++) {
          long c = parseCentsOrZero(itemInputs.get(sel.get(i)));
          if (c < 0) bad = true;
          else {
            pers[i] = c;
            pSum += c;
          }
        }
        long shared = tot - pSum;
        long[] calc = (!bad && tot > 0 && pSum <= tot)
            ? Group.splitByItemsAndShared(tot, pers, sharedProportional)
            : null;
        for (int i = 0; i < n; i++) {
          TextView pv = livePreviews.get(sel.get(i));
          if (pv != null) pv.setText(calc != null ? "→ " + baht(calc[i]) : "");
        }
        if (sharedInfoView != null) {
          if (tot <= 0) {
            sharedInfoView.setText(t("กรอกยอดรวมด้านบนก่อน", "Enter total amount above first"));
          } else if (shared >= 0) {
            sharedInfoView.setText(
                t(
                    "ส่วนกลาง / SC+VAT: " + baht(shared),
                    "Shared / SC+VAT: " + baht(shared)));
          } else {
            sharedInfoView.setText(
                t(
                    "⚠ ยอดส่วนตัวเกินยอดรวม " + baht(-shared),
                    "⚠ Subtotals exceed total by " + baht(-shared)));
          }
        }
        if (bad || tot <= 0) {
          setBadge(t("แยกของ+ส่วนกลาง", "Items+Shared"), 0xffe8f1ed, 0xff46534e);
        } else if (shared >= 0) {
          setBadge(
              t("ส่วนกลาง " + baht(shared), "Shared " + baht(shared)), 0xffe6f4ef, 0xff006b5b);
        } else {
          setBadge(t("เกิน " + baht(-shared), "Over " + baht(-shared)), 0xfffdecea, 0xffba1a1a);
        }
      }
    }

    /**
     * Builds the canonical split string ("Palm,Kun" or "Palm=300.00,Kun=200.00"), or returns ""
     * and sets errOut[0] to a localized validation message.
     */
    String buildSplitOrError(long totalCents, String[] errOut) {
      List<String> sel = orderedSelected();
      if (sel.isEmpty()) {
        errOut[0] = t("เลือกคนหารอย่างน้อย 1 คน", "Select at least 1 person to split with");
        return "";
      }
      if (mode == MODE_EQUAL || sel.size() == 1) {
        return String.join(",", sel);
      }
      if (totalCents <= 0) {
        errOut[0] = t("กรุณากรอกยอดเงินก่อน", "Please enter an amount first");
        return "";
      }
      Map<String, Long> shares = new LinkedHashMap<>();
      if (mode == MODE_EXACT) {
        long sum = 0;
        for (String m : sel) {
          long c = parseCentsOrZero(exactInputs.get(m));
          if (c < 0) {
            errOut[0] = t("ยอดหารของ " + m + " ไม่ถูกต้อง", "Invalid share for " + m);
            return "";
          }
          if (c > 0) shares.put(m, c);
          sum += c;
        }
        if (shares.isEmpty() || sum != totalCents) {
          errOut[0] =
              t(
                  "ผลรวมยอดแต่ละคน ("
                      + baht(sum)
                      + ") ต้องเท่ากับยอดรวม ("
                      + baht(totalCents)
                      + ")",
                  "Sum of shares (" + baht(sum) + ") must equal total (" + baht(totalCents) + ")");
          return "";
        }
        return Group.formatCustomSplit(shares, roster);
      }
      if (mode == MODE_PERCENT) {
        double[] pcts = new double[sel.size()];
        double sumP = 0;
        for (int i = 0; i < sel.size(); i++) {
          double v = parseDoubleOrNeg(pctInputs.get(sel.get(i)));
          if (v < 0) {
            errOut[0] = t("กรุณาตรวจค่าเปอร์เซ็นต์", "Please check percentage values");
            return "";
          }
          pcts[i] = v;
          sumP += v;
        }
        long[] calc = Group.splitByPercent(totalCents, pcts);
        if (calc == null) {
          errOut[0] =
              t(
                  "ผลรวมเปอร์เซ็นต์ (" + fmtPct(sumP) + "%) ต้องเท่ากับ 100%",
                  "Percentages (" + fmtPct(sumP) + "%) must sum to 100%");
          return "";
        }
        for (int i = 0; i < sel.size(); i++) if (calc[i] > 0) shares.put(sel.get(i), calc[i]);
        return Group.formatCustomSplit(shares, roster);
      }
      // MODE_SHARED
      long[] pers = new long[sel.size()];
      long pSum = 0;
      for (int i = 0; i < sel.size(); i++) {
        long c = parseCentsOrZero(itemInputs.get(sel.get(i)));
        if (c < 0) {
          errOut[0] =
              t("ยอดของ " + sel.get(i) + " ไม่ถูกต้อง", "Invalid subtotal for " + sel.get(i));
          return "";
        }
        pers[i] = c;
        pSum += c;
      }
      if (pSum > totalCents) {
        errOut[0] =
            t(
                "ยอดส่วนตัวรวม (" + baht(pSum) + ") เกินยอดบิล (" + baht(totalCents) + ")",
                "Personal subtotals (" + baht(pSum) + ") exceed total (" + baht(totalCents) + ")");
        return "";
      }
      long[] calc = Group.splitByItemsAndShared(totalCents, pers, sharedProportional);
      if (calc == null) {
        errOut[0] = t("คำนวณยอดหารไม่สำเร็จ", "Could not compute split");
        return "";
      }
      for (int i = 0; i < sel.size(); i++) if (calc[i] > 0) shares.put(sel.get(i), calc[i]);
      return Group.formatCustomSplit(shares, roster);
    }
  }
}
