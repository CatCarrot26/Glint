package local.glint;

import android.app.job.*;
import android.content.*;

/** One recovery attempt after a denied start or unexpected service teardown. */
public final class Watchdog extends JobService {
    private static final int JOB_ID = 41;

    static void retry(Context context) {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (jobs.getPendingJob(JOB_ID) != null) return;
        jobs.schedule(new JobInfo.Builder(JOB_ID,new ComponentName(context,Watchdog.class))
                .setMinimumLatency(30_000).build());
    }

    static void cancel(Context context) {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (jobs.getPendingJob(JOB_ID) != null) jobs.cancel(JOB_ID);
    }

    @Override public boolean onStartJob(JobParameters params) {
        AwakeMonitor.sync(this);
        return false;
    }

    @Override public boolean onStopJob(JobParameters params) { return false; }
}
