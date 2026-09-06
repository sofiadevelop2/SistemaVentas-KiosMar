-- 2026-08-09 — FK faltante: auditoria.usuario_id → usuarios(id)
--
-- La tabla auditoria no tenía ninguna clave foránea en la base real, aunque el
-- schema.sql original sí la declaraba (se perdió en algún punto de la historia:
-- probablemente cuando las tablas todavía eran MyISAM y las FK se ignoraban).
--
-- La consecuencia NO es teórica. Una fila de auditoría con usuario_id inexistente
-- dejó la pantalla "Logs de Actividad" completamente inutilizable: Auditoria.usuario
-- es @ManyToOne(nullable=false) y Hibernate tira EntityNotFoundException al resolver
-- el FK roto, así que la consulta falla entera y no se muestra ni una fila. Sin la
-- constraint, cualquier inserción con un id equivocado vuelve a romperla.
--
-- Prerrequisito verificado antes de aplicar: 0 filas huérfanas.
--     SELECT COUNT(*) FROM auditoria a
--     LEFT JOIN usuarios u ON u.id = a.usuario_id WHERE u.id IS NULL;   -- 0
-- Si diera > 0, el ALTER falla: hay que limpiar esas filas primero.
--
-- Sin ON DELETE: borrar un usuario con historial de auditoría debe fallar, no
-- borrar su rastro ni dejarlo colgado. UsuarioService.delete ya lo bloquea antes
-- (tieneHistorial consulta auditoria); esto lo garantiza también a nivel de base.
--
-- Ya incorporada a database/schema.sql: las bases nuevas la traen de fábrica.
-- Esta migración es solo para bases existentes.

ALTER TABLE auditoria
    ADD CONSTRAINT fk_auditoria_usuario
    FOREIGN KEY (usuario_id) REFERENCES usuarios(id);

-- Verificación:
-- SELECT CONSTRAINT_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME
--   FROM information_schema.KEY_COLUMN_USAGE
--  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'auditoria'
--    AND REFERENCED_TABLE_NAME IS NOT NULL;
