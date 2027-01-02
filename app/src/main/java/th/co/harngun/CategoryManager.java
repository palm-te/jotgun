package th.co.harngun;

import static th.co.harngun.I18n.t;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;

final class CategoryManager {
  private final Main activity;

  CategoryManager(Main activity) {
    this.activity = activity;
  }

  List<String> categories() {
    return categories(activity.p);
  }

  List<String> categories(SharedPreferences prefs) {
    return categories(prefs, prefs.getString("groupCategories", "[]"));
  }

  List<String> categories(String base) {
    return categories(activity.p, base);
  }

  List<String> categories(SharedPreferences prefs, String base) {
    try {
      JSONArray shared = new JSONArray(base);
      List<String> values = new ArrayList<>();
      for (int i = 0; i < shared.length(); i++) values.add(shared.getString(i));
      if (!values.isEmpty()) return values;
    } catch (JSONException ignored) {
    }

    return new ArrayList<>(
        Arrays.asList(
            prefs
                .getString("categories", "อาหาร\nเดินทาง\nของใช้\nที่พัก\nสุขภาพ\nช้อปปิ้ง\nอื่น ๆ")
                .split("\n")));
  }

  static final String DEFAULT_INCOME_CATEGORIES =
      "เงินเดือน\nโบนัส\nรายได้เสริม\nดอกเบี้ย/ปันผล\nเงินคืน\nอื่น ๆ";

  List<String> incomeCategories() {
    return incomeCategories(activity.p);
  }

  List<String> incomeCategories(SharedPreferences prefs) {
    return incomeCategories(prefs, prefs.getString("groupIncomeCategories", "[]"));
  }

  List<String> incomeCategories(String base) {
    return incomeCategories(activity.p, base);
  }

  List<String> incomeCategories(SharedPreferences prefs, String base) {
    try {
      JSONArray shared = new JSONArray(base);
      List<String> values = new ArrayList<>();
      for (int i = 0; i < shared.length(); i++) values.add(shared.getString(i));
      if (!values.isEmpty()) return values;
    } catch (JSONException ignored) {
    }
    return new ArrayList<>(
        Arrays.asList(prefs.getString("incomeCategories", DEFAULT_INCOME_CATEGORIES).split("\n")));
  }

  void manageCategories() {
    manageCategories(false);
  }

