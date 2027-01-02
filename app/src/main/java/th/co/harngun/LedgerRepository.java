package th.co.harngun;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

// Sheet snapshots and unsent changes remain separate. A Room implementation can replace this
// boundary.
final class LedgerRepository {
  private final SharedPreferences prefs;

  LedgerRepository(SharedPreferences p) {
    prefs = p;
  }

  JSONObject request() throws JSONException {
    JSONObject request = new JSONObject().put("action", "list").put("delta", true);
    long age = System.currentTimeMillis() - prefs.getLong("fullCheck", 0);
    if (age >= 0
        && age < 6 * 3600000L
        && prefs.contains("cache")
        && prefs.getString("sheet", "").equals(prefs.getString("cursorSheet", "-")))
      request.put("cursor", prefs.getString("cursor", ""));
    return request;
  }

  Map<String, JSONObject> snapshot() throws JSONException {
    return index(new JSONArray(prefs.getString("cache", "[]")));
  }

  private static Map<String, JSONObject> index(JSONArray rows) throws JSONException {
    Map<String, JSONObject> index = new LinkedHashMap<>();
    for (int i = 0; i < rows.length(); i++) {
      JSONObject row = rows.getJSONObject(i);
      index.put(row.getString("id"), row);
    }
    return index;
  }

  // Keep the original Sheet rows for conflict review. Recurring entries may be added
  // to the merged index during rendering, without changing the original array.
  static final class ViewData {
    final JSONArray cache;
    final Map<String, JSONObject> entries;
    final int pending;

    ViewData(JSONArray cache, Map<String, JSONObject> entries, int pending) {
      this.cache = cache;
      this.entries = entries;
      this.pending = pending;
    }
  }

  ViewData readView() throws JSONException {
    JSONArray cache = new JSONArray(prefs.getString("cache", "[]"));
    Map<String, JSONObject> entries = index(cache);
    int pending = 0;
    for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
      if (!e.getKey().startsWith("out-")) continue;
      entries.put(e.getKey().substring(4), new JSONObject((String) e.getValue()));
      pending++;
    }
    return new ViewData(cache, entries, pending);
  }

  Collection<JSONObject> visible() throws JSONException {
    return readView().entries.values();
  }

  JSONObject fetch() throws Exception {
    JSONObject reply = Sync.send(prefs, request());
    if (!reply.optBoolean("ok") || !reply.optBoolean("partial")) return reply;
    if (reply.getString("id").equals(prefs.getString("cursorSheet", ""))) {
      if (reply.getJSONArray("removed").length() == 0
          && reply.getJSONArray("records").length() == 0) {
        JSONArray local = new JSONArray(prefs.getString("cache", "[]"));
        if (local.length() == reply.getInt("rowCount"))
          return reply.put("records", local).put("unchanged", true);
      }
      Map<String, JSONObject> index = snapshot();
      JSONArray removed = reply.getJSONArray("removed"), changed = reply.getJSONArray("records");
      for (int i = 0; i < removed.length(); i++) index.remove(removed.getString(i));
      for (int i = 0; i < changed.length(); i++) {
        JSONObject row = changed.getJSONObject(i);
        index.put(row.getString("id"), row);
      }
      if (index.size() == reply.getInt("rowCount"))
        return reply.put("records", new JSONArray(index.values()));
    }
    return Sync.send(prefs, new JSONObject().put("action", "list").put("delta", true));
  }

  SharedPreferences.Editor stage(JSONObject reply) throws JSONException {
    JSONArray rows = reply.getJSONArray("records");
    SharedPreferences.Editor edit =
        prefs
            .edit()
            .putString("cursorSheet", reply.getString("id"))
            .putString("cursor", reply.optString("cursor"))
            .putString("badRows", reply.getJSONArray("bad").toString())
            .putInt("remoteCount", rows.length());
    if (!reply.optBoolean("unchanged")) edit.putString("cache", rows.toString());
    if (!reply.optBoolean("partial")) edit.putLong("fullCheck", System.currentTimeMillis());
    return edit;
  }

  JSONObject duplicate(
      String evidence, String day, String amount, String bank, String destination, String desc)
      throws JSONException {
    JSONObject fallback = null;
    for (JSONObject row : visible()) {
      if ("void".equals(row.optString("status")) || !"expense".equals(row.optString("type")))
        continue;
      String id = row.getString("id");
      if (Rules.sameSlip(evidence, id)) return row;
      if (day.equals(row.optString("date"))
          && amount.equals(row.optString("amount"))
          && (bank.isEmpty()
              || row.optString("bank").isEmpty()
              || bank.equals(row.optString("bank")))) {
        String name = Rules.destinationKey(row.optString("description"));
        if (!name.isEmpty()
            && (name.equals(Rules.destinationKey(desc))
                || name.equals(Rules.destinationKey(destination)))) fallback = row;
      }
    }
    return fallback;
  }
}
