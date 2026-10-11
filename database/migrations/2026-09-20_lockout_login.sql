-- 2026-09-20 — Bloqueo de cuenta por intentos fallidos de login
--
-- Contexto: auditoría de seguridad detectó que el login no tenía ningún límite de
-- intentos — se podía probar contraseñas indefinidamente sin demora ni bloqueo.
--
-- Agrega dos columnas a `usuarios`:
--   intentos_fallidos: contador de intentos fallidos consecutivos.
--   bloqueado_hasta: fecha/hora hasta la cual la cuenta queda bloqueada (NULL si no
--                    está bloqueada). Tras 5 intentos fallidos seguidos, se bloquea
--                    15 minutos (valores en UsuarioService.MAX_INTENTOS_FALLIDOS /
--                    MINUTOS_BLOQUEO).
--
-- Viven en la BD (no en memoria de la app) a propósito: si vivieran en memoria,
-- reiniciar la aplicación reiniciaría también el contador.
--
-- Idempotente: MySQL 8 NO soporta "ALTER TABLE ... ADD COLUMN IF NOT EXISTS"
-- (a diferencia de MariaDB) — se verificó en ejecución real y falla con error de
-- sintaxis. Se arma el ALTER dinámicamente solo si la columna no existe todavía,
-- consultando information_schema.

DELIMITER $$

DROP PROCEDURE IF EXISTS _agregar_columnas_lockout $$
CREATE PROCEDURE _agregar_columnas_lockout()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'usuarios'
          AND column_name = 'intentos_fallidos'
    ) THEN
        ALTER TABLE usuarios ADD COLUMN intentos_fallidos INT NOT NULL DEFAULT 0;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'usuarios'
          AND column_name = 'bloqueado_hasta'
    ) THEN
        ALTER TABLE usuarios ADD COLUMN bloqueado_hasta DATETIME NULL DEFAULT NULL;
    END IF;
END $$

DELIMITER ;

CALL _agregar_columnas_lockout();
DROP PROCEDURE _agregar_columnas_lockout;
