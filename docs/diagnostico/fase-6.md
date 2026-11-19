# Diagnóstico KiosMar — Fase 6: comentarios, nombres y legibilidad

Fecha: 2026-11-13. Rama analizada: `soso/tanda-259`.

En esta fase no se modificó código. Los scripts están en el scratchpad de la sesión:

| Script | Qué hace |
|---|---|
| `javadoc.py` | Cobertura de Javadoc |
| `contrato.py` | ¿El Javadoc nombra el permiso? |
| `historia.py` | Clasifica los comentarios que narran cambios |
| `links.py` | Busca referencias rotas en comentarios |
| `mienten.py` | Busca "getters" que escriben |
| `legib.py` | Métodos largos y anidamiento |

---

## A) Comentarios

### Cobertura y calidad del Javadoc de contrato

| Capa | Métodos públicos con Javadoc | Observación |
|---|---|---|
| service | **115 de 116 (99 %)** | Falta en `ProductoService.save(Producto, Usuario)` (`:336`). Es una sobrecarga de una línea, documentada en `guardar`. |
| dao | **112 de 112 (100 %)** | — |

**Permiso en el contrato:**
- `contrato.py`: de los **52** métodos de service que exigen un permiso, **52 lo nombran** en su
  Javadoc.
- El único que el script marca, `autenticar`, es un falso positivo: su "exigir" es el bloqueo de
  cuenta, no un permiso.

**Partes difíciles: tienen su porqué escrito.** Sin hallazgos. Se revisaron:

| Parte difícil | Dónde se explica el porqué |
|---|---|
| Caja: efectivo esperado y fuente única | `CajaService.calcularEfectivoEsperado` y ahora `TipoMovimientoCaja.ENTRAN/SALEN` |
| Fiado: saldo y vencimiento | `CuentaCorrienteService.aplicarMovimiento` |
| Redondeo | `VentaService.descuentoMaximoPermitido` y `ProductoService.aplicarPorcentaje` ("HALF_UP, 0,5 sube") |
| Consultas nativas | `ReporteDAO`: el porqué de `NETO_RENGLON` y del rango "< hasta+1" |
| `equals`/`hashCode` con `Hibernate.getClass` | `EntidadBase` |
| Caché de permisos | `GestorDePermisos` |
| Bloqueos para evitar deadlocks | `VentaService.bloquearProductos`, con lo medido en MariaDB |

### F6-01 — Comentarios que narran el cambio en lugar de describir el presente

| Campo | Contenido |
|---|---|
| **ID** | F6-01 |
| **Archivos** | ver la evidencia |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA (9 lugares en Java y 4 bloques en el pom) |

**Evidencia:**
- La búsqueda pedida (`grep -rniE "ahora|antes|nuevo|…|§|rama|branch"`) da **859** líneas de
  comentario.
- `historia.py` (marcadores fuertes: "antes se…", "ya no", "se corrigió"…) baja a **55**.
- Leídas una por una, **9 son historia de verdad**. Las otras 46 usan la palabra con un sentido
  legítimo: "antes se hace rollback" (secuencia), "ya no existe" (estado del dominio), "venta nueva".

| Archivo:línea | Texto (historia) |
|---|---|
| `infra/HibernateUtil.java:124-125` | "…antes se volvía a leer el .env del disco cada vez" |
| `service/ProductoService.java:341-343` | "…antes se leía afuera y una venta en ese instante podía perderse" |
| `service/VentaService.java:761-762` | "…antes la pantalla leía el DAO directamente, salteando el control de permisos" |
| `service/CompraService.java:341-342` | "…antes el stock se dejaba en 0 y el movimiento registraba otra cantidad" |
| `service/BackupService.java:348-350` | "Antes se buscaba un db.properties dentro del programa que ya no existe…" |
| `ui/MainWindow.java:212-213` | "…(antes el nombre quedaba desplazado a la derecha)" |
| `ui/CuentasPagarFrame.java:259` | "…arrastrable de antes…" |
| `ui/soporte/Theme.java:356` | "…Antes los importes…" |
| `pom.xml:25-31`, `:64-77`, `:81-90`, `:95-105` | "Antes: mysql:mysql-connector-java:8.0.33…", "Corregido 2026-09-21 al auditar el repo (Seccion 10)…", "Historia: 1.2.12 → 1.2.13 → 1.5.38…" |

**Problema:** el comentario cuenta cómo era el código y qué se arregló. Eso es historia de git
(cada tanda tiene su commit). Quien lee hoy necesita saber **qué hace y por qué**, no qué hacía.

**Riesgo:** bajo. Agregan ruido y envejecen mal: "antes" respecto de qué, ¿de la versión que tiene
quien lee?

