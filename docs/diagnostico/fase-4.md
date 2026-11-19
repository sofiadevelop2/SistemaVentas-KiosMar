# Diagnóstico KiosMar — Fase 4: capas (quién conoce a quién)

Fecha: 2026-11-13. Rama analizada: `soso/tanda-256`.

En esta fase no se modificó código. Los scripts están en el scratchpad de la sesión:
- `matriz.py`: imports y nombres completos por paquete;
- `grafo.py`: referencias entre clases (por nombre, sin comentarios ni textos), fan-in, fan-out y
  ciclos (Tarjan);
- `delega.py`: clasifica los métodos públicos del presenter.

---

## A) Matriz real (lo que es, sin juicio)

**Comando:** `python3 matriz.py`. Cada número es la cantidad de archivos del paquete de origen que
nombran al de destino.

| Origen \ Destino | constants | controller | dao | infra | model | service | session | ui.soporte | util |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `ui` (40) | 26 | 1 | 0 | 0 | 39 | 35 | 2 | 39 | 29 |
| `ui.soporte` (16) | 2 | 0 | 0 | 1 | 1 | 2 | 0 | — | 3 |
| `controller` (3) | 2 | — | 0 | 0 | 3 | 1 | 0 | 0 | 2 |
| `service` (15) | 14 | 0 | 13 | 9 | 15 | — | 0 | 0 | 9 |
| `dao` (19) | 7 | 0 | — | 18 | 19 | 0 | 0 | 0 | 0 |
| `model` (26) | 1 | 0 | 0 | 0 | — | 0 | 0 | 0 | 3¹ |
| `infra` (4) | 0 | 0 | 0 | — | 1 | 0 | 0 | 0 | 0 |
| `session` (1) | 0 | 0 | 0 | 0 | 1 | 0 | — | 0 | 0 |
| `util` (9) | 1 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | — |
| `herramientas` (3) | 2 | 0 | 3 | 1 | 3 | 2 | 0 | 0 | 3 |

¹ Son nombres completos en el código (`com.kiosco.util.Formato`). `util → herramientas` aparece solo
en `{@link}` de Javadoc (`PasswordUtils.java:20,125`), sin dependencia de compilación.

**Dependencias externas:**
- `javax.swing` solo en `ui` (40) y `ui.soporte` (14).
- `javax.persistence` en `model` (22), `dao` (12), `service` (6), `infra` (2) y `herramientas` (1).
- `java.sql` aparece como `SQLException` en todas las capas, salvo
  `HibernateUtil.baseResponde` (Fase 3, afirmación a).

```mermaid
graph TD
  ui -->|35| service
  ui -->|1 POS| controller
  ui -->|39 entidades| model
  ui -->|2 login/main| session
  ui --> ui.soporte
  ui.soporte -->|UiErrores| infra
  ui.soporte -->|ListadoAbm| service
  controller --> service
  controller --> model
  service -->|13| dao
  service -->|9 transacciones y permisos| infra
  service --> model
  dao -->|18 BaseDeDatos| infra
  dao --> model
  infra --> model
  session --> model
  model --> util
  model --> constants
  herramientas --> service
  herramientas --> dao
```

**No hay ciclos entre paquetes** (`grafo.py`, sección "ciclos entre paquetes": vacía).

---

## B) Dirección esperada contra la real

