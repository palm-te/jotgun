package th.co.harngun;

import static th.co.harngun.I18n.t;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

final class SettingsScreen {
  private final Main activity;

  SettingsScreen(Main activity) {
    this.activity = activity;
  }

  void chooseLanguage() {
    new AlertDialog.Builder(activity)
        .setTitle(t("เลือกภาษา / Language", "Language / เลือกภาษา"))
        .setSingleChoiceItems(
            new String[] {"ไทย", "English"},
            I18n.en ? 1 : 0,
            (d, which) -> {
              boolean nextEn = which == 1;
              if (nextEn != I18n.en) {
                I18n.en = nextEn;
                activity
                    .getSharedPreferences("mode", 0)
                    .edit()
                    .putString("lang", nextEn ? "en" : "th")
                    .apply();
                Main.status = "";
                Main.scanStatus = "";
                activity.updateNavLabels();
                activity.render();
              }
              d.dismiss();
            })
        .setNegativeButton(t("ปิด", "Close"), null)
        .show();
  }

  void show(
      boolean groupMode,
      Groups.Entry activeGroup,
      List<JSONObject> rows,
      JSONArray cache,
      int pending)
      throws Exception {
    // 1. Unified Group Management Card (Top Card: Active Group + Members + Google Sheets & Actions)
    LinearLayout grpCard = activity.ui.card();
    LinearLayout grpHead = activity.ui.row();
    TextView grpTitle = new TextView(activity);
    grpTitle.setText(t("จัดการกลุ่ม", "Group Management"));
    grpTitle.setTextSize(15.5f);
    grpTitle.setTextColor(0xff141d1a);
    grpTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    grpHead.addView(grpTitle, new LinearLayout.LayoutParams(0, -2, 1));
    boolean hubOn = Groups.hasHub(activity);
    activity.ui.badge(
        grpHead,
        hubOn
            ? t("เชื่อมต่อแล้ว", "Connected")
            : (groupMode ? t("เชื่อมชีตแล้ว", "Sheet linked") : t("โหมดส่วนตัว", "Local mode")),
        (hubOn || groupMode) ? 0xffe6f4ef : 0xffe8f1ed,
        (hubOn || groupMode) ? 0xff006b5b : 0xff55635d);
    grpCard.addView(grpHead, -1, -2);

    // Active group summary box
    LinearLayout gBox = activity.ui.row();
    gBox.setPadding(activity.ui.dp(12), activity.ui.dp(10), activity.ui.dp(12), activity.ui.dp(10));
    activity.ui.style(gBox, 0xfff4faf7, 16, 0xffe3efea);
    LinearLayout gLeft = new LinearLayout(activity);
    gLeft.setOrientation(LinearLayout.VERTICAL);
    TextView gSub = activity.ui.line(gLeft, t("กลุ่มปัจจุบัน", "Current group"), 11.5f);
    gSub.setTextColor(0xff55635d);
    TextView gName = activity.ui.line(gLeft, activeGroup.name, 14.5f);
    gName.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    gBox.addView(gLeft, new LinearLayout.LayoutParams(0, -2, 1));
    if (groupMode) {
      int maxR = activity.p.getInt("maxRows", 500);
      LinearLayout gRight = new LinearLayout(activity);
      gRight.setOrientation(LinearLayout.VERTICAL);
      gRight.setGravity(Gravity.END);
      TextView uLbl = activity.ui.line(gRight, t("ความจุชีต", "Sheet usage"), 11.5f);
      uLbl.setTextColor(0xff55635d);
      uLbl.setGravity(Gravity.END);
      TextView uVal =
          activity.ui.line(gRight, rows.size() + " / " + maxR + t(" รายการ", " rows"), 12.5f);
      uVal.setTextColor(0xff006b5b);
      uVal.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      uVal.setGravity(Gravity.END);
      gBox.addView(gRight, -2, -2);
    }
    LinearLayout.LayoutParams gbLp = new LinearLayout.LayoutParams(-1, -2);
    gbLp.setMargins(0, activity.ui.dp(8), 0, activity.ui.dp(6));
    grpCard.addView(gBox, gbLp);

    LinearLayout grpPrimary = activity.ui.row();
    if (hubOn)
      activity.ui.button(
          grpPrimary, t("＋ สร้างกลุ่ม", "＋ New group"), activity.members::createGroupDialog);
    activity.ui.tonalButton(
        grpPrimary, t("สลับกลุ่ม", "Switch group"), activity.members::openGroupSwitcher);
    grpCard.addView(grpPrimary, -1, -2);

    // Divider + Members inside Group Management
    View divMem = new View(activity);
    divMem.setBackgroundColor(0xffe8f0ec);
    LinearLayout.LayoutParams dmLp =
        new LinearLayout.LayoutParams(-1, Math.max(1, activity.ui.dp(1)));
    dmLp.setMargins(0, activity.ui.dp(10), 0, activity.ui.dp(8));
    grpCard.addView(divMem, dmLp);

    LinearLayout memHead = activity.ui.row();
    TextView memTitle = new TextView(activity);
    memTitle.setText(t("สมาชิกในกลุ่ม", "Members"));
    memTitle.setTextSize(13);
    memTitle.setTextColor(0xff46534e);
    memTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    memHead.addView(memTitle, new LinearLayout.LayoutParams(0, -2, 1));
    activity.ui.badge(memHead, activity.members.names().length + " / 5", 0xffe8f1ed, 0xff46534e);
    grpCard.addView(memHead, -1, -2);

    String[] mems = activity.members.names();
    FlowLayout memFlow = new FlowLayout(activity);
    memFlow.setPadding(0, activity.ui.dp(6), 0, activity.ui.dp(4));
    for (int i = 0; i < mems.length; i++) {
      String name = mems[i];
      LinearLayout chip = activity.ui.row();
      chip.setPadding(activity.ui.dp(5), activity.ui.dp(5), activity.ui.dp(11), activity.ui.dp(5));
      activity.ui.style(chip, 0xfff4f8f6, 20, 0xffe1ece7);
      TextView av = new TextView(activity);
      av.setText(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT));
      av.setTextSize(11.5f);
      av.setTextColor(0xffffffff);
      av.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      av.setGravity(Gravity.CENTER);
      activity.ui.style(av, AppTheme.RING_COLORS[i % AppTheme.RING_COLORS.length], 12, 0);
      LinearLayout.LayoutParams avLp =
          new LinearLayout.LayoutParams(activity.ui.dp(24), activity.ui.dp(24));
      avLp.setMargins(0, 0, activity.ui.dp(6), 0);
      chip.addView(av, avLp);
      TextView mn = new TextView(activity);
      mn.setText(name + (activity.p.getBoolean("owner", false) ? "  ✎" : ""));
      mn.setTextSize(13);
      mn.setTextColor(0xff141d1a);
      mn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      chip.addView(mn, -2, -2);
      if (activity.p.getBoolean("owner", false))
        chip.setOnClickListener(v -> activity.members.invite(name));
      memFlow.addView(chip);
    }
    grpCard.addView(memFlow, -1, -2);

