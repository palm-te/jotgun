package th.co.harngun;

import static java.nio.charset.StandardCharsets.UTF_8;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.*;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.*;

class Sync {
  static String secret(String value, boolean encrypt) throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (!ks.containsAlias("sheet")) {
      KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
      gen.init(
          new KeyGenParameterSpec.Builder(
                  "sheet", KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
              .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
              .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
              .build());
      gen.generateKey();
    }
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    java.security.Key key = ks.getKey("sheet", null);
    if (encrypt) {
      cipher.init(Cipher.ENCRYPT_MODE, key);
      return Base64.encodeToString(cipher.getIV(), 2)
          + ":"
          + Base64.encodeToString(cipher.doFinal(value.getBytes(UTF_8)), 2);
    }
    String[] parts = value.split(":");
    cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.decode(parts[0], 2)));
    return new String(cipher.doFinal(Base64.decode(parts[1], 2)), UTF_8);
  }

  static JSONObject call(String url, String token, String member, JSONObject q) throws Exception {
    if (!url.matches("https://script\\.google\\.com/macros/s/[a-zA-Z0-9_-]+/exec"))
      throw new IOException();
    for (int i = 0; i < 2; i++) {
      HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
      c.setConnectTimeout(15000);
      c.setReadTimeout(30000);
      c.setInstanceFollowRedirects(false);
      try {
        if (i == 0) {
          c.setDoOutput(true);
          c.setRequestProperty("Content-Type", "application/json");
          try (OutputStream out = c.getOutputStream()) {
            out.write(
                q.put("schema", 4)
                    .put("supportsTransfer", true)
                    .put("supportsIncome", true)
                    .put("opening", true)
                    .put("member", member)
                    .put("token", token)
                    .toString()
                    .getBytes(UTF_8));
          }
        }
        int code = c.getResponseCode();
        if (code == 302 || code == 303) {
          url = c.getHeaderField("Location");
          if (!url.startsWith("https://script.googleusercontent.com/")) throw new IOException();
          continue;
        }
        try (BufferedReader in =
            new BufferedReader(new InputStreamReader(c.getInputStream(), UTF_8))) {
          StringBuilder s = new StringBuilder();
          String line;
          while ((line = in.readLine()) != null) s.append(line);
          return new JSONObject(s.toString());
        }
      } finally {
        c.disconnect();
      }
    }
    throw new IOException();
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

  static JSONObject withGroup(SharedPreferences p, JSONObject q) throws Exception {
    String g = p.getString("hubGroup", "");
    if (!g.isEmpty()) q.put("group", g);
    return q;
  }

  static String request(SharedPreferences p, JSONObject request) throws Exception {
    String url = p.getString("url", ""), token = secret(p.getString("key", ""), false);
    JSONObject res =
        call(url, token, "", withGroup(p, request.put("id", p.getString("sheet", ""))));
    if (!res.optBoolean("ok"))
      return I18n.t(
          "ไม่สำเร็จ ตรวจชื่อ Gmail และสิทธิ์แชร์ หรือส่งเชิญซ้ำ",
          "Failed. Check name, Gmail, and sharing permissions, or resend invite.");
    return (request.getString("action").equals("invite")
            ? I18n.t("ส่งคำเชิญแล้ว • ", "Invite sent • ")
            : I18n.t("บันทึกชื่อแล้ว • ", "Name saved • "))
        + run(p);
  }

  static void cacheCategories(SharedPreferences p, JSONArray names) throws Exception {
    SharedPreferences.Editor edit = p.edit().putString("groupCategories", names.toString());
    edit.putBoolean("categoryApi", true).putLong("categoriesReceived", System.currentTimeMillis());
    if (names.length() > 0) {
      java.util.Set<String> valid = new java.util.HashSet<>();
      for (int i = 0; i < names.length(); i++) valid.add(names.getString(i));
      for (String key : p.getAll().keySet())
        if (key.startsWith("defaultCat:") && !valid.contains(p.getString(key, "")))
          edit.remove(key);
    }
    edit.apply();
  }

  enum CategoryResult {
    SAVED("บันทึกหมวดกลุ่มแล้ว", "Group categories saved"),
    FULL(
        "รวมแล้วเกิน 40 หมวด • เปิดรายการล่าสุดเพื่อตรวจสอบ",
        "Total exceeds 40 categories • Open the latest list to review"),
    INVALID("ตรวจชื่อหมวดและจำนวนหมวด", "Check category names and count"),
    DENIED(
        "บันทึกหมวดไม่สำเร็จ • ตรวจสิทธิ์และรุ่น Apps Script",
        "Failed to save categories • Check permissions and Apps Script version"),
    CONFLICT(
        "สมาชิกแก้หมวดไปแล้ว • คัดลอกชื่อที่เพิ่มแล้วเปิดจัดการหมวดอีกครั้ง",
        "Another member updated categories • Copy your additions and reopen category manager"),
    UNKNOWN(
        "ยังยืนยันการบันทึกไม่ได้ • ตรวจอินเทอร์เน็ตแล้วลองอีกครั้ง",
        "Could not confirm save • Check your internet and try again");
    final String th, en;

    CategoryResult(String th, String en) {
      this.th = th;
      this.en = en;
    }

    String message() {
      return I18n.t(th, en);
    }
  }

  static List<String> categoryList(JSONArray array) throws JSONException {
    List<String> list = new ArrayList<>();
    for (int i = 0; i < array.length(); i++) list.add(array.getString(i));
    return list;
  }

  static void cacheIncomeCategories(SharedPreferences p, JSONArray names) {
    p.edit()
        .putString("groupIncomeCategories", names.toString())
        .putBoolean("incomeCategoryApi", true)
        .putLong("incomeCategoriesReceived", System.currentTimeMillis())
        .apply();
  }

  static CategoryResult saveCategories(SharedPreferences p, String base, JSONArray names)
      throws Exception {
    return saveCategories(p, base, names, false);
  }

  static CategoryResult saveCategories(
      SharedPreferences p, String base, JSONArray names, boolean forIncome) throws Exception {
    String url = p.getString("url", ""), token = secret(p.getString("key", ""), false);
    JSONArray expected = new JSONArray(base), next = names;
    List<String> original = categoryList(expected), proposed = categoryList(names);
    String action = forIncome ? "incomeCategories" : "categories";
    // Each retry still uses the server's locked compare-and-set.
    for (int attempt = 0; attempt < 5; attempt++) {
      JSONObject result =
          call(
              url,
              token,
              "",
              withGroup(
                  p,
                  new JSONObject()
                      .put("action", action)
                      .put("id", p.getString("sheet", ""))
                      .put("base", expected)
                      .put("categories", next)));
      if (result.optBoolean("invalid")) return CategoryResult.INVALID;
      if (!result.optBoolean("ok") && !result.optBoolean("conflict")) return CategoryResult.DENIED;
      JSONArray current = result.getJSONArray("categories");
      if (forIncome) cacheIncomeCategories(p, current);
      else cacheCategories(p, current);
      if (current.toString().equals(next.toString())) return CategoryResult.SAVED;
      if (!result.optBoolean("conflict")) return CategoryResult.CONFLICT;
      List<String> latest = categoryList(current);
      List<String> merged = Group.mergeAdditions(original, proposed, latest);
      if (merged == null) return CategoryResult.CONFLICT;
      if (merged.size() > 40) return CategoryResult.FULL;
      if (merged.equals(latest)) return CategoryResult.SAVED;
      expected = current;
      next = new JSONArray(merged);
    }
    return CategoryResult.CONFLICT;
  }

  static String joinExpired() {
    return I18n.t(
        "ลิงก์หมดอายุหรือใช้แล้ว กรุณาขอลิงก์ใหม่",
        "Invite link expired or already used. Please request a new link.");
  }

  static String joinGroup(Context c, String url, String code) throws Exception {
    JSONObject res = call(url, "", "", new JSONObject().put("action", "join").put("code", code));
    if (!res.optBoolean("ok")) return joinExpired();
    String token = res.getString("token");
    String hubGroup = res.optString("group", "");
    String groupName = res.optString("groupName", I18n.t("กลุ่มหลัก", "Main group"));
    JSONObject listReq = new JSONObject().put("action", "list");
    if (!hubGroup.isEmpty()) listReq.put("group", hubGroup);
    JSONObject list = call(url, token, "", listReq);
    if (!list.optBoolean("ok"))
      return I18n.t(
          "ตรวจสิทธิ์ Gmail แล้วขอลิงก์ใหม่", "Check Gmail permissions and request a new link");
    String localId = hubGroup.isEmpty() ? "shared" : hubGroup;
    String prefName = hubGroup.isEmpty() ? "shared" : "grp_" + hubGroup;
    SharedPreferences gp = c.getSharedPreferences(prefName, 0);
    if ((hubGroup.isEmpty() || hasPending(gp))
        && !gp.getString("sheet", list.getString("id")).equals(list.getString("id")))
      return I18n.t(
          "เครื่องนี้เชื่อมกับชีตอื่นแล้ว", "This device is already linked to another sheet");
    gp.edit()
        .putString("url", url)
        .putString("key", secret(token, true))
        .putString("member", res.getString("member"))
        .putString("hubGroup", hubGroup)
        .putString("groupName", groupName)
        .putString("sheet", list.getString("id"))
        .putBoolean("linked", true)
        .commit();
    Groups.upsert(c, localId, groupName, prefName);
    Groups.setActive(c, localId);
    return run(gp);
  }

  static String joinHub(Context c, String url, String code) throws Exception {
    JSONObject res = call(url, "", "", new JSONObject().put("action", "hubJoin").put("code", code));
    if (!res.optBoolean("ok")) return joinExpired();
    String hubToken = res.getString("hubToken");
    Groups.saveHub(c, url, hubToken);
    return I18n.t("เชื่อมต่อ Personal Hub แล้ว ✨", "Personal Hub connected ✨");
  }

  static List<String[]> listFolders(Context c) throws Exception {
    JSONObject res =
        call(Groups.hubUrl(c), Groups.hubToken(c), "", new JSONObject().put("action", "folders"));
    if (!res.optBoolean("ok")) throw new IOException("folders failed");
    JSONArray arr = res.getJSONArray("folders");
    List<String[]> out = new ArrayList<>();
    for (int i = 0; i < arr.length(); i++) {
      JSONObject f = arr.getJSONObject(i);
      out.add(new String[] {f.getString("id"), f.getString("name")});
    }
    return out;
  }

  static String createGroup(Context c, String groupName, String ownerName, String folderId)
      throws Exception {
    JSONObject res =
        call(
            Groups.hubUrl(c),
            Groups.hubToken(c),
            "",
            new JSONObject()
                .put("action", "createGroup")
                .put("groupName", groupName)
                .put("ownerName", ownerName)
                .put("folderId", folderId));
    if (!res.optBoolean("ok"))
      return I18n.t(
          "สร้างกลุ่มไม่สำเร็จ ตรวจสิทธิ์ Hub", "Failed to create group. Check Hub access.");
    JSONObject g = res.getJSONObject("group");
    String gid = g.getString("id");
    String prefName = "grp_" + gid;
    SharedPreferences gp = c.getSharedPreferences(prefName, 0);
    gp.edit()
        .putString("url", Groups.hubUrl(c))
        .putString("key", secret(g.getString("token"), true))
        .putString("member", g.getString("member"))
        .putString("hubGroup", gid)
        .putString("groupName", g.getString("name"))
        .putString("sheet", g.getString("sheetId"))
        .putBoolean("owner", true)
        .putBoolean("linked", true)
        .commit();
    Groups.upsert(c, gid, g.getString("name"), prefName);
    Groups.setActive(c, gid);
    return I18n.t(
            "สร้างกลุ่ม \"" + g.getString("name") + "\" แล้ว • ",
            "Created \"" + g.getString("name") + "\" • ")
        + run(gp);
  }

  static boolean hasPending(SharedPreferences p) {
    for (String key : p.getAll().keySet())
      if (key.startsWith("out-") || key.startsWith("conflict-")) return true;
    return p.contains("recoveryJob");
  }

  static JSONObject send(SharedPreferences p, JSONObject request) throws Exception {
    return call(
        p.getString("url", ""),
        secret(p.getString("key", ""), false),
        "",
        withGroup(p, request.put("id", p.getString("sheet", ""))));
  }

  static String rollover(SharedPreferences p, String newName, boolean carryForward, String revision)
      throws Exception {
    if (hasPending(p)) return I18n.t("จัดการรายการค้างก่อนปิดรอบ", "Resolve pending items first");
    String url = p.getString("url", ""), token = secret(p.getString("key", ""), false);
    JSONObject res =
        call(
            url,
            token,
            "",
            withGroup(
                p,
                new JSONObject()
                    .put("action", "rollover")
                    .put("revision", revision)
                    .put("id", p.getString("sheet", ""))
                    .put("newName", newName)
                    .put("carryForward", carryForward)));
    if (!res.optBoolean("ok")) return I18n.t("ปิดรอบขึ้นชีตใหม่ไม่สำเร็จ", "Rollover failed");
    p.edit().remove("cursor").commit();
    int carried = res.optInt("carried", 0);
    return I18n.t(
            "ขึ้นชีตใหม่แล้ว" + (carried > 0 ? " (ยกยอดค้าง " + carried + " รายการ)" : "") + " • ",
            "Rolled over to new sheet"
                + (carried > 0 ? " (" + carried + " balance carried)" : "")
                + " • ")
        + run(p);
  }

  static final String[] FIELDS =
      "id date type description amount paid_by split category note status payment_method bank source"
          .split(" ");

  interface Progress {
    void update(int count, int total);
  }

  static String recoverSheet(SharedPreferences p, String newName, Progress progress)
      throws Exception {
    String job = p.getString("recoveryJob", "");
    if (job.isEmpty()) {
      java.util.Map<String, JSONObject> merged = new java.util.LinkedHashMap<>();
      JSONArray rows = new JSONArray(p.getString("cache", "[]"));
      for (int i = 0; i < rows.length(); i++) {
        JSONObject r = rows.getJSONObject(i);
        merged.put(r.getString("id"), r);
      }
      for (String key : p.getAll().keySet()) {
        if (key.startsWith("conflict-"))
          return I18n.t("ตรวจรายการขัดแย้งก่อนกู้คืน", "Resolve conflicts before restoring");
        if (key.startsWith("out-")) {
          JSONObject r = new JSONObject(p.getString(key, ""));
          merged.put(r.getString("id"), r);
        }
      }
      if (merged.isEmpty()) return I18n.t("ไม่มีข้อมูลในเครื่อง", "No local records");
      job = java.util.UUID.randomUUID().toString();
      if (!p.edit()
          .putString("recoveryJob", job)
          .putInt("recoveryOffset", 0)
          .putString("recoveryBackup", new JSONArray(merged.values()).toString())
          .commit()) throw new IOException();
    }
    JSONArray rows = new JSONArray(p.getString("recoveryBackup", "[]")), versions = new JSONArray();
    long total = 0;
    for (int i = 0; i < rows.length(); i++) {
      JSONObject row = rows.getJSONObject(i);
      JSONArray fields = new JSONArray();
      String amount = new java.math.BigDecimal(row.getString("amount")).setScale(2).toPlainString();
      total += new java.math.BigDecimal(amount).movePointRight(2).longValueExact();
      for (String k : FIELDS) fields.put(k.equals("amount") ? amount : row.optString(k).trim());
      versions.put(fields);
    }
    int offset = p.getInt("recoveryOffset", 0);
    progress.update(offset, rows.length());
    String paused =
        I18n.t(
            "พักการกู้คืน • ตรวจข้อมูลและ Code.gs แล้วกดกู้ชีตเพื่อลองต่อ",
            "Recovery paused • Check data and Code.gs, then tap Recover to resume");
    JSONObject res =
        send(
            p,
            new JSONObject()
                .put("action", "stageRecovery")
                .put("job", job)
                .put("newName", newName)
                .put("count", rows.length())
                .put("total", total));
    if (!res.optBoolean("ok")) return paused;
    if (!res.optBoolean("done")) {
      while (offset < rows.length()) {
        JSONArray batch = new JSONArray();
        int end = Math.min(offset + 50, rows.length());
        for (int i = offset; i < end; i++)
          batch.put(new JSONObject().put("record", rows.get(i)).put("base", ""));
        JSONObject ack =
            send(
                p,
                new JSONObject()
                    .put("action", "uploadRecovery")
                    .put("job", job)
                    .put("records", batch));
        if (!ack.optBoolean("ok")) return paused;
        offset = end;
        if (!p.edit().putInt("recoveryOffset", offset).commit()) throw new IOException();
        progress.update(offset, rows.length());
      }
      res =
          send(
              p,
              new JSONObject()
                  .put("action", "finishRecovery")
                  .put("job", job)
                  .put("versions", versions));
      if (!res.optBoolean("done")) return paused;
    }
    SharedPreferences.Editor ed =
        p.edit()
            .putString("sheet", res.getString("sheetId"))
            .remove("cursor")
            .remove("recoveryOffset")
            .remove("recoveryJob");
    for (int i = 0; i < rows.length(); i++) {
      JSONObject row = rows.getJSONObject(i);
      String key = "out-" + row.getString("id");
      if (row.toString().equals(p.getString(key, ""))) ed.remove(key);
    }
    if (!ed.commit()) throw new IOException();
    return I18n.t("กู้คืนแล้ว • ", "Restored • ") + run(p);
  }

  static String migrateLegacyToHub(Context c, SharedPreferences p, String groupName)
      throws Exception {
    String url = p.getString("url", ""), token = secret(p.getString("key", ""), false);
    JSONObject res =
        call(
            url,
            token,
            "",
            new JSONObject()
                .put("action", "migrateLegacy")
                .put("id", p.getString("sheet", ""))
                .put("groupName", groupName == null ? "" : groupName.trim()));
    if (!res.optBoolean("ok"))
      return I18n.t(
          "ย้ายเข้า Personal Hub ไม่สำเร็จ • โปรดอัปเดตและ Deploy ไฟล์ Code.gs รุ่นล่าสุดก่อน",
          "Migration failed • Please update and deploy the latest Code.gs first");
    JSONObject g = res.getJSONObject("group");
    String gid = g.getString("id");
    String gName = g.optString("name", groupName == null ? "" : groupName.trim());
    String sheetId = g.optString("sheetId", p.getString("sheet", ""));
    String newTok = g.optString("token", "");
    SharedPreferences.Editor ed =
        p.edit()
            .putString("hubGroup", gid)
            .putString("sheet", sheetId)
            .putInt("maxRows", g.optInt("maxRows", 5000));
    if (!gName.isEmpty()) ed.putString("groupName", gName);
    if (!newTok.isEmpty()) ed.putString("key", secret(newTok, true));
    ed.commit();
    if (!gName.isEmpty()) Groups.updateName(c, Groups.activeId(c), gName);
    String hubToken = res.optString("hubToken", "");
    if (!Groups.hasHub(c) && !hubToken.isEmpty() && !url.isEmpty()) {
      Groups.saveHub(c, url, hubToken);
    }
    return I18n.t("ย้ายเข้า Personal Hub แล้ว ✨ • ", "Moved to Personal Hub ✨ • ") + run(p);
  }

  static String renameGroup(Context c, SharedPreferences p, String newName, boolean renameSheet)
      throws Exception {
    String clean = newName == null ? "" : newName.trim();
    if (clean.isEmpty() || clean.length() > 60)
      return I18n.t("กรอกชื่อกลุ่มไม่เกิน 60 ตัวอักษร", "Enter a group name up to 60 characters");
    String url = p.getString("url", ""), token = secret(p.getString("key", ""), false);
    JSONObject res =
        call(
            url,
            token,
            "",
            withGroup(
                p,
                new JSONObject()
                    .put("action", "renameGroup")
                    .put("id", p.getString("sheet", ""))
                    .put("groupName", clean)
                    .put("renameSheet", renameSheet)));
    if (!res.optBoolean("ok"))
      return I18n.t(
          "เปลี่ยนชื่อกลุ่มไม่สำเร็จ • โปรดอัปเดตและ Deploy ไฟล์ Code.gs รุ่นล่าสุดก่อน",
          "Rename failed • Please update and deploy the latest Code.gs first");
    String finalName = res.optString("groupName", clean);
    p.edit().putString("groupName", finalName).commit();
    Groups.updateName(c, Groups.activeId(c), finalName);
    return I18n.t(
            "เปลี่ยนชื่อกลุ่มแล้ว"
                + (res.optBoolean("renamedSheet") ? " (เปลี่ยนชื่อชีตด้วย)" : "")
                + " • ",
            "Group renamed"
                + (res.optBoolean("renamedSheet") ? " (sheet renamed too)" : "")
                + " • ")
        + run(p);
  }

  static void receiveCategories(SharedPreferences p, JSONObject response) throws Exception {
    if (response.optJSONArray("categories") != null)
      cacheCategories(p, response.getJSONArray("categories"));
    else p.edit().putBoolean("categoryApi", false).apply();
    if (response.optJSONArray("incomeCategories") != null)
      cacheIncomeCategories(p, response.getJSONArray("incomeCategories"));
    else p.edit().putBoolean("incomeCategoryApi", false).apply();
  }

  static String errorMessage(JSONObject res, String fallback) {
    if (res == null) return fallback;
    String code = res.optString("code", "");
    if ("LOCK_TIMEOUT".equals(code))
      return I18n.t(
          "ระบบกำลังซิงก์ค้างอยู่ ลองใหม่ใน 1 นาที", "Sync is busy. Please try again in 1 minute.");
    if ("SHEET_UNAVAILABLE".equals(code))
      return I18n.t(
          "เปิดไฟล์ Google Sheets ไม่สำเร็จ • ลองใช้ปุ่มกู้ชีตในตั้งค่า",
          "Google Sheets unavailable • Try Recover Sheet in Settings");
    if ("UPDATE_REQUIRED".equals(code))
      return I18n.t(
          "กรุณาอัปเดตแอป จดกัน รุ่นล่าสุด", "Please update JotGun to the latest version");
    return fallback;
  }

  static String run(SharedPreferences p) throws Exception {
    synchronized (p) {
      p.edit().putBoolean("syncOk", false).apply();
      try {
        return syncLedger(p);
      } finally {
        if (!p.getBoolean("syncOk", false)) {
          int failures = Math.min(6, p.getInt("failures", 0) + 1);
          p.edit()
              .putInt("failures", failures)
              .putLong(
                  "retryAt", System.currentTimeMillis() + Math.min(900000L, 15000L << failures))
              .apply();
        }
      }
    }
  }

  static String syncLedger(SharedPreferences p) throws Exception {
    LedgerRepository repo = new LedgerRepository(p);
    if (p.contains("recoveryJob")) return I18n.t("กดกู้ชีตเพื่อทำต่อ", "Tap Recover to resume");
    String url = p.getString("url", ""),
        token = secret(p.getString("key", ""), false),
        member = p.getString("member", ""),
        hubGroup = p.getString("hubGroup", "");
    JSONObject q = repo.fetch();
    if (!q.optBoolean("ok"))
      return errorMessage(
          q,
          I18n.t(
              "ตรวจสิทธิ์ Google Sheets หรือขอลิงก์ใหม่จากเจ้าของ",
              "Check Google Sheets access or request a new link from the owner"));
    String id = q.getString("id");
    String remoteGroup = q.optString("group", "");
    String priorSheet = p.getString("sheet", id);
    if (!id.equals(priorSheet) && hasPending(p)) {
      boolean blocked = false;
      for (String key : p.getAll().keySet())
        if (key.startsWith("out-")
            && !id.equals(new JSONObject(p.getString(key, "")).optString("_sheet"))) blocked = true;
      if (blocked) {
        p.edit().putString("periodTarget", id).apply();
        return I18n.t(
            "เปลี่ยนรอบแล้ว • ตรวจรายการค้างในหน้าหลัก",
            "Sheet changed • Review pending entries on Home");
      }
    }
    if (hubGroup.isEmpty()
        && remoteGroup.isEmpty()
        && !id.equals(p.getString("sheet", id))
        && q.optInt("protocol") < 2)
      return I18n.t("กรุณาใช้ชีตเดิม", "Please use the original sheet");
    if (!q.has("owner"))
      return I18n.t(
          "โปรดใช้สคริปต์รุ่นเชิญทาง Gmail", "Please use the Gmail-invite script version");
    receiveCategories(p, q);
    JSONArray remote = q.getJSONArray("names");
    JSONArray before = new JSONArray(p.getString("names", "[]"));
    SharedPreferences.Editor state =
        repo.stage(q)
            .remove("periodTarget")
            .putString("sheet", id)
            .putString("names", remote.toString())
            .putString("member", q.getString("member"))
            .putBoolean("owner", q.getBoolean("owner"))
            .putInt("maxRows", q.optInt("maxRows", 500));
    if (hubGroup.isEmpty() && !remoteGroup.isEmpty()) {
      hubGroup = remoteGroup;
      state.putString("hubGroup", remoteGroup);
    }
    if (q.has("archives")) state.putString("archives", q.getJSONArray("archives").toString());
    if (!q.optString("groupName").isEmpty()) state.putString("groupName", q.optString("groupName"));
    if (before.length() > 0 && !before.toString().equals(remote.toString())) {
      for (String key : p.getAll().keySet())
        if (key.startsWith("out-")) {
          JSONObject row = new JSONObject(p.getString(key, ""));
          remap(row, before, remote);
          state.putString(key, row.toString());
        }
    }
    state.commit();
    boolean sent = false;
    List<JSONObject> pendingOut = new ArrayList<>();
    for (String key : p.getAll().keySet())
      if (key.startsWith("out-")) {
        JSONObject item = new JSONObject(p.getString(key, ""));
        if (!id.equals(item.optString("_sheet", id))) {
          p.edit().putBoolean("conflict-" + item.getString("id"), true).apply();
          continue;
        }
        if (!p.getBoolean("conflict-" + item.getString("id"), false)) pendingOut.add(item);
      }
    boolean batchSupported = pendingOut.size() >= 2;
    if (batchSupported) {
      int chunkSize = 50;
      for (int off = 0; off < pendingOut.size(); off += chunkSize) {
        int end = Math.min(off + chunkSize, pendingOut.size());
        JSONArray batch = new JSONArray();
        for (int i = off; i < end; i++) {
          JSONObject row = pendingOut.get(i);
          batch.put(new JSONObject().put("record", row).put("base", row.optString("version")));
        }
        JSONObject result =
            call(
                url,
                token,
                member,
                withGroup(
                    p,
                    new JSONObject()
                        .put("action", "saveBatch")
                        .put("id", id)
                        .put("records", batch)));
        if (result.optBoolean("ok")) {
          JSONArray savedArr = result.optJSONArray("saved");
          if (savedArr != null && savedArr.length() > 0) sent = true;
          JSONArray confArr = result.optJSONArray("conflicts");
          if (confArr != null && confArr.length() > 0) {
            SharedPreferences.Editor ce = p.edit();
            for (int i = 0; i < confArr.length(); i++)
              ce.putBoolean("conflict-" + confArr.getString(i), true);
            ce.apply();
          }
          JSONArray failArr = result.optJSONArray("failed");
          if (failArr != null && failArr.length() > 0)
            return I18n.t(
                "บันทึกไม่สำเร็จ ตรวจข้อมูลและขนาดชีต", "Save failed. Check data and sheet size.");
        } else if (off == 0 && !result.has("code")) {
          batchSupported = false;
          break;
        } else {
          return I18n.t(
              "บันทึกไม่สำเร็จ ตรวจข้อมูลและขนาดชีต", "Save failed. Check data and sheet size.");
        }
      }
    }
    if (!batchSupported) {
      for (JSONObject row : pendingOut) {
        JSONObject result =
            call(
                url,
                token,
                member,
                withGroup(
                    p,
                    new JSONObject()
                        .put("action", "save")
                        .put("id", id)
                        .put("record", row)
                        .put("base", row.optString("version"))));
        if (result.optBoolean("ok")) sent = true;
        else if (result.optBoolean("conflict"))
          p.edit().putBoolean("conflict-" + row.getString("id"), true).apply();
        else
          return I18n.t(
              "บันทึกไม่สำเร็จ ตรวจข้อมูลและขนาดชีต", "Save failed. Check data and sheet size.");
      }
    }
    if (sent) {
      q = repo.fetch();
      if (!q.optBoolean("ok") || !id.equals(q.optString("id")))
        return I18n.t("ตรวจสิทธิ์และชีตปลายทาง", "Check permissions and target sheet");
      receiveCategories(p, q);
    }
    JSONArray rows = q.getJSONArray("records");
    SharedPreferences.Editor edit =
        (sent ? repo.stage(q) : p.edit())
            .putLong("lastSync", System.currentTimeMillis())
            .putBoolean("syncOk", true)
            .remove("failures")
            .remove("retryAt");
    if (hasPending(p))
      for (int i = 0; i < rows.length(); i++) {
        JSONObject r = rows.getJSONObject(i);
        String key = "out-" + r.getString("id");
        if (p.contains(key)) {
          JSONObject local = new JSONObject(p.getString(key, ""));

          boolean same = true;
          for (String col :
              "date type description amount paid_by split category note status payment_method bank source"
                  .split(" ")) if (!local.optString(col).equals(r.optString(col))) same = false;
          if (same && local.toString().equals(p.getString(key, "")))
            edit.remove(key).remove("conflict-" + r.getString("id"));
        }
      }
    edit.commit();
    return (p.getBoolean("categoryApi", false)
            ? I18n.t("เชื่อมต่อแล้ว", "Connected")
            : I18n.t(
                "ซิงก์รายการแล้ว • หมวดต้องอัปเดต Apps Script",
                "Synced • Update Apps Script for shared categories"))
        + (q.getJSONArray("bad").length() > 0
            ? I18n.t(" • ตรวจแถว ", " • Check rows ") + q.getJSONArray("bad")
            : "");
  }
}
