package th.co.harngun;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

final class RecurringRepository {
  static List<Recurring.Rule> load(SharedPreferences prefs) {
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

  static void save(SharedPreferences prefs, List<Recurring.Rule> rules) {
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
}
