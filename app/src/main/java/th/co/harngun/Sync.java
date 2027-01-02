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
      if (forIncome) CategoryRepository.cacheIncomeCategories(p, current);
      else CategoryRepository.cacheCategories(p, current);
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
    return SyncRepository.hasPending(p);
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
      for (String key : p.getAll().keySet())
        if (key.startsWith("conflict-"))
          return I18n.t("ตรวจรายการขัดแย้งก่อนกู้คืน", "Resolve conflicts before restoring");
      java.util.Map<String, JSONObject> merged = new LedgerRepository(p).readView().entries;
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
    return SyncRepository.run(
        p,
        request -> {
          String action = request.getString("action");
          if ("list".equals(action)) return send(p, request);
          return call(
              p.getString("url", ""),
              secret(p.getString("key", ""), false),
              p.getString("member", ""),
              withGroup(p, request));
        });
  }
}
