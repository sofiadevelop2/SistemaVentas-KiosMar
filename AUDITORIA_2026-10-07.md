# KiosMar — Auditoría de seguridad, calidad, privacidad y accesibilidad

Fecha: 2026-10-07 · Alcance: `src/main` completo (117 archivos Java), `database/`, `pom.xml`.
Método: lectura de código + búsquedas dirigidas + **sondeo en ejecución real** contra la base H2 de test
(un test temporal, ya borrado; la suite sigue en 97/97 verde). Nada de producción se modificó.

> Esto es una revisión técnica, no asesoramiento legal. Los puntos legales (sección 3) hay que
> confirmarlos con el contador y/o un abogado.

**Leyenda de estado:** ✅ verificado en ejecución · 🔎 verificado leyendo el código · ⚠️ no verificado / pendiente

---

## 1. Lo que está bien (verificado)

| Tema | Resultado |
|---|---|
| Inyección SQL | ✅ Sondeo con `' OR '1'='1`, `x%' OR 1=1 --` y login `adm' OR '1'='1`: 0 filas / rechazado. 🔎 Todo es parametrizado; las únicas concatenaciones son constantes (`EstadoVenta.ANULADA`) y nombres de tabla de arrays fijos (`UsuarioDAO.tieneHistorial`, `ProductoDAO.tieneHistorial`). |
| Puertas ocultas | 🔎 Sin backdoors, sin usuarios/claves fijas en el código, sin atajos ocultos, sin flags que salteen el login. Solo hay 2 `main()`: `LoginFrame` y `SetupAdminInicial` (intencional). |
| Red saliente / analíticas | 🔎 Cero `URL`, `Socket`, `HttpClient`: la app no manda nada a internet. No hay telemetría. |
| Contraseñas | 🔎 BCrypt únicamente (sin fallback a texto plano), bloqueo a los 5 intentos (15 min, persistido en BD), cambio forzado en primer ingreso, admin inicial con clave temporal que se muestra una sola vez. |
| Autorización | 🔎 En la capa de servicio (con el arreglo de hoy, también historiales de Ventas/Caja/Compras). `hasPermission` devuelve `false` ante null o error (falla cerrado). |
| Secretos | 🔎 Credenciales de BD en `~/.kiosco-sistema/.env`, fuera del `.jar` y en `.gitignore`. `useSSL=true` por defecto. |
| Logs | 🔎 `show_sql=false`; no encontré contraseñas/hashes/DNI en llamadas a logger. |
| Datos de prueba | 🔎 `seed.sql` separado del `schema.sql`, con aviso de no correrlo en producción. |

---

## 2. Hallazgos de código (ordenados por prioridad)

### H1 · El service acepta ventas incoherentes — Media (defensa en profundidad) ✅ **CORREGIDO 2026-10-07**
Con `VentaService.procesarVentaCompleta`, usando un VENDEDOR:
- **Cantidad negativa** en un renglón: aceptada. Stock del producto subió de 10 a 13 y el total bajó.
- **Pago insuficiente** ($10 pagados de $1000): aceptada y registrada.
- **Venta sin ningún pago**: aceptada, descontó stock.

Hoy **no se puede provocar desde la pantalla** (el presenter exige `esPagada()` y una cantidad ≤ 0 quita el
ítem), pero el principio del propio README es "autorización/validación en el service, no solo en la UI".
**Arreglo sugerido:** en `validarPrevioATransaccion`, rechazar `cantidad <= 0`, precio ≤ 0, y exigir
`totalPagado == totalFinal` (o cubierto por cuenta corriente). Esfuerzo: chico, con 3-4 tests.

### H2 · `Roles.esAdministrador` usa `contains("ADMIN")` — Media ✅ **CORREGIDO 2026-10-07**
Un rol llamado **"ADMINISTRATIVO"** (nombre muy plausible) con permisos de Vendedor vendió 5 unidades con
stock 1 y dejó el stock en −4: se lo trató como administrador. `Usuario.isAdmin()` tiene el mismo patrón
(sin callers hoy).
**Arreglo sugerido:** comparar por igualdad exacta con `ADMINISTRADOR`. Esfuerzo: mínimo.

### H3 · Importes sin validar en el service — Baja/Media ✅ **CORREGIDO 2026-10-07** (solo `CajaService`; falta revisar otros servicios con importes)
`CajaService.abrirCaja`: acepta **−5**, redondea `0.001` a `0.00` en silencio, acepta `1E+9` (el techo de
$999.999 con confirmación existe solo en el diálogo). Valores gigantes (`1E+400`, `1E+15`) terminan en un error
técnico de Hibernate mostrado al usuario (`detalle(e)` en `UiErrores`).
**Arreglo sugerido:** validar rango y escala en el service; mensaje claro.