| Regla | ¿Se cumple? | Violaciones (archivo:línea) |
|---|---|---|
| ui no conoce dao, infra ni javax.persistence | Casi | `ui/soporte/UiErrores.java:3` y `:109`: usa `HibernateUtil.baseResponde()` para distinguir "sin conexión" de "sin permiso". |
| ui solo conoce controller (no service) | **No** | 35 pantallas llaman services directo; `controller` solo existe para el POS (F4-01). |
| ui usa entidades JPA | Sí, en 39 archivos | Riesgo evaluado: ningún service hace `em.merge` de lo que llega de la pantalla. Copian campo por campo (`ClienteDAO:102-110`, `CategoriaDAO:119-124`, `ProductoService.guardar`). Las asociaciones LAZY que muestra la UI vienen con `JOIN FETCH` (Fase 2). Sin hallazgo. |
| session: la UI solo la lee | Casi | La escriben `LoginFrame:345` (iniciar) y `MainWindow:78-79`, `:116`, `:737`, `:768` (iniciar si falta, cerrar). Es razonable que el login y el cierre de sesión la escriban. Iniciarla en dos lugares sí es redundante (F4-06). |
| controller: no conoce dao ni infra | Sí | — |
| service: no conoce swing, ui ni controller | Sí | 0 imports. |
| service: infra solo para permisos | **No (y está bien)** | 7 services abren su transacción con `HibernateUtil` (Caja, Compra, CuentaCorriente, CuentaPagar, Producto, Venta, Backup) y 2 usan `BaseDeDatos`. **Propuesta: ajustar la regla, no el código**: el service es el dueño de la transacción. |
| service: no saltea el DAO | **No** | JPQL armado en el service: `AuditoriaService:116-117`, `VentaService:666`, `:676` y `:780-781` (F4-03). |
| dao: no conoce service, ui ni session | Sí | 0. |
| model: no consulta la base | Sí | Ninguna entidad importa dao, service ni infra. `EntidadBase` usa `org.hibernate.Hibernate.getClass` para `equals`, que es lo correcto. |
| util: funciones puras, solo constants | Sí | `MensajesDeError` importa `constants.SinPermisoException`. |
| infra: model y util | Sí | `GestorDePermisos` importa `model.Usuario`. |
| herramientas: nadie la importa | Sí | Solo hay menciones en Javadoc. |

---

## C) Acoplamiento

### Ciclos entre clases (`grafo.py`, Tarjan)

| Ciclo | ¿Es un problema? |
|---|---|
| Venta ↔ VentaDetalle ↔ VentaPago; Compra ↔ CompraDetalle ↔ CompraPago | No: es la relación JPA en las dos direcciones (`mappedBy`). |
| FormaPago ↔ MedioPago | No: `MedioPago` usa los códigos de `FormaPago`, y `FormaPago.etiqueta` le pregunta a `MedioPago` por los códigos vigentes. Son dos constantes del mismo tema. |
| **UsuarioService ↔ CajaService ↔ AuditoriaService** | **Sí** (F4-02) |
| **MainWindow ↔ LoginFrame, ConfiguracionFrame, MovimientoManualDialog, Modulo, ControlCajaPanel** | Menor (F4-05) |

### Fan-out alto (usan más de 10 clases del proyecto)

| Clase | Usa | Clase | Usa |
|---|---:|---|---:|
| VentaService | 37 | CuentaCorrienteService | 21 |
| CompraService | 27 | CuentaPagarService | 20 |
| PointOfSaleFrame | 26 | Modulo (el menú) | 19 |
| NuevaCompraFrame | 21 | ProductoService | 19 |
| ReportesFrame | 21 | | |

Que los services que orquestan transacciones de varias tablas tengan fan-out alto es lo esperable.
`Modulo` nombra todas las pantallas a propósito: es el menú. `VentaService` se evalúa en F.

### Fan-in alto

| Clase | Lo usan |
|---|---:|
| Usuario | 68 |
| Formato | 36 |
| Theme | 36 |
| Avisos | 34 |
| SinPermisoException | 29 |
| UiErrores | 28 |
| **UsuarioService** | **27** |
| Permisos | 21 |
| BaseDeDatos | 21 |

`UsuarioService` es el único service con fan-in alto, porque todos lo usan para el permiso
(ver F4-02).

### Capas que solo delegan

`delega.py` sobre `VentaPresenter`: **0 de 18 métodos públicos reenvían 1:1 al service**. Todos
coordinan pantalla, carrito y service. La capa `controller` cumple una función y **no conviene
eliminarla**.

### F4-01 — La regla "ui → controller → service" no describe el sistema

| Campo | Contenido |
|---|---|
| **ID** | F4-01 |
| **Archivo** | `docs/CONVENCIONES.md` (capas: ui → controller → service → dao → model); `docs/GUIA-EXPOSICION.md` §1 |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE (documentación) |

