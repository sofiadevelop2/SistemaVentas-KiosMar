-- 2026-08-08 — Permiso CUENTAS_CORRIENTES_GESTION
--
-- Contexto: al llevar las validaciones de permiso a la capa de Service se detectó que
-- no existía ningún permiso para cuentas corrientes. Las escrituras (cobrar deuda,
-- ajustar el límite de crédito, dar de baja una cuenta) quedaban de hecho cubiertas
-- por CLIENTES_GESTION, que tienen los tres roles — incluido Vendedor. Es decir:
-- cualquiera que pudiera editar el teléfono de un cliente podía perdonarle la deuda.
--
-- Este permiso separa esa facultad. Lo reciben Administrador y Encargado.
-- Vendedor NO lo recibe: sigue pudiendo vender fiado (esa es una lectura de la cuenta,
-- no se valida), pero no puede cobrar deuda ni tocar límites de crédito.
--
-- Idempotente: se puede correr más de una vez sin duplicar filas.

INSERT INTO permisos (nombre, descripcion)
SELECT 'CUENTAS_CORRIENTES_GESTION',
       'Cobrar deuda, ajustar limite de credito y dar de baja cuentas corrientes'
WHERE NOT EXISTS (
    SELECT 1 FROM permisos WHERE nombre = 'CUENTAS_CORRIENTES_GESTION'
);

INSERT INTO roles_permisos (rol_id, permiso_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permisos p
WHERE p.nombre = 'CUENTAS_CORRIENTES_GESTION'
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
-- WHERE p.nombre = 'CUENTAS_CORRIENTES_GESTION'
-- ORDER BY r.nombre;