### H4 · Exportaciones CSV — Media/Baja 🔎 **CORREGIDO 2026-10-07** (nuevo `CsvUtil` compartido)
- **Inyección de fórmulas**: los 3 exportadores (`ReportesFrame`, `ExportacionFrame`, `ReporteStockFrame`)
  escapan comillas/comas pero no neutralizan celdas que empiecen con `=`, `+`, `-`, `@`. Un cliente o producto
  llamado `=HYPERLINK(...)` se ejecuta al abrir el CSV en Excel.
- **Codificación**: `ReporteStockFrame` usa `FileWriter` (charset de la plataforma); los otros dos escriben
  UTF-8 **sin BOM**, y Excel suele mostrar mal las tildes al abrir con doble clic. ⚠️ Confirmar en la PC del cliente.

### H5 · Descuentos sin tope ni permiso — Media (control interno) ✅ **CORREGIDO 2026-10-09** (tope configurable por el admin en Configuración → VENTAS; el admin no tiene tope)
Un VENDEDOR vendió con **99 % de descuento** sin ninguna restricción. No hay permiso `DESCUENTOS` ni tope.
Es una decisión de negocio, no un bug: conviene definir con el cliente un tope por rol y auditar descuentos.

### H6 · Autenticación — Baja 🔎 **CORREGIDO 2026-10-09** (política 8–72, costo 12 con rehash, respuestas uniformes + tiempo parejo, reseteo de emergencia). No se tocó: el bloqueo de 5 intentos sigue permitiendo bloquear a alguien 15 minutos.
- Contraseña: mínimo 4, **máximo 20**, sin complejidad (BCrypt admite 72 bytes; el tope de 20 impide frases largas).
- Mensajes distintos ("usuario inactivo", "cuenta bloqueada", "debe restablecerse") confirman que el usuario existe.
- Usuario inexistente responde sin calcular BCrypt (diferencia de tiempo medible).
- `jbcrypt 0.4` con costo 10 por defecto (subir a 12 es barato).
- El bloqueo por 5 intentos permite que cualquiera bloquee al admin 15 minutos (trade-off conocido).

### H7 · Sin bloqueo por inactividad — Baja/Media 🔎 **CORREGIDO 2026-10-09** (pantalla de bloqueo tras N minutos, configurable; default 15)
No hay timeout de sesión: en un mostrador compartido la sesión queda abierta con permisos del usuario anterior.

### H8 · Usuario de BD `'kiosmar_app'@'%'` — Baja 🔎 **CORREGIDO 2026-10-09** (migración con 'localhost'; probada en MySQL real)
La migración lo crea accesible desde cualquier host. Si MySQL escucha en red, limitarlo a `'localhost'` o a la IP
de la PC de caja.

### H9 · Backups y datos en reposo — Baja ⚠️ **PARCIAL 2026-10-09**: permisos restringidos en credenciales y copias (probado en Linux; rama Windows sin probar). Sigue pendiente decidir cifrado de disco (BitLocker) con el cliente.
Los respaldos `.sql` contienen DNI, teléfonos y mails sin cifrar, y `backup_credenciales.cnf` guarda la clave de
BD en texto plano en la carpeta de destino (necesario para la tarea programada; está documentado). Definir una
carpeta con permisos restringidos y, idealmente, disco cifrado (BitLocker).

### H10 · Dependencias — ⚠️ no verificado
`dependency-check` no se corrió de punta a punta (falta `NVD_API_KEY`). Versiones a simple vista razonables
(Hibernate 5.6.15, mysql-connector-j 8.4.0, Hikari 5.1.0, logback 1.5.38, FlatLaf 3.5.4).

---

## 3. Privacidad, legal y copyright

> Marco de referencia (Argentina), a confirmar con profesional: Ley 25.326 de Protección de Datos Personales
> (AAIP, Registro Nacional de Bases de Datos), Ley 24.240 de Defensa del Consumidor, normativa de ARCA
> (ex-AFIP) sobre comprobantes.

