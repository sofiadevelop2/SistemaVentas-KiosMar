# Diagnóstico KiosMar, ronda 2 — Fase 7: consolidación

Fecha: 2026-11-15. Rama: `soso/tanda-293`. La suite tiene 387 tests y está en verde.

Esta fase junta los hallazgos de las fases R2-1 a R2-6 (la R2-5 quedó pospuesta). No agrega
hallazgos nuevos ni modifica código.

## 1. Números

| | Total | CRÍTICA | ALTA | MEDIA | BAJA |
|---|---:|---:|---:|---:|---:|
| Hallazgos de la ronda 2 | 16 | 0 | 0 | 6 | 10 |
| Requieren una decisión de Sofia | 3 | — | — | 3 | — |
| Se resuelven sin código (en Configuración) | 1 | — | — | — | 1 |
| Conviene no tocar | 2 | — | — | — | 2 |

**Lo que confirmó esta ronda, con evidencia:**
- **R2-1:** después de un mes de operaciones mezcladas, las 32 comprobaciones de coherencia entre
  stock, ventas, fiado, compras y caja dan 0.
- **R2-3:** la plata cierra al centavo en descuentos, devoluciones parciales, pagos mixtos, pagos a
  proveedor y reportes.
- **R2-6:** ninguna operación que escribe en la base deja de registrarse en Logs.
- **R2-2:** cada rol ve solo las pantallas que le corresponden, y ningún camino saltea el service.

## 2. Tabla de consolidación

| ID | Sev. | Alcance | Qué | Fase | Recomendación |
|---|---|---|---|---|---|
| R2-04 | MEDIA | SIMPLE | El vendedor devuelve completa cualquier venta vieja y saca el efectivo | R2-2 | **Decisión:** solo del turno abierto |
| R2-11 | MEDIA | SIMPLE | Un producto vencido no se puede editar ni dar de baja | R2-4 | **Hacer** |
| R2-15 | MEDIA | MEDIA | Las ediciones no registran qué cambió (precio de antes y de ahora) | R2-6 | **Hacer**, empezando por Producto |
| R2-12 | MEDIA | SIMPLE | Se vende un producto vencido sin aviso | R2-4 | **Decisión:** avisar y preguntar |
| R2-05 | MEDIA | SIMPLE | Cobrar fiado: se puede en el punto de venta, pero no en la pantalla de Fiado | R2-2 | **Decisión:** que el vendedor cobre en los dos |
| R2-01 | MEDIA | SIMPLE | Un texto que distingue tipos de movimiento de fiado está repetido a mano en los reportes | R2-1 | **Hacer** la opción (a): una sola constante |
| R2-10 | BAJA | SIMPLE | Sin configurar, el vendedor puede dar hasta 99,99 % de descuento | R2-3 | **Configurar** el tope (sin código) y agregar un test |
| R2-13 | BAJA | SIMPLE | Producto y Exportación corrigen sin avisar el 31/02 al 28/02 | R2-4 | **Hacer** (usar `Fechas.leerFecha`) |
| R2-06 | BAJA | MEDIA | 5 botones a la vista que el rol no puede usar | R2-2 | **Hacer**, después de las decisiones |
| R2-07 | BAJA | SIMPLE | "Acceso denegado" y un Javadoc desactualizado al anular | R2-2 | **Hacer** junto con R2-06 |
| R2-16 | BAJA | SIMPLE | El bloqueo por intentos fallidos no queda en Logs | R2-6 | **Hacer** |
| R2-08 | BAJA | SIMPLE | La venta tolera un centavo de diferencia (latente: la pantalla no lo deja pasar) | R2-3 | **Hacer** |
| R2-02 | BAJA | SIMPLE | En el historial de fiado, una anulación figura como "PAGO" verde | R2-1 | **Hacer** (solo pantalla) |
| R2-03 | BAJA | SIMPLE | Importes negativos como "$-500,00" | R2-1 | **Hacer** |
| R2-09 | BAJA | SIMPLE | Categoría y producto pueden diferir unos centavos del total por día | R2-3 | **No tocar** el cálculo; a lo sumo una nota |
| R2-14 | BAJA | MEDIA | Las fechas con hora llegan hasta 2038 | R2-4 | **No tocar** (fuera de los 12 meses) |

## 3. Top 5

