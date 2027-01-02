package th.co.harngun;

import static th.co.harngun.I18n.t;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

public class Main extends Activity {
  final MemberManager members = new MemberManager(this);
  final DisplayFormats fmt = new DisplayFormats(this);
  final BackupRecovery backup = new BackupRecovery(this);
  final SettingsScreen settings = new SettingsScreen(this);
  final MaterialComponents ui = new MaterialComponents(this);
  final CreditCardManager cards = new CreditCardManager(this);
  final GoogleSheetsSync sheets = new GoogleSheetsSync(this);
  final SlipScanner scanner = new SlipScanner(this);
  final MonthPicker months = new MonthPicker(this);
  final TransactionsScreen transactions = new TransactionsScreen(this);
  final ExpenseAnalytics analytics = new ExpenseAnalytics(this);
  final RecurringManager recurring = new RecurringManager(this);
  final DashboardScreen dashboard = new DashboardScreen(this);
  final SlipScreen inboxScreen = new SlipScreen(this);
  final CategoryManager categories = new CategoryManager(this);
  final RecurringScreen schedules = new RecurringScreen(this);
  final TransactionEditor editor = new TransactionEditor(this);
  final CreditCardScreen review = new CreditCardScreen(this);
  final PdfItemEditor pdfEditor = new PdfItemEditor(this);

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
  int entryFilter = 0,
      lastInboxCount = 0,
      entryLimit = 100,
      settingsCatTab = 0,
      monthSwipeAnimDir = 0;
  boolean overviewGroupScope = false;
  String selectedMonth = "",
      entryMonthFilter = "",
      entryCategoryFilter = "",
      entryMethodFilter = "",
      entryMemberFilter = "";

