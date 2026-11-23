# Sistema de Ventas para Kiosco

Aplicacion de escritorio desarrollada en Java para administrar la operatoria de
un kiosco: ventas, stock, caja, clientes, cuentas corrientes, compras a
proveedores, reportes y auditoria.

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
- MySQL (servidor 9.1, driver com.mysql:mysql-connector-j 8.4.0)
- JPA / Hibernate 5.6.15
- HikariCP 5.1.0
- SLF4J 1.7.36 + Logback 1.2.13
- jBCrypt 0.4
- JUnit 4.13.2

La persistencia va toda por JPA/Hibernate: cada tabla tiene su entidad
(`@Entity`) y todo acceso pasa por el `EntityManager`, sin JDBC a mano. Las
consultas son JPQL; solo los cinco reportes de ventas de `ReporteDAO` son
consultas nativas (`em.createNativeQuery`), porque usan una subconsulta en el
FROM y `DATE()`, que JPQL no tiene.

## Arquitectura

El proyecto esta organizado por capas:

```text
ui          -> pantallas Swing
ui.soporte  -> ayudas de pantalla: tema visual, avisos, errores, cargas en segundo plano
controller  -> coordinacion entre vistas y casos de uso
service     -> reglas de negocio y control de permisos
dao         -> acceso a datos
model       -> entidades JPA y DTOs del dominio
constants   -> constantes de dominio y excepciones propias
session     -> usuario autenticado de la sesion actual
infra       -> conexion a la base (Hibernate/HikariCP) y cache de permisos
util        -> funciones puras: formato, fechas, montos, validaciones, contrasenas
herramientas-> programas de consola (alta del admin, reset de contrasena, datos de prueba)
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
  La aplicacion en si no usa `printStackTrace` ni `System.err`: un fallo en
  produccion deja rastro consultable en vez de perderse en una consola que
  nadie mira. (Las excepciones son las tres herramientas de consola de
  `herramientas/` —`SetupAdminInicial`, `ResetPasswordEmergencia` y
  `CargarDatosDemo`—, que no corren dentro de la app y escriben en la consola
  a proposito, porque las usa una persona mirando esa ventana).
  La severidad se asigna por consecuencia real: `ERROR` cuando la
  operacion que el usuario pidio no se completo, `WARN` cuando falla una carga
  secundaria y la aplicacion sigue operando.
- Los mensajes registran el hecho, no los datos del negocio: numero de venta si,
  saldo del cliente no; nombre de usuario si, contrasena nunca. (Pendiente: el
  aviso de una venta que no se pudo guardar incluye su total; ver
  `docs/diagnostico/fase-3.md`, F3-05).

### Integridad de los datos

- **Una sola definicion por regla de calculo.** Los totales de caja se calculan
  por consulta en la capa de servicio. Antes existia ademas un trigger de MySQL
  que los mantenia con una formula distinta, de modo que el mismo turno mostraba
  cifras diferentes segun la pantalla; el trigger se elimino y quedo una unica
  fuente de verdad.
- 20 de las 21 entidades JPA heredan de `EntidadBase`, que implementa
  `equals`/`hashCode` por identidad de base, resolviendo el proxy de Hibernate
  con `Hibernate.getClass()` para que una entidad cargada de forma diferida siga
  siendo igual a si misma. La que no hereda es `VentaSecuencia`: una sola fila
  (el contador de numeros de venta) que nunca se compara.

## Base de datos

El sistema usa MySQL y mantiene los scripts separados por proposito:

```text
database/
+-- schema.sql     estructura + datos que el sistema necesita para funcionar
+-- seed.sql       datos de ejemplo para desarrollo
+-- migrations/    cambios posteriores, con fecha
```

- **`schema.sql`** crea las 21 tablas y carga los datos sin los cuales el
  sistema no arranca: los 3 roles, los 25 permisos, las 51 asignaciones de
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
# Numeración de ventas (V-00000001, ...): schema.sql todavía no trae esta tabla.
# Sin este paso, la primera venta falla con "Table 'venta_secuencia' doesn't exist".
mysql -u root kiosco_ventas < database/migrations/2026-09-21_secuencia_numero_venta.sql
# Garantía en la base de una sola caja abierta a la vez (schema.sql no la trae).
mysql -u root kiosco_ventas < database/migrations/2026-11-09_una_sola_caja_abierta.sql
# Opcionales: quitan columnas que la aplicación ya no usa.
mysql -u root kiosco_ventas < database/migrations/2026-11-12_quitar_deuda_total_clientes.sql
mysql -u root kiosco_ventas < database/migrations/2026-11-12_quitar_fecha_ultima_compra.sql
mysql -u root kiosco_ventas < database/seed.sql    # opcional: datos de ejemplo

# Usuario con privilegios acotados para que use la app en tiempo de ejecucion
# (editar ANTES la contrasena del script: si queda 'CAMBIAR_ESTA_PASSWORD',
# cualquiera en la PC entra a la base con esa clave publicada en el repo; por eso
# la app no arranca si el .env tiene 'CAMBIAR_ESTA_PASSWORD' o 'COMPLETAR'):
mysql -u root kiosco_ventas < database/migrations/2026-09-24_usuario_bd_privilegios_acotados.sql
```

