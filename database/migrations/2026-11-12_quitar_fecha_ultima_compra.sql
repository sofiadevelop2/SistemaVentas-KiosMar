-- 2026-11-12 — Quita las columnas fecha_ultima_compra de clientes y cuentas_corrientes
--
-- clientes.fecha_ultima_compra: la aplicación no la escribe ni la lee (en la base real
-- está vacía en todas las filas).
-- cuentas_corrientes.fecha_ultima_compra: se escribía en cada fiado pero ninguna pantalla,
-- reporte ni consulta la leía. El mismo dato sale de los movimientos de la cuenta:
--     SELECT MAX(fecha_movimiento) FROM cc_movimientos
--      WHERE cc_id = ? AND tipo_movimiento IN ('DEUDA', 'COMPRA');
--
-- La aplicación funciona igual con o sin esta migración (las entidades ya no mapean las
-- columnas). Correrla deja la base sin datos que nadie mantiene.
--
-- Idempotente: cada columna se borra solo si existe (MySQL 8 no tiene
-- "DROP COLUMN IF EXISTS"; se consulta information_schema). Se puede correr dos veces.

DELIMITER $$

DROP PROCEDURE IF EXISTS _quitar_fecha_ultima_compra $$
CREATE PROCEDURE _quitar_fecha_ultima_compra()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'clientes'
          AND column_name = 'fecha_ultima_compra'
    ) THEN
        ALTER TABLE clientes DROP COLUMN fecha_ultima_compra;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'cuentas_corrientes'
          AND column_name = 'fecha_ultima_compra'
    ) THEN
        ALTER TABLE cuentas_corrientes DROP COLUMN fecha_ultima_compra;
    END IF;
END $$

DELIMITER ;

CALL _quitar_fecha_ultima_compra();
DROP PROCEDURE _quitar_fecha_ultima_compra;
