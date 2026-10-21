-- 2026-10-21 — Cuenta para fiar en todos los clientes
--
-- Desde esta versión, todo cliente que se registra en la app nace con su cuenta corriente
-- (activa, sin deuda y sin tope de crédito; el tope se ajusta en Cuentas Corrientes). Antes no
-- se creaba, y un cliente dado de alta desde la pantalla no podía comprar fiado ("El cliente no
-- tiene cuenta corriente habilitada"). Este script crea la cuenta que les falta a los clientes
-- ya registrados. Los que ya tenían cuenta no se tocan.
--
-- La cuenta queda a nombre del primer administrador activo (es quien "la habilitó").
-- Idempotente: solo crea cuentas para clientes que no tienen ninguna; correrlo de nuevo no
-- hace nada. No cambia la estructura de la base.
--
--     phpMyAdmin → kiosco_ventas → Importar → este archivo

INSERT INTO cuentas_corrientes (cliente_id, limite_credito, saldo_deuda, usuario_id, activa)
SELECT c.id, 0.00, 0.00,
       (SELECT MIN(u.id) FROM usuarios u JOIN roles r ON r.id = u.rol_id
         WHERE r.nombre = 'ADMINISTRADOR' AND u.activo = 1),
       1
  FROM clientes c
 WHERE NOT EXISTS (SELECT 1 FROM cuentas_corrientes cc WHERE cc.cliente_id = c.id);

-- Verificación: debe dar 0 (ningún cliente sin cuenta).
-- SELECT COUNT(*) FROM clientes c
--  WHERE NOT EXISTS (SELECT 1 FROM cuentas_corrientes cc WHERE cc.cliente_id = c.id);
