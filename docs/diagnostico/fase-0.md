# Diagnóstico KiosMar — Fase 0: mapa y línea base

Fecha: 2026-11-12 · Rama analizada: `soso/tanda-241` (commit `8dd565e`).
Esta fase solo describe lo que hay. No contiene juicios ni hallazgos; los datos que haya que
contrastar con el README quedan anotados al final para las fases siguientes.

**Entorno de medición:**
- OpenJDK 21.0.12. El proyecto compila con `source/target 17`.
- Apache Maven 3.9.11.
- MariaDB 10.11.14. No es la base real de Sofia: es una base de demo, `kiosco_demo`.

---

## 1. Paquetes: clases y líneas

**Comando:**
```
for d in $(find src/main/java -type d | sort); do n=$(ls $d/*.java 2>/dev/null | wc -l);
  [ $n -gt 0 ] && echo "$d clases=$n lineas=$(cat $d/*.java | wc -l)"; done
```

**Resultado (producción, `src/main/java/com/kiosco`):**

| Paquete | Archivos .java | Líneas |
|---|---:|---:|
| `constants` | 12 | 577 |
| `controller` | 3 | 610 |
| `dao` | 19 | 3.019 |
| `herramientas` | 3 | 875 |
| `infra` | 4 | 591 |
| `model` | 26 | 2.881 |
| `service` | 15 | 6.010 |
| `session` | 1 | 68 |
| `ui` | 40 | 15.835 |
| `ui.soporte` | 15 | 2.592 |
| `util` | 9 | 956 |
| **Total** | **147** | **34.014** |

`ui` + `ui.soporte` suman el 54 % de las líneas de producción (18.427 de 34.014).

**Contenido de cada paquete (`ls`):**
- `constants`: AccionAuditoria, EstadoCaja, EstadoCompra, EstadoVenta, FormaPago, MedioPago,
  Permisos, ReferenciaTipo, SinPermisoException, TipoMovimientoCC, TipoMovimientoCaja,
  TipoMovimientoStock.
- `controller`: ArmadoPagos, VentaPresenter, VentaView.
- `dao`: AuditoriaDAO, CajaMovimientoDAO, CajaTurnoDAO, CategoriaDAO, CcMovimientoDAO, ClienteDAO,
  CompraDAO, CompraDetalleDAO, CompraPagoDAO, ConfiguracionDAO, CuentaCorrienteDAO,
  MovimientoStockDAO, ProductoDAO, ProveedorDAO, ReporteDAO, UsuarioDAO, VentaDAO,
  VentaDetalleDAO, VentaPagoDAO.
- `herramientas`: CargarDatosDemo, ResetPasswordEmergencia, SetupAdminInicial.
- `infra`: ArchivosPrivados, BaseDeDatos, GestorDePermisos, HibernateUtil.
- `model`: tiene 26 archivos.
  - 21 llevan `@Entity`: Auditoria, CajaMovimiento, CajaTurno, Categoria, CcMovimiento, Cliente,
    Compra, CompraDetalle, CompraPago, Configuracion, CuentaCorriente, MovimientoStock, Permiso,
    Producto, Proveedor, Rol, Usuario, Venta, VentaDetalle, VentaPago, VentaSecuencia.
  - Los otros 5 no son entidades: EntidadBase, Pago, ReporteCajaTurnoItem, ReporteMorosoItem y
    ReporteVentaItem.
- `service`: AuditoriaService, BackupService, CajaService, CategoriaService, ClienteService,
  CompraService, ConfiguracionService, CuentaCorrienteService, CuentaPagarService,
  ProductoService, ProveedorService, ReporteService, TicketTexto, UsuarioService, VentaService.
- `session`: SesionActual.
- `ui.soporte`: Accesibilidad, Avisos, BarraResumen, CarritoDeProductos, ColumnaDeCobro,
  CuadroDeTotales, DialogoBaja, FilaDeControles, Formularios, ListadoAbm, LogoDelNegocio,
  TareaEnSegundoPlano, Theme, TicketPrinter, UiErrores.
- `util`: CsvUtil, Fechas, Formato, MensajesDeError, Montos, PasswordPolicy, PasswordUtils, Roles,
  ValidationUtils.

**Tests (`src/test/java/com/kiosco`, mismo comando):**

| Paquete | Clases de test | Líneas | `@Test` |
|---|---:|---:|---:|
| `constants` | 3 | 108 | 10 |
| `controller` | 2 | 231 | 12 |
| `herramientas` | 1 | 24 | 2 |
| `infra` | 2 | 118 | 9 |
| `model` | 4 | 215 | 16 |
| `service` | 15 | 5.479 | 163 |
| `ui` | 6 | 1.302 | 14 |
| `ui.soporte` | 13 | 913 | 40 |
| `util` | 7 | 774 | 79 |
| **Total** | **53** | **9.164** | **345** |

