package com.lrtwjhs.lanjuan.data;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * 索引兜底校准（索引升级第二期，2026-10-31 定案）。
 *
 * <p>第一期（IndexWatcher）只覆盖 App 存活期间的变化；关机期间电脑拷贝、其他应用
 * 在后台写入等漏网事件，交给一个**极其克制**的周期任务差量对齐：
 * 充电 + 设备闲置（深夜 Doze）+ 3 天周期，三者同时满足才会跑；
 * 执行的就是既有 rescan（后台低优先级线程，产出全量后替换索引并落盘）。
 *
 * <p>选 JobScheduler 而非 WorkManager：系统能力完全一致（约束 + 持久化 + 周期），
 * 但零依赖——揽卷无 Gradle，不引 androidx。调度幂等：已登记的 job 不会重复排。
 * minSdk 24 起才支持闲置约束，与项目下限一致，无需版本分支。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class RescanJobService extends JobService {

    /** job id：「LJ」；幂等登记用 */
    private static final int JOB_ID = 0x4C4A;
    /** 周期：3 天（系统最短 15 分钟，不受限） */
    private static final long PERIOD_MS = 3L * 24 * 60 * 60 * 1000;

    /** 幂等登记：已存在同 id job 则跳过；App 启动时调用一次即可 */
    public static void schedule(Context context) {
        JobScheduler scheduler =
                (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null || scheduler.getPendingJob(JOB_ID) != null) {
            return;
        }
        JobInfo info = new JobInfo.Builder(JOB_ID,
                new ComponentName(context, RescanJobService.class))
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build();
        scheduler.schedule(info);
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        // rescan 自带后台线程与快照装载，完成后收尾；被系统杀掉由下个周期自然重试
        IndexStore.get(getApplicationContext()).rescan(getApplicationContext(),
                new IndexStore.Callback() {
                    @Override
                    public void onReady() {
                        jobFinished(params, false);
                    }

                    @Override
                    public void onProgress(int scanned, String currentDir) {
                        // 后台任务无界面，进度忽略
                    }
                });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        // 闲置被抢占时直接放弃本次，等下个 3 天周期即可，不值得重试
        return false;
    }
}
