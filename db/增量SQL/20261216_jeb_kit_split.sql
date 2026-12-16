-- Apply before deploying JebKitSplitJob. A NULL completed_at reserves the order
-- until the Mabang result is confirmed. Never expire reservations automatically.
CREATE TABLE IF NOT EXISTS jeb_kit_split (
    platform_order_id VARBINARY(1020) NOT NULL,
    started_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at DATETIME NULL,
    PRIMARY KEY (platform_order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