- El conteo de `@Test` sale de `grep -c '@Test'` por paquete. En `util` ese grep da 80 porque
  cuenta una mención dentro de un Javadoc: `ValidationUtilsTest.java:19`.
- **Recursos de producción:**
  - `src/main/resources/META-INF/persistence.xml`;
  - `src/main/resources/logback.xml`.
- **Recursos de test:**
  - `src/test/resources/db-test.properties`;
  - `src/test/resources/import.sql`.
- **Base de datos (`find database -type f`):**
  - `schema.sql`, `seed.sql` y `limpiar_datos.sql`;
  - 12 migraciones, desde `2026-08-08_permiso_cuentas_corrientes.sql` hasta
    `2026-11-10_productos_alta_rapida_sin_nulos.sql`.
- **Otros:**
  - `docs/GUIA-EXPOSICION.md`;
  - `mvnw.cmd` y `mvnw`;
  - `dependency-check-suppressions.xml`;
  - no hay `.bat`, `.sh` ni `.ps1` versionados fuera de `target/`.

## 2. Puntos de entrada (`main`)

**Comando:** `grep -rn "public static void main" src/main/java`

| Clase | Línea | Uso declarado |
|---|---|---|
| `ui/LoginFrame.java` | 74 | Aplicación. Es el `mainClass` de `exec-maven-plugin` y del manifiesto de `maven-assembly-plugin` (pom.xml). |
| `herramientas/SetupAdminInicial.java` | 58 | Herramienta de consola. |
| `herramientas/ResetPasswordEmergencia.java` | 103 | Herramienta de consola. |
| `herramientas/CargarDatosDemo.java` | 111 | Herramienta de consola. |

## 3. Dependencias del `pom.xml`

**Comando:** `mvn -o dependency:tree`

| Dependencia | Versión | Scope | Transitivas relevantes |
|---|---|---|---|
| com.mysql:mysql-connector-j | 8.4.0 | compile | protobuf-java 3.25.1 |
| org.hibernate:hibernate-core | 5.6.15.Final | compile | javax.persistence-api 2.2, byte-buddy 1.12.18, jboss-logging 3.4.3, antlr 2.7.7, jaxb-runtime 2.3.1, jandex 2.4.2 |
| org.hibernate:hibernate-entitymanager | 5.6.15.Final | compile | (ninguna nueva) |
| com.zaxxer:HikariCP | 5.1.0 | compile | — |
| org.hibernate:hibernate-hikaricp | 5.6.15.Final | compile | — |
| org.slf4j:slf4j-api | 2.0.20 | compile | — |
| ch.qos.logback:logback-classic | 1.5.38 | compile | logback-core 1.5.38 |
| org.mindrot:jbcrypt | 0.4 | compile | — |
| com.formdev:flatlaf | 3.5.4 | compile | — |
| junit:junit | 4.13.2 | test | hamcrest-core 1.3 |
| com.h2database:h2 | 2.2.224 | test | — |

**Plugins de build:**
- `maven-compiler-plugin` 3.11.0 (Java 17);
- `exec-maven-plugin` 3.3.0;
- `maven-assembly-plugin` 3.6.0 (`jar-with-dependencies`, en la fase package);
- `dependency-check-maven` 13.0.0:
  - corre `check` en `verify`, con `failBuildOnCVSS=7`;
  - lee la API key del NVD desde la variable de entorno `NVD_API_KEY`.

No hay `surefire` configurado explícitamente: usa el de Maven por defecto. Se verificó con
`grep -n surefire pom.xml`, que no devuelve nada.

**Configuración de la base:**
- **Producción:** `HibernateUtil.java:88-91` usa por defecto `MySQL8Dialect` y
  `hbm2ddl.auto=validate`.
- **Tests:**
  - `src/test/resources/db-test.properties` usa H2 2.2.224 en memoria
    (`jdbc:h2:mem:kiosco_test;MODE=MySQL`), con `H2Dialect` y **`hbm2ddl.auto=create`**;
  - el esquema de test lo genera Hibernate a partir de las entidades, no desde
    `database/schema.sql`;
  - `src/test/resources/import.sql` carga los datos iniciales;
  - el modo se elige con `-Dkiosco.env=test` (`HibernateUtil.java:129`).

## 4. Grafo de dependencias entre capas

**Comando:** el script `matriz.py` (en el scratchpad de la sesión) recorre cada `.java` de
`src/main/java` y cuenta:
- los `import com.kiosco.X` y los nombres completos `com.kiosco.X.Clase` usados en el código;
- los imports de `javax.persistence`, `javax.swing`, `java.sql` y `org.hibernate`.

Cada número es la cantidad de **archivos** del paquete de origen que referencian al de destino.

