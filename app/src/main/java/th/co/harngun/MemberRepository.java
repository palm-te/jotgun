package th.co.harngun;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

final class MemberRepository {
  static String[] names(SharedPreferences prefs) {
    try {
      JSONArray data = new JSONArray(prefs.getString("names", "[\"ฉัน\",\"เพื่อน\"]"));
      String[] values = new String[data.length()];
      for (int i = 0; i < values.length; i++) values[i] = data.getString(i);
      return values;
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }

  static void remap(JSONObject row, JSONArray before, JSONArray after) throws Exception {
    for (String k : new String[] {"paid_by", "split"}) {
      String[] parts = row.getString(k).split(",");
      for (int j = 0; j < parts.length; j++) {
        String raw = parts[j].trim();
        int eq = raw.lastIndexOf('=');
        String nm = eq > 0 ? raw.substring(0, eq).trim() : raw;
        String suffix = eq > 0 ? "=" + raw.substring(eq + 1).trim() : "";
        for (int i = 0; i < before.length(); i++)
          if (nm.equals(before.getString(i))) {
            parts[j] = after.getString(i) + suffix;
            break;
          }
      }
      row.put(k, String.join(",", parts));
    }
  }

  static String member(SharedPreferences prefs) {
    return prefs.getString("member", names(prefs)[0]);
  }

  static void rename(SharedPreferences p, JSONArray before, JSONArray next) throws Exception {
    SharedPreferences.Editor edit = p.edit();
    stageRoster(p, edit, before, next, next.getString(0));
    edit.apply();
  }

  static void stageRoster(
      SharedPreferences p,
      SharedPreferences.Editor edit,
      JSONArray before,
      JSONArray next,
      String self)
      throws Exception {
    if (before.length() > 0 && !before.toString().equals(next.toString())) {
      for (JSONObject row : LedgerRepository.pendingRows(p)) {
        remap(row, before, next);
        LedgerRepository.enqueue(edit, row);
      }
    }
    edit.putString("names", next.toString()).putString("member", self);
  }

  static void migrateLocal(SharedPreferences p) throws JSONException {
    if (p.getBoolean("namedV4", false)) return;
    SharedPreferences.Editor e =
        p.edit().remove("url").remove("key").remove("member").remove("sheet").remove("cache");
    String firstName = p.getString("member", "A").equals("B") ? "เพื่อน" : "ฉัน";
    String otherName = firstName.equals("ฉัน") ? "เพื่อน" : "ฉัน";
    for (JSONObject row : LedgerRepository.pendingRows(p)) {
      boolean first = row.optString("paid_by").equals("A");
      String split = row.optString("split");
      row.put("paid_by", first ? firstName : otherName)
          .put(
              "split",
              row.optString("type").equals("settlement")
                  ? (first ? otherName : firstName)
                  : split.equals("HALF")
                      ? firstName + "," + otherName
                      : split.equals("A") ? firstName : otherName);
      LedgerRepository.enqueue(e, row);
    }
    e.putBoolean("namedV4", true).commit();
  }
}
