-- Solo lo ejecuta Hibernate cuando corre con hbm2ddl.auto=create (o sea, solo
-- en la suite de tests con H2 -Dkiosco.env=test - ver db-test.properties).
-- En produccion (hbm2ddl.auto=validate) Hibernate ni lo mira.
--
-- permisos y roles_permisos NO son @Entity (PermissionManager las consulta
-- con SQL nativo, ver su propio comentario de clase), asi que
-- hbm2ddl.auto=create no las crea junto con el resto de las tablas mapeadas
-- - hay que crearlas y sembrarlas a mano aca. Los datos (ids de rol/permiso,
-- nombres) son una copia 1:1 de los INSERT reales de database/schema.sql
-- (2026-09-20), para que los tests de permisos usen la matriz real y no una
-- inventada.

-- El extractor de import.sql de Hibernate (SingleLineSqlCommandExtractor, el
-- default con hbm2ddl.auto) parte por línea, no entiende una sentencia
-- multilínea — por eso cada CREATE TABLE va en una sola línea acá.
CREATE TABLE permisos (id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, nombre VARCHAR(100) NOT NULL UNIQUE, descripcion VARCHAR(200), modulo VARCHAR(50), fecha_creacion TIMESTAMP DEFAULT CURRENT_TIMESTAMP);

CREATE TABLE roles_permisos (rol_id INT NOT NULL, permiso_id INT NOT NULL, PRIMARY KEY (rol_id, permiso_id));

-- Tampoco es @Entity. Vacía a propósito: TicketPrinter.buildTicket() la
-- consulta (SELECT valor FROM configuracion WHERE clave = ?) al armar el
-- texto del ticket después de cada venta. Sin esta tabla, esa consulta
-- rompía con "Table CONFIGURACION not found" en cada test que llama
-- procesarVentaCompleta — no hacía fallar el test (VentaService.
-- construirTextoTicket atrapa esa excepción a propósito y sigue sin ticket),
-- pero ensuciaba la salida de mvn test con un stack trace por venta.
CREATE TABLE configuracion (id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, clave VARCHAR(100) NOT NULL UNIQUE, valor TEXT, descripcion VARCHAR(200));

-- Tampoco es @Entity. Contador atómico de VentaDAO.generarNumeroVenta — ver
-- database/migrations/2026-09-21_secuencia_numero_venta.sql para el porqué
-- (reemplaza el viejo SELECT MAX(numero_venta)+1, que tenía una carrera real
-- verificada en ejecución contra MySQL con dos hilos).
CREATE TABLE venta_secuencia (id INT NOT NULL PRIMARY KEY, valor BIGINT NOT NULL);
INSERT INTO venta_secuencia (id, valor) VALUES (1, 0);

INSERT INTO roles (id, nombre, descripcion) VALUES (1,'ADMINISTRADOR','Acceso completo a todas las funcionalidades');
INSERT INTO roles (id, nombre, descripcion) VALUES (2,'VENDEDOR','Ventas, gestion de productos y caja basica');
INSERT INTO roles (id, nombre, descripcion) VALUES (3,'ENCARGADO','Reportes, gestion de precios y proveedores');

INSERT INTO permisos (id, nombre, modulo) VALUES (1,'CAJA_APERTURA_CIERRE','CAJA');
INSERT INTO permisos (id, nombre, modulo) VALUES (2,'CAJA_MOVIMIENTOS','CAJA');
INSERT INTO permisos (id, nombre, modulo) VALUES (3,'CAJA_REPORTES','CAJA');
INSERT INTO permisos (id, nombre, modulo) VALUES (4,'VENTAS_NUEVA','VENTAS');
INSERT INTO permisos (id, nombre, modulo) VALUES (5,'VENTAS_ANULAR','VENTAS');
INSERT INTO permisos (id, nombre, modulo) VALUES (6,'VENTAS_HISTORIAL','VENTAS');
INSERT INTO permisos (id, nombre, modulo) VALUES (7,'PRODUCTOS_GESTION','PRODUCTOS');
INSERT INTO permisos (id, nombre, modulo) VALUES (8,'PRODUCTOS_PRECIOS','PRODUCTOS');
INSERT INTO permisos (id, nombre, modulo) VALUES (9,'PRODUCTOS_STOCK','PRODUCTOS');
INSERT INTO permisos (id, nombre, modulo) VALUES (10,'CATEGORIAS_GESTION','PRODUCTOS');
INSERT INTO permisos (id, nombre, modulo) VALUES (11,'COMPRAS_NUEVA','COMPRAS');
INSERT INTO permisos (id, nombre, modulo) VALUES (12,'COMPRAS_HISTORIAL','COMPRAS');
INSERT INTO permisos (id, nombre, modulo) VALUES (13,'PROVEEDORES_GESTION','COMPRAS');
INSERT INTO permisos (id, nombre, modulo) VALUES (14,'CUENTAS_PAGAR','COMPRAS');
INSERT INTO permisos (id, nombre, modulo) VALUES (15,'CLIENTES_GESTION','VENTAS');
INSERT INTO permisos (id, nombre, modulo) VALUES (16,'REPORTES_VER','REPORTES');
INSERT INTO permisos (id, nombre, modulo) VALUES (17,'REPORTES_EXPORTAR','REPORTES');
INSERT INTO permisos (id, nombre, modulo) VALUES (18,'USUARIOS_GESTION','USUARIOS');
INSERT INTO permisos (id, nombre, modulo) VALUES (19,'ROLES_GESTION','USUARIOS');
INSERT INTO permisos (id, nombre, modulo) VALUES (20,'AUDITORIA_VER','USUARIOS');
INSERT INTO permisos (id, nombre, modulo) VALUES (21,'CONFIGURACION_SISTEMA','SISTEMA');
INSERT INTO permisos (id, nombre, modulo) VALUES (22,'DEVOLVER_VENTAS',NULL);
INSERT INTO permisos (id, nombre, modulo) VALUES (23,'COMPRAS_ANULAR','COMPRAS');
INSERT INTO permisos (id, nombre, modulo) VALUES (24,'CUENTAS_CORRIENTES_GESTION',NULL);
INSERT INTO permisos (id, nombre, modulo) VALUES (25,'CLIENTES_ELIMINAR','VENTAS');

INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,1);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (2,1);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,1);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,2);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (2,2);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,2);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,3);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,3);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,4);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (2,4);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,4);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,5);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,5);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,6);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (2,6);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,6);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,7);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,7);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,8);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,9);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (2,9);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,9);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,10);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,10);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,11);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,11);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,12);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,12);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,13);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,13);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,14);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,15);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (2,15);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,15);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,16);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,16);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,17);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,17);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,18);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,19);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,20);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,20);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,21);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,22);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (2,22);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,22);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,23);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,24);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,24);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (1,25);
INSERT INTO roles_permisos (rol_id, permiso_id) VALUES (3,25);