| # | Hallazgo | Estado |
|---|---|---|
| L1 | **No hay `LICENSE`/EULA, ni términos y condiciones, ni avisos de copyright** en el código, ni pantalla "Acerca de" con versión y titular. | 🔎 |
| L2 | **Licencias de terceros sin inventario** (`NOTICE`). Punto a revisar: `mysql-connector-j` es **GPLv2 con excepción FOSS**; entregarlo dentro de un sistema cerrado puede requerir licencia comercial de Oracle o cambiar a un conector con licencia LGPL (p. ej. MariaDB Connector/J, a probar contra MySQL 8). Hibernate (LGPL), Hikari/FlatLaf (Apache 2), slf4j (MIT), jbcrypt (ISC) no deberían tener problema. | ⚠️ confirmar |
| L3 | **Datos personales de clientes** (nombre, DNI, teléfono, mail, dirección): el único campo obligatorio es el nombre (**datos mínimos: bien**). Falta: aviso/política de privacidad, texto de consentimiento en el alta de cliente, y plan de retención. Hay borrado físico (`CLIENTES_ELIMINAR`), o sea el derecho de supresión es viable. El responsable de la base es el comercio (tu cliente): verificar su inscripción en el RNBD. | 🔎 |
| L4 | **El ticket no tiene CUIT, razón social, condición ante IVA ni leyenda "documento no válido como factura"**, ni política de cambios. El pie es configurable (`ticket_pie`). Si el kiosco debe emitir comprobantes fiscales, este ticket no lo es: consultar al contador. | 🔎 |
| L5 | **Política de devolución**: el sistema soporta devoluciones (`devolverItem`) pero no hay política escrita. Definirla con el cliente y ponerla en el ticket. | 🔎 |
| L6 | Cookies / analíticas / reseñas: **no aplican** (no hay web, ni tráfico saliente, ni reseñas). | ✅ |

---

## 4. Accesibilidad de la interfaz

| # | Hallazgo | Estado |
|---|---|---|
| A1 | ✅ **CORREGIDO 2026-10-07 en Login, Cliente, Cambio de contraseña** (`setLabelFor`, nombre accesible, mnemónicos Alt+tecla). También en Usuario, Proveedor, Categoría y Producto (`util/Accesibilidad`). También ProductoRápido, caja, punto de venta, compras y, con `asociarEtiquetas`, el resto de las pantallas del menú. Original: **0** mnemónicos (`setMnemonic`), **0** `setLabelFor`, **0** nombres accesibles (`AccessibleName`): un lector de pantalla no puede asociar la etiqueta con su campo. Solo 3 atajos de teclado (F1/F2…) y 2 botones por defecto. | 🔎 |
| A2 | ✅ **CORREGIDO 2026-10-07**: `TEXT_INACTIVE` → `#626A79` (≥4,6:1), nuevo `BORDER_INPUT` `#8F8B80` (≥3,1:1) para campos (`BORDER_LIGHT` queda para separadores), badge neutro → `#56627A` (5,6:1). Fijado por `ThemeContrasteTest`. Original: **Contraste (WCAG 2.1 AA)**: texto principal y secundario cumplen (13:1 y 6:1). **Fallan:** `TEXT_INACTIVE` `#B8B9C2` = **1,9:1** (se usa en textos de ayuda: `hintCat`, `hintCli`, `lblHintEditar`, subtítulos y celdas del historial de caja); bordes `#E4E1DA` = **1,3:1** (piden 3:1 para delimitar campos); badge neutro 4,34:1 (rozando). | ✅ calculado |
| A3 | 19 tooltips; revisión visual | ✅ parcial 2026-10-07: capturas de 11 pantallas bajo Xvfb, colores y bordes nuevos correctos. ⚠️ Sin probar: escalado DPI de Windows, foco visible con teclado real y lector de pantalla real (NVDA) en la PC del cliente. |

---

## 4b. Observaciones surgidas al corregir (no corregidas, a decidir)
- **Separador del CSV**: se mantiene la coma. En Windows con configuración regional de Argentina, Excel suele
  esperar `;` como separador de lista: al abrir con doble clic, todo puede aparecer en una sola columna.
  ⚠️ Probar en la PC del cliente; si pasa, es un cambio de una línea (`CsvUtil.SEPARADOR`).
- **Otros servicios con importes** (cuentas corrientes, pagos a proveedores, compras, productos, ventas):
  ✅ **CORREGIDO 2026-10-09** con `util/Montos` (2 decimales, techo según la columna, costo no negativo).
- `ReporteStockFrame.exportarTXT` sigue usando `FileWriter` (charset de la plataforma); es texto plano, sin riesgo de fórmulas.

