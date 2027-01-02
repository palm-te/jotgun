package th.co.harngun;

import android.app.job.*;
import android.content.*;
import android.os.PersistableBundle;

// One network-constrained job per group. Do not spin on a conflict or a paused recovery.
public final class RetryJob extends JobService {
  private static boolean queued(SharedPreferences p) {
    if (!p.contains("url") || p.contains("recoveryJob") || p.contains("periodTarget")) return false;
    for (String key : p.getAll().keySet())
      if (key.startsWith("out-") && !p.getBoolean("conflict-" + key.substring(4), false))
        return true;
    return false;
  }

  static void schedule(Context c, String id, SharedPreferences p) {
    if (!queued(p)) return;
    try {
      enqueue(c, id);
    } catch (IllegalStateException | SecurityException ignored) {
      // The foreground poll still owns the durable outbox if scheduling is restricted.
    }
  }

  private static void enqueue(Context c, String id) {
    JobScheduler scheduler = c.getSystemService(JobScheduler.class);
    int number = id.hashCode() & 0x7fffffff;
    if (scheduler.getPendingJob(number) != null) return;
    PersistableBundle extras = new PersistableBundle();
    extras.putString("group", id);
    scheduler.schedule(
        new JobInfo.Builder(number, new ComponentName(c, RetryJob.class))
            .setExtras(extras)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(30000)
            .setBackoffCriteria(30000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .build());
  }

  @Override
  public boolean onStartJob(JobParameters params) {
    Main.network.execute(
        () -> {
          boolean retry = false;
          try {
            String group = params.getExtras().getString("group");
            Groups.Entry entry = Groups.find(this, group);
            if (!group.equals(entry.id)) return;
            SharedPreferences p = Groups.prefs(this, group);
            if (queued(p)) {
              retry = true;
              Sync.run(p);
              retry = queued(p);
            }
          } catch (Exception ignored) {
            // JobScheduler retries with backoff when Google Sheets cannot be reached.
          } finally {
            jobFinished(params, retry);
          }
        });
    return true;
  }

  @Override
  public boolean onStopJob(JobParameters params) {
    return true;
  }
}