### 4.1 Matriz interna (origen → destino)

| Origen \ Destino | constants | controller | dao | herramientas | infra | model | service | session | ui.soporte | util |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `ui` (40) | 25 | 1 | 0 | 0 | 0 | 39 | 35 | 2 | 39 | 29 |
| `ui.soporte` (15) | 2 | 0 | 0 | 0 | 1 | 1 | 1¹ | 0 | — | 3 |
| `controller` (3) | 2 | — | 0 | 0 | 0 | 3 | 1 | 0 | 0 | 2 |
| `service` (15) | 14 | 0 | 13 | 0 | 9 | 15 | — | 0 | 0 | 9 |
| `dao` (19) | 7 | 0 | — | 0 | 18 | 19 | 0 | 0 | 0 | 0 |
| `model` (26) | 1 | 0 | 0 | 0 | 0 | — | 0 | 0 | 0 | 3 |
| `infra` (4) | 0 | 0 | 0 | 0 | — | 1 | 0 | 0 | 0 | 0 |
| `session` (1) | 0 | 0 | 0 | 0 | 0 | 1 | 0 | — | 0 | 0 |
| `util` (9) | 1 | 0 | 0 | 1² | 0 | 0 | 0 | 0 | 0 | — |
| `herramientas` (3) | 2 | 0 | 3 | — | 1 | 3 | 2 | 0 | 0 | 3 |

¹ `ui/soporte/TicketPrinter.java:14` menciona `com.kiosco.service.TicketTexto` **solo en un
`{@link}` de Javadoc**; no hay import.
² `util/PasswordUtils.java:20,125,126` menciona `com.kiosco.herramientas.*` **solo en `{@link}` de
Javadoc**; no hay import. Ninguna de las dos es una dependencia de compilación.

**Detalle de las aristas con un solo archivo (`grep -rn "^import com.kiosco..."`):**
- `ui → controller`: solo `ui/PointOfSaleFrame.java`.
- `ui → session`: `ui/MainWindow.java` y `ui/LoginFrame.java`. `SesionActual` aparece
  únicamente en esos 2 archivos y en el suyo propio (`grep -rln SesionActual src/main/java`).
- `ui.soporte → infra`: `ui/soporte/UiErrores.java:3` (`import com.kiosco.infra.HibernateUtil`).
- `ui.soporte → model`: `ui/soporte/ListadoAbm.java:3` (`import com.kiosco.model.Usuario`).
- `service → session`: 0 archivos.

### 4.2 Dependencias externas por capa (archivos que las importan)

| Paquete | javax.persistence | javax.swing | java.sql | org.hibernate |
|---|---:|---:|---:|---:|
| `ui` | 0 | 40 | 21 | 0 |
| `ui.soporte` | 0 | 14 | 1 | 0 |
| `controller` | 0 | 0 | 1 | 0 |
| `service` | 6 | 0 | 13 | 0 |
| `dao` | 12 | 0 | 18 | 0 |
| `model` | 22 | 0 | 0 | 1 |
| `infra` | 2 | 0 | 2 | 0 |
| `util` | 0 | 0 | 1 | 0 |
| `herramientas` | 1 | 0 | 0 | 0 |

**Detalle:**
- Los 21 archivos de `ui` que importan `java.sql` importan solo `java.sql.SQLException`.
  Se verificó con `grep -rn "import java.sql" src/main/java/com/kiosco/ui | grep -v SQLException`,
  que no devuelve nada.
- `java.sql` en las otras capas:
  - `ui.soporte`: `ListadoAbm.java:8`;
  - `controller`: `VentaPresenter.java:9`;
  - `util`: `MensajesDeError.java:5`.
- `service` con `javax.persistence`: ProductoService, CompraService, VentaService,
  CuentaPagarService, CuentaCorrienteService y CajaService.
- `herramientas` con `javax.persistence`: CargarDatosDemo.
- Ningún archivo de `ui`, `ui.soporte` ni `controller` importa `com.kiosco.dao`, `com.kiosco.infra`
  (salvo UiErrores, ver arriba) ni `javax.persistence`. Se verificó con:
  ```
  grep -rn "import com.kiosco.dao\|import com.kiosco.infra\|import javax.persistence"
    src/main/java/com/kiosco/ui src/main/java/com/kiosco/controller
  ```
  Solo aparece UiErrores.
- Ningún archivo de `service`, `dao`, `model` ni `controller` importa `javax.swing` ni `java.awt`.
  Se verificó con `grep -rn "import javax.swing\|import java.awt"` sobre esos paquetes, que
  no devuelve nada.
- Ningún archivo de `dao`, `model` ni `infra` importa `service`, `ui` ni `controller`. Se verificó
  con el mismo tipo de grep, que no devuelve nada.

