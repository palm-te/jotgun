package th.co.harngun;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-Java scheduling and installment engine for recurring transactions.
 * No Android or org.json dependencies so unit tests run with plain javac/java.
 */
public final class Recurring {
  private Recurring() {}

  public static final class Rule {
    public String id = "";
    public String type = "expense"; // expense, income, transfer
    public String description = "";
    public String amount = "";
    public String category = "";
    public String paidBy = "";
    public String split = "";
    public String paymentMethod = "โอนเงิน";
    public String bank = "";
    public String note = "";
    public int dayOfMonth = 1; // 1..31
    public boolean endOfMonth = false;
    public boolean autoPost = true; // true = start-of-month auto-post; false = confirm on due date
    public int totalInstallments = 0; // 0 = forever
    public int nextInstallment = 1; // 1..totalInstallments (or > totalInstallments when completed)
    public String startMonth = ""; // YYYY-MM earliest month to generate
    public String lastPostedMonth = ""; // YYYY-MM last month posted/skipped
    public boolean enabled = true;
  }

  public static final class DueItem {
    public final Rule rule;
    public final YearMonth month;
    public final LocalDate date;
    public final String recordId;
    public final int installment; // 0 if forever, else 1..totalInstallments
    public final String formattedDescription;

    public DueItem(
        Rule rule,
        YearMonth month,
        LocalDate date,
        String recordId,
        int installment,
        String formattedDescription) {
      this.rule = rule;
      this.month = month;
      this.date = date;
      this.recordId = recordId;
      this.installment = installment;
      this.formattedDescription = formattedDescription;
    }
  }

  public static String newRuleId() {
    return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
  }

  public static int clampDay(int day) {
    return Math.max(1, Math.min(31, day));
  }

  public static LocalDate scheduledDate(YearMonth ym, int dayOfMonth, boolean endOfMonth) {
    if (endOfMonth) return ym.atEndOfMonth();
    int d = Math.min(clampDay(dayOfMonth), ym.lengthOfMonth());
    return ym.atDay(d);
  }

  public static String recordId(String ruleId, YearMonth ym) {
    String clean = ruleId == null ? "" : ruleId.replaceAll("[^A-Za-z0-9_-]", "");
    if (clean.isEmpty()) clean = "rule0000";
    return "rec_" + clean + "_" + ym.toString();
  }

  public static boolean isRecurringRecordId(String id) {
    return id != null && id.startsWith("rec_");
  }

  public static String formattedDescription(String baseDesc, int inst, int totalInst) {
    String base = baseDesc == null ? "" : baseDesc.trim();
    if (totalInst <= 0 || inst <= 0) return base;
    String suffix = "(" + inst + "/" + totalInst + ")";
    if (base.endsWith(suffix)) return base;
    return base.isEmpty() ? suffix : base + " " + suffix;
  }

  public static boolean isCompleted(Rule r) {
    return r.totalInstallments > 0 && r.nextInstallment > r.totalInstallments;
  }

  /**
   * Computes the next YearMonth this rule is scheduled to post, or null if completed.
   */
  public static YearMonth nextDueMonth(Rule r, LocalDate today) {
    if (isCompleted(r)) return null;
    YearMonth cur = YearMonth.from(today);
    YearMonth cand = cur;
    if (r.startMonth != null && r.startMonth.length() == 7) {
      try {
        YearMonth sm = YearMonth.parse(r.startMonth);
        if (sm.isAfter(cand)) cand = sm;
      } catch (Exception ignored) {
      }
    }
    if (r.lastPostedMonth != null && r.lastPostedMonth.length() == 7) {
      try {
        YearMonth lp = YearMonth.parse(r.lastPostedMonth).plusMonths(1);
        if (lp.isAfter(cand)) cand = lp;
      } catch (Exception ignored) {
      }
    }
    return cand;
  }

  /**
   * Evaluates all due items for a list of rules as of {@code today}.
   * - If {@code r.autoPost} is true: due as soon as {@code ym <= YearMonth.from(today)} (start-of-month commit).
   * - If {@code r.autoPost} is false: due only when {@code !today.isBefore(scheduledDate(ym, ...))}.
   * Catches up at most 1 missed previous month plus the current month so stale devices don't flood the sheet.
   */
  public static List<DueItem> evaluateDue(
      List<Rule> rules, LocalDate today, Set<String> existingIds) {
    List<DueItem> out = new ArrayList<>();
    YearMonth curYm = YearMonth.from(today);
    YearMonth prevYm = curYm.minusMonths(1);

    for (Rule r : rules) {
      if (!r.enabled || isCompleted(r)) continue;
      if (r.id == null || r.id.isEmpty()) continue;

      YearMonth[] candidates = {prevYm, curYm};
      int simInst = r.totalInstallments > 0 ? Math.max(1, r.nextInstallment) : 0;

      for (YearMonth ym : candidates) {
        if (r.totalInstallments > 0 && simInst > r.totalInstallments) break;
        String ymStr = ym.toString();
        if (r.startMonth != null && !r.startMonth.isEmpty() && ymStr.compareTo(r.startMonth) < 0) {
          continue;
        }
        if (r.lastPostedMonth != null
            && !r.lastPostedMonth.isEmpty()
            && ymStr.compareTo(r.lastPostedMonth) <= 0) {
          continue;
        }
        LocalDate sched = scheduledDate(ym, r.dayOfMonth, r.endOfMonth);
        if (!r.autoPost && today.isBefore(sched)) {
          continue;
        }
        String recId = recordId(r.id, ym);
        if (existingIds != null && existingIds.contains(recId)) {
          continue;
        }
        int usedInst = r.totalInstallments > 0 ? simInst : 0;
        String desc = formattedDescription(r.description, usedInst, r.totalInstallments);
        out.add(new DueItem(r, ym, sched, recId, usedInst, desc));
        if (r.totalInstallments > 0) simInst++;
      }
    }
    return out;
  }

  /**
   * Advances rule state after a DueItem (or manual post/skip) is handled for {@code ym}.
   */
  public static void markHandled(Rule r, YearMonth ym, boolean advanceInstallment) {
    String ymStr = ym.toString();
    if (r.lastPostedMonth == null || r.lastPostedMonth.isEmpty() || ymStr.compareTo(r.lastPostedMonth) > 0) {
      r.lastPostedMonth = ymStr;
    }
    if (advanceInstallment && r.totalInstallments > 0) {
      r.nextInstallment++;
      if (r.nextInstallment > r.totalInstallments) {
        r.enabled = false;
      }
    }
  }
}
