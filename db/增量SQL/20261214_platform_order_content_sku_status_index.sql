ALTER TABLE platform_order_content
    ADD INDEX idx_poc_sku_id_erp_status (sku_id, erp_status),
    ALGORITHM=INPLACE,
    LOCK=NONE;
