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
import org.json.JSONObject;

final class RecurringManager {
  private final Main activity;

  RecurringManager(Main activity) {
    this.activity = activity;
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
    List<Recurring.Rule> rules = RecurringRepository.load(prefs);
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
    if (dirty) RecurringRepository.save(prefs, rules);
  }

  List<Recurring.DueItem> processRecurringAutoAndPending(Map<String, JSONObject> all) {
    List<Recurring.Rule> rules = RecurringRepository.load(activity.p);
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
          LedgerRepository.enqueue(ed, rec);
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
      RecurringRepository.save(activity.p, rules);
      activity.ui.toast(
          t(
              "✓ ลงรายการประจำอัตโนมัติแล้ว " + autoPosted + " รายการ",
              "✓ Auto-posted " + autoPosted + " recurring entries"));
      if (activity.p.contains("sheet")) activity.sheets.sync();
    }
    return confirmQueue;
  }
}