**Evidencia:** `matriz.py`: `ui → service` en 35 archivos y `ui → controller` en 1
(`PointOfSaleFrame`).

**Problema:** la documentación dice que toda pantalla pasa por un controller. Solo el POS lo hace,
y está bien así: es la única pantalla con estado y reglas propias (carrito, pagos, descuento). Un
controller por cada pantalla de alta y baja serían 30 clases que solo reenvían, que es lo que la
sección C muestra que no hace falta.

**Riesgo:** que alguien "corrija" el código para cumplir la regla y agregue capas vacías, o que lo
pregunten en la defensa.

**Acción:** **ajustar la regla, no el código**: "ui → (controller cuando la pantalla tiene estado
propio, como el POS) → service → dao → model; el service es el dueño de la transacción".

### F4-02 — Ciclo entre services por el chequeo de permisos

| Campo | Contenido |
|---|---|
| **ID** | F4-02 |
| **Archivo** | `service/UsuarioService.java:54`, `:70-75` (`caja()`, creado perezoso); `service/CajaService.java:57`, `:65`; `service/AuditoriaService.java:42-45` (otro usuario creado perezoso, "mismo patrón que UsuarioService.caja()") |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA |

**Evidencia:** `grafo.py` encuentra la componente {AuditoriaService, CajaService, UsuarioService}.
Los dos comentarios del código explican que, sin la creación perezosa, construir uno construye al
otro sin fin.

**Problema:**
- Todos los services usan `UsuarioService` solo para `exigirPermiso`, y `UsuarioService` a su vez
  necesita `CajaService` (no desactivar a quien tiene la caja abierta) y `AuditoriaService`.
- El permiso ya vive en `infra/GestorDePermisos`. `UsuarioService.exigirPermiso` es un pasamanos
  de una línea (`:615-617`).

**Riesgo:** cualquier service nuevo que `UsuarioService` necesite y que a su vez pida permisos
reproduce el ciclo. Cada caso obliga a otro truco de creación perezosa, que es frágil y difícil de
explicar.

**Acción:** que los services verifiquen el permiso contra `GestorDePermisos` directamente (o con un
método estático en `infra`), sin depender de `UsuarioService`. El ciclo desaparece y
`UsuarioService` queda solo con usuarios.

### F4-05 — Pantallas que reconocen a la ventana principal con `instanceof`

