package th.co.harngun;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

class Groups {
  static final String LOCAL_ID = "local";

  static final class Entry {
    final String id, name, prefName;
    final boolean isLocal;

    Entry(String id, String name, String prefName, boolean isLocal) {
      this.id = id;
      this.name = name;
      this.prefName = prefName;
      this.isLocal = isLocal;
    }
  }

  static void migrate(Context c) {
    SharedPreferences mode = c.getSharedPreferences("mode", 0);
    // 1. Migrate legacy single-group ("shared") into multi-group registry.
    if (!mode.getBoolean("groupsMigratedV1", false)) {
      JSONArray arr = new JSONArray();
      SharedPreferences shared = c.getSharedPreferences("shared", 0);
      if (shared.contains("sheet")) {
        try {
          arr.put(
              new JSONObject()
                  .put("id", "shared")
                  .put("name", shared.getString("groupName", I18n.t("กลุ่มหลัก", "Main group")))
                  .put("pref", "shared"));
        } catch (JSONException ignored) {
        }
      }
      String active =
          mode.getBoolean("group", false) && shared.contains("sheet") ? "shared" : LOCAL_ID;
      mode.edit()
          .putString("groups", arr.toString())
          .putString("activeGroup", active)
          .putBoolean("groupsMigratedV1", true)
          .commit();
    }
    // 2. Migrate slip inbox & scan state into a single shared "slips" preference.
    if (!mode.getBoolean("slipsMigratedV1", false)) {
      SharedPreferences slips = c.getSharedPreferences("slips", 0);
      SharedPreferences.Editor se = slips.edit();
      long earliestSince = Long.MAX_VALUE;
      for (String prefName : new String[] {"shared", "ledger"}) {
        SharedPreferences src = c.getSharedPreferences(prefName, 0);
        if (src.contains("since")) earliestSince = Math.min(earliestSince, src.getLong("since", 0));
        for (Map.Entry<String, ?> e : src.getAll().entrySet()) {
          String k = e.getKey();
          if (k.startsWith("photo-") && e.getValue() instanceof String) {
            String val = (String) e.getValue();
            if (!slips.contains(k) || (!val.isEmpty() && slips.getString(k, "").isEmpty()))
              se.putString(k, val);
          } else if ((k.startsWith("seen") || k.startsWith("folderSeen"))
              && e.getValue() instanceof Boolean) {
            se.putBoolean(k, (Boolean) e.getValue());
          }
        }
      }
      if (earliestSince != Long.MAX_VALUE && !slips.contains("since"))
        se.putLong("since", earliestSince);
      se.commit();
      mode.edit().putBoolean("slipsMigratedV1", true).commit();
    }
  }

  static SharedPreferences slips(Context c) {
    return c.getSharedPreferences("slips", 0);
  }

  static List<Entry> list(Context c) {
    SharedPreferences mode = c.getSharedPreferences("mode", 0);
    List<Entry> out = new ArrayList<>();
    try {
      JSONArray arr = new JSONArray(mode.getString("groups", "[]"));
      for (int i = 0; i < arr.length(); i++) {
        JSONObject o = arr.getJSONObject(i);
        String id = o.optString("id");
        String pref = o.optString("pref", "grp_" + id);
        if (id.isEmpty()) continue;
        String name = o.optString("name", I18n.t("กลุ่ม", "Group"));
        out.add(new Entry(id, name, pref, false));
      }
    } catch (Exception ignored) {
    }
    out.add(new Entry(LOCAL_ID, I18n.t("ส่วนตัว", "Local"), "ledger", true));
    return out;
  }

  static Entry find(Context c, String id) {
    for (Entry e : list(c)) if (e.id.equals(id)) return e;
    return new Entry(LOCAL_ID, I18n.t("ส่วนตัว", "Local"), "ledger", true);
  }

  static String activeId(Context c) {
    return c.getSharedPreferences("mode", 0).getString("activeGroup", LOCAL_ID);
  }

  static Entry active(Context c) {
    return find(c, activeId(c));
  }

  static void setActive(Context c, String id) {
    Entry target = find(c, id);
    c.getSharedPreferences("mode", 0)
        .edit()
        .putString("activeGroup", target.id)
        .putBoolean("group", !target.isLocal)
        .commit();
  }

  static SharedPreferences prefs(Context c, String id) {
    return c.getSharedPreferences(find(c, id).prefName, 0);
  }

  static void upsert(Context c, String id, String name, String prefName) {
    SharedPreferences mode = c.getSharedPreferences("mode", 0);
    try {
      JSONArray arr = new JSONArray(mode.getString("groups", "[]"));
      JSONArray next = new JSONArray();
      boolean found = false;
      for (int i = 0; i < arr.length(); i++) {
        JSONObject o = arr.getJSONObject(i);
        if (id.equals(o.optString("id"))) {
          o.put("name", name).put("pref", prefName);
          found = true;
        }
        next.put(o);
      }
      if (!found)
        next.put(new JSONObject().put("id", id).put("name", name).put("pref", prefName));
      mode.edit().putString("groups", next.toString()).commit();
    } catch (Exception ignored) {
    }
  }

  static void updateName(Context c, String id, String name) {
    if (name == null || name.trim().isEmpty()) return;
    Entry cur = find(c, id);
    if (!cur.isLocal) upsert(c, cur.id, name.trim(), cur.prefName);
  }

  // Personal Hub credentials (encrypted via Android KeyStore)
  static boolean hasHub(Context c) {
    SharedPreferences mode = c.getSharedPreferences("mode", 0);
    return !mode.getString("hubUrl", "").isEmpty() && !mode.getString("hubKey", "").isEmpty();
  }

  static String hubUrl(Context c) {
    return c.getSharedPreferences("mode", 0).getString("hubUrl", "");
  }

  static String hubToken(Context c) {
    try {
      String enc = c.getSharedPreferences("mode", 0).getString("hubKey", "");
      return enc.isEmpty() ? "" : Sync.secret(enc, false);
    } catch (Exception e) {
      return "";
    }
  }

  static void saveHub(Context c, String url, String token) throws Exception {
    c.getSharedPreferences("mode", 0)
        .edit()
        .putString("hubUrl", url)
        .putString("hubKey", Sync.secret(token, true))
        .commit();
  }

  static void clearHub(Context c) {
    c.getSharedPreferences("mode", 0).edit().remove("hubUrl").remove("hubKey").commit();
  }
}
