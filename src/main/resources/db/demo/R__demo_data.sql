-- For the local demo only (enabled through FLYWAY_LOCATIONS). The people, phone numbers and IBANs are made up.
-- The subject values match the user ids in docker/keycloak/bank-realm.json.
DO
$$
    DECLARE
        cash    CONSTANT UUID := '00000000-0000-0000-0000-000000000001';
        ayse    CONSTANT UUID := 'a0000000-0000-4000-8000-000000000001';
        mehmet  CONSTANT UUID := 'b0000000-0000-4000-8000-000000000001';
        ayse_1  CONSTANT UUID := 'a0000000-0000-4000-8000-000000000101';
        ayse_2  CONSTANT UUID := 'a0000000-0000-4000-8000-000000000102';
        mehmet_1 CONSTANT UUID := 'b0000000-0000-4000-8000-000000000101';
        deposit_1 CONSTANT UUID := 'd0000000-0000-4000-8000-000000000001';
        deposit_2 CONSTANT UUID := 'd0000000-0000-4000-8000-000000000002';
    BEGIN
        IF EXISTS (SELECT 1 FROM customers WHERE id = ayse) THEN
            RETURN;
        END IF;

        INSERT INTO customers (id, subject, full_name, phone, email)
        VALUES (ayse, '11111111-1111-4111-8111-111111111111', 'Ayşe Yılmaz', '+905550000001', 'ayse@example.com'),
               (mehmet, '22222222-2222-4222-8222-222222222222', 'Mehmet Demir', '+905550000002', 'mehmet@example.com');

        INSERT INTO accounts (id, account_type, customer_id, iban, currency, status, balance)
        VALUES (ayse_1, 'CUSTOMER', ayse, 'TR969999900000000000000101', 'TRY', 'ACTIVE', 10000),
               (ayse_2, 'CUSTOMER', ayse, 'TR699999900000000000000102', 'TRY', 'ACTIVE', 0),
               (mehmet_1, 'CUSTOMER', mehmet, 'TR159999900000000000000201', 'TRY', 'ACTIVE', 500);
        UPDATE accounts SET balance = balance - 10500 WHERE id = cash;

        INSERT INTO transfers (id, transfer_type, from_account_id, to_account_id, amount, currency, description,
                               initiated_by, created_at)
        VALUES (deposit_1, 'OPENING_DEPOSIT', cash, ayse_1, 10000, 'TRY', 'Opening balance', 'system', now()),
               (deposit_2, 'OPENING_DEPOSIT', cash, mehmet_1, 500, 'TRY', 'Opening balance', 'system', now());

        INSERT INTO ledger_entries (transfer_id, account_id, direction, amount, balance_after, created_at)
        VALUES (deposit_1, cash, 'DEBIT', 10000, -10000, now()),
               (deposit_1, ayse_1, 'CREDIT', 10000, 10000, now()),
               (deposit_2, cash, 'DEBIT', 500, -10500, now()),
               (deposit_2, mehmet_1, 'CREDIT', 500, 500, now());
    END
$$;