## 5. No cubierto en esta auditoría
- Prueba de intrusión dinámica sobre un MySQL real y red.
- Revisión visual pantalla por pantalla.
- Análisis de dependencias (`dependency-check`).
- Endurecimiento del servidor MySQL y de la PC del cliente.
- Concurrencia entre dos cajas simultáneas (hay guardas de stock; no se probó con hilos).

## 6. Orden sugerido de tandas (≤ 5 archivos cada una)
1. **H1 + H2** (`VentaService`, `Roles`, `Usuario`, tests).
2. **H3 + H4** (`CajaService`, exportadores CSV, tests).
3. **A2** (colores del `Theme`) + **A1** (nombres accesibles en formularios principales).
4. **L1/L2/L3/L4** (LICENSE, NOTICE, "Acerca de", texto de consentimiento, leyendas del ticket) — requiere decisiones tuyas/del cliente.
5. **H5, H6, H7, H8** — decisiones de negocio primero.

## 7. Limpieza posterior (2026-10-09)
Se eliminó código sin uso, se reescribieron los comentarios en forma descriptiva y se agregó `docs/GUIA_DEL_SISTEMA.md`. Ningún hallazgo de esta auditoría cambió de estado. Detalle en `PROGRESO.md` (tanda 13).

## 8. Observaciones surgidas al documentar el código (2026-10-09)
Al escribir los comentarios se leyó todo el código y aparecieron los puntos siguientes. **Ninguno está corregido ni reproducido con una prueba**: son candidatos a revisar, ordenados por impacto probable.

**Dinero y reglas de negocio**
1. ✅ **CORREGIDO 2026-10-09**: `VentaService.devolverItem` reembolsaba precio unitario × cantidad sin prorratear el descuento. Ahora devuelve lo realmente pagado (descuento de línea + parte proporcional del descuento general) y recalcula igual el total de la venta. Prueba: `devolverItem_conDescuento_reembolsaLoRealmentePagado`. La deuda previa agregada (`@Transient`) que se perdía del total recalculado ahora se reconstruye desde el movimiento PAGO de la cuenta corriente (tanda 26; prueba `devolverItem_conDeudaPrevia_noPierdeLaDeudaCobrada`).
2. ➖ **Falso positivo**: la anulación sí se audita (`registrarAnulacionVenta`), pero desde `HistorialVentasFrame` y no desde `VentaService.anularVenta`. Solo quedaría sin auditar si se llamara al service desde otro lado.
3. ✅ **CORREGIDO 2026-10-09**: `CompraService.cancelarCompra` deja el saldo pendiente en cero y devuelve lo ya pagado; la pantalla avisa que el proveedor debe reintegrarlo y que se registre como Ingreso en caja al recibirlo (a propósito NO se mueve la caja sola: el reintegro depende de cómo lo devuelva el proveedor). Prueba: `cancelarCompra_conPagos_saldoEnCeroEInformaLoPagado`. También corrige el punto 6 (saldo inflado de canceladas) para compras nuevas.
4. ✅ **CORREGIDO 2026-10-09**: `ReportesFrame.getTablaActual()` mapeaba mal las subpestañas de Ventas (faltaba "Forma de pago") y las pestañas Rentabilidad/Stock/Exportación caían en Fiado. Ahora cada una exporta/imprime su tabla; Stock y Exportación avisan que tienen botones propios. Exportar exige `REPORTES_EXPORTAR` (los roles por defecto que ven reportes ya lo tienen). Prueba: `ReportesFrameTest`.
5. ✅ **CORREGIDO 2026-10-09** (decisión de la dueña: calcular automático): `cuentas_corrientes.fecha_vencimiento` se mantiene sola en cada movimiento — al empezar la deuda = hoy + `dias_plazo_fiado`; no se mueve mientras haya deuda; se borra al saldar (ventas fiadas, devoluciones y cobros). Pruebas: `CuentaCorrienteVencimientoTest`, `fiado_fijaElVencimientoYLoBorraAlSaldar`. **Pendiente en el servidor del cliente:** correr `database/migrations/2026-10-09_fiado_vencimiento_inicial.sql` para completar las deudas que ya existían (no se pudo probar contra MySQL real). Si se cambia el plazo en Configuración, las deudas ya abiertas conservan su fecha.
6. ✅ **CORREGIDO 2026-10-09** (tanda 24). `ProveedorHistorialDialog` suma el saldo de compras CANCELADAS ("Saldo total a pagar" inflado).
7. ✅ **CORREGIDO 2026-10-09** (tanda 24; ahora usa `cambiarEstado`, con permiso, control y auditoría). `ProveedoresFrame.handleEliminar` desactiva con `save()` y se saltea el control de compras PENDIENTES de `cambiarEstado()`.
8. ✅ **CORREGIDO 2026-10-09** (tanda 25: 0 = sin límite; un límite menor a la deuda se guarda tras confirmar). `CuentasCorrientesFrame.abrirConfiguracion` rechazaba un límite menor que la deuda, contra lo que documenta el service (y no permite poner 0 = sin tope a quien debe).

