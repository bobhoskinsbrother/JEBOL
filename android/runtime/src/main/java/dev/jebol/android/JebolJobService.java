package dev.jebol.android;

import android.app.job.JobParameters;
import android.app.job.JobService;

import dev.jebol.adapter.android.AndroidBackground;
import dev.jebol.domain.host.Fired;
import dev.jebol.domain.host.Firing;

public final class JebolJobService extends JobService {

    @Override
    public boolean onStartJob(JobParameters params) {
        String name = params.getExtras().getString(AndroidBackground.NAME, "");
        InterpreterThreads.start("jebol-scheduled-job", () -> {
            AppSession.dispatch(this, new Fired(Firing.Kind.JOB, name));
            jobFinished(params, false);
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
