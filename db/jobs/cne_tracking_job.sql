-- Configure cne.ic-id and cne.api-token before enabling this paused job in Quartz.
INSERT INTO sys_quartz_job
(id, create_by, create_time, del_flag, job_class_name, cron_expression, parameter, description, status)
SELECT 'cne-tracking-sync', 'admin', NOW(), 0,
       'org.jeecg.modules.business.domain.job.CNETrackingJob', '0 10 * * * ?',
       '{}', 'CNE 尾程单号及物流轨迹同步', -1
WHERE NOT EXISTS (
    SELECT 1 FROM sys_quartz_job
    WHERE job_class_name = 'org.jeecg.modules.business.domain.job.CNETrackingJob' AND del_flag = 0
);
