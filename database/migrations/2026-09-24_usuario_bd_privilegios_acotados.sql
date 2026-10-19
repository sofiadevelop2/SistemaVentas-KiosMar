-- 2026-09-24 — Usuario de BD con privilegios acotados para la app
--
-- Contexto: KiosMar es un cliente de escritorio que se conecta DIRECTO a
-- MySQL (no hay una API en el medio que filtre lo que se puede pedir). Todo
-- el control de acceso (SinPermisoException, Permisos.*) vive en la capa
-- service DE LA APP; quien tenga las credenciales de db.properties puede
-- abrir cualquier cliente MySQL (Workbench, mysql, DBeaver) y saltarse esa
-- capa entera. db.properties.example venía con db.username=root: cualquiera
-- con ese archivo tenía control total del SERVIDOR MySQL completo, no solo
-- de kiosco_ventas (crear/borrar otras bases, otros usuarios, etc.).
--
-- Este script crea un usuario dedicado con exactamente lo que la app usa en
-- producción y nada más:
--   - SELECT/INSERT/UPDATE/DELETE sobre kiosco_ventas.* (CRUD normal).
--   - Nada de CREATE/ALTER/DROP/INDEX: hibernate.hbm2ddl.auto=validate en
--     producción (ver HibernateUtil) solo LEE metadata para comparar contra
--     las entidades, no necesita permiso de escritura de esquema. Correr una
--     migración nueva se sigue haciendo con un usuario administrativo aparte
--     (root o el que uses vos), nunca con este.
--   - Nada de GRANT OPTION, ni acceso a otras bases ni a mysql.* — así una
--     fuga de db.properties (el archivo vive sin cifrar en cada PC del
--     kiosco) no compromete el servidor entero.
--
-- Idempotente: CREATE USER IF NOT EXISTS + GRANT (GRANT vuelve a aplicar el
-- mismo conjunto si ya existía, no lo duplica ni lo amplía). Probado en
-- ejecución real: cargado dos veces seguidas sobre la misma base, sin error.
--
-- IMPORTANTE — completar antes de correr:
--   Reemplazá 'CAMBIAR_ESTA_PASSWORD' por una contraseña propia elegida por
--   quien instala. Este archivo se sube al repositorio (es un migration
--   fechado, como los demás) así que NUNCA debe quedar con una contraseña
--   real puesta — así como schema.sql no trae una contraseña de admin
--   conocible, este script tampoco.
--
-- DESDE DÓNDE SE PUEDE CONECTAR: el usuario se crea como 'kiosmar_app'@'localhost', o sea
-- que solo acepta conexiones desde la misma PC (con '%' aceptaría a CUALQUIER equipo de la
-- red que conozca la contraseña).
-- Si la base vive en OTRA máquina de la red del local, reemplazá 'localhost' (las 2 veces) por
-- la IP fija de la PC de caja, por ejemplo '192.168.0.20', o por un rango '192.168.0.%'.
-- Nunca '%' solo. Si el usuario ya existe con '%', se elimina con DROP USER de ese
-- usuario@'%' y se vuelve a correr este script.
--
-- Después de correrlo, actualizá db.properties (que NO se sube, ver
-- .gitignore) con db.username=kiosmar_app y la contraseña que hayas puesto.

CREATE USER IF NOT EXISTS 'kiosmar_app'@'localhost' IDENTIFIED BY 'CAMBIAR_ESTA_PASSWORD';

GRANT SELECT, INSERT, UPDATE, DELETE ON kiosco_ventas.* TO 'kiosmar_app'@'localhost';

FLUSH PRIVILEGES;