1. **R2-11 — Producto vencido trabado.** Es lo más simple que más molesta en el día a día: no deja
   sacar de la venta justo lo que está vencido. Es un cambio en `ProductoService`, con el mismo
   patrón que el stock negativo (tanda 253).
2. **R2-04 — Devoluciones viejas por el vendedor.** Es el único camino confirmado por el que un rol
   menor saca efectivo de la caja sin autorización. Con la opción (a), es la misma regla que ya
   tiene anular.
3. **R2-15 — Qué cambió en una edición.** Hace cumplir del todo la regla de Sofia ("se registra
   TODO"): hoy un cambio de precio no deja el precio anterior en ningún lado.
4. **R2-12 — Vender vencido sin aviso.** Un aviso en el punto de venta, usando `isVencido()`, que ya
   existe.
5. **R2-05 — Una sola regla para cobrar fiado.** Es una operación de caja de todos los días, y hoy
   depende de la pantalla.

**Antes que todo, y sin código:** configurar el tope de descuento en Configuración (R2-10).

## 4. Orden de ataque

Tandas de hasta 5 archivos de producción, cada una con su test y la suite en verde:

| Orden | Tanda | Hallazgos | Archivos (aprox.) | Por qué en este lugar |
|---|---|---|---|---|
| 0 | — | R2-10 (configurar) | ninguno | Sofia lo hace en Configuración. |
| 1 | Producto y fechas | R2-11, R2-13 | `ProductoService`, `ProductoEditFrame`, `ExportacionFrame` | Lo más simple y lo más visible. |
| 2 | Reglas de plata por rol | R2-04, R2-05 | `VentaService`, `CuentaCorrienteService` (+ test) | Necesita las decisiones; cambia qué botones quedan. |
| 3 | Aviso de vencido | R2-12 | `PointOfSaleFrame` o `VentaPresenter` | Necesita la decisión. |
| 4 | Ediciones con "antes → ahora" | R2-15 | `ProductoService` (+ Cliente, Proveedor y Categoría si se quiere) | Es la más larga; conviene sola. |
| 5 | Botones según el permiso | R2-06, R2-07 | 5 pantallas | Va después de la 2, porque las decisiones cambian qué ve el Vendedor. |
| 6 | Sueltos | R2-01, R2-02, R2-03, R2-08, R2-16, test de R2-10 | `ReporteDAO`, `TipoMovimientoCC`, `CuentasCorrientesFrame`, `Formato`, `Venta`, `UsuarioService` | Una o dos líneas cada uno; se pueden repartir en dos tandas. |

## 5. Lo que no conviene tocar

| Qué | Por qué |
|---|---|
| **R2-09:** repartir el descuento sin perder centavos | Sumaría un método de reparto (mayor resto) para algo cosmético. Con una nota alcanza. |
| **R2-14:** pasar las fechas a `DATETIME` | Toca 12 columnas con datos, para un problema de 2038. Se retoma más adelante. |
| **R2-01 (b):** tipos propios para cada movimiento de fiado | Reclasifica datos guardados y cambia 4 consultas. La (a) elimina el riesgo con una línea. |

## 6. Decisiones pendientes de Sofia

| ID | Pregunta | Recomendación |
|---|---|---|
| R2-04 | ¿Hasta dónde puede devolver un vendedor? | Solo ventas del **turno abierto**; las más viejas, el Encargado. |
| R2-05 | ¿El vendedor puede cobrar deuda de fiado? | **Sí, en los dos lugares** (punto de venta y Fiado). Fijar el límite de crédito queda para el Encargado. |
| R2-12 | ¿Qué pasa al vender un producto vencido? | **Avisar y preguntar** ("venció el 14/11, ¿venderlo igual?"). |

## 7. Cierre de la ronda 2

La segunda ronda miró el sistema desde ángulos que la primera no cubrió: el conjunto de los datos,
los roles, los centavos, las fechas y la completitud de Logs.
- **No encontró nada crítico ni de severidad alta.**
- **Los datos, la plata y Logs cierran.**
- Lo que queda son **reglas de negocio por definir** en los bordes (qué puede hacer cada rol, qué
  pasa con lo vencido) y **detalle en Logs**.

## Decisiones de Sofia (2026-11-16)

Sofia aceptó las tres recomendaciones ("de acuerdo"):
- **R2-04:** el vendedor devuelve solo ventas del turno abierto.
- **R2-05:** el vendedor cobra fiado en los dos lugares, y el límite de crédito lo fija el Encargado.
- **R2-12:** al vender un producto vencido, avisar y preguntar.

## Avance del orden de ataque

| Orden | Estado |
|---|---|
| 1 — R2-11, R2-13 | **Hecho (tanda 295).** `ProductoService` rechaza una fecha de vencimiento pasada solo si se carga o se cambia: un producto vencido se puede editar y dar de baja (test nuevo, que falla con el código anterior; probado en vivo en `diag_r2`). `ProductoEditFrame` y `ExportacionFrame` usan `Fechas.leerFecha`: 31/02 se rechaza con un mensaje claro y "1/3/2027" se acepta (test en `FechasTest`). Suite de 387 a 389. |
| 2 — R2-04, R2-05 | **Hecho (tanda 296).** `VentaService.devolverItem`: devolver una venta de un turno cerrado exige `VENTAS_ANULAR` (Encargado y Administrador); el Vendedor devuelve solo ventas del turno abierto. Cobrar deuda de fiado exige `CAJA_MOVIMIENTOS` tanto en `CuentaCorrienteService.registrarPagoDeuda` como en el punto de venta (deuda vieja con una venta); el límite de crédito sigue con `CUENTAS_CORRIENTES_GESTION`. 2 tests nuevos en `VentaServiceDevolucionTest`, que fallan con el código anterior. En vivo (`diag_r2`, como `lucia`): la devolución de una venta de un turno cerrado se rechaza y la caja no cambia; el cobro de fiado desde la pantalla de Fiado se acepta y el límite se sigue rechazando. Suite de 389 a 391. |
| 3 — R2-12 | **Hecho (tanda 297).** `VentaPresenter.agregarProductoSeleccionado`: si el producto está vencido, antes de que entre al carrito pregunta "«Yogur» venció el 14/11/2026. ¿Venderlo igual?". Con "No" no entra. Se pregunta una vez por producto, no en cada unidad. Usa `VentaView.confirmarAccion`, que ya existía, así que el presenter sigue sin Swing. Test nuevo `VentaPresenterVencidoTest` (3), que con el código anterior falla en 2. Suite de 391 a 394. |
| 5 (parte 1) — R2-06, R2-07 | **Hecho (tanda 298).** Fiado: "Configurar Límite" solo con `CUENTAS_CORRIENTES_GESTION`, y "Registrar Pago" con `CAJA_MOVIMIENTOS`. Historial de Ventas: "Anular" solo con `VENTAS_ANULAR`; los avisos "Acceso denegado" se cambiaron por el motivo, y se corrigió el Javadoc que decía que la pantalla auditaba. Detalle de Venta: en una venta de un turno cerrado, Devolver queda deshabilitado para quien no puede anular, con el aviso "la devuelve el encargado". `VentaDAO.findByFecha` trae el turno (`JOIN FETCH`) para poder mirarlo. Verificado con las pantallas reales como `lucia` y `carla`. Faltan el punto de venta, Productos e Historial de Compras (tanda 299). |
| 5 (parte 2) — R2-06 completo | **Hecho (tanda 299).** El botón "Nuevo producto" del punto de venta (alta rápida) aparece solo con `PRODUCTOS_GESTION`; "Actualización Masiva" en Productos solo con `PRODUCTOS_PRECIOS`; "Anular Compra" solo con `COMPRAS_ANULAR`. Verificado con las pantallas reales: Vendedor sin "Nuevo producto"; Encargado sin "Actualización Masiva" ni "Anular Compra"; Administrador con todo. Con esto, ninguno de los 5 botones de R2-06 queda a la vista de un rol que no lo puede usar. |
| 4 — R2-15 (Producto) | **Hecho (tanda 300).** Al editar un producto, Logs dice qué cambió y de cuánto a cuánto, solo con los campos que cambiaron: "Producto: Agua saborizada Levité 1,5 L \| Precio venta: $2.400,00 → $2.500,00". Si no cambió nada, dice "sin cambios". Los campos son nombre, código, precio de venta, costo, categoría, proveedor, stock, stock mínimo, vencimiento y activo. El ayudante general `AuditoriaService.describirCambios` queda listo para usarlo en Cliente, Proveedor, Categoría y Usuario. Tests nuevos: `AuditoriaCambiosTest` (2) y uno en `ProductoServiceEdicionTest`. Verificado en vivo en `diag_r2`. Suite de 394 a 397. |

## Consulta de Sofia: ¿lo desactivado deja de aparecer para usarse en todos lados? (tanda 301)

Verificado en vivo sobre `diag_r2` (`/home/user/capturas/t301/Inactivos.java`), desactivando un
producto, un cliente, una categoría, un proveedor y un usuario:

| Camino | Resultado |
|---|---|
| Producto inactivo en el buscador del punto de venta y de Compras | No aparece ✓ |
| Vender el producto inactivo (aunque llegue por otro lado) | El service lo rechaza ✓ |
| Cliente inactivo en el buscador de clientes del punto de venta | No aparece ✓ |
| Venderle al cliente inactivo | El service lo rechaza ✓ |
| Categoría inactiva en el combo de Producto y del alta rápida | No aparece ✓ |
| Proveedor inactivo en el combo de Nueva Compra, Producto y alta rápida | No aparece ✓ (y el service rechaza la compra) |
| Usuario inactivo al iniciar sesión | No entra ✓ |
| **Categoría y proveedor inactivos en el filtro de Actualización Masiva** | **Aparecían.** Corregido en la tanda 301: `PriceUpdateFrame` usa `findActivas` y `findActivos`. Verificado en la pantalla real. |

Los listados de administración (Productos, Categorías, Proveedores y Clientes con "Mostrar
inactivos") y los reportes muestran lo inactivo **a propósito**: sirven para consultar la
historia o para reactivar, no para usarlo en una operación.

| 4 — R2-15 (resto) | **Hecho (tanda 302).** Cliente, Proveedor, Categoría y Usuario también registran "antes → ahora" al editar, con `AuditoriaService.detalleConCambios` (por ejemplo "Teléfono: 376 400-1111 → 376 400-2222", "Email: (vacío) → ventas@logs.com"). La contraseña de un usuario nunca aparece. Test nuevo `AuditoriaEdicionesTest` (4), que con el código anterior falla. Suite de 397 a 401. R2-15 queda completo. |
| 6 (parte 1) — R2-01, R2-02 | **Hecho (tanda 303).** Los comienzos de descripción que distinguen los tipos de PAGO del fiado (`DESC_COBRO_DEUDA_PREVIA`, `DESC_ANULACION`, `DESC_DEVOLUCION`) están en `TipoMovimientoCC`, y los usan `VentaService` y `ReporteDAO`; ya no hay textos repetidos a mano. El historial de Fiado muestra cada movimiento como "Deuda", "Cobro", "Anulación" o "Devolución" (`TipoMovimientoCC.paraMostrar`); las reversas van en el color normal y el filtro Tipo las separa de los cobros. Test nuevo `TipoMovimientoCCTest`. Los reportes por día y por vendedor siguen coincidiendo con el SQL a mano en `diag_r2` ($4.713.295,00). Suite de 401 a 402. |
| 6 (parte 2) — R2-03, R2-08, R2-16, test de R2-10 | **Hecho (tanda 304).** `Formato.moneda` pone el signo adelante ("-$500,00"); `DetalleTurnoDialog` reconoce en las notas de caja los dos formatos (los turnos viejos tienen "$-500,00"). `Venta.esPagada` exige el pago exacto, igual que el punto de venta y Cuentas a Pagar. El bloqueo por contraseñas incorrectas queda en Logs (`CUENTA_BLOQUEADA`, una fila por bloqueo). Test del tope de descuento en `VentaServiceTest` (10 % pasa, 20 % se rechaza, el administrador no tiene tope; al final vuelve a 100 %). Tests nuevos: `FormatoTest` (+1), `VentaPagadaTest` (2), `UsuarioServiceLoginTest` (+1) y `VentaServiceTest` (+1); los de formato, venta y login fallan con el código anterior. Suite de 402 a 407. **Con esto queda hecho todo el orden de ataque de la ronda 2.** |
| R2-03 (cierre) | **Hecho (tanda 305).** El aviso de Cierre de Caja y el registro `CERRAR_CAJA` de Logs usan `Formato.moneda` para la diferencia (y para el esperado y lo contado): un faltante se ve "-$500,00". Los demás textos que arman "$" + número a mano llevan siempre importes positivos, que se ven igual. |
