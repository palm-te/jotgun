package th.co.harngun;

import static th.co.harngun.I18n.t;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reusable 4-mode split editor: Equal | Exact Baht | Percent (%) | Items + Shared (SC/VAT). Outputs
 * either equal comma-separated names ("Palm,Kun") or cent-exact canonical custom splits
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

  private final Main activity;

  SplitController(
      Main activity,
      LinearLayout container,
      List<String> initialRoster,
      long initialTotalCents,
      String initialSplit,
      java.util.function.LongSupplier totalSupplier) {
    this.activity = activity;
    this.totalSupplier = totalSupplier;

    LinearLayout hdr = activity.ui.row();
    hdr.setPadding(activity.ui.dp(4), activity.ui.dp(2), activity.ui.dp(4), activity.ui.dp(4));
    TextView lbl = new TextView(activity);
    lbl.setText(t("ใครหารบ้าง", "Split with"));
    lbl.setTextSize(12.5f);
    lbl.setTextColor(0xff46534e);
    lbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    hdr.addView(lbl, new LinearLayout.LayoutParams(0, -2, 1));
    this.badgeView = activity.ui.badge(hdr, "", 0xffe6f4ef, 0xff006b5b);
    container.addView(hdr, -1, -2);

    this.memberChips = new FlowLayout(activity);
    container.addView(memberChips, -1, -2);

    this.modeChips = new FlowLayout(activity);
    modeChips.setPadding(0, activity.ui.dp(4), 0, activity.ui.dp(2));
    container.addView(modeChips, -1, -2);

    this.customBox = new LinearLayout(activity);
    customBox.setOrientation(LinearLayout.VERTICAL);
    LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(-1, -2);
    cbLp.setMargins(0, activity.ui.dp(4), 0, activity.ui.dp(2));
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
      activity.ui.m3Chip(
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
        activity.ui.m3Chip(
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
    customBox.setPadding(
        activity.ui.dp(10), activity.ui.dp(8), activity.ui.dp(10), activity.ui.dp(8));
    activity.ui.style(customBox, 0xfff5faf8, 14, 0xffd7e7e0);

    if (mode == MODE_SHARED) {
      sharedInfoView = new TextView(activity);
      sharedInfoView.setTextSize(12);
      sharedInfoView.setTextColor(0xff005144);
      sharedInfoView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      sharedInfoView.setPadding(activity.ui.dp(2), 0, activity.ui.dp(2), activity.ui.dp(4));
      customBox.addView(sharedInfoView, -1, -2);

      FlowLayout shToggle = new FlowLayout(activity);
      shToggle.setPadding(0, 0, 0, activity.ui.dp(4));
      activity.ui.m3Chip(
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
      activity.ui.m3Chip(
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

      TextView hint = new TextView(activity);
      hint.setText(
          t(
              "ใส่ยอดของแต่ละคน ส่วนต่างที่เหลือระบบจะบวกเพิ่มให้ครบยอดบิลอัตโนมัติ",
              "Enter each person's subtotal; remaining SC/VAT or shared items are added"
                  + " automatically."));
      hint.setTextSize(11);
      hint.setTextColor(0xff55635d);
      hint.setPadding(activity.ui.dp(2), 0, activity.ui.dp(2), activity.ui.dp(6));
      customBox.addView(hint, -1, -2);
    }

    Map<String, String> store =
        mode == MODE_EXACT ? exactInputs : (mode == MODE_PERCENT ? pctInputs : itemInputs);

    for (String mId : sel) {
      LinearLayout r = activity.ui.row();
      r.setPadding(activity.ui.dp(2), activity.ui.dp(4), activity.ui.dp(2), activity.ui.dp(4));

      TextView nameTv = new TextView(activity);
      nameTv.setText(mId);
      nameTv.setTextSize(13.5f);
      nameTv.setTextColor(0xff141d1a);
      nameTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      r.addView(nameTv, new LinearLayout.LayoutParams(0, -2, 1));

      if (mode == MODE_PERCENT || mode == MODE_SHARED) {
        TextView pv = new TextView(activity);
        pv.setTextSize(12);
        pv.setTextColor(0xff006b5b);
        pv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        pv.setPadding(activity.ui.dp(4), 0, activity.ui.dp(8), 0);
        r.addView(pv, -2, -2);
        livePreviews.put(mId, pv);
      }

      EditText et = new EditText(activity);
      et.setInputType(
          android.text.InputType.TYPE_CLASS_NUMBER
              | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
      et.setText(store.getOrDefault(mId, ""));
      et.setHint(mode == MODE_PERCENT ? "0" : "0.00");
      et.setTextSize(14);
      et.setTextColor(0xff141d1a);
      et.setGravity(Gravity.END);
      et.setSingleLine();
      et.setPadding(activity.ui.dp(10), activity.ui.dp(6), activity.ui.dp(10), activity.ui.dp(6));
      activity.ui.style(et, 0xffffffff, 10, 0xffc6d7d0);
      int fieldW = mode == MODE_PERCENT ? activity.ui.dp(74) : activity.ui.dp(104);
      r.addView(et, new LinearLayout.LayoutParams(fieldW, -2));

      TextView unit = new TextView(activity);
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
    activity.ui.style(badgeView, bg, 12, 0);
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
                      "หาร " + n + " คน • คนละ " + activity.fmt.baht(tot / n),
                      "Split " + n + " • " + activity.fmt.baht(tot / n) + " each")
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
        setBadge(
            t("✓ ครบ " + activity.fmt.baht(tot), "✓ Full " + activity.fmt.baht(tot)),
            0xffe6f4ef,
            0xff006b5b);
      } else if (sum < tot) {
        setBadge(
            t("ขาด " + activity.fmt.baht(tot - sum), "Left " + activity.fmt.baht(tot - sum)),
            0xfffff3e0,
            0xffb25000);
      } else {
        setBadge(
            t("เกิน " + activity.fmt.baht(sum - tot), "Over " + activity.fmt.baht(sum - tot)),
            0xfffdecea,
            0xffba1a1a);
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
        if (pv != null) pv.setText(calc != null ? "→ " + activity.fmt.baht(calc[i]) : "");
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
      long[] calc =
          (!bad && tot > 0 && pSum <= tot)
              ? Group.splitByItemsAndShared(tot, pers, sharedProportional)
              : null;
      for (int i = 0; i < n; i++) {
        TextView pv = livePreviews.get(sel.get(i));
        if (pv != null) pv.setText(calc != null ? "→ " + activity.fmt.baht(calc[i]) : "");
      }
      if (sharedInfoView != null) {
        if (tot <= 0) {
          sharedInfoView.setText(t("กรอกยอดรวมด้านบนก่อน", "Enter total amount above first"));
        } else if (shared >= 0) {
          sharedInfoView.setText(
              t(
                  "ส่วนกลาง / SC+VAT: " + activity.fmt.baht(shared),
                  "Shared / SC+VAT: " + activity.fmt.baht(shared)));
        } else {
          sharedInfoView.setText(
              t(
                  "⚠ ยอดส่วนตัวเกินยอดรวม " + activity.fmt.baht(-shared),
                  "⚠ Subtotals exceed total by " + activity.fmt.baht(-shared)));
        }
      }
      if (bad || tot <= 0) {
        setBadge(t("แยกของ+ส่วนกลาง", "Items+Shared"), 0xffe8f1ed, 0xff46534e);
      } else if (shared >= 0) {
        setBadge(
            t("ส่วนกลาง " + activity.fmt.baht(shared), "Shared " + activity.fmt.baht(shared)),
            0xffe6f4ef,
            0xff006b5b);
      } else {
        setBadge(
            t("เกิน " + activity.fmt.baht(-shared), "Over " + activity.fmt.baht(-shared)),
            0xfffdecea,
            0xffba1a1a);
      }
    }
  }

  /**
   * Builds the canonical split string ("Palm,Kun" or "Palm=300.00,Kun=200.00"), or returns "" and
   * sets errOut[0] to a localized validation message.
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
                    + activity.fmt.baht(sum)
                    + ") ต้องเท่ากับยอดรวม ("
                    + activity.fmt.baht(totalCents)
                    + ")",
                "Sum of shares ("
                    + activity.fmt.baht(sum)
                    + ") must equal total ("
                    + activity.fmt.baht(totalCents)
                    + ")");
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
        errOut[0] = t("ยอดของ " + sel.get(i) + " ไม่ถูกต้อง", "Invalid subtotal for " + sel.get(i));
        return "";
      }
      pers[i] = c;
      pSum += c;
    }
    if (pSum > totalCents) {
      errOut[0] =
          t(
              "ยอดส่วนตัวรวม ("
                  + activity.fmt.baht(pSum)
                  + ") เกินยอดบิล ("
                  + activity.fmt.baht(totalCents)
                  + ")",
              "Personal subtotals ("
                  + activity.fmt.baht(pSum)
                  + ") exceed total ("
                  + activity.fmt.baht(totalCents)
                  + ")");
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
