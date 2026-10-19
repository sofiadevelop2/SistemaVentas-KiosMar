-- =====================================================================
-- kiosco_ventas — esquema de base de datos
-- Regenerado el 2026-08-09 desde la base REAL con:
--     mysqldump --no-data --routines --triggers kiosco_ventas
--
-- POR QUÉ SE REGENERÓ
-- El schema.sql anterior era de creación del proyecto y había divergido de la
-- base real hasta el punto de no poder recrearla. Diferencias medidas:
--
--   * MOTOR: no declaraba ENGINE, o sea MyISAM por defecto. Las 21 tablas
--     reales son InnoDB (sin eso no hay transacciones ni claves foráneas, y
--     medio sistema depende de que las haya).
--   * ENUM: declaraba venta_pagos.forma_pago y ventas.estado_venta como ENUM
--     con valores que el código ya no usa (faltaban DEBITO y CREDITO). En la
--     base real son VARCHAR. Hoy no queda NINGÚN ENUM en el esquema.
--   * COLUMNAS FALTANTES: venta_detalles.cantidad_devuelta (la usa la entidad
--     VentaDetalle para las devoluciones parciales) no estaba.
--   * ÍNDICES: la base real tiene índices que el script no declaraba
--     (idx_ventas_estado, idx_ventas_cliente, idx_ventas_usuario,
--     idx_compras_estado, idx_compras_saldo, idx_auditoria_fecha,
--     idx_auditoria_usuario, entre otros).
--   * ROLES: sembraba ADMINISTRADOR / VENDEDOR / SUPERVISOR. Los tres roles
--     vigentes son ADMINISTRADOR / ENCARGADO / VENDEDOR.
--   * PERMISOS: no creaba ni poblaba permisos / roles_permisos, que son la
--     base de todo el control de acceso.
--   * TRIGGER: definía tg_actualizar_totales_caja, eliminado el 2026-08-09
--     porque mantenía caja_turnos.monto_ventas/monto_retiros con reglas
--     distintas a las de CajaService (ver
--     migrations/2026-08-09_drop_trigger_totales_caja.sql). Este dump confirma
--     que ya no hay ningún trigger en la base.
--   * CONTRASEÑAS: sembraba 4 usuarios con contraseña en texto plano
--     (admin123, vendedor123, supervisor123). Se movieron a seed.sql y acá
--     queda un solo admin con hash BCrypt.
--
-- CÓMO USARLO
--   1) Crear la base (el nombre lo elegís vos):
--        CREATE DATABASE kiosco_ventas
--            CHARACTER SET utf8mb4 COLLATE utf8mb4_spanish_ci;
--   2) Cargar el esquema EN ESA BASE:
--        mysql -u root kiosco_ventas < database/schema.sql
--
-- La collation utf8mb4_spanish_ci no es decorativa: hace que los LIKE de las
-- búsquedas por nombre no distingan mayúsculas ni acentos. Con otra collation
-- el buscador de productos y clientes se comporta distinto.
--
-- Este script NO elige la base ni la crea: el destino lo decide quien ejecuta el comando
-- (por ejemplo "mysql ... nombre_base < schema.sql"), de modo que se puede apuntar a una
-- base de prueba sin tocar la de producción.
--
-- Tampoco borra nada: si la base ya tiene las tablas, falla en vez de pisarlas.
-- Para rehacerla desde cero, el DROP va a mano y a conciencia:
--   DROP DATABASE kiosco_ventas;
--
-- Los datos de ejemplo (clientes, productos, proveedores, usuarios de prueba)
-- están en seed.sql y NO se ejecutan por defecto.
--
-- Las migraciones posteriores a esta fecha van en database/migrations/ y ya
-- están incorporadas acá; no hace falta correrlas sobre una base nueva.
-- =====================================================================



