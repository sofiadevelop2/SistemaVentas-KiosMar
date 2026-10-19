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

-- TRUNCATE vacía y además reinicia los ids. Se desactivan las claves
-- foráneas solo mientras dura el vaciado, porque las tablas se referencian
-- entre sí y el orden daría igual error.
SET FOREIGN_KEY_CHECKS = 0;

TRUNCATE TABLE venta_pagos;
TRUNCATE TABLE venta_detalles;
TRUNCATE TABLE cc_movimientos;
TRUNCATE TABLE ventas;
TRUNCATE TABLE compra_pagos;
TRUNCATE TABLE compra_detalles;
TRUNCATE TABLE compras;
TRUNCATE TABLE caja_movimientos;
TRUNCATE TABLE caja_turnos;
TRUNCATE TABLE movimientos_stock;
TRUNCATE TABLE cuentas_corrientes;
TRUNCATE TABLE clientes;
TRUNCATE TABLE productos;
TRUNCATE TABLE categorias;
TRUNCATE TABLE proveedores;
TRUNCATE TABLE auditoria;

SET FOREIGN_KEY_CHECKS = 1;

-- Los números de venta vuelven a empezar en V-00000001.
UPDATE venta_secuencia SET valor = 0 WHERE id = 1;
