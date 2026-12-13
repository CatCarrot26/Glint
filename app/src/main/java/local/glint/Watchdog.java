package local.glint;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

public final class Watchdog extends JobService {
    private static final int JOB_ID = 41;
    private static final long PERIOD = 900000;

    static void schedule(Context context) {
        JobScheduler jobScheduler = (JobScheduler) context.getSystemService(JobScheduler.class);
        if (jobScheduler == null || jobScheduler.getPendingJob(JOB_ID) != null) {
            return;
        }
        jobScheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, (Class<?>) Watchdog.class)).setPeriodic(PERIOD).setPersisted(true).build());
    }

    static void cancel(Context context) {
        JobScheduler jobScheduler = (JobScheduler) context.getSystemService(JobScheduler.class);
        if (jobScheduler != null) {
            jobScheduler.cancel(JOB_ID);
        }
    }

    @Override
    public boolean onStartJob(JobParameters jobParameters) {
        if (!UsbAwakeService.isRunning() && UsbAwakeService.hasEnabledMode(this)) {
            try {
                startForegroundService(new Intent(this, (Class<?>) UsbAwakeService.class));
                return false;
            } catch (IllegalStateException e) {
                return false;
            } catch (SecurityException e2) {
                return false;
            }
        }
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters jobParameters) {
        return false;
    }
}
