package th.co.harngun;

import static th.co.harngun.I18n.t;

import android.content.SharedPreferences;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

final class RecurringManager {
  private final Main activity;

  RecurringManager(Main activity) {
    this.activity = activity;
  }

  List<Recurring.Rule> loadRecurringRules(SharedPreferences prefs) {
    List<Recurring.Rule> list = new ArrayList<>();
    try {
      JSONArray arr = new JSONArray(prefs.getString("recurring_rules", "[]"));
      for (int i = 0; i < arr.length(); i++) {
        JSONObject o = arr.getJSONObject(i);
        Recurring.Rule r = new Recurring.Rule();
        r.id = o.optString("id", "");
        r.type = o.optString("type", "expense");
        r.description = o.optString("description", "");
        r.amount = o.optString("amount", "");
        r.category = o.optString("category", "");
        r.paidBy = o.optString("paid_by", "");
        r.split = o.optString("split", "");
        r.paymentMethod = o.optString("payment_method", "โอนเงิน");
        r.bank = o.optString("bank", "");
        r.note = o.optString("note", "");
        r.dayOfMonth = Recurring.clampDay(o.optInt("day_of_month", 1));
        r.endOfMonth = o.optBoolean("end_of_month", false);
        r.autoPost = o.optBoolean("auto_post", true);
        r.totalInstallments = Math.max(0, o.optInt("total_installments", 0));
        r.nextInstallment = Math.max(1, o.optInt("next_installment", 1));
        r.startMonth = o.optString("start_month", "");
        r.lastPostedMonth = o.optString("last_posted_month", "");
        r.enabled = o.optBoolean("enabled", true);
        if (!r.id.isEmpty()) list.add(r);
      }
    } catch (Exception ignored) {
    }
    return list;
  }

  void saveRecurringRules(SharedPreferences prefs, List<Recurring.Rule> rules) {
    try {
      JSONArray arr = new JSONArray();
      for (Recurring.Rule r : rules) {
        JSONObject o = new JSONObject();
        o.put("id", r.id);
        o.put("type", r.type);
        o.put("description", r.description);
        o.put("amount", r.amount);
        o.put("category", r.category);
        o.put("paid_by", r.paidBy);
        o.put("split", r.split);
        o.put("payment_method", r.paymentMethod);
        o.put("bank", r.bank);
        o.put("note", r.note);
        o.put("day_of_month", Recurring.clampDay(r.dayOfMonth));
        o.put("end_of_month", r.endOfMonth);
        o.put("auto_post", r.autoPost);
        o.put("total_installments", Math.max(0, r.totalInstallments));
        o.put("next_installment", Math.max(1, r.nextInstallment));
        o.put("start_month", r.startMonth == null ? "" : r.startMonth);
        o.put("last_posted_month", r.lastPostedMonth == null ? "" : r.lastPostedMonth);
        o.put("enabled", r.enabled);
        arr.put(o);
      }
      prefs.edit().putString("recurring_rules", arr.toString()).apply();
    } catch (Exception ignored) {
    }
  }

  JSONObject buildRecurringRecord(Recurring.DueItem item, SharedPreferences prefs)
      throws Exception {
    String[] roster = activity.members.names(prefs);
    List<String> rosterList = Arrays.asList(roster);
    String payer =
        rosterList.contains(item.rule.paidBy) ? item.rule.paidBy : activity.members.member(prefs);
    String splitVal = item.rule.split;
    if ("income".equals(item.rule.type) || "transfer".equals(item.rule.type)) {
      splitVal = payer;
    } else if (splitVal == null || splitVal.isEmpty()) {
      splitVal = payer;
    }
    return new JSONObject()
        .put("id", item.recordId)
        .put("date", item.date.toString())
        .put("type", item.rule.type)
        .put("description", item.formattedDescription)
        .put("amount", item.rule.amount)
        .put("paid_by", payer)
        .put("split", splitVal)
        .put("category", item.rule.category)
        .put("note", item.rule.note)
        .put("status", "active")
        .put("payment_method", item.rule.paymentMethod)
        .put("bank", item.rule.bank)
        .put("source", "App");
  }

  void markRecurringConfirmedByRecordId(SharedPreferences prefs, String recId) {
    if (!Recurring.isRecurringRecordId(recId)) return;
    // Format: rec_<ruleId>_YYYY-MM
    int lastUs = recId.lastIndexOf('_');
    if (lastUs <= 4 || lastUs + 1 >= recId.length()) return;
    String ruleId = recId.substring(4, lastUs);
    String ymStr = recId.substring(lastUs + 1);
    YearMonth ym;
    try {
      ym = YearMonth.parse(ymStr);
    } catch (Exception ignored) {
      return;
    }
    List<Recurring.Rule> rules = loadRecurringRules(prefs);
    boolean dirty = false;
    for (Recurring.Rule r : rules) {
      if (r.id.equals(ruleId)) {
        if (r.lastPostedMonth == null
            || r.lastPostedMonth.isEmpty()
            || ymStr.compareTo(r.lastPostedMonth) > 0) {
          Recurring.markHandled(r, ym, true);
          dirty = true;
        }
        break;
      }
    }
    if (dirty) saveRecurringRules(prefs, rules);
  }

  List<Recurring.DueItem> processRecurringAutoAndPending(Map<String, JSONObject> all) {
    List<Recurring.Rule> rules = loadRecurringRules(activity.p);
    if (rules.isEmpty()) return Collections.emptyList();
    List<Recurring.DueItem> due = Recurring.evaluateDue(rules, LocalDate.now(), all.keySet());
    List<Recurring.DueItem> confirmQueue = new ArrayList<>();
    int autoPosted = 0;
    SharedPreferences.Editor ed = activity.p.edit();
    for (Recurring.DueItem item : due) {
      if (item.rule.autoPost) {
        try {
          JSONObject rec = buildRecurringRecord(item, activity.p);
          rec.put("_sheet", activity.p.getString("sheet", null));
          ed.putString("out-" + item.recordId, rec.toString());
          all.put(item.recordId, rec);
          Recurring.markHandled(item.rule, item.month, true);
          autoPosted++;
        } catch (Exception ignored) {
        }
      } else {
        confirmQueue.add(item);
      }
    }
    if (autoPosted > 0) {
      ed.apply();
      saveRecurringRules(activity.p, rules);
      activity.ui.toast(
          t(
              "✓ ลงรายการประจำอัตโนมัติแล้ว " + autoPosted + " รายการ",
              "✓ Auto-posted " + autoPosted + " recurring entries"));
      if (activity.p.contains("sheet")) activity.sheets.sync();
    }
    return confirmQueue;
  }
}
