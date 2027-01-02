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
    for (JSONObject row : pendingRows(prefs)) {
      entries.put(row.getString("id"), row);
      pending++;
    }
    return new ViewData(cache, entries, pending);
  }

  Collection<JSONObject> visible() throws JSONException {
    return readView().entries.values();
  }

  JSONObject find(String id) throws JSONException {
    String pending = prefs.getString("out-" + id, null);
    return pending == null ? snapshot().get(id) : new JSONObject(pending);
  }

  static boolean pending(SharedPreferences p, String id) {
    return p.contains("out-" + id);
  }

  static boolean conflict(SharedPreferences p, String id) {
    return p.getBoolean("conflict-" + id, false);
  }

  static int conflicts(SharedPreferences p) {
    int count = 0;
    for (String key : p.getAll().keySet())
      if (key.startsWith("conflict-") && pending(p, key.substring(9))) count++;
    return count;
  }

  static List<JSONObject> pendingRows(SharedPreferences p) throws JSONException {
    return rows(p, "out-");
  }

  static List<JSONObject> heldRows(SharedPreferences p) throws JSONException {
    return rows(p, "held-out-");
  }

  private static List<JSONObject> rows(SharedPreferences p, String prefix) throws JSONException {
    List<JSONObject> result = new ArrayList<>();
    for (Map.Entry<String, ?> entry : p.getAll().entrySet())
      if (entry.getKey().startsWith(prefix)) {
        JSONObject row = new JSONObject((String) entry.getValue());
        if (!entry.getKey().equals(prefix + row.getString("id")))
          throw new JSONException("Entry ID mismatch");
        result.add(row);
      }
    return result;
  }

  // Stage related records and metadata in the caller's single preferences transaction.
  static SharedPreferences.Editor enqueue(SharedPreferences.Editor edit, JSONObject row)
      throws JSONException {
    String id = row.getString("id");
    if (id.isEmpty()) throw new JSONException("Missing entry ID");
    return edit.putString("out-" + id, row.toString());
  }

  static String destination(SharedPreferences p, String id) {
    return p.getString("dest:" + id, "");
  }

  static void stageDestination(SharedPreferences.Editor edit, String id, String destination) {
    edit.putString("dest:" + id, destination);
  }

  boolean save(JSONObject row, String destination, String receipt, boolean remember)
      throws JSONException {
    String id = row.getString("id");
    row.put("_sheet", prefs.getString("sheet", null));
    SharedPreferences.Editor edit = enqueue(prefs.edit(), row);
    stageDestination(edit, id, destination);
    if (receipt != null) SlipRepository.attach(edit, id, receipt);
    if (remember) CategoryRepository.remember(edit, destination, row.optString("category"));
    return edit.commit();
  }

  static void hold(SharedPreferences p, JSONObject row) {
    String id = row.optString("id");
    String key = "out-" + id;
    // A stale dialog must never discard a newer edit.
    if (!row.toString().equals(p.getString(key, null))) return;
    p.edit().putString("held-" + key, row.toString()).remove(key).remove("conflict-" + id).apply();
  }

  JSONObject fetch(SyncRepository.Transport transport) throws Exception {
    JSONObject reply = transport.send(request());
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
    return transport.send(new JSONObject().put("action", "list").put("delta", true));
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