  void manageCategories(boolean forIncome) {
    SharedPreferences prefs = activity.p;
    boolean group = prefs.contains("sheet");
    String groupKey = forIncome ? "groupIncomeCategories" : "groupCategories";
    String apiKey = forIncome ? "incomeCategoryApi" : "categoryApi";
    String localKey = forIncome ? "incomeCategories" : "categories";
    String base = prefs.getString(groupKey, null);
    if (group && (base == null || !prefs.getBoolean(apiKey, true))) {
      activity.ui.toast(
          t(
              "ให้เจ้าของอัปเดต Apps Script แล้วซิงก์อีกครั้ง",
              "Ask the owner to update Apps Script and sync again"));
      return;
    }
    LinearLayout l = activity.ui.col();
    activity.ui.line(
        l,
        t(
            "หนึ่งหมวดต่อบรรทัด • เพิ่ม ลบ หรือเปลี่ยนชื่อได้ รายการที่บันทึกแล้วจะเก็บชื่อเดิม",
            "One category per line • Add, remove, or rename. Saved entries keep their original"
                + " name."),
        14);
    EditText input = new EditText(activity);
    if (group)
      activity.ui.line(
          l,
          t(
                  "สมาชิกทุกคนเพิ่มหมวดได้ • ใช้ร่วมกันสูงสุด 40 หมวด",
                  "Any member can manage categories • Up to 40 shared categories")
              + ("[]".equals(base)
                  ? t(
                      "\nบันทึกครั้งแรกเพื่อใช้รายการนี้ทั้งกลุ่ม",
                      "\nSave once to share this initial list with the group")
                  : ""),
          14);
    List<String> curList =
        forIncome ? incomeCategories(group ? base : "[]") : categories(group ? base : "[]");
    input.setText(String.join("\n", curList));
    input.setMinLines(6);
    input.setGravity(Gravity.TOP);
    l.addView(input, -1, -2);
    if (group && !forIncome) {
      Set<String> old = new LinkedHashSet<>();
      for (SharedPreferences source :
          new SharedPreferences[] {prefs, activity.getSharedPreferences("ledger", 0)}) {
        String local = source.getString(localKey, "");
        if (!local.isEmpty()) old.addAll(Arrays.asList(local.split("\n")));
      }
      old.removeAll(categories(base));
      if (!old.isEmpty())
        activity.ui.button(
            l,
            t(
                "เพิ่มชื่อหมวดเดิมจากเครื่องนี้เพื่อตรวจก่อนแชร์",
                "Import local categories from this device to review"),
            () -> {
              Set<String> merged =
                  new LinkedHashSet<>(Arrays.asList(activity.ui.str(input).split("\n")));
              merged.addAll(old);
              input.setText(String.join("\n", merged));
              activity.ui.toast(
                  t(
                      "ตรวจชื่อหมวดก่อนบันทึก • ทุกคนในกลุ่มจะเห็นชื่อเหล่านี้",
                      "Review names before saving • Everyone in the group will see them"));
            });
    }
    ScrollView form = new ScrollView(activity);
    form.addView(l);
    AlertDialog dialog =
        new AlertDialog.Builder(activity)
            .setTitle(
                forIncome
                    ? t("แก้ไขหมวดรายรับ", "Edit income categories")
                    : t("แก้ไขหมวดรายจ่าย", "Edit expense categories"))
            .setView(form)
            .setPositiveButton(t("บันทึก", "Save"), null)
            .setNegativeButton(t("ยกเลิก", "Cancel"), null)
            .show();
    String[] editingBase = {base};
    String[] initial = {activity.ui.str(input)};
    if (group) {
      SharedPreferences.OnSharedPreferenceChangeListener listener =
          (source, key) -> {
            if (!groupKey.equals(key) || !dialog.isShowing() || !input.isEnabled()) return;
            String latest = prefs.getString(groupKey, null);
            if (latest == null || latest.equals(editingBase[0])) return;
            if (activity.ui.str(input).equals(initial[0])) {
              editingBase[0] = latest;
              initial[0] =
                  String.join("\n", forIncome ? incomeCategories(latest) : categories(latest));
              input.setText(initial[0]);
              activity.ui.toast(t("อัปเดตหมวดจากกลุ่มแล้ว", "Categories updated from group"));
            }
          };
      prefs.registerOnSharedPreferenceChangeListener(listener);
      dialog.setOnDismissListener(d -> prefs.unregisterOnSharedPreferenceChangeListener(listener));
      listener.onSharedPreferenceChanged(prefs, groupKey);
    }
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              Set<String> unique = new LinkedHashSet<>();
              for (String raw : activity.ui.str(input).split("\n")) {
                String name = raw.trim();
                if (name.isEmpty()) continue;
                if (name.length() > 60 || !unique.add(name)) {
                  input.setError(
                      t(
                          "กรอกชื่อไม่ซ้ำ ไม่เกิน 60 ตัวอักษร",
                          "Enter unique names up to 60 characters"));
                  return;
                }
              }
              if (unique.isEmpty()) {
                input.setError(t("เพิ่มอย่างน้อยหนึ่งหมวด", "Add at least one category"));
                return;
              }
              if (group) {
                if (unique.size() > 40) {
                  input.setError(t("สูงสุด 40 หมวด", "Maximum 40 categories"));
                  return;
                }
                if (Main.syncing) {
                  activity.ui.toast(t("กรุณารอซิงก์เสร็จ", "Please wait for sync to finish"));
                  return;
                }
                dialog.setCancelable(false);
                dialog.getButton(-1).setEnabled(false);
                dialog.getButton(-2).setEnabled(false);
                input.setEnabled(false);
                Main.syncing = true;
                Main.network.execute(
                    () -> {
                      Sync.CategoryResult message;
                      try {
                        message =
                            Sync.saveCategories(
                                prefs, editingBase[0], new JSONArray(unique), forIncome);
                      } catch (Exception ex) {
                        message = Sync.CategoryResult.UNKNOWN;
                      }
                      Sync.CategoryResult outcome = message;
                      String result = outcome.message();
                      activity.runOnUiThread(
                          () -> {
                            Main.syncing = false;
                            Main.status = result;
                            if (activity.isDestroyed() || activity.isFinishing()) return;
                            if (outcome == Sync.CategoryResult.SAVED) {
                              dialog.dismiss();
                              activity.ui.toast(result);
                            } else {
                              dialog.setCancelable(true);
                              boolean stale =
                                  !editingBase[0].equals(prefs.getString(groupKey, null));
                              dialog.getButton(-1).setEnabled(!stale);
                              dialog.getButton(-2).setEnabled(true);
                              input.setEnabled(true);
                              input.setError(result);
                              input.requestFocus();
                            }
                            activity.render();
                          });
                    });
                return;
              }
              SharedPreferences.Editor edit =
                  activity.p.edit().putString(localKey, String.join("\n", unique));
              if (!forIncome) {
                for (String key : activity.p.getAll().keySet())
                  if (key.startsWith("defaultCat:")
                      && !unique.contains(activity.p.getString(key, ""))) edit.remove(key);
              }
              edit.apply();
              dialog.dismiss();
              activity.render();
            });
  }
}
