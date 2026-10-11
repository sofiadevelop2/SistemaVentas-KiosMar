-- 2026-10-09 — Fecha de vencimiento de las deudas de fiado ya existentes
--
-- Desde esta versión el sistema calcula solo cuentas_corrientes.fecha_vencimiento:
-- cuando una cuenta pasa de no deber nada a deber, la fecha queda en "hoy + plazo de fiado"
-- (clave dias_plazo_fiado de Configuración); mientras la cuenta siga debiendo no se mueve, y
-- al saldarla se borra. Este script completa la fecha de las cuentas que YA tenían deuda antes
-- de esa regla y siguen con la fecha en NULL, para que los reportes de morosos y de
-- antigüedad de deuda no las muestren "sin vencimiento".
--
-- Para cada cuenta con deuda y sin fecha: inicio de la deuda actual = primera deuda posterior a
-- la última vez que la cuenta quedó en cero; vencimiento = ese día + plazo. Si no se puede
-- reconstruir el inicio, se toma hoy.
--
-- Idempotente (solo toca cuentas con fecha NULL). Hacer una copia de seguridad antes de correrlo
-- y mirar primero el resultado con la consulta de verificación de abajo.

SET @plazo = COALESCE((SELECT CAST(valor AS UNSIGNED) FROM configuracion WHERE clave = 'dias_plazo_fiado'), 30);

UPDATE cuentas_corrientes cc
SET cc.fecha_vencimiento = DATE_ADD(
        DATE(COALESCE(
            (SELECT MIN(m.fecha_movimiento)
               FROM cc_movimientos m
              WHERE m.cc_id = cc.id
                AND m.tipo_movimiento IN ('DEUDA', 'COMPRA')
                AND m.fecha_movimiento > COALESCE(
                      (SELECT MAX(z.fecha_movimiento)
                         FROM cc_movimientos z
                        WHERE z.cc_id = cc.id AND z.saldo_nuevo = 0),
                      '1000-01-01')),
            NOW())),
        INTERVAL @plazo DAY)
WHERE cc.saldo_deuda > 0
  AND cc.fecha_vencimiento IS NULL;

-- Verificación:
-- SELECT id, cliente_id, saldo_deuda, fecha_vencimiento FROM cuentas_corrientes WHERE saldo_deuda > 0;
