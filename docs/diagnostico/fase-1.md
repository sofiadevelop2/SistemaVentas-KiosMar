# Diagnóstico KiosMar — Fase 1: código muerto y archivos basura

Fecha: 2026-11-12 · Rama analizada: `soso/tanda-242` (mismo código que `soso/tanda-241`, commit `8dd565e`).
No se modificó ningún archivo del proyecto.

Las verificaciones contra MySQL se hicieron en una base descartable `diag_f1`, en MariaDB 10.11 local:
- primero se creó desde `database/schema.sql`;
- después se corrieron las 12 migraciones, `seed.sql` y `limpiar_datos.sql`;
- al terminar se borró la base `diag_f1`;
- también se borró el usuario `kiosmar_app`, que crea una de las migraciones.

## Método y descartes

Antes de declarar algo muerto se buscó en:
- todo `src/main` y `src/test`;
- `persistence.xml`, los `.properties` y el `pom.xml`;
- las referencias por reflexión o por nombre, como `Clase::new` en `Modulo` y los `import static`;
- los `main()` de `herramientas/`;
- los listeners anónimos de Swing, como `actionPerformed`, `getIconWidth` y `paintIcon` en `MainWindow`;
- las entidades leídas por JPQL, como `Rol.permisos`, que se usa en `GestorDePermisos.java:122`.

**Scripts usados** (en el scratchpad de la sesión; no forman parte del repo):
- `clases.sh`: cuenta, para cada clase de `src/main`, cuántos archivos la nombran (`grep -rlw`).
- `metodos.py` y `metodos2.py`: para cada método declarado, cuentan las llamadas `nombre(`,
  `.nombre(` y `Clase::nombre`, ignorando los comentarios.
  - `metodos2.py` además separa por clase, para que dos métodos con el mismo nombre en clases
    distintas no se tapen entre sí.
- `campos.py`: cuenta los usos de campos y constantes de nivel de clase.
- `imports.py`: detecta imports que no aparecen en el cuerpo del archivo, distinguiendo los que
  solo aparecen en Javadoc.

**Falsos positivos descartados a mano:**
- los constructores privados de las clases utilitarias;
- los constructores usados vía `::new` en `Modulo`;
- los métodos `import static` de `ColumnaDeCobro`;
- las clases internas que se crean con `new X<>(`;
- los valores del enum `Modulo`, que se recorren con `values()` en `MainWindow.java:552`;
- los valores legados de `AccionAuditoria`, que se explican abajo.

---

## Hallazgos

### F1-01 — Dependencia vacía `hibernate-entitymanager`

| Campo | Contenido |
|---|---|
| **ID** | F1-01 |
| **Archivo** | `pom.xml:44-47` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | El pom declara una dependencia que no aporta nada. Desde Hibernate 5.2 el soporte JPA vive en `hibernate-core`, y el jar 5.6.15 de `hibernate-entitymanager` no tiene clases: solo un README que lo declara obsoleto. |
| **Riesgo** | Ninguno en operación. Confunde a quien lee el pom, que cree que hace falta. |
| **Acción** | Quitar la dependencia y correr la suite. |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ mvn -o dependency:analyze
[WARNING] Unused declared dependencies found:
[WARNING]    org.hibernate:hibernate-entitymanager:jar:5.6.15.Final:compile
$ unzip -l ~/.m2/.../hibernate-entitymanager-5.6.15.Final.jar
  0  META-INF/   25  META-INF/MANIFEST.MF   354  README.txt      (3 files, 0 clases)