    LinearLayout invRow = activity.ui.row();
    if (activity.p.getBoolean("owner", false))
      activity.ui.tonalButton(
          invRow,
          activity.members.names().length == 5
              ? t("ส่งคำเชิญซ้ำ", "Resend invite")
              : t("＋ เชิญสมาชิก", "＋ Invite"),
          () -> activity.members.invite(""));
    else if (!activity.p.contains("sheet"))
      activity.ui.tonalButton(invRow, t("แก้ไขชื่อ", "Edit names"), activity.members::localNames);
    activity.ui.subtleButton(
        invRow, t("วางลิงก์เชิญ", "Paste invite link"), activity.members::paste);
    grpCard.addView(invRow, -1, -2);

    // Divider + Google Sheets & Group Maintenance
    View divSh = new View(activity);
    divSh.setBackgroundColor(0xffe8f0ec);
    LinearLayout.LayoutParams dsLp =
        new LinearLayout.LayoutParams(-1, Math.max(1, activity.ui.dp(1)));
    dsLp.setMargins(0, activity.ui.dp(10), 0, activity.ui.dp(8));
    grpCard.addView(divSh, dsLp);

    TextView shSub =
        activity.ui.line(
            grpCard, t("Google Sheets & ตั้งค่ากลุ่ม", "Google Sheets & Group Settings"), 13);
    shSub.setTextColor(0xff46534e);
    shSub.setTypeface(Typeface.DEFAULT, Typeface.BOLD);

