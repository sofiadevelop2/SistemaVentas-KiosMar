-- 2026-09-20 — Permiso CLIENTES_ELIMINAR
--
-- Contexto: auditoría de seguridad detectó que desactivar o eliminar definitivamente
-- un cliente usaba el mismo permiso que crear/editarlo (CLIENTES_GESTION), que tienen
-- los tres roles — incluido Vendedor. Es decir: cualquiera que pudiera corregirle el
-- teléfono a un cliente también podía darlo de baja o borrarlo del todo.
--
-- Este permiso separa esa facultad. Lo reciben Administrador y Encargado.
-- Vendedor sigue pudiendo crear y editar clientes (CLIENTES_GESTION), pero ya no
-- puede desactivarlos ni eliminarlos.
--
-- Idempotente: se puede correr más de una vez sin duplicar filas.

INSERT INTO permisos (nombre, descripcion)
SELECT 'CLIENTES_ELIMINAR',
       'Desactivar o eliminar definitivamente clientes'
WHERE NOT EXISTS (
    SELECT 1 FROM permisos WHERE nombre = 'CLIENTES_ELIMINAR'
);

INSERT INTO roles_permisos (rol_id, permiso_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permisos p
WHERE p.nombre = 'CLIENTES_ELIMINAR'
  AND r.nombre IN ('ADMINISTRADOR', 'ENCARGADO')
  AND NOT EXISTS (
      SELECT 1 FROM roles_permisos rp
      WHERE rp.rol_id = r.id AND rp.permiso_id = p.id
  );

-- Verificación:
-- SELECT r.nombre AS rol, p.nombre AS permiso
-- FROM roles_permisos rp
-- JOIN roles r    ON r.id = rp.rol_id
-- JOIN permisos p ON p.id = rp.permiso_id
-- WHERE p.nombre = 'CLIENTES_ELIMINAR'
-- ORDER BY r.nombre;