`root` es solo para estos pasos de instalacion (crear tablas, cargar datos
iniciales): es un usuario administrativo que vos usas una vez, nunca el que
la app guarda en su configuracion. La app en si corre con `kiosmar_app`,
creado por la migracion de arriba.

**En una instalacion nueva van solo las migraciones de arriba** (verificado
instalando desde cero en MariaDB, 2026-11-13: 22 tablas, sin errores):

| Migracion | En una instalacion nueva |
|---|---|
| `2026-09-21_secuencia_numero_venta` | **Obligatoria** (crea `venta_secuencia`) |
| `2026-11-09_una_sola_caja_abierta` | **Obligatoria** (indice unico de caja abierta) |
| `2026-09-24_usuario_bd_privilegios_acotados` | **Obligatoria**, editando antes la contrasena |
| `2026-11-12_quitar_deuda_total_clientes`, `2026-11-12_quitar_fecha_ultima_compra` | Opcionales (columnas sin uso) |
| `2026-08-09_fk_auditoria_usuario` | **No correr**: ya esta en `schema.sql` y falla con `Duplicate key` |
| Las demas | No hacen nada: ya estan en `schema.sql` o corrigen datos viejos |

`database/migrations/` sirve sobre todo para poner al dia una base que ya esta
en uso: se aplican, en orden de fecha, solo las posteriores a la ultima que se
corrio. Todas se pueden correr dos veces salvo `fk_auditoria_usuario`.

**Empezar a usarlo en serio con la base que ya existe:** `database/limpiar_datos_de_prueba.sql`
vacia todo lo cargado (ventas, caja, compras, fiado, stock, productos, categorias,
proveedores, clientes y Logs) y deja usuarios, roles, permisos y configuracion. La
proxima venta vuelve a ser V-00000001. Se corre como root desde phpMyAdmin, despues de
hacer un backup.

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

Las credenciales se configuran en `~/.kiosco-sistema/.env` (en el home de
quien corre la app, no dentro del proyecto): copiar `.env.example` a esa
ruta y completar `db.password` con la contrasena del usuario `kiosmar_app`.
No es solo por costumbre — Maven empaqueta todo lo que hay en
`src/main/resources` dentro del `.jar` final (`jar-with-dependencies`), asi
que un archivo de credenciales ahi adentro termina viajando con la
aplicacion que se entrega, sin importar que este en `.gitignore` (eso solo
protege el repositorio git, no lo que el build empaqueta). Con el archivo
fuera del arbol del proyecto, Maven no tiene nada que empaquetar.

### Herramientas de linea de comandos

Viven en el paquete `com.kiosco.herramientas` (separadas de la aplicacion) y se
corren desde la raiz del proyecto, con el `.jar` ya compilado:

| Herramienta | Para que |
|---|---|
| `SetupAdminInicial` | Habilita la cuenta `admin` despues de instalar (una sola vez). |
| `ResetPasswordEmergencia <usuario>` | Contrasena temporal si nadie puede entrar. |
| `CargarDatosDemo` | Llena una base vacia (por ejemplo, despues de `database/limpiar_datos_de_prueba.sql`) con un mes de kiosco: 10 o mas registros por pantalla, todo cargado por los services, con sus validaciones. |

```
java -cp target/sistema-ventas-1.0.0-jar-with-dependencies.jar com.kiosco.herramientas.CargarDatosDemo
```

Con `--hasta-ayer` carga el mes hasta ayer, con todas las cajas cerradas y nada de hoy: es la
base para la demo en vivo de `docs/GUION-DEMO.md`.

## Pruebas

`mvn test` corre 409 tests en 66 clases contra una base H2 en memoria
(activada con `-Dkiosco.env=test`, ver `src/test/resources/db-test.properties`),
sin tocar MySQL:

- Validaciones de dominio (obligatoriedad, formatos, telefono, email, y
  digito verificador de CUIT segun el algoritmo de modulo 11 de AFIP).
- Services de punta a punta, no solo unidades aisladas: `VentaServiceTest`,
  `VentaServiceDevolucionTest`, `CajaServiceTest`, `CompraServiceTest`,
  `UsuarioServiceLoginTest`, `ProveedorServiceEstadoTest` e
  `ImportesServiciosTest` (venta con stock insuficiente, venta fiada,
  anulacion y devolucion con su reversa en caja, cierre de turno y diferencia
  de arqueo, bloqueo de login, entre otros).
- `PermissionMatrixTest`: la matriz de permisos por rol contra los datos
  reales de `schema.sql` (no una lista inventada), mas la mecanica de cache
  de `GestorDePermisos` (invalidacion al cambiar de rol).
- Utilidades (`util/`, `ui/soporte/`, `infra/`): montos, fechas, CSV, formato,
  politica de contrasenas, contraste del tema, accesibilidad, cargas en segundo
  plano, conexion y permisos de archivos privados.
- Pantallas (`ui/`): login, POS, cierre de caja, bloqueo por inactividad y
  reportes, manejadas de punta a punta. Necesitan un entorno grafico: en un
  servidor sin pantalla fallan con `HeadlessException`, y ahi se corren con
  `xvfb-run -a mvn test -Dkiosco.env=test`.

Los reportes de ventas de `ReporteDAO` quedan fuera de esta suite: son
consultas nativas con sintaxis de MySQL, y se verifican contra MySQL/MariaDB.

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
