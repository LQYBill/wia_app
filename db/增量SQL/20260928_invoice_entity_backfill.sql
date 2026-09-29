-- Run before removing legacy invoice columns from client.
-- Review the first result set: clients without an invoice entity will receive one.
SELECT c.id, c.internal_code, c.invoice_entity
FROM client c
WHERE NOT EXISTS (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id);

-- Preserve existing invoice entities. Only clients with none receive a copy of
-- their legacy invoice details; a later run is safe because of NOT EXISTS.
INSERT INTO invoice_entity (
    id, client_id, invoice_entity, email, phone, street_number, street_name,
    additional_address, postcode, city, country, currency, company_id_type,
    company_id_value, ioss_number, vat_percentage, active, is_default,
    create_time, create_by
)
SELECT REPLACE(UUID(), '-', ''), c.id, c.invoice_entity, c.email, c.phone,
       c.street_number, c.street_name, c.additional_address, c.postcode,
       c.city, c.country, c.currency, c.company_id_type, c.company_id_value,
       c.ioss_number, c.vat_percentage, '1', '1', NOW(), 'migration'
FROM client c
WHERE NOT EXISTS (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id)
  AND NULLIF(TRIM(c.invoice_entity), '') IS NOT NULL;

-- This must return zero rows before a later schema migration drops client columns.
SELECT c.id, c.internal_code
FROM client c
WHERE NOT EXISTS (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id);

-- Review rows with legacy values that were never copied to any invoice entity.
SELECT c.id, c.internal_code, c.email, c.phone, c.street_number,
       c.street_name, c.additional_address, c.postcode, c.city,
       c.country, c.currency, c.company_id_type, c.company_id_value,
       c.ioss_number, c.vat_percentage
FROM client c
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
           (SELECT 1 FROM invoice_entity ie WHERE ie.client_id = c.id AND ie.vat_percentage IS NOT NULL));
