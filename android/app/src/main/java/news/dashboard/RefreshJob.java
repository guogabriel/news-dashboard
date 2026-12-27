package news.dashboard;

import android.app.job.*;
import android.content.*;

/** Loads the news about every 30 minutes, also after a restart of the phone. */
public class RefreshJob extends JobService {
    static void schedule(Context c) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        ComponentName me = new ComponentName(c, RefreshJob.class);
        if (jobs.getPendingJob(1) == null) jobs.schedule(new JobInfo.Builder(1, me).setPeriodic(30 * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
        if (!News.read(c).has("items")) jobs.schedule(new JobInfo.Builder(2, me).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());   // the first picture should not wait
    }

    @Override public boolean onStartJob(JobParameters p) {
        new Thread(() -> {
            boolean ok = News.refresh(this);
            NewsWidget.draw(this);
            jobFinished(p, !ok && p.getJobId() == 2);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return p.getJobId() == 2; }
}