### 4.3 Diagrama (aristas reales de import; el número es la cantidad de archivos)

```mermaid
graph TD
  ui -->|35| service
  ui -->|39| model
  ui -->|1| controller
  ui -->|2| session
  ui -->|39| ui.soporte
  ui -->|29| util
  ui -->|25| constants
  ui.soporte -->|1 UiErrores| infra
  ui.soporte -->|1| model
  ui.soporte --> util
  controller -->|1| service
  controller --> model
  service -->|13| dao
  service -->|9| infra
  service --> model
  service --> util
  service --> constants
  dao -->|18| infra
  dao --> model
  dao --> constants
  model --> util
  model --> constants
  infra --> model
  session --> model
  herramientas --> service
  herramientas --> dao
  herramientas --> infra
```

## 5. Clases más grandes

**Comando:** `find src/main/java -name '*.java' -exec wc -l {} + | sort -rn | head`

| # | Archivo | Líneas |
|---:|---|---:|
| 1 | `service/VentaService.java` | 1.226 |
| 2 | `ui/PointOfSaleFrame.java` | 1.009 |
| 3 | `ui/ReportesFrame.java` | 873 |
| 4 | `ui/NuevaCompraFrame.java` | 857 |
| 5 | `ui/MainWindow.java` | 786 |
| 6 | `ui/CuentasCorrientesFrame.java` | 782 |
| 7 | `ui/CuentasPagarFrame.java` | 717 |
| 8 | `ui/soporte/Theme.java` | 709 |
| 9 | `ui/HistorialCajaFrame.java` | 666 |
| 10 | `service/ProductoService.java` | 665 |
| 11 | `service/CajaService.java` | 650 |
| 12 | `herramientas/CargarDatosDemo.java` | 640 |
| 13 | `ui/ReporteStockFrame.java` | 631 |
| 14 | `ui/ConfiguracionFrame.java` | 614 |
| 15 | `service/UsuarioService.java` | 612 |

**Tests más grandes:**
- `VentaServiceTest`: 1.272 líneas;
- `VentaServiceDevolucionTest`: 800;
- `CompraServiceTest`: 771;
- `CajaServiceTest`: 509;
- `PointOfSaleFrameTest`: 435.

## 6. Línea base: `mvn test`

**Comando** (el que indica CONVENCIONES.md para tener entorno gráfico):
```
time xvfb-run -a mvn test -Dkiosco.env=test
```

**Resultado:**
```
[INFO] Tests run: 345, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
real 0m28.212s
```

- **Clases de test ejecutadas por paquete:** constants 3, controller 2, herramientas 1, infra 2,
  model 4, service 15, ui + ui.soporte 19, util 7. En total, 53 clases.
- **Tests con `Assume`:**
  - `ui/soporte/UiErroresTest.java:35` y `ui/soporte/AvisosTest.java:22` se saltean sin pantalla;
  - `infra/ArchivosPrivadosTest` usa `assumeTrue`.
  - Con `xvfb-run` no se salteó ninguno (Skipped: 0).
- **Base usada:** H2 en memoria (ver §3). Ningún test corrió contra MySQL/MariaDB.

**Lo que esta línea base NO cubre (a medir en fases siguientes):**
- las consultas nativas de `ReporteDAO`, ni nada que dependa del dialecto MySQL;
- `database/schema.sql` y las migraciones, que no se ejecutan en la suite: el esquema de test
  sale de `hbm2ddl=create`.

## 7. Datos anotados para contrastar después (sin juicio en esta fase)

| Dato observado | Afirmación del README | Se analiza en |
|---|---|---|
| 21 clases con `@Entity` (`grep -rl "@Entity" src/main/java/com/kiosco/model \| wc -l`) | "Las 18 entidades JPA…" (`README.md:118`) | Fase 2 / 6 (afirmación e) |
| `java.sql` aparece en 18 DAOs, 13 services y 2 de infra. En dao, service e infra todos los imports son `java.sql.SQLException` (33 de 33, según `grep -rhn "^import java.sql"`). No hay imports de `Connection`, `PreparedStatement` ni `ResultSet` en esas capas. Falta buscar usos con nombre completo y `unwrap`/`doWork`. | "Todo acceso a datos va por EntityManager, sin JDBC a mano" | Fase 1 / 3 (afirmación a) |
| El esquema de test sale de las entidades (`hbm2ddl=create`), no de `schema.sql` | "schema.sql + migraciones permiten instalar desde cero" | Fase 7 (afirmación f/g) |
| `ui.soporte/UiErrores` importa `infra.HibernateUtil` | Capas `ui → controller → service → dao → model` (CONVENCIONES.md) | Fase 4 |
| `ui` importa `service` en 35 archivos y `controller` en 1 | Capas `ui → controller → service…` (CONVENCIONES.md) | Fase 4 |