  void task(Callable<String> work) {
    if (syncing) {
      ui.toast(t("รอประมวลผลเสร็จก่อน", "Please wait for the current task to finish"));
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
                ui.toast(status);
              });
        });
  }

  void updateNavLabels() {
    String[] tabs = {
      t("ภาพรวม", "Overview"), t("สลิป", "Slips"), t("รายการ", "Entries"), t("ตั้งค่า", "Settings")
    };
    for (int i = 0; i < 4; i++) {
      if (navLabels[i] == null) continue;
      navLabels[i].setText(tabs[i]);
      boolean active = i == tab;
      ui.style(navPills[i], active ? 0xffcdeee4 : 0x00000000, 16, 0);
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
          sheets.sync();
          timer.postDelayed(this, 30000);
        }
      };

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
        ui.toast(t("ตรวจรายการเก่าก่อนใช้งาน", "Review old entries before use"));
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
    LinearLayout header = ui.row();
    header.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(8));
    ImageView logo = new ImageView(this);
    logo.setImageResource(R.drawable.jotgun);
    logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
    ui.style(logo, 0xffdff5ed, 12, 0);
    logo.setClipToOutline(true);
    LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40));
    logoLp.setMargins(0, 0, ui.dp(10), 0);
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
    memberPill.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
    ui.style(memberPill, 0xffe6f1ec, 18, 0);
    memberPill.setOnClickListener(v -> members.openGroupSwitcher());
    header.addView(memberPill, -2, -2);
    root.addView(header, -1, -2);
    scroll = new ScrollView(this);
    body = ui.col();
    body.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(16));
    scroll.addView(body);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    View navDivider = new View(this);
    navDivider.setBackgroundColor(0xffdce7e2);
    root.addView(navDivider, -1, Math.max(1, ui.dp(1)));
    LinearLayout nav = ui.row();
    nav.setBackgroundColor(0xffedf4f1);
    nav.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(10));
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
      item.setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));
      FrameLayout iconWrap = new FrameLayout(this);
      FrameLayout pill = new FrameLayout(this);
      navPills[i] = pill;
      ImageView ic = new ImageView(this);
      ic.setImageResource(iconRes[i]);
      ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
      navIcons[i] = ic;
      pill.addView(ic, new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
      iconWrap.addView(pill, new FrameLayout.LayoutParams(ui.dp(64), ui.dp(32), Gravity.CENTER));
      if (i == 1) {
        slipBadge = new TextView(this);
        slipBadge.setTextSize(10);
        slipBadge.setTextColor(0xffffffff);
        slipBadge.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        slipBadge.setGravity(Gravity.CENTER);
        slipBadge.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        slipBadge.setMinWidth(ui.dp(18));
        ui.style(slipBadge, 0xff6246b0, 9, 0);
        slipBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams bLp =
            new FrameLayout.LayoutParams(-2, ui.dp(18), Gravity.TOP | Gravity.END);
        bLp.setMargins(0, 0, ui.dp(8), 0);
        iconWrap.addView(slipBadge, bLp);
      }
      item.addView(iconWrap, new LinearLayout.LayoutParams(ui.dp(72), ui.dp(34)));
      TextView lbl = new TextView(this);
      lbl.setTextSize(12);
      lbl.setGravity(Gravity.CENTER);
      lbl.setPadding(0, ui.dp(3), 0, 0);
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
          && cards.isPdfUri(uri, mime)) {
        tab = 1;
        render();
        cards.importPdf(uri);
      } else {
        members.accept(uri);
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
        if (cards.isPdfUri(u, mime)) cards.importPdf(u);
        else scanner.scan(u);
      }
    }
  }

  public void onResume() {
    super.onResume();
    active = this;
    for (Groups.Entry entry : Groups.list(this))
      if (!entry.isLocal) RetryJob.schedule(this, entry.id, Groups.prefs(this, entry.id));
    render();
    sheets.sync();
    scanner.scan(null);
    timer.postDelayed(poll, 30000);
  }

  public void onPause() {
    if (active == this) active = null;
    timer.removeCallbacks(poll);
    super.onPause();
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

  public void onRequestPermissionsResult(int r, String[] a, int[] results) {
    super.onRequestPermissionsResult(r, a, results);
    scanner.scan(null);
    render();
  }

  File pendingReceiptFile;
  Runnable pendingReceiptDismiss;

  protected void onActivityResult(int r, int code, Intent i) {
    super.onActivityResult(r, code, i);
    if (r == 6) {
      File cap = pendingReceiptFile;
      Runnable dismissPrev = pendingReceiptDismiss;
      pendingReceiptFile = null;
      pendingReceiptDismiss = null;
      if (code == RESULT_OK && cap != null && cap.exists() && cap.length() > 0) {
        if (dismissPrev != null) dismissPrev.run();
        scanner.processCapturedReceipt(cap);
      } else if (cap != null) {
        cap.delete();
      }
      return;
    }
    if (code != RESULT_OK || i == null || i.getData() == null) return;
    if (r == 1) scanner.scan(i.getData());
    else if (r == 3) cards.importPdf(i.getData());
    else if (r == 4) backup.writeBackupFile(i.getData(), false);
    else if (r == 5) backup.writeBackupFile(i.getData(), true);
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

  void render() {
    if (isDestroyed() || isFinishing()) return;
    boolean groupMode = p.contains("sheet");
    if (groupMode && !p.getString("groupName", "").isEmpty())
      Groups.updateName(this, Groups.activeId(this), p.getString("groupName", ""));
    Groups.Entry activeGroup = Groups.active(this);
    heading.setText(t("จดกัน", "JotGun"));
    String currentStatus = status.isEmpty() ? t("ข้อมูลในเครื่อง", "Local data") : status;
    subStatus.setText("● " + currentStatus + (syncing ? t(" • กำลังซิงก์", " • Syncing") : ""));
    memberPill.setText(members.member() + " • " + activeGroup.name + " ▾");
    body.removeAllViews();
    try {
      LedgerRepository.ViewData data = new LedgerRepository(p).readView();
      Map<String, JSONObject> all = data.entries;
      JSONArray cache = data.cache;
      int pending = data.pending;
      List<JSONObject> inbox = scanner.pendingSlips();
      backup.showPendingActions();

      List<Recurring.DueItem> dueConfirm =
          p.contains("recoveryJob") || p.contains("periodTarget")
              ? Collections.emptyList()
              : recurring.processRecurringAutoAndPending(all);
      List<PdfVault.DraftStatement> pdfDrafts = PdfVault.listDrafts(this);
      int pdfPendingTotal = 0;
      for (PdfVault.DraftStatement ds : pdfDrafts) pdfPendingTotal += ds.pendingCount();
      lastInboxCount = inbox.size() + pdfPendingTotal + dueConfirm.size();
      updateNavLabels();
      List<JSONObject> rows = new ArrayList<>(all.values());
      rows.sort((a, b) -> b.optString("date").compareTo(a.optString("date")));
      if (tab == 0) {
        dashboard.show(rows, inbox, dueConfirm, pdfPendingTotal, pending, groupMode);
      } else if (tab == 1) {
        inboxScreen.show(inbox, dueConfirm, pdfDrafts);
      } else if (tab == 2) {
        transactions.show(rows, cache);
      } else {
        settings.show(groupMode, activeGroup, rows, cache, pending);
      }
    } catch (Exception e) {
      ui.line(body, t("ตรวจข้อมูลรายการในชีต", "Check entry data in Google Sheets"), 15);
    }
  }
}