/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `auditoria` (
  `id` int NOT NULL AUTO_INCREMENT,
  `usuario_id` int NOT NULL,
  `tabla_afectada` varchar(50) COLLATE utf8mb4_spanish_ci NOT NULL,
  `registro_id` int NOT NULL,
  `accion` varchar(50) COLLATE utf8mb4_spanish_ci NOT NULL,
  `valores_anteriores` text COLLATE utf8mb4_spanish_ci,
  `valores_nuevos` text COLLATE utf8mb4_spanish_ci,
  `fecha_accion` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  `ip_address` varchar(45) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `mensaje` text COLLATE utf8mb4_spanish_ci,
  PRIMARY KEY (`id`),
  KEY `idx_auditoria_fecha` (`fecha_accion`),
  KEY `idx_auditoria_usuario` (`usuario_id`)
) ENGINE=InnoDB AUTO_INCREMENT=728 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `caja_movimientos` (
  `id` int NOT NULL AUTO_INCREMENT,
  `caja_turno_id` int NOT NULL,
  `tipo_movimiento` varchar(50) COLLATE utf8mb4_spanish_ci NOT NULL,
  `monto` decimal(12,2) NOT NULL,
  `descripcion` varchar(200) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `referencia_id` int DEFAULT NULL,
  `referencia_tipo` varchar(50) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `usuario_id` int NOT NULL,
  `fecha_movimiento` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `fk_cajamov_turno` (`caja_turno_id`),
  KEY `fk_cajamov_usuario` (`usuario_id`),
  CONSTRAINT `fk_cajamov_turno` FOREIGN KEY (`caja_turno_id`) REFERENCES `caja_turnos` (`id`),
  CONSTRAINT `fk_cajamov_usuario` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=174 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `caja_turnos` (
  `id` int NOT NULL AUTO_INCREMENT,
  `usuario_id` int NOT NULL,
  `fecha_apertura` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  `fecha_cierre` timestamp NULL DEFAULT NULL,
  `monto_apertura` decimal(12,2) DEFAULT '0.00',
  `monto_cierre` decimal(12,2) DEFAULT '0.00',
  `monto_ventas` decimal(12,2) DEFAULT '0.00',
  `monto_retiros` decimal(12,2) DEFAULT '0.00',
  `monto_transferencias` decimal(12,2) DEFAULT '0.00',
  `estado` varchar(10) COLLATE utf8mb4_spanish_ci DEFAULT 'ABIERTO',
  `observaciones` text COLLATE utf8mb4_spanish_ci,
  PRIMARY KEY (`id`),
  KEY `idx_caja_turnos_usuario` (`usuario_id`),
  KEY `idx_caja_turnos_estado` (`estado`),
  CONSTRAINT `fk_cajaturnos_usuario` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=44 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `categorias` (
  `id` int NOT NULL AUTO_INCREMENT,
  `nombre` varchar(100) COLLATE utf8mb4_spanish_ci NOT NULL,
  `descripcion` text COLLATE utf8mb4_spanish_ci,
  `codigo_rapido` varchar(10) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `activa` tinyint(1) DEFAULT '1',
  `fecha_creacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `codigo_rapido` (`codigo_rapido`)
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `cc_movimientos` (
  `id` int NOT NULL AUTO_INCREMENT,
  `cc_id` int NOT NULL,
  `venta_id` int DEFAULT NULL,
  `tipo_movimiento` varchar(10) COLLATE utf8mb4_spanish_ci NOT NULL,
  `monto` decimal(12,2) NOT NULL,
  `saldo_anterior` decimal(12,2) NOT NULL,
  `saldo_nuevo` decimal(12,2) NOT NULL,
  `descripcion` varchar(200) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `usuario_id` int NOT NULL,
  `fecha_movimiento` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_cc_movimientos_cc` (`cc_id`),
  KEY `fk_ccmov_venta` (`venta_id`),
  KEY `fk_ccmov_usuario` (`usuario_id`),
  CONSTRAINT `fk_ccmov_cc` FOREIGN KEY (`cc_id`) REFERENCES `cuentas_corrientes` (`id`),
  CONSTRAINT `fk_ccmov_usuario` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`),
  CONSTRAINT `fk_ccmov_venta` FOREIGN KEY (`venta_id`) REFERENCES `ventas` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=19 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `clientes` (
  `id` int NOT NULL AUTO_INCREMENT,
  `nombre` varchar(100) COLLATE utf8mb4_spanish_ci NOT NULL,
  `apellido` varchar(100) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `documento` varchar(50) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `telefono` varchar(20) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `email` varchar(100) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `direccion` varchar(200) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `fecha_creacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  `fecha_ultima_compra` timestamp NULL DEFAULT NULL,
  `deuda_total` decimal(15,2) DEFAULT '0.00',
  `activo` tinyint(1) DEFAULT '1',
  PRIMARY KEY (`id`),
  UNIQUE KEY `documento` (`documento`),
  KEY `idx_clientes_nombre` (`nombre`),
  KEY `idx_clientes_documento` (`documento`),
  KEY `idx_clientes_activo` (`activo`),
  KEY `idx_clientes_deuda` (`deuda_total`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `compra_detalles` (
  `id` int NOT NULL AUTO_INCREMENT,
  `compra_id` int NOT NULL,
  `producto_id` int NOT NULL,
  `cantidad` int NOT NULL,
  `precio_unitario` decimal(10,2) NOT NULL,
  `subtotal` decimal(12,2) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `fk_compradet_producto` (`producto_id`),
  KEY `idx_compra_det_compra` (`compra_id`),
  CONSTRAINT `fk_compradet_compra` FOREIGN KEY (`compra_id`) REFERENCES `compras` (`id`),
  CONSTRAINT `fk_compradet_producto` FOREIGN KEY (`producto_id`) REFERENCES `productos` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=47 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `compra_pagos` (
  `id` int NOT NULL AUTO_INCREMENT,
  `compra_id` int NOT NULL,
  `forma_pago` varchar(50) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `monto` decimal(15,2) NOT NULL,
  `referencia` varchar(100) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `usuario_id` int NOT NULL,
  `fecha_pago` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `fk_comprapagos_usuario` (`usuario_id`),
  KEY `idx_compra_pag_compra` (`compra_id`),
  CONSTRAINT `fk_comprapagos_compra` FOREIGN KEY (`compra_id`) REFERENCES `compras` (`id`),
  CONSTRAINT `fk_comprapagos_usuario` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=57 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `compras` (
  `id` int NOT NULL AUTO_INCREMENT,
  `proveedor_id` int NOT NULL,
  `numero_factura` varchar(50) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `fecha_compra` date NOT NULL,
  `total_compra` decimal(12,2) NOT NULL,
  `forma_pago` varchar(50) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `saldo_pendiente` decimal(12,2) DEFAULT '0.00',
  `fecha_vencimiento` date DEFAULT NULL,
  `estado` varchar(20) COLLATE utf8mb4_spanish_ci DEFAULT 'PENDIENTE',
  `usuario_id` int NOT NULL,
  `observaciones` text COLLATE utf8mb4_spanish_ci,
  `fecha_creacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `fk_compras_usuario` (`usuario_id`),
  KEY `idx_compras_fecha` (`fecha_compra`),
  KEY `idx_compras_proveedor` (`proveedor_id`),
  KEY `idx_compras_estado` (`estado`),
  KEY `idx_compras_saldo` (`saldo_pendiente`),
  CONSTRAINT `fk_compras_proveedor` FOREIGN KEY (`proveedor_id`) REFERENCES `proveedores` (`id`),
  CONSTRAINT `fk_compras_usuario` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=41 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `configuracion` (
  `id` int NOT NULL AUTO_INCREMENT,
  `clave` varchar(100) COLLATE utf8mb4_spanish_ci NOT NULL,
  `valor` text COLLATE utf8mb4_spanish_ci,
  `descripcion` varchar(200) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `fecha_actualizacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `clave` (`clave`)
) ENGINE=InnoDB AUTO_INCREMENT=20 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `cuentas_corrientes` (
  `id` int NOT NULL AUTO_INCREMENT,
  `cliente_id` int NOT NULL,
  `limite_credito` decimal(12,2) DEFAULT '0.00',
  `saldo_deuda` decimal(12,2) DEFAULT '0.00',
  `fecha_ultima_compra` timestamp NULL DEFAULT NULL,
  `fecha_vencimiento` date DEFAULT NULL,
  `usuario_id` int NOT NULL,
  `activa` tinyint(1) DEFAULT '1',
  `fecha_creacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `fk_cc_cliente` (`cliente_id`),
  KEY `fk_cc_usuario` (`usuario_id`),
  CONSTRAINT `fk_cc_cliente` FOREIGN KEY (`cliente_id`) REFERENCES `clientes` (`id`),
  CONSTRAINT `fk_cc_usuario` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `movimientos_stock` (
  `id` int NOT NULL AUTO_INCREMENT,
  `producto_id` int NOT NULL,
  `tipo_movimiento` varchar(50) COLLATE utf8mb4_spanish_ci NOT NULL,
  `cantidad` int NOT NULL,
  `stock_anterior` int NOT NULL,
  `stock_nuevo` int NOT NULL,
  `motivo` varchar(200) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `usuario_id` int NOT NULL,
  `fecha_movimiento` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  `referencia_id` int DEFAULT NULL,
  `referencia_tipo` varchar(50) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_movimientos_stock_producto` (`producto_id`),
  KEY `idx_movimientos_stock_fecha` (`fecha_movimiento`),
  KEY `fk_movstock_usuario` (`usuario_id`),
  CONSTRAINT `fk_movstock_producto` FOREIGN KEY (`producto_id`) REFERENCES `productos` (`id`),
  CONSTRAINT `fk_movstock_usuario` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=67 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `permisos` (
  `id` int NOT NULL AUTO_INCREMENT,
  `nombre` varchar(100) COLLATE utf8mb4_spanish_ci NOT NULL,
  `descripcion` varchar(200) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `modulo` varchar(50) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `fecha_creacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `nombre` (`nombre`)
) ENGINE=InnoDB AUTO_INCREMENT=25 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `productos` (
  `id` int NOT NULL AUTO_INCREMENT,
  `codigo_barras` varchar(50) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `nombre` varchar(150) COLLATE utf8mb4_spanish_ci NOT NULL,
  `descripcion` text COLLATE utf8mb4_spanish_ci,
  `categoria_id` int DEFAULT NULL,
  `proveedor_id` int DEFAULT NULL,
  `precio_compra` decimal(10,2) DEFAULT NULL,
  `precio_venta` decimal(10,2) NOT NULL,
  `stock_actual` int DEFAULT '0',
  `stock_minimo` int DEFAULT '5',
  `stock_maximo` int DEFAULT '100',
  `unidad_medida` varchar(20) COLLATE utf8mb4_spanish_ci DEFAULT 'UN',
  `fecha_vencimiento` date DEFAULT NULL,
  `controla_stock` tinyint(1) DEFAULT '1',
  `controla_vencimiento` tinyint(1) DEFAULT '0',
  `activo` tinyint(1) DEFAULT '1',
  `fecha_creacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  `fecha_actualizacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `codigo_barras` (`codigo_barras`),
  KEY `idx_productos_codigo_barras` (`codigo_barras`),
  KEY `idx_productos_nombre` (`nombre`),
  KEY `idx_productos_categoria` (`categoria_id`),
  KEY `fk_productos_proveedor` (`proveedor_id`),
  CONSTRAINT `fk_productos_categoria` FOREIGN KEY (`categoria_id`) REFERENCES `categorias` (`id`),
  CONSTRAINT `fk_productos_proveedor` FOREIGN KEY (`proveedor_id`) REFERENCES `proveedores` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=52 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `proveedores` (
  `id` int NOT NULL AUTO_INCREMENT,
  `nombre` varchar(150) COLLATE utf8mb4_spanish_ci NOT NULL,
  `cuit` varchar(13) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `telefono` varchar(20) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `email` varchar(100) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `direccion` text COLLATE utf8mb4_spanish_ci,
  `activo` tinyint(1) DEFAULT '1',
  `fecha_creacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `roles` (
  `id` int NOT NULL AUTO_INCREMENT,
  `nombre` varchar(50) COLLATE utf8mb4_spanish_ci NOT NULL,
  `descripcion` varchar(200) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `fecha_creacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `nombre` (`nombre`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `roles_permisos` (
  `rol_id` int NOT NULL,
  `permiso_id` int NOT NULL,
  PRIMARY KEY (`rol_id`,`permiso_id`),
  KEY `permiso_id` (`permiso_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `usuarios` (
  `id` int NOT NULL AUTO_INCREMENT,
  `username` varchar(50) COLLATE utf8mb4_spanish_ci NOT NULL,
  `password` varchar(255) COLLATE utf8mb4_spanish_ci NOT NULL,
  `nombre` varchar(100) COLLATE utf8mb4_spanish_ci NOT NULL,
  `apellido` varchar(100) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `email` varchar(100) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `rol_id` int NOT NULL,
  `activo` tinyint(1) DEFAULT '1',
  `fecha_creacion` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  `debe_cambiar_password` tinyint(1) DEFAULT '0',
  `intentos_fallidos` int NOT NULL DEFAULT '0',
  `bloqueado_hasta` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `username` (`username`),
  KEY `fk_usuarios_rol` (`rol_id`),
  CONSTRAINT `fk_usuarios_rol` FOREIGN KEY (`rol_id`) REFERENCES `roles` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `venta_detalles` (
  `id` int NOT NULL AUTO_INCREMENT,
  `venta_id` int NOT NULL,
  `producto_id` int NOT NULL,
  `cantidad` int NOT NULL,
  `precio_unitario` decimal(10,2) NOT NULL,
  `subtotal` decimal(12,2) NOT NULL,
  `descuento_porcentaje` decimal(5,2) DEFAULT '0.00',
  `cantidad_devuelta` int NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_venta_detalles_venta` (`venta_id`),
  KEY `fk_ventadet_producto` (`producto_id`),
  CONSTRAINT `fk_ventadet_producto` FOREIGN KEY (`producto_id`) REFERENCES `productos` (`id`),
  CONSTRAINT `fk_ventadet_venta` FOREIGN KEY (`venta_id`) REFERENCES `ventas` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=96 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `venta_pagos` (
  `id` int NOT NULL AUTO_INCREMENT,
  `venta_id` int NOT NULL,
  `forma_pago` varchar(50) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `monto` decimal(12,2) NOT NULL,
  `referencia` varchar(255) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `cuotas` int DEFAULT NULL,
  `banco` varchar(30) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `tipo_tarjeta` varchar(20) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `cuit` varchar(13) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `cbu` varchar(22) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `usuario_id` int NOT NULL,
  `fecha_pago` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_venta_pagos_venta` (`venta_id`),
  KEY `idx_venta_pagos_usuario` (`usuario_id`),
  KEY `idx_venta_pagos_forma` (`forma_pago`),
  KEY `idx_venta_pagos_fecha` (`fecha_pago`),
  CONSTRAINT `fk_ventapagos_usuario` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`),
  CONSTRAINT `fk_ventapagos_venta` FOREIGN KEY (`venta_id`) REFERENCES `ventas` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=48 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ventas` (
  `id` int NOT NULL AUTO_INCREMENT,
  `numero_venta` varchar(20) COLLATE utf8mb4_spanish_ci NOT NULL,
  `fecha_venta` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  `cliente_nombre` varchar(100) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `total_venta` decimal(12,2) NOT NULL,
  `estado_venta` varchar(20) COLLATE utf8mb4_spanish_ci DEFAULT 'ACTIVA',
  `tipo_venta` varchar(20) COLLATE utf8mb4_spanish_ci DEFAULT 'PUBLICO',
  `usuario_id` int NOT NULL,
  `caja_turno_id` int DEFAULT NULL,
  `cliente_id` int DEFAULT NULL,
  `descuento` decimal(12,2) NOT NULL DEFAULT '0.00',
  `motivo_anulacion` varchar(255) COLLATE utf8mb4_spanish_ci DEFAULT NULL,
  `usuario_anulacion_id` int DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `numero_venta` (`numero_venta`),
  KEY `idx_ventas_fecha` (`fecha_venta`),
  KEY `fk_ventas_caja_turno` (`caja_turno_id`),
  KEY `fk_ventas_usuario_anula` (`usuario_anulacion_id`),
  KEY `idx_ventas_estado` (`estado_venta`),
  KEY `idx_ventas_usuario` (`usuario_id`),
  KEY `idx_ventas_cliente` (`cliente_id`),
  CONSTRAINT `fk_ventas_caja_turno` FOREIGN KEY (`caja_turno_id`) REFERENCES `caja_turnos` (`id`),
  CONSTRAINT `fk_ventas_usuario` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`),
  CONSTRAINT `fk_ventas_usuario_anula` FOREIGN KEY (`usuario_anulacion_id`) REFERENCES `usuarios` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=43 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_spanish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;


-- =====================================================================
-- DATOS DE REFERENCIA (no son datos de ejemplo: el sistema no arranca sin ellos)
-- roles / permisos / roles_permisos, extraidos de la base real.
-- =====================================================================


/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

LOCK TABLES `roles` WRITE;
/*!40000 ALTER TABLE `roles` DISABLE KEYS */;
INSERT INTO `roles` (`id`, `nombre`, `descripcion`, `fecha_creacion`) VALUES (1,'ADMINISTRADOR','Acceso completo a todas las funcionalidades','2026-01-16 00:30:52');
INSERT INTO `roles` (`id`, `nombre`, `descripcion`, `fecha_creacion`) VALUES (2,'VENDEDOR','Ventas, gestión de productos y caja básica','2026-01-16 00:30:52');
INSERT INTO `roles` (`id`, `nombre`, `descripcion`, `fecha_creacion`) VALUES (3,'ENCARGADO','Reportes, gestión de precios y proveedores','2026-01-16 00:30:52');
/*!40000 ALTER TABLE `roles` ENABLE KEYS */;
UNLOCK TABLES;

LOCK TABLES `permisos` WRITE;
/*!40000 ALTER TABLE `permisos` DISABLE KEYS */;
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (1,'CAJA_APERTURA_CIERRE','Abrir y cerrar caja','CAJA','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (2,'CAJA_MOVIMIENTOS','Ver movimientos de caja','CAJA','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (3,'CAJA_REPORTES','Ver reportes de caja','CAJA','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (4,'VENTAS_NUEVA','Crear nuevas ventas','VENTAS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (5,'VENTAS_ANULAR','Anular ventas','VENTAS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (6,'VENTAS_HISTORIAL','Ver historial de ventas','VENTAS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (7,'PRODUCTOS_GESTION','Gestionar productos','PRODUCTOS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (8,'PRODUCTOS_PRECIOS','Modificar precios','PRODUCTOS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (9,'PRODUCTOS_STOCK','Gestionar stock','PRODUCTOS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (10,'CATEGORIAS_GESTION','Gestionar categorías','PRODUCTOS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (11,'COMPRAS_NUEVA','Crear nuevas compras','COMPRAS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (12,'COMPRAS_HISTORIAL','Ver historial de compras','COMPRAS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (13,'PROVEEDORES_GESTION','Gestionar proveedores','COMPRAS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (14,'CUENTAS_PAGAR','Gestionar cuentas a pagar','COMPRAS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (15,'CLIENTES_GESTION','Gestionar clientes','VENTAS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (16,'REPORTES_VER','Ver reportes generales','REPORTES','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (17,'REPORTES_EXPORTAR','Exportar reportes','REPORTES','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (18,'USUARIOS_GESTION','Gestionar usuarios','USUARIOS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (19,'ROLES_GESTION','Gestionar roles','USUARIOS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (20,'AUDITORIA_VER','Ver auditoría del sistema','USUARIOS','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (21,'CONFIGURACION_SISTEMA','Configurar parámetros del sistema','SISTEMA','2026-01-16 00:30:52');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (22,'DEVOLVER_VENTAS','Permite registrar devoluciones parciales de items',NULL,'2026-06-09 04:08:15');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (23,'COMPRAS_ANULAR','Cancelar o eliminar compras','COMPRAS','2026-06-17 07:05:46');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (24,'CUENTAS_CORRIENTES_GESTION','Cobrar deuda, ajustar limite de credito y dar de baja cuentas corrientes',NULL,'2026-08-08 19:22:07');
INSERT INTO `permisos` (`id`, `nombre`, `descripcion`, `modulo`, `fecha_creacion`) VALUES (25,'CLIENTES_ELIMINAR','Desactivar o eliminar definitivamente clientes','VENTAS','2026-09-20 00:00:00');
/*!40000 ALTER TABLE `permisos` ENABLE KEYS */;
UNLOCK TABLES;

LOCK TABLES `roles_permisos` WRITE;
/*!40000 ALTER TABLE `roles_permisos` DISABLE KEYS */;
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,1);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (2,1);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,1);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,2);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (2,2);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,2);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,3);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,3);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,4);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (2,4);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,4);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,5);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,5);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,6);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (2,6);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,6);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,7);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,7);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,8);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,9);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (2,9);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,9);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,10);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,10);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,11);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,11);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,12);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,12);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,13);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,13);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,14);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,15);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (2,15);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,15);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,16);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,16);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,17);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,17);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,18);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,19);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,20);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,20);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,21);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,22);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (2,22);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,22);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,23);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,24);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,24);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (1,25);
INSERT INTO `roles_permisos` (`rol_id`, `permiso_id`) VALUES (3,25);
/*!40000 ALTER TABLE `roles_permisos` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;


-- =====================================================================
-- CLAVE FORÁNEA QUE FALTA EN LA BASE REAL
-- =====================================================================
-- auditoria.usuario_id no tiene FK en la base de producción, aunque el
-- schema.sql viejo la declaraba. La consecuencia no es teórica: durante una
-- prueba se insertó una fila de auditoría con usuario_id inexistente y eso
-- dejó la pantalla "Logs de Actividad" inutilizable (EntityNotFoundException
-- al resolver el @ManyToOne). Se incluye acá para que toda base nueva la
-- tenga.
--
-- OJO: agregarla a la base EXISTENTE es una migración aparte, no cubierta por
-- este archivo, y hay que limpiar antes las filas huérfanas o el ALTER falla.
-- =====================================================================

ALTER TABLE auditoria
    ADD CONSTRAINT fk_auditoria_usuario
    FOREIGN KEY (usuario_id) REFERENCES usuarios(id);

-- =====================================================================
-- USUARIO ADMINISTRADOR INICIAL
-- =====================================================================
-- Antes esta fila traía una contraseña inicial fija ("admin", hasheada) que
-- cualquiera podía ver leyendo este archivo (es público en el repo). Con
-- debe_cambiar_password=TRUE el login exige cambiarla antes de poder usar el
-- sistema, pero NO impide el primer login en sí — quien conociera "admin" y
-- llegara antes que el instalador real se quedaba con la cuenta.
--
-- Por eso este hash NO es de ninguna contraseña real: es el hash BCrypt de un
-- valor aleatorio de 32 bytes generado una sola vez y descartado (no existe
-- registro de ese valor en ningún lado). Con esto, NADIE puede loguearse como
-- admin hasta que se corra la herramienta de instalación inicial, que genera
-- una contraseña nueva con SecureRandom y la muestra una única vez.
--
-- Ver: com.kiosco.util.SetupAdminInicial (clase con main(), se corre una sola
-- vez después de aplicar este schema.sql, antes de entregar el sistema).
-- =====================================================================

INSERT INTO usuarios (username, password, nombre, apellido, email, rol_id, activo, debe_cambiar_password)
SELECT 'admin',
  '$2a$10$Evt3hdWGPuekGHVAIVs33eMNoKq2hoMlMfxeH/298CFdHJlnwfs9e',
       'Administrador', 'Sistema', 'admin@kiosco.local',
       r.id, TRUE, TRUE
FROM roles r
WHERE r.nombre = 'ADMINISTRADOR';

-- =====================================================================
-- VERIFICACIÓN
-- =====================================================================
-- SELECT COUNT(*) FROM information_schema.TABLES  WHERE TABLE_SCHEMA='kiosco_ventas';   -- 21
-- SELECT COUNT(*) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA='kiosco_ventas'; -- 0
-- SELECT COUNT(*) FROM roles;           -- 3
-- SELECT COUNT(*) FROM permisos;        -- 24  (1:1 con com.kiosco.constants.Permisos)
-- SELECT COUNT(*) FROM roles_permisos;  -- 49
-- SELECT COUNT(*) FROM usuarios;        -- 1
