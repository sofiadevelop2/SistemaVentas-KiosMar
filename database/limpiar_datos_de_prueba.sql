-- =============================================================================
-- Vaciar los datos cargados para empezar a usar el sistema "en serio"
-- =============================================================================
--
-- QUÉ BORRA (todo lo que se cargó usando el sistema):
--   ventas y sus detalles y pagos, caja (turnos y movimientos), compras y sus
--   detalles y pagos, fiado (cuentas corrientes y sus movimientos), movimientos
--   de stock, productos, categorías, proveedores, clientes y los Logs (auditoría).
--   La numeración de ventas vuelve a empezar: la próxima venta es V-00000001.
--
-- QUÉ DEJA (la instalación):
--   usuarios (con sus contraseñas), roles, permisos y la configuración
--   (nombre del negocio, logo, días de plazo del fiado).
--
-- ANTES DE CORRERLO: hacer un backup (en la app: Configuración → Backup, o en
-- phpMyAdmin: Exportar). Lo que borra este script no se puede recuperar sin backup.
--
-- CÓMO: en phpMyAdmin, entrar a la base (por ejemplo kiosco_ventas), pestaña SQL,
-- pegar este archivo completo y Continuar. Como root, no con kiosmar_app: el usuario de
-- la app no tiene permiso para TRUNCATE, a propósito.
--
-- Igual que el resto de los scripts, no trae USE: se corre sobre la base que esté
-- elegida, así no termina vaciando otra por error.
--
-- Probado sobre una copia de la base de demo (MariaDB, 2026-11-13): después de correrlo
-- se abrió la caja, se cargó un producto y la primera venta salió como V-00000001.
-- =============================================================================

SET FOREIGN_KEY_CHECKS = 0;

TRUNCATE TABLE venta_pagos;
TRUNCATE TABLE venta_detalles;
TRUNCATE TABLE ventas;
TRUNCATE TABLE cc_movimientos;
TRUNCATE TABLE cuentas_corrientes;
TRUNCATE TABLE caja_movimientos;
TRUNCATE TABLE caja_turnos;
TRUNCATE TABLE compra_pagos;
TRUNCATE TABLE compra_detalles;
TRUNCATE TABLE compras;
TRUNCATE TABLE movimientos_stock;
TRUNCATE TABLE productos;
TRUNCATE TABLE categorias;
TRUNCATE TABLE proveedores;
TRUNCATE TABLE clientes;
TRUNCATE TABLE auditoria;

SET FOREIGN_KEY_CHECKS = 1;

-- La numeración de ventas arranca de nuevo (la próxima es la 1).
UPDATE venta_secuencia SET valor = 0 WHERE id = 1;

-- Los usuarios quedan, pero sin bloqueos ni intentos fallidos de las pruebas.
UPDATE usuarios SET intentos_fallidos = 0, bloqueado_hasta = NULL;
