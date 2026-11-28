package org.jebol.android;

import android.app.job.JobParameters;
import android.app.job.JobService;

import org.jebol.adapter.android.AndroidBackground;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;

public final class JebolJobService extends JobService {

    @Override
    public boolean onStartJob(JobParameters params) {
        String name = params.getExtras().getString(AndroidBackground.NAME, "");
        InterpreterThreads.start("jebol-scheduled-job", () -> {
            HeadlessFiring.deliver(this, new Fired(Firing.Kind.JOB, name));
            jobFinished(params, false);
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
