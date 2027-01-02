package th.co.harngun;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

final class CategoryRepository {
  static String localExpenses(SharedPreferences p) {
    return p.getString("categories", "");
  }

  static List<String> categories(SharedPreferences prefs, String base) {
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

  static List<String> categories(SharedPreferences p) {
    return categories(p, p.getString("groupCategories", "[]"));
  }

  static List<String> incomeCategories(SharedPreferences prefs, String base) {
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

  static List<String> incomeCategories(SharedPreferences p) {
    return incomeCategories(p, p.getString("groupIncomeCategories", "[]"));
  }

  static final String DEFAULT_INCOME_CATEGORIES =
      "เงินเดือน\nโบนัส\nรายได้เสริม\nดอกเบี้ย/ปันผล\nเงินคืน\nอื่น ๆ";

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

  static void cacheIncomeCategories(SharedPreferences p, JSONArray names) {
    p.edit()
        .putString("groupIncomeCategories", names.toString())
        .putBoolean("incomeCategoryApi", true)
        .putLong("incomeCategoriesReceived", System.currentTimeMillis())
        .apply();
  }

  static void receiveCategories(SharedPreferences p, JSONObject response) throws Exception {
    if (response.optJSONArray("categories") != null)
      cacheCategories(p, response.getJSONArray("categories"));
    else p.edit().putBoolean("categoryApi", false).apply();
    if (response.optJSONArray("incomeCategories") != null)
      cacheIncomeCategories(p, response.getJSONArray("incomeCategories"));
    else p.edit().putBoolean("incomeCategoryApi", false).apply();
  }

  static String suggest(SharedPreferences p, String key) {
    return p.getString("defaultCat:" + key, "");
  }

  static void remember(SharedPreferences.Editor edit, String destination, String category) {
    String key = Rules.destinationKey(destination);
    if (key.isEmpty()) return;
    if (category.isEmpty()) edit.remove("defaultCat:" + key);
    else edit.putString("defaultCat:" + key, category);
  }

  static void saveLocal(SharedPreferences p, boolean income, Set<String> values) {
    SharedPreferences.Editor edit =
        p.edit().putString(income ? "incomeCategories" : "categories", String.join("\n", values));
    if (!income)
      for (String key : p.getAll().keySet())
        if (key.startsWith("defaultCat:") && !values.contains(p.getString(key, "")))
          edit.remove(key);
    edit.apply();
  }
}
