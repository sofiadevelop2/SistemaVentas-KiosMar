-- 2026-11-09 — Una sola caja abierta a la vez
--
-- Contexto: CajaService.abrirCaja preguntaba "¿hay caja abierta?" y recién después
-- insertaba el turno. Dos aperturas casi simultáneas (dos PCs, o dos clics) pasaban
-- las dos la pregunta y quedaban DOS turnos ABIERTO: las ventas se repartían entre
-- ellos y el arqueo no cerraba. Reproducido en ejecución real contra MariaDB con dos
-- hilos (3 de 3 intentos dejaron 2 cajas abiertas).
--
-- La regla pasa a cuidarla la base: una columna calculada vale 1 si el turno está
-- ABIERTO y NULL si no, con un índice UNIQUE. Un UNIQUE admite muchos NULL (los turnos
-- cerrados) pero un solo 1: la segunda apertura choca y se rechaza.
-- STORED (guardada) y no VIRTUAL para que el índice funcione igual en MySQL y MariaDB.
--
-- Requisito: no puede haber ya dos turnos ABIERTO (el índice no se podría crear). Si
-- los hay, la migración se detiene con un mensaje y hay que cerrar uno a mano.
--
-- Idempotente: solo agrega la columna y el índice si todavía no existen.

DELIMITER $$

DROP PROCEDURE IF EXISTS _una_sola_caja_abierta $$
CREATE PROCEDURE _una_sola_caja_abierta()
BEGIN
    IF (SELECT COUNT(*) FROM caja_turnos WHERE estado = 'ABIERTO') > 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Hay mas de una caja ABIERTA: cerra las sobrantes antes de correr esta migracion.';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'caja_turnos'
          AND column_name = 'abierta_unica'
    ) THEN
        ALTER TABLE caja_turnos
            ADD COLUMN abierta_unica TINYINT
                GENERATED ALWAYS AS (CASE WHEN estado = 'ABIERTO' THEN 1 ELSE NULL END) STORED;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE() AND table_name = 'caja_turnos'
          AND index_name = 'uq_una_sola_caja_abierta'
    ) THEN
        ALTER TABLE caja_turnos ADD UNIQUE KEY uq_una_sola_caja_abierta (abierta_unica);
    END IF;
END $$

DELIMITER ;

CALL _una_sola_caja_abierta();
DROP PROCEDURE _una_sola_caja_abierta;

-- Verificación:
-- SHOW INDEX FROM caja_turnos WHERE Key_name = 'uq_una_sola_caja_abierta';
-- SELECT id, estado, abierta_unica FROM caja_turnos WHERE estado = 'ABIERTO';  -- una fila, con 1
