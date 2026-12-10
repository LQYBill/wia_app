CREATE TABLE IF NOT EXISTS ws_order_address_retry (
    platform_order_id VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL PRIMARY KEY,
    target_hash CHAR(64) CHARACTER SET ascii NOT NULL
) ENGINE=InnoDB;

-- 部署后导入，在定时任务管理中启用。每 10 分钟执行一次。
INSERT INTO sys_quartz_job
(id, create_by, create_time, del_flag, job_class_name, cron_expression, parameter, description, status)
SELECT 'ws-order-address', 'admin', NOW(), 0,
       'org.jeecg.modules.business.domain.job.WsOrderAddressJob', '0 0/10 * * * ?',
       NULL, '全渠道订单合并备用地址并清空物流渠道（近24小时创建）', -1
WHERE NOT EXISTS (
    SELECT 1 FROM sys_quartz_job
    WHERE job_class_name = 'org.jeecg.modules.business.domain.job.WsOrderAddressJob' AND del_flag = 0
);

UPDATE sys_quartz_job
SET description = '全渠道订单合并备用地址并清空物流渠道（近24小时创建）'
WHERE job_class_name = 'org.jeecg.modules.business.domain.job.WsOrderAddressJob'
  AND description = '威狮订单合并备用地址并清空物流渠道' AND del_flag = 0;
