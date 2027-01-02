package th.co.harngun;

import static th.co.harngun.I18n.methodLabel;
import static th.co.harngun.I18n.t;
import static th.co.harngun.Rules.cents;

import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

final class ExpenseAnalytics {
  private final Main activity;

  ExpenseAnalytics(Main activity) {
    this.activity = activity;
  }

  void openExpenseAnalytics(List<JSONObject> initialRows, String initialScope) {
    openExpenseAnalytics(initialRows, initialScope, 0);
  }

  // initialMode: 0 = Expense, 1 = Income, 2 = Cash Flow
  void openExpenseAnalytics(List<JSONObject> initialRows, String initialScope, int initialMode) {
    Dialog dlg = new Dialog(activity, android.R.style.Theme_Material_Light_NoActionBar);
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

    String[] scopeRef = {initialScope == null ? "" : initialScope};
    int[] modeRef = {initialMode};
    String[] roster = activity.members.names();
    List<String> members = new ArrayList<>();
    for (String nm : roster) if (nm != null && !nm.trim().isEmpty()) members.add(nm);
    Groups.Entry activeGroup = Groups.active(activity);

    LinearLayout topBar = activity.ui.row();
    topBar.setPadding(
        activity.ui.dp(14), activity.ui.dp(12), activity.ui.dp(14), activity.ui.dp(10));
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
    hTitle.setText(t("วิเคราะห์การเงิน", "Insights"));
    hTitle.setTextSize(17);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(activity);
    hSub.setText(activeGroup.name);
    hSub.setTextSize(12);
    hSub.setTextColor(0xff55635d);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));

    // Month Stepper ‹ 2026-12 ▾ ›
    LinearLayout stepper = activity.ui.row();
    stepper.setPadding(activity.ui.dp(4), activity.ui.dp(3), activity.ui.dp(4), activity.ui.dp(3));
    activity.ui.style(stepper, 0xffe6f4ef, 18, 0);
    TextView prevBtn = new TextView(activity);
    prevBtn.setText("‹");
    prevBtn.setTextSize(17);
    prevBtn.setTextColor(0xff006b5b);
    prevBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    prevBtn.setGravity(Gravity.CENTER);
    stepper.addView(prevBtn, activity.ui.dp(28), activity.ui.dp(28));
    TextView monthPillTv = new TextView(activity);
    monthPillTv.setTextSize(12.5f);
    monthPillTv.setTextColor(0xff006b5b);
    monthPillTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    monthPillTv.setPadding(
        activity.ui.dp(5), activity.ui.dp(3), activity.ui.dp(5), activity.ui.dp(3));
    stepper.addView(monthPillTv, -2, -2);
    TextView nextBtn = new TextView(activity);
    nextBtn.setText("›");
    nextBtn.setTextSize(17);
    nextBtn.setTextColor(0xff006b5b);
    nextBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    nextBtn.setGravity(Gravity.CENTER);
    stepper.addView(nextBtn, activity.ui.dp(28), activity.ui.dp(28));
    topBar.addView(stepper, -2, -2);
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(activity);
    LinearLayout content = new LinearLayout(activity);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(
        activity.ui.dp(14), activity.ui.dp(4), activity.ui.dp(14), activity.ui.dp(20));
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
          List<JSONObject> rows = activity.transactions.loadRows();
          List<String> allMonths = activity.fmt.availableMonths(rows);
          List<String> stepperMonths = new ArrayList<>(allMonths);
          stepperMonths.add(Main.MONTH_ALL);
          String curM = activity.fmt.activeMonth();
          String scope = scopeRef[0];
          int mode = modeRef[0];
          boolean isCashFlow = mode == 2;
          boolean isIncMode = mode == 1;

          int stepIdx = stepperMonths.indexOf(curM);
          monthPillTv.setText((Main.MONTH_ALL.equals(curM) ? t("ทั้งหมด", "All") : curM) + " ▾");
          prevBtn.setAlpha(stepIdx >= 0 && stepIdx < stepperMonths.size() - 1 ? 1f : 0.3f);
          nextBtn.setAlpha(stepIdx > 0 ? 1f : 0.3f);
          prevBtn.setOnClickListener(
              v -> {
                if (stepIdx >= 0 && stepIdx < stepperMonths.size() - 1) {
                  activity.selectedMonth = stepperMonths.get(stepIdx + 1);
                  rebuild[0].run();
                }
              });
          nextBtn.setOnClickListener(
              v -> {
                if (stepIdx > 0) {
                  activity.selectedMonth = stepperMonths.get(stepIdx - 1);
                  rebuild[0].run();
                }
              });
          monthPillTv.setOnClickListener(
              v ->
                  activity.months.openMonthPicker(
                      rows,
                      scope,
                      picked -> {
                        activity.selectedMonth = picked;
                        rebuild[0].run();
                      }));

          // 1. Scope Selector (All | Palm | Kun)
          int scopeAccent = isIncMode ? 0xff0f8a5f : 0xff006b5b;
          int scopeTrack = isIncMode ? 0xffc6ebd9 : 0xffcdeee4;
          if (!scope.isEmpty() && !isIncMode) {
            int mIdx = members.indexOf(scope);
            if (mIdx >= 0) {
              scopeAccent = AppTheme.RING_COLORS[mIdx % AppTheme.RING_COLORS.length];
              scopeTrack = (scopeAccent & 0x00ffffff) | 0x33000000;
            }
          }
          if (members.size() >= 2) {
            LinearLayout segWrap = activity.ui.row();
            segWrap.setPadding(
                activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
            activity.ui.style(segWrap, 0xffe6f1ec, 18, 0);
            List<String> scopeOpts = new ArrayList<>();
            scopeOpts.add("");
            scopeOpts.addAll(members);
            boolean useEqual = scopeOpts.size() <= 3;
            for (int i = 0; i < scopeOpts.size(); i++) {
              String opt = scopeOpts.get(i);
              boolean on = opt.equals(scope);
              int activeBg =
                  opt.isEmpty()
                      ? 0xff006b5b
                      : AppTheme.RING_COLORS[(i - 1) % AppTheme.RING_COLORS.length];
              TextView seg = new TextView(activity);
              seg.setText(opt.isEmpty() ? t("ทั้งหมด", "All") : opt);
              seg.setTextSize(13);
              seg.setGravity(Gravity.CENTER);
              seg.setSingleLine();
              seg.setPadding(
                  activity.ui.dp(12), activity.ui.dp(8), activity.ui.dp(12), activity.ui.dp(8));
              seg.setTextColor(on ? 0xffffffff : 0xff3b4b45);
              seg.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              activity.ui.style(seg, on ? activeBg : 0x00000000, 14, 0);
              seg.setOnClickListener(
                  v -> {
                    scopeRef[0] = opt;
                    rebuild[0].run();
                  });
              LinearLayout.LayoutParams sLp =
                  useEqual
                      ? new LinearLayout.LayoutParams(0, -2, 1)
                      : new LinearLayout.LayoutParams(-2, -2);
              sLp.setMargins(activity.ui.dp(2), 0, activity.ui.dp(2), 0);
              segWrap.addView(seg, sLp);
            }
            if (useEqual) {
              LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-1, -2);
              swLp.setMargins(0, 0, 0, activity.ui.dp(8));
              content.addView(segWrap, swLp);
            } else {
              HorizontalScrollView hs = new HorizontalScrollView(activity);
              hs.setHorizontalScrollBarEnabled(false);
              hs.addView(segWrap);
              LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-1, -2);
              swLp.setMargins(0, 0, 0, activity.ui.dp(8));
              content.addView(hs, swLp);
            }
          }

          // 2. Mode Switcher (Cash Flow | Expense | Income)
          LinearLayout modeWrap = activity.ui.row();
          modeWrap.setPadding(
              activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
          activity.ui.style(modeWrap, 0xffffffff, 18, 0xffdfebe6);
          int[] modeCodes = {2, 0, 1};
          String[] modeLabels = {
            t("กระแสเงินสด", "Cash Flow"), t("รายจ่าย", "Expense"), t("รายรับ", "Income")
          };
          for (int i = 0; i < modeCodes.length; i++) {
            int mc = modeCodes[i];
            boolean on = mode == mc;
            TextView mb = new TextView(activity);
            mb.setText(modeLabels[i]);
            mb.setTextSize(12.5f);
            mb.setGravity(Gravity.CENTER);
            mb.setSingleLine();
            mb.setPadding(
                activity.ui.dp(8), activity.ui.dp(7), activity.ui.dp(8), activity.ui.dp(7));
            mb.setTextColor(on ? 0xffffffff : 0xff46534e);
            mb.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            activity.ui.style(mb, on ? (mc == 1 ? 0xff0f8a5f : 0xff006b5b) : 0x00000000, 14, 0);
            mb.setOnClickListener(
                v -> {
                  modeRef[0] = mc;
                  rebuild[0].run();
                });
            modeWrap.addView(mb, new LinearLayout.LayoutParams(0, -2, 1));
          }
          LinearLayout.LayoutParams mwLp = new LinearLayout.LayoutParams(-1, -2);
          mwLp.setMargins(0, 0, 0, activity.ui.dp(10));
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
            boolean inPeriod = Main.MONTH_ALL.equals(curM) || ym.equals(curM);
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
                    if (cKey.isEmpty()) cKey = Main.FILTER_NONE;
                    catAmounts.put(cKey, catAmounts.getOrDefault(cKey, 0L) + part);
                    catCounts.put(cKey, catCounts.getOrDefault(cKey, 0) + 1);
                    String mKey = r.optString("payment_method").trim();
                    if (mKey.isEmpty()) mKey = Main.FILTER_NONE;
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
                    if (cKey.isEmpty()) cKey = Main.FILTER_NONE;
                    catAmounts.put(cKey, catAmounts.getOrDefault(cKey, 0L) + part);
                    catCounts.put(cKey, catCounts.getOrDefault(cKey, 0) + 1);
                    String mKey = r.optString("payment_method").trim();
                    if (mKey.isEmpty()) mKey = Main.FILTER_NONE;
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
          if (!Main.MONTH_ALL.equals(curM)) {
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
            LinearLayout cfCard = activity.ui.col();
            activity.ui.style(cfCard, 0xffffffff, 24, 0xffe3ece8);
            LinearLayout cfTop = activity.ui.row();
            TextView cfLbl = new TextView(activity);
            cfLbl.setText(
                scope.isEmpty()
                    ? t("เงินเหลือเก็บ • ", "Net savings • ") + activity.fmt.monthLabel(curM)
                    : t("เงินเหลือเก็บของ ", "Net savings • ")
                        + scope
                        + " • "
                        + activity.fmt.monthLabel(curM));
            cfLbl.setTextSize(12.5f);
            cfLbl.setTextColor(0xff55635d);
            cfLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            cfTop.addView(cfLbl, new LinearLayout.LayoutParams(0, -2, 1));
            if (incScopeTotal > 0) {
              activity.ui.badge(
                  cfTop,
                  netVal >= 0
                      ? t("ออมได้ " + saveRate + "%", "Saved " + saveRate + "%")
                      : t("เกินรายรับ", "Deficit"),
                  netVal >= 0 ? 0xffe6f5ee : 0xfffff0ec,
                  netVal >= 0 ? 0xff0f8a5f : 0xffc63d24);
            }
            cfCard.addView(cfTop, -1, -2);

            TextView cfBig = new TextView(activity);
            cfBig.setText(
                (netVal > 0 ? "+" : (netVal < 0 ? "-" : "")) + activity.fmt.baht(Math.abs(netVal)));
            cfBig.setTextSize(28);
            cfBig.setTextColor(netVal >= 0 ? 0xff006b5b : 0xffc63d24);
            cfBig.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            cfBig.setPadding(0, activity.ui.dp(4), 0, activity.ui.dp(10));
            cfCard.addView(cfBig, -1, -2);

            LinearLayout cfBoxes = activity.ui.row();
            LinearLayout incBox = activity.ui.col();
            incBox.setPadding(
                activity.ui.dp(12), activity.ui.dp(10), activity.ui.dp(12), activity.ui.dp(10));
            activity.ui.style(incBox, 0xffedf8f3, 16, 0);
            incBox.setOnClickListener(
                v -> {
                  modeRef[0] = 1;
                  rebuild[0].run();
                });
            TextView ibLbl = activity.ui.line(incBox, t("รายรับ", "Income"), 12);
            ibLbl.setTextColor(0xff3f5e53);
            TextView ibVal = activity.ui.line(incBox, "+" + activity.fmt.baht(incScopeTotal), 15);
            ibVal.setTextColor(0xff0f8a5f);
            ibVal.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(0, -2, 1);
            ibLp.setMargins(0, 0, activity.ui.dp(5), 0);
            cfBoxes.addView(incBox, ibLp);

            LinearLayout expBox = activity.ui.col();
            expBox.setPadding(
                activity.ui.dp(12), activity.ui.dp(10), activity.ui.dp(12), activity.ui.dp(10));
            activity.ui.style(expBox, 0xfff4f7f6, 16, 0);
            expBox.setOnClickListener(
                v -> {
                  modeRef[0] = 0;
                  rebuild[0].run();
                });
            TextView ebLbl =
                activity.ui.line(
                    expBox,
                    scope.isEmpty()
                        ? t("รายจ่าย", "Expense")
                        : t("รายจ่าย (หลังหาร)", "Expense (share)"),
                    12);
            ebLbl.setTextColor(0xff4b5a55);
            TextView ebVal = activity.ui.line(expBox, activity.fmt.baht(expScopeTotal), 15);
            ebVal.setTextColor(0xff141d1a);
            ebVal.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            LinearLayout.LayoutParams ebLp = new LinearLayout.LayoutParams(0, -2, 1);
            ebLp.setMargins(activity.ui.dp(5), 0, 0, 0);
            cfBoxes.addView(expBox, ebLp);
            cfCard.addView(cfBoxes, -1, -2);
            LinearLayout.LayoutParams cfLp = new LinearLayout.LayoutParams(-1, -2);
            cfLp.setMargins(0, 0, 0, activity.ui.dp(12));
            content.addView(cfCard, cfLp);

            // 6-Month Paired Income vs Expense Bar Chart
            LinearLayout pairCard = activity.ui.col();
            activity.ui.style(pairCard, 0xffffffff, 24, 0xffe3ece8);
            LinearLayout pHdr = activity.ui.row();
            TextView pTitle = new TextView(activity);
            pTitle.setText(t("รายรับ vs รายจ่าย 6 เดือน", "Income vs Expense (6 mo)"));
            pTitle.setTextSize(14);
            pTitle.setTextColor(0xff141d1a);
            pTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            pHdr.addView(pTitle, new LinearLayout.LayoutParams(0, -2, 1));
            activity.ui.badge(pHdr, t("รับ", "In"), 0xffe6f5ee, 0xff0f8a5f);
            activity.ui.badge(pHdr, t("จ่าย", "Out"), 0xffe8efed, 0xff1f3b34);
            pairCard.addView(pHdr, -1, -2);

            long maxPair = 1;
            for (String ym : sixYms) {
              long iv = monthIncTotals.getOrDefault(ym, 0L);
              long ev = monthExpTotals.getOrDefault(ym, 0L);
              if (iv > maxPair) maxPair = iv;
              if (ev > maxPair) maxPair = ev;
            }
            LinearLayout pairBars = activity.ui.row();
            pairBars.setGravity(Gravity.BOTTOM);
            pairBars.setPadding(0, activity.ui.dp(12), 0, activity.ui.dp(2));
            for (String ym : sixYms) {
              long iv = monthIncTotals.getOrDefault(ym, 0L);
              long ev = monthExpTotals.getOrDefault(ym, 0L);
              boolean sel = ym.equals(curM);
              int ih =
                  iv <= 0
                      ? activity.ui.dp(4)
                      : Math.max(
                          activity.ui.dp(10),
                          (int) Math.round(activity.ui.dp(82) * (iv / (double) maxPair)));
              int eh =
                  ev <= 0
                      ? activity.ui.dp(4)
                      : Math.max(
                          activity.ui.dp(10),
                          (int) Math.round(activity.ui.dp(82) * (ev / (double) maxPair)));

              LinearLayout mCol = new LinearLayout(activity);
              mCol.setOrientation(LinearLayout.VERTICAL);
              mCol.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);

              LinearLayout duo = activity.ui.row();
              duo.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
              View bIn = new View(activity);
              activity.ui.style(bIn, sel ? 0xff0f8a5f : 0xff8dd1b5, 6, 0);
              LinearLayout.LayoutParams biLp =
                  new LinearLayout.LayoutParams(activity.ui.dp(13), ih);
              biLp.setMargins(0, 0, activity.ui.dp(3), 0);
              duo.addView(bIn, biLp);

              View bOut = new View(activity);
              activity.ui.style(bOut, sel ? 0xff1f3b34 : 0xffb4c5bf, 6, 0);
              duo.addView(bOut, new LinearLayout.LayoutParams(activity.ui.dp(13), eh));

              mCol.addView(duo, -2, -2);
              TextView mTv = new TextView(activity);
              mTv.setText(activity.fmt.monthShortLabel(ym));
              mTv.setTextSize(12);
              mTv.setPadding(0, activity.ui.dp(6), 0, 0);
              mTv.setTextColor(sel ? 0xff006b5b : 0xff55635d);
              mTv.setTypeface(Typeface.DEFAULT, sel ? Typeface.BOLD : Typeface.NORMAL);
              mCol.addView(mTv, -2, -2);
              mCol.setOnClickListener(
                  v -> {
                    activity.selectedMonth = ym;
                    rebuild[0].run();
                  });
              pairBars.addView(mCol, new LinearLayout.LayoutParams(0, activity.ui.dp(116), 1));
            }
            pairCard.addView(pairBars, -1, -2);
            activity.ui.muted(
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
            TextView notice = new TextView(activity);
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
            notice.setPadding(
                activity.ui.dp(14), activity.ui.dp(9), activity.ui.dp(14), activity.ui.dp(9));
            activity.ui.style(notice, isIncMode ? 0xffe6f5ee : 0xffefe8fb, 16, 0);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-1, -2);
            nLp.setMargins(0, 0, 0, activity.ui.dp(10));
            content.addView(notice, nLp);
          }

          // CARD A: Total + MoM + 6-Month Bar Chart
          LinearLayout cardA = activity.ui.col();
          activity.ui.style(cardA, 0xffffffff, 24, 0xffe3ece8);
          LinearLayout aTop = activity.ui.row();
          LinearLayout aLeft = new LinearLayout(activity);
          aLeft.setOrientation(LinearLayout.VERTICAL);
          TextView aLbl = new TextView(activity);
          aLbl.setText(
              isIncMode
                  ? (scope.isEmpty()
                      ? t("รายรับรวม • ", "Total income • ") + activity.fmt.monthLabel(curM)
                      : t("รายรับ ", "Income ") + scope + " • " + activity.fmt.monthLabel(curM))
                  : (scope.isEmpty()
                      ? t("ยอดรวม • ", "Total • ") + activity.fmt.monthLabel(curM)
                      : t("รายจ่าย ", "") + scope + " • " + activity.fmt.monthLabel(curM)));
          aLbl.setTextSize(12.5f);
          aLbl.setTextColor(0xff55635d);
          aLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          aLeft.addView(aLbl, -2, -2);
          TextView aTot = new TextView(activity);
          aTot.setText((isIncMode ? "+" : "") + activity.fmt.baht(scopeTotal));
          aTot.setTextSize(26);
          aTot.setTextColor(isIncMode ? 0xff0f8a5f : 0xff141d1a);
          aTot.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          aLeft.addView(aTot, -2, -2);
          aTop.addView(aLeft, new LinearLayout.LayoutParams(0, -2, 1));

          String momSubTxt;
          if (!Main.MONTH_ALL.equals(curM)) {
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
                activity.ui.badge(
                    aTop,
                    (up ? "▲ +" : "▼ ") + String.format(Locale.US, "%.1f%%", pct),
                    good ? 0xffe6f4ef : 0xfffff0ec,
                    good ? 0xff006b5b : 0xffc63d24);
                momSubTxt =
                    up
                        ? t(
                            "เพิ่ม "
                                + activity.fmt.baht(Math.abs(diff))
                                + " จาก "
                                + activity.fmt.monthShortLabel(prevYmStr),
                            "+"
                                + activity.fmt.baht(Math.abs(diff))
                                + " vs "
                                + activity.fmt.monthShortLabel(prevYmStr))
                        : t(
                            "ลด "
                                + activity.fmt.baht(Math.abs(diff))
                                + " จาก "
                                + activity.fmt.monthShortLabel(prevYmStr),
                            "-"
                                + activity.fmt.baht(Math.abs(diff))
                                + " vs "
                                + activity.fmt.monthShortLabel(prevYmStr));
              } else {
                activity.ui.badge(aTop, t("เดือนแรก", "First"), 0xffe6f4ef, 0xff006b5b);
                momSubTxt = t("ยังไม่มีข้อมูลเดือนก่อนหน้า", "No prior month data");
              }
            } else {
              momSubTxt = "";
            }
          } else {
            int mCnt = Math.max(1, allMonths.size());
            activity.ui.badge(
                aTop, t("รวม " + mCnt + " เดือน", mCnt + " months"), 0xffe6f4ef, 0xff006b5b);
            momSubTxt =
                t(
                    "เฉลี่ย " + activity.fmt.baht(scopeTotal / mCnt) + " / เดือน",
                    "Avg " + activity.fmt.baht(scopeTotal / mCnt) + " / mo");
          }
          cardA.addView(aTop, -1, -2);
          if (!momSubTxt.isEmpty()) activity.ui.muted(cardA, momSubTxt, 12.5f);

          // Divider + 6-Month Bar Chart
          View divA = new View(activity);
          divA.setBackgroundColor(0xffedf3f0);
          LinearLayout.LayoutParams dLp =
              new LinearLayout.LayoutParams(-1, Math.max(1, activity.ui.dp(1)));
          dLp.setMargins(0, activity.ui.dp(10), 0, activity.ui.dp(10));
          cardA.addView(divA, dLp);

          LinearLayout trendHdr = activity.ui.row();
          TextView trendTitle = new TextView(activity);
          trendTitle.setText(t("ย้อนหลัง 6 เดือน", "Last 6 months"));
          trendTitle.setTextSize(12.5f);
          trendTitle.setTextColor(0xff46534e);
          trendTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          trendHdr.addView(trendTitle, new LinearLayout.LayoutParams(0, -2, 1));
          TextView trendHint = new TextView(activity);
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
          LinearLayout barsRow = activity.ui.row();
          barsRow.setGravity(Gravity.BOTTOM);
          barsRow.setPadding(0, activity.ui.dp(10), 0, activity.ui.dp(2));
          for (String ym : sixYms) {
            long val = monthScopeTotals.getOrDefault(ym, 0L);
            boolean sel = ym.equals(curM);
            int barH =
                val <= 0
                    ? activity.ui.dp(6)
                    : Math.max(
                        activity.ui.dp(12),
                        (int) Math.round(activity.ui.dp(74) * (val / (double) maxSix)));
            LinearLayout colBar = new LinearLayout(activity);
            colBar.setOrientation(LinearLayout.VERTICAL);
            colBar.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            TextView topVal = new TextView(activity);
            topVal.setText(val > 0 ? activity.fmt.shortAmount(val) : "0");
            topVal.setTextSize(11);
            topVal.setSingleLine();
            topVal.setTextColor(sel ? scopeAccent : 0xff6b7b75);
            topVal.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            colBar.addView(topVal, -2, -2);
            View bar = new View(activity);
            activity.ui.style(bar, sel ? scopeAccent : scopeTrack, 9, 0);
            LinearLayout.LayoutParams barLp =
                new LinearLayout.LayoutParams(activity.ui.dp(28), barH);
            barLp.setMargins(0, activity.ui.dp(4), 0, activity.ui.dp(5));
            colBar.addView(bar, barLp);
            TextView mTv = new TextView(activity);
            mTv.setText(activity.fmt.monthShortLabel(ym));
            mTv.setTextSize(12);
            mTv.setTextColor(sel ? scopeAccent : 0xff55635d);
            mTv.setTypeface(Typeface.DEFAULT, sel ? Typeface.BOLD : Typeface.NORMAL);
            colBar.addView(mTv, -2, -2);
            colBar.setOnClickListener(
                v -> {
                  activity.selectedMonth = ym;
                  rebuild[0].run();
                });
            barsRow.addView(colBar, new LinearLayout.LayoutParams(0, activity.ui.dp(122), 1));
          }
          cardA.addView(barsRow, -1, -2);
          LinearLayout.LayoutParams cALp = new LinearLayout.LayoutParams(-1, -2);
          cALp.setMargins(0, 0, 0, activity.ui.dp(12));
          content.addView(cardA, cALp);

          // CARD B: Category Horizontal Bar Chart
          LinearLayout cardB = activity.ui.col();
          activity.ui.style(cardB, 0xffffffff, 24, 0xffe3ece8);
          List<Map.Entry<String, Long>> sortedCats = new ArrayList<>(catAmounts.entrySet());
          sortedCats.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
          LinearLayout bHdr = activity.ui.row();
          LinearLayout bTitles = new LinearLayout(activity);
          bTitles.setOrientation(LinearLayout.VERTICAL);
          TextView bTitle = new TextView(activity);
          bTitle.setText(
              isIncMode
                  ? t("รายรับตามหมวดหมู่", "Income by category")
                  : t("ตามหมวดหมู่", "By category"));
          bTitle.setTextSize(15.5f);
          bTitle.setTextColor(0xff141d1a);
          bTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          bTitles.addView(bTitle, -2, -2);
          TextView bSub = new TextView(activity);
          bSub.setText(t("แตะเพื่อดูรายการ", "Tap to filter"));
          bSub.setTextSize(12);
          bSub.setTextColor(0xff55635d);
          bTitles.addView(bSub, -2, -2);
          bHdr.addView(bTitles, new LinearLayout.LayoutParams(0, -2, 1));
          activity.ui.badge(bHdr, sortedCats.size() + t(" หมวด", " items"), 0xffe6f4ef, 0xff006b5b);
          cardB.addView(bHdr, -1, -2);

          if (sortedCats.isEmpty()) {
            activity.ui.muted(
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
              int cCol = AppTheme.CAT_PALETTE[i % AppTheme.CAT_PALETTE.length];
              String cDisplay = Main.FILTER_NONE.equals(cKey) ? t("ไม่ระบุ", "None") : cKey;

              LinearLayout rowBox = new LinearLayout(activity);
              rowBox.setOrientation(LinearLayout.VERTICAL);
              rowBox.setPadding(
                  activity.ui.dp(4), activity.ui.dp(7), activity.ui.dp(4), activity.ui.dp(7));
              LinearLayout info = activity.ui.row();
              View dot = new View(activity);
              activity.ui.style(dot, cCol, 6, 0);
              LinearLayout.LayoutParams dotLp =
                  new LinearLayout.LayoutParams(activity.ui.dp(9), activity.ui.dp(9));
              dotLp.setMargins(0, 0, activity.ui.dp(7), 0);
              info.addView(dot, dotLp);
              TextView nameTv = new TextView(activity);
              nameTv.setText(cDisplay + "  " + cCnt);
              nameTv.setTextSize(13);
              nameTv.setTextColor(0xff141d1a);
              nameTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              info.addView(nameTv, new LinearLayout.LayoutParams(0, -2, 1));
              TextView valTv = new TextView(activity);
              valTv.setText((isIncMode ? "+" : "") + activity.fmt.baht(cVal));
              valTv.setTextSize(13);
              valTv.setTextColor(isIncMode ? 0xff0f8a5f : 0xff141d1a);
              valTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              info.addView(valTv, -2, -2);
              TextView pctTv = new TextView(activity);
              pctTv.setText(pct + "%");
              pctTv.setTextSize(11.5f);
              pctTv.setTextColor(0xff46534e);
              pctTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              pctTv.setPadding(
                  activity.ui.dp(7), activity.ui.dp(2), activity.ui.dp(7), activity.ui.dp(2));
              activity.ui.style(pctTv, 0xffeef5f2, 12, 0);
              LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-2, -2);
              pLp.setMargins(activity.ui.dp(6), 0, 0, 0);
              info.addView(pctTv, pLp);
              rowBox.addView(info, -1, -2);

              LinearLayout track = new LinearLayout(activity);
              track.setOrientation(LinearLayout.HORIZONTAL);
              track.setWeightSum(100f);
              activity.ui.style(track, 0xffedf4f1, 6, 0);
              View fill = new View(activity);
              activity.ui.style(fill, cCol, 6, 0);
              track.addView(fill, new LinearLayout.LayoutParams(0, activity.ui.dp(9), wPct));
              if (wPct < 100f)
                track.addView(
                    new View(activity),
                    new LinearLayout.LayoutParams(0, activity.ui.dp(9), 100f - wPct));
              LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(-1, activity.ui.dp(9));
              trLp.setMargins(0, activity.ui.dp(6), 0, 0);
              rowBox.addView(track, trLp);

              rowBox.setOnClickListener(
                  v ->
                      activity.transactions.openFilteredEntries(
                          curM, cKey, "", scope, activeTypeStr, refreshKeepScroll));
              cardB.addView(rowBox, -1, -2);
            }
          }
          LinearLayout.LayoutParams cBLp = new LinearLayout.LayoutParams(-1, -2);
          cBLp.setMargins(0, 0, 0, activity.ui.dp(12));
          content.addView(cardB, cBLp);

          // CARD C: Payment Method / Channel Breakdown
          LinearLayout cardC = activity.ui.col();
          activity.ui.style(cardC, 0xffffffff, 24, 0xffe3ece8);
          List<Map.Entry<String, Long>> sortedPay = new ArrayList<>(methodAmounts.entrySet());
          sortedPay.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
          LinearLayout cHdr = activity.ui.row();
          LinearLayout cTitles = new LinearLayout(activity);
          cTitles.setOrientation(LinearLayout.VERTICAL);
          TextView cTitle = new TextView(activity);
          cTitle.setText(
              isIncMode ? t("ตามช่องทางรับเงิน", "By channel") : t("ตามวิธีจ่าย", "By payment"));
          cTitle.setTextSize(15.5f);
          cTitle.setTextColor(0xff141d1a);
          cTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          cTitles.addView(cTitle, -2, -2);
          TextView cSub = new TextView(activity);
          cSub.setText(t("แตะเพื่อดูรายการ", "Tap to filter"));
          cSub.setTextSize(12);
          cSub.setTextColor(0xff55635d);
          cTitles.addView(cSub, -2, -2);
          cHdr.addView(cTitles, new LinearLayout.LayoutParams(0, -2, 1));
          activity.ui.badge(
              cHdr, totalMatchedCount + t(" รายการ", " entries"), 0xffefe8fb, 0xff6246b0);
          cardC.addView(cHdr, -1, -2);

          if (sortedPay.isEmpty()) {
            activity.ui.muted(
                cardC,
                isIncMode
                    ? t("ยังไม่มีรายรับในช่วงนี้", "No income in this period")
                    : t("ยังไม่มีรายจ่ายในช่วงนี้", "No expenses in this period"),
                13);
          } else {
            LinearLayout stacked = new LinearLayout(activity);
            stacked.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < sortedPay.size(); i++) {
              String mKey = sortedPay.get(i).getKey();
              long mVal = sortedPay.get(i).getValue();
              float segW = scopeTotal > 0 ? Math.max(4f, (float) (mVal * 100.0 / scopeTotal)) : 1f;
              View seg = new View(activity);
              GradientDrawable gd = new GradientDrawable();
              gd.setColor(activity.fmt.methodColor(mKey));
              float r = activity.ui.dp(6);
              if (sortedPay.size() == 1) gd.setCornerRadius(r);
              else if (i == 0) gd.setCornerRadii(new float[] {r, r, 0, 0, 0, 0, r, r});
              else if (i == sortedPay.size() - 1)
                gd.setCornerRadii(new float[] {0, 0, r, r, r, r, 0, 0});
              seg.setBackground(gd);
              LinearLayout.LayoutParams segLp =
                  new LinearLayout.LayoutParams(0, activity.ui.dp(11), segW);
              if (i > 0) segLp.setMargins(activity.ui.dp(2), 0, 0, 0);
              stacked.addView(seg, segLp);
            }
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(-1, activity.ui.dp(11));
            stLp.setMargins(0, activity.ui.dp(10), 0, activity.ui.dp(10));
            cardC.addView(stacked, stLp);

            for (Map.Entry<String, Long> entry : sortedPay) {
              String mKey = entry.getKey();
              long mVal = entry.getValue();
              int mCnt = methodCounts.getOrDefault(mKey, 0);
              int pct = scopeTotal > 0 ? (int) Math.round(mVal * 100.0 / scopeTotal) : 0;
              String mDisp =
                  Main.FILTER_NONE.equals(mKey) ? t("ไม่ระบุ", "None") : methodLabel(mKey);

              LinearLayout pmRow = activity.ui.row();
              pmRow.setPadding(
                  activity.ui.dp(10), activity.ui.dp(9), activity.ui.dp(12), activity.ui.dp(9));
              activity.ui.style(pmRow, 0xfff7faf8, 16, 0);
              TextView ico = new TextView(activity);
              ico.setText(activity.fmt.methodIcon(mKey));
              ico.setTextSize(15);
              ico.setGravity(Gravity.CENTER);
              activity.ui.style(ico, activity.fmt.methodBg(mKey), 12, 0);
              LinearLayout.LayoutParams icoLp =
                  new LinearLayout.LayoutParams(activity.ui.dp(34), activity.ui.dp(34));
              icoLp.setMargins(0, 0, activity.ui.dp(10), 0);
              pmRow.addView(ico, icoLp);

              LinearLayout pmMid = new LinearLayout(activity);
              pmMid.setOrientation(LinearLayout.VERTICAL);
              TextView pmName = new TextView(activity);
              pmName.setText(mDisp);
              pmName.setTextSize(13);
              pmName.setTextColor(0xff141d1a);
              pmName.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              pmMid.addView(pmName, -2, -2);
              TextView pmSub = new TextView(activity);
              pmSub.setText(mCnt + t(" รายการ • ", " entries • ") + pct + "%");
              pmSub.setTextSize(12);
              pmSub.setTextColor(0xff6b7b75);
              pmMid.addView(pmSub, -2, -2);
              pmRow.addView(pmMid, new LinearLayout.LayoutParams(0, -2, 1));

              TextView pmAmt = new TextView(activity);
              pmAmt.setText((isIncMode ? "+" : "") + activity.fmt.baht(mVal));
              pmAmt.setTextSize(14);
              pmAmt.setTextColor(isIncMode ? 0xff0f8a5f : 0xff141d1a);
              pmAmt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              pmRow.addView(pmAmt, -2, -2);

              pmRow.setOnClickListener(
                  v ->
                      activity.transactions.openFilteredEntries(
                          curM, "", mKey, scope, activeTypeStr, refreshKeepScroll));
              LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(-1, -2);
              prLp.setMargins(0, activity.ui.dp(3), 0, activity.ui.dp(3));
              cardC.addView(pmRow, prLp);
            }
          }
          content.addView(cardC, -1, -2);
        };

    rebuild[0].run();
    dlg.setOnDismissListener(d -> activity.render());
    dlg.setContentView(root);
    dlg.show();
  }
}
