# CNE 尾程单号和轨迹同步

在 jeecg-system-start 的 application.yml 中配置 cne.ic-id 和 cne.api-token，或设置 CNE_IC_ID、CNE_API_TOKEN 环境变量。请勿提交真实密钥。未配置时任务会在查询订单之前停止。

部署后可导入同目录的 cne_tracking_job.sql，在 Quartz 管理中手动运行验证，再恢复定时调度。默认每小时第 10 分钟执行，脚本初始状态为停用。无需任务参数。

任务按物流渠道关联名称包含 CNE 或递一的物流公司，处理 ERP 已发货的订单，不限店铺和发货日期。已记录 CNE 妥投事件的包裹会跳过。每页 200 单，两次请求之间等待 200 毫秒。

两个接口遇到 HTTP 429 或明确提示请求频繁的业务错误时，最多重试 3 次，分别等待 1、2、4 秒。若 Retry-After 指定更长时间，则按该时间等待（支持秒数和 HTTP 日期）。单次需等待超过 60 秒或重试后仍限流时，本轮任务停止，剩余订单留到下次调度。每次重试重新生成时间戳和签名。

当 tracking_number 为空或是 3A5V 内单号时，用 3A5V 内单号请求 [GetTrackNumber](https://s.apifox.cn/6eba6d59-905d-4587-810b-607358a30aa3/doc-2909534)。核对 Number 后，将 trackingNbr 写入 tracking_number 并保留 internal_tracking_number。无尾程号时等待下轮，两个内单号冲突时跳过并记录错误。

使用尾程号请求英文 [ClientTrack](https://s.apifox.cn/6eba6d59-905d-4587-810b-607358a30aa3/doc-2909539)。按内部单号保存包裹，没有内部单号时使用尾程号。无时区事件时间按应用本地时间解析。轨迹保存失败不回滚已获取的尾程号。清关标记和 Shopify 同步仍由 ShopifySyncJob 负责。
