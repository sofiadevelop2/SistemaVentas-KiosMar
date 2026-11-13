# Diagnóstico KiosMar — Fase 2: corrección (bugs activos y latentes)

Fecha: 2026-11-12. Rama analizada: `soso/tanda-246`, que incluye la limpieza de las tandas 243 a 246.

En esta fase no se modificó código de producción. Los casos se reprodujeron con dos programas de
prueba, que quedaron fuera del repo (`/home/user/capturas/f2/`):
- `DescuentoMayorAlSubtotal`;
- `ProductoBorradoEnCarrito`.

Ambos corrieron contra la base de demo `kiosco_demo` en MariaDB 10.11.

---

## Hallazgos

### F2-01 — El POS muestra las reglas de negocio como "Error crítico" y las registra como errores inesperados

| Campo | Contenido |
|---|---|
| **ID** | F2-01 |
| **Archivo** | `controller/VentaPresenter.java:352-366` |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ grep -c "throw new IllegalArgumentException" src/main/java/com/kiosco/service/VentaService.java
24      ("La venta no tiene productos.", "El descuento no puede superar el subtotal de la venta.",
         "El descuento ($X) supera el máximo permitido (...)", "Cada pago debe tener un monto mayor a cero.", ...)

VentaPresenter.java:352  } catch (IllegalStateException e) {  view.mostrarError(e.getMessage());
VentaPresenter.java:362  } catch (Exception e) {
VentaPresenter.java:363      log.error("Error inesperado al finalizar la venta {}: {}", ...);
VentaPresenter.java:366      mostrarErrorDeBase("Error crítico: ", e, false);

ui/soporte/UiErrores.java:76-77  esReglaDeNegocio(e) = IllegalArgumentException || IllegalStateException
                                  (en el resto de las pantallas, las dos se muestran como aviso)

$ java DescuentoMayorAlSubtotal          (venta real contra kiosco_demo)
EXCEPCION IllegalArgumentException | El descuento no puede superar el subtotal de la venta.
```

**Problema:**
- El service valida la venta con `IllegalArgumentException`, 24 casos.
- El presenter solo trata `IllegalStateException` como regla de negocio.
- Toda `IllegalArgumentException` cae en el `catch (Exception)` genérico.
- El resto de la aplicación (`UiErrores.esReglaDeNegocio`) trata ambas igual. Hay dos criterios
  para lo mismo.

**Riesgo:**
- El cajero ve "Error crítico: El descuento no puede superar el subtotal de la venta." por algo que
  se arregla quitando el descuento. Un usuario no técnico entiende que se rompió el sistema.
- Cada caso deja en el log un `ERROR` con stack trace. Eso tapa los errores de verdad cuando haya
  que revisar el log.

**Acción:** que el presenter trate las dos excepciones como regla de negocio, con el mismo criterio
de `UiErrores.esReglaDeNegocio`.

### F2-02 — El descuento queda fijo en pesos cuando se achica el carrito

| Campo | Contenido |
|---|---|
| **ID** | F2-02 |
| **Archivo** | `controller/VentaPresenter.java:276-282` (`aplicarDescuento`) y `:146-151` (`quitarArticulo`); `ui/PointOfSaleFrame.java:459` (`recalcularTotales`) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO (lectura del código más la excepción reproducida en F2-01) |
| **Alcance** | SIMPLE |

**Evidencia:**
```
PointOfSaleFrame.java:482  "El descuento queda guardado como un monto fijo en pesos."
PointOfSaleFrame.java:491-498  el tope y "no superar el subtotal" se validan SOLO al escribir el porcentaje
PointOfSaleFrame.java:459  recalcularTotales() → presenter.aplicarDescuento(descuentoActual)   (re-aplica sin validar)
VentaPresenter.java:279    ventaActual.setDescuento(monto ...)                                 (sin validar)
VentaPresenter.java:146-151 quitarArticulo: removerProducto + actualizarVista                  (no revisa el descuento)
```

**Problema:**
- La pantalla valida el tope y el subtotal solo en el momento de escribir el porcentaje.
- Si después se quita un producto, el descuento en pesos queda igual. Puede superar el nuevo
  subtotal, o el tope del vendedor (por ejemplo, 10 %).
- El error aparece recién al cobrar, y con el mensaje de F2-01.

**Riesgo:** caso común en el mostrador: se hace el descuento y el cliente devuelve un producto. La
venta se bloquea con "Error crítico". El service la frena bien, así que no se pierde plata.

**Acción:** al cambiar el carrito, recalcular el descuento desde el porcentaje elegido. Si eso no
se quiere, avisar en el momento y limpiar el descuento. Es **DECISIÓN DE NEGOCIO PENDIENTE**: ¿el
descuento es un porcentaje que acompaña al carrito, o un monto fijo?

### F2-03 — 36 clases de pantalla consultan la base en el hilo de la interfaz (EDT)

| Campo | Contenido |
|---|---|
| **ID** | F2-03 |
| **Archivos** | `ui/*` y `ui/soporte/*`; ver la lista abajo |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO que corren en el EDT. PROBABLE el impacto: no se midió el congelamiento con la base caída. |
| **Alcance** | COMPLEJA (afecta a muchas pantallas; se puede atacar de a una) |

**Evidencia:**
```
Usan hilo de fondo (TareaEnSegundoPlano / SwingWorker): HistorialCajaFrame, LoginFrame, ReportesFrame, HistorialVentasFrame
Llaman services sin hilo de fondo (36): PointOfSaleFrame, ProductManagementFrame, ClientesFrame, CuentasCorrientesFrame,
  CuentasPagarFrame, NuevaCompraFrame, ControlCajaPanel, CierreCajaDialog, AperturaCajaDialog, MovimientosStockFrame,
  LogsActividadFrame, ReporteStockFrame, HistorialComprasFrame, ExportacionFrame, PriceUpdateFrame, ConfiguracionFrame,
  UsuariosFrame, ProveedoresFrame, CategoriasFrame, MainWindow, BloqueoInactividad, los diálogos de alta/edición, ...
.env.example: db.pool.connectionTimeout=3000  db.connectTimeout=5000  db.socketTimeout=30000
```

**Problema:**
- Las consultas corren en el mismo hilo que dibuja la ventana. Mientras una tarda, la ventana no
  responde.
- `TareaEnSegundoPlano` resuelve exactamente esto, pero lo usan 4 pantallas de 40.

**Riesgo:**
- Con la base local sana el efecto no se nota: son milisegundos.
- Con la base lenta o caída, cada consulta puede congelar la ventana hasta 3 s (pool) o 5 s
  (conexión).
- Con años de datos, también se congelan los listados sin paginar. Eso se mide en la Fase 5.
- PROGRESO.md registra una mitigación previa para COBRAR ("de 8–10 s a 0,01 s"), pero no se
  extendió al resto.

**Acción:** priorizar las pantallas que listan mucho (Productos, Clientes, Movimientos de stock,
Logs, Cuentas a Pagar) y pasarlas a `TareaEnSegundoPlano`, que ya existe. No crear otra herramienta.

### F2-04 — El backup manual puede dejar el cursor de espera para siempre y no evita el doble clic

| Campo | Contenido |
|---|---|
| **ID** | F2-04 |
| **Archivo** | `ui/ConfiguracionFrame.java:347-364` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO en el código. El disparador (una RuntimeException dentro de `ejecutarBackup`) es PROBABLE: no se reprodujo. |
| **Alcance** | SIMPLE |

**Evidencia:**
```
347  new Thread(() -> {
348      try { File resultado = backupService.ejecutarBackup(carpeta, usuarioActual); ... invokeLater(... setCursor(default) ...)
354      } catch (BackupService.BackupException ex) { ... }
359      } catch (SinPermisoException ex) { ... }
     }, "backup-manual").start();
→ no hay catch de RuntimeException/Error ni finally que restaure el cursor; no hay marca de "backup en curso".
```

**Problema:**
- Si `ejecutarBackup` lanza otra excepción no prevista, el hilo muere sin avisar. Por ejemplo, una
  `RuntimeException` de Hibernate al leer la configuración o del `ProcessBuilder`.
- En ese caso la ventana queda con el cursor de espera y sin mensaje.
- Un segundo clic arranca otro `mysqldump` en paralelo.

**Riesgo:** el usuario cree que el respaldo sigue en curso, o que se hizo, cuando falló.

**Acción:**
- restaurar el cursor y avisar ante cualquier excepción;
- ignorar el segundo clic mientras hay uno en curso. Es el mismo patrón de `TareaEnSegundoPlano`,
  que se puede reutilizar.

### F2-05 — Tipos de movimiento de caja escritos como texto en `Theme`

| Campo | Contenido |
|---|---|
| **ID** | F2-05 |
| **Archivo** | `ui/soporte/Theme.java:572-580` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:**
```
572  case "VENTA_EFECTIVO":   573 case "INGRESO":   575 case "EGRESO":   576 case "RETIRO":
577  case "PAGO_PROVEEDOR":   579 case "APERTURA":  580 case "CIERRE":
constants/TipoMovimientoCaja.java define esos mismos valores como constantes.
$ grep -rnE '"(ABIERTO|ANULADA|...)"' src/main/java | grep -v constants/   → ver la lista en la sección de método
```

**Problema:** el color de cada tipo de movimiento depende de que el texto coincida a mano con la
constante. Si se renombra o se agrega un tipo, el `switch` no falla: cae en el color por defecto
sin avisar.

**Riesgo:** bajo. Un movimiento nuevo se vería con el color equivocado. No afecta datos.

**Acción:** usar `TipoMovimientoCaja.X` en los `case`. Java lo permite porque son constantes de
compilación.

**Otros literales revisados, que no son hallazgo:**
- `Theme.java:596-606` (`textoDeEstado`): reconoce palabras de varias tablas a propósito.
- `ExportacionFrame.java:249` ("ACTIVA"/"INACTIVA"): es texto de exportación, no compara estados.
- `CargarDatosDemo.java:289`: es una herramienta.

### F2-06 — Dos convenciones para el "hasta" de los rangos de fechas

| Campo | Contenido |
|---|---|
| **ID** | F2-06 |
| **Archivos** | ver la evidencia |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA |

**Evidencia:**
```
Convención A — "< hasta + 1 día" (incluye todo el último día):
  dao/VentaDAO.java:117-121, service/AuditoriaService.java:103 + dao/AuditoriaDAO.java:94, dao/ReporteDAO.java:87-88
Convención B — "BETWEEN desde AND hasta 23:59:59":
  service/CajaService.java:336, ui/HistorialComprasFrame.java:307, ui/MovimientosStockFrame.java:226
schema.sql: fecha_venta, fecha_movimiento, fecha_apertura → `timestamp` sin fracciones de segundo
H2 (tests): TIMESTAMP con fracciones (hbm2ddl=create)
```

**Problema:**
- En MySQL las dos convenciones dan el mismo resultado: las columnas `timestamp` guardan segundos
  enteros, así que no excluyen el último día. **No es un bug activo.**
- En H2, que guarda fracciones, una fila de las 23:59:59.5 queda afuera con la convención B.
- La misma regla está escrita de dos maneras.

**Riesgo:** un test que dependa de ese borde puede comportarse distinto en H2 y en MySQL. Esto se
retoma en la afirmación g de la Fase 7.

**Acción:** unificar en la convención A (`>= desde AND < hasta+1`), que no depende de la precisión
de la columna.

---

## Sospechas (con la verificación mínima)

| ID | Sospecha | Evidencia | Verificación que la confirma o descarta |
|---|---|---|---|
| S2-01 | Columnas de dinero o stock que la base admite NULL pueden dar NPE si una fila se cargó fuera de la aplicación (phpMyAdmin, importación). | `schema.sql:262-263` (`limite_credito`, `saldo_deuda` sin NOT NULL), `:321` (`stock_actual`), `:117` (`monto_apertura`). `CuentaCorrienteService.aplicarMovimiento` hace `saldoAnterior.add(monto)` sin chequear null. | En la base real: `SELECT COUNT(*) FROM cuentas_corrientes WHERE saldo_deuda IS NULL OR limite_credito IS NULL; SELECT COUNT(*) FROM productos WHERE stock_actual IS NULL; SELECT COUNT(*) FROM caja_turnos WHERE monto_apertura IS NULL;`. **Resultado en la base real (Sofia, 2026-11-12, phpMyAdmin):** `cuentas_corrientes` 0 y `productos.stock_actual` 0. **Descartada para los datos actuales.** El riesgo queda solo para datos cargados a mano a futuro. |
| S2-02 | Un producto borrado mientras está en el carrito daría NPE en `VentaService.java:537` (`em.find` sin chequear null). | `em.find(Producto.class, ...)` seguido de `.isActivo()`. | **Descartada en la práctica.** `ProductoBorradoEnCarrito` contra MariaDB terminó en `IllegalArgumentException: Producto no encontrado: 44`, de la validación previa. El NPE solo ocurriría si se borra entre esa validación y la transacción (milisegundos, con un solo cajero). El mensaje que se ve igual cae en F2-01 ("Error crítico: Producto no encontrado: 44"). |
| S2-03 | `procesarVentaCompleta` vuelve a leer el turno en `VentaService.java:389`. Si la caja se cerró entre la validación y esa línea, `turnoActual.getId()` daría NPE. | `:389-394`, sin chequear null (la validación de `:156-159` sí chequea). | Misma ventana de milisegundos que S2-02. Después de esa línea, `bloquearTurnoAbierto` ya da un mensaje claro. Para cerrarla: reproducir cerrando la caja desde otra ventana durante el cobro (difícil de forzar a mano). |

---

## Categorías sin hallazgos (qué se buscó)

**Operaciones que escriben en varias tablas.** Sin hallazgos: todas usan una sola transacción.
- **Qué se hizo:** se trazó, en cada operación, dónde se abre (`begin`) y dónde se confirma
  (`commit`) la transacción.

| Operación | Ubicación | Qué incluye la transacción |
|---|---|---|
| Venta | `VentaService.guardarEnTransaccion` (`:419-470`) | cabecera, renglones, stock, movimientos de stock, pagos, caja, fiado y cobro de deuda vieja |
| Anulación | `VentaService.anularVenta` (`:819-845`) | todo junto |
| Devolución | `VentaService.devolverItem` (`:1009-1049`) | todo junto |
| Cierre de caja | `CajaService.cerrarCaja` (`:194-243`) | turno y movimiento de cierre |
| Apertura | `CajaService.abrirCaja` (`:119-147`) | una sola transacción |
| Compra | `CompraService.registrarCompra` (`:435-455`) y `cancelarCompra` (`:203-231`) | una sola transacción cada una |
| Pagos a proveedores | `CuentaPagarService.registrarPago` (`:115-163`) y `anularPago` (`:185-224`) | una sola transacción cada una |
| Cobro de deuda | `CuentaCorrienteService.registrarPagoDeuda` (`:135-174`) | una sola transacción |
| Alta de cliente con su cuenta corriente | `ClienteDAO.save` (`:86-100`) | una sola transacción |
| Producto con su movimiento de stock | `ProductoService.guardar` (`:374-400`) | una sola transacción |

- **Lo único que queda afuera de la transacción es la auditoría.** Se escribe después del commit,
  en otra transacción, y si falla solo queda en el log (`AuditoriaService.java:144` y `:187`). Es
  una decisión de diseño documentada; se evalúa en la Fase 3 (auditoría que falla en silencio).

**Ciclo de vida del EntityManager.** Sin hallazgos.
- **Qué se hizo:** se contaron los `getEntityManager()` contra los `em.close()` por archivo, y
  coinciden en todos los services y DAOs.
  - `BaseDeDatos.leer` y `enTransaccion`, `:40-71`, cierran en `finally` y hacen rollback si la
    transacción sigue activa.
  - `cerrarCaja` además hace rollback en el `finally` (`:241`).
- **Uso entre hilos:** ningún EntityManager se comparte. Cada operación abre el suyo.

**`getSingleResult` y `get(0)`.** Sin hallazgos.
- **Qué se hizo:** se revisaron los 27 `getSingleResult()` (`grep`).
  - Son `COUNT`, que nunca devuelve vacío, o `SUM`/`MIN` con null controlado.
    - **SUM:** `CajaMovimientoDAO:41`, `CcMovimientoDAO:44`.
    - **MIN:** `CajaTurnoDAO:65`, que documenta que puede ser null.
  - El único que puede no encontrar fila, `VentaService:674`, tiene `catch NoResultException`
    (`:698`).
- **`.get(0)`:** todos están precedidos por `isEmpty()` o `size()==1`.

**`findById` en las pantallas.** Sin hallazgos: los 8 usos en `ui/` chequean null en las 3 líneas
siguientes.

**BigDecimal.** Sin hallazgos.
- **Qué se buscó:**
  - `new BigDecimal(double)` y `valueOf(double)`: un solo caso, en `CargarDatosDemo:489`, que es
    una herramienta;
  - BigDecimal comparado con `==` o con `equals`: 0 casos;
  - `divide` sin escala: solo `/100`, que siempre da exacto (`VentaDetalle:85`,
    `ProductoService:593`).
- **Redondeo:** 11 `HALF_UP`. Los 3 `DOWN` están solo en `CargarDatosDemo`.
- **Dinero con `double`:** solo para mostrar (`ReportesFrame.promedio`, `Formato.moneda(double)`).

**`java.util.Date` / `Calendar` / `SimpleDateFormat`.** Sin hallazgos.
- `java.util.Date` solo aparece en las pantallas, para los `JSpinner` de fecha, porque el modelo de
  Swing lo exige. Se convierte con `Theme.spinnerDate`.
- `Calendar` y `SimpleDateFormat`: 0 usos.
- `java.sql.Date` solo en `ReporteDAO:87-88`, como parámetro de una consulta nativa.

**LazyInitializationException.** Sin hallazgos.
- **Qué se revisó:** las 18 relaciones LAZY (`grep FetchType`).
- **Resultado:** las que leen las pantallas después de cerrar el EntityManager se cargan con
  `JOIN FETCH`:
  - `CcMovimientoDAO:55-59` (cuenta, cliente, venta, usuario);
  - `CompraPagoDAO:41-42` (usuario);
  - `CajaMovimientoDAO:48-49` (usuario);
  - `VentaService:664-672` (usuario, cliente, detalles, producto).

**Actualizar Swing desde otro hilo.** Sin hallazgos.
- **Qué se buscó:** hilos propios (`new Thread`, `Executors`, `java.util.Timer`). Hay 1:
  `ConfiguracionFrame:347`, y vuelve al EDT con `invokeLater`; su otro problema está en F2-04.
- `TareaEnSegundoPlano` y el `SwingWorker` del login tocan componentes solo en `done()`/`mostrar`.

**Services que devuelven null.** Sin hallazgos. Hay 2 `return null` y los dos son contrato
documentado:
- `VentaService.descuentoMaximoPermitido`, `:118`, donde null significa "sin tope". Quien lo llama
  lo chequea (`PointOfSaleFrame:492`).
- `construirTextoTicket`, `:631-637`, donde null significa "no se pudo armar el ticket".

## Lo que no se pudo verificar

- El estado de los datos en la base real de Sofia: los NULL de S2-01.
- El congelamiento real de cada pantalla con la base caída (F2-03). No se midió.

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| F2-01 | MEDIA | CONFIRMADO | SIMPLE | El POS muestra las reglas de negocio como "Error crítico" y las registra como ERROR |
| F2-02 | MEDIA | CONFIRMADO | SIMPLE | El descuento fijo en pesos queda inválido al quitar productos (decisión pendiente) |
| F2-03 | MEDIA | CONFIRMADO/PROBABLE | COMPLEJA | 36 clases de pantalla consultan la base en el EDT |
| F2-04 | BAJA | CONFIRMADO/PROBABLE | SIMPLE | Backup manual: cursor colgado ante errores inesperados y sin control de doble clic |
| F2-05 | BAJA | CONFIRMADO | SIMPLE | Tipos de movimiento de caja como texto en `Theme` |
| F2-06 | BAJA | CONFIRMADO | MEDIA | Dos convenciones de "hasta" (sin bug en MySQL) |

**Totales:** 3 MEDIA y 3 BAJA. No hay CRÍTICA ni ALTA. Quedan 3 sospechas, una de ellas
descartada en la práctica.

---

## Estado después de la tanda 268

| ID | Estado |
|---|---|
| F2-01 | **Corregido (tanda 268).** `VentaPresenter.finalizarVenta` trata `IllegalArgumentException` igual que `IllegalStateException`: muestra el mensaje del service tal cual, no lo registra como `ERROR` y el carrito queda para corregirlo. Es el mismo criterio de `UiErrores.esReglaDeNegocio`. Test nuevo `VentaPresenterReglasTest` (2): con el código anterior falla con `but was:<[Error crítico: El descuento no puede superar el subtotal de la venta.]>`. |