**Permisos que solo se controlan en el menú (no en el service)**
9. ✅ **CORREGIDO 2026-10-09**: `ProductoService.getMovimientosStock` exige `PRODUCTOS_STOCK` (el método sin usuario, sin uso, se eliminó); `VentaService.generarTextoTicket` exige `VENTAS_HISTORIAL`; `MainWindow.abrirCuentasAPagar` exige `CUENTAS_PAGAR`; Exportar en `ExportacionFrame` exige `REPORTES_EXPORTAR`. Queda abierto: `ProductoService.findAll` y `CuentaCorrienteService.findConDeuda` siguen sin permiso porque los usa el resto del sistema (p. ej. el POS); la protección del reporte es el acceso a Reportes y el permiso de exportar. Prueba: `ticketYMovimientosDeStock_sinPermiso_rechazan`.

**Robustez de pantallas**
10. ✅ **CORREGIDO 2026-10-09**: `CierreCajaDialog` captura las reglas de `cerrarCaja` (decimales, monto excesivo, sin caja) y las muestra como aviso.
11. ✅ **CORREGIDO 2026-10-09**: en edición, "Limpiar Campos" vuelve a mostrar los datos guardados del usuario en lugar de vaciar el formulario.
12. ✅ **CORREGIDO 2026-10-09**: `LoginFrame` autentica en un hilo aparte (`SwingWorker`) y procesa el resultado en el hilo de la interfaz; la ventana ya no se congela durante la verificación BCrypt.
13. ✅ **CORREGIDO 2026-10-09**: nuevo `Formato.parsearImporte` (acepta "1500,50", "1500.50" y "1.500,50"); lo usan Apertura y Cierre de caja, Movimiento manual, Cobro y límite de CC, y Actualización de precios. Prueba: `FormatoTest`.
14. ✅ **CORREGIDO 2026-10-09**: `ProductoEditFrame` avisa al callback al crear categoría o proveedor, y el filtro de categorías de Productos se actualiza.
15. ✅ **CORREGIDO 2026-10-09**: el temporizador de `AperturaCajaDialog` se cancela al cerrar el diálogo.
16. ✅ **CORREGIDO 2026-10-09** (tanda 23; categorías y proveedores usan `validarNombreComercial`; las personas aceptan apóstrofe, guion y ü; los dígitos siguen vedados en nombres de personas). `CategoriaDialog` y `ClienteDialog` rechazan dígitos en el nombre ("Bebidas 2L").
17. ✅ **CORREGIDO 2026-10-09** (tanda 24). `PasswordPolicy`: el mensaje dice "72 caracteres" pero el tope es 72 bytes UTF-8.
18. ✅ **CORREGIDO 2026-10-09** (null en tanda 23; email en tanda 25: acepta "+" en el usuario y dominios de 2 o más letras). `ValidationUtils`: varios validadores lanzan `NullPointerException` ante `null`; la regex de email limita el dominio a 2–4 letras.
19. ✅ **CORREGIDO 2026-10-09** (tanda 25: los teléfonos internacionales sin guiones no llevan apóstrofe; los que tienen guiones sí, porque Excel los calcula como resta). `CsvUtil.celda` antepone `'` a textos que empiezan con `+` (p. ej. teléfonos `+54…`).

**Limpieza menor**: ✅ los botones "Editar" de `ClientesFrame` y `ProductManagementFrame` ahora se muestran y funcionan (tanda 23); ✅ tanda 26: se quitó `ReporteStockFrame.EstadoCellRenderer`, `exportarTXT` escribe en UTF-8, se quitó el `totalVisible` sin uso de `CuentasPagarFrame`, `HistorialVentasFrame` carga una sola vez y lee los pagos por lote. ➖ A propósito se dejaron `EstadoCompra.PAGADA` y `FormaPago.CONTADO` (se usan para reconocer datos ya guardados) y `CajaTurno.montoTransferencias` (es una columna que se escribe en cero; quitarla exige tocar la base).
