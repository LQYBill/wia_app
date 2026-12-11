-- Some databases already have this column.
SET @heart_color_ddl = IF(
    EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'shouman_regex'
          AND column_name = 'is_heart_color_regex'
    ),
    'SELECT 1',
    'ALTER TABLE shouman_regex ADD COLUMN is_heart_color_regex VARCHAR(1) NOT NULL DEFAULT ''0'' COMMENT ''是否为爱心颜色解析正则式'''
);
PREPARE heart_color_stmt FROM @heart_color_ddl;
EXECUTE heart_color_stmt;
DEALLOCATE PREPARE heart_color_stmt;
