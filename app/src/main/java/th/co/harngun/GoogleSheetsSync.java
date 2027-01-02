package th.co.harngun;

import static th.co.harngun.I18n.t;

import android.content.SharedPreferences;

final class GoogleSheetsSync {
  private final Main activity;

  GoogleSheetsSync(Main activity) {
    this.activity = activity;
  }

  void sync() {
    if (!activity.p.contains("url")) return;
    String group = Groups.activeId(activity);
    SharedPreferences prefs = activity.p;
    RetryJob.schedule(activity, group, prefs);
    if (Main.syncing) return;
    Main.syncing = true;
    Main.network.execute(
        () -> {
          try {
            String result = Sync.run(prefs);
            if (activity.p == prefs) Main.status = result;
            String remoteName = prefs.getString("groupName", "");
            if (!remoteName.isEmpty())
              Groups.updateName(activity.getApplicationContext(), group, remoteName);
          } catch (Exception e) {
            Main.status =
                t(
                    "ยังไม่ซิงก์ • ตรวจอินเทอร์เน็ตและการตั้งค่า",
                    "Not synced • Check internet and settings");
          }
          activity.runOnUiThread(
              () -> {
                Main.syncing = false;
                activity.render();
              });
        });
  }
}
