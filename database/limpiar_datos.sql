-- =====================================================================
-- kiosco_ventas — VACIAR LOS DATOS (sin borrar la base)
--
-- ATENCIÓN: BORRA TODAS las ventas, compras, turnos de caja, cuentas
-- corrientes, clientes, productos, categorías, proveedores y la auditoría.
-- Es para una base de PRUEBA, o para dejar el sistema limpio antes de
-- entregarlo. No tiene vuelta atrás: si hay algo que importe, exportar
-- antes un respaldo (phpMyAdmin → Exportar, o mysqldump).
--
-- NO toca lo que hace funcionar al sistema: usuarios (con sus contraseñas),
-- roles, permisos, roles_permisos y configuracion.
--
--     phpMyAdmin → kiosco_ventas → Importar → este archivo
--     o:  mysql -u root kiosco_ventas < database/limpiar_datos.sql
--
-- Sin USE a propósito: la base la elige quien ejecuta (misma regla que
-- schema.sql y seed.sql).
-- =====================================================================

-- DELETE y no TRUNCATE: MySQL 8/9 no deja hacer TRUNCATE de una tabla a la que
-- apunta una clave foránea (error #1701), aunque se desactiven las claves.
-- El orden importa: primero las tablas "hijas" (las que apuntan a otras) y
-- después las "padres", así ninguna clave foránea queda apuntando a una fila
-- borrada y no hace falta desactivar los controles.
DELETE FROM venta_pagos;
DELETE FROM venta_detalles;
DELETE FROM cc_movimientos;
DELETE FROM ventas;
DELETE FROM compra_pagos;
DELETE FROM compra_detalles;
DELETE FROM compras;
DELETE FROM caja_movimientos;
DELETE FROM caja_turnos;
DELETE FROM movimientos_stock;
DELETE FROM cuentas_corrientes;
DELETE FROM clientes;
DELETE FROM productos;
DELETE FROM categorias;
DELETE FROM proveedores;
DELETE FROM auditoria;

-- Los ids vuelven a empezar en 1 (en una tabla vacía, AUTO_INCREMENT = 1
-- reinicia el contador).
ALTER TABLE venta_pagos AUTO_INCREMENT = 1;
ALTER TABLE venta_detalles AUTO_INCREMENT = 1;
ALTER TABLE cc_movimientos AUTO_INCREMENT = 1;
ALTER TABLE ventas AUTO_INCREMENT = 1;
ALTER TABLE compra_pagos AUTO_INCREMENT = 1;
ALTER TABLE compra_detalles AUTO_INCREMENT = 1;
ALTER TABLE compras AUTO_INCREMENT = 1;
ALTER TABLE caja_movimientos AUTO_INCREMENT = 1;
ALTER TABLE caja_turnos AUTO_INCREMENT = 1;
ALTER TABLE movimientos_stock AUTO_INCREMENT = 1;
ALTER TABLE cuentas_corrientes AUTO_INCREMENT = 1;
ALTER TABLE clientes AUTO_INCREMENT = 1;
ALTER TABLE productos AUTO_INCREMENT = 1;
ALTER TABLE categorias AUTO_INCREMENT = 1;
ALTER TABLE proveedores AUTO_INCREMENT = 1;
ALTER TABLE auditoria AUTO_INCREMENT = 1;

-- Los números de venta vuelven a empezar en V-00000001.
UPDATE venta_secuencia SET valor = 0 WHERE id = 1;
