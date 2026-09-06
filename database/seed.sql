-- =====================================================================
-- kiosco_ventas — datos de EJEMPLO para desarrollo y pruebas
-- 2026-08-09
--
-- NO se ejecuta por defecto y NO debe correrse en producción.
-- Requiere que database/schema.sql ya se haya aplicado.
--
--     mysql -u root kiosco_ventas < database/seed.sql
--
-- POR QUÉ ESTÁ SEPARADO
-- Antes estos datos vivían dentro de schema.sql, así que cualquiera que creara
-- la base se llevaba puestos 4 usuarios con contraseña en TEXTO PLANO
-- (admin123 / vendedor123 / supervisor123). Si alguno sobrevivía en una
-- instalación real, era una cuenta con contraseña conocida y publicada en el
-- repositorio.
--
-- Acá los usuarios de prueba se guardan HASHEADOS con BCrypt, igual que los
-- reales. Las contraseñas quedan documentadas abajo porque son de desarrollo:
-- no son un secreto, son parte del entorno de pruebas. Aun así, no crees estos
-- usuarios en una instalación de verdad.
-- =====================================================================

-- Sin USE a propósito: la base la elige quien ejecuta el comando. Antes este
-- script traía "USE kiosco_ventas;", así que ignoraba el nombre que se le
-- pasara y escribía en producción aunque uno apuntara a una base de prueba.

-- ── Usuarios de desarrollo ───────────────────────────────────────────
-- vendedor1  / vendedor123   (rol VENDEDOR)
-- encargado1 / encargado123  (rol ENCARGADO)
-- El admin lo crea schema.sql; acá no se repite.

INSERT INTO usuarios (username, password, nombre, apellido, email, rol_id, activo, debe_cambiar_password)
SELECT 'vendedor1', '$2a$10$0uJ5WygffT8rkzmDaAzLR.MDgS/ML.tu9AB8h5M1YzfTQITcXdntW',
       'Juan', 'Pérez', 'vendedor1@kiosco.local', r.id, TRUE, FALSE
FROM roles r WHERE r.nombre = 'VENDEDOR';

INSERT INTO usuarios (username, password, nombre, apellido, email, rol_id, activo, debe_cambiar_password)
SELECT 'encargado1', '$2a$10$6G9cS9I81T8wFyfoOSa.B.E9ilv3IYrucncdtBxtYsRUfYw4FuCBi',
       'María', 'González', 'encargado1@kiosco.local', r.id, TRUE, FALSE
FROM roles r WHERE r.nombre = 'ENCARGADO';

-- ── Configuración del negocio ────────────────────────────────────────
-- La app tolera que falten (ConfiguracionService.getString devuelve el default),
-- pero con estas filas la pantalla de configuración arranca con algo cargado.

INSERT INTO configuracion (clave, valor, descripcion) VALUES
    ('nombre_negocio',      'Kiosco Demo',  'Nombre que se muestra en el login y los tickets'),
    ('moneda_simbolo',      '$',            'Símbolo de moneda'),
    ('direccion',           'Av. Siempre Viva 742', 'Dirección del local'),
    ('telefono',            '000-0000',     'Teléfono del local'),
    ('cuit',                '20-00000000-0','CUIT del local'),
    ('banco_transferencia', '',             'Banco para transferencias'),
    ('cbu',                 '',             'CBU para transferencias'),
    ('alias',               '',             'Alias para transferencias'),
    ('logo_path',           '',             'Ruta al logo que se muestra en el login');

-- ── Catálogo ─────────────────────────────────────────────────────────

INSERT INTO categorias (nombre, descripcion) VALUES
    ('Bebidas',   'Gaseosas, jugos, aguas'),
    ('Snacks',    'Papas fritas, galletitas, chocolates'),
    ('Lácteos',   'Leche, quesos, yogures'),
    ('Panadería', 'Pan, facturas'),
    ('Limpieza',  'Productos de limpieza'),
    ('Higiene',   'Higiene personal');

INSERT INTO proveedores (nombre, cuit, telefono, email, direccion) VALUES
    ('Distribuidora Central', '30-11111111-1', '000-1111', 'central@ejemplo.local', 'Ruta 5 Km 10'),
    ('Bebidas del Litoral',   '30-22222222-2', '000-2222', 'bebidas@ejemplo.local', 'Av. Costanera 500');

INSERT INTO productos (codigo_barras, nombre, descripcion, categoria_id, proveedor_id,
                       precio_compra, precio_venta, stock_actual, stock_minimo, stock_maximo,
                       unidad_medida, controla_stock, controla_vencimiento, activo)
SELECT '7790000000011', 'Gaseosa Cola 2L', 'Bebida gaseosa 2 litros',
       c.id, p.id, 800.00, 1200.00, 50, 10, 100, 'unidad', TRUE, FALSE, TRUE
FROM categorias c, proveedores p WHERE c.nombre='Bebidas' AND p.nombre='Bebidas del Litoral';

INSERT INTO productos (codigo_barras, nombre, descripcion, categoria_id, proveedor_id,
                       precio_compra, precio_venta, stock_actual, stock_minimo, stock_maximo,
                       unidad_medida, controla_stock, controla_vencimiento, activo)
SELECT '7790000000028', 'Papas Fritas 150g', 'Papas fritas sabor original',
       c.id, p.id, 450.00, 750.00, 30, 5, 60, 'unidad', TRUE, TRUE, TRUE
FROM categorias c, proveedores p WHERE c.nombre='Snacks' AND p.nombre='Distribuidora Central';

INSERT INTO productos (codigo_barras, nombre, descripcion, categoria_id, proveedor_id,
                       precio_compra, precio_venta, stock_actual, stock_minimo, stock_maximo,
                       unidad_medida, controla_stock, controla_vencimiento, activo)
SELECT '7790000000035', 'Leche Entera 1L', 'Leche entera larga vida',
       c.id, p.id, 600.00, 950.00, 40, 8, 80, 'unidad', TRUE, TRUE, TRUE
FROM categorias c, proveedores p WHERE c.nombre='Lácteos' AND p.nombre='Distribuidora Central';

-- ── Clientes y cuentas corrientes ────────────────────────────────────

INSERT INTO clientes (nombre, apellido, documento, telefono, email, direccion) VALUES
    ('Ana',    'Martínez',  '20000001', '000-0001', 'ana@ejemplo.local',    'Calle 1 nro 100'),
    ('Carlos', 'Rodríguez', '20000002', '000-0002', 'carlos@ejemplo.local', 'Calle 2 nro 200');

INSERT INTO cuentas_corrientes (cliente_id, limite_credito, saldo_deuda, usuario_id, activa)
SELECT c.id, 50000.00, 0.00, u.id, TRUE
FROM clientes c, usuarios u
WHERE c.documento = '20000001' AND u.username = 'admin';

INSERT INTO cuentas_corrientes (cliente_id, limite_credito, saldo_deuda, usuario_id, activa)
SELECT c.id, 30000.00, 0.00, u.id, TRUE
FROM clientes c, usuarios u
WHERE c.documento = '20000002' AND u.username = 'admin';

-- =====================================================================
-- NO se siembran ventas, compras ni turnos de caja a propósito: son datos
-- transaccionales que el sistema genera solo, y sembrarlos a mano deja saldos
-- de cuenta corriente, stock y arqueos de caja que no se corresponden entre sí.
-- Para probar esos flujos, usá la aplicación.
-- =====================================================================