$ unzip -p ...jar README.txt
Hibernate's JPA support has been merged into the hibernate-core module, making this
hibernate-entitymanager module obsolete. This module will be removed in Hibernate ORM 6.0.
```

### F1-02 — Cadena muerta: `CajaService.calcularTotalesPorMetodo` → `VentaPagoDAO.sumarPorFormaPagoPorTurno`

| Campo | Contenido |
|---|---|
| **ID** | F1-02 |
| **Archivo** | `service/CajaService.java:647` y `dao/VentaPagoDAO.java:94` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | Un método público del service no tiene ningún llamador, ni en producción ni en tests. El método del DAO solo lo usa ese método muerto, así que también queda sin uso. |
| **Riesgo** | Su Javadoc promete "totales por método de pago para el arqueo", pero la pantalla no lo usa. Quien lo lea puede creer que el arqueo se calcula así. |
| **Acción** | Borrar los dos métodos. Antes, confirmar con Sofia que el arqueo no debía mostrar ese desglose. |
| **Alcance** | MEDIA (2 archivos) |

**Evidencia:**
```
$ grep -rn calcularTotalesPorMetodo src/main src/test | grep -v ':\s*\*'
src/main/java/com/kiosco/service/CajaService.java:647:  public Map<String, BigDecimal> calcularTotalesPorMetodo(...
   → referencias encontradas: 0 (solo la declaración)
$ grep -rn sumarPorFormaPagoPorTurno src/main src/test
VentaPagoDAO.java:94 (declaración), VentaPagoDAO.java:95 (texto del error), CajaService.java:648 (único llamador, muerto)
   → referencias encontradas fuera de la cadena muerta: 0
```

### F1-03 — `CajaService.contarVentasDelTurno` y `VentaDAO.contarPorTurno` existen solo para un test

| Campo | Contenido |
|---|---|
| **ID** | F1-03 |
| **Archivo** | `service/CajaService.java:354` y `dao/VentaDAO.java:107` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | Ninguna pantalla muestra la cantidad de ventas del turno, aunque el Javadoc la justifica como "cuánto trabajo hubo en el turno". El código y su test se mantienen sin que nadie los use. |
| **Riesgo** | Ninguno en operación. Es costo de mantenimiento. |
| **Acción** | Hay dos caminos y es **DECISIÓN DE NEGOCIO PENDIENTE**: (a) mostrar el dato en Control/Historial de Caja; (b) borrar el método, el DAO y su test. |
| **Alcance** | MEDIA (3 archivos) |

**Evidencia:**
```
$ grep -rn contarVentasDelTurno src/main src/test | grep -v ':\s*\*'
CajaService.java:354 (declaración)
CajaServiceTest.java:321, :331 (único uso)
   → referencias en producción: 0; en tests: 1
$ grep -rn contarPorTurno src/main
VentaDAO.java:107 (declaración), :108 (texto), CajaService.java:356 (llamador de arriba)
```

### F1-04 — `VentaPresenter.cancelarVenta` sin llamadores

| Campo | Contenido |
|---|---|
| **ID** | F1-04 |
| **Archivo** | `controller/VentaPresenter.java:421` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | Es un método público del presenter que solo delega en `iniciarNuevaVenta()` y nadie lo llama. |
| **Riesgo** | Ninguno. |
| **Acción** | Borrarlo. |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ grep -rn cancelarVenta src/main src/test | grep -v ':\s*\*'
VentaPresenter.java:421: public void cancelarVenta() {     → referencias encontradas: 0
```

### F1-05 — `AperturaCajaDialog.isCajaAbierta` sin llamadores

| Campo | Contenido |
|---|---|
| **ID** | F1-05 |
| **Archivo** | `ui/AperturaCajaDialog.java:298` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | El diálogo expone el resultado ("quedó la caja abierta") pero quien lo abre (`ControlCajaPanel.java:317`) no lo consulta. El campo `cajaAbierta` se escribe en `:194` y `:238` y solo se lee en el getter muerto. |
| **Riesgo** | Ninguno hoy. Habrá que mirar en la Fase 2 cómo se entera `ControlCajaPanel` de que la caja se abrió. |
| **Acción** | Borrar el getter y el campo, o usarlo en `ControlCajaPanel`. Se define en la Fase 2. |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ grep -rn isCajaAbierta src/main src/test     → referencias encontradas: 0
$ grep -n cajaAbierta ui/AperturaCajaDialog.java   → 73 (decl), 194, 238 (escrituras), 299 (única lectura)
```

### F1-06 — Constantes de `Theme` sin uso

| Campo | Contenido |
|---|---|
| **ID** | F1-06 |
| **Archivo** | `ui/soporte/Theme.java:114`, `:170`, `:172` y `:176` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | Las constantes `FILA_PELIGRO`, `FONT_TITULO_GRANDE`, `FONT_TOTAL` y `FONT_ENTRADA_GRANDE` no se usan. `FILA_PELIGRO` además contradice la regla de diseño vigente: "estados como texto de color, nunca filas pintadas". |
| **Riesgo** | Alguien puede volver a usar `FILA_PELIGRO` y romper la consistencia visual. |
| **Acción** | Borrar las 4 constantes. |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ grep -rn "FILA_PELIGRO\|FONT_TITULO_GRANDE\|FONT_TOTAL\b\|FONT_ENTRADA_GRANDE" src
   → solo las 4 declaraciones en Theme.java; referencias encontradas: 0 cada una
```

### F1-07 — Logger declarado y nunca usado en `CuentaCorrienteService`

| Campo | Contenido |
|---|---|
| **ID** | F1-07 |
| **Archivo** | `service/CuentaCorrienteService.java:52` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | El campo `log` está declarado y ninguna línea lo usa. |
| **Riesgo** | Ninguno. Que el service de fiado no registre nada se evalúa en la Fase 3. |
| **Acción** | Borrar el campo, o usarlo si la Fase 3 concluye que debe registrar algo. |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ grep -c "log\." src/main/java/com/kiosco/service/CuentaCorrienteService.java
0
```

### F1-08 — Imports sin uso

| Campo | Contenido |
|---|---|
| **ID** | F1-08 |
| **Archivos** | ver la evidencia |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | Hay imports que no se usan en el cuerpo del archivo. Java no los marca como error. |
| **Riesgo** | Ninguno, es ruido. |
| **Acción** | Borrarlos. |
| **Alcance** | MEDIA (5 archivos, 2 de producción y 3 de test) |

**Evidencia** (`imports.py`, cuerpo sin comentarios):
```
src/main/java/com/kiosco/ui/ControlCajaPanel.java:21            java.awt.GridLayout
src/main/java/com/kiosco/ui/soporte/ListadoAbm.java:12          java.util.function.Consumer
src/test/java/com/kiosco/service/VentaServiceDevolucionTest.java:3  com.kiosco.constants.EstadoVenta
src/test/java/com/kiosco/service/VentaServiceTest.java:3         com.kiosco.constants.EstadoCaja
src/test/java/com/kiosco/service/VentaServiceTest.java:8         com.kiosco.constants.TipoMovimientoCaja
```

**Lo que no es hallazgo:**
- 11 services importan `SinPermisoException` y solo la nombran en el Javadoc (`@throws`/`{@link}`).
  Ese import es legítimo, porque el Javadoc lo necesita para resolver el enlace.
- Archivos: ProductoService, CompraService, ReporteService, ClienteService, CuentaPagarService,
  ProveedorService, ConfiguracionService, CuentaCorrienteService, CajaService, CategoriaService y
  BackupService.
- **Dato para la Fase 3:** en esos 11 services la excepción no aparece en el cuerpo. El chequeo de
  permiso se delega en otra clase, que hay que trazar.

### F1-09 — Constructor `ReportesFrame(Usuario, int)` con un parámetro que nadie usa

| Campo | Contenido |
|---|---|
| **ID** | F1-09 |
| **Archivo** | `ui/ReportesFrame.java:176` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | La única forma real de abrir la pantalla es con el constructor de un argumento, que siempre pasa `TAB_VENTAS`. El parámetro "pestaña inicial" no tiene uso (YAGNI). |
| **Riesgo** | Ninguno. |
| **Acción** | Dejar un solo constructor. |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ grep -rn "ReportesFrame" src/main/java | grep -v ui/ReportesFrame.java | grep -v ':\s*\*'
ui/Modulo.java:38: ... ReportesFrame::new                         (constructor de 1 argumento)
$ grep -rn "ReportesFrame(" src/main src/test
ReportesFrame.java:166 (1 arg → this(usuario, TAB_VENTAS)), :176 (2 args), ReportesFrameTest.java:77 (1 arg)
   → llamadas externas al constructor de 2 argumentos: 0
```

### F1-10 — Campo espejo `clientes.deuda_total` que se escribe y nunca se lee

| Campo | Contenido |
|---|---|
| **ID** | F1-10 |
| **Archivo** | `model/Cliente.java:59-60`, `:107`; se escribe en `service/CuentaCorrienteService.java:234` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | El saldo se guarda dos veces (`cuentas_corrientes.saldo_deuda` y `clientes.deuda_total`) y solo una se lee. El Javadoc de `CuentaCorrienteDAO.java:28` dice que la copia es "para que la ficha del cliente muestre" la deuda, pero ninguna pantalla ni reporte la usa. |
| **Riesgo** | Si en algún momento alguien lee `deuda_total` y la copia quedó desfasada, mostraría una deuda incorrecta. Hoy no pasa, porque nadie la lee. |
| **Acción** | Decidir si se elimina la copia o se documenta como "no usar". Eliminarla requiere una migración de BD, que es lo más riesgoso de esta fase. |
| **Alcance** | MEDIA |

**Evidencia:**
```
$ grep -rn "getDeudaTotal\|deuda_total" src/main/java src/test/java database/schema.sql
Cliente.java:107 (getter), ClienteServiceEdicionTest.java:321 (único lector), schema.sql:177 (columna), :184 (índice idx_clientes_deuda)
CuentaCorrienteService.java:234: cc.getCliente().setDeudaTotal(saldoNuevo);   (única escritura)
   → lectores en producción (Java o SQL nativo): 0
```

La consistencia de los datos de fiado se analiza en la Fase 2.

### F1-11 — Migración que falla al instalar desde cero: `2026-08-09_fk_auditoria_usuario.sql`

| Campo | Contenido |
|---|---|
| **ID** | F1-11 |
| **Archivo** | `database/migrations/2026-08-09_fk_auditoria_usuario.sql` |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Problema** | `schema.sql` ya trae la FK `fk_auditoria_usuario`, así que esta migración choca. A diferencia de las demás, no verifica antes de crear, y por eso tampoco se puede correr dos veces. |
| **Riesgo** | Quien instala desde cero y corre todas las migraciones ve un error. Si su herramienta corta en el primer error, como el `Importar` de phpMyAdmin con un archivo concatenado, las migraciones siguientes, que sí hacen falta, no se aplican. |
| **Acción** | Hacer la migración idempotente (chequeo previo contra `information_schema`, igual que `2026-09-20_lockout_login.sql`), o documentar en el README que en instalaciones nuevas se saltea. |
| **Alcance** | SIMPLE |

**Evidencia** (base nueva `diag_f1`, `schema.sql` y después cada migración en orden):
```
2026-08-09_fk_auditoria_usuario.sql:
ERROR 1005 (HY000) at line 25: Can't create table `diag_f1`.`auditoria` (errno: 121 "Duplicate key on write or update")
Las otras 11 migraciones: sin error. Segunda pasada (idempotencia): solo esta vuelve a fallar.
$ grep -c fk_auditoria_usuario database/schema.sql
1
```

**Alcance real del desfasaje que admite el README:**
- falla **1 de 12** migraciones;
- son estrictamente necesarias sobre una base nueva **2 de 12**.

### F1-12 — Migraciones ya absorbidas por `schema.sql` (estado de cada una)

| Campo | Contenido |
|---|---|
| **ID** | F1-12 |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO para el comportamiento sobre una base nueva. No se pudo verificar qué migraciones ya tiene aplicadas la base real de Sofia, porque no hay acceso. |
| **Problema** | Quien instala desde cero no sabe cuáles de las 12 migraciones son imprescindibles y cuáles no hacen nada. |
| **Riesgo** | Instalar sin `venta_secuencia` hace fallar la primera venta, como reconoce `README.md:160`. Instalar sin la de caja única deja la base sin la garantía de una sola caja abierta. |
| **Acción** | No borrar migraciones: una base vieja puede necesitarlas. Documentar en el README cuáles corren en una instalación nueva (09-21 y 11-09). Esto se retoma en la Fase 7. |
| **Alcance** | SIMPLE |

**Evidencia** (`grep -ci <clave> database/schema.sql` y corrida real sobre `diag_f1`):

| Migración | ¿Está en schema.sql? | Efecto sobre una base nueva |
|---|---|---|
| 2026-08-08 permiso_cuentas_corrientes | Sí (1 coincidencia) | No hace nada (`WHERE NOT EXISTS`) |
| 2026-08-09 drop_trigger_totales_caja | Sí (0 `CREATE TRIGGER`) | No hace nada |
| 2026-08-09 fk_auditoria_usuario | Sí | **Falla** (F1-11) |
| 2026-08-25 config_dias_plazo_fiado | No (0) | Inserta la fila. Opcional: el código tiene `DIAS_PLAZO_FIADO_DEFAULT = 30` (`ConfiguracionService.java:52`) |
| 2026-09-20 lockout_login | Sí (`intentos_fallidos`, `bloqueado_hasta`) | No hace nada (chequeo contra `information_schema`) |
| 2026-09-20 permiso_clientes_eliminar | Sí | No hace nada |
| 2026-09-21 secuencia_numero_venta | **No** (0) | **Imprescindible**: crea `venta_secuencia` |
| 2026-09-24 usuario_bd_privilegios_acotados | n/a (crea un usuario de MySQL) | Crea `kiosmar_app` con la contraseña literal `CAMBIAR_ESTA_PASSWORD`. Queda para la Fase 3. |
| 2026-10-09 fiado_vencimiento_inicial | n/a (corrige datos) | No hace nada (no hay filas) |
| 2026-10-21 cuenta_corriente_para_todo_cliente | n/a (corrige datos) | No hace nada |
| 2026-11-09 una_sola_caja_abierta | **No** (0 `abierta_unica`) | **Imprescindible**: crea la columna generada y el índice único `uq_una_sola_caja_abierta` |
| 2026-11-10 productos_alta_rapida_sin_nulos | n/a (corrige datos) | No hace nada |

### F1-13 — Comentarios del `pom.xml` que contradicen el código

| Campo | Contenido |
|---|---|
| **ID** | F1-13 |
| **Archivo** | `pom.xml:52` y `pom.xml:125-131` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | (1) El comentario de HikariCP dice "Convive con DatabaseConnection (JDBC) durante la migración progresiva a JPA", pero esa clase no existe. (2) El comentario de H2 dice que DATEDIFF, ON DUPLICATE KEY UPDATE y funciones de ventana viven en "ReporteDAO, ConfiguracionDAO y CuentaCorrienteDAO", pero hoy el único SQL nativo de producción está en ReporteDAO. ConfiguracionDAO usa JPQL y `em.persist`. |
| **Riesgo** | Quien lee el pom cree que todavía hay JDBC a mano o SQL nativo en otros DAOs. |
| **Acción** | Reescribir los dos comentarios en presente. |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ find src -name "DatabaseConnection*"                 → 0 archivos
$ grep -rn DatabaseConnection src                       → referencias encontradas: 0
$ grep -rniE "ON DUPLICATE|DATEDIFF|OVER\s*\(|createNativeQuery" src/main/java
ReporteDAO.java:86 (createNativeQuery); CargarDatosDemo.java:576, :589 (herramienta)
   → ConfiguracionDAO y CuentaCorrienteDAO: 0
$ sed -n 54,62p src/main/java/com/kiosco/dao/ConfiguracionDAO.java   → JPQL + em.persist
```

### F1-14 — README con cifras desactualizadas

| Campo | Contenido |
|---|---|
| **ID** | F1-14 |
| **Archivo** | `README.md:223` y `README.md:118` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Problema** | El README dice "192 tests en 25 clases" y "las 18 entidades JPA". Lo medido es 345 tests en 53 clases y 21 entidades. Si las 21 implementan `equals`/`hashCode` se verifica en la Fase 2 (afirmación e). |
| **Riesgo** | Quien lee el README no puede confiar en sus números. |
| **Acción** | Actualizar las dos cifras. |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ grep -n "192 tests" README.md    → 223: `mvn test` corre 192 tests en 25 clases ...
$ xvfb-run -a mvn test -Dkiosco.env=test   → Tests run: 345 (53 clases, ver fase-0.md §6)
$ grep -rl "@Entity" src/main/java/com/kiosco/model | wc -l    → 21
```

---

## Categorías sin hallazgos

- **Sin hallazgos en clases muertas.**
  - **Qué se buscó:** `clases.sh`, sobre las 147 clases de producción.
  - **Resultado:** todas tienen al menos 1 referencia real en código, no en comentarios.
  - **Las de menos referencias** (1 cada una), con su referencia:

    | Clase | Referencia |
    |---|---|
    | AperturaCajaDialog | `ControlCajaPanel:317` |
    | CambiarPasswordDialog | `LoginFrame:325` |
    | DetalleTurnoDialog | `HistorialCajaFrame:535` |
    | DetalleVentaDialog | `HistorialVentasFrame:274` |
    | DialogoBaja | `ListadoAbm:370` |
    | ExportacionFrame y ReporteStockFrame | `ReportesFrame:110-111` |
    | MovimientoManualDialog | `ControlCajaPanel:357` |
    | PriceUpdateFrame | `ProductManagementFrame:104` |
    | ProveedorHistorialDialog | `ProveedoresFrame:73` |
    | ResumenTurnoPanel | `CierreCajaDialog:270` |
    | LogsActividadFrame, ProductManagementFrame, CuentasCorrientesFrame y CuentasPagarFrame | `Modulo` |
- **Sin hallazgos en Frames/Dialogs reemplazados.**
  - `ResumenTurnoPanel` se reemplazó en Historial de Caja por `DetalleTurnoDialog` (tanda 204),
    pero sigue en uso en `CierreCajaDialog.java:270`.
  - No queda ninguna pantalla sin quién la abra (ver la tabla de arriba).
- **Sin hallazgos en código comentado.**
  - **Qué se buscó:** líneas `//` que terminan en `;` o empiezan con `if`/`for`/`return`/`import`,
    y bloques `/*` (no `/**`).
  - **Resultado:** las 10 coincidencias con `;` son prosa (por ejemplo, `Venta.java:118`,
    `CajaMovimiento.java:44`). Hay 0 bloques `/*` de código.
- **Sin hallazgos en TODO/FIXME/HACK/XXX.**
  - **Comando:** `grep -rnE "\b(TODO|FIXME|HACK|XXX)\b" src database pom.xml README.md CONVENCIONES.md`.
  - **Resultado:** 1 coincidencia, que es la palabra "TODO" en mayúsculas dentro de una frase
    (`ProductoService.java:600`).
- **Sin hallazgos en dependencias realmente sin uso, salvo F1-01.**
  - `dependency:analyze` también marca como "unused" a mysql-connector-j, HikariCP,
    hibernate-hikaricp, logback-classic y h2. Son de tiempo de ejecución y no se importan en el
    código:
    - **mysql-connector-j:** el driver `com.mysql.cj.jdbc.Driver` está en `persistence.xml:39`.
    - **hibernate-hikaricp:** `HikariCPConnectionProvider` está en `persistence.xml:54`, y ese
      provider usa HikariCP.
    - **logback-classic:** es el backend de SLF4J y se carga por ServiceLoader.
    - **h2:** `db.driver=org.h2.Driver` está en `src/test/resources/db-test.properties:10`.
  - "Used undeclared: javax.persistence-api" llega transitivamente desde hibernate-core 5.6.15.
    Va en la lista "no conviene tocar".
- **Sin hallazgos en archivos basura versionados.**
  - **Comando:** `git ls-files | grep -iE "\.class$|^target/|\.log$|\.env|\.bak$|..."`.
  - **Resultado:** solo `.env.example`, que es una plantilla con `db.password=COMPLETAR`, sin
    secretos.
  - `.gitignore` cubre `target/`, `*.class`, `.env`, los logs de la JVM y las carpetas de IDE.
- **Sin hallazgos en scripts SQL duplicados o contradictorios.**
  - `seed.sql` carga sin errores sobre schema + migraciones (3 usuarios, 3 productos, 2 clientes,
    2 cuentas corrientes).
  - `limpiar_datos.sql` corre sin errores y cubre las 16 tablas de movimientos y maestros, más
    `venta_secuencia`.
  - `src/test/resources/import.sql` replica los permisos y roles de `schema.sql`: 51 líneas de
    `roles_permisos` en cada uno, y los mismos nombres de permiso que `constants/Permisos.java`
    (`diff`).
  - `seed.sql` (usuarios y algunos datos) y `CargarDatosDemo` (un mes de operación) tienen
    propósitos distintos, documentados en `README.md:139` y `:215`.
- **Sin hallazgos en referencias rotas en la documentación.**
  - **Qué se buscó:** las clases entre backticks de README, CONVENCIONES y GUIA contra `src`.
  - **Resultado:** solo aparecen `HeadlessException` (es del JDK) y `Nodo` (`GUIA-EXPOSICION.md:569-577`,
    un ejemplo de otra materia). Ambos son legítimos.

## Sospechas

Ninguna en esta fase. Todo lo reportado se verificó con grep o ejecutando el código.

## No conviene tocar (y por qué)

| Ítem | Referencias | Motivo |
|---|---|---|
| `AccionAuditoria.APERTURA_CAJA_NOTAS`, `AJUSTE_STOCK`, `ELIMINAR_CC`, `INSERT`, `UPDATE`, `DELETE` (`AccionAuditoria.java:86-91`) | 0 escrituras | El comentario de `:84-85` lo explica: las filas viejas de `auditoria` los tienen y Logs debe seguir mostrándolos. Borrarlos rompería la lectura del historial. |
| Getters de entidad sin uso en producción: `Configuracion.getClave/getValor/getFechaActualizacion` (`:43-51`), `Permiso.getModulo` (`:41`), `Venta.getMotivoAnulacion` (`:228`, la usan los tests) | 0 en producción | Son parte del mapeo de la tabla. No cuestan nada y borrarlos no aporta. |
| Campos `fechaCreacion`/`fechaActualizacion` sin getter en Rol, Usuario, CuentaCorriente, Permiso, Compra, Categoria, Proveedor y Producto | 0 lecturas | Están mapeados con `insertable=false, updatable=false` y reflejan columnas reales. Borrarlos no cambia nada. |
| `BarraResumen.getDatos/getAlerta`, `Formularios.tieneError` | Solo tests (1, 4 y 3) | Son puntos de observación para tests de pantalla. Borrarlos deja sin test esas pantallas. |
| Migraciones absorbidas (F1-12) | — | Una base vieja todavía puede necesitarlas. Borrarlas no aporta. |
| `javax.persistence-api` sin declarar | — | Llega estable con hibernate-core 5.6.15. Declararlo es higiene, sin beneficio operativo. |

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| F1-01 | BAJA | CONFIRMADO | SIMPLE | Dependencia vacía `hibernate-entitymanager` |
| F1-02 | BAJA | CONFIRMADO | MEDIA | Cadena muerta `calcularTotalesPorMetodo` → `sumarPorFormaPagoPorTurno` |
| F1-03 | BAJA | CONFIRMADO | MEDIA | `contarVentasDelTurno` solo para un test (decisión pendiente) |
| F1-04 | BAJA | CONFIRMADO | SIMPLE | `VentaPresenter.cancelarVenta` sin uso |
| F1-05 | BAJA | CONFIRMADO | SIMPLE | `AperturaCajaDialog.isCajaAbierta` sin uso |
| F1-06 | BAJA | CONFIRMADO | SIMPLE | 4 constantes de `Theme` sin uso |
| F1-07 | BAJA | CONFIRMADO | SIMPLE | Logger sin uso en `CuentaCorrienteService` |
| F1-08 | BAJA | CONFIRMADO | MEDIA | 5 imports sin uso |
| F1-09 | BAJA | CONFIRMADO | SIMPLE | Constructor de `ReportesFrame` con un parámetro sin uso |
| F1-10 | BAJA | CONFIRMADO | MEDIA | `clientes.deuda_total`: se escribe y nunca se lee |
| F1-11 | MEDIA | CONFIRMADO | SIMPLE | La migración de la FK de auditoría falla en una instalación nueva |
| F1-12 | BAJA | CONFIRMADO | SIMPLE | Migraciones absorbidas: falta documentar cuáles son imprescindibles |
| F1-13 | BAJA | CONFIRMADO | SIMPLE | Comentarios del pom que contradicen el código |
| F1-14 | BAJA | CONFIRMADO | SIMPLE | README: 192 tests y 18 entidades (real: 345 y 21) |

**Totales:** 1 MEDIA y 13 BAJA. No hay CRÍTICA ni ALTA.

---

## Estado después de la limpieza (tandas 243 a 246, pedida por Sofia: "lo huérfano, limpialo")

| ID | Estado | Dónde |
|---|---|---|
| F1-01 | Corregido: se quitó `hibernate-entitymanager` y se verificó que la app arranca contra MariaDB | tanda 243 |
| F1-02 | Corregido: se borraron `calcularTotalesPorMetodo` y `sumarPorFormaPagoPorTurno` | tanda 243 |
| F1-03 | Corregido: se borraron `contarVentasDelTurno`, `contarPorTurno` y su test (la suite pasa de 345 a 344) | tanda 243 |
| F1-04 | Corregido | tanda 244 |
| F1-05 | Corregido: se borraron el getter y el campo | tanda 244 |
| F1-06 | Corregido: se borraron las 4 constantes | tanda 244 |
| F1-07 | Corregido | tanda 245 |
| F1-08 | Corregido: se borraron los 5 imports | tanda 244 |
| F1-09 | Corregido: queda un solo constructor | tanda 245 |
| F1-10 | Corregido: `Cliente` ya no mapea `deuda_total`, y la migración opcional `2026-11-12_quitar_deuda_total_clientes.sql` borra la columna y su índice | tanda 245 |
| F1-11 | Pendiente: no es código huérfano, es una migración que falla | — |
| F1-12 | Pendiente: es documentación de instalación (Fase 7) | — |
| F1-13 | Corregido: comentarios del pom reescritos | tanda 243 |
| F1-14 | Corregido a medias: el conteo de tests ya dice 344 en README, CONVENCIONES y GUIA. "18 entidades" queda para la afirmación e | tanda 245 |

**Detalle de F1-10:**
- La migración se probó dos veces sobre una base nueva y sobre `kiosco_demo`.
- El fiado se probó contra MariaDB con la columna presente y sin ella. En los dos casos el saldo
  quedó en 300.

### F1-15 (agregado) — Fechas de "última compra" que se escriben y nadie lee

| Campo | Contenido |
|---|---|
| **ID** | F1-15 |
| **Archivo** | `model/Cliente.java:51-52` y `:96`; `model/CuentaCorriente.java:45` y `:159`; se escribe en `service/CuentaCorrienteService.java:228` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA |

**Evidencia:**
```
$ grep -rn "getFechaUltimaCompra" src           → 0 (ningún getter, ni en Cliente ni en CuentaCorriente)
$ grep -rn "setFechaUltimaCompra" src/main/java → Cliente.java:96 (sin llamadores), CuentaCorrienteService.java:228 (CC)
$ grep -rn "fecha_ultima_compra" src/main/java  → solo CargarDatosDemo.java:555, :563-564 (herramienta de demo)
```

**Problema:**
- `clientes.fecha_ultima_compra` no la escribe ni la lee la aplicación.
- `cuentas_corrientes.fecha_ultima_compra` se escribe en cada fiado y ninguna pantalla ni reporte
  la muestra.

**Riesgo:** ninguno operativo.

**Por qué no se borró como `deuda_total`:**
- `deuda_total` era una copia exacta de otro dato.
- Estas fechas son información real que no está en ningún otro lado, aunque podría reconstruirse
  desde `cc_movimientos`. Borrarlas es perder un dato.

**Acción:** es **DECISIÓN DE NEGOCIO PENDIENTE**. Las opciones son tres:
- (a) mostrar "última compra" en Cuentas Corrientes;
- (b) borrar las dos columnas con una migración;
- (c) dejarlas como están.
