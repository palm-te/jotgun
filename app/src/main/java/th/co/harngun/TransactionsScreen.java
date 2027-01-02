package th.co.harngun;

import static th.co.harngun.I18n.bankLabel;
import static th.co.harngun.I18n.methodLabel;
import static th.co.harngun.I18n.t;
import static th.co.harngun.Rules.cents;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class TransactionsScreen {
  private final Main activity;

  TransactionsScreen(Main activity) {
    this.activity = activity;
  }

  List<JSONObject> loadRows() {
    List<JSONObject> out = new ArrayList<>();
    try {
      out.addAll(new LedgerRepository(activity.p).visible());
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

    String titleText =
        !catFilter.isEmpty()
            ? (Main.FILTER_NONE.equals(catFilter) ? t("ไม่ระบุหมวด", "No category") : catFilter)
            : (Main.FILTER_NONE.equals(methodFilter)
                ? (isInc ? t("ไม่ระบุช่องทาง", "No channel") : t("ไม่ระบุวิธีจ่าย", "No method"))
                : methodLabel(methodFilter));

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
    hTitle.setText(titleText);
    hTitle.setTextSize(17);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(activity);
    hSub.setTextSize(12);
    hSub.setTextColor(0xff55635d);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));

    TextView totalBadge =
        activity.ui.badge(
            topBar, "", isInc ? 0xffe6f5ee : 0xffe6f4ef, isInc ? 0xff0f8a5f : 0xff006b5b);
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(activity);
    LinearLayout listBody = new LinearLayout(activity);
    listBody.setOrientation(LinearLayout.VERTICAL);
    listBody.setPadding(
        activity.ui.dp(14), activity.ui.dp(4), activity.ui.dp(14), activity.ui.dp(20));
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
            if (!Main.MONTH_ALL.equals(month) && !r.optString("date").startsWith(month)) continue;
            if (!catFilter.isEmpty()) {
              String cv = r.optString("category").trim();
              if (Main.FILTER_NONE.equals(catFilter) ? !cv.isEmpty() : !catFilter.equals(cv))
                continue;
            }
            if (!methodFilter.isEmpty()) {
              String mv = r.optString("payment_method").trim();
              if (Main.FILTER_NONE.equals(methodFilter) ? !mv.isEmpty() : !methodFilter.equals(mv))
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
          subParts.add(activity.fmt.monthLabel(month));
          if (scope != null && !scope.isEmpty()) subParts.add(scope);
          subParts.add(matched.size() + t(" รายการ", " entries"));
          hSub.setText(String.join(" • ", subParts));
          totalBadge.setText((isInc ? "+" : "") + activity.fmt.baht(totalShare));

          if (matched.isEmpty()) {
            LinearLayout empty = activity.ui.sheetCard(listBody);
            TextView emptyTv =
                activity.ui.muted(
                    empty, t("ไม่มีรายการในกลุ่มนี้แล้ว", "No entries left here"), 13.5f);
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
            boolean showSplitSub =
                !isInc && scope != null && !scope.isEmpty() && shareAmt != fullAmt;

            LinearLayout c = activity.ui.sheetCard(listBody);
            LinearLayout top = activity.ui.row();
            TextView desc = new TextView(activity);
            desc.setText(r.optString("description"));
            desc.setTextSize(15.5f);
            desc.setTextColor(0xff141d1a);
            desc.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            top.addView(desc, new LinearLayout.LayoutParams(0, -2, 1));

            LinearLayout amtCol = new LinearLayout(activity);
            amtCol.setOrientation(LinearLayout.VERTICAL);
            amtCol.setGravity(Gravity.END);
            TextView amt = new TextView(activity);
            amt.setText((isInc ? "+" : "") + activity.fmt.baht(shareAmt));
            amt.setTextSize(15.5f);
            amt.setTextColor(isInc ? 0xff0f8a5f : 0xff141d1a);
            amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            amtCol.addView(amt, -2, -2);
            if (showSplitSub) {
              TextView fullTv = new TextView(activity);
              fullTv.setText(
                  t("จาก " + activity.fmt.baht(fullAmt), "of " + activity.fmt.baht(fullAmt)));
              fullTv.setTextSize(11.5f);
              fullTv.setTextColor(0xff6b7b75);
              amtCol.addView(fullTv, -2, -2);
            }
            top.addView(amtCol, -2, -2);
            c.addView(top, -1, -2);

            LinearLayout metaRow = activity.ui.row();
            metaRow.setPadding(0, activity.ui.dp(5), 0, activity.ui.dp(2));
            String catName = r.optString("category");
            if (!catName.isEmpty())
              activity.ui.badge(
                  metaRow,
                  catName,
                  isInc ? 0xffe6f5ee : 0xffe6f4ef,
                  isInc ? 0xff0f8a5f : 0xff006b5b);
            TextView subMeta = new TextView(activity);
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
                        + activity.fmt.describe(r)));
            subMeta.setTextSize(12.5f);
            subMeta.setTextColor(0xff55635d);
            metaRow.addView(subMeta, new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(metaRow, -1, -2);

            activity.ui.muted(
                c,
                r.optString("source")
                    + (r.optString("payment_method").isEmpty()
                        ? ""
                        : " • " + methodLabel(r.optString("payment_method")))
                    + (r.optString("bank").isEmpty() ? "" : " • " + bankLabel(r.optString("bank")))
                    + (activity.p.contains("out-" + id) && activity.p.contains("url")
                        ? t(" • รอซิงก์", " • Pending sync")
                        : ""),
                12);

            if (!activity.p.getBoolean("conflict-" + id, false)
                && !(activity.p.contains("out-" + id) && activity.p.contains("url"))) {
              c.setOnClickListener(
                  v ->
                      activity.editor.edit(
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

  void show(List<JSONObject> rows, JSONArray cache) throws Exception {
    HorizontalScrollView filterScroll = new HorizontalScrollView(activity);
    filterScroll.setHorizontalScrollBarEnabled(false);
    LinearLayout filters = activity.ui.row();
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
      boolean active = activity.entryFilter == idx;
      int actBg = filterColors[idx];
      activity.ui.chipButton(
          filters,
          filterLabels[i],
          active ? actBg : 0xffffffff,
          active ? 0xffffffff : 0xff3f4d47,
          () -> {
            activity.entryFilter = idx;
            activity.conflictOnly = false;
            activity.entryLimit = 100;
            activity.render();
          });
    }
    activity.ui.chipButton(
        filters, t("รีเฟรช", "Refresh"), 0xffcdeee4, 0xff005144, activity.sheets::sync);
    filterScroll.addView(filters);
    LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-1, -2);
    fLp.setMargins(0, 0, 0, activity.ui.dp(10));
    activity.body.addView(filterScroll, fLp);

    boolean hasDrill =
        !activity.entryMonthFilter.isEmpty()
            || !activity.entryCategoryFilter.isEmpty()
            || !activity.entryMethodFilter.isEmpty()
            || !activity.entryMemberFilter.isEmpty();
    if (hasDrill) {
      List<String> parts = new ArrayList<>();
      if (!activity.entryCategoryFilter.isEmpty())
        parts.add(
            Main.FILTER_NONE.equals(activity.entryCategoryFilter)
                ? t("ไม่ระบุหมวด", "No category")
                : activity.entryCategoryFilter);
      if (!activity.entryMethodFilter.isEmpty())
        parts.add(
            Main.FILTER_NONE.equals(activity.entryMethodFilter)
                ? t("ไม่ระบุวิธีจ่าย", "No method")
                : methodLabel(activity.entryMethodFilter));
      if (!activity.entryMonthFilter.isEmpty())
        parts.add(activity.fmt.monthLabel(activity.entryMonthFilter));
      if (!activity.entryMemberFilter.isEmpty()) parts.add(activity.entryMemberFilter);
      LinearLayout banner = activity.ui.row();
      banner.setPadding(
          activity.ui.dp(14), activity.ui.dp(10), activity.ui.dp(10), activity.ui.dp(10));
      activity.ui.style(banner, 0xff005144, 18, 0);
      TextView bTxt = new TextView(activity);
      bTxt.setText(t("กรอง: ", "Filter: ") + String.join(" • ", parts));
      bTxt.setTextSize(12.5f);
      bTxt.setTextColor(0xffffffff);
      bTxt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      banner.addView(bTxt, new LinearLayout.LayoutParams(0, -2, 1));
      TextView clearBtn = new TextView(activity);
      clearBtn.setText("✕");
      clearBtn.setTextSize(14);
      clearBtn.setTextColor(0xffffffff);
      clearBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      clearBtn.setPadding(
          activity.ui.dp(10), activity.ui.dp(3), activity.ui.dp(10), activity.ui.dp(3));
      activity.ui.style(clearBtn, 0x33ffffff, 14, 0);
      clearBtn.setOnClickListener(
          v -> {
            activity.entryMonthFilter = "";
            activity.entryCategoryFilter = "";
            activity.entryMethodFilter = "";
            activity.entryMemberFilter = "";
            activity.entryFilter = 0;
            activity.entryLimit = 100;
            activity.render();
          });
      banner.addView(clearBtn, -2, -2);
      LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, -2);
      bLp.setMargins(0, 0, 0, activity.ui.dp(10));
      activity.body.addView(banner, bLp);
    }

    if (activity.conflictOnly)
      activity.ui.subtleButton(
          activity.body,
          t("แสดงทั้งหมด", "Show all"),
          () -> {
            activity.conflictOnly = false;
            activity.render();
          });
    List<JSONObject> filtered = new ArrayList<>();
    for (JSONObject r : rows) {
      if (activity.conflictOnly && !activity.p.getBoolean("conflict-" + r.optString("id"), false))
        continue;
      String type = r.optString("type");
      if (activity.entryFilter == 1 && !"expense".equals(type)) continue;
      if (activity.entryFilter == 2 && !"income".equals(type)) continue;
      if (activity.entryFilter == 3 && !"settlement".equals(type)) continue;
      if (activity.entryFilter == 4 && !"transfer".equals(type)) continue;
      if (hasDrill && "void".equals(r.optString("status"))) continue;
      if (!activity.entryMonthFilter.isEmpty()
          && !r.optString("date").startsWith(activity.entryMonthFilter)) continue;
      if (!activity.entryCategoryFilter.isEmpty()) {
        String catVal = r.optString("category").trim();
        if (Main.FILTER_NONE.equals(activity.entryCategoryFilter)
            ? !catVal.isEmpty()
            : !activity.entryCategoryFilter.equals(catVal)) continue;
      }
      if (!activity.entryMethodFilter.isEmpty()) {
        String pmVal = r.optString("payment_method").trim();
        if (Main.FILTER_NONE.equals(activity.entryMethodFilter)
            ? !pmVal.isEmpty()
            : !activity.entryMethodFilter.equals(pmVal)) continue;
      }
      if (!activity.entryMemberFilter.isEmpty()
          && !Group.splitMembers(r.optString("split")).contains(activity.entryMemberFilter))
        continue;
      filtered.add(r);
    }
    if (filtered.isEmpty()) {
      LinearLayout empty = activity.ui.card();
      TextView emptyTv =
          activity.ui.muted(empty, t("ไม่พบรายการที่ตรงกับตัวกรอง", "No matching entries"), 13.5f);
      emptyTv.setGravity(Gravity.CENTER);
    }
    int shown = Math.min(activity.entryLimit, filtered.size());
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
          isInc ? 0xff0f8a5f : (isSettle ? 0xffb85d00 : (isTrans ? 0xff3b5ccc : 0xffc63d32));
      int typeBg =
          isInc ? 0xffe5f7ef : (isSettle ? 0xfffff2df : (isTrans ? 0xffeceffe : 0xfffdeceb));
      String amtSign = isInc ? "+" : ((!isSettle && !isTrans) ? "-" : "");

      LinearLayout c = activity.ui.card();
      LinearLayout outer = new LinearLayout(activity);
      outer.setOrientation(LinearLayout.HORIZONTAL);
      outer.setGravity(Gravity.TOP);

      // Leading 38dp M3 Tonal Icon Container
      TextView leadIcon = new TextView(activity);
      leadIcon.setText(typeIcon);
      leadIcon.setTextSize(17);
      leadIcon.setTextColor(typeFg);
      leadIcon.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      leadIcon.setGravity(Gravity.CENTER);
      activity.ui.style(leadIcon, typeBg, 14, 0);
      LinearLayout.LayoutParams liLp =
          new LinearLayout.LayoutParams(activity.ui.dp(38), activity.ui.dp(38));
      liLp.setMargins(0, activity.ui.dp(2), activity.ui.dp(11), 0);
      outer.addView(leadIcon, liLp);

      LinearLayout rightCol = new LinearLayout(activity);
      rightCol.setOrientation(LinearLayout.VERTICAL);

      LinearLayout top = activity.ui.row();
      TextView desc = new TextView(activity);
      desc.setText(r.optString("description"));
      desc.setTextSize(15);
      desc.setTextColor(0xff141d1a);
      desc.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      desc.setSingleLine();
      desc.setEllipsize(android.text.TextUtils.TruncateAt.END);
      top.addView(desc, new LinearLayout.LayoutParams(0, -2, 1));
      TextView amt = new TextView(activity);
      amt.setText(amtSign + activity.fmt.baht(cents(r.getString("amount"))));
      amt.setTextSize(15);
      amt.setTextColor(typeFg);
      amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      amt.setPadding(activity.ui.dp(8), 0, 0, 0);
      top.addView(amt, -2, -2);
      rightCol.addView(top, -1, -2);

      LinearLayout metaRow = activity.ui.row();
      metaRow.setPadding(0, activity.ui.dp(4), 0, activity.ui.dp(2));
      String catName = r.optString("category");
      if (isInc)
        activity.ui.badge(
            metaRow,
            catName.isEmpty() ? t("รายรับ", "Income") : t("รายรับ • ", "Income • ") + catName,
            typeBg,
            typeFg);
      else if (opening) activity.ui.badge(metaRow, t("ยอดยกมา", "Opening balance"), typeBg, typeFg);
      else if (isSettle) activity.ui.badge(metaRow, t("คืนเงิน", "Settle"), typeBg, typeFg);
      else if (isTrans) activity.ui.badge(metaRow, t("โอนเอง", "Transfer"), typeBg, typeFg);
      else
        activity.ui.badge(
            metaRow, catName.isEmpty() ? t("รายจ่าย", "Expense") : catName, typeBg, typeFg);
      if (Recurring.isRecurringRecordId(r.optString("id"))) {
        boolean isFuture = r.optString("date").compareTo(LocalDate.now().toString()) > 0;
        activity.ui.badge(
            metaRow,
            isFuture ? t("↻ ล่วงหน้า", "↻ Upcoming") : t("↻ ประจำ", "↻ Recurring"),
            isFuture ? 0xffe6f4ef : 0xffedf4f1,
            isFuture ? 0xff006b5b : 0xff46534e);
      }
      TextView subMeta = new TextView(activity);
      subMeta.setText(
          isInc
              ? (r.optString("date") + " • " + t("เข้าบัญชี ", "To ") + r.optString("paid_by"))
              : (r.optString("date")
                  + " • "
                  + r.optString("paid_by")
                  + t(" จ่าย • ", " paid • ")
                  + activity.fmt.describe(r)));
      subMeta.setTextSize(12);
      subMeta.setTextColor(0xff55635d);
      subMeta.setSingleLine();
      subMeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
      metaRow.addView(subMeta, new LinearLayout.LayoutParams(0, -2, 1));
      rightCol.addView(metaRow, -1, -2);

      activity.ui.muted(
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
      if (activity.p.getBoolean("conflict-" + id, false)) {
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
        activity.ui.muted(c, t("ข้อมูลในชีต • ", "Sheet • ") + sheetInfo, 13);
        activity.ui.pillButton(
            c,
            t("ข้อมูลขัดแย้ง • ตรวจ", "Conflict • Review"),
            0xfffde8e8,
            0xffb42318,
            () ->
                new AlertDialog.Builder(activity)
                    .setMessage(
                        t(
                            "เก็บสำเนาในตั้งค่าและใช้ข้อมูลล่าสุดจากชีต?",
                            "Keep a copy in Settings and use the latest Sheet data?"))
                    .setPositiveButton(
                        t("ใช้ชีต", "Use Sheet"),
                        (d, i) -> {
                          activity
                              .p
                              .edit()
                              .putString("held-out-" + id, r.toString())
                              .remove("out-" + id)
                              .remove("conflict-" + id)
                              .apply();
                          activity.render();
                        })
                    .setNegativeButton(t("ยกเลิก", "Cancel"), null)
                    .show());
      } else if (activity.p.contains("out-" + id) && activity.p.contains("url"))
        activity.ui.muted(c, t("รอซิงก์", "Pending sync"), 12);
      else c.setOnClickListener(v -> activity.editor.edit(r));
    }
    if (shown < filtered.size()) {
      activity.ui.tonalButton(
          activity.body,
          t(
              "ดูเพิ่ม (" + (filtered.size() - shown) + ")",
              "Load more (" + (filtered.size() - shown) + ")"),
          () -> {
            activity.entryLimit += 100;
            activity.render();
          });
    }
  }
}
