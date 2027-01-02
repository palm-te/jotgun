package th.co.harngun;

import static th.co.harngun.I18n.t;
import static th.co.harngun.Rules.Statements;
import static th.co.harngun.Rules.destinationKey;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class CreditCardScreen {
  private final Main activity;

  CreditCardScreen(Main activity) {
    this.activity = activity;
  }

  void reviewPdfDraft(PdfVault.DraftStatement ds, boolean startFocusMode) {
    Dialog dlg = new Dialog(activity, android.R.style.Theme_Material_Light_NoActionBar);
    if (dlg.getWindow() != null)
      dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

    LinearLayout root = new LinearLayout(activity);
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
    List<Groups.Entry> allGroups = Groups.list(activity);
    Groups.Entry initGroup = Groups.find(activity, ds.targetGroupId);
    if (initGroup == null || !initGroup.id.equals(ds.targetGroupId)) {
      initGroup = Groups.find(activity, Groups.activeId(activity));
      ds.targetGroupId = initGroup.id;
    }
    Groups.Entry[] targetGroup = {initGroup};
    SharedPreferences[] targetPrefs = {Groups.prefs(activity, initGroup.id)};
    List<String> ids = new ArrayList<>(Arrays.asList(activity.members.names(targetPrefs[0])));
    String[] selectedPayer = {
      (ds.payer != null && ids.contains(ds.payer))
          ? ds.payer
          : activity.members.member(targetPrefs[0])
    };
    ds.payer = selectedPayer[0];
    List<String> groupCats = new ArrayList<>(activity.categories.categories(targetPrefs[0]));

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
          targetPrefs[0] = Groups.prefs(activity, targetGroup[0].id);
          ds.targetGroupId = targetGroup[0].id;
          ids.clear();
          ids.addAll(Arrays.asList(activity.members.names(targetPrefs[0])));
          selectedPayer[0] = activity.members.member(targetPrefs[0]);
          ds.payer = selectedPayer[0];
          groupCats.clear();
          groupCats.addAll(activity.categories.categories(targetPrefs[0]));
          normalizeEntrySplitsForGroup.run();
          PdfVault.saveDraft(activity, ds);
        };

    // --- Top Material 3 Bar ---
    LinearLayout topBar = activity.ui.row();
    topBar.setPadding(
        activity.ui.dp(14), activity.ui.dp(12), activity.ui.dp(14), activity.ui.dp(8));
    TextView backBtn = new TextView(activity);
    backBtn.setText("←");
    backBtn.setTextSize(18);
    backBtn.setTextColor(0xff005144);
    backBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    backBtn.setGravity(Gravity.CENTER);
    activity.ui.style(backBtn, 0xffe6f1ec, 18, 0);
    backBtn.setOnClickListener(v -> dlg.dismiss());
    LinearLayout.LayoutParams bLp =
        new LinearLayout.LayoutParams(activity.ui.dp(38), activity.ui.dp(38));
    bLp.setMargins(0, 0, activity.ui.dp(10), 0);
    topBar.addView(backBtn, bLp);

    LinearLayout tCol = new LinearLayout(activity);
    tCol.setOrientation(LinearLayout.VERTICAL);
    TextView hTitle = new TextView(activity);
    hTitle.setTextSize(16.5f);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(activity);
    hSub.setTextSize(11.5f);
    hSub.setTextColor(0xff55635d);
    hSub.setSingleLine();
    hSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));

    TextView modeToggleBtn = new TextView(activity);
    modeToggleBtn.setTextSize(12);
    modeToggleBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    modeToggleBtn.setPadding(
        activity.ui.dp(12), activity.ui.dp(7), activity.ui.dp(12), activity.ui.dp(7));
    topBar.addView(modeToggleBtn, -2, -2);
    root.addView(topBar, -1, -2);

    // --- Compact Fixed Header Area (Progress, Checksum, Group/Payer, Tabs, Search, Smart Rule
    // Banner) ---
    LinearLayout headerArea = new LinearLayout(activity);
    headerArea.setOrientation(LinearLayout.VERTICAL);
    headerArea.setPadding(activity.ui.dp(14), 0, activity.ui.dp(14), activity.ui.dp(4));
    root.addView(headerArea, -1, -2);

    LinearLayout progressBox = new LinearLayout(activity);
    progressBox.setOrientation(LinearLayout.VERTICAL);
    progressBox.setPadding(
        activity.ui.dp(12), activity.ui.dp(8), activity.ui.dp(12), activity.ui.dp(8));
    activity.ui.style(progressBox, 0xffffffff, 18, 0xffdceae4);
    headerArea.addView(progressBox, -1, -2);

    LinearLayout tabsContainer = new LinearLayout(activity);
    tabsContainer.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(-1, -2);
    tcLp.setMargins(0, activity.ui.dp(8), 0, activity.ui.dp(6));
    headerArea.addView(tabsContainer, tcLp);

    // Persistent Search + Select All row (kept outside rebuilt list so keyboard never drops!)
    LinearLayout searchRow = activity.ui.row();
    EditText searchInput = new EditText(activity);
    searchInput.setSingleLine();
    searchInput.setHint(t("🔍 ค้นหาชื่อร้าน หรือหมวด...", "🔍 Search merchant or category..."));
    searchInput.setTextSize(12.5f);
    searchInput.setTextColor(0xff141d1a);
    searchInput.setHintTextColor(0xff788781);
    searchInput.setPadding(
        activity.ui.dp(12), activity.ui.dp(7), activity.ui.dp(12), activity.ui.dp(7));
    activity.ui.style(searchInput, 0xffffffff, 18, 0xffd6e4de);
    searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, -2, 1));
    TextView selectAllBtn = new TextView(activity);
    selectAllBtn.setTextSize(11.5f);
    selectAllBtn.setTextColor(0xff364540);
    selectAllBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    selectAllBtn.setPadding(
        activity.ui.dp(10), activity.ui.dp(8), activity.ui.dp(10), activity.ui.dp(8));
    activity.ui.style(selectAllBtn, 0xffffffff, 18, 0xffd6e4de);
    LinearLayout.LayoutParams saLp = new LinearLayout.LayoutParams(-2, -2);
    saLp.setMargins(activity.ui.dp(6), 0, 0, 0);
    searchRow.addView(selectAllBtn, saLp);
    LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(-1, -2);
    srLp.setMargins(0, 0, 0, activity.ui.dp(4));
    headerArea.addView(searchRow, srLp);

    // Same-Merchant Smart Rule Banner
    LinearLayout merchantBanner = activity.ui.row();
    merchantBanner.setPadding(
        activity.ui.dp(12), activity.ui.dp(8), activity.ui.dp(10), activity.ui.dp(8));
    activity.ui.style(merchantBanner, 0xffefe8fb, 16, 0xffd6c7f5);
    LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(-1, -2);
    mbLp.setMargins(0, activity.ui.dp(2), 0, activity.ui.dp(4));
    merchantBanner.setVisibility(View.GONE);
    headerArea.addView(merchantBanner, mbLp);

    // --- Scrollable Main Body ---
    ScrollView sv = new ScrollView(activity);
    LinearLayout bodyContainer = new LinearLayout(activity);
    bodyContainer.setOrientation(LinearLayout.VERTICAL);
    bodyContainer.setPadding(
        activity.ui.dp(14), activity.ui.dp(4), activity.ui.dp(14), activity.ui.dp(16));
    sv.addView(bodyContainer);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    // --- Context-Aware Sticky Bottom Bar ---
    View divider = new View(activity);
    divider.setBackgroundColor(0xffdce7e2);
    root.addView(divider, -1, Math.max(1, activity.ui.dp(1)));
    LinearLayout bottomArea = new LinearLayout(activity);
    bottomArea.setOrientation(LinearLayout.VERTICAL);
    bottomArea.setBackgroundColor(0xffffffff);
    bottomArea.setPadding(
        activity.ui.dp(14), activity.ui.dp(8), activity.ui.dp(14), activity.ui.dp(12));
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
            if (other == sourceEntry || !PdfVault.REVIEW_PENDING.equals(other.reviewState))
              continue;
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
          if (de.customSplit != null && !de.customSplit.isEmpty()) tmpCs.put(de.mr, de.customSplit);
          String prevCat = de.mr.item.category;
          activity.pdfEditor.editPdfStatementItem(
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
                PdfVault.saveDraft(activity, ds);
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
            activity.ui.toast(t("ไม่มีรายการรอตรวจแล้ว", "No pending items left"));
            return;
          }
          focusMode[0] = !focusMode[0];
          PdfVault.saveDraft(activity, ds);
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
            activity.ui.style(modeToggleBtn, 0xffffffff, 18, 0xffcfe0d9);
          } else {
            hTitle.setText(t("บิลบัตร • ", "Card bill • ") + ds.issuer);
            hSub.setText(t("Auto-save คิวค้างไว้ตลอด • ", "Auto-saved draft • ") + ds.fileName);
            modeToggleBtn.setText(t("⚡ ตรวจทีละใบ", "⚡ Focus"));
            if (pendCnt > 0) {
              modeToggleBtn.setTextColor(0xffffffff);
              activity.ui.style(modeToggleBtn, 0xff006b5b, 18, 0);
            } else {
              modeToggleBtn.setTextColor(0xff889891);
              activity.ui.style(modeToggleBtn, 0xffe3ece8, 18, 0);
            }
          }

          // Progress + Checksum + Group/Payer Compact Box
          progressBox.removeAllViews();
          if (focusMode[0]) {
            LinearLayout barTrack = new LinearLayout(activity);
            barTrack.setOrientation(LinearLayout.HORIZONTAL);
            activity.ui.style(barTrack, 0xffe3efe9, 6, 0);
            View barFill = new View(activity);
            activity.ui.style(barFill, 0xff006b5b, 6, 0);
            barTrack.addView(barFill, new LinearLayout.LayoutParams(0, -1, Math.max(0.001f, pct)));
            if (pct < 100) {
              barTrack.addView(new View(activity), new LinearLayout.LayoutParams(0, -1, 100 - pct));
            }
            progressBox.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(2));
            progressBox.setBackground(null);
            progressBox.addView(barTrack, -1, activity.ui.dp(6));
          } else {
            progressBox.setPadding(
                activity.ui.dp(12), activity.ui.dp(8), activity.ui.dp(12), activity.ui.dp(8));
            activity.ui.style(progressBox, 0xffffffff, 18, 0xffdceae4);
            LinearLayout pTop = activity.ui.row();
            TextView pLbl = new TextView(activity);
            pLbl.setText(
                t(
                    "ตรวจแล้ว " + savCnt + "/" + actionable + " • เหลือ " + pendCnt + " รายการ",
                    "Done " + savCnt + "/" + actionable + " • " + pendCnt + " left"));
            pLbl.setTextSize(12);
            pLbl.setTextColor(0xff141d1a);
            pLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            pTop.addView(pLbl, new LinearLayout.LayoutParams(0, -2, 1));
            TextView pSumTv = new TextView(activity);
            pSumTv.setText(activity.fmt.baht(pendSum));
            pSumTv.setTextSize(12.5f);
            pSumTv.setTextColor(0xff006b5b);
            pSumTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            pTop.addView(pSumTv, -2, -2);
            progressBox.addView(pTop, -1, -2);

            LinearLayout barTrack = new LinearLayout(activity);
            barTrack.setOrientation(LinearLayout.HORIZONTAL);
            activity.ui.style(barTrack, 0xffe3efe9, 6, 0);
            LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(-1, activity.ui.dp(6));
            btLp.setMargins(0, activity.ui.dp(6), 0, activity.ui.dp(6));
            View barFill = new View(activity);
            activity.ui.style(barFill, 0xff006b5b, 6, 0);
            barTrack.addView(barFill, new LinearLayout.LayoutParams(0, -1, Math.max(0.001f, pct)));
            if (pct < 100) {
              barTrack.addView(new View(activity), new LinearLayout.LayoutParams(0, -1, 100 - pct));
            }
            progressBox.addView(barTrack, btLp);

            LinearLayout pBot = activity.ui.row();
            Statements.ChecksumReport rep =
                Statements.recalculateChecksumFromMatches(
                    ds.allMatchResults(), ds.statementTotals, ds.checksum);
            TextView csTv = new TextView(activity);
            if (rep != null && rep.isAvailable()) {
              if (rep.isMatched()) {
                csTv.setText(t("✓ ยอดตรงบิล 100%", "✓ Matches bill 100%"));
                csTv.setTextColor(0xff006b5b);
              } else {
                String sign = rep.diffCents >= 0 ? "+" : "-";
                csTv.setText(
                    t(
                        "⚠ ต่างจากบิล " + sign + activity.fmt.baht(Math.abs(rep.diffCents)),
                        "⚠ Diff " + sign + activity.fmt.baht(Math.abs(rep.diffCents))));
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
                  activity.ui.badge(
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
                    new AlertDialog.Builder(activity)
                        .setTitle(t("เลือกกลุ่มปลายทาง", "Choose target group"))
                        .setItems(
                            gLabels,
                            (d, idx) -> {
                              targetGroup[0] = allGroups.get(idx);
                              switchGroupTo.run();
                              activity.ui.toast(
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
                  activity.ui.badge(
                      pBot, t("จ่าย: ", "By: ") + selectedPayer[0] + " ▾", 0xfff0f5f2, 0xff364540);
              payPill.setOnClickListener(
                  v ->
                      new AlertDialog.Builder(activity)
                          .setTitle(t("ใครเป็นคนจ่ายบิลนี้", "Paid by"))
                          .setItems(
                              ids.toArray(new String[0]),
                              (d, idx) -> {
                                selectedPayer[0] = ids.get(idx);
                                ds.payer = selectedPayer[0];
                                PdfVault.saveDraft(activity, ds);
                                renderAll[0].run();
                              })
                          .show());
            }
            progressBox.addView(pBot, -1, -2);
            if (ds.cancelledConvertCount > 0) {
              activity.ui.muted(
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
            TextView mbTxt = new TextView(activity);
            mbTxt.setText(
                t(
                    "✨ พบ \"" + promptMerchantDesc[0] + "\" อีก " + promptCount[0] + " รายการ",
                    "✨ " + promptCount[0] + " more \"" + promptMerchantDesc[0] + "\" found"));
            mbTxt.setTextSize(11.5f);
            mbTxt.setTextColor(0xff452e87);
            mbTxt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            merchantBanner.addView(mbTxt, new LinearLayout.LayoutParams(0, -2, 1));
            TextView mbApply =
                activity.ui.badge(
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
                  PdfVault.saveDraft(activity, ds);
                  activity.ui.toast(
                      t(
                          "ตั้งหมวด \"" + cApplied + "\" ให้ " + applied + " รายการแล้ว",
                          "Set \"" + cApplied + "\" for " + applied + " items"));
                  renderKeepScroll.run();
                });
            TextView mbClose = new TextView(activity);
            mbClose.setText("✕");
            mbClose.setTextSize(13);
            mbClose.setTextColor(0xff6246b0);
            mbClose.setPadding(
                activity.ui.dp(6), activity.ui.dp(2), activity.ui.dp(2), activity.ui.dp(2));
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
              LinearLayout doneCard = activity.ui.sheetCard(bodyContainer);
              doneCard.setGravity(Gravity.CENTER_HORIZONTAL);
              doneCard.setPadding(
                  activity.ui.dp(20), activity.ui.dp(28), activity.ui.dp(20), activity.ui.dp(24));
              TextView emo = new TextView(activity);
              emo.setText("🎉");
              emo.setTextSize(36);
              emo.setGravity(Gravity.CENTER);
              doneCard.addView(emo, -2, -2);
              TextView dt =
                  activity.ui.line(
                      doneCard,
                      t("เคลียร์บิล " + ds.issuer + " ครบแล้ว!", ds.issuer + " bill complete!"),
                      17);
              dt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              dt.setGravity(Gravity.CENTER);
              TextView dsSub =
                  activity.ui.muted(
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
              LinearLayout doneBtns = activity.ui.row();
              doneBtns.setPadding(0, activity.ui.dp(12), 0, 0);
              Button removeDraftBtn =
                  activity.ui.button(
                      doneBtns,
                      t("ปิดบิลนี้ (ลบออกจากคิว)", "Close & clear draft"),
                      () -> {
                        deletedOnClose[0] = true;
                        PdfVault.deleteDraft(activity, ds.id);
                        dlg.dismiss();
                      });
              ((LinearLayout.LayoutParams) removeDraftBtn.getLayoutParams())
                  .setMargins(0, 0, activity.ui.dp(8), 0);
              activity.ui.subtleButton(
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

            LinearLayout fCard = activity.ui.sheetCard(bodyContainer);
            // Row 1: status badge + date + detailed edit link
            LinearLayout fTop = activity.ui.row();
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
            activity.ui.badge(fTop, bText, bBg, bFg);
            TextView fDate = new TextView(activity);
            fDate.setText("📅 " + mr.item.date);
            fDate.setTextSize(12);
            fDate.setTextColor(0xff55635d);
            fDate.setPadding(activity.ui.dp(8), 0, activity.ui.dp(8), 0);
            fTop.addView(fDate, new LinearLayout.LayoutParams(0, -2, 1));
            TextView fEdit = new TextView(activity);
            fEdit.setText(t("แก้ไขละเอียด ✎", "Full edit ✎"));
            fEdit.setTextSize(12);
            fEdit.setTextColor(0xff006b5b);
            fEdit.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            fEdit.setOnClickListener(v -> openFullEditor.accept(cur));
            fTop.addView(fEdit, -2, -2);
            fCard.addView(fTop, -1, -2);

            // Highlighted Amount + Editable Title Box
            LinearLayout heroBox = new LinearLayout(activity);
            heroBox.setOrientation(LinearLayout.VERTICAL);
            heroBox.setGravity(Gravity.CENTER_HORIZONTAL);
            heroBox.setPadding(
                activity.ui.dp(12), activity.ui.dp(12), activity.ui.dp(12), activity.ui.dp(10));
            activity.ui.style(heroBox, 0xfff4faf7, 18, 0xffdceae4);
            LinearLayout.LayoutParams hbLp = new LinearLayout.LayoutParams(-1, -2);
            hbLp.setMargins(0, activity.ui.dp(8), 0, activity.ui.dp(10));
            TextView amtBig = new TextView(activity);
            amtBig.setText((mr.item.isCredit ? "-" : "") + activity.fmt.baht(mr.item.cents));
            amtBig.setTextSize(28);
            amtBig.setTextColor(0xff005144);
            amtBig.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            amtBig.setGravity(Gravity.CENTER);
            heroBox.addView(amtBig, -1, -2);

            EditText titleEd = new EditText(activity);
            titleEd.setText(mr.item.description);
            titleEd.setTextSize(15);
            titleEd.setTextColor(0xff141d1a);
            titleEd.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            titleEd.setGravity(Gravity.CENTER);
            titleEd.setBackground(null);
            titleEd.setPadding(
                activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(2));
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
              TextView rTv = new TextView(activity);
              rTv.setText(reason);
              rTv.setTextSize(11.5f);
              rTv.setTextColor(0xff9a4400);
              rTv.setGravity(Gravity.CENTER);
              heroBox.addView(rTv, -1, -2);
            } else if (!mr.item.note.isEmpty()) {
              TextView nTv = new TextView(activity);
              nTv.setText(mr.item.note);
              nTv.setTextSize(11.5f);
              nTv.setTextColor(0xff55635d);
              nTv.setGravity(Gravity.CENTER);
              heroBox.addView(nTv, -1, -2);
            }
            fCard.addView(heroBox, hbLp);

            // Special Reconciliation Action Chips inside Focus Card if applicable
            if (Statements.STATUS_NEAR_DUPLICATE.equals(mr.status) && mr.matched != null) {
              FlowLayout acts = new FlowLayout(activity);
              acts.setPadding(0, 0, 0, activity.ui.dp(8));
              if (!"__slip__".equals(mr.matched.groupId)) {
                activity.ui.m3Chip(
                    acts,
                    t(
                        "อัปเดตเป็น " + activity.fmt.baht(mr.item.cents),
                        "Update to " + activity.fmt.baht(mr.item.cents)),
                    Statements.ACTION_UPDATE_AMOUNT.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_UPDATE_AMOUNT;
                      PdfVault.saveDraft(activity, ds);
                      renderAll[0].run();
                    });
              }
              activity.ui.m3Chip(
                  acts,
                  t("เพิ่มเป็นรายการใหม่", "Add as new"),
                  Statements.ACTION_ADD.equals(mr.action),
                  () -> {
                    mr.action = Statements.ACTION_ADD;
                    PdfVault.saveDraft(activity, ds);
                    renderAll[0].run();
                  });
              fCard.addView(acts, -1, -2);
            } else if (Statements.STATUS_INST_FULL_FOUND.equals(mr.status) && mr.matched != null) {
              FlowLayout acts = new FlowLayout(activity);
              acts.setPadding(0, 0, 0, activity.ui.dp(8));
              if (!"__slip__".equals(mr.matched.groupId)) {
                activity.ui.m3Chip(
                    acts,
                    t("ลงรายเดือน (ยกเลิกยอดเต็ม)", "Monthly (void full)"),
                    Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_VOID_FULL_AND_ADD;
                      PdfVault.saveDraft(activity, ds);
                      renderAll[0].run();
                    });
              }
              activity.ui.m3Chip(
                  acts,
                  t("ข้ามทุกงวด", "Skip all installments"),
                  Statements.ACTION_MARK_FULL_SKIP.equals(mr.action),
                  () -> {
                    mr.action = Statements.ACTION_MARK_FULL_SKIP;
                    PdfVault.saveDraft(activity, ds);
                    renderAll[0].run();
                  });
              activity.ui.m3Chip(
                  acts,
                  t("เพิ่มใหม่", "Add new"),
                  Statements.ACTION_ADD.equals(mr.action),
                  () -> {
                    mr.action = Statements.ACTION_ADD;
                    PdfVault.saveDraft(activity, ds);
                    renderAll[0].run();
                  });
              fCard.addView(acts, -1, -2);
            }

            // Target Group Selector (1-tap per item!)
            if (allGroups.size() > 1) {
              TextView gl = activity.ui.line(fCard, t("บันทึกลงกลุ่ม", "Save to group"), 12);
              gl.setTextColor(0xff46534e);
              gl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              FlowLayout gChips = new FlowLayout(activity);
              gChips.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(8));
              for (Groups.Entry ge : allGroups) {
                boolean act = ge.id.equals(targetGroup[0].id);
                activity.ui.m3Chip(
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
            TextView cl = activity.ui.line(fCard, t("หมวดหมู่", "Category"), 12);
            cl.setTextColor(0xff46534e);
            cl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            FlowLayout cChips = new FlowLayout(activity);
            cChips.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(8));
            for (String cName : groupCats) {
              boolean act = cName.equals(mr.item.category);
              activity.ui.m3Chip(
                  cChips,
                  cName,
                  act,
                  () -> {
                    mr.item.category = act ? "" : cName;
                    if (!mr.item.category.isEmpty())
                      maybeTriggerMerchantRule.accept(cur, mr.item.category);
                    PdfVault.saveDraft(activity, ds);
                    renderAll[0].run();
                  });
            }
            fCard.addView(cChips, -1, -2);

            // Split Selector (when multi-member group)
            if (ids.size() > 1 && !mr.item.isPayment && !mr.item.isCredit) {
              LinearLayout spHdr = activity.ui.row();
              TextView spL = new TextView(activity);
              spL.setText(t("ใครหารบ้าง", "Split with"));
              spL.setTextSize(12);
              spL.setTextColor(0xff46534e);
              spL.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              spHdr.addView(spL, new LinearLayout.LayoutParams(0, -2, 1));
              TextView spInfo = new TextView(activity);
              spInfo.setText(activity.cards.formatDraftSplitSummary(cur, ids));
              spInfo.setTextSize(11.5f);
              spInfo.setTextColor(0xff006b5b);
              spInfo.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              spHdr.addView(spInfo, -2, -2);
              fCard.addView(spHdr, -1, -2);

              FlowLayout sChips = new FlowLayout(activity);
              sChips.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(4));
              for (String mId : ids) {
                boolean act = cur.splitMembers.contains(mId);
                activity.ui.m3Chip(
                    sChips,
                    mId,
                    act,
                    () -> {
                      cur.customSplit = "";
                      if (act && cur.splitMembers.size() > 1) cur.splitMembers.remove(mId);
                      else cur.splitMembers.add(mId);
                      PdfVault.saveDraft(activity, ds);
                      renderAll[0].run();
                    });
              }
              activity.ui.m3Chip(
                  sChips,
                  t("แบ่งไม่เท่ากัน...", "Custom..."),
                  !cur.customSplit.isEmpty(),
                  () -> openFullEditor.accept(cur));
              fCard.addView(sChips, -1, -2);

              // Payer row when multiple members
              TextView pl = activity.ui.line(fCard, t("คนจ่าย", "Paid by"), 12);
              pl.setTextColor(0xff46534e);
              pl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              FlowLayout pChips = new FlowLayout(activity);
              pChips.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(2));
              for (String mId : ids) {
                activity.ui.m3Chip(
                    pChips,
                    mId,
                    mId.equals(selectedPayer[0]),
                    () -> {
                      selectedPayer[0] = mId;
                      ds.payer = mId;
                      PdfVault.saveDraft(activity, ds);
                      renderAll[0].run();
                    });
              }
              fCard.addView(pChips, -1, -2);
            }

            // One-Handed 3-Action Bottom Bar
            LinearLayout fBar = activity.ui.row();
            Button skipBtn =
                activity.ui.subtleButton(
                    fBar,
                    t("ข้าม", "Skip"),
                    () -> {
                      cur.reviewState = PdfVault.REVIEW_SKIPPED;
                      cur.mr.action = Statements.ACTION_SKIP;
                      cur.checked = false;
                      PdfVault.saveDraft(activity, ds);
                      activity.ui.toast(
                          t("ข้าม \"" + cur.mr.item.description + "\" แล้ว", "Skipped"));
                      renderAll[0].run();
                      sv.post(() -> sv.scrollTo(0, 0));
                    });
            skipBtn.setTextColor(0xffa32820);
            activity.ui.style(skipBtn, 0xfffdeeed, 20, 0);
            skipBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
            ((LinearLayout.LayoutParams) skipBtn.getLayoutParams())
                .setMargins(0, 0, activity.ui.dp(6), 0);

            Button deferBtn =
                activity.ui.subtleButton(
                    fBar,
                    t("ไว้ก่อน →", "Later →"),
                    () -> {
                      if (pendCnt <= 1) {
                        activity.ui.toast(
                            t("เหลือรายการนี้รายการเดียวในคิว", "Only 1 pending item left"));
                        return;
                      }
                      ds.focusIndex = (ds.focusIndex + 1) % pendCnt;
                      PdfVault.saveDraft(activity, ds);
                      renderAll[0].run();
                      sv.post(() -> sv.scrollTo(0, 0));
                    });
            deferBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
            ((LinearLayout.LayoutParams) deferBtn.getLayoutParams())
                .setMargins(0, 0, activity.ui.dp(6), 0);

            activity.ui.button(
                fBar,
                t("✓ บันทึก & ถัดไป", "✓ Save & Next"),
                () -> {
                  if (cur.mr.item.description.trim().isEmpty()) {
                    activity.ui.toast(t("กรุณากรอกชื่อรายการ", "Please enter a title"));
                    return;
                  }
                  String resMsg =
                      activity.cards.commitDraftEntries(
                          ds,
                          Collections.singletonList(cur),
                          targetGroup[0].id,
                          targetGroup[0].name,
                          selectedPayer[0],
                          ids);
                  if (!resMsg.isEmpty()) activity.ui.toast(resMsg);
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
            TextView tv = new TextView(activity);
            tv.setText(tabSpecs[i][1]);
            tv.setTextSize(12);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(
                activity.ui.dp(6), activity.ui.dp(7), activity.ui.dp(6), activity.ui.dp(7));
            tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            tv.setTextColor(act ? 0xffffffff : 0xff364540);
            activity.ui.style(tv, act ? 0xff006b5b : 0xffffffff, 18, act ? 0 : 0xffd5e4de);
            tv.setOnClickListener(
                v -> {
                  listTab[0] = key;
                  renderAll[0].run();
                  sv.post(() -> sv.scrollTo(0, 0));
                });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) lp.setMargins(activity.ui.dp(6), 0, 0, 0);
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
                  PdfVault.saveDraft(activity, ds);
                  renderKeepScroll.run();
                });
          } else {
            selectAllBtn.setVisibility(View.GONE);
          }

          if (visible.isEmpty()) {
            if (PdfVault.REVIEW_PENDING.equals(listTab[0]) && pendCnt == 0) {
              LinearLayout doneCard = activity.ui.sheetCard(bodyContainer);
              doneCard.setGravity(Gravity.CENTER_HORIZONTAL);
              doneCard.setPadding(
                  activity.ui.dp(18), activity.ui.dp(22), activity.ui.dp(18), activity.ui.dp(20));
              TextView emo = new TextView(activity);
              emo.setText("🎉");
              emo.setTextSize(32);
              doneCard.addView(emo, -2, -2);
              TextView dt =
                  activity.ui.line(
                      doneCard,
                      t(
                          "ตรวจบิล " + ds.issuer + " ครบทุกรายการแล้ว!",
                          ds.issuer + " bill complete!"),
                      15.5f);
              dt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              dt.setGravity(Gravity.CENTER);
              TextView dSub =
                  activity.ui.muted(
                      doneCard,
                      t(
                          "บันทึกแล้ว " + savCnt + " รายการ • ข้าม " + skipCnt + " รายการ",
                          "Saved " + savCnt + " • Skipped " + skipCnt),
                      12.5f);
              dSub.setGravity(Gravity.CENTER);
              LinearLayout doneBtns = activity.ui.row();
              doneBtns.setPadding(0, activity.ui.dp(10), 0, 0);
              Button closeDraftBtn =
                  activity.ui.button(
                      doneBtns,
                      t("ปิดบิลนี้ (ลบออกจากคิว)", "Close & clear draft"),
                      () -> {
                        deletedOnClose[0] = true;
                        PdfVault.deleteDraft(activity, ds.id);
                        dlg.dismiss();
                      });
              ((LinearLayout.LayoutParams) closeDraftBtn.getLayoutParams())
                  .setMargins(0, 0, activity.ui.dp(8), 0);
              activity.ui.subtleButton(doneBtns, t("กลับหน้าสลิป", "Back to Slips"), dlg::dismiss);
              doneCard.addView(doneBtns, -1, -2);
            } else {
              TextView emp =
                  activity.ui.muted(
                      bodyContainer, t("ไม่พบรายการในแท็บนี้", "No items in this tab"), 13);
              emp.setGravity(Gravity.CENTER);
              emp.setPadding(0, activity.ui.dp(28), 0, activity.ui.dp(28));
            }
          } else {
            for (PdfVault.DraftEntry de : visible) {
              Statements.MatchResult mr = de.mr;
              boolean isPend = PdfVault.REVIEW_PENDING.equals(de.reviewState);
              boolean isSav = PdfVault.REVIEW_SAVED.equals(de.reviewState);

              LinearLayout card = activity.ui.sheetCard(bodyContainer);
              card.setPadding(
                  activity.ui.dp(12), activity.ui.dp(9), activity.ui.dp(12), activity.ui.dp(9));
              if (isPend && de.checked) activity.ui.style(card, 0xfff8fdfb, 20, 0xff006b5b);
              else if (!isPend) card.setAlpha(0.84f);

              if (isPend) card.setOnClickListener(v -> openFullEditor.accept(de));

              // Row 1: Checkbox (or icon) + date + status badge + amount
              LinearLayout r1 = activity.ui.row();
              if (isPend) {
                CheckBox cb = new CheckBox(activity);
                cb.setChecked(de.checked);
                cb.setOnClickListener(
                    v -> {
                      de.checked = cb.isChecked();
                      PdfVault.saveDraft(activity, ds);
                      renderKeepScroll.run();
                    });
                r1.addView(cb, -2, -2);
              } else {
                TextView ico = new TextView(activity);
                ico.setText(isSav ? "✅" : "⏭");
                ico.setTextSize(13);
                ico.setPadding(activity.ui.dp(4), 0, activity.ui.dp(6), 0);
                r1.addView(ico, -2, -2);
              }

              TextView dt = new TextView(activity);
              dt.setText(mr.item.date);
              dt.setTextSize(11.5f);
              dt.setTextColor(0xff55635d);
              dt.setPadding(activity.ui.dp(2), 0, activity.ui.dp(6), 0);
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
              activity.ui.badge(r1, bText, bBg, bFg);

              View spacer = new View(activity);
              r1.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));

              TextView amt = new TextView(activity);
              amt.setText((mr.item.isCredit ? "-" : "") + activity.fmt.baht(mr.item.cents));
              amt.setTextSize(15);
              amt.setTextColor(mr.item.isCredit ? 0xff006b5b : 0xff141d1a);
              amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              r1.addView(amt, -2, -2);
              card.addView(r1, -1, -2);

              // Row 2: Description + optional note/reason
              TextView desc = activity.ui.line(card, mr.item.description, 13.5f);
              desc.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              String reason = I18n.en ? mr.reasonEn : mr.reasonTh;
              String subTxt = !reason.isEmpty() ? reason : mr.item.note;
              if (!subTxt.isEmpty()) {
                TextView stv = activity.ui.muted(card, subTxt, 11.5f);
                stv.setSingleLine();
                stv.setEllipsize(android.text.TextUtils.TruncateAt.END);
              }

              // Row 3: Compact Inline Pills (Category, Split summary, Edit, 1-Tap Save / Restore)
              LinearLayout r3 = activity.ui.row();
              r3.setPadding(0, activity.ui.dp(5), 0, activity.ui.dp(1));
              if (isPend) {
                String catLbl =
                    mr.item.category.isEmpty() ? t("＋ หมวด", "＋ Cat") : mr.item.category + " ▾";
                TextView catPill =
                    activity.ui.badge(
                        r3,
                        catLbl,
                        mr.item.category.isEmpty() ? 0xfff0f5f2 : 0xffe6f4ef,
                        mr.item.category.isEmpty() ? 0xff55635d : 0xff006b5b);
                catPill.setOnClickListener(
                    v -> {
                      List<String> opts = new ArrayList<>();
                      opts.add(t("ไม่ระบุ", "None"));
                      opts.addAll(groupCats);
                      new AlertDialog.Builder(activity)
                          .setTitle(mr.item.description)
                          .setItems(
                              opts.toArray(new String[0]),
                              (d, idx) -> {
                                String picked = idx == 0 ? "" : opts.get(idx);
                                mr.item.category = picked;
                                if (!picked.isEmpty()) maybeTriggerMerchantRule.accept(de, picked);
                                PdfVault.saveDraft(activity, ds);
                                renderKeepScroll.run();
                              })
                          .show();
                    });

                if (ids.size() > 1 && !mr.item.isPayment && !mr.item.isCredit) {
                  TextView spPill =
                      activity.ui.badge(
                          r3,
                          activity.cards.formatDraftSplitSummary(de, ids) + " ▾",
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
                        PdfVault.saveDraft(activity, ds);
                        renderKeepScroll.run();
                      });
                }

                r3.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));

                TextView editBtn = new TextView(activity);
                editBtn.setText("✎");
                editBtn.setTextSize(14);
                editBtn.setTextColor(0xff55635d);
                editBtn.setPadding(
                    activity.ui.dp(8), activity.ui.dp(2), activity.ui.dp(8), activity.ui.dp(2));
                editBtn.setOnClickListener(v -> openFullEditor.accept(de));
                r3.addView(editBtn, -2, -2);

                TextView quickSave =
                    activity.ui.badge(r3, t("✓ บันทึก", "✓ Save"), 0xffe6f4ef, 0xff006b5b);
                quickSave.setOnClickListener(
                    v -> {
                      String resMsg =
                          activity.cards.commitDraftEntries(
                              ds,
                              Collections.singletonList(de),
                              targetGroup[0].id,
                              targetGroup[0].name,
                              selectedPayer[0],
                              ids);
                      if (!resMsg.isEmpty()) activity.ui.toast(resMsg);
                      renderKeepScroll.run();
                    });
              } else if (isSav) {
                if (!mr.item.category.isEmpty())
                  activity.ui.badge(r3, mr.item.category, 0xffe6f4ef, 0xff006b5b);
                TextView spInfo = new TextView(activity);
                spInfo.setText("  " + activity.cards.formatDraftSplitSummary(de, ids));
                spInfo.setTextSize(11.5f);
                spInfo.setTextColor(0xff55635d);
                r3.addView(spInfo, -2, -2);
              } else {
                TextView skInfo = new TextView(activity);
                skInfo.setText(t("ไม่นำเข้า", "Not imported"));
                skInfo.setTextSize(11.5f);
                skInfo.setTextColor(0xff64746e);
                r3.addView(skInfo, new LinearLayout.LayoutParams(0, -2, 1));
                TextView restoreBtn = new TextView(activity);
                restoreBtn.setText(t("↩ นำกลับมาตรวจ", "↩ Restore"));
                restoreBtn.setTextSize(12);
                restoreBtn.setTextColor(0xff006b5b);
                restoreBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                restoreBtn.setOnClickListener(
                    v -> {
                      de.reviewState = PdfVault.REVIEW_PENDING;
                      de.mr.action = Statements.ACTION_ADD;
                      de.checked = true;
                      PdfVault.saveDraft(activity, ds);
                      activity.ui.toast(
                          t("ย้ายกลับไปแท็บ \"รอตรวจ\" แล้ว", "Moved back to Pending"));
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
                FlowLayout acts = new FlowLayout(activity);
                acts.setPadding(0, activity.ui.dp(4), 0, 0);
                if (!"__slip__".equals(mr.matched.groupId)) {
                  activity.ui.m3Chip(
                      acts,
                      t(
                          "อัปเดตเป็น " + activity.fmt.baht(mr.item.cents),
                          "Update to " + activity.fmt.baht(mr.item.cents)),
                      Statements.ACTION_UPDATE_AMOUNT.equals(mr.action),
                      () -> {
                        mr.action = Statements.ACTION_UPDATE_AMOUNT;
                        de.checked = true;
                        PdfVault.saveDraft(activity, ds);
                        renderKeepScroll.run();
                      });
                }
                activity.ui.m3Chip(
                    acts,
                    t("เพิ่มใหม่", "Add new"),
                    Statements.ACTION_ADD.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_ADD;
                      de.checked = true;
                      PdfVault.saveDraft(activity, ds);
                      renderKeepScroll.run();
                    });
                activity.ui.m3Chip(
                    acts,
                    t("ข้าม", "Skip"),
                    false,
                    () -> {
                      de.reviewState = PdfVault.REVIEW_SKIPPED;
                      mr.action = Statements.ACTION_SKIP;
                      de.checked = false;
                      PdfVault.saveDraft(activity, ds);
                      renderKeepScroll.run();
                    });
                card.addView(acts, -1, -2);
              }
              if (isPend
                  && Statements.STATUS_INST_FULL_FOUND.equals(mr.status)
                  && mr.matched != null) {
                FlowLayout acts = new FlowLayout(activity);
                acts.setPadding(0, activity.ui.dp(4), 0, 0);
                if (!"__slip__".equals(mr.matched.groupId)) {
                  activity.ui.m3Chip(
                      acts,
                      t("ลงรายเดือน", "Monthly"),
                      Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action),
                      () -> {
                        mr.action = Statements.ACTION_VOID_FULL_AND_ADD;
                        de.checked = true;
                        PdfVault.saveDraft(activity, ds);
                        renderKeepScroll.run();
                      });
                }
                activity.ui.m3Chip(
                    acts,
                    t("ข้ามทุกงวด", "Skip all"),
                    Statements.ACTION_MARK_FULL_SKIP.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_MARK_FULL_SKIP;
                      de.checked = true;
                      PdfVault.saveDraft(activity, ds);
                      renderKeepScroll.run();
                    });
                activity.ui.m3Chip(
                    acts,
                    t("เพิ่มใหม่", "Add new"),
                    Statements.ACTION_ADD.equals(mr.action),
                    () -> {
                      mr.action = Statements.ACTION_ADD;
                      de.checked = true;
                      PdfVault.saveDraft(activity, ds);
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
              HorizontalScrollView bulkScroll = new HorizontalScrollView(activity);
              bulkScroll.setHorizontalScrollBarEnabled(false);
              LinearLayout bulkRow = activity.ui.row();
              TextView bLbl = new TextView(activity);
              bLbl.setText(t("ตั้งค่าทีเดียว:", "Bulk:"));
              bLbl.setTextSize(11.5f);
              bLbl.setTextColor(0xff55635d);
              bLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              bLbl.setPadding(0, 0, activity.ui.dp(6), 0);
              bulkRow.addView(bLbl, -2, -2);

              activity.ui.chipButton(
                  bulkRow,
                  t("🏷 หมวด", "🏷 Category"),
                  0xfff0f5f2,
                  0xff141d1a,
                  () -> {
                    List<String> opts = new ArrayList<>();
                    opts.add(t("ไม่ระบุ", "None"));
                    opts.addAll(groupCats);
                    new AlertDialog.Builder(activity)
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
                              PdfVault.saveDraft(activity, ds);
                              renderKeepScroll.run();
                            })
                        .show();
                  });
              if (ids.size() > 1) {
                activity.ui.chipButton(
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
                      PdfVault.saveDraft(activity, ds);
                      renderKeepScroll.run();
                    });
                activity.ui.chipButton(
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
                      PdfVault.saveDraft(activity, ds);
                      renderKeepScroll.run();
                    });
              }
              activity.ui.chipButton(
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
                    PdfVault.saveDraft(activity, ds);
                    activity.ui.toast(
                        t(
                            "ย้าย " + checkedEntries.size() + " รายการไปแท็บ \"ข้าม\" แล้ว",
                            "Moved " + checkedEntries.size() + " to Skipped"));
                    renderKeepScroll.run();
                  });
              bulkScroll.addView(bulkRow);
              LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(-1, -2);
              bsLp.setMargins(0, 0, 0, activity.ui.dp(8));
              bottomArea.addView(bulkScroll, bsLp);

              LinearLayout saveRow = activity.ui.row();
              activity.ui.button(
                  saveRow,
                  t(
                      "บันทึกที่เลือก "
                          + checkedEntries.size()
                          + " รายการ • "
                          + activity.fmt.baht(checkedSum)
                          + " → "
                          + targetGroup[0].name,
                      "Save "
                          + checkedEntries.size()
                          + " • "
                          + activity.fmt.baht(checkedSum)
                          + " → "
                          + targetGroup[0].name),
                  () -> {
                    String resMsg =
                        activity.cards.commitDraftEntries(
                            ds,
                            checkedEntries,
                            targetGroup[0].id,
                            targetGroup[0].name,
                            selectedPayer[0],
                            ids);
                    if (!resMsg.isEmpty()) activity.ui.toast(resMsg);
                    renderKeepScroll.run();
                  });
              bottomArea.addView(saveRow, -1, -2);
            } else {
              LinearLayout hintRow = activity.ui.row();
              TextView hTxt = new TextView(activity);
              hTxt.setText(t("ติ๊กรายการเพื่อบันทึกเป็นชุด หรือ", "Check items to batch-save, or"));
              hTxt.setTextSize(12);
              hTxt.setTextColor(0xff55635d);
              hintRow.addView(hTxt, new LinearLayout.LayoutParams(0, -2, 1));
              Button goFocus =
                  activity.ui.button(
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
            PdfVault.saveDraft(activity, ds);
            if (ds.pendingCount() > 0) {
              activity.ui.toast(
                  t(
                      "บันทึกคิวบิลค้างไว้อัตโนมัติแล้ว • กลับมาทำต่อได้",
                      "Draft saved automatically • resume anytime"));
            }
          }
          activity.render();
        });

    renderAll[0].run();
    dlg.setContentView(root);
    dlg.show();
  }
}
