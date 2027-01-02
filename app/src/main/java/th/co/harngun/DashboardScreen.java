package th.co.harngun;

import static th.co.harngun.I18n.t;
import static th.co.harngun.Rules.cents;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

final class DashboardScreen {
  private final Main activity;

  DashboardScreen(Main activity) {
    this.activity = activity;
  }

  void show(
      List<JSONObject> rows,
      List<JSONObject> inbox,
      List<Recurring.DueItem> dueConfirm,
      int pdfPendingTotal,
      int pending,
      boolean groupMode)
      throws Exception {
    String[] roster = activity.members.names();
    String curM = activity.fmt.activeMonth();
    String meName = activity.members.member();
    boolean multiMember = roster.length > 1;
    String activeScope = (!multiMember || !activity.overviewGroupScope) ? meName : "";
    String prevYmStr = "";
    if (!Main.MONTH_ALL.equals(curM)) {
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
      boolean inPeriod = Main.MONTH_ALL.equals(curM) || ym.equals(curM);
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
        if (cKey.isEmpty()) cKey = Main.FILTER_NONE;
        catAmounts.put(cKey, catAmounts.getOrDefault(cKey, 0L) + part);
      } else if (!prevYmStr.isEmpty() && ym.equals(prevYmStr)) {
        prevScopeExpTotal += part;
      }
    }

