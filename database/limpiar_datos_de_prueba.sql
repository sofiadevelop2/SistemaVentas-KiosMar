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
-- pegar este archivo completo y Continuar (o Importar el archivo). Como root, no con
-- kiosmar_app: el usuario de la app no tiene permiso para ALTER, a propósito.
-- Si se corta a la mitad, se puede volver a correr: termina de vaciar lo que falte.
--
-- Igual que el resto de los scripts, no trae USE: se corre sobre la base que esté
-- elegida, así no termina vaciando otra por error.
--
-- Probado sobre una copia de la base de demo (2026-11-13), con la revisión de claves
-- foráneas activa como la deja phpMyAdmin: después de correrlo se abrió la caja, se cargó
-- un producto y la primera venta salió como V-00000001.
-- =============================================================================

-- Se borra de las tablas "hijas" a las "padres" (por ejemplo, los pagos de una venta antes
-- que la venta), así ninguna clave foránea queda apuntando a una fila que ya no existe.
-- Se usa DELETE y no TRUNCATE: MySQL 8 no deja hacer TRUNCATE de una tabla a la que
-- otra apunta con una clave foránea, aunque esté vacía.
DELETE FROM venta_pagos;
DELETE FROM venta_detalles;
DELETE FROM cc_movimientos;
DELETE FROM ventas;
DELETE FROM cuentas_corrientes;
DELETE FROM caja_movimientos;
DELETE FROM caja_turnos;
DELETE FROM compra_pagos;
DELETE FROM compra_detalles;
DELETE FROM compras;
DELETE FROM movimientos_stock;
DELETE FROM productos;
DELETE FROM categorias;
DELETE FROM proveedores;
DELETE FROM clientes;
DELETE FROM auditoria;

-- Los números (id) vuelven a empezar en 1: el primer producto, la primera caja, etc.
ALTER TABLE venta_pagos AUTO_INCREMENT = 1;
ALTER TABLE venta_detalles AUTO_INCREMENT = 1;
ALTER TABLE cc_movimientos AUTO_INCREMENT = 1;
ALTER TABLE ventas AUTO_INCREMENT = 1;
ALTER TABLE cuentas_corrientes AUTO_INCREMENT = 1;
ALTER TABLE caja_movimientos AUTO_INCREMENT = 1;
ALTER TABLE caja_turnos AUTO_INCREMENT = 1;
ALTER TABLE compra_pagos AUTO_INCREMENT = 1;
ALTER TABLE compra_detalles AUTO_INCREMENT = 1;
ALTER TABLE compras AUTO_INCREMENT = 1;
ALTER TABLE movimientos_stock AUTO_INCREMENT = 1;
ALTER TABLE productos AUTO_INCREMENT = 1;
ALTER TABLE categorias AUTO_INCREMENT = 1;
ALTER TABLE proveedores AUTO_INCREMENT = 1;
ALTER TABLE clientes AUTO_INCREMENT = 1;
ALTER TABLE auditoria AUTO_INCREMENT = 1;

-- La numeración de ventas arranca de nuevo (la próxima es la 1).
UPDATE venta_secuencia SET valor = 0 WHERE id = 1;

-- Los usuarios quedan, pero sin bloqueos ni intentos fallidos de las pruebas.
UPDATE usuarios SET intentos_fallidos = 0, bloqueado_hasta = NULL;