**Acción:** reescribir en presente, conservando el porqué. Tres ejemplos de redacción propuesta:

1. `HibernateUtil.java:123-127`
   - Hoy: "Lee los datos de conexión una sola vez (el ping de COBRAR y de los permisos los pide en
     cada operación; antes se volvía a leer el .env del disco cada vez)."
   - Propuesta: "Lee los datos de conexión una sola vez y los guarda: el chequeo de conexión de
     COBRAR y de los permisos los pide en cada operación, y leer el .env del disco cada vez sería
     lento."
2. `ProductoService.java:339-343`
   - Hoy: "…(ya leída y bloqueada dentro de la transacción, así ninguna venta se cuela entre la
     lectura y el guardado; antes se leía afuera y una venta en ese instante podía perderse)."
   - Propuesta: "…La fila se lee y se bloquea dentro de la transacción: si se leyera antes de
     abrirla, una venta hecha en ese instante quedaría pisada por el stock de la pantalla."
3. `CompraService.java:341-342`
   - Hoy: "Si ya se vendió parte de lo que entró, no se puede sacar todo: antes el stock se dejaba
     en 0 y el movimiento registraba otra cantidad (los números no cerraban)."
   - Propuesta: "Si ya se vendió parte de lo que entró, no se puede sacar todo: dejar el stock en 0
     haría que el movimiento registre una cantidad distinta de la que realmente salió."

### F6-02 — Comentarios que contradicen el código (referencias rotas)

| Campo | Contenido |
|---|---|
| **ID** | F6-02 |
| **Archivos** | ver la evidencia |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE (3 en Java). Los 2 de `schema.sql` no se pueden tocar por regla. |

**Evidencia** (`links.py`: cada `{@link}`, `{@code Clase.metodo}` y `com.kiosco.x.Clase` se busca
en el código):
```
model/Venta.java:19          {@code VentaService.procesarVenta}   → el método es procesarVentaCompleta
service/ProductoService.java:166  {@code CompraService.resumirSaldos} → no existe
database/schema.sql:632      "Ver: com.kiosco.util.SetupAdminInicial" → la clase está en com.kiosco.herramientas
database/schema.sql:650      "SELECT COUNT(*) FROM permisos; -- 24 (1:1 con …Permisos)" → son 25 (Permisos.java: 25 constantes; kiosco_demo: 25 filas)
(Rol.permisos, también marcado por el script, es un falso positivo: el campo existe.)
```

**Problema:** un comentario que nombra algo que no existe manda a quien lee a buscar en vano, o le
hace creer en una regla (`resumirSaldos`) que no está.

**Acción:**
- corregir los 2 de Java (Venta y ProductoService);
- los de `schema.sql` corregirlos cuando se regenere el esquema (CONVENCIONES.md prohíbe editarlo a
  mano), y mientras tanto dejarlos anotados.

Los encontrados en fases anteriores ya se corrigieron:
- el comentario de HikariCP sobre `DatabaseConnection` (tanda 243);
- el Javadoc de `tieneComprasPendientes` (tanda 253);
- el Javadoc separado de `Theme.coloresPara` (tanda 257).

---

## B) Nombres

**Métodos que mienten** (un `get`/`find`/`buscar`/`es`/`tiene` que escribe en la base). **Sin
hallazgos.** `mienten.py` solo devuelve `escribir` (que coincide con el prefijo "es") y las cargas
de `CargarDatosDemo`, que no aplican.

**Booleanos sin nombre expresivo.** Sin hallazgos. Hay uno solo genérico: `ok` en
`ReportesFrame.java:855`, que guarda el resultado de `table.print(...)` y se usa en la línea
siguiente. Los demás se leen como pregunta: `esAdmin`, `tienePagoCC`, `estabaActivo`,
`filtroStockBajo`, `puedeDevolver`.

### F6-03 — Números mágicos: largos de columna repetidos y topes sin nombre

