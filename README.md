# Sistema de Ventas para Kiosco

Aplicacion de escritorio desarrollada en Java para administrar la operatoria de
un kiosco: ventas, stock, caja, clientes, cuentas corrientes, compras a
proveedores, reportes y auditoria.

Es un sistema utilizado por un comercio en su operativa diaria y mantenido
para acompañar sus necesidades de ventas, stock y administración.

Este proyecto fue creado como sistema de gestion completo, con foco en separar
responsabilidades, mantener reglas de negocio fuera de la interfaz grafica y
organizar el acceso a datos de forma mantenible.

## Objetivo del proyecto

Resolver la gestion diaria de un comercio chico desde una aplicacion de
escritorio simple de operar, pero con estructura suficiente para crecer sin
mezclar toda la logica en las pantallas.

El sistema cubre operaciones frecuentes como vender, controlar stock, manejar
caja, administrar clientes con cuenta corriente, registrar compras y consultar
historiales.

## Funcionalidades

- Punto de venta con busqueda de productos.
- Gestion de productos, categorias y proveedores.
- Control de stock y movimientos manuales.
- Apertura, movimientos y cierre de caja.
- Historial de ventas y compras.
- Clientes y cuentas corrientes.
- Cuentas a pagar a proveedores.
- Usuarios, roles y permisos.
- Auditoria de acciones relevantes.
- Reportes operativos.

## Stack tecnico

- Java 17
- Swing
- Maven
- MySQL (servidor 9.1, driver mysql-connector-java 8.0.33)
- JPA / Hibernate 5.6.15
- HikariCP 5.1.0
- SLF4J 1.7.36 + Logback 1.2.12
- jBCrypt 0.4
- JUnit 4.13.2

La persistencia va por JPA/Hibernate. Dos DAOs (`ReporteDAO` y
`ConfiguracionDAO`) usan SQL nativo para consultas de agregacion, pero lo hacen
sobre la conexion del propio `EntityManager` (`Session.doWork`), no por una via
de acceso paralela.

## Arquitectura

El proyecto esta organizado por capas:

```text
ui          -> pantallas Swing
controller  -> coordinacion entre vistas y casos de uso
service     -> reglas de negocio y control de permisos
dao         -> acceso a datos
model       -> entidades JPA y DTOs del dominio
constants   -> constantes de dominio y excepciones propias
session     -> usuario autenticado de la sesion actual
util        -> utilidades compartidas (tema visual, validaciones, seguridad)
```

La idea principal es evitar que la interfaz grafica conozca detalles de SQL o
persistencia. Las pantallas delegan en servicios, y los servicios usan DAOs para
leer o guardar informacion.

## Decisiones de diseno

- Separacion entre UI, servicios, DAOs y modelos para reducir acoplamiento.
- Uso de servicios para concentrar reglas de negocio.
- DAOs dedicados para encapsular consultas y operaciones de persistencia.
- Validaciones antes de ejecutar operaciones sensibles como ventas, caja o
cuentas corrientes.
- Registro de auditoria para acciones relevantes.
- Manejo de configuracion local de base de datos fuera del codigo fuente.

### Seguridad

- **Contrasenas hasheadas con BCrypt** (jBCrypt, salt por usuario). La base no
  guarda contrasenas en texto plano, y el alta de usuarios usa el mismo camino
  de hashing que el cambio de contrasena.
- **Autorizacion en la capa de servicio, no solo en la interfaz.** Ocultar un
  boton no es un control de acceso: las operaciones sensibles verifican el
  permiso como primera linea del metodo y cortan con `SinPermisoException`
  (`constants/`), que la UI distingue de un error tecnico y muestra como
  "Accion no autorizada". Los permisos se resuelven por rol, con cache de
  5 minutos e invalidacion al cambiar un usuario.

### Observabilidad

- **Logging con SLF4J + Logback** a archivo rotativo en
  `~/.kiosco-sistema/logs/kiosco.log` (10 MB por archivo, tope de 100 MB).
  No quedan `printStackTrace` ni `System.err` en el codigo: un fallo en
  produccion deja rastro consultable en vez de perderse en una consola que
  nadie mira. La severidad se asigna por consecuencia real: `ERROR` cuando la
  operacion que el usuario pidio no se completo, `WARN` cuando falla una carga
  secundaria y la aplicacion sigue operando.
- Los mensajes registran el hecho, no los datos del negocio: numero de venta si,
  carrito y saldo del cliente no; nombre de usuario si, contrasena nunca.

### Integridad de los datos

- **Una sola definicion por regla de calculo.** Los totales de caja se calculan
  por consulta en la capa de servicio. Antes existia ademas un trigger de MySQL
  que los mantenia con una formula distinta, de modo que el mismo turno mostraba
  cifras diferentes segun la pantalla; el trigger se elimino y quedo una unica
  fuente de verdad.
