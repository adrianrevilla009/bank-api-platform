-- Datos de demostración. El owner_id coincide con el usuario "alice" del realm de Keycloak.
INSERT INTO account (id, owner_id, iban, status, currency, balance, held) VALUES
 ('aaaaaaaa-0000-0000-0000-000000000001', '11111111-1111-1111-1111-111111111111', 'ES9121000418450200051332', 'ACTIVE', 'EUR', 5000.00, 0),
 ('aaaaaaaa-0000-0000-0000-000000000002', '22222222-2222-2222-2222-222222222222', 'ES7921000813610123456789', 'ACTIVE', 'EUR', 1200.00, 0);
INSERT INTO movement (id, account_id, booked_at, amount, direction, description) VALUES
 ('bbbbbbbb-0000-0000-0000-000000000001', 'aaaaaaaa-0000-0000-0000-000000000001', now() - interval '3 days', 2500.00, 'CREDIT', 'Nómina'),
 ('bbbbbbbb-0000-0000-0000-000000000002', 'aaaaaaaa-0000-0000-0000-000000000001', now() - interval '1 day', 45.90, 'DEBIT', 'Supermercado');
