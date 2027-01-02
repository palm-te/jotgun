package th.co.harngun;

import static th.co.harngun.I18n.t;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import org.json.JSONObject;

final class DisplayFormats {
  private final Main activity;

  DisplayFormats(Main activity) {
    this.activity = activity;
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

  String baht(long n) {
    return String.format(Locale.US, "฿%,.2f", java.math.BigDecimal.valueOf(n, 2));
  }

  String activeMonth() {
    return activity.selectedMonth.isEmpty() ? YearMonth.now().toString() : activity.selectedMonth;
  }

  static final String[] MONTHS_TH = {
    "ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.",
    "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค."
  };
  static final String[] MONTHS_EN = {
    "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
  };

  String monthLabel(String ym) {
    if (Main.MONTH_ALL.equals(ym)) return t("ทั้งหมด", "All time");
    try {
      YearMonth parsed = YearMonth.parse(ym);
      int idx = parsed.getMonthValue() - 1;
      return (I18n.en ? MONTHS_EN[idx] : MONTHS_TH[idx]) + " " + parsed.getYear();
    } catch (Exception ignored) {
      return ym;
    }
  }

  String monthShortLabel(String ym) {
    if (Main.MONTH_ALL.equals(ym)) return t("รวม", "All");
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
}
