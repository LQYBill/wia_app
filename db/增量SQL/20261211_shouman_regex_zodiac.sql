ALTER TABLE shouman_regex
    ADD COLUMN is_zodiac_regex VARCHAR(1) NOT NULL DEFAULT '0'
        COMMENT '是否为星座解析正则式' AFTER is_month_regex;