    if (activity.p.contains("sheet") || (groupMode && activity.p.getBoolean("owner", false))) {
      LinearLayout shRow1 = activity.ui.row();
      if (activity.p.contains("sheet"))
        activity.ui.subtleButton(
            shRow1,
            t("เปิดชีต", "Open Sheet"),
            () ->
                activity.startActivity(
                    new Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(
                            "https://docs.google.com/spreadsheets/d/"
                                + activity.p.getString("sheet", "")
                                + "/edit"))));
      if (groupMode
          && activity.p.getBoolean("owner", false)
          && !activity.p.getString("hubGroup", "").isEmpty())
        activity.ui.subtleButton(
            shRow1, t("เปลี่ยนชื่อกลุ่ม", "Rename group"), activity.members::renameGroupDialog);
      grpCard.addView(shRow1, -1, -2);
    }

    LinearLayout shRow2 = activity.ui.row();
    if (groupMode && activity.p.getBoolean("owner", false)) {
      if (!activity.p.getString("hubGroup", "").isEmpty()) {
        activity.ui.subtleButton(
            shRow2, t("ขึ้นชีตใหม่", "New sheet"), activity.backup::rolloverDialog);
      } else {
        activity.ui.tonalButton(
            shRow2, t("อัปเกรดระบบกลุ่ม", "Upgrade group"), activity.members::migrateLegacyDialog);
      }
    }
    activity.ui.subtleButton(
        shRow2,
        hubOn ? t("ตั้งค่าเชื่อมต่อ", "Connection") : t("เชื่อมชีต", "Connect Sheets"),
        activity.members::setupHubWizard);
    grpCard.addView(shRow2, -1, -2);

    LinearLayout shRow3 = activity.ui.row();
    activity.ui.subtleButton(
        shRow3, t("สำรองข้อมูล", "Export backup"), activity.backup::exportBackupDialog);
    if (groupMode && activity.p.getBoolean("owner", false)) {
      activity.ui.subtleButton(
          shRow3, t("กู้ชีตใหม่", "Recover sheet"), activity.backup::recoverSheetDialog);
    }
    grpCard.addView(shRow3, -1, -2);
    if (groupMode) {
      LinearLayout syncCard = activity.ui.card();
      int max = activity.p.getInt("maxRows", 500),
          count = activity.p.getInt("remoteCount", cache.length());
      int conflicts = 0;
      for (String k : activity.p.getAll().keySet())
        if (k.startsWith("conflict-") && activity.p.contains("out-" + k.substring(9))) conflicts++;
      JSONArray bad = new JSONArray(activity.p.getString("badRows", "[]"));
      long last = activity.p.getLong("lastSync", 0);
      boolean ok = activity.p.getBoolean("syncOk", false);
      activity.ui.line(syncCard, t("การซิงก์ข้อมูล", "Sync status"), 18);
      activity.ui.badge(
          syncCard,
          Main.syncing
              ? t("กำลังซิงก์", "Syncing")
              : ok ? t("เชื่อมต่อแล้ว", "Connected") : t("รอการเชื่อมต่อ", "Waiting for sync"),
          ok ? 0xffedf8f3 : 0xfffff4e3,
          ok ? 0xff10654a : 0xff955500);
      activity.ui.muted(
          syncCard,
          t("สำเร็จล่าสุด • ", "Last success • ")
              + (last == 0
                  ? "—"
                  : new java.text.SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)
                      .format(new Date(last))),
          13);
      activity.ui.line(syncCard, t("รายการบนชีต ", "Sheet entries ") + count + " / " + max, 15);
      ProgressBar usage =
          new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
      usage.setMax(max);
      usage.setProgress(count);
      syncCard.addView(usage, -1, activity.ui.dp(14));
      activity.ui.line(
          syncCard,
          t("รอส่ง ", "Pending ")
              + Math.max(0, pending - conflicts)
              + t(" • ขัดแย้ง ", " • Conflicts ")
              + conflicts
              + t(" • แถวผิดปกติ ", " • Invalid rows ")
              + bad.length(),
          14);
      if (bad.length() > 0) activity.ui.muted(syncCard, bad.toString(), 13);
      if (conflicts > 0)
        activity.ui.subtleButton(
            syncCard,
            t("ดูรายการขัดแย้ง", "Review conflicts"),
            () -> {
              activity.tab = 2;
              activity.resetViewFilters();
              activity.conflictOnly = true;
              activity.render();
              activity.scroll.scrollTo(0, 0);
            });
      if (!ok && activity.p.contains("retryAt"))
        activity.ui.muted(
            syncCard,
            t("ลองอัตโนมัติหลัง ", "Retry after ")
                + new java.text.SimpleDateFormat("HH:mm:ss", Locale.US)
                    .format(new Date(activity.p.getLong("retryAt", 0))),
            13);
      activity.ui.tonalButton(
          syncCard,
          t("ซิงก์ตอนนี้", "Sync now"),
          () -> {
            activity.sheets.sync();
            activity.render();
          });
      activity.ui.subtleButton(
          syncCard,
          t("ตรวจข้อมูลทั้งหมด", "Full check"),
          () -> {
            if (Main.syncing) {
              activity.ui.toast(t("กำลังซิงก์", "Syncing"));
              return;
            }
            activity.p.edit().remove("cursor").remove("fullCheck").apply();
            activity.sheets.sync();
            activity.render();
          });
    }

    if (groupMode) {
      try {
        JSONArray arch = new JSONArray(activity.p.getString("archives", "[]"));
        if (arch.length() > 0) {
          activity.ui.muted(grpCard, t("ชีตเก่า", "Archive"), 12);
          for (int i = 0; i < arch.length(); i++) {
            JSONObject a = arch.getJSONObject(i);
            String aId = a.optString("sheetId"), aName = a.optString("name");
            if (aId.isEmpty()) continue;
            activity.ui.subtleButton(
                grpCard,
                aName,
                () ->
                    activity.startActivity(
                        new Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://docs.google.com/spreadsheets/d/" + aId + "/edit"))));
          }
        }
      } catch (Exception ignored) {
      }
    }

    // 2. Categories Card (Dual Tabs: Expense Categories | Income Categories)
    LinearLayout catCard = activity.ui.card();
    boolean showIncCats = activity.settingsCatTab == 1;
    List<String> expCatList = activity.categories.categories();
    List<String> incCatList = activity.categories.incomeCategories();
    List<String> activeCatList = showIncCats ? incCatList : expCatList;

    LinearLayout catHead = activity.ui.row();
    TextView catTitle = new TextView(activity);
    catTitle.setText(t("หมวดหมู่", "Categories"));
    catTitle.setTextSize(15);
    catTitle.setTextColor(0xff141d1a);
    catTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    catHead.addView(catTitle, new LinearLayout.LayoutParams(0, -2, 1));
    activity.ui.badge(
        catHead,
        activeCatList.size() + t(" หมวด", " items"),
        showIncCats ? 0xffe6f5ee : 0xffe6f4ef,
        showIncCats ? 0xff0f8a5f : 0xff006b5b);
    catCard.addView(catHead, -1, -2);

    LinearLayout catSeg = activity.ui.row();
    catSeg.setPadding(activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
    activity.ui.style(catSeg, 0xffeef5f2, 18, 0);
    String[] catTabLabels = {
      t("หมวดรายจ่าย (" + expCatList.size() + ")", "Expense (" + expCatList.size() + ")"),
      t("หมวดรายรับ (" + incCatList.size() + ")", "Income (" + incCatList.size() + ")")
    };
    for (int i = 0; i < 2; i++) {
      int idx = i;
      boolean on = activity.settingsCatTab == idx;
      TextView ct = new TextView(activity);
      ct.setText(catTabLabels[i]);
      ct.setTextSize(12.5f);
      ct.setGravity(Gravity.CENTER);
      ct.setPadding(activity.ui.dp(6), activity.ui.dp(7), activity.ui.dp(6), activity.ui.dp(7));
      ct.setTextColor(on ? (idx == 1 ? 0xff0f8a5f : 0xff141d1a) : 0xff55635d);
      ct.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      activity.ui.style(ct, on ? 0xffffffff : 0x00000000, 14, 0);
      ct.setOnClickListener(
          v -> {
            activity.settingsCatTab = idx;
            activity.render();
          });
      catSeg.addView(ct, new LinearLayout.LayoutParams(0, -2, 1));
    }
    LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(-1, -2);
    csLp.setMargins(0, activity.ui.dp(8), 0, activity.ui.dp(4));
    catCard.addView(catSeg, csLp);

    FlowLayout catPreview = new FlowLayout(activity);
    catPreview.setPadding(0, activity.ui.dp(4), 0, activity.ui.dp(4));
    for (String cname : activeCatList) {
      TextView pill = new TextView(activity);
      pill.setText(cname);
      pill.setTextSize(12);
      pill.setTextColor(showIncCats ? 0xff0c724e : 0xff3f4d47);
      pill.setPadding(activity.ui.dp(10), activity.ui.dp(4), activity.ui.dp(10), activity.ui.dp(4));
      activity.ui.style(
          pill, showIncCats ? 0xffedf8f3 : 0xfff4f8f6, 16, showIncCats ? 0xffcdeadd : 0xffe3ece8);
      catPreview.addView(pill);
    }
    catCard.addView(catPreview, -1, -2);
    activity.ui.pillButton(
        catCard,
        showIncCats
            ? t("แก้ไขหมวดรายรับ", "Edit income categories")
            : t("แก้ไขหมวดรายจ่าย", "Edit expense categories"),
        showIncCats ? 0xff0f8a5f : 0xff006b5b,
        0xffffffff,
        () -> activity.categories.manageCategories(showIncCats));
    if (groupMode) {
      String baseKey = showIncCats ? "groupIncomeCategories" : "groupCategories";
      String apiKey = showIncCats ? "incomeCategoryApi" : "categoryApi";
      String recvKey = showIncCats ? "incomeCategoriesReceived" : "categoriesReceived";
      String base = activity.p.getString(baseKey, null);
      String info;
      if (!activity.p.getBoolean(apiKey, base != null)) {
        info =
            activity.p.contains(apiKey)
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
        long at = activity.p.getLong(recvKey, 0);
        info =
            at == 0
                ? t("รอซิงก์หมวดหมู่", "Pending category sync")
                : t("รับล่าสุด ", "Last synced ")
                    + new java.text.SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)
                        .format(new Date(at));
      }
      activity.ui.muted(catCard, info, 12);
      activity.ui.subtleButton(
          catCard,
          t("ซิงก์อีกครั้ง", "Sync again"),
          () -> {
            activity.sheets.sync();
            activity.render();
          });
    }

    // 3. Hybrid Smart Slip OCR (Offline + Optional Gemini Vision API)
    LinearLayout aiCard = activity.ui.card();
    LinearLayout aiHead = activity.ui.row();
    TextView aiTitle = new TextView(activity);
    aiTitle.setText(t("อ่านสลิปด้วย AI", "AI Slip Scan"));
    aiTitle.setTextSize(15);
    aiTitle.setTextColor(0xff141d1a);
    aiTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    aiHead.addView(aiTitle, new LinearLayout.LayoutParams(0, -2, 1));
    boolean aiOn = Gemini.isEnabled(activity);
    activity.ui.badge(
        aiHead,
        aiOn ? t("เปิด AI ✨", "AI On ✨") : t("ออฟไลน์", "Offline"),
        aiOn ? 0xffefe8fb : 0xffe8f1ed,
        aiOn ? 0xff6246b0 : 0xff55635d);
    aiCard.addView(aiHead, -1, -2);
    activity.ui.muted(
        aiCard,
        t(
            "อ่านแบบออฟไลน์ได้เสมอ หากใส่ Gemini API Key"
                + " จะช่วยอ่านชื่อร้านและเดาหมวดได้แม่นขึ้น (เข้ารหัสเก็บในเครื่อง)",
            "Offline OCR is always active. Add an optional Gemini API Key for high-accuracy"
                + " merchant & category detection (encrypted on device)."),
        12.5f);
    LinearLayout aiBtns = activity.ui.row();
    if (Gemini.hasKey(activity))
      activity.ui.tonalButton(
          aiBtns,
          aiOn ? t("ปิด AI ชั่วคราว", "Pause AI") : t("เปิด AI ✨", "Enable AI ✨"),
          () -> {
            Gemini.setEnabled(activity, !aiOn);
            activity.render();
          });
    activity.ui.button(
        aiBtns,
        Gemini.hasKey(activity)
            ? t("เปลี่ยน API Key", "Update API Key")
            : t("ตั้งค่า API Key", "Set API Key"),
        this::configureGemini);
    aiCard.addView(aiBtns, -1, -2);

    // 3.5 Recurring Entries Card
    LinearLayout recCard = activity.ui.card();
    List<Recurring.Rule> recRules = activity.recurring.loadRecurringRules(activity.p);
    int activeRecCount = 0;
    for (Recurring.Rule rr : recRules)
      if (rr.enabled && !Recurring.isCompleted(rr)) activeRecCount++;
    LinearLayout recHead = activity.ui.row();
    TextView recTitle = new TextView(activity);
    recTitle.setText(t("รายการประจำอัตโนมัติ", "Recurring entries"));
    recTitle.setTextSize(15);
    recTitle.setTextColor(0xff141d1a);
    recTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    recHead.addView(recTitle, new LinearLayout.LayoutParams(0, -2, 1));
    activity.ui.badge(
        recHead,
        activeRecCount > 0
            ? t(activeRecCount + " รายการ", activeRecCount + " active")
            : t("ยังไม่ตั้งค่า", "None"),
        activeRecCount > 0 ? 0xffe6f4ef : 0xffe8f1ed,
        activeRecCount > 0 ? 0xff006b5b : 0xff46534e);
    recCard.addView(recHead, -1, -2);
    activity.ui.muted(
        recCard,
        t(
            "ตั้งเงินเดือน ผ่อนรถ หรือค่าใช้จ่ายประจำ"
                + " (เลือกลงอัตโนมัติต้นเดือนหรือรอยืนยันเมื่อถึงวัน)",
            "Schedule salary, installments, or fixed bills (auto-post monthly or confirm when"
                + " due)"),
        12);
    LinearLayout recBtnRow = activity.ui.row();
    activity.ui.tonalButton(
        recBtnRow,
        t("จัดการรายการประจำ →", "Manage recurring →"),
        activity.schedules::openRecurringManager);
    recCard.addView(recBtnRow, -1, -2);
    recCard.setOnClickListener(v -> activity.schedules.openRecurringManager());

    // 4. PDF Passwords Card
    LinearLayout pdfCard = activity.ui.card();
    LinearLayout pdfHead = activity.ui.row();
    TextView pdfTitle = new TextView(activity);
    pdfTitle.setText(t("รหัสผ่าน PDF", "PDF Passwords"));
    pdfTitle.setTextSize(15);
    pdfTitle.setTextColor(0xff141d1a);
    pdfTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    pdfHead.addView(pdfTitle, new LinearLayout.LayoutParams(0, -2, 1));
    List<PdfVault.SavedPassword> savedPwds = PdfVault.listPasswords(activity);
    activity.ui.badge(
        pdfHead,
        t("จำไว้ " + savedPwds.size() + " รหัส", savedPwds.size() + " saved"),
        savedPwds.isEmpty() ? 0xffe8f1ed : 0xffefe8fb,
        savedPwds.isEmpty() ? 0xff46534e : 0xff6246b0);
    pdfCard.addView(pdfHead, -1, -2);
    activity.ui.muted(
        pdfCard,
        t(
            "จำรหัสเปิดไฟล์ PDF บิลบัตรเครดิตแบบเข้ารหัสในเครื่อง (Android KeyStore)",
            "Remembers credit card PDF passwords encrypted on-device (Android KeyStore)"),
        12);
    for (PdfVault.SavedPassword sp : savedPwds) {
      LinearLayout pRow = activity.ui.row();
      pRow.setPadding(activity.ui.dp(10), activity.ui.dp(7), activity.ui.dp(10), activity.ui.dp(7));
      activity.ui.style(pRow, 0xfff4f8f6, 14, 0);
      TextView pLbl = new TextView(activity);
      pLbl.setText(sp.bank + (sp.label.equals(sp.bank) ? "" : " • " + sp.label) + "  ••••••••");
      pLbl.setTextSize(13);
      pLbl.setTextColor(0xff141d1a);
      pRow.addView(pLbl, new LinearLayout.LayoutParams(0, -2, 1));
      TextView del = new TextView(activity);
      del.setText(t("ลบ", "Remove"));
      del.setTextSize(12);
      del.setTextColor(0xffba1a1a);
      del.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      del.setOnClickListener(
          v -> {
            PdfVault.deletePassword(activity, sp.id);
            activity.render();
          });
      pRow.addView(del, -2, -2);
      LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, -2);
      pLp.setMargins(0, activity.ui.dp(4), 0, activity.ui.dp(2));
      pdfCard.addView(pRow, pLp);
    }
    LinearLayout pdfBtns = activity.ui.row();
    activity.ui.tonalButton(
        pdfBtns, t("＋ เพิ่มรหัสผ่าน", "＋ Add password"), activity.cards::addPdfPasswordDialog);
    Map<String, String> skippedPlans = PdfVault.skippedPlanLabels(activity);
    if (!skippedPlans.isEmpty()) {
      activity.ui.subtleButton(
          pdfBtns,
          t(
              "แผนผ่อนที่ข้าม (" + skippedPlans.size() + ")",
              "Skipped plans (" + skippedPlans.size() + ")"),
          activity.cards::manageSkippedPlansDialog);
    }
    pdfCard.addView(pdfBtns, -1, -2);

    // 5. Language Card (Cleanly at bottom!)
    LinearLayout langCard = activity.ui.card();
    LinearLayout langRow = activity.ui.row();
    LinearLayout langLeft = new LinearLayout(activity);
    langLeft.setOrientation(LinearLayout.VERTICAL);
    TextView langTitle = activity.ui.line(langLeft, t("ภาษา", "Language"), 14.5f);
    langTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    TextView langSub = activity.ui.line(langLeft, t("เปลี่ยนภาษาแอป", "App display language"), 12);
    langSub.setTextColor(0xff55635d);
    langRow.addView(langLeft, new LinearLayout.LayoutParams(0, -2, 1));
    activity.ui.chipButton(
        langRow, t("ไทย ▾", "English ▾"), 0xffe8f3ee, 0xff005144, this::chooseLanguage);
    langCard.addView(langRow, -1, -2);

    LinearLayout about = activity.ui.card();
    activity.ui.muted(
        about,
        t(
            "รูปอยู่ในเครื่องเท่านั้น (ยกเว้นเมื่อเปิดโหมด AI อ่านสลิป) •"
                + " แชร์ข้อมูลรายการผ่านชีตเมื่อเชื่อมต่อแล้ว\n"
                + "Slip = สแกนสลิป  •  App = กรอกเอง  •  Sheet = เพิ่มในชีต",
            "Images stay on device (unless AI slip mode is enabled) • Entries sync via Sheets\n"
                + "Slip = Scanned  •  App = Manual  •  Sheet = Added in Sheet"),
        12.5f);
  }

  void configureGemini() {
    LinearLayout l = activity.ui.col();
    activity.ui.muted(
        l,
        t(
            "รับ API Key ฟรีได้ที่ aistudio.google.com • คีย์จะถูกเข้ารหัสเก็บในเครื่องนี้เท่านั้น"
                + " (เว้นว่างแล้วกดบันทึกเพื่อลบคีย์)",
            "Get a free API key at aistudio.google.com • Stored encrypted on this device only"
                + " (leave blank and save to remove)."),
        12.5f);
    EditText input = activity.ui.field(l, "Gemini API Key", Gemini.loadKey(activity));
    input.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    new AlertDialog.Builder(activity)
        .setTitle(t("ตั้งค่า Gemini AI อ่านสลิป", "Gemini AI Slip OCR"))
        .setView(l)
        .setPositiveButton(
            t("บันทึก", "Save"),
            (d, w) -> {
              try {
                Gemini.saveKey(activity, activity.ui.str(input));
                activity.ui.toast(
                    Gemini.isEnabled(activity)
                        ? t(
                            "บันทึก Gemini API Key และเปิดโหมด AI แล้ว ✨",
                            "Saved Gemini API Key & enabled AI ✨")
                        : t(
                            "ลบ Gemini API Key แล้ว (ใช้ออฟไลน์)",
                            "Removed Gemini API Key (offline mode)"));
                activity.render();
                if (Gemini.isEnabled(activity)) activity.scanner.scan(null);
              } catch (Exception ex) {
                activity.ui.toast(t("บันทึกคีย์ไม่สำเร็จ", "Failed to save key"));
              }
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }
}