| Campo | Contenido |
|---|---|
| **ID** | F6-03 |
| **Archivos** | `service/ClienteService.java` (`validarFormato`: 100, 100, 20, 100, 200), `UsuarioService.java:242-244` (100, 100, 100), `ProveedorService.java` (150, 20, 100), `ProductoService.java:248-250` (150, 50, 20), `CompraService.java:116` (50), todos de la tanda 254; `ReporteService.java:104` (`50`) y `:151` (`20`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA |

**Problema:**
- El largo de cada columna está escrito en `schema.sql` y repetido a mano en cada service. Por
  ejemplo, `email` de 100 aparece en 3 services.
- Los topes por defecto de los reportes (50 y 20) no tienen nombre.

**Riesgo:** si una columna se agranda en la base, hay que acordarse de cambiar el número en cada
service.

**Acción:** una constante por campo junto a la entidad (por ejemplo `Cliente.LARGO_NOMBRE = 100`),
usada en `@Column(length = …)` y en la validación. Así el número vive en un solo lugar. Para los
reportes, `TOPE_POR_DEFECTO`.

---

## C) Legibilidad

### Métodos que no se leen en 10 segundos

`legib.py`: hay 39 métodos con más de 40 líneas de código, en todo el proyecto.

**En pantallas:** la mayoría son `construirPantalla`/`armar*`, armado lineal de componentes Swing.
- Ejemplos: `DetalleVentaDialog.construirPantalla` (77 líneas), `MovimientosStockFrame` (67) y
  `ReportesFrame` (59).
- Se leen de arriba abajo sin decisiones. **No conviene tocarlos.**

**En la lógica** (más de 30 líneas):

| Método | Líneas |
|---|---:|
| `ProductoService.guardar` | 48 |
| `CajaService.cerrarCaja` | 47 |
| `BackupService.correrMysqldump` | 47 |
| `VentaPresenter.finalizarVenta` | 44 |
| `VentaService.generarTextoTicket` | 43 |
| `CuentaPagarService.registrarPago` y `CompraService.cancelarCompra` | 40 |

**Contraste, un método que se lee en 10 segundos:** `VentaService.procesarVentaCompleta`
(`:376-409`): permiso, validación previa, turno, `guardarEnTransaccion`, ticket y auditoría. Cada
paso es un método con nombre.

### F6-04 — `cerrarCaja` y `ProductoService.guardar` mezclan niveles de abstracción

| Campo | Contenido |
|---|---|
| **ID** | F6-04 |
| **Archivo** | `service/CajaService.java:177-247` (`cerrarCaja`); `service/ProductoService.java:379-430` (`guardar`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Problema:** en el mismo cuerpo conviven tres niveles: la transacción y el bloqueo, la regla de
negocio (esperado, diferencia) y detalles de formato. Por ejemplo, en `cerrarCaja` el armado del
texto "nota | Diferencia: $X" está en `:220-223`. Para entender el cierre hay que leer los 47
renglones.

**Acción:** el mismo tratamiento que ya tiene `procesarVentaCompleta`: extraer
`calcularArqueo(turno, montoFisico)` y `armarObservaciones(nota, diferencia)` en `cerrarCaja`, y
`registrarMovimientoDelCambio` ya existe en `guardar`. **Solo si se vuelve a tocar ese código**
(KISS).

**Anidamiento de más de 3 niveles:** 2 métodos, `ui/soporte/Accesibilidad.java:114` (`asociar`, 5
niveles) y `ui/CuentasPagarFrame.java:398` (`aplicarFiltros`, 4). Los dos son de pantalla y de
bajo riesgo; se anotan, sin hallazgo aparte.

### F6-05 — Un texto de pantalla usado como estado: "Cancelada", "Pagada", "Pago parcial"

| Campo | Contenido |
|---|---|
| **ID** | F6-05 |
| **Archivo** | `model/Compra.java:190-198` (`getEstadoPago` devuelve el texto que se muestra); se compara con ese texto en `ui/DetalleCompraDialog.java:132`, `ui/CuentasPagarFrame.java:449`, `ui/HistorialComprasFrame.java:141`, `:171-173`, `:201` y `ui/ProveedorHistorialDialog.java:181`; los colores, en `HistorialComprasFrame.colorDeEstado` (`:169-176`) y en `Theme.coloresPara` (`:589-597`, "PAGADA", "PAGO PARCIAL", "SIN PAGOS") |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA |

**Evidencia:** `grep -rn '"Pagada"\|"Pago parcial"\|"Sin pagos"\|"Cancelada"' src/main/java` →
8 comparaciones contra el texto que muestra la pantalla.

**Problema:**
- El estado de pago de una compra es **un texto para mostrar** y a la vez **la clave** con la que
  5 pantallas deciden cosas. Por ejemplo, el saldo a mostrar: `"Cancelada".equals(...) ? 0 : …`.
- Además, el color de ese estado se define en dos lugares.
- Es el mismo patrón que se corrigió para los movimientos de caja en la tanda 257.

**Riesgo:** cambiar la palabra (por ejemplo "Cancelada" → "Anulada") cambia en silencio lo que
calculan Cuentas a Pagar y el detalle de compra, sin un error de compilación.

**Acción:**
- que `Compra` exponga el estado como constante o enum (`EstadoPago.PAGADA`, …) con su etiqueta, y
  un `isCancelada()`;
- que las pantallas comparen contra eso, y que el color salga de un solo lugar.

### Convenciones mezcladas

**Nombres de métodos.** Hay una convención de hecho y es coherente:
- verbos **CRUD en inglés** en los DAO y services: `find*` 71, `save` 16, `get*` 15, `delete*` 10;
- verbos **de negocio en castellano**: `tiene*` 11, `existe*` 11, `cambiar*` 10, `registrar*` 9,
  `sumar*` 7…

**Nombres de clases.** 5 clases de pantalla están en inglés (`ProductManagementFrame`,
`PointOfSaleFrame`, `PriceUpdateFrame`, `MainWindow`, `TicketPreviewDialog`). Las otras 35 están
en castellano (`ClientesFrame`, `HistorialVentasFrame`…).

Sin hallazgo: **no conviene renombrar.**
- Lo usan `Modulo`, los tests y la guía de la defensa.
- El riesgo es mayor que el beneficio.

**Acción:** escribir la convención en CONVENCIONES.md ("CRUD en inglés, negocio en castellano") para
que lo nuevo la siga.

### Entidad contra tabla (`cruce.py`, Fase 2B, actualizado)

| Diferencia | Detalle |
|---|---|
| `venta_pagos.forma_pago`, `compra_pagos.forma_pago` | La base admite NULL; la entidad es `nullable=false`. La base es más permisiva. BAJA, ya anotado en la Fase 2B. |
| `auditoria.mensaje` | No está mapeada, a propósito; lo documenta `Auditoria.java:27`. |
| `clientes.deuda_total`, `clientes.fecha_ultima_compra`, `cuentas_corrientes.fecha_ultima_compra` | Siguen en `schema.sql`, pero las entidades ya no las mapean y las migraciones de 2026-11-12 las borran. **`schema.sql` queda desfasado hasta que se regenere** (la regla de CONVENCIONES.md impide editarlo a mano). Una instalación nueva queda bien siguiendo el README. |
| `venta_secuencia` | No está en `schema.sql` (la crea la migración `2026-09-21`). Ya documentado. |

### Estados definidos en más de un lugar

- Movimientos de caja: corregido en la tanda 257.
- Estado de pago de una compra: F6-05.
- `Theme.coloresPara` (`:589-597`) reconoce a propósito las palabras de varias tablas para pintar
  cualquier estado. Es un único lugar de colores genéricos, no una duplicación.

---

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| F6-05 | MEDIA | CONFIRMADO | MEDIA | El estado de pago de una compra es un texto de pantalla usado como clave de lógica |
| F6-01 | BAJA | CONFIRMADO | MEDIA | 9 comentarios en Java y 4 bloques del pom narran historia |
| F6-02 | BAJA | CONFIRMADO | SIMPLE | 4 referencias rotas en comentarios (2 en Java, 2 en `schema.sql`) |
| F6-03 | BAJA | CONFIRMADO | MEDIA | Largos de columna repetidos a mano y topes sin nombre |
| F6-04 | BAJA | CONFIRMADO | SIMPLE | `cerrarCaja` y `ProductoService.guardar` mezclan niveles (solo si se tocan) |

**Totales:** 1 MEDIA y 4 BAJA.

**Lo que está muy bien:**
- 99–100 % de Javadoc de contrato en services y DAO, y el 100 % de los métodos con permiso lo
  nombran.
- Las partes difíciles explican su porqué.
- No hay métodos que mientan.
- La convención de nombres es coherente.

---

## Estado después de las tandas 261 a 263

| ID | Estado |
|---|---|
| F6-01 | **Corregido (tandas 261 y 262).** Los 8 comentarios de Java y los 4 bloques del `pom.xml` se reescribieron en presente, conservando el porqué (incluidos los 3 ejemplos propuestos). |
| F6-02 | **Corregido en Java** (`Venta.java`: `procesarVentaCompleta`; `ProductoService`: se quitó la referencia a `resumirSaldos`). Los 2 de `schema.sql` quedan para cuando se regenere el esquema. |
| F6-05 | **Corregido (tanda 263).** `Compra.PAGO_PAGADA/PARCIAL/SIN_PAGOS/CANCELADA`, `isCancelada()` y `getSaldoQueSeDebe()` reemplazan los 8 textos escritos a mano. El color del estado sale de un solo método, `HistorialComprasFrame.colorDeEstado`, que ahora sí usa también el historial del proveedor, como decía su comentario. Hay un test de modelo nuevo y se revisaron por captura Cuentas a Pagar e Historial de Compras. |
| F6-03, F6-04 | Pendientes (BAJA). |
