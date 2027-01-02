package th.co.harngun;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

final class SlipRepository {

  static List<JSONObject> inbox(SharedPreferences p) {
    List<JSONObject> rows = new ArrayList<>();
    for (Map.Entry<String, ?> entry : p.getAll().entrySet()) {
      if (!entry.getKey().startsWith("photo-") || !(entry.getValue() instanceof String)) continue;
      String raw = (String) entry.getValue();
      if (raw.isEmpty()) continue;
      try {
        rows.add(new JSONObject(raw));
      } catch (JSONException ignored) {
        /* Keep unreadable data intact. */
      }
    }
    return rows;
  }

  static boolean pending(SharedPreferences p, String id) {
    return !p.getString(id, "").isEmpty();
  }

  static boolean canRead(SharedPreferences p, String id, boolean picked) {
    return !p.contains(id) || (picked && pending(p, id));
  }

  static synchronized boolean store(SharedPreferences p, String id, JSONObject row) {
    if (!id.startsWith("photo-") || !id.equals(row.optString("photo")) || !canRead(p, id, true))
      return false;
    return p.edit().putString(id, row.toString()).commit();
  }

  static synchronized boolean dismiss(SharedPreferences p, String id) {
    return id.startsWith("photo-") && p.edit().putString(id, "").commit();
  }

  static String receipt(SharedPreferences p, String id) {
    return p.getString("receipt-" + id, "");
  }

  static void attach(SharedPreferences.Editor edit, String id, String photo) {
    edit.putString("receipt-" + id, photo);
  }
}