- Las 18 entidades JPA implementan `equals`/`hashCode` por identidad de base,
  resolviendo el proxy de Hibernate con `Hibernate.getClass()` para que una
  entidad cargada de forma diferida siga siendo igual a si misma.

## Base de datos

El sistema usa MySQL y mantiene los scripts separados por proposito:

```text
database/
+-- schema.sql     estructura + datos que el sistema necesita para funcionar
+-- seed.sql       datos de ejemplo para desarrollo
+-- migrations/    cambios posteriores, con fecha
```

- **`schema.sql`** crea las 21 tablas y carga los datos sin los cuales el
  sistema no arranca: los 3 roles, los 24 permisos, las 49 asignaciones de
  permiso por rol, y el usuario `admin` inicial (marcado para cambio obligatorio
  de contrasena en el primer ingreso). La estructura se regenera desde la base
  real con `mysqldump --no-data --routines --triggers`, para que no pueda quedar
  desfasada respecto de lo que corre de verdad.
- **`seed.sql`** es opcional: trae datos de ejemplo para desarrollo y pruebas
  (productos, categorias, clientes, proveedores, cuentas corrientes y dos
  usuarios de prueba). Esta separado justamente para poder instalar el sistema
  en produccion sin ningun dato ficticio.
- **`migrations/`** guarda cada cambio posterior en un archivo fechado
  (`2026-08-09_drop_trigger_totales_caja.sql`), de modo que una base ya en uso
  se pueda poner al dia sin recrearla.

### Puesta en marcha

El nombre de la base lo elige quien instala. Los scripts no lo deciden: hay que
crear la base primero y despues pasarsela al comando.

```sql
CREATE DATABASE kiosco_ventas
    CHARACTER SET utf8mb4 COLLATE utf8mb4_spanish_ci;
```

```bash
mysql -u root kiosco_ventas < database/schema.sql
mysql -u root kiosco_ventas < database/seed.sql    # opcional: datos de ejemplo
```

**Las migraciones NO van en una instalacion nueva.** `schema.sql` se regenera
desde la base real, asi que ya las tiene incorporadas; correrlas encima falla
(`Duplicate foreign key constraint name`). `database/migrations/` sirve para
poner al dia una base que ya esta en uso: se aplican, en orden de fecha, solo
las posteriores a la fecha del esquema.

La collation `utf8mb4_spanish_ci` no es decorativa: hace que los `LIKE` de las
busquedas por nombre no distingan mayusculas ni acentos. Con otra collation, el
buscador de productos y clientes se comporta distinto.

Ninguno de los scripts contiene `USE`, `CREATE DATABASE` ni `DROP DATABASE`, a
proposito: un script que elige la base por su cuenta ignora el nombre que se le
pase por linea de comandos, asi que apuntarlo a una base de prueba termina
escribiendo en produccion. Para instalar en otra base, alcanza con cambiar el
nombre en los tres comandos de arriba.

Como consecuencia, `schema.sql` tampoco borra nada: si la base ya tiene las
tablas, falla en vez de pisarlas. Rehacerla desde cero es una decision explicita
de quien administra (`DROP DATABASE ...`), no un efecto de ejecutar el script.

Las credenciales locales se configuran en un archivo `db.properties`, que esta
en `.gitignore` y no se versiona para evitar exponer datos sensibles.

## Pruebas

`mvn test` ejecuta la suite de JUnit sobre las validaciones de dominio
(obligatoriedad, formatos, telefono, email, y digito verificador de CUIT segun
el algoritmo de modulo 11 de AFIP).

## Privacidad de los datos

- No se suben credenciales reales.
- No se suben datos reales de clientes, ventas o proveedores.
- Las claves iniciales deben cambiarse antes de usar el sistema en un entorno
  real.
- El acceso a funciones administrativas se controla mediante roles y permisos.

## Estado del proyecto

Proyecto en desarrollo activo. La base principal esta implementada y se siguen
agregando mejoras sobre ventas, devoluciones, auditoria, caja y cuentas
corrientes.

## Lo que demuestra este proyecto

- Desarrollo de aplicaciones de escritorio con Java Swing.
- Organizacion por capas y separacion de responsabilidades.
- Modelado de datos para operaciones comerciales reales.
- Integracion con MySQL mediante JPA/Hibernate.
- Manejo de reglas de negocio en servicios.
- Control de usuarios, roles, permisos y auditoria, con la autorizacion aplicada
  en la capa de negocio y no solo en la interfaz.
- Criterio para mantener configuracion sensible fuera del repositorio.
- Manejo de errores con logging persistente y severidad segun consecuencia real.
