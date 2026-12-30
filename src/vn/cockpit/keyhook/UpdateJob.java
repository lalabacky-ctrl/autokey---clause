package vn.cockpit.keyhook;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Android gọi theo hẹn: của Update thì hỏi và tải bản mới, của Voice thì tải phần còn thiếu. Vừa cài bản mới xong thì gọi phần xử lý phím dậy. */
public class UpdateJob extends JobService {
    @Override public boolean onStartJob(final JobParameters params) {
        KeyHook.wake(this);
        if (params.getJobId() == Voice.JOB) {
            if (Voice.prepare(this)) return false; // đủ rồi, thôi hẹn
            jobFinished(params, true);
            return true;
        }
        Update.check(getApplicationContext(), new Update.Done() {
            @Override public void done(boolean ok) { jobFinished(params, !ok); }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        return true; // chưa xong mà bị dừng: lát nữa gọi lại
    }
}
