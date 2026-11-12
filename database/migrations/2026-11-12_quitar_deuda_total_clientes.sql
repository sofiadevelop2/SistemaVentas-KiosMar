-- 2026-11-12 — Quita la columna clientes.deuda_total
--
-- Lo que debe un cliente es el saldo de su cuenta corriente
-- (cuentas_corrientes.saldo_deuda). clientes.deuda_total era una copia de ese saldo
-- que ninguna pantalla, reporte ni consulta leía, y la aplicación ya no la escribe:
-- si quedara en la base, su valor se congelaría y mostraría una deuda vieja a quien
-- la mire desde phpMyAdmin.
--
-- La aplicación funciona igual con o sin esta migración (la entidad Cliente ya no
-- mapea la columna). Correrla deja la base sin el dato desactualizado.
--
-- Idempotente: se borran el índice y la columna solo si existen (MySQL 8 no tiene
-- "DROP COLUMN IF EXISTS"; se consulta information_schema). Se puede correr dos veces.

DELIMITER $$

DROP PROCEDURE IF EXISTS _quitar_deuda_total_clientes $$
CREATE PROCEDURE _quitar_deuda_total_clientes()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE() AND table_name = 'clientes'
          AND index_name = 'idx_clientes_deuda'
    ) THEN
        ALTER TABLE clientes DROP INDEX idx_clientes_deuda;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'clientes'
          AND column_name = 'deuda_total'
    ) THEN
        ALTER TABLE clientes DROP COLUMN deuda_total;
    END IF;
END $$

DELIMITER ;

CALL _quitar_deuda_total_clientes();
DROP PROCEDURE _quitar_deuda_total_clientes;