| Campo | Contenido |
|---|---|
| **ID** | F4-05 |
| **Archivo** | `ui/ConfiguracionFrame.java:543-544` (`refrescarNombreYLogo`, tanda 240); `ui/MovimientoManualDialog.java:257-258` (`abrirCuentasAPagar`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Problema:** dos pantallas buscan su ventana dueña y, si es `MainWindow`, le piden algo. Eso
completa el ciclo de `MainWindow` (las otras aristas, LoginFrame ↔ MainWindow y Modulo, son las
normales de una app de escritorio).

**Riesgo:** bajo. Fuera de `MainWindow` (en un test o en otra ventana) esas acciones no hacen nada,
sin avisar.

**Acción:** ninguna por ahora (KISS). Si aparecen más casos, pasar un callback al abrir la pantalla,
como ya hace `ProductoEditFrame.setCallback`.

---

## D) Un solo lugar para cada preocupación

| Preocupación | ¿Dónde está? | ¿Centralizada? |
|---|---|---|
| **Transacción** | (1) `infra/BaseDeDatos.enTransaccion/leer`: las operaciones de una tabla, desde los DAO. (2) Los services de varias tablas abren su `EntityManager` con `HibernateUtil` y se lo pasan a los DAO (`VentaService:421`, `CajaService:119`, `:194`, `CompraService:203`, `:435`, `CuentaPagarService:115`, `:185`, `CuentaCorrienteService:135`, `ProductoService:374`). (3) **Dos DAO abren la suya a mano**, con el mismo patrón que `BaseDeDatos` pero escrito de nuevo: `ClienteDAO.delete:124-145` y `UsuarioDAO.registrarIntentoFallido:244-268`. | Coherente en los casos (1) y (2). El (3) es duplicación (F4-04). |
| **Permisos** | Un solo mecanismo: `GestorDePermisos` (con caché) a través de `UsuarioService.exigirPermiso`, con 6 envoltorios privados que solo arman el mensaje (`ReporteService:48`, `CuentaCorrienteService:81`, `AuditoriaService:65`, `BackupService:73`, `UsuarioService:218`). | Sí, salvo exportar, que se verifica en la pantalla (Fase 3, F3-02). |
| **Validación** | `ValidationUtils`, `Montos` y `PasswordPolicy` (las reglas), llamados desde el `validarFormato`/`validarDuplicados` de cada service. Las pantallas repiten algunas llamadas con los **mismos** helpers para avisar antes. | Sí. La duplicación de la UI usa las mismas funciones, sin reglas distintas (las que diferían se corrigieron en las tandas 250, 253 y 254). |
| **Auditoría** | `AuditoriaService`, llamado por los services **después** del commit. **Excepción:** `ReporteStockFrame:527`, `:595` audita la exportación desde la pantalla. | Casi. Ver F3-01 (fuera de la transacción) y F3-02. |

### F4-03 — Services que arman consultas sin pasar por su DAO

| Campo | Contenido |
|---|---|
| **ID** | F4-03 |
| **Archivo** | `service/AuditoriaService.java:116-117` (`getAccionesDistintas`); `service/VentaService.java:666`, `:676` (`generarTextoTicket`), `:780-781` (`getDetallesDeVenta`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** `grep -n "BaseDeDatos\.\|em.createQuery" service/*.java` encuentra solo esos 4
lugares. El resto de las consultas está en los DAO.

**Problema:** son las únicas consultas fuera de la capa de datos. Quien busque "qué consultas hay
sobre ventas" en `VentaDAO` no las encuentra.

**Riesgo:** bajo. Las consultas con `JOIN FETCH` del ticket son de las que más cuesta mantener
(Fase 5).

**Acción:** moverlas a `AuditoriaDAO` y `VentaDAO`, sin cambiarlas.

### F4-04 — Dos DAO repiten a mano el "abrir, transacción, cerrar" que ya resuelve `BaseDeDatos`

| Campo | Contenido |
|---|---|
| **ID** | F4-04 |
| **Archivo** | `dao/ClienteDAO.java:124-145`, `dao/UsuarioDAO.java:244-268` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** `grep -ln "HibernateUtil.getEntityManager" dao/*.java` → solo esos 2 de 19 DAO. Los
dos devuelven un valor desde la transacción (`boolean`, `LocalDateTime`), que `enTransaccion` (un
`void`) no permite. Por eso se escribió a mano.

**Problema:** es el mismo patrón en dos variantes. Ya hay otra variante parecida en
`ProductoDAO.delete`, que usa un arreglo de un elemento para sacar el valor: tanda 252.

**Riesgo:** bajo. Cada variante manual es un lugar más donde olvidar el rollback o el cierre. Hoy
los tres están bien.

**Acción:** agregar a `BaseDeDatos` una variante `enTransaccion` que devuelva un valor, y usarla en
los tres.

### F4-06 — La sesión se inicia en dos lugares

| Campo | Contenido |
|---|---|
| **ID** | F4-06 |
| **Archivo** | `ui/LoginFrame.java:345` y `ui/MainWindow.java:76-81` ("si el login todavía no la había iniciado, se inicia acá") |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Problema:** `MainWindow` es una red de seguridad para quien la construya sin pasar por el login
(los tests y las herramientas de captura).

**Riesgo:** ninguno operativo. Confunde sobre cuál es el dueño de la sesión.

**Acción:** ninguna. Va en la lista "no conviene tocar" de la Fase 8, salvo que se quiera dejarlo
en un solo lugar.

---

## E) Traza de flujos: qué pasa cuando se aprieta el botón

### Vender (COBRAR)

1. `ui/PointOfSaleFrame.java:729`: botón COBRAR → `presenter.finalizarVenta()`.
2. `controller/VentaPresenter.java:333`, `finalizarVenta`:
   - **valida** que haya carrito (`:342`) y pagos que cubran el total (`:357`);
   - verifica la conexión rápido (`ventaService.hayConexion()`, `:349`).
3. `service/VentaService.java:376`, `procesarVentaCompleta`:
   - **permiso** `VENTAS_NUEVA` (`:377`);
   - **validación** de negocio, fuera de la transacción: `validarPrevioATransaccion` (`:380`;
     renglones, descuento, pagos, caja abierta en `:156-159`, stock).
4. `VentaService.guardarEnTransaccion` (`:417`): **abre la transacción** (`:423`):
   - bloquea el turno y los productos;
   - por cada renglón: `VentaDetalleDAO.insert`, descuento de stock (`ProductoDAO.restarStock*`) y
     movimiento de stock (`:579`);
   - pagos: `VentaPagoDAO.insert`; efectivo → `CajaService.asentar` (`:616`); fiado →
     `CuentaCorrienteService.aplicarMovimiento` (`:620`);
   - **commit** (`:457`). Si algo falla, rollback.
5. Ticket después del commit (`:402`). **Auditoría** `PROCESAR_VENTA` (`:406`), en su propia
   transacción.

### Anular una venta

1. `ui/HistorialVentasFrame.java:497` → `ventaService.anularVenta(ventaId, usuario, motivo)`.
2. `VentaService.java:813`:
   - valida los argumentos (`:814-816`) y el **permiso** `VENTAS_ANULAR` (`:817`);
   - **abre la transacción** (`:821`);
   - `validarQueSePuedaAnular` (no anulada, turno abierto, sin devoluciones);
   - `revertirPagosDeLaVenta` (`:889`: egreso de caja `:936`, reversa de fiado) y
     `devolverStockDeLaVenta` (`:911`, movimiento de ENTRADA `:920`);
   - **commit** (`:833`).
3. **Auditoría** `ANULAR_VENTA` (`:835`).

### Devolver un renglón

1. `ui/DetalleVentaDialog.java:329` → `ventaService.devolverItem(...)`.
2. `VentaService.java:1001`:
   - **valida** la cantidad (`:1003`) y el **permiso** `DEVOLVER_VENTAS` (`:1006`);
   - **abre la transacción** (`:1011`);
   - `validarRenglonADevolver` (`:1014`), reposición de stock, recálculo del total y reparto del
     reembolso (fiado, efectivo, transferencia), `reembolsar` (`:1031`);
   - **commit** (`:1036`).
3. **Auditoría** `DEVOLUCION_ITEM` (`:1038`).

### Cerrar la caja

1. `ui/CierreCajaDialog.java:334` → `cajaService.cerrarCaja(montoFisico, observaciones, usuario)`.
2. `service/CajaService.java:181`:
   - **permiso** `CAJA_APERTURA_CIERRE` (`:182`);
   - **valida** el monto (`:184`) y que haya turno abierto (`:186-188`);
   - **abre la transacción** (`:196`) y bloquea el turno (`:202`);
   - calcula el efectivo esperado (`:208`; esas sumas se leen con otra conexión, `BaseDeDatos.leer`);
   - actualiza el turno y guarda el movimiento CIERRE;
   - **commit** (`:232`).
3. **Auditoría** `CERRAR_CAJA` (`:245`).

| Paso | Vender | Anular | Devolver | Cerrar caja |
|---|---|---|---|---|
| Valida | presenter + `VentaService` | `VentaService` | `VentaService` | `CajaService` |
| Verifica el permiso | `VentaService:377` | `:817` | `:1006` | `CajaService:182` |
| Abre la transacción | `VentaService:423` | `:821` | `:1011` | `CajaService:196` |
| Audita (después del commit) | `:406` | `:835` | `:1038` | `:245` |

**Coherente en los cuatro:** el service valida, verifica el permiso, abre y cierra la única
transacción y audita.

---

## F) Responsabilidades y sobreingeniería

### F4-07 — La regla "si un movimiento de caja suma o resta" está escrita dos veces

| Campo | Contenido |
|---|---|
| **ID** | F4-07 |
| **Archivo** | `service/CajaService.java:395-400` (`movimientosConSaldo`: VENTA_EFECTIVO/INGRESO suman, RETIRO/EGRESO/PAGO_PROVEEDOR restan); `ui/soporte/Theme.java:571-580` (`colorDeMovimientoCaja`: la misma clasificación, para el color) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** las dos listas de tipos coinciden hoy. `Theme` usa textos literales (Fase 2, F2-05)
y `CajaService` usa las constantes.

**Problema:** un tipo de movimiento nuevo hay que agregarlo en dos lugares, y el compilador no avisa
si falta en uno. Es el caso que el proyecto ya resolvió bien para los medios de pago: `MedioPago`
es un enum que sabe si "afecta caja" o "genera deuda".

**Riesgo:** un movimiento nuevo que sume en la caja pero se pinte en rojo, o al revés. Encarece
cambiar la caja.

**Acción:** que cada tipo de movimiento sepa su signo, con el mismo patrón que `MedioPago` (un enum
o un método `TipoMovimientoCaja.sumaAlCajon(tipo)`). Que `CajaService` y `Theme` le pregunten a
ese único lugar. **Justificación del patrón:** resuelve hoy un problema concreto, una regla de
dinero duplicada. No es "por si crece".

### F4-08 — La rentabilidad se calcula en la pantalla y no pasa por `ReporteService`

| Campo | Contenido |
|---|---|
| **ID** | F4-08 |
| **Archivo** | `ui/ReportesFrame.java:522-555` (`generarRentabilidad`: agrupa por categoría y promedia) y `:557-563` (`promedio`, en `double`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** usa `productoService.findAll()` y calcula ahí. Los otros reportes de la misma
pantalla pasan por `ReporteService`, que exige `REPORTES_VER` (`ReporteService:48`).

**Problema:**
- Es la única lógica de reporte que vive en una pantalla.
- Además lee el catálogo con un método que no exige permiso. La pantalla igual pide `REPORTES_VER`
  para abrirse, por `Modulo`.

**Riesgo:** bajo. Si se quisiera el mismo número en otro lado (una exportación), habría que copiar
el cálculo.

**Acción:** mover el agrupado y el promedio a `ReporteService.rentabilidad(usuario)`, con su
permiso.

### F4-09 — Callback con métodos que nadie usa

| Campo | Contenido |
|---|---|
| **ID** | F4-09 |
| **Archivo** | `ui/ProductoEditFrame.java:64-71` (`ProductoEditCallback` con 3 métodos); `ui/ProductManagementFrame.java:170-179`, `:188-192` (las 2 únicas implementaciones) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** `alCrearProveedor()` está vacío en las 2 implementaciones, y `alCrearCategoria()` en
una. Las clases anónimas repiten el mismo `alGuardarProducto(p) -> recargar()`.

**Problema:** es una interfaz más ancha que su uso (YAGNI). Es código huérfano en el sentido que
pidió Sofia: algo que nunca hace nada.

**Acción:** dejar un solo aviso, "se guardó o se creó algo, recargá", con una lambda.

### Interfaces y clases abstractas: sin sobreingeniería

| Tipo | Implementaciones | Veredicto |
|---|---|---|
| `controller/VentaView` | 1 real (`PointOfSaleFrame`) y 2 proxies en tests | **Se justifica**: permite testear el presenter sin abrir ventanas (`VentaPresenterSinConexionTest`, `VentaPresenterDescuentoTest`). |
| `ui/soporte/ListadoAbm<T>` (abstracta) | 5 subclases (Productos, Categorías, Clientes, Proveedores, Usuarios) | Se justifica: arma la misma pantalla de alta y baja cinco veces. |
| `model/EntidadBase` (abstracta) | 20 entidades | Se justifica: id, `equals` y `hashCode` en un solo lugar. |
| `BaseDeDatos.Consulta/Trabajo`, `ListadoAbm.Accion/Tarea` | Interfaces funcionales para lambdas | Se justifican: son el "execute-around" que evita repetir abrir/cerrar. |

### Clases grandes: `VentaService` (1.226 líneas, 12 métodos públicos, fan-out 37)

- Concentra venta, anulación, devolución (con el reparto del reembolso) y ticket.
- Es grande pero **cohesiva**: todo es el ciclo de vida de una venta, y comparte las mismas
  piezas (bloqueos, caja, fiado, stock).
- Tiene la mejor cobertura del proyecto (`VentaServiceTest`, 43 tests; `VentaServiceDevolucionTest`,
  19).
- **Recomendación KISS:** no dividirla ahora. Si se toca la devolución, el candidato natural para
  separar es "anulación + devolución". Va en "no conviene tocar" de la Fase 8, con este criterio.

---

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| F4-02 | MEDIA | CONFIRMADO | MEDIA | Ciclo UsuarioService ↔ CajaService ↔ AuditoriaService por el permiso |
| F4-07 | MEDIA | CONFIRMADO | SIMPLE | "Suma o resta en la caja" escrito en `CajaService` y en `Theme` |
| F4-01 | BAJA | CONFIRMADO | SIMPLE | La regla de capas documentada no describe el sistema (ajustar la regla) |
| F4-03 | BAJA | CONFIRMADO | SIMPLE | 4 consultas armadas en services, fuera de su DAO |
| F4-04 | BAJA | CONFIRMADO | SIMPLE | 2 DAO repiten a mano lo que hace `BaseDeDatos` |
| F4-05 | BAJA | CONFIRMADO | SIMPLE | Pantallas que buscan a `MainWindow` con `instanceof` |
| F4-06 | BAJA | CONFIRMADO | SIMPLE | La sesión se inicia en dos lugares (no conviene tocar) |
| F4-08 | BAJA | CONFIRMADO | SIMPLE | Rentabilidad calculada en la pantalla |
| F4-09 | BAJA | CONFIRMADO | SIMPLE | Callback de producto con métodos que nunca hacen nada |

**Totales:** 2 MEDIA y 7 BAJA. No hay CRÍTICA ni ALTA.

**Lo que sostiene la arquitectura:**
- no hay ciclos entre paquetes;
- ningún service conoce Swing y ningún DAO conoce services;
- el presenter coordina de verdad;
- los 4 flujos de dinero siguen el mismo esquema (valida, permiso, una transacción, audita).

---

## Estado después de las tandas 257 y 258

| ID | Estado |
|---|---|
| F4-07 | **Corregido (tanda 257).** `TipoMovimientoCaja.ENTRAN` y `SALEN` (con `entra(tipo)` y `sale(tipo)`, que toleran null) son la única definición. La usan cuatro lugares, no dos como decía el hallazgo: `CajaService.movimientosConSaldo`, `CajaMovimientoDAO.sumarIngresos/EgresosPorTurno` (el efectivo esperado del cierre), `ReporteDAO.resumenCajaPorTurno` y `Theme.colorDeMovimientoCaja`. El test nuevo `TipoMovimientoCajaTest` encontró que `List.of(...).contains(null)` lanza una excepción, y se corrigió antes de commitear. **Verificado contra MariaDB:** el reporte de caja da 44 turnos y $287.630 de retiros, y el efectivo esperado del turno abierto da $2.600, iguales a una suma hecha directamente en SQL. De paso se devolvió a su lugar el Javadoc de `Theme.coloresPara`, que había quedado separado de su método. |
| F4-02 | **Corregido (tanda 258).** `GestorDePermisos.exigir(usuario, permiso, mensaje)` es el único lugar que lanza `SinPermisoException`, y `UsuarioService.exigirPermiso` le delega. `CajaService` y `AuditoriaService` ya no dependen de `UsuarioService`, y se borraron los dos trucos de creación perezosa (`UsuarioService.caja()` y `AuditoriaService.usuarios()`). `grafo.py` ya no encuentra ese ciclo. Prueba de humo contra MariaDB: la ventana principal arranca y un fiado deja el saldo correcto. |