    List<Map.Entry<String, Long>> sortedCats = new ArrayList<>(catAmounts.entrySet());
    sortedCats.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));

    LinearLayout hero = activity.ui.card();
    LinearLayout heroTop = activity.ui.row();
    TextView heroTitle = new TextView(activity);
    String nowYm = YearMonth.now().toString();
    heroTitle.setText(
        activeScope.isEmpty()
            ? t("รายจ่ายรวมกลุ่ม", "Group expenses")
            : t("รายจ่ายของ " + activeScope, activeScope + "'s expenses"));
    heroTitle.setTextSize(15.5f);
    heroTitle.setTextColor(0xff141d1a);
    heroTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    heroTop.addView(heroTitle, new LinearLayout.LayoutParams(0, -2, 1));

    // Clean ‹ 2027-01 › month pill (tap center to open month picker; tap ‹ / › or swipe chart to
    // step months)
    String oldestYm = nowYm;
    for (JSONObject r : rows) {
      String d = r.optString("date");
      if (d.length() >= 7) {
        String ym = d.substring(0, 7);
        if (ym.compareTo(oldestYm) < 0) oldestYm = ym;
      }
    }
    String finalOldestYm = oldestYm;
    boolean canPrevMonth = Main.MONTH_ALL.equals(curM) || curM.compareTo(finalOldestYm) > 0;
    boolean canNextMonth = !Main.MONTH_ALL.equals(curM) && curM.compareTo(nowYm) < 0;
    java.util.function.IntPredicate stepOverviewMonth =
        delta -> {
          if (delta < 0) {
            if (Main.MONTH_ALL.equals(curM)) {
              activity.selectedMonth = nowYm;
            } else {
              if (curM.compareTo(finalOldestYm) <= 0) {
                activity.ui.toast(
                    t("ถึงเดือนเก่าสุดที่มีข้อมูลแล้ว", "Reached earliest month with data"));
                return false;
              }
              try {
                activity.selectedMonth = YearMonth.parse(curM).minusMonths(1).toString();
              } catch (Exception ignored) {
                return false;
              }
            }
            activity.monthSwipeAnimDir = -1;
            activity.render();
            return true;
          } else if (delta > 0) {
            if (Main.MONTH_ALL.equals(curM) || curM.compareTo(nowYm) >= 0) {
              activity.ui.toast(t("อยู่เดือนปัจจุบันแล้ว", "Already at current month"));
              return false;
            }
            try {
              String nxt = YearMonth.parse(curM).plusMonths(1).toString();
              activity.selectedMonth = nxt.compareTo(nowYm) > 0 ? nowYm : nxt;
            } catch (Exception ignored) {
              return false;
            }
            activity.monthSwipeAnimDir = 1;
            activity.render();
            return true;
          }
          return false;
        };

    LinearLayout monthPill = activity.ui.row();
    monthPill.setPadding(
        activity.ui.dp(4), activity.ui.dp(2), activity.ui.dp(4), activity.ui.dp(2));
    activity.ui.style(monthPill, 0xffe6f4ef, 18, 0);

    TextView prevArrow = new TextView(activity);
    prevArrow.setText("‹");
    prevArrow.setTextSize(16);
    prevArrow.setTextColor(canPrevMonth ? 0xff005144 : 0xff9cb5ac);
    prevArrow.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    prevArrow.setGravity(Gravity.CENTER);
    prevArrow.setPadding(
        activity.ui.dp(8), activity.ui.dp(2), activity.ui.dp(6), activity.ui.dp(2));
    prevArrow.setOnClickListener(
        v -> {
          v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
          stepOverviewMonth.test(-1);
        });
    monthPill.addView(prevArrow, -2, -2);

    TextView monthCenter = new TextView(activity);
    monthCenter.setText(Main.MONTH_ALL.equals(curM) ? t("ทั้งหมด", "All") : curM);
    monthCenter.setTextSize(12);
    monthCenter.setTextColor(0xff006b5b);
    monthCenter.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    monthCenter.setPadding(
        activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
    monthCenter.setOnClickListener(
        v ->
            activity.months.openMonthPicker(
                rows,
                activeScope,
                picked -> {
                  activity.selectedMonth = picked;
                  activity.render();
                }));
    monthPill.addView(monthCenter, -2, -2);

    TextView nextArrow = new TextView(activity);
    nextArrow.setText("›");
    nextArrow.setTextSize(16);
    nextArrow.setTextColor(canNextMonth ? 0xff005144 : 0xff9cb5ac);
    nextArrow.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    nextArrow.setGravity(Gravity.CENTER);
    nextArrow.setPadding(
        activity.ui.dp(6), activity.ui.dp(2), activity.ui.dp(8), activity.ui.dp(2));
    nextArrow.setOnClickListener(
        v -> {
          v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
          stepOverviewMonth.test(1);
        });
    monthPill.addView(nextArrow, -2, -2);
    heroTop.addView(monthPill, -2, -2);
    hero.addView(heroTop, -1, -2);

    // Scope toggle ([Me | Group]) + MoM delta badge
    boolean hasMom = !Main.MONTH_ALL.equals(curM) && prevScopeExpTotal > 0;
    int momPct =
        hasMom
            ? (int) Math.round(((scopeExpTotal - prevScopeExpTotal) * 100.0) / prevScopeExpTotal)
            : 0;
    boolean momUp = hasMom && scopeExpTotal > prevScopeExpTotal;
    String momShort =
        hasMom
            ? (momUp ? "▲ " + momPct + "%" : "▼ " + Math.abs(momPct) + "%")
            : (Main.MONTH_ALL.equals(curM) ? t("ทุกเดือน", "All time") : "");
    int momSubColor = hasMom ? (momUp ? 0xffc63d32 : 0xff0f8a5f) : 0xff5c6b66;

    if (multiMember || hasMom) {
      LinearLayout scopeBar = activity.ui.row();
      LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(-1, -2);
      sbLp.setMargins(0, activity.ui.dp(8), 0, activity.ui.dp(2));
      if (multiMember) {
        LinearLayout scopeSeg = activity.ui.row();
        scopeSeg.setPadding(
            activity.ui.dp(2), activity.ui.dp(2), activity.ui.dp(2), activity.ui.dp(2));
        activity.ui.style(scopeSeg, 0xfff3f7f5, 16, 0xffe0eae6);

        TextView meBtn = new TextView(activity);
        meBtn.setText(meName);
        meBtn.setTextSize(11.5f);
        meBtn.setPadding(
            activity.ui.dp(11), activity.ui.dp(4), activity.ui.dp(11), activity.ui.dp(4));
        meBtn.setTypeface(
            Typeface.DEFAULT, !activity.overviewGroupScope ? Typeface.BOLD : Typeface.NORMAL);
        meBtn.setTextColor(!activity.overviewGroupScope ? 0xffffffff : 0xff55635d);
        activity.ui.style(meBtn, !activity.overviewGroupScope ? 0xff006b5b : 0x00000000, 14, 0);
        meBtn.setOnClickListener(
            v -> {
              if (activity.overviewGroupScope) {
                activity.overviewGroupScope = false;
                activity.render();
              }
            });
        scopeSeg.addView(meBtn, -2, -2);

        TextView grpBtn = new TextView(activity);
        grpBtn.setText(t("กลุ่ม", "Group"));
        grpBtn.setTextSize(11.5f);
        grpBtn.setPadding(
            activity.ui.dp(11), activity.ui.dp(4), activity.ui.dp(11), activity.ui.dp(4));
        grpBtn.setTypeface(
            Typeface.DEFAULT, activity.overviewGroupScope ? Typeface.BOLD : Typeface.NORMAL);
        grpBtn.setTextColor(activity.overviewGroupScope ? 0xffffffff : 0xff55635d);
        activity.ui.style(grpBtn, activity.overviewGroupScope ? 0xff006b5b : 0x00000000, 14, 0);
        grpBtn.setOnClickListener(
            v -> {
              if (!activity.overviewGroupScope) {
                activity.overviewGroupScope = true;
                activity.render();
              }
            });
        scopeSeg.addView(grpBtn, -2, -2);
        scopeBar.addView(scopeSeg, -2, -2);
      }
      scopeBar.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));
      if (hasMom) {
        activity.ui.badge(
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
        sliceCols[i] = AppTheme.BOTANICAL_RING[i];
        slotKeys[i] = k;
        slotLabels[i] = Main.FILTER_NONE.equals(k) ? t("ไม่ระบุ", "None") : k;
      }
    } else {
      for (int i = 0; i < 3; i++) {
        String k = sortedCats.get(i).getKey();
        sliceVals[i] = sortedCats.get(i).getValue();
        sliceCols[i] = AppTheme.BOTANICAL_RING[i];
        slotKeys[i] = k;
        slotLabels[i] = Main.FILTER_NONE.equals(k) ? t("ไม่ระบุ", "None") : k;
      }
      long restSum = 0;
      for (int i = 3; i < catCount; i++) restSum += sortedCats.get(i).getValue();
      sliceVals[3] = restSum;
      sliceCols[3] = AppTheme.BOTANICAL_RING[4];
      slotKeys[3] = "";
      slotLabels[3] = t("อื่นๆ (+" + (catCount - 3) + ")", "Other (+" + (catCount - 3) + ")");
    }

    // Compact Side-by-Side Body: Rounded Botanical Donut (Left) + Top Category List (Right)
    SwipeLinearLayout chartRow =
        new SwipeLinearLayout(
            activity,
            stepOverviewMonth,
            () -> activity.analytics.openExpenseAnalytics(rows, activeScope, 0));
    LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(-1, -2);
    crLp.setMargins(0, activity.ui.dp(10), 0, activity.ui.dp(4));

    String compactCenterAmt =
        (scopeExpTotal % 100 == 0 || scopeExpTotal >= 100000)
            ? "฿" + String.format(Locale.US, "%,d", Math.round(scopeExpTotal / 100.0))
            : activity.fmt.baht(scopeExpTotal);
    DonutRingView ring =
        new DonutRingView(
            activity, sliceVals, sliceCols, compactCenterAmt, momShort, momSubColor, true);
    LinearLayout.LayoutParams ringLp =
        new LinearLayout.LayoutParams(activity.ui.dp(124), activity.ui.dp(124));
    ringLp.setMargins(0, 0, activity.ui.dp(14), 0);
    chartRow.addView(ring, ringLp);

    LinearLayout catCol = new LinearLayout(activity);
    catCol.setOrientation(LinearLayout.VERTICAL);
    if (shownSlots == 0) {
      TextView emptyTv = new TextView(activity);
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
                : activity.fmt.baht(sliceVals[i]);

        LinearLayout cRow = activity.ui.row();
        cRow.setPadding(activity.ui.dp(2), activity.ui.dp(5), activity.ui.dp(2), activity.ui.dp(5));
        cRow.setOnClickListener(
            v -> {
              if (isOtherSlot) {
                activity.analytics.openExpenseAnalytics(rows, activeScope, 0);
              } else {
                activity.transactions.openFilteredEntries(
                    curM, slotKey, "", activeScope, "expense", activity::render);
              }
            });
        View dot = new View(activity);
        activity.ui.style(dot, sliceCols[i], 6, 0);
        LinearLayout.LayoutParams dotLp =
            new LinearLayout.LayoutParams(activity.ui.dp(8), activity.ui.dp(8));
        dotLp.setMargins(0, 0, activity.ui.dp(7), 0);
        cRow.addView(dot, dotLp);

        TextView nm = new TextView(activity);
        nm.setText(slotLabels[i]);
        nm.setTextSize(12.5f);
        nm.setTextColor(0xff141d1a);
        nm.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        cRow.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));

        TextView valTv = new TextView(activity);
        valTv.setText(shortAmt);
        valTv.setTextSize(12.5f);
        valTv.setTextColor(0xff141d1a);
        valTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        valTv.setPadding(activity.ui.dp(6), 0, 0, 0);
        cRow.addView(valTv, -2, -2);

        TextView pctTv = new TextView(activity);
        pctTv.setText(pct + "%");
        pctTv.setTextSize(11);
        pctTv.setTextColor(0xff6b7b75);
        pctTv.setPadding(activity.ui.dp(4), 0, 0, 0);
        cRow.addView(pctTv, -2, -2);

        catCol.addView(cRow, -1, -2);
      }
    }
    chartRow.addView(catCol, new LinearLayout.LayoutParams(0, -2, 1));

    if (activity.monthSwipeAnimDir != 0) {
      chartRow.setTranslationX(
          activity.monthSwipeAnimDir > 0 ? activity.ui.dp(28) : -activity.ui.dp(28));
      chartRow.setAlpha(0.35f);
      chartRow.animate().translationX(0f).alpha(1f).setDuration(190).start();
      activity.monthSwipeAnimDir = 0;
    }
    hero.addView(chartRow, crLp);

    // Clean footer row: scope hint (left) + "รายละเอียด →" CTA (right)
    View footDiv = new View(activity);
    footDiv.setBackgroundColor(0xffedf3f0);
    LinearLayout.LayoutParams fdLp =
        new LinearLayout.LayoutParams(-1, Math.max(1, activity.ui.dp(1)));
    fdLp.setMargins(0, activity.ui.dp(8), 0, activity.ui.dp(8));
    hero.addView(footDiv, fdLp);

    LinearLayout footRow = activity.ui.row();
    TextView scopeHint = new TextView(activity);
    scopeHint.setText(
        activeScope.isEmpty()
            ? t("รวมทุกคนในกลุ่ม • ปัดซ้าย-ขวาเปลี่ยนเดือน", "Whole group • Swipe to change month")
            : t(
                "เฉพาะส่วนที่ฉันรับผิดชอบ • ปัดเปลี่ยนเดือน",
                "Your share • Swipe to change month"));
    scopeHint.setTextSize(11.5f);
    scopeHint.setTextColor(0xff6b7b75);
    scopeHint.setSingleLine(true);
    scopeHint.setEllipsize(android.text.TextUtils.TruncateAt.END);
    footRow.addView(scopeHint, new LinearLayout.LayoutParams(0, -2, 1));

    TextView detailLink = new TextView(activity);
    detailLink.setText(t("รายละเอียด →", "Details →"));
    detailLink.setTextSize(12.5f);
    detailLink.setTextColor(0xff006b5b);
    detailLink.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    detailLink.setPadding(activity.ui.dp(8), activity.ui.dp(2), 0, activity.ui.dp(2));
    detailLink.setOnClickListener(
        v -> activity.analytics.openExpenseAnalytics(rows, activeScope, 0));
    footRow.addView(detailLink, -2, -2);
    hero.addView(footRow, -1, -2);

    // Auto-hide Compact 3-Column Cash Flow Strip (visible whenever active scope has income)
    if (scopeIncome > 0) {
      View cfDiv = new View(activity);
      cfDiv.setBackgroundColor(0xffedf3f0);
      LinearLayout.LayoutParams cdLp =
          new LinearLayout.LayoutParams(-1, Math.max(1, activity.ui.dp(1)));
      cdLp.setMargins(0, activity.ui.dp(8), 0, activity.ui.dp(10));
      hero.addView(cfDiv, cdLp);

      long netFlow = scopeIncome - scopeExpTotal;
      int savePct = (int) Math.round(netFlow * 100.0 / scopeIncome);
      LinearLayout cfStrip = activity.ui.row();

      LinearLayout cIn = new LinearLayout(activity);
      cIn.setOrientation(LinearLayout.VERTICAL);
      cIn.setGravity(Gravity.CENTER);
      cIn.setPadding(activity.ui.dp(6), activity.ui.dp(8), activity.ui.dp(6), activity.ui.dp(8));
      activity.ui.style(cIn, 0xffedf8f3, 14, 0);
      cIn.setOnClickListener(v -> activity.analytics.openExpenseAnalytics(rows, activeScope, 1));
      TextView cInL = activity.ui.line(cIn, t("รายรับ", "Income"), 11.5f);
      cInL.setTextColor(0xff3f5e53);
      cInL.setGravity(Gravity.CENTER);
      TextView cInV = activity.ui.line(cIn, "+" + activity.fmt.baht(scopeIncome), 12.5f);
      cInV.setTextColor(0xff0f8a5f);
      cInV.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      cInV.setSingleLine();
      cInV.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(0, -2, 1);
      inLp.setMargins(0, 0, activity.ui.dp(4), 0);
      cfStrip.addView(cIn, inLp);

      LinearLayout cOut = new LinearLayout(activity);
      cOut.setOrientation(LinearLayout.VERTICAL);
      cOut.setGravity(Gravity.CENTER);
      cOut.setPadding(activity.ui.dp(6), activity.ui.dp(8), activity.ui.dp(6), activity.ui.dp(8));
      activity.ui.style(cOut, 0xfff4f7f6, 14, 0);
      cOut.setOnClickListener(v -> activity.analytics.openExpenseAnalytics(rows, activeScope, 0));
      TextView cOutL = activity.ui.line(cOut, t("รายจ่าย", "Expense"), 11.5f);
      cOutL.setTextColor(0xff4b5a55);
      cOutL.setGravity(Gravity.CENTER);
      TextView cOutV = activity.ui.line(cOut, activity.fmt.baht(scopeExpTotal), 12.5f);
      cOutV.setTextColor(0xff141d1a);
      cOutV.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      cOutV.setSingleLine();
      cOutV.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(0, -2, 1);
      outLp.setMargins(activity.ui.dp(2), 0, activity.ui.dp(2), 0);
      cfStrip.addView(cOut, outLp);

      LinearLayout cNet = new LinearLayout(activity);
      cNet.setOrientation(LinearLayout.VERTICAL);
      cNet.setGravity(Gravity.CENTER);
      cNet.setPadding(activity.ui.dp(6), activity.ui.dp(8), activity.ui.dp(6), activity.ui.dp(8));
      activity.ui.style(cNet, netFlow >= 0 ? 0xffe6f4ef : 0xfffff0ec, 14, 0);
      cNet.setOnClickListener(v -> activity.analytics.openExpenseAnalytics(rows, activeScope, 2));
      TextView cNetL =
          activity.ui.line(
              cNet,
              netFlow >= 0
                  ? t("คงเหลือ " + savePct + "%", "Saved " + savePct + "%")
                  : t("เกินรายรับ", "Deficit"),
              11.5f);
      cNetL.setTextColor(netFlow >= 0 ? 0xff005144 : 0xffc63d24);
      cNetL.setGravity(Gravity.CENTER);
      TextView cNetV =
          activity.ui.line(
              cNet,
              (netFlow > 0 ? "+" : (netFlow < 0 ? "-" : "")) + activity.fmt.baht(Math.abs(netFlow)),
              12.5f);
      cNetV.setTextColor(netFlow >= 0 ? 0xff006b5b : 0xffc63d24);
      cNetV.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      cNetV.setSingleLine();
      cNetV.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams netLp = new LinearLayout.LayoutParams(0, -2, 1);
      netLp.setMargins(activity.ui.dp(4), 0, 0, 0);
      cfStrip.addView(cNet, netLp);

      hero.addView(cfStrip, -1, -2);
    }

    // Approach A: Single-row compact Pending Slips banner
    LinearLayout slipBanner = activity.ui.card();
    slipBanner.setOrientation(LinearLayout.HORIZONTAL);
    slipBanner.setGravity(Gravity.CENTER_VERTICAL);
    slipBanner.setPadding(
        activity.ui.dp(14), activity.ui.dp(12), activity.ui.dp(14), activity.ui.dp(12));
    slipBanner.setOnClickListener(
        v -> {
          activity.tab = 1;
          activity.render();
          activity.scroll.scrollTo(0, 0);
        });
    TextView sIco = new TextView(activity);
    sIco.setText("🧾");
    sIco.setTextSize(16);
    sIco.setGravity(Gravity.CENTER);
    activity.ui.style(sIco, 0xffefe8fb, 14, 0);
    LinearLayout.LayoutParams siLp =
        new LinearLayout.LayoutParams(activity.ui.dp(38), activity.ui.dp(38));
    siLp.setMargins(0, 0, activity.ui.dp(10), 0);
    slipBanner.addView(sIco, siLp);
    LinearLayout sMid = new LinearLayout(activity);
    sMid.setOrientation(LinearLayout.VERTICAL);
    TextView sHead = new TextView(activity);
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
    TextView sSub = new TextView(activity);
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
    activity.ui.badge(slipBanner, t("ตรวจสอบ →", "Review →"), 0xffefe8fb, 0xff6246b0);

    // Approach A + 1: Unified "ยอดรอเคลียร์" card with clean tappable rows
    List<long[]> transfers = allTimeGroup.transfers();
    long settleTotal = 0;
    for (long[] tr : transfers) settleTotal += tr[2];
    if (!transfers.isEmpty()) {
      LinearLayout d = activity.ui.card();
      LinearLayout stHdr = activity.ui.row();
      TextView st = new TextView(activity);
      st.setText(t("ยอดรอเคลียร์", "Balances to settle"));
      st.setTextSize(15);
      st.setTextColor(0xff141d1a);
      st.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      stHdr.addView(st, new LinearLayout.LayoutParams(0, -2, 1));
      String badgeTxt =
          transfers.size() == 1
              ? t("1 รายการ", "1 item")
              : t(
                  transfers.size() + " รายการ • " + activity.fmt.baht(settleTotal),
                  transfers.size() + " items • " + activity.fmt.baht(settleTotal));
      activity.ui.badge(stHdr, badgeTxt, 0xfffef1df, 0xffb25e09);
      d.addView(stHdr, -1, -2);
      for (long[] tr : transfers) {
        String fromWho = roster[(int) tr[0]], toWho = roster[(int) tr[1]];
        String trAmt = java.math.BigDecimal.valueOf(tr[2], 2).toPlainString();
        LinearLayout item = activity.ui.row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(
            activity.ui.dp(14), activity.ui.dp(12), activity.ui.dp(12), activity.ui.dp(12));
        activity.ui.style(item, 0xfff4f8f6, 16, 0xffe4eeea);
        item.setOnClickListener(
            v -> {
              try {
                activity.editor.edit(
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
        TextView who = new TextView(activity);
        who.setText(fromWho + " → " + toWho);
        who.setTextSize(14);
        who.setTextColor(0xff141d1a);
        who.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        item.addView(who, new LinearLayout.LayoutParams(0, -2, 1));

        TextView amt = new TextView(activity);
        amt.setText(activity.fmt.baht(tr[2]));
        amt.setTextSize(14.5f);
        amt.setTextColor(0xff006b5b);
        amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        item.addView(amt, -2, -2);

        TextView chev = new TextView(activity);
        chev.setText("›");
        chev.setTextSize(18);
        chev.setTextColor(0xff7b8d87);
        chev.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        chev.setPadding(activity.ui.dp(8), 0, 0, 0);
        item.addView(chev, -2, -2);

        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(-1, -2);
        iLp.setMargins(0, activity.ui.dp(8), 0, activity.ui.dp(2));
        d.addView(item, iLp);
      }
      TextView tapHint = new TextView(activity);
      tapHint.setText(t("แตะรายการเพื่อบันทึกการคืนเงิน", "Tap a row to record settlement"));
      tapHint.setTextSize(11.5f);
      tapHint.setTextColor(0xff6b7b75);
      tapHint.setGravity(Gravity.CENTER);
      tapHint.setPadding(0, activity.ui.dp(6), 0, 0);
      d.addView(tapHint, -1, -2);
      if (pending > 0)
        activity.ui.muted(d, t("รอซิงก์ " + pending + " รายการ", pending + " pending sync"), 12);
    } else {
      LinearLayout settledCard = activity.ui.card();
      LinearLayout okRow = activity.ui.row();
      TextView okIcon = new TextView(activity);
      okIcon.setText("✓");
      okIcon.setTextSize(13);
      okIcon.setTextColor(0xff006b5b);
      okIcon.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      okIcon.setGravity(Gravity.CENTER);
      activity.ui.style(okIcon, 0xffe6f4ef, 14, 0);
      LinearLayout.LayoutParams okLp =
          new LinearLayout.LayoutParams(activity.ui.dp(28), activity.ui.dp(28));
      okLp.setMargins(0, 0, activity.ui.dp(8), 0);
      okRow.addView(okIcon, okLp);
      TextView okLbl = new TextView(activity);
      okLbl.setText(t("โอนคืนครบแล้ว", "All settled"));
      okLbl.setTextSize(14);
      okLbl.setTextColor(0xff141d1a);
      okLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      okRow.addView(okLbl, new LinearLayout.LayoutParams(0, -2, 1));
      TextView okSub = new TextView(activity);
      okSub.setText(
          pending > 0
              ? t("รอซิงก์ " + pending + " รายการ", pending + " pending sync")
              : t("ไม่มียอดค้าง", "No balance due"));
      okSub.setTextSize(12);
      okSub.setTextColor(0xff55635d);
      okRow.addView(okSub, -2, -2);
      settledCard.addView(okRow, -1, -2);
    }
    int maxRows = activity.p.getInt("maxRows", 500);
    if (groupMode
        && activity.p.getBoolean("owner", false)
        && rows.size() >= (int) (maxRows * 0.85)) {
      boolean isHubGrp = !activity.p.getString("hubGroup", "").isEmpty();
      LinearLayout warn = activity.ui.card();
      activity.ui.badge(warn, t("ชีตใกล้เต็ม", "Sheet nearly full"), 0xfffef1df, 0xffb25e09);
      activity.ui.muted(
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
        activity.ui.tonalButton(
            warn, t("ขึ้นชีตใหม่", "New sheet"), activity.backup::rolloverDialog);
      } else {
        activity.ui.tonalButton(
            warn,
            t("อัปเกรดเพื่อขึ้นชีตใหม่", "Upgrade to roll over"),
            activity.members::migrateLegacyDialog);
      }
    }
    // Dual Quick-Add CTA: + Expense | + Income
    LinearLayout addRow = activity.ui.row();
    Button addExpBtn =
        activity.ui.button(
            addRow,
            t("＋ เพิ่มรายจ่าย", "＋ Add expense"),
            () -> activity.editor.edit(new JSONObject()));
    LinearLayout.LayoutParams aeLp = new LinearLayout.LayoutParams(0, -2, 1);
    aeLp.setMargins(0, activity.ui.dp(4), activity.ui.dp(5), activity.ui.dp(4));
    addExpBtn.setLayoutParams(aeLp);
    Button addIncBtn =
        activity.ui.pillButton(
            addRow,
            t("＋ เพิ่มรายรับ", "＋ Add income"),
            0xffe3f5ec,
            0xff0b714e,
            () -> {
              try {
                activity.editor.edit(new JSONObject().put("type", "income"));
              } catch (Exception ignored) {
              }
            });
    LinearLayout.LayoutParams aiLp = new LinearLayout.LayoutParams(0, -2, 1);
    aiLp.setMargins(activity.ui.dp(5), activity.ui.dp(4), 0, activity.ui.dp(4));
    addIncBtn.setLayoutParams(aiLp);
    activity.body.addView(addRow, -1, -2);
  }
}
