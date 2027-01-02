package th.co.harngun;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import org.json.JSONObject;

// Runs only from the test APK on a disposable emulator. No live group or token is used.
public final class RepositoryInstrumentation extends Instrumentation {
  public void onCreate(Bundle args) {
    super.onCreate(args);
    start();
  }

  private static void check(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }

  public void onStart() {
    Bundle result = new Bundle();
    try {
      Context context = getTargetContext();
      SharedPreferences p = context.getSharedPreferences("ledger", 0);
      check(p.contains("out-upgrade01"), "Missing legacy queue");
      Main main =
          (Main)
              startActivitySync(
                  new Intent(context, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      waitForIdleSync();
      check(main.p == p, "Active group changed");
      LedgerRepository ledger = new LedgerRepository(p);
      check(ledger.readView().pending == 1, "Queue changed");
      check("12.50".equals(ledger.find("upgrade01").getString("amount")), "Amount changed");
      check("Ann".equals(MemberRepository.member(p)), "Member lost");
      check(CategoryRepository.categories(p).contains("Travel"), "Missing category");
      check(RecurringRepository.load(p).size() == 1, "Missing rule");
      check(SlipRepository.pending(main.slips, "photo-test"), "Missing slip");
      for (int tab = 0; tab < 4; tab++) {
        final int index = tab;
        runOnMainSync(
            () -> {
              main.tab = index;
              main.render();
              check(main.body.getChildCount() > 0, "Empty tab " + index);
              check(!hasError(main.body), "Render failed on tab " + index);
            });
      }
      runOnMainSync(main::finish);
      waitForIdleSync();
      SharedPreferences test = context.getSharedPreferences("repository-test", 0);
      test.edit().clear().commit();
      JSONObject entry = ledger.find("upgrade01");
      check(
          new LedgerRepository(test).save(entry, "Cafe", "photo-test", true),
          "Android commit failed");
      check(SlipRepository.receipt(test, "upgrade01").equals("photo-test"), "Missing receipt");
      LedgerRepository.hold(test, entry);
      check(
          LedgerRepository.heldRows(test).size() == 1 && !SyncRepository.hasPending(test),
          "Hold failed");
      check(ledger.readView().pending == 1, "Cross-group write");
      result.putString("result", "JOTGUN_ANDROID_OK");
      finish(Activity.RESULT_OK, result);
    } catch (Throwable error) {
      result.putString("error", android.util.Log.getStackTraceString(error));
      finish(Activity.RESULT_CANCELED, result);
    }
  }

  private static boolean hasError(android.view.View view) {
    if (view instanceof android.widget.TextView) {
      String text = ((android.widget.TextView) view).getText().toString();
      return text.equals(I18n.t("ตรวจข้อมูลรายการในชีต", "Check entry data in Google Sheets"));
    }
    if (view instanceof android.view.ViewGroup) {
      android.view.ViewGroup group = (android.view.ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++)
        if (hasError(group.getChildAt(i))) return true;
    }
    return false;
  }
}
