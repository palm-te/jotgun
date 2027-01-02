package th.co.harngun;

import android.content.SharedPreferences;
import java.io.IOException;
import java.util.*;
import org.json.*;

final class SyncRepository {
  interface Transport {
    JSONObject send(JSONObject request) throws Exception;
  }

  static boolean queued(SharedPreferences p) {
    if (!p.contains("url") || p.contains("recoveryJob") || p.contains("periodTarget")) return false;
    for (String key : p.getAll().keySet())
      if (key.startsWith("out-") && !p.getBoolean("conflict-" + key.substring(4), false))
        return true;
    return false;
  }

  static boolean hasPending(SharedPreferences p) {
    for (String key : p.getAll().keySet())
      if (key.startsWith("out-") || key.startsWith("conflict-")) return true;
    return p.contains("recoveryJob");
  }

  static String run(SharedPreferences p, Transport transport) throws Exception {
    synchronized (p) {
      p.edit().putBoolean("syncOk", false).apply();
      try {
        return syncLedger(p, transport);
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

  static String syncLedger(SharedPreferences p, Transport transport) throws Exception {
    LedgerRepository repo = new LedgerRepository(p);
    if (p.contains("recoveryJob")) return I18n.t("กดกู้ชีตเพื่อทำต่อ", "Tap Recover to resume");
    String hubGroup = p.getString("hubGroup", "");
    JSONObject q = repo.fetch(transport);
    if (!q.optBoolean("ok"))
      return Sync.errorMessage(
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
    CategoryRepository.receiveCategories(p, q);
    JSONArray remote = q.getJSONArray("names");
    JSONArray before = new JSONArray(p.getString("names", "[]"));
    SharedPreferences.Editor state =
        repo.stage(q)
            .remove("periodTarget")
            .putString("sheet", id)
            .putBoolean("owner", q.getBoolean("owner"))
            .putInt("maxRows", q.optInt("maxRows", 500));
    if (hubGroup.isEmpty() && !remoteGroup.isEmpty()) {
      hubGroup = remoteGroup;
      state.putString("hubGroup", remoteGroup);
    }
    if (q.has("archives")) state.putString("archives", q.getJSONArray("archives").toString());
    if (!q.optString("groupName").isEmpty()) state.putString("groupName", q.optString("groupName"));
    MemberRepository.stageRoster(p, state, before, remote, q.getString("member"));
    if (!state.commit()) throw new IOException();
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
            transport.send(
                new JSONObject().put("action", "saveBatch").put("id", id).put("records", batch));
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
            transport.send(
                new JSONObject()
                    .put("action", "save")
                    .put("id", id)
                    .put("record", row)
                    .put("base", row.optString("version")));
        if (result.optBoolean("ok")) sent = true;
        else if (result.optBoolean("conflict"))
          p.edit().putBoolean("conflict-" + row.getString("id"), true).apply();
        else
          return I18n.t(
              "บันทึกไม่สำเร็จ ตรวจข้อมูลและขนาดชีต", "Save failed. Check data and sheet size.");
      }
    }
    if (sent) {
      q = repo.fetch(transport);
      if (!q.optBoolean("ok") || !id.equals(q.optString("id")))
        return I18n.t("ตรวจสิทธิ์และชีตปลายทาง", "Check permissions and target sheet");
      CategoryRepository.receiveCategories(p, q);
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
    if (!edit.commit()) throw new IOException();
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
