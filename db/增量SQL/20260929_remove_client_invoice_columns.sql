-- Run 20260928_invoice_entity_backfill.sql and deploy the matching application
-- version before this schema change. Keep a database backup for rollback.
-- Abort if a client still has no invoice entity or the selected entity has no name.
DROP PROCEDURE IF EXISTS assert_client_invoice_entity_ready;
DELIMITER $$
CREATE PROCEDURE assert_client_invoice_entity_ready()
BEGIN
    IF EXISTS (
        SELECT 1 FROM client c
        WHERE NOT EXISTS (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id)
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'client without invoice_entity; run backfill first';
    END IF;
    IF EXISTS (
        SELECT 1 FROM client c
        WHERE NOT EXISTS (
            SELECT 1 FROM invoice_entity ie
            WHERE ie.id = (
                SELECT choice.id FROM invoice_entity choice
                WHERE choice.client_id = c.id
                ORDER BY choice.is_default DESC, choice.create_time DESC, choice.id DESC
                LIMIT 1
            )
            AND NULLIF(TRIM(ie.invoice_entity), '') IS NOT NULL
            AND NULLIF(TRIM(ie.currency), '') IS NOT NULL
        )
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'client without a named invoice entity and currency';
    END IF;
    IF EXISTS (
        SELECT 1 FROM purchase_order po
        LEFT JOIN invoice_entity ie ON ie.id = po.invoice_entity_id AND ie.client_id = po.client_id
        WHERE NULLIF(po.invoice_entity_id, '') IS NOT NULL AND ie.id IS NULL
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'purchase_order references a missing invoice entity';
    END IF;
    IF EXISTS (
        SELECT 1 FROM client c
        WHERE (NULLIF(TRIM(c.email), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.email), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.phone), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.phone), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.street_number), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.street_number), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.street_name), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.street_name), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.additional_address), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.additional_address), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.postcode), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.postcode), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.city), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.city), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.country), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.country), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.currency), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.currency), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.company_id_type), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.company_id_type), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.company_id_value), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.company_id_value), '') IS NOT NULL))
           OR (NULLIF(TRIM(c.ioss_number), '') IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND NULLIF(TRIM(ie.ioss_number), '') IS NOT NULL))
           OR (c.vat_percentage IS NOT NULL AND NOT EXISTS
                   (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND ie.vat_percentage IS NOT NULL))
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'legacy invoice details missing from invoice_entity';
    END IF;
END$$
DELIMITER ;

CALL assert_client_invoice_entity_ready();
DROP PROCEDURE assert_client_invoice_entity_ready;

ALTER TABLE client
    DROP COLUMN invoice_entity,
    DROP COLUMN email,
    DROP COLUMN phone,
    DROP COLUMN street_number,
    DROP COLUMN street_name,
    DROP COLUMN additional_address,
    DROP COLUMN postcode,
    DROP COLUMN city,
    DROP COLUMN country,
    DROP COLUMN currency,
    DROP COLUMN company_id_type,
    DROP COLUMN company_id_value,
    DROP COLUMN ioss_number,
    DROP COLUMN vat_percentage;
