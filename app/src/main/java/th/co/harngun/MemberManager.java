package th.co.harngun;

import static th.co.harngun.I18n.t;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

final class MemberManager {
  private final Main activity;

  MemberManager(Main activity) {
    this.activity = activity;
  }

  String[] names() {
    return names(activity.p);
  }

  String[] names(SharedPreferences prefs) {
    try {
      JSONArray data = new JSONArray(prefs.getString("names", "[\"ฉัน\",\"เพื่อน\"]"));
      String[] values = new String[data.length()];
      for (int i = 0; i < values.length; i++) values[i] = data.getString(i);
      return values;
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }

  void invite(String previous) {
    LinearLayout l = activity.ui.col();
    boolean adding = previous.isEmpty();
    EditText name = activity.ui.field(l, t("ชื่อสมาชิก", "Member name"), previous);
    EditText email =
        adding
            ? activity.ui.field(
                l,
                t(
                    "Gmail ที่จะได้รับสิทธิ์แก้ไขชีตและลิงก์เข้าแอป",
                    "Gmail to receive sheet edit access & app invite link"),
                "")
            : null;
    if (adding) email.setInputType(33);
    AlertDialog d =
        new AlertDialog.Builder(activity)
            .setView(l)
            .setTitle(
                adding
                    ? t("เชิญสมาชิก / ส่งซ้ำ", "Invite / Resend invite")
                    : t("เปลี่ยนชื่อรวมถึงรายการเดิม", "Rename member & past entries"))
            .setPositiveButton(
                adding ? t("แชร์และส่งอีเมล", "Share & send email") : t("บันทึก", "Save"), null)
            .setNegativeButton(t("ยกเลิก", "Cancel"), null)
            .show();
    d.getButton(-1)
        .setOnClickListener(
            v -> {
              String n = activity.ui.str(name),
                  address = adding ? activity.ui.str(email).toLowerCase(Locale.ROOT) : "";
              if (!n.matches("[\\p{L}\\p{M}][\\p{L}\\p{M}\\p{N} ._-]{0,29}")) {
                name.setError(
                    t(
                        "ใช้ชื่อที่ขึ้นต้นด้วยตัวอักษร ไม่เกิน 30 ตัว",
                        "Start with a letter, up to 30 characters"));
                return;
              }
              if (adding && !address.matches("[a-z0-9][a-z0-9._+-]*@gmail[.]com")) {
                email.setError(t("ตรวจ Gmail", "Check Gmail address"));
                return;
              }
              if (Main.syncing) {
                activity.ui.toast(t("กรุณารอซิงก์เสร็จ", "Please wait for sync to finish"));
                return;
              }
              d.dismiss();
              activity.task(
                  () ->
                      Sync.request(
                          activity.p,
                          new JSONObject()
                              .put("action", adding ? "invite" : "rename")
                              .put("previous", previous)
                              .put("name", n)
                              .put("email", address)));
            });
  }

  void accept(Uri uri) {
    if (uri == null) return;
    String deployment = "", code = "";
    boolean isHub = false;
    if ("harngun".equals(uri.getScheme())
        && ("join".equals(uri.getHost()) || "hub".equals(uri.getHost()))
        && uri.getPathSegments().size() == 2) {
      isHub = "hub".equals(uri.getHost());
      deployment = uri.getPathSegments().get(0);
      code = uri.getPathSegments().get(1);
    } else if ("https".equals(uri.getScheme())
        && "script.google.com".equals(uri.getHost())
        && uri.getPath().matches("/macros/s/[a-zA-Z0-9_-]+/exec")) {
      deployment = uri.getPathSegments().get(2);
      String hubParam = uri.getQueryParameter("hub");
      if (hubParam != null && !hubParam.isEmpty()) {
        isHub = true;
        code = hubParam;
      } else {
        code = uri.getQueryParameter("join");
      }
    }
    if (!deployment.matches("[a-zA-Z0-9_-]+") || code == null || !code.matches("[a-f0-9-]{72}")) {
      activity.ui.toast(t("ลิงก์ไม่ถูกต้อง", "Invalid link"));
      return;
    }
    String url = "https://script.google.com/macros/s/" + deployment + "/exec", ticket = code;
    boolean hubLink = isHub;
    new AlertDialog.Builder(activity)
        .setTitle(
            hubLink
                ? t("เชื่อมต่อ Personal Hub", "Connect Personal Hub")
                : t("เข้ากลุ่มจดกัน", "Join JotGun group"))
        .setMessage(
            hubLink
                ? t(
                    "เชื่อม Personal Hub เพื่อสร้างหลายกลุ่ม เลือกโฟลเดอร์ Google Drive"
                        + " และแยกไฟล์ชีตได้จากในแอป",
                    "Connect Personal Hub to create multiple groups, choose Google Drive folders,"
                        + " and manage separate sheets in-app")
                : t(
                    "ยืนยันคำเชิญจากเจ้าของกลุ่มที่คุณรู้จักเพื่อเชื่อมกับ Google Sheets",
                    "Confirm the invite from a group owner you know to connect to Google Sheets"))
        .setPositiveButton(
            hubLink ? t("เชื่อมต่อ", "Connect") : t("เข้าร่วม", "Join"),
            (d, w) ->
                activity.task(
                    () -> {
                      String result =
                          hubLink
                              ? Sync.joinHub(activity.getApplicationContext(), url, ticket)
                              : Sync.joinGroup(activity.getApplicationContext(), url, ticket);
                      activity.runOnUiThread(
                          () -> {
                            activity.p = Groups.prefs(activity, Groups.activeId(activity));
                            activity.entryLimit = 100;
                            activity.render();
                          });
                      return result;
                    }))
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void paste() {
    LinearLayout l = activity.ui.col();
    EditText link =
        activity.ui.field(
            l,
            t("วางลิงก์เชิญกลุ่ม หรือ ลิงก์ Personal Hub", "Paste group invite or Hub link"),
            "");
    new AlertDialog.Builder(activity)
        .setTitle(t("วางลิงก์เชื่อมต่อ", "Paste link"))
        .setView(l)
        .setPositiveButton(
            t("เปิดลิงก์", "Open link"), (d, w) -> accept(Uri.parse(activity.ui.str(link))))
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void openGroupSwitcher() {
    LinearLayout l = activity.ui.col();
    String curId = Groups.activeId(activity);
    List<Groups.Entry> all = Groups.list(activity);
    AlertDialog[] dlgRef = {null};
    for (Groups.Entry g : all) {
      boolean active = g.id.equals(curId);
      LinearLayout item = activity.ui.row();
      item.setPadding(
          activity.ui.dp(12), activity.ui.dp(11), activity.ui.dp(12), activity.ui.dp(11));
      activity.ui.style(
          item, active ? 0xffcdeee4 : 0xfff4f8f6, 18, active ? 0xff006b5b : 0xffe3ece8);
      TextView nm = new TextView(activity);
      nm.setText((active ? "✓  " : "") + g.name);
      nm.setTextSize(14.5f);
      nm.setTextColor(active ? 0xff005144 : 0xff141d1a);
      nm.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
      item.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
      activity.ui.badge(
          item,
          g.isLocal ? t("ในเครื่อง", "Local") : "Sheets",
          g.isLocal ? 0xffe8f1ed : 0xffe6f4ef,
          g.isLocal ? 0xff46534e : 0xff006b5b);
      item.setOnClickListener(
          v -> {
            if (Main.syncing) {
              activity.ui.toast(t("รอซิงก์เสร็จก่อน", "Please wait for sync to finish"));
              return;
            }
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            Groups.setActive(activity, g.id);
            activity.p = Groups.prefs(activity, g.id);
            Main.status = "";
            activity.resetViewFilters();
            activity.render();
            activity.sheets.sync();
          });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
      lp.setMargins(0, activity.ui.dp(3), 0, activity.ui.dp(5));
      l.addView(item, lp);
    }
    activity.ui.button(
        l,
        t("＋ สร้างกลุ่ม", "＋ New group"),
        () -> {
          if (dlgRef[0] != null) dlgRef[0].dismiss();
          if (Groups.hasHub(activity)) createGroupDialog();
          else setupHubWizard();
        });
    activity.ui.tonalButton(
        l,
        t("วางลิงก์", "Paste link"),
        () -> {
          if (dlgRef[0] != null) dlgRef[0].dismiss();
          paste();
        });
    ScrollView sv = new ScrollView(activity);
    sv.addView(l);
    dlgRef[0] =
        new AlertDialog.Builder(activity)
            .setTitle(t("สลับกลุ่ม", "Switch group"))
            .setView(sv)
            .setNegativeButton(t("ปิด", "Close"), null)
            .show();
  }

  void setupHubWizard() {
    LinearLayout l = activity.ui.col();
    activity.ui.muted(
        l,
        t(
            "ตั้งค่า Personal Hub แค่ครั้งเดียว หลังจากนั้นสร้างได้หลายกลุ่ม เลือกโฟลเดอร์ Google"
                + " Drive เก็บชีตแยกไฟล์ และปิดรอบขึ้นชีตใหม่ได้จากในแอปเลย:\n\n"
                + "1. เปิด script.google.com วาง backend/Code.gs รุ่นล่าสุดแล้วบันทึก\n"
                + "2. กด Deploy → New deployment → Web app (Execute as Me / Anyone)\n"
                + "3. เลือกฟังก์ชัน setupHub แล้วกด Run (ระบบจะส่งลิงก์เข้า Gmail ของคุณ)\n"
                + "4. แตะลิงก์ในอีเมล หรือคัดลอกมาวางด้านล่าง",
            "Set up Personal Hub once to create unlimited groups, choose Google Drive folders, and"
                + " roll over sheets from the app:\n\n"
                + "1. Open script.google.com, paste the latest backend/Code.gs and Save\n"
                + "2. Deploy → New deployment → Web app (Execute as Me / Anyone)\n"
                + "3. Run function setupHub (sends a one-time link to your Gmail)\n"
                + "4. Tap the email link or paste it below"),
        13);
    activity.ui.button(
        l,
        t("เปิด Apps Script", "Open Apps Script"),
        () ->
            activity.startActivity(
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://script.google.com/"))));
    activity.ui.tonalButton(l, t("วางลิงก์ Personal Hub", "Paste Hub link"), this::paste);
    if (Groups.hasHub(activity))
      activity.ui.subtleButton(
          l,
          t("ยกเลิกการเชื่อม Hub", "Disconnect Hub"),
          () -> {
            Groups.clearHub(activity);
            activity.render();
            activity.ui.toast(t("ยกเลิกการเชื่อม Hub แล้ว", "Hub disconnected"));
          });
    ScrollView sv = new ScrollView(activity);
    sv.addView(l);
    new AlertDialog.Builder(activity)
        .setTitle(t("ตั้งค่า Personal Hub", "Personal Hub setup"))
        .setView(sv)
        .setNegativeButton(t("ปิด", "Close"), null)
        .show();
  }

  void createGroupDialog() {
    activity.ui.toast(t("กำลังโหลดโฟลเดอร์ Google Drive…", "Loading Google Drive folders…"));
    Main.network.execute(
        () -> {
          List<String[]> folders;
          try {
            folders = Sync.listFolders(activity.getApplicationContext());
          } catch (Exception e) {
            folders = Collections.singletonList(new String[] {"root", "My Drive"});
          }
          List<String[]> finalFolders = folders;
          activity.runOnUiThread(
              () -> {
                if (activity.isDestroyed() || activity.isFinishing()) return;
                LinearLayout l = activity.ui.col();
                EditText gName =
                    activity.ui.field(
                        l,
                        t("ชื่อกลุ่ม (จะเป็นชื่อไฟล์ Google Sheets)", "Group name (Sheet title)"),
                        "");
                gName.setHint(t("เช่น ค่าบ้าน, ทริปญี่ปุ่น", "e.g. Home, Japan Trip"));
                EditText ownerName =
                    activity.ui.field(
                        l, t("ชื่อของคุณในกลุ่มนี้", "Your name in this group"), member());
                String[] fIds = new String[finalFolders.size()];
                String[] fNames = new String[finalFolders.size()];
                for (int i = 0; i < finalFolders.size(); i++) {
                  fIds[i] = finalFolders.get(i)[0];
                  fNames[i] = finalFolders.get(i)[1];
                }
                Spinner folderSpin =
                    activity.ui.select(
                        l,
                        t("โฟลเดอร์ Google Drive ที่เก็บชีต", "Google Drive folder"),
                        fIds,
                        fNames,
                        fIds[0]);
                AlertDialog dlg =
                    new AlertDialog.Builder(activity)
                        .setTitle(t("สร้างกลุ่มใหม่", "Create new group"))
                        .setView(l)
                        .setPositiveButton(t("สร้างกลุ่ม", "Create"), null)
                        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
                        .show();
                dlg.getButton(-1)
                    .setOnClickListener(
                        v -> {
                          String gn = activity.ui.str(gName), on = activity.ui.str(ownerName);
                          if (gn.isEmpty() || gn.length() > 60) {
                            gName.setError(
                                t(
                                    "กรอกชื่อกลุ่มไม่เกิน 60 ตัว",
                                    "Enter group name (max 60 chars)"));
                            return;
                          }
                          if (!on.matches("[\\p{L}\\p{M}][\\p{L}\\p{M}\\p{N} ._-]{0,29}")) {
                            ownerName.setError(
                                t(
                                    "ขึ้นต้นด้วยตัวอักษร ไม่เกิน 30 ตัว",
                                    "Start with a letter, up to 30 chars"));
                            return;
                          }
                          String fId = fIds[folderSpin.getSelectedItemPosition()];
                          dlg.dismiss();
                          activity.task(
                              () -> {
                                String res =
                                    Sync.createGroup(activity.getApplicationContext(), gn, on, fId);
                                activity.runOnUiThread(
                                    () -> {
                                      activity.p =
                                          Groups.prefs(activity, Groups.activeId(activity));
                                      activity.entryLimit = 100;
                                      activity.render();
                                    });
                                return res;
                              });
                        });
              });
        });
  }

  void migrateLegacyDialog() {
    LinearLayout l = activity.ui.col();
    activity.ui.muted(
        l,
        t(
            "ย้ายกลุ่มเดิมเข้าสู่ Personal Hub โดยใช้ไฟล์ Google Sheets เดิม"
                + " ข้อมูลและหมวดหมู่เดิมอยู่ครบ 100%"
                + " สมาชิกทุกคนใช้งานต่อได้ทันทีโดยไม่ต้องส่งลิงก์เชิญใหม่\n\n"
                + "ปลดล็อก: ขึ้นชีตใหม่เมื่อใกล้เต็ม 5,000 แถว, สร้างหลายกลุ่ม และเลือกโฟลเดอร์"
                + " Google Drive",
            "Moves this legacy group into Personal Hub using your exact same Google Sheet. All data"
                + " and categories stay intact, and members continue syncing automatically with no"
                + " re-invite needed.\n\n"
                + "Unlocks: in-app sheet rollover at 5,000 rows, multiple groups, and Drive folder"
                + " selection."),
        13);
    String curName = Groups.active(activity).name;
    EditText nameField = activity.ui.field(l, t("ชื่อกลุ่ม", "Group name"), curName);
    activity.ui.muted(
        l,
        t(
            "หมายเหตุ: ต้องอัปเดตและ Deploy ไฟล์ Code.gs รุ่นล่าสุด (0.5.9+) ก่อนกดย้าย",
            "Note: Requires deploying the latest Code.gs (0.5.9+) first."),
        12);
    new AlertDialog.Builder(activity)
        .setTitle(t("ย้ายเข้า Personal Hub", "Move to Personal Hub"))
        .setView(l)
        .setPositiveButton(
            t("ย้ายเลย", "Move now"),
            (d, w) -> {
              String nn =
                  activity.ui.str(nameField).isEmpty() ? curName : activity.ui.str(nameField);
              activity.task(() -> Sync.migrateLegacyToHub(activity, activity.p, nn));
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void renameGroupDialog() {
    LinearLayout l = activity.ui.col();
    activity.ui.muted(
        l,
        t(
            "ชื่อกลุ่มใหม่จะซิงก์ไปแสดงบนเครื่องสมาชิกทุกคนในกลุ่มอัตโนมัติ",
            "The new group name will sync to all group members automatically."),
        13);
    String curName = Groups.active(activity).name;
    EditText nameField = activity.ui.field(l, t("ชื่อกลุ่มใหม่", "New group name"), curName);
    CheckBox renameFile = new CheckBox(activity);
    renameFile.setText(
        t("เปลี่ยนชื่อไฟล์ Google Sheets ตามด้วย", "Also rename Google Sheets file"));
    renameFile.setChecked(true);
    l.addView(renameFile);
    new AlertDialog.Builder(activity)
        .setTitle(t("เปลี่ยนชื่อกลุ่ม", "Rename group"))
        .setView(l)
        .setPositiveButton(
            t("บันทึก", "Save"),
            (d, w) -> {
              String nn = activity.ui.str(nameField);
              if (nn.isEmpty()) {
                activity.ui.toast(t("กรุณากรอกชื่อกลุ่ม", "Please enter a group name"));
                return;
              }
              boolean alsoSheet = renameFile.isChecked();
              activity.task(() -> Sync.renameGroup(activity, activity.p, nn, alsoSheet));
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void localNames() {
    LinearLayout l = activity.ui.col();
    String[] original = names();
    EditText[] fields = new EditText[5];
    for (int i = 0; i < 5; i++)
      fields[i] =
          activity.ui.field(
              l,
              i == 0 ? t("ชื่อของฉัน", "My name") : t("ชื่อเพื่อน " + i, "Friend " + i + " name"),
              i < original.length ? original[i] : "");
    ScrollView sv = new ScrollView(activity);
    sv.addView(l);
    new AlertDialog.Builder(activity)
        .setTitle(t("แก้ไขชื่อ", "Edit names"))
        .setView(sv)
        .setPositiveButton(
            t("บันทึก", "Save"),
            (d, w) -> {
              try {
                JSONArray next = new JSONArray(), before = new JSONArray(Arrays.asList(original));
                Set<String> seen = new HashSet<>();
                for (int i = 0; i < 5; i++) {
                  String n = activity.ui.str(fields[i]);
                  if (n.isEmpty() && i >= original.length) continue;
                  if (!n.matches("[\\p{L}\\p{M}][\\p{L}\\p{M}\\p{N} ._-]{0,29}")
                      || !seen.add(n.toLowerCase(Locale.ROOT))) throw new Exception();
                  next.put(n);
                }
                SharedPreferences.Editor e = activity.p.edit();
                for (String k : activity.p.getAll().keySet())
                  if (k.startsWith("out-")) {
                    JSONObject r = new JSONObject(activity.p.getString(k, ""));
                    Sync.remap(r, before, next);
                    e.putString(k, r.toString());
                  }
                e.putString("names", next.toString())
                    .putString("member", next.getString(0))
                    .apply();
                activity.render();
              } catch (Exception ex) {
                activity.ui.toast(t("ตั้งชื่อให้ครบและไม่ซ้ำกัน", "Enter valid, unique names"));
              }
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  String member() {
    return member(activity.p);
  }

  String member(SharedPreferences prefs) {
    return prefs.getString("member", names(prefs)[0]);
  }
}
