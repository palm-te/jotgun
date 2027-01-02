package th.co.harngun;

import static th.co.harngun.I18n.t;
import static th.co.harngun.Rules.cents;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;

final class MonthPicker {
  private final Main activity;

  MonthPicker(Main activity) {
    this.activity = activity;
  }

  void openMonthPicker(
      List<JSONObject> rows, String scope, java.util.function.Consumer<String> onPick) {
    List<String> months = activity.fmt.availableMonths(rows);
    months.add(Main.MONTH_ALL);
    String curM = activity.fmt.activeMonth();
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
      if (cKey.isEmpty()) cKey = Main.FILTER_NONE;
      allTot += part;
      allCats.add(cKey);
      if (!ym.isEmpty()) {
        totals.put(ym, totals.getOrDefault(ym, 0L) + part);
        catSets.computeIfAbsent(ym, k -> new HashSet<>()).add(cKey);
      }
    }
    totals.put(Main.MONTH_ALL, allTot);
    catSets.put(Main.MONTH_ALL, allCats);

    LinearLayout l = activity.ui.col();
    AlertDialog[] dlgRef = {null};
    for (String ym : months) {
      boolean on = ym.equals(curM);
      LinearLayout item = activity.ui.row();
      item.setPadding(
          activity.ui.dp(14), activity.ui.dp(11), activity.ui.dp(14), activity.ui.dp(11));
      activity.ui.style(item, on ? 0xffe6f4ef : 0xfff7faf8, 18, on ? 0xff006b5b : 0xffe3ece8);
      LinearLayout leftCol = new LinearLayout(activity);
      leftCol.setOrientation(LinearLayout.VERTICAL);
      TextView title = new TextView(activity);
      String lbl =
          activity.fmt.monthLabel(ym) + (ym.equals(nowYm) ? t(" • เดือนนี้", " • Now") : "");
      title.setText(lbl);
      title.setTextSize(14.5f);
      title.setTextColor(on ? 0xff005144 : 0xff141d1a);
      title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      leftCol.addView(title, -2, -2);
      TextView sub = new TextView(activity);
      int cCnt = catSets.containsKey(ym) ? catSets.get(ym).size() : 0;
      sub.setText(
          Main.MONTH_ALL.equals(ym)
              ? t("รวมทุกเดือน", "All months combined")
              : cCnt + t(" หมวด", " categories"));
      sub.setTextSize(12);
      sub.setTextColor(0xff55635d);
      leftCol.addView(sub, -2, -2);
      item.addView(leftCol, new LinearLayout.LayoutParams(0, -2, 1));

      TextView amtTv = new TextView(activity);
      amtTv.setText(activity.fmt.baht(totals.getOrDefault(ym, 0L)) + (on ? "  ✓" : ""));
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
      lp.setMargins(0, activity.ui.dp(3), 0, activity.ui.dp(5));
      l.addView(item, lp);
    }
    ScrollView sv = new ScrollView(activity);
    sv.addView(l);
    dlgRef[0] =
        new AlertDialog.Builder(activity)
            .setTitle(t("เลือกเดือน", "Select month"))
            .setView(sv)
            .setNegativeButton(t("ปิด", "Close"), null)
            .show();
  }
}
