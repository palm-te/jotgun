package th.co.harngun;

import static java.nio.charset.StandardCharsets.UTF_8;

import android.content.SharedPreferences;
import android.security.keystore.*;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.security.KeyStore;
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
      for (int j = 0; j < parts.length; j++)
        for (int i = 0; i < before.length(); i++)
          if (parts[j].equals(before.getString(i))) {
            parts[j] = after.getString(i);
            break;
          }
      row.put(k, String.join(",", parts));
    }
  }

  static String request(SharedPreferences p, JSONObject request) throws Exception {
    String url = p.getString("url", ""), token = secret(p.getString("key", ""), false);
    JSONObject res = call(url, token, "", request.put("id", p.getString("sheet", "")));
    if (!res.optBoolean("ok")) return "ไม่สำเร็จ ตรวจชื่อ Gmail และสิทธิ์แชร์ หรือส่งเชิญซ้ำ";
    return (request.getString("action").equals("invite") ? "ส่งคำเชิญแล้ว • " : "บันทึกชื่อแล้ว • ")
        + run(p);
  }

  static void cacheCategories(SharedPreferences p, JSONArray names) throws Exception {
    SharedPreferences.Editor edit = p.edit().putString("groupCategories", names.toString());
    if (names.length() > 0) {
      java.util.Set<String> valid = new java.util.HashSet<>();
      for (int i = 0; i < names.length(); i++) valid.add(names.getString(i));
      for (String key : p.getAll().keySet())
        if (key.startsWith("defaultCat:") && !valid.contains(p.getString(key, "")))
          edit.remove(key);
    }
    edit.apply();
  }

  static String saveCategories(SharedPreferences p, String base, JSONArray names) throws Exception {
    JSONObject result =
        call(
            p.getString("url", ""),
            secret(p.getString("key", ""), false),
            "",
            new JSONObject()
                .put("action", "categories")
                .put("id", p.getString("sheet", ""))
                .put("base", new JSONArray(base))
                .put("categories", names));
    if (result.optBoolean("invalid")) return "ตรวจชื่อหมวดและจำนวนหมวด";
    if (!result.optBoolean("ok") && !result.optBoolean("conflict"))
      return "บันทึกหมวดไม่สำเร็จ • ตรวจสิทธิ์และรุ่น Apps Script";
    cacheCategories(p, result.getJSONArray("categories"));
    return result.optBoolean("conflict")
        ? "สมาชิกแก้หมวดไปแล้ว • เปิดจัดการหมวดอีกครั้ง"
        : "บันทึกหมวดกลุ่มแล้ว";
  }

  static String join(SharedPreferences p, String url, String code) throws Exception {
    JSONObject res = call(url, "", "", new JSONObject().put("action", "join").put("code", code));
    if (!res.optBoolean("ok")) return "ลิงก์หมดอายุหรือใช้แล้ว กรุณาขอลิงก์ใหม่";
    String token = res.getString("token");
    JSONObject list = call(url, token, "", new JSONObject().put("action", "list"));
    if (!list.optBoolean("ok")) return "ตรวจสิทธิ์ Gmail แล้วขอลิงก์ใหม่";
    if (!p.getString("sheet", list.getString("id")).equals(list.getString("id")))
      return "เครื่องนี้เชื่อมกับชีตอื่นแล้ว";
    p.edit()
        .putString("url", url)
        .putString("key", secret(token, true))
        .putString("member", res.getString("member"))
        .putBoolean("linked", true)
        .commit();
    return run(p);
  }

  static String run(SharedPreferences p) throws Exception {
    String url = p.getString("url", ""),
        token = secret(p.getString("key", ""), false),
        member = p.getString("member", "");
    JSONObject q = call(url, token, member, new JSONObject().put("action", "list"));
    if (!q.optBoolean("ok")) return "ตรวจสิทธิ์ Google Sheets หรือขอลิงก์ใหม่จากเจ้าของ";
    String id = q.getString("id");
    if (!id.equals(p.getString("sheet", id))) return "กรุณาใช้ชีตเดิม";
    if (!q.has("owner")) return "โปรดใช้สคริปต์รุ่นเชิญทาง Gmail";
    if (q.has("categories")) cacheCategories(p, q.getJSONArray("categories"));
    else p.edit().remove("groupCategories").apply();
    JSONArray remote = q.getJSONArray("names");
    JSONArray before = new JSONArray(p.getString("names", "[]"));
    SharedPreferences.Editor state =
        p.edit()
            .putString("sheet", id)
            .putString("names", remote.toString())
            .putString("member", q.getString("member"))
            .putBoolean("owner", q.getBoolean("owner"))
            .putString("cache", q.getJSONArray("records").toString());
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
    for (String key : p.getAll().keySet())
      if (key.startsWith("out-")) {
        JSONObject row = new JSONObject(p.getString(key, ""));
        JSONObject result =
            call(
                url,
                token,
                member,
                new JSONObject()
                    .put("action", "save")
                    .put("id", id)
                    .put("record", row)
                    .put("base", row.optString("version")));
        if (result.optBoolean("ok")) sent = true;
        else if (result.optBoolean("conflict"))
          p.edit().putBoolean("conflict-" + row.getString("id"), true).apply();
        else return "บันทึกไม่สำเร็จ ตรวจข้อมูลและขนาดชีต";
      }
    if (sent) q = call(url, token, member, new JSONObject().put("action", "list"));
    JSONArray rows = q.getJSONArray("records");
    SharedPreferences.Editor edit = p.edit().putString("cache", rows.toString());
    for (int i = 0; i < rows.length(); i++) {
      JSONObject r = rows.getJSONObject(i);
      String key = "out-" + r.getString("id");
      if (p.contains(key)) {
        JSONObject local = new JSONObject(p.getString(key, ""));
        if (local.optString("change").equals("")) continue;
        boolean same = true;
        for (String col :
            "date type description amount paid_by split category note status payment_method bank source"
                .split(" ")) if (!local.optString(col).equals(r.optString(col))) same = false;
        if (same) edit.remove(key).remove("conflict-" + r.getString("id"));
      }
    }
    edit.commit();
    return "เชื่อมต่อแล้ว"
        + (q.getJSONArray("bad").length() > 0 ? " • ตรวจแถว " + q.getJSONArray("bad") : "");
  }
}
