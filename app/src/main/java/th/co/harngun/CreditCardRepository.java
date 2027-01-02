package th.co.harngun;

import static th.co.harngun.Rules.cents;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

final class CreditCardRepository {

  static Collection<JSONObject> candidates(SharedPreferences p) {
    try {
      return new LedgerRepository(p).visible();
    } catch (JSONException corrupt) {
      throw new IllegalStateException(corrupt);
    }
  }

  static void stage(
      SharedPreferences p,
      SharedPreferences.Editor edit,
      JSONObject row,
      String description,
      String category)
      throws JSONException {
    row.put("_sheet", p.getString("sheet", null));
    LedgerRepository.enqueue(edit, row);
    LedgerRepository.stageDestination(edit, row.getString("id"), description);
    if (!category.isEmpty()) CategoryRepository.remember(edit, description, category);
  }

  static boolean mutate(SharedPreferences gp, String entryId, String newAmount, boolean voidEntry) {
    try {
      JSONObject target = new LedgerRepository(gp).find(entryId);
      if (target == null) return false;
      if (newAmount != null && !newAmount.isEmpty()) {
        String oldSplit = target.optString("split");
        if (Group.isCustomSplit(oldSplit)) {
          long oldC = 0, newC = 0;
          try {
            oldC = cents(target.optString("amount"));
          } catch (Exception ignored) {
          }
          try {
            newC = cents(newAmount);
          } catch (Exception ignored) {
          }
          if (newC > 0) {
            target.put("split", Group.rescaleCustomSplit(oldSplit, oldC, newC));
          }
        }
        target.put("amount", newAmount);
      }
      if (voidEntry) target.put("status", "void");
      target.put("change", UUID.randomUUID().toString());
      return LedgerRepository.enqueue(gp.edit(), target).commit();
    } catch (Exception ex) {
      return false;
    }
  }
}
