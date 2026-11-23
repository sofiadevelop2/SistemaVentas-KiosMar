# Progreso KiosMar

Resumen del proyecto en una página. El detalle de cada cambio (qué se tocó, cómo se probó, con
qué números) está en el historial de Git: cada tanda es un commit en una rama `soso/tanda-N`.

## Cómo se trabajó
- Iteraciones cortas ("tandas"), de hasta 5 archivos de producción cada una, con un objetivo por
  tanda y prioridad decidida por Sofia (backlog estilo Scrum).
- Cada tanda: compila, corre la suite completa (H2 en memoria; los tests de pantalla con
  `xvfb-run`), se verifica contra MySQL/MariaDB real cuando toca la base, y termina con una
  checklist para que Sofia la pruebe en su PC antes de unirla a `main`.
- Reglas y convenciones del proyecto: `docs/CONVENCIONES.md`.

## Hitos por tema
- **Arquitectura:** capas `ui → controller → service → dao → model`, más `ui/soporte`
  (ayudas de pantalla), `infra` (conexión y permisos), `util` (funciones puras) y
  `herramientas` (programas de consola). Se borró el código sin uso (tandas 58–60).
- **Medios de pago:** Efectivo, Transferencia / QR y Fiado, definidos en un solo lugar
  (`MedioPago`); agregar uno es una línea. Armado de pagos del POS en `ArmadoPagos` (corrige un
  error crítico: el efectivo se guardaba mal con fiado).
- **Fiado:** todo cliente tiene cuenta corriente desde el alta. Los movimientos de caja y de
  deuda tienen un único dueño (`CajaService.asentar`, `CuentaCorrienteService.aplicarMovimiento`).
  Anular y devolver hacen el movimiento inverso exacto, con test.
- **Seguridad:**
  - contraseñas con BCrypt;
  - bloqueo tras 5 intentos;
  - permisos chequeados en el service;
  - consultas con parámetros;
  - CSV protegido contra fórmulas;
  - credenciales en `~/.kiosco-sistema/.env` (fuera del repo y del `.jar`);
  - respaldos privados y contraseña de backup fuera del `.bat`;
  - usuario de base acotado (migración);
  - admin inicial sin contraseña conocida (`SetupAdminInicial`).
- **Auditoría de seguridad / dependencias:**
  - se revisaron las dependencias con OWASP dependency-check;
  - se actualizaron el conector MySQL (CVE-2023-22102) y Logback;
  - hibernate-core 5.6.15 tiene un CVE-2026-0603 que es un **falso positivo** confirmado y está
    suprimido en `dependency-check-suppressions.xml`;
  - HikariCP 5.1.0 y jbcrypt 0.4 no tienen CVE aplicable.
- **Resiliencia:** con la base caída, aviso claro al instante (COBRAR de 8–10 s a 0,01 s, sin el
  falso "no tiene permiso"). Las búsquedas no se traban. Historiales y reportes cargan en segundo
  plano.
- **Concurrencia:** probada con hilos contra MariaDB.
  - Fiado vs. cobro: de 19 deadlocks a 0.
  - Ficha de producto vs. ventas: de +71 unidades fantasma a 0.
  - Último producto vendido por dos cajas: se rechaza la segunda venta.
- **Reportes:** validados por Sofia en MySQL 9.1. Los 5 reportes dan $4.920.850 / 1060 ventas.
  Las 5 consultas nativas de MySQL (los reportes de ventas de `ReporteDAO`) quedan fuera de la
  suite H2 y se verifican a mano.
- **Diseño:** FlatLaf. Listados con la barra común arriba (`BarraResumen` + `FilaDeControles`):
  filtros, botones del mismo alto y el conteo a la derecha. Nada debajo de la tabla. Menú lateral
  que se oculta.
- **Desactivados:**
  - no se vende un producto ni a un cliente desactivado (control en el POS y en el service);
  - un producto con stock no se desactiva;
  - nada vinculado (ventas, compras, fiado) se borra: se desactiva. Un producto cargado por error
    sí se elimina con sus movimientos de alta y ajuste, y queda en la auditoría;
  - un proveedor con compras impagas no se desactiva;
  - categoría o proveedor desactivados no se asignan a un producto.
- **Diagnóstico por fases (noviembre 2026):** `docs/diagnostico/fase-0.md` a `fase-3.md`, con
  evidencia y severidad. Lo huérfano y las reglas de datos se corrigieron en las tandas 243–255.
- **Tests:** 358, todos en verde.
- **Documentación:** una sola guía, `docs/GUIA-EXPOSICION.md`, para la defensa.

## Pendiente
- **Antes de instalar desde cero:** seguir el README (schema.sql + migraciones de la secuencia de ventas y de caja única + usuario `kiosmar_app` con contraseña propia). Pendiente de fondo: regenerar `schema.sql` desde la base real para que ya traiga todo.
- **Seguridad (diagnóstico fase 3):** exportar desde el service y auditado (F3-02), auditoría en la
  misma transacción para las acciones críticas (F3-01), mensajes técnicos al usuario (F3-04),
  impedir la contraseña de ejemplo de `kiosmar_app` (F3-07).
- **Producción:** usar el usuario `kiosmar_app` (migración `2026-09-24_...`) en vez de root, y
  dejar MySQL escuchando solo en la PC (localhost).
- **dependency-check:** correrlo de punta a punta con una `NVD_API_KEY` y revisar todo lo que
  dé CVSS ≥ 7.
- **Mejoras propuestas (no hechas):**
  - anonimizar a un cliente con historial (Ley 25.326);
  - control de versión (`@Version`) para dos fichas editadas a la vez;
  - quitar la columna `auditoria.ip_address`, que no se usa;
  - escapar los textos libres que se muestran en tablas;
  - (hecho en la tanda 264) Historial de Caja en una sola consulta.

## Decisiones
- Sofia decide y une a `main`. Cada tanda se trabaja en su rama `soso/tanda-N`.
- La contraseña "admin" de la base de demo es a propósito para la presentación, no para
  producción.

## Últimas tandas
Se agrega una línea por tanda nueva.
- 348: Javadoc sin etiquetas técnicas (@param, @return, @throws pasan a texto común) en los 24 archivos que quedaban (solo comentarios).
- 347: ui: las 11 pantallas de las tandas 323-328 con comentario de clase simple y ejemplo; mapas de ui rearmados; CONVENCIONES describe el estilo de comentarios (solo comentarios y docs).
- 346: ui: Nueva Compra y Punto de Venta con comentarios simples, ejemplos y pasos (solo comentarios).
- 345: ui: Reportes y MainWindow con comentarios simples, ejemplos y pasos (solo comentarios).
- 344: ui: Cuentas a Pagar y Cuentas Corrientes con comentarios simples, ejemplos y pasos (solo comentarios).
- 343: ui: HistorialVentas, LogsActividad, ProductoEdit, ReporteStock, Exportacion y Configuracion con comentarios simples, ejemplos y pasos (solo comentarios).
- 342: ui: 8 pantallas más (ProductoRapido, Login, BloqueoInactividad, ResumenTurno, DetalleVenta, MovimientosStock, PriceUpdate, HistorialCompras) con comentarios simples, ejemplos y pasos (solo comentarios).
- 341: ui (diálogos chicos): comentarios simples con ejemplos, pasos numerados y mapa rearmado en 9 pantallas (solo comentarios).
- 340: ui/soporte: comentarios de clase simples con ejemplos en los 15 archivos (solo comentarios).
- 339: herramientas: comentarios simples con ejemplos y el comando de Windows en cada una (solo comentarios).
- 338: model: comentarios de clase simples con ejemplos en los 26 archivos; se marcan los campos de tarjeta que ya no se usan (solo comentarios).
- 337: dao: comentarios simples con ejemplos en los 19 archivos (solo comentarios).
- 336: VentaService: comentarios más simples con ejemplos; se juntan dos pares de Javadoc repetidos (solo comentarios).
- 335: service (2ª parte): CajaService, UsuarioService y ProductoService con comentarios simples, ejemplos y pasos numerados (solo comentarios).
- 334: service (1ª parte, 11 archivos): comentarios simples con ejemplos y pasos numerados (solo comentarios).
- 333: controller: comentarios simples con ejemplos y pasos numerados; sangría de finalizarVenta corregida.
- 332: util: comentarios simples con ejemplos y pasos numerados (solo comentarios).
- 331: infra y session: comentarios simples con ejemplos y pasos numerados (solo comentarios).
- 330: constants con comentarios simples y ejemplos; se sacan las constantes que el sistema nunca guarda (RETIRO, PAGO_PROVEEDOR, COMPRA del fiado, DEBITO, TARJETA, CONTADO, OTRO). 409 tests.
- 329: Logs: se sacan las 6 acciones viejas que ya no se usaban (INSERT, UPDATE, DELETE, APERTURA_CAJA_NOTAS, AJUSTE_STOCK, ELIMINAR_CC); AccionAuditoria queda con un solo constructor y comentarios simples con ejemplos. 409 tests.
- 328: pantallas de ABM (Usuarios, Clientes, Proveedores, Categorías, Productos) como AperturaCajaDialog: pasos numerados en constructor, buscar, nuevo, editar y botones propios; comentario de Reset Pass / Ver Historial puesto en su método. Solo comentarios.
- 327: pantallas de Caja con pasos numerados enlazados al código (ControlCajaPanel, CierreCajaDialog, MovimientoManualDialog, HistorialCajaFrame, DetalleTurnoDialog). Solo comentarios.
- 326: mapa del archivo (LÓGICA y DISEÑO) en las 38 pantallas de ui que faltaban, y una línea de comentario en los 115 métodos que no tenían (casi todos los que completan el molde ListadoAbm). Solo comentarios.
- 325: pantallas de ui ordenadas: campos y constructor, después LÓGICA (lo que hace) y abajo DISEÑO (cómo se ve), con separadores; mismas líneas, solo movidas.
- 324: VentaService con mapa del archivo y pasos numerados enlazados al código (cobrar, anular, devolver); comentario de validarQueSePuedaAnular puesto en su lugar. Solo comentarios.
- 323: AperturaCajaDialog como modelo de comentarios: mapa del archivo arriba y, en cada método, pasos numerados que se repiten como // 1), // 2) en las líneas que los hacen.
- 322: ui más legible: gbc pasa a ubicacion (la ficha de la grilla), sangría corregida en AperturaCajaDialog y sin renglones vacíos dobles.
- 321: se borra database/limpiar_datos.sql, duplicado de limpiar_datos_de_prueba.sql (el que usan el guion y el README).
- 320: datos para la defensa: CargarDatosDemo --hasta-ayer carga un mes de historia sin tocar el día de hoy, y el guion de la demo se adaptó (producto, proveedor, clienta y vendedora nuevos; 30 comprobaciones OK sobre esa base).
- 319: repaso final: enlaces a métodos con varios parámetros corregidos en los comentarios, últimos nombres cortos, y la GUIA y CONVENCIONES explican la regla de nombres y los comentarios en texto plano.
- 318: nombres completos y comentarios en texto plano en las otras 20 pantallas de ui (LogsActividadFrame a UsuariosFrame).
- 317: nombres completos y comentarios en texto plano en las primeras 20 pantallas de ui (BloqueoInactividad a LoginFrame).
- 316: nombres completos y comentarios en texto plano en ui/soporte.
- 315: nombres completos y comentarios en texto plano en util, constants, infra y herramientas.
- 314: nombres completos y comentarios en texto plano en service y controller.
- 313: nombres completos y comentarios en texto plano en dao.
- 312: nombres completos y comentarios en texto plano en model y session.
- 311: nombres completos en las variables (producto, cliente, detalle, pago...) y comentarios en texto plano, sin HTML: Compra, CompraService, VentaPresenter, VentaService, ProveedorService.
- 310: las reglas del proyecto pasan a `docs/CONVENCIONES.md`; se quitan los archivos de configuración de herramientas.
- 309: los intentos sin permiso quedan en Logs (Intento sin permiso: quién, qué permiso y el mensaje); navegando con los 3 roles no aparece ninguno.
- 308: Logs: nombres claros (Cobro de fiado, Límite de fiado, Devolución de ítem...), el límite de fiado con antes → ahora y el cierre de sesión registrado; guion de la demo ajustado (no se cierra sesión con la caja abierta).
- 307: guion de la demo (docs/GUION-DEMO.md): pasos con el número que tiene que dar cada uno, qué puede hacer cada rol y qué queda en Logs; las 17 pantallas abiertas con cada rol sin errores.
- 306: anular una venta fiada que el cliente ya pagó en parte: la deuda baja hasta cero y lo pagado se devuelve en efectivo; la pantalla muestra qué devolver.
- 305: Tanda 305: el aviso de Cierre de Caja y su registro en Logs muestran la diferencia con el formato común ("-$500,00" en un faltante), completando R2-03.
- 304: Tanda 304: importes negativos como "-$500,00" (y la nota de caja reconoce los dos formatos), la venta exige el pago exacto, el bloqueo por contraseñas incorrectas queda en Logs, y test del tope de descuento (R2-03, R2-08, R2-16, R2-10).
- 303: Tanda 303: los textos que distinguen los movimientos de fiado están en TipoMovimientoCC y los usan VentaService y ReporteDAO (R2-01); el historial de Fiado muestra Deuda, Cobro, Anulación o Devolución, y el filtro los separa (R2-02).
- 302: Tanda 302: al editar un cliente, proveedor, categoría o usuario, Logs registra qué cambió, de cuánto a cuánto (sin mostrar nunca la contraseña); R2-15 completo.
- 301: Tanda 301: el filtro de Actualización Masiva de precios ofrece solo categorías y proveedores activos; verificado en vivo que lo desactivado (producto, cliente, categoría, proveedor, usuario) no aparece para usarse en ningún otro lado (consulta de Sofia).
- 300: Tanda 300: al editar un producto, Logs registra qué cambió, de cuánto a cuánto (precio, costo, stock, categoría, etc.), con el ayudante AuditoriaService.describirCambios (diagnóstico R2-15).
- 299: Tanda 299: el alta rápida de producto en el punto de venta, la Actualización Masiva de precios y Anular Compra se muestran solo a quien tiene el permiso (R2-06 completo).
- 298: Tanda 298: botones según el permiso en Fiado (Configurar Límite solo encargado, Registrar Pago con permiso de caja), Historial de Ventas (Anular solo quien puede) y Detalle de Venta (Devolver deshabilitado en ventas de turnos cerrados para el vendedor); mensajes "Acceso denegado" reemplazados por el motivo (R2-06, R2-07).
- 297: Tanda 297: el punto de venta pregunta antes de agregar un producto vencido al carrito ("venció el … ¿Venderlo igual?"), una vez por producto (decisión de Sofia, R2-12).
- 296: Tanda 296: el vendedor devuelve solo ventas del turno abierto (las de turnos cerrados, quien puede anular, R2-04); cobrar fiado pide CAJA_MOVIMIENTOS en la pantalla de Fiado y en el punto de venta, una sola regla (R2-05); el límite de crédito sigue siendo del encargado (decisiones de Sofia).
- 295: Tanda 295: un producto vencido se puede editar y dar de baja (la fecha pasada se rechaza solo si se carga o se cambia, R2-11); Producto y Exportación leen fechas con Fechas.leerFecha (31/02 se rechaza en vez de corregirse, "1/3/2027" se acepta, R2-13); decisiones de Sofia sobre R2-04, R2-05 y R2-12 registradas.
- 294: Tanda 294: diagnóstico ronda 2, fase 7 (docs/diagnostico/ronda-2/fase-7.md): consolidación de 16 hallazgos (0 CRÍTICA, 0 ALTA, 6 MEDIA, 10 BAJA), top 5, orden de ataque en 6 tandas, lo que no conviene tocar y 3 decisiones pendientes; fila de la ronda 2 en la tabla 8.1 de la guía. Sin cambios de código.
- 293: Tanda 293: diagnóstico ronda 2, fase 6 (docs/diagnostico/ronda-2/fase-6.md): auditoría completa; no falta ninguna operación en Logs (comparado uno a uno sobre el mes simulado); 2 hallazgos (MEDIA: las ediciones no registran qué cambió, como el precio; BAJA: el bloqueo por intentos fallidos no queda en Logs). R2-5 pospuesta por decisión de Sofia. Sin cambios de código.
- 292: Tanda 292: ronda 2, fase 4: verificada por Sofia la hora de su PC (SELECT NOW() coincide con Windows); R2-12 queda con la recomendación de avisar y preguntar, a decidir en la consolidación. Sin cambios de código.
- 291: Tanda 291: diagnóstico ronda 2, fase 4 (docs/diagnostico/ronda-2/fase-4.md): fechas y bordes; 4 hallazgos (2 MEDIA: un producto vencido no se puede editar ni dar de baja, y se vende vencido sin aviso; 2 BAJA: fechas imposibles corregidas sin avisar en Producto y Exportación, límite 2038 de TIMESTAMP). Sin cambios de código.
- 290: Tanda 290: ronda 2, fase 3 ampliada con la consulta de Sofia (ventas en $0 y formas de pago en 0: cubiertas en pantalla y service) y R2-10 (sin configurar, el vendedor puede dar hasta 99,99 % de descuento; el tope existe en Configuración y arranca en 100 %). Sin cambios de código.
- 289: Tanda 289: diagnóstico ronda 2, fase 3 (docs/diagnostico/ronda-2/fase-3.md): plata y redondeo contra cuentas a mano; descuentos, devoluciones parciales, pagos mixtos, pagos a proveedor y reportes cierran al centavo; 2 hallazgos BAJA (tolerancia de un centavo en la venta, centavos de reparto en reportes por categoría); corregida la comprobación I6. Sin cambios de código.
- 288: Tanda 288: diagnóstico ronda 2, fase 2 (docs/diagnostico/ronda-2/fase-2.md): recorrido por rol con prueba en vivo; 4 hallazgos (2 MEDIA de decisión: el vendedor devuelve ventas viejas con reembolso en efectivo, y cobrar fiado está permitido en el punto de venta pero no en Fiado). Sin cambios de código.
- 287: Tanda 287: diagnóstico ronda 2, fase 1 (docs/diagnostico/ronda-2/fase-1.md): coherencia de datos entre módulos sobre un mes simulado; las 32 comprobaciones dan 0 (archivo comprobaciones-coherencia.sql para correr en la base real); 3 hallazgos (1 MEDIA, 2 BAJA). Sin cambios de código.
- 286: Tanda 286: en Producto los precios arrancan vacíos (antes "0.00", que no se marcaba en rojo) y un precio en 0 también se marca en rojo; la tarjeta del usuario muestra arriba el rol y abajo el nombre completo de quien usa el sistema.
- 285: Tanda 285: email de usuario opcional también en la pantalla (como en el service); la tarjeta del usuario en la ventana principal muestra debajo del nombre el usuario y el rol legible ("admin · Administrador") en vez del rol en mayúsculas.
- 284: Tanda 284: Producto y el alta rápida pintan en rojo los obligatorios vacíos al guardar (código, nombre, categoría, precio de venta y de costo), igual que los demás formularios.
- 283: Tanda 283: al apretar Guardar, Categoría, Cliente, Proveedor y Usuario pintan en rojo todos los obligatorios vacíos y avisan una sola vez (Formularios.completos); el rojo se va al completar; DNI del cliente validado al salir del campo.
- 282: Tanda 282: proveedor con teléfono obligatorio y email opcional (service y pantalla iguales); usuario nuevo obligado a cambiar la contraseña en su primer ingreso (decisiones de Sofia).
- 281: Tanda 281: producto con categoría y precio de costo obligatorios (mayor a cero) en ProductoService; el alta rápida pide el costo y marca la categoría como obligatoria; el proveedor sigue opcional (decisión de Sofia).
- 280: Tanda 280: Movimientos de Stock filtra por producto mientras se escribe (sin apretar Buscar) y sin distinguir mayúsculas ni acentos, como los demás listados; Buscar queda para el rango de fechas.
- 279: Tanda 279: nombre de categoría solo con letras (al menos 2), stock mínimo no mayor que el máximo, y aviso con confirmación al guardar un producto con precio de venta menor que el costo (decisiones de Sofia sobre la prueba de los ABM).
- 278: Tanda 278: CargarDatosDemo carga 10 o más registros por pantalla (10 categorías, 10 proveedores, 47 productos, 12 clientes, 11 usuarios) por los services; prueba de validaciones de los ABM con 42 casos inválidos (docs/diagnostico/prueba-abm.md): 36 rechazados con mensaje claro y 6 aceptados (4 tipos) para decidir.
- 277: Tanda 277: limpiar_datos_de_prueba.sql usa DELETE en orden de hijas a padres y reinicia AUTO_INCREMENT, en lugar de TRUNCATE (MySQL 8 rechazaba TRUNCATE de ventas con #1701 en phpMyAdmin); probado con la revisión de claves foráneas activa, desde el estado a medias y corriéndolo dos veces.
- 276: Tanda 276: script database/limpiar_datos_de_prueba.sql para vaciar los datos cargados y empezar con la misma base (deja usuarios, roles, permisos y configuración; la numeración de ventas vuelve a V-00000001); probado sobre una copia de la base de demo.
- 275: Tanda 275: decisión registrada: regenerar schema.sql queda pospuesto hasta que el sistema se instale en otra PC o se venda; para la defensa se usa la instalación del README, ya verificada. Sin cambios de código.
- 274: Tanda 274: el ajuste masivo de precios guarda los precios y su auditoría (con los precios anteriores) en una sola transacción; si la auditoría falla, ningún precio cambia (diagnóstico F3-01 completo).
- 273: Tanda 273: la anulación, la devolución, el cierre de caja y los ingresos y retiros guardan su auditoría en la misma transacción: quedan la operación y su registro, o ninguno (diagnóstico F3-01, opción A); test AuditoriaEnLaTransaccionTest.
- 272: Tanda 272: toda exportación (Reportes, Exportación y Stock, CSV o TXT) pasa por ReporteService.exportar, que exige REPORTES_EXPORTAR y la registra en la auditoría con reporte, filas y archivo; imprimir un reporte también queda registrado (diagnóstico F3-02, decisión de Sofia).
- 271: Tanda 271: el bloqueo por inactividad, la apertura de caja y el cambio de contraseña ya no muestran el texto técnico de la base: "No se pudo X." y qué revisar, en dos líneas, con el detalle en el log (F3-04 completo); la etiqueta de la apertura de caja ya no aplasta los campos.
- 270: Tanda 270: un error técnico (no de conexión ni de regla) ya no muestra el texto de Hibernate: "No se pudo X. El detalle quedó en el registro del sistema." en UiErrores, LoginFrame y VentaPresenter, con el detalle en el log (diagnóstico F3-04); en el alta de cliente desde el POS una regla se ve tal cual.
- 269: Tanda 269: la app no arranca con la contraseña de base de ejemplo (COMPLETAR o CAMBIAR_ESTA_PASSWORD) y dice qué cambiar (F3-07); con MySQL apagado o sin .env el login ahora abre y explica el motivo al ingresar, antes no aparecía nada (F3-09, ConfiguracionService.getString); F7-03 verificado sin cambios: schema.sql fija la collation en cada columna.
- 268: Tanda 268: el POS muestra las reglas de negocio del service (IllegalArgumentException, por ejemplo descuento mayor al subtotal) como aviso con el mensaje tal cual, no como "Error crítico" ni como ERROR en el log (diagnóstico F2-01); test VentaPresenterReglasTest.
- 267: Tanda 267: tests para los tres flujos críticos sin cobertura (diagnóstico F7-01): ajuste masivo de precios (redondeo, vista previa, auditoría, tope y permiso), reset de contraseña por el administrador y grilla de Control de Caja; verificados rompiendo el código a propósito. Sin cambios de producción; suite de 358 a 364.
- 266: Tanda 266: diagnóstico Fase 8 (docs/diagnostico/fase-8.md): tabla de consolidación de los 61 hallazgos (29 corregidos, 2 documentados, 30 pendientes), top 5, orden de ataque y lista de lo que no conviene tocar. Sin cambios de código.
- 265: Tanda 265: diagnóstico Fase 7 (docs/diagnostico/fase-7.md): cobertura por service, flujos críticos sin test, acoplamiento, radio de explosión, diferencias H2/MySQL, instalación limpia verificada y factibilidad a 12 meses. Sin cambios de código.
- 264: Tanda 264: el Historial de Caja calcula los totales de todos los turnos con una consulta agrupada (CajaService.resumirTurnos) en lugar de tres por turno; con 3 años de datos, de 3.285 consultas y 995 ms a 3 consultas y 249 ms, con resultados iguales (diagnóstico F5-01).
- 263: Tanda 263: el estado de pago de una compra se compara contra constantes de Compra (PAGO_PAGADA, ...), con isCancelada() y getSaldoQueSeDebe() en un solo lugar; el color del estado sale de un solo método (diagnóstico F6-05).
- 262: Tanda 262: comentarios de pantallas, Venta y pom.xml en presente, sin historia ni fechas (diagnóstico F6-01/F6-02).
- 261: Tanda 261: comentarios de infra y services reescritos en presente (sin "antes...") y referencia rota a CompraService.resumirSaldos quitada (diagnóstico F6-01/F6-02).
- 258: Tanda 258: se corta el ciclo UsuarioService ↔ CajaService ↔ AuditoriaService (diagnóstico F4-02): el permiso se exige con GestorDePermisos.exigir y desaparecen los dos trucos de creación perezosa.
- 257: Tanda 257: qué movimientos de caja suman o restan está en un solo lugar (TipoMovimientoCaja.ENTRAN/SALEN), usado por el cierre, la grilla, el reporte de caja y los colores (diagnóstico F4-07); verificado contra MariaDB.
- 256: Tanda 256: documentación al día para la defensa: README (instalación verificada desde cero, entidades, consola), GUIA (reglas de baja, descuento por porcentaje, resumen del diagnóstico, mejoras pendientes) y PROGRESO.
- 255: Tanda 255: en Clientes, el botón Eliminar/Reactivar solo aparece para quien tiene CLIENTES_ELIMINAR (el vendedor ve la lista e inactivos, pero no el botón que el service le rechaza; diagnóstico F2B-09).
- 254: Tanda 254: largos máximos validados en los services de clientes, productos, proveedores, usuarios y compras (diagnóstico F2B-01): el mensaje nombra el campo en lugar del error técnico de la base.
- 253: Tanda 253: reglas de la 2B en el service (F2B-02/06/07): stock negativo no se carga a mano, categoría o proveedor desactivados no se asignan a un producto, y un proveedor con compras impagas no se desactiva (el chequeo miraba un estado que nunca se usa); 3 tests nuevos y 1 corregido.
- 252: Tanda 252: un producto sin ventas ni compras se puede eliminar aunque tenga movimientos de stock de alta o ajuste (cargado por error); la auditoría guarda nombre, stock y cuántos movimientos se borraron. Con ventas o compras, solo se desactiva.
- 251: Tanda 251: un producto con ventas, compras o movimientos de stock no se elimina, solo se desactiva; eliminar ya no borra el historial de stock (diagnóstico F2B-05), con 2 tests.
- 250: Tanda 250: DNI argentino de 7 u 8 dígitos (diagnóstico F2B-03), con mensaje "es obligatorio" si está vacío; validarDni reemplaza a dos validadores que quedaban sin uso.
- 248: Tanda 248: el descuento del POS es un porcentaje que acompaña al carrito: al quitar o agregar productos se recalcula sobre el nuevo subtotal (diagnóstico F2-02), con 3 tests; comentario de ClienteDAO.save actualizado.
- 247: Tanda 247: se quitan las fechas de última compra sin lectores (clientes y cuentas_corrientes; diagnóstico F1-15), con migración opcional e idempotente 2026-11-12_quitar_fecha_ultima_compra.sql.
- 246: Tanda 246: comentario de ClienteDAO.save actualizado (ya no menciona la deuda, que vive solo en la cuenta corriente desde la tanda 245).
- 245: Tanda 245: limpieza (diagnóstico F1-07/09/10/14): se quita la copia sin lectores clientes.deuda_total (migración opcional 2026-11-12, idempotente), el logger sin uso de CuentaCorrienteService y el constructor sin uso de ReportesFrame; conteo de tests actualizado a 344.
- 244: Tanda 244: limpieza de código sin uso (diagnóstico F1-04/05/06/08): cancelarVenta del presenter, isCajaAbierta de la apertura de caja, 4 constantes de Theme y 5 imports.
- 243: Tanda 243: limpieza de código sin uso (diagnóstico F1-01/02/03/13): totales por método de pago y conteo de ventas del turno sin llamadores, dependencia vacía hibernate-entitymanager y comentarios del pom desactualizados.
- 241: Tanda 241: color lavanda para los botones que modifican datos existentes (Editar datos del cliente, Reset Pass, Configurar Límite/Estado, Actualización Masiva).
- 240: Tanda 240: el nombre del local y su logo se ven en la cabecera del menú y en el título de la ventana, y se actualizan al guardar Configuración sin cerrar sesión (LogoDelNegocio compartido con el login).
- 239: Cuentas Corrientes: cuentas y movimientos a la mitad cada uno, fijos (sin división arrastrable). Cuentas a Pagar: abre con todas las compras; 'Solo con deuda' lo tilda quien quiera.
- 238: listados en dos renglones reales: Buscar, filtros, Limpiar y los botones propios (Stock bajo, etc.) van todos en la misma fila; abajo la botonera. 'Editar datos del cliente' deja de ser oscuro: el único botón oscuro por pantalla es la acción principal.
- 237: colores de movimientos de caja con un color por significado (un verde lo que entra, un rojo lo que sale, un azul apertura y cierre), igual en Control de Caja y en el Detalle; en los listados, los botones propios de la derecha quedan en una sola línea (Productos ya no muestra tres renglones).
- 236: jerarquía de botones: se quita el lila; 'Registrar Pago de Deuda' queda oscuro como 'Registrar Pago' y 'Reset Pass' como botón común. Auditoría/Logs: la columna Acción se muestra en castellano con mayúscula inicial, sin guiones bajos.
- 235: Auditoría / Logs: filas blancas y el color va solo en la columna Acción (rojo en bajas, ámbar en cambios de contraseña), misma regla que el resto del sistema.
- 234: Productos: la fila de stock bajo pasa a amarillo claro (igual que el botón y la celda); el botón 'Stock bajo', al activarlo, queda naranja con letra oscura en vez de marrón.
- 233: Productos, Proveedores y Usuarios: los botones propios de cada pantalla (Stock bajo/Por vencer/Actualización Masiva, Ver Historial, Reset Pass) suben a la derecha de la fila de filtros y 'Mostrar Inactivos' baja a la botonera, junto a Eliminar.
- 232: Cuentas a Pagar: 'Solo con deuda' baja a un segundo renglón junto a Registrar Pago, y 'Anular pago' pasa a la izquierda del recuadro de pagos.
- 231: Cuentas Corrientes: el botón Limpiar baja junto a los filtros de Tipo, Desde y Hasta de los movimientos; arriba queda solo la búsqueda de cliente.
- 230: Historial de Compras: el filtro Estado baja a un segundo renglón junto a Ver Detalle y Anular Compra; arriba quedan Buscar, fechas, Buscar y Limpiar.
- 229: Movimientos de Stock: el filtro Tipo ahora aplica al cambiarlo (antes no hacía nada) y baja a un segundo renglón junto a 'Ver Comprobante'; arriba quedan Producto, fechas, Buscar y Limpiar.
- 228: Historial de Ventas: el buscador filtra al escribir (sobre lo ya traído por fecha). Historial de Caja: filtros en un renglón y 'Solo con diferencia' + 'Ver Detalles' en otro, con espacio antes de la tabla, como Historial de Ventas.
- 227: Detalle de Caja: el Resumen queda todo en negro (títulos en negrita con dos puntos, importes sin negrita). En la columna Tipo, 'Venta efectivo' pasa a un verde distinto del 'Ingreso'.
- 226: Abrir Caja: el botón queda centrado. Detalle de Caja: en el Resumen el color va solo en el título (en negrita y con dos puntos) y el importe queda en negro, sin color ni negrita.
- 225: Abrir Caja: el botón pasa a oscuro con letras blancas, se quita el botón Cancelar (se cierra con la X) y el aviso amarillo; el bloqueo por caja de días anteriores queda en rojo.
- 224: Detalle de Caja: en el Resumen los datos cambian a Monto Inicio (azul), Ventas en efectivo (verde), Ingresos manuales (verde), Egresos (ámbar) y Monto Cierre (azul); la columna Tipo usa los mismos colores (egresos en ámbar) en el Detalle y en Control de Caja; el botón Abrir Caja pasa a oscuro con letras blancas.
- 223: Detalle de Caja: la cuenta del efectivo (apertura, ventas, ingresos, egresos, contado) va dentro de un recuadro 'Resumen', con el mismo estilo que 'Movimientos del turno'.
- 222: Cuentas Corrientes: la búsqueda de cliente filtra al escribir (sin botón Buscar) y los filtros Tipo, Desde y Hasta bajan al sector de movimientos, que es lo que filtran; también filtran al instante.
- 221: Cuentas a Pagar: se quita el botón Buscar (filtra al tipear) y el filtro pasa a 'Solo con deuda' marcado por defecto (muestra lo pendiente; al destildar ve todo, incluidas las pagadas).
- 220: búsqueda instantánea en Productos, Categorías, Clientes, Usuarios y Proveedores: la lista se filtra sola al escribir (y al elegir en los combos) y se quita el botón Buscar.
- 219: Detalle de Caja: la cuenta de arriba sin los puntos entre los datos y con más espacio, para que no quede amontonada.
- 218: Detalle de Caja reordenado: la cuenta del efectivo arriba en un renglón (sin recuadro), los movimientos en el medio y al pie una línea con Diferencia (izquierda), Observaciones (medio) y Efectivo esperado (derecha).
- 217: Historial de Caja con espacio entre la fila de filtros y la tabla; el buscador de Historial de Ventas queda sin el texto de ayuda adentro.
- 216: Cuentas a Pagar como el historial del proveedor: título 'Pagos de la compra seleccionada', sin la división arrastrable (las compras ocupan el espacio y los pagos van al pie) y con el saldo pendiente a la izquierda y el total a la derecha de la compra elegida.
- 215: Control de Caja: se quitan los textos chicos debajo de Entradas y Salidas; las tarjetas quedan solo con el título y el importe.
- 214: resumen rápido de Control de Caja como una cuenta que cierra sola: Estado · Inicio + Entradas − Salidas = En Caja, cada uno con su color; Entradas usa las ventas en efectivo brutas para que coincida con el efectivo esperado.
- 213: columna Tipo de Control de Caja y del Detalle de Caja con mayúscula inicial y en color: verde lo que entra, rojo lo que sale y celeste apertura y cierre.
- 212: Control de Caja: columna con fecha y hora, Monto en negro y Saldo sin negrita; Historial de Caja con 'Ver Detalles' en la fila de filtros; el Detalle de Caja se titula con la fecha de apertura, no con el número de turno.
- 211: Historial de Caja como Historial de Ventas: la lista queda con Operador, Apertura, Cierre, Diferencia y Estado; esperado y contado pasan solo al detalle, para no repetir los números.
- 209: Historial de Compras, Movimientos de Stock y Logs abren con el último mes, igual que Ventas y Caja.
- 208: sin columnas repetidas: Historial de Caja con esperado, contado y diferencia (la cuenta completa queda en el detalle); Movimientos de Stock sin Origen; Cuentas Corrientes sin Saldo Ant. y con descripción corta.
- 207: estados solo en letras de color (sin fondo ni filas pintadas) en Historial de Caja, Cuentas Corrientes y Cuentas a Pagar; tipos con mayúscula inicial y usuario con nombre completo en Cuentas Corrientes y Movimientos de Stock.
- 206: detalles: sin borde oscuro de foco en las tablas; el Detalle de Venta muestra solo el Total; en el de Caja, Observaciones muestra solo la nota del cajero.
- 205: historial del proveedor: sin compra elegida, abajo se ve lo que se le debe y lo comprado en total; al elegir una compra, lo de esa compra.
- 204: detalle de Historial de Caja igual a los demás: datos arriba, movimientos del turno, resumen con diferencia a la izquierda y efectivo esperado a la derecha.
- 203: un importe sin coma con punto de miles ("1.500", "12.500.000") se lee como miles, no como decimales.
- 202: detalles de venta, compra y proveedor del mismo tamaño (900 x 640); saldo pendiente a la izquierda y total a la derecha en una sola línea.
- 201: detalles de venta, compra y proveedor iguales: estado solo en letras de color, pagos de 3 filas fijas con saldo pendiente y total siempre en el mismo lugar; en el proveedor, los de la compra elegida.
- 200: saldo pendiente y total dentro del recuadro Pagos (Compras en el historial del proveedor), sin cuadro aparte.
- 199: moneda en formato argentino en mensajes y registros de compras, ventas, cuentas a pagar y cuentas corrientes, y en los montos sugeridos del Punto de Venta.
- 198: moneda en formato argentino en Cuentas Corrientes, Nueva Compra, Cuentas a Pagar, Apertura de Caja y Exportación.
- 197: detalles de venta, compra y proveedor: estado como badge, cuadro de totales (saldo pendiente y total) igual en los tres, "Devolver ítem seleccionado" con clic derecho y sin la columna "Se puede devolver".
- 196: Detalles de Venta y Compra con el estado en su color y el TOTAL a la derecha; Referencia oculta si está vacía; historial del proveedor con 'Proveedor:' arriba y el saldo a la derecha; Cuentas a Pagar sin 'Solo con saldo'.
- 195: Cuentas Corrientes con una sola fila de búsqueda (cliente, tipo y fechas) y el resumen con rótulos en negrita; Cuentas a Pagar e historial del proveedor sin avisos de selección; Detalle de Compra con TOTAL y saldo en una línea sin repetir; historial del proveedor sin el nombre repetido y con el saldo al pie.
- 194: Cuentas Corrientes: resumen fijo en cero sin cuenta elegida; Cuentas a Pagar e historial del proveedor arrancan sin fila marcada; fila elegida siempre celeste; historial del proveedor con un solo Estado, montos con formato y sin botón Cerrar.
- 193: Estados con mayúscula inicial en todo el sistema; Cuentas a Pagar: check sin negrita y Anular pago junto a la tabla de pagos; Cuentas Corrientes: resumen en la fila de filtros y vacío sin cuenta elegida.
- 192: Estados sin negrita en todo el sistema (solo color); Cuentas a Pagar con un solo Estado; Historial de Caja muestra Ingresos y Egresos.
- 191: Detalle de Venta con Pagos (fecha, forma, monto, referencia) y TOTAL, igual que el Detalle de Compra; tabla de Pagos sin crema en los dos.
- 190: Detalles de Venta y Compra: títulos de columna en crema (no la línea de arriba), rótulos Cliente/Estado/Proveedor/Factura/Fecha en negrita y Devolver ítem oscuro.
- 189: Historial de Compras recupera Ver Detalle y Anular Compra; detalles con franja crema arriba; Detalle de Compra sin 'Pagado' repetido; títulos de columnas del carrito en negrita.
- 188: Detalles de Venta y Compra sin botón Cerrar (está la X); Devolver ítem arriba; cabecera de compra en una línea; columna Producto más ancha; se quitan las leyendas de estados de los historiales.
- 187: Ventas: estado Vigente/Anulada con leyenda en el historial y en el detalle; Detalle de Compra con cuadro de Pagos (forma, monto, fecha), lo pagado y el saldo pendiente, y montos con formato.
- 186: Historial de Ventas: pago mixto se ve Mixto y Buscar busca por lo que se ve (número, cliente, total, estado, pago, usuario); Detalle de Venta sin el número repetido, columnas Cantidad / Devuelto / Se puede devolver y montos con formato.
- 185: Sin línea de estado bajo el vuelto/saldo en Venta y Compra; Historial de Compras con un solo Estado (Pagada, Pago parcial, Sin pagos, Cancelada) en colores y con leyenda; una cancelada ya no dice Pagada; carrito sin barra horizontal.
- 184: Carrito igual en Venta y Compra (CarritoDeProductos): buscador, Nuevo y Limpiar carrito en una fila, columnas Producto/Cantidad/Precio u./Subtotal; sin 'Falta cobrar/asignar'; Historial de Compras: rojo solo las deudas, canceladas en gris.
- 183: Nueva Compra como el Punto de Venta: renglones con − cantidad + y X, el mismo producto suma 1, Limpiar en vez de Quitar seleccionado, forma A cuenta (deuda con el proveedor) y Registrar solo cuando las formas cubren el total.
- 182: Reportes vuelve a abrir (producto con controla vencimiento vacío); el alta rápida guarda controla stock y vencimiento, con migración para los ya cargados; POS sin Cancelar Venta y Vaciar pasa a Limpiar carrito.
- 181: Lo último cargado arriba en Productos, Categorías, Proveedores, Clientes, Usuarios y Cuentas Corrientes; al crear o editar, la fila queda elegida y a la vista.
- 180: Venta y Compra con la misma columna de cobro: pie fijo (abonado, vuelto/saldo y botón), botón apagado hasta que haya algo para cobrar o registrar, sin Efectivo automático, descuento siempre a la vista; carrito y compra con lo último arriba; Compra sin Observaciones; una pantalla que falla al abrir ahora avisa.
- 179: Punto de Venta: la columna de cobro con el mismo diseño que Nueva Compra (ColumnaDeCobro compartida), descuento solo en %, Efectivo ya marcado con el total, VUELTO/FALTA y sin cobro implícito; Compras sin botón Cancelar.
- 178: Nueva Compra: formas de pago chicas como en el POS (con X visible y montos que se reajustan solos), aviso de que lo no pagado queda como deuda en Cuentas a Pagar, costo unitario precargado y montos con formato.
- 177: lo que esta en uso no se desactiva, ni por el boton ni por la ficha: categoria con productos activos, proveedor con productos activos o deuda, usuario uno mismo o con caja abierta (validarQueSePuedaDesactivar en cada service). Suite 331
- 176: categorias y proveedores desactivados ya no se ofrecen para elegir en la ficha de producto, el producto rapido y Nueva Compra (CategoriaService.findActivas, ProveedorService.findActivos); un producto que ya tenia uno desactivado lo sigue mostrando. Suite 327
- 175: POS: el monto sugerido de una forma de pago se reajusta solo al quitar otra forma o al cambiar su monto (antes Fiado quedaba con el faltante viejo); lo tipeado a mano no se pisa. Test nuevo, suite 325
- 174: menu lateral: con pocos modulos (vendedor) la lista queda arriba y Cerrar Sesion abajo de su tamano (lineas separadoras y boton con alto fijo); anular una venta ya anulada avisa como Atencion
- 173: comentarios, README y GUIA-EXPOSICION al dia: GestorDePermisos, EntidadBase, BaseDeDatos, exigirPermiso, enums AccionAuditoria y Modulo, excepciones estandar; ejemplos de codigo de la guia iguales al codigo real; 324 tests
- 172: nombres: PermissionManager pasa a GestorDePermisos (instancia, tienePermiso, permisosDe, olvidarPermisosDe; campos internos en castellano); Historial de ventas usa tienePermiso y se borra el alias hasPermission
- 171: nombres: UsuarioService.tienePermiso (antes hasPermission); lo usan Menu principal, Reportes, Exportacion y Detalle de venta
- 170: nombres: UsuarioService/UsuarioDAO.toggleActivo pasa a cambiarEstado (igual que en los otros services) y updatePrecioMasivoPorcentaje a actualizarPreciosPorPorcentaje
- 169: tests que faltaban: CategoriaServiceTest (5: nombre, repetido, desactivar, borrar, permiso) y ReporteYBackupServiceTest (4: permiso, rango, ruta con comillas en el .bat), con nombres unicos en vez de vaciar tablas compartidas. Suite 324
- 168: BaseDeDatos.leer en compras pendientes y lectura de configuracion: ningun DAO repite ya el abrir/try/cerrar (queda explicito solo el delete de cliente, que devuelve si borro)
- 167: BaseDeDatos.leer/enTransaccion en Usuarios (fuera sus ayudantes wrap y rollback), Auditoria, Configuracion, Cuenta Corriente y Movimientos de Stock (su save reutiliza save(mov, em))
- 166: BaseDeDatos.enTransaccion (todo o nada, con rollback y cierre en un solo lugar); lo usan los guardados, bajas y cambios de estado de Categorias, Productos, Proveedores y Clientes
- 165: ReporteDAO deja su copia de leer y usa BaseDeDatos.leer; mismas lecturas en VentaService, AuditoriaService y PermissionManager; fuera imports sin uso. Reportes identicos (257 filas)
- 164: BaseDeDatos.leer en los DAO de detalle y pagos de compra, auditoria, movimientos de cuenta corriente y de stock
- 163: BaseDeDatos.leer en los DAO de caja, cuenta corriente, pagos de venta y ventas (14 lecturas, -79 lineas)
- 162: infra/BaseDeDatos.leer (execute-around): las lecturas de Productos, Proveedores, Clientes, Categorias y Compras ya no repiten abrir/try/catch/cerrar (35 lecturas, -183 lineas)
- 161: MovimientoStock hereda de EntidadBase: las 20 entidades con id autonumerico comparten id e igualdad (unas -550 lineas en total, tandas 157-161)
- 160: Compra, CompraDetalle, CompraPago, CuentaCorriente y CcMovimiento heredan de EntidadBase
- 159: Venta, VentaDetalle, VentaPago, CajaTurno y CajaMovimiento heredan de EntidadBase
- 158: Usuario, Rol, Permiso, Configuracion y Auditoria heredan de EntidadBase (Permiso y Configuracion ganan igualdad por id)
- 157: model/EntidadBase (@MappedSuperclass): id e igualdad por id en un solo lugar; Categoria, Proveedor, Cliente y Producto heredan de ella (-138 lineas). Validado contra MariaDB, ABM identicas
- 156: exigirPermiso en Auditoria, Backup, Configuracion, Cuenta Corriente y el ultimo de Clientes: el unico throw de SinPermisoException del sistema queda en UsuarioService.exigirPermiso
- 155: exigirPermiso en Clientes, Compras, Cuentas a Pagar, Proveedores y Reportes
- 154: UsuarioService.exigirPermiso: el chequeo de permiso en una linea; lo usan Caja, Ventas, Productos, Categorias y el propio UsuarioService (20 de 36)
- 153: Montos.porcentaje (una sola cuenta de porcentaje con redondeo, la usan POS y VentaService); Historial de Ventas abre el detalle con la venta ya cargada (fuera la Venta armada con textos de la tabla y un campo sin uso). Suite 315
- 152: enum Modulo: cada pantalla del menu (grupo, titulo, atajo, permiso, encabezado, como se crea) en una linea; MainWindow arma menu, atajos y encabezados recorriendolo (fuera 6 metodos de grupo y la cadena de 13 instanceof, -180 lineas); el POS inicial solo se abre si el rol puede vender. Menu, pantallas, encabezados, F1/F2 y capturas identicos
- 151: Ventas, ResetPasswordEmergencia y Reporte de Stock auditan con el enum (suma EXPORTAR_REPORTE_STOCK_CSV/TXT con frase); AuditoriaService solo acepta AccionAuditoria: ya no se puede escribir un codigo suelto
- 150: Cuenta Corriente, Cuentas a Pagar, Productos, Proveedores y Usuarios auditan con AccionAuditoria
- 149: Caja, Categorias, Clientes, Compras y Configuracion auditan con AccionAuditoria (constantes del enum) en vez de texto suelto
- 148: enum AccionAuditoria: codigo y frase de cada accion en un solo lugar; Logs deja su switch de 50 casos; RESET_PASSWORD_EMERGENCIA ya tiene frase. AccionAuditoriaTest (4). Suite 314
- 147: molde ListadoAbm y ABM de Productos, Clientes y Categorias con SQLException en sus ganchos en vez de Exception
- 146: ningun service declara throws Exception (Usuario, Producto, Categoria pasan a SQLException); ABM de Usuarios y Proveedores igual
- 145: Cliente, Cuentas a Pagar, Cuenta Corriente, Compra y Venta declaran SQLException en vez de Exception (la firma dice que puede fallar la base; lo demas son reglas de negocio)
- 144: fuera los ultimos catches repetidos de permiso (Detalle de venta, Historial de ventas y compras); CategoriaService y ProveedorService declaran SQLException en vez de Exception
- 143: fuera catches repetidos (permiso y reglas de negocio) en Nueva Compra, POS, molde ABM, Cuentas Corrientes y Cuentas a Pagar: los resuelve UiErrores en un solo lugar. -30 lineas
- 142: UiErrores muestra toda regla de negocio (IllegalArgument/IllegalState) como aviso Atencion y no la registra como falla; Reportes y Apertura de caja dejan de mostrarlas en rojo; fuera catches repetidos en Historial de ventas y compras. UiErroresTest (2). Suite 310
- 141: CajaService con un solo metodo por pregunta (fuera alias hayCajaAbierta/isCajaAbierta, hayCajaAbiertaHoy, getTurnoActivoHoy); CajaTurno.seAbrioHoy; Apertura de caja con 1 consulta en vez de 3
- 140: una sola caja abierta a la vez: migracion con indice UNIQUE (reproducido: 2 aperturas simultaneas dejaban 2 cajas abiertas); asentar y aplicarMovimiento dejan de ser publicos
- 139: molde ListadoAbm y tabla del reporte de stock partidos; ya no quedan metodos de 80 lineas o mas (salvo la carga de datos demo)
- 138: pantallas largas partidas (login, producto rapido, ficha de producto, historial de proveedor); executeLogin pasa a ingresar; capturas identicas pixel a pixel
- 137: anular una venta con regla incumplida avisa como Atencion; se parten anularVenta, validarPrevioATransaccion, procesarVentaCompleta, autenticar, save de usuario y guardar de producto; CONVENCIONES.md al dia
- 136: ReporteDAO sin JDBC: caja, morosos y antiguedad del fiado con JPQL; reportes de ventas con em.createNativeQuery; README actualizado
- 135: chequeos de historial (usuario, cliente, producto) y CUIT repetido pasan de SQL nativo a JPQL sobre las entidades
- 134: venta_secuencia como entidad JPA (VentaSecuencia); VentaDAO numera con find + PESSIMISTIC_WRITE en vez de SQL nativo
- 133: permisos como entidad JPA (Permiso) y Rol con @ManyToMany por roles_permisos; PermissionManager lee con JPQL
- 132: tabla configuracion mapeada como entidad JPA (Configuracion); ConfiguracionDAO deja el JDBC y usa JPQL
- 131: arreglo encontrado en la prueba final: límite de crédito $0 = "sin tope" también al mostrar la cuenta. Todo cliente nace con límite 0 (sin tope) y la venta fiada ya lo trataba así, pero CuentaCorriente lo tomaba como crédito cero: un cliente que debía algo aparecía "EXCEDIDA" con disponible negativo. Ahora CuentaCorriente.tieneTope() es la única regla: sin tope, el disponible es null y nunca está EXCEDIDA; VentaService usa tieneTope()/getCreditoDisponible() en vez de repetir la cuenta; Cuentas Corrientes muestra "Sin tope" en Límite y Disponible. En MariaDB solo cambiaron las 3 cuentas con límite 0 (Diego Acosta pasa de EXCEDIDA a CON DEUDA); las 5 con límite real quedan iguales y un fiado que supera un límite real se sigue rechazando. CuentaCorrienteLimiteTest (4). Suite 307.
- 130: service, 3 de 3: CompraService.registrarCompra (130 → 65 líneas) partido en validarPrecios, calcularTotal, sumarAbonos, formaDePagoDeLaCompra, prepararCompraEnTransaccion y registrarPagosDeCompra; la transacción sigue en el método principal. Comparado línea por línea: la única parte reescrita es formaDePagoDeLaCompra (devuelve en vez de asignar una variable; misma regla). Probado en MariaDB con el código viejo y el nuevo: compra con pago parcial, a crédito, mixta y con dos pagos en efectivo (rechazada), iguales en total, saldo, forma, stock, caja y pagos. Suite 303.
- 129: service, 2 de 3: VentaService.devolverItem (139 → 53 líneas) partido en validarRenglonADevolver, registrarDevueltoYReponerStock, recalcularTotal, repartirReembolso y reembolsar; los 3 importes del reembolso (a la cuenta, en efectivo, por transferencia) viajan juntos en la clase RepartoDevolucion. Comparado línea por línea: la lógica es la misma. Probado en MariaDB con el código viejo y el nuevo: devolución en efectivo (stock +1, caja −.000), devolución fiada (deuda −.000) y rechazo por devolver de más, iguales. Suite 303.
- 128: service, 1 de 3: VentaService.procesarVentaCompleta (194 líneas) partido siguiendo sus propios pasos numerados: bloquearTurnoAbierto, prepararCabecera, bloquearProductos, guardarRenglonYDescontarStock, leerCuentaCorrienteBloqueada y registrarPagos. La transacción (begin/commit/rollback) sigue en el método principal y todos los pasos reciben el mismo EntityManager. Comparado línea por línea con la versión anterior: no falta ninguna línea de código, solo se agregaron las llamadas. Probado en MariaDB: venta en efectivo con ticket, venta fiada (deuda 2000 → 3000 y SALIDA de stock), POS con "1.500,00" y cierre de caja. Suite 303.
- 127: pantallas chicas, 6 de 6 (Proveedores y Theme): imports en vez de nombres completos. Con esto, en toda la capa de pantallas quedan 0 nombres de paquete completos en medio del código y 0 métodos con los nombres en inglés de antes (init/setup/load/handle/build/on…). Suite 303.
- 126: pantallas chicas, 5 de 6 (Vista previa del ticket, Nueva Compra, Clientes, Bloqueo por inactividad, TareaEnSegundoPlano): imports en vez de nombres completos. Sin cambios visibles. Suite 303.
- 125: pantallas chicas, 4 de 6 (Detalle de compra, Cambiar contraseña, Resumen del turno, FilaDeControles, Accesibilidad). Imports en vez de nombres completos y nombres en castellano (construirPantalla, cargarDetalles, cambiarContrasena). Sin cambios visibles: Detalle de compra y Cierre de caja iguales en MariaDB. Suite 303.
- 124: pantallas chicas, 3 de 6 (Detalle de venta, Categoría, Historial del proveedor, Productos y el callback de ProductoEditFrame). Imports en vez de nombres completos, nombres en castellano (construirPantalla, cargarDetalles, guardarCategoria) y el callback del formulario de producto pasa de onProductoGuardado/onCategoriaCreada/onProveedorCreado a alGuardarProducto/alCrearCategoria/alCrearProveedor. Sin cambios visibles: guardar un producto por el formulario real, las 4 ABM y el historial del proveedor, iguales en MariaDB. Suite 303.
- 123: pantallas chicas, 2 de 6 (Alta rápida de producto, Proveedor, Movimientos de Stock, Login, Cliente). Imports en vez de nombres completos (46 menos), imports sin uso fuera y nombres en castellano (construirPantalla, conectarEventos, cargarDatos, guardarProducto, guardarProveedor, guardarCliente). Sin cambios visibles: Movimientos de Stock (138 filas) y el mensaje de login con clave incorrecta, iguales con el código viejo y el nuevo en MariaDB. Suite 303.
- 122: pantallas chicas, 1 de 6 (Producto, Actualización masiva de precios, Usuario, Control de caja, Apertura de caja). Imports en vez de nombres completos (65 menos), imports sin uso fuera y nombres en castellano (construirPantalla, cargarDatos, guardarProducto, armarProductoDelFormulario, crearCategoria, aplicarAjuste, guardarUsuario, confirmarApertura…). Sin cambios visibles: por las pantallas reales en MariaDB, guardar un precio "2.500,00", editar el email de un usuario y abrir la caja con "1.500,00" dan lo mismo con el código viejo y el nuevo; Control de caja e Historial de caja, iguales. Suite 303.
- 121: el controller ya no depende de ninguna pantalla. Los 3 textos de error que el presenter tomaba de ui.soporte.UiErrores (sin conexión, ¿es falla de conexión?, sin permiso) pasan a util/MensajesDeError, que solo arma texto; "sin permiso" recibe si la base responde (el presenter lo pregunta con ventaService.hayConexion()). UiErrores queda con lo que abre ventanas y usa MensajesDeError; LoginFrame también. UiErroresConexionTest pasa a util/MensajesDeErrorTest (ya no necesita reemplazar un campo para simular la base caída). Ninguna capa de abajo (model, dao, service, controller, util, infra) importa ui. Suite 303.
- 120: VentaView pasa de ui a controller (MVP: la interfaz de la vista la define el presenter; ahora la pantalla depende del controller y no al revés). VentaPresenter ya no importa ninguna pantalla; solo quedan 3 textos de error de ui.soporte.UiErrores (anotado como pendiente). Historial de Ventas: el último "$0.00" escrito a mano pasa a Formato.moneda. Guía de exposición actualizada. POS real con "1.500,00" (presenter → vista) y Historial de Ventas iguales en MariaDB. Suite 303.
- 119: MainWindow, Usuarios y Exportación. construirSidebar (153 líneas) partido en armarCabecera, armarListaDeModulos, un método por grupo del menú (grupoOperacionDiaria, grupoCatalogo… grupoSistema) y armarTiraMenu; initUI → construirPantalla; en Exportación la misma convención (construirPantalla, ubicarComponentes, crearModelo, armarPanel…); imports en vez de nombres completos. Fuera los chequeos de rol/vendedor vacío ("N/A", "-", ""), que nunca se ejecutaban (columnas NOT NULL). Arreglo visible: POS y Nueva Compra arrancaban mostrando "$0.00" (con punto) hasta el primer cálculo; ahora "$0,00" con Formato.moneda, como el resto. Menú lateral idéntico con el código viejo y el nuevo para admin y para un vendedor; Exportación y Usuarios iguales en MariaDB. Suite 303.
- 118: quién hizo cada cosa se muestra igual en todas las pantallas: con el nombre completo. Pagos a proveedor (Cuentas a Pagar e Historial del proveedor) mostraban solo el nombre ("Administrador"), Control de caja el usuario ("admin"); ahora todos "Administrador Sistema", como Logs, Historial de Caja y el ticket. Además se borraron los chequeos de usuario vacío con "N/A"/"Sistema": usuario_id es NOT NULL con clave foránea en esas tablas, así que nunca se mostraban. Volcado en MariaDB: solo cambia la columna de usuario (5 filas); el resto, igual. Suite 303.
- 117: capa de pantallas, parte 3 (Movimiento manual de caja, Configuración, Cierre de caja, Reporte de Stock) y Theme. Imports en vez de nombres completos, imports sin uso fuera, nombres en castellano (construirPantalla, aceptarMovimiento, cerrarTurno; en Reporte de Stock los btn…ActionPerformed de NetBeans pasan a buscarProductos/limpiarFiltros/alExportarCsv/Txt y getFiltrosAplicados a describirFiltros), los 3 métodos de más de 80 líneas partidos (Movimiento: armarFormulario/armarBotones; Configuración: agregarDatosGenerales/agregarLogo/agregarRespaldo/armarBotonGuardar; Reporte de Stock: configurarVentana/armarFiltros/armarTabla/conectarEventos) y la resta contado − esperado de Cierre de caja, que estaba dos veces, en un solo método diferenciaCon. Fuera los 2 colores sin uso de Theme. Reporte de Stock (43 filas) y la diferencia del cierre con "1.500,00" iguales con el código viejo y el nuevo en MariaDB. Suite 303.
- 116: capa de pantallas, parte 2 (Historial de Compras, Reportes, Historial de Caja, Logs, Cuentas a Pagar). Imports en vez de nombres de paquete completos (238 menos), imports sin uso fuera, nombres en castellano con la convención de la 114 (construirPantalla, ubicarComponentes, conectarEventos, buscarCompras, pagarAlProveedor, anularPagoSeleccionado; en Logs, los nombres de NetBeans btn…ActionPerformed pasan a buscarRegistros/limpiarFiltros/alCambiarFiltro…), y los 3 métodos de más de 80 líneas partidos (Logs: configurarVentana, armarFiltros, armarTabla, conectarEventos; Historial de Compras: crearControles, crearTabla y la clase FilaCompraRenderer; Cuentas a Pagar: crearTablaDeCompras, crearTablaDePagos, crearControles). Sin cambios visibles: las tablas de las 5 pantallas (incluidos los 7 reportes de ventas y rentabilidad, 702 líneas) salen iguales con el código viejo y el nuevo en MariaDB. Suite 303.
- 115: el resto del error de montos con punto de miles. Cuentas a Pagar (pago a proveedor), Nueva Compra (costo unitario), Producto (precio y costo), POS (descuento) y Alta rápida de producto leían lo tipeado con new BigDecimal(texto.replace(",", ".")): "1.500,00" daba "Monto inválido". Ahora todos usan Formato.parsearImporte (ya testeado); los mensajes de error son los mismos. En la UI no queda ninguna lectura de montos por fuera de Formato. Probado en MariaDB con la pantalla real de Cuentas a Pagar: pagar "1.500,00" daba "Monto inválido" con el código viejo; ahora se registra y el saldo baja de $2.108 a $608. Suite 303.
- 114: capa de pantallas, parte 1 (POS, Nueva Compra, Cuentas Corrientes, Historial de Ventas). Error arreglado: POS y Nueva Compra tenían cada una su copia para leer el monto tipeado y no aceptaban el punto de miles ("1.500,00" se leía como 0: "Faltante" y COBRAR apagado); ahora usan Formato.importeOCero (+test). Además: imports en vez de nombres de paquete completos, nombres en castellano con la misma convención (construirPantalla, armarPanelIzquierdo, cargarDatos, buscarVentas…), y los métodos de más de 80 líneas partidos en pasos con nombre (POS: armarPanelCliente, armarCarrito, armarResumen, armarFormasDePago…; Cuentas Corrientes: armarBusquedaYAcciones, armarTablaDeCuentas, armarHistorial). Probado en MariaDB: POS con "1.500,00" da "Vuelto $500,00" (antes "Faltante"); Cuentas Corrientes e Historial de Ventas iguales fila por fila con el código viejo. Suite 303.
- 113: arreglos del diagnóstico final. Borrar un usuario revisaba solo ventas, auditoría y turnos de caja; ahora revisa las 11 referencias a usuarios (compras, pagos, caja, fiado, stock…), así un usuario que solo tiene, por ejemplo, un movimiento de stock da el mensaje "Desactivalo" en vez de un error de la base (reproducido con un test que fallaba con el código viejo). La guía de exposición nombraba presenter.agregarProducto, borrado en la 102: ahora dice buscarProductos/agregarProductoSeleccionado. Fuera una constante sin uso en Cuentas Corrientes y una línea redundante repetida en CompraService. UsuarioServiceBorradoTest (2). Suite 302.
- 112: el aviso de éxito ("Cambios guardados", "Cliente guardado", etc.) deja de ser el cartel oscuro de abajo que se iba solo y pasa a ventana "Listo" con "Aceptar", como los demás avisos. Un solo archivo (Avisos.exito) cambia los 18 lugares; −30 líneas del cartel. En el punto de venta la ventana del ticket ya confirma la venta, así que el aviso aparte solo sale si no hubo ticket (no se abren dos ventanas por venta). AvisosTest reescrito. Suite 300.
- 111: auditoría por capa, parte 12 (fin del model): fuera get/setFechaCreacion de Rol y Usuario, VentaDetalle.setDescuentoPorcentaje y CompraDetalle.descripcion (nadie la llenaba, así que la línea de Detalle de compra que la usaba nunca corría). El detector da 0 accesores sin uso en todo el model. Detalle de compra, Exportación y Usuarios comparados en MariaDB con el código viejo: iguales. Suite 301.
- 110: auditoría por capa, parte 11 (fechas de alta sin uso): fuera get/setFechaCreacion de Categoria, Proveedor, Producto y Cliente, get/setFechaActualizacion de Producto y getFechaCreacion/getFechaUltimaCompra de CuentaCorriente y Cliente. Los campos quedan: son columnas de la tabla. Probado en MariaDB: las 4 ABM abren con sus datos y guardan una edición. −19 líneas. Suite 301.
- 109: auditoría por capa, parte 10 (model de caja, stock, fiado y auditoría): fuera CajaTurno.usuarioId y CajaMovimiento.usuarioId (@Transient de relleno), los accesores de monto_transferencias (columna que el sistema no usa; se sigue guardando en cero), CcMovimiento.setCcId/setVentaId/setUsuarioId/getCuentaCorriente, los setters de MovimientoStock (se arma completo en el constructor) y 3 accesores de Auditoria. Probado en MariaDB: ingreso, egreso, venta fiada, cierre con diferencia, Movimientos de Stock y Logs. −58 líneas. Suite 301.
- 108: auditoría por capa, parte 9 (model de ventas y compras): fuera los campos de relleno @Transient que repetían el id de una relación (Venta.usuarioId, VentaPago.ventaId, Compra.usuarioId, CompraPago.compraId/usuarioId, CompraDetalle.compraId/precioCosto), sus getters/setters, 2 constructores sin uso y otros 6 accesores que nadie llamaba. Probado en MariaDB: venta con ticket y compra con pago parcial; Historial de Compras y Cuentas a Pagar iguales con el código viejo y el nuevo. −82 líneas. Suite 301.
- 107: auditoría por capa, parte 8 (feature envy): Exportación usa Producto.getNombreCategoria/getNombreProveedor; Usuarios usa Usuario.getNombreCompleto (ya no muestra "Ana null" si falta el apellido). Borrado Venta.limpiar, sin uso. En el código ya no queda ninguna pantalla armando el nombre de categoría, proveedor o usuario por su cuenta. Exportación y Usuarios comparados fila por fila en MariaDB: iguales. Suite 301.
- 106: auditoría por capa, parte 7 (feature envy): Compra.getNombreProveedor(). Historial de Compras, Detalle de compra, Cuentas a Pagar y CompraService dejan de armar el nombre por su cuenta; los 4 textos distintos ("Sin Prov.", "S/P", "-") quedan en "Sin proveedor". Historial de Compras y Cuentas a Pagar comparados fila por fila en MariaDB: iguales. Suite 301.
- 105: auditoría por capa, parte 6 (feature envy): Producto responde lo suyo: getNombreCategoria/getNombreProveedor ("Sin categoría"/"Sin proveedor"), getMargen/getMargenPorcentaje, getValorEnStock y getEstado. Reportes (Rentabilidad), Reporte de Stock y Productos dejan de calcularlo por su cuenta. Borrados Producto.getDiasParaVencer y VentaDAO.findAll (sin uso). Visible: en Productos, un producto sin categoría o proveedor dice "Sin categoría"/"Sin proveedor" en vez de quedar en blanco; stock negativo figura SIN STOCK. Rentabilidad y Reporte de Stock comparados fila por fila en MariaDB: iguales. ProductoTest nuevo (5). Suite 301.
- 104: auditoría por capa, parte 5 (services con métodos que solo usaban los tests o nadie): CompraService.findAll; CuentaCorrienteService findByCliente, findById, delete y registrarMovimiento (con validarLimiteCredito y 5 métodos de CuentaCorrienteDAO que quedaron sin uso); CajaService.calcularDiferencia; VentaService.findAll. Los tests que los usaban pasan al camino real (aplicarMovimiento, resumirTurno, findByFecha). −306 líneas. Suite 296 (se fue el test de permiso de findAll; findByFecha prueba el mismo permiso).
- 103: auditoría por capa, parte 4 (búsquedas sin uso): ProductoService y ProductoDAO findByNombre/findByCodigoBarras, ProveedorService findByNombre/buscar con ProveedorDAO.findByName, ClienteService.findByNombre. Comentario de ProductoDAO que nombraba pantallas que ya no existen (ControlStockFrame, QuickSearchFrame). −105 líneas. Suite 297.
- 102: auditoría por capa, parte 3 (configuración, sesión, controller): borrado ConfiguracionService/ConfiguracionDAO.findAll y findAllAsMap con el modelo ConfiguracionItem (la pantalla de Configuración lee cada opción con getInt/getString), SesionActual.getUsuarioId/getUsername y VentaPresenter.agregarProducto (el POS usa agregarProductoSeleccionado). −177 líneas, sin cambios visibles. Suite 297.
- 101: auditoría por capa, parte 2 (dao e infra): borrado código que nadie llamaba. ClienteDAO.findByNombre, CompraDAO.delete, CuentaCorrienteDAO.findDeudasVigentes con su clase DeudaVigente, MovimientoStockDAO.findAll y PermissionManager.getUserRoles. −200 líneas, sin cambios visibles. Suite 297.
- 100: auditoría por capa, parte 1. El texto del ticket pasa a `service/TicketTexto` (antes el service importaba `ui.soporte.TicketPrinter`: capa invertida); `TicketPrinter` queda solo para imprimir. VentaService usa `usuario.isAdmin()` en vez de repetir 3 veces la cadena getRol().getNombre(), y pierde `diasPlazoFiado` (copia sin uso). Nombres en castellano y completos. Ticket idéntico antes y después (comparado en MariaDB). Suite 297.
- 99: el ticket muestra el precio unitario cuando un renglón tiene 2 o más unidades (línea "3 x $1.000,00" debajo del renglón); con 1 unidad queda igual. Test nuevo TicketPrinterTest (2). Probado con un ticket real en MariaDB. Suite 297.
- 98: las ventas quedan en Movimientos de Stock (antes solo compras y ajustes). Cada renglón vendido es una SALIDA ("Venta V-…", stock antes y después); anular y devolver son ENTRADA ("Anulación venta V-…" / "Devolución venta V-…"). Todo en la misma transacción de VentaService. Las ventas viejas de la base no tienen movimiento (se registra de acá en adelante). Probado en MariaDB: venta de 2 → SALIDA 6 → 4. Suite 295.
- 97: Productos pasa al molde ListadoAbm (combo Categoría como filtro extra; Stock bajo, Por vencer y Actualización Masiva como acciones de pantalla; colores de alerta por fila con el gancho fondoDeFila; columnas tipadas para ordenar). Los 5 ABM quedan sobre un solo molde: de 2.293 a 1.046 líneas, sin DialogoBaja, doble clic ni Buscar/Limpiar repetidos. Guía: Template Method agregado. Suite 294.
- 96: Clientes pasa al molde ListadoAbm (de 378 a ~85 líneas). "Mostrar Inactivos" ahora suma los inactivos a la lista, como en el resto (antes mostraba solo los inactivos y sin columna Estado). Probado en pantalla: desactivar y reactivar un cliente.
- 95: Proveedores (Ver Historial = acción de fila) y Usuarios (Reset Pass = acción de fila) pasan al molde ListadoAbm; ganan Reactivar. Limpiar del molde también destilda "Mostrar Inactivos". Usuarios decía "Filtrar:"; ahora "Buscar:" como el resto. Probado en pantalla: reactivar un usuario desde la tabla.
- 94: nuevo molde común de los ABM, `ui/soporte/ListadoAbm` (patrón Template Method): filtros (Buscar, Limpiar, Mostrar Inactivos), botonera (Nuevo, Eliminar/Reactivar, ayuda de doble clic, acciones de fila y de pantalla), tabla (id oculto, etiqueta de estado, filas inactivas con tinte, botones grises hasta elegir), doble clic para editar, baja con DialogoBaja y el mismo manejo de errores. Cambiar algo de los ABM es tocar un archivo. Categorías ya usa el molde (de 349 a ~110 líneas) y suma Reactivar. Probado en la pantalla real (reactivar una categoría de prueba). 3 tests nuevos (294).
- 93: Reportes → Fiado: "Refrescar" pasa a "Buscar" como en el resto. Borrado CuentaCorrienteService.ResumenVencidas (no lo usaba nadie). La columna auditoria.ip_address queda (ya estaba oculta en Logs; sacarla de la base no aporta).
- 92: colores sueltos a Theme en Usuarios, Resumen de turno, Movimiento manual de caja, Avisos y Proveedores. Ya no queda ningún Color.X ni new Color( fuera de Theme (verificado con grep): todos los colores se cambian en un solo archivo.
- 91: colores sueltos a Theme en Categorías, Clientes, Control de Caja, Apertura de Caja y Cuentas a Pagar.
- 90: colores sueltos a Theme en Historial de Caja, Historial del proveedor, Movimientos, Historial de Compras y Login.
- 89: colores de botón propios en Theme (BTN_PELIGRO_*, BTN_INFO_*, BTN_AVISO_*, BTN_POSITIVO_*, BTN_LILA_*): cambiar el rojo de todos los Eliminar es tocar una línea sin afectar las etiquetas rojas. Colores sueltos (Color.WHITE/BLACK/GRAY/RED) reemplazados por los de Theme en Productos, POS, Cierre de Caja y Cuentas Corrientes.
- 88: instalación desde cero probada en MariaDB: con solo schema.sql la primera venta fallaba ("venta_secuencia doesn't exist"); es la única migración que falta en el esquema. README corregido: el paso de la migración de la secuencia va en toda instalación nueva (decía que no iba ninguna). Probado: schema + migración → venta V-00000001 OK; sin la migración → el error.
- 87: cosas que no cerraban: el POS decía "deuda vencida" ante cualquier deuda (ahora "deuda pendiente"); Cuentas Corrientes muestra Saldo Ant./Nuevo con formato de plata y filtra con selector de fecha (rango automático desde el primer movimiento); Ventas sin la columna Tipo (siempre VENTA/N/A); Clientes muestra "Activo" como el resto; Nueva Compra vacía ya no dice "Queda todo a deber".
- 86: los botones rojos (Eliminar, Anular) se veían cuadrados porque usaban un borde propio de Swing; ahora el marco rojo lo dibuja FlatLaf (FlatLaf.style) y tienen las mismas esquinas redondeadas y el mismo alto que los demás.
- 85: Usuarios, Proveedores, Categorías y Productos: los botones de fila ya se desactivaban al soltar la fila, pero arrancaban activos; ahora arrancan grises. Con esto la regla es la misma en todas las pantallas. Verificado con capturas sin fila y con fila elegida en las 9 pantallas.
- 84: botones de fila grises hasta elegir una fila también en Clientes (Eliminar/Reactivar), Historial de Caja (Ver Detalles), Historial de Compras (Ver Detalle, Anular Compra), Cuentas Corrientes (Configurar Límite, Registrar Pago de Deuda) y Ventas (Ver Detalle / Devolver, además con permiso). Antes estaban siempre activos y avisaban al apretar.
- 83: ajuste de colores pedido por Sofia: nuevo lila para Reset Pass y Registrar Pago de Deuda; oscuro para Ver Ticket y Editar datos del cliente; azul para Actualización Masiva y Configurar Límite/Estado. Retiro de caja sigue amarillo. 1 test nuevo (291).
- 82: anular una venta no quedaba en la auditoría (el registro lo hacía la pantalla y no siempre). Ahora lo hace VentaService.anularVenta después del commit, con la acción ANULAR_VENTA (antes "UPDATE"). Logs muestra una frase para cada acción (también activar/desactivar de productos, clientes, categorías y proveedores, que salían como código). 1 test nuevo (290).
- 81: Auditoría completa: quedan registrados activar/desactivar usuario (con su nombre), el inicio de sesión, los pagos a proveedor y su anulación, los ingresos y retiros manuales de caja y los cambios de Configuración (solo lo que cambió; las rutas sin su valor). 4 tests nuevos.
- 80: Compras: N° de factura obligatorio y sin repetir para el mismo proveedor (las anuladas no cuentan; CompraDAO.existeFactura). Después de registrar, la pantalla no se cierra: queda vacía para otra compra, con el proveedor elegido. Borrado CompraService.resumirSaldos (sin uso). Probado manejando la pantalla real. 2 tests nuevos (285).
- 79: sin conteo ni etiqueta amarilla en Ventas, Caja, Compras y Reporte de Stock (el TXT del reporte conserva sus estadísticas). Ningún listado tiene conteo; solo Cuentas Corrientes muestra Saldo · Límite · Disponible del cliente elegido. Borrado CajaService.resumirDiferencias (quedó sin uso).
- 78: una regla de color para los botones de todas las pantallas (Theme.variantForText): rojo borrar/anular, oscuro Nuevo/Registrar/Guardar, azul Ver/Exportar/Imprimir, amarillo Reset Pass, blanco Buscar/Limpiar/Cancelar. Sin botón Editar en Productos y Clientes (doble clic, como el resto). Buscar y Limpiar en Cuentas Corrientes (antes "Actualizar" y "Aplicar filtros") y en Cuentas a Pagar; Cuentas a Pagar sin conteo. 4 tests nuevos (283).
- 77: sin conteo en Movimientos de Stock y Proveedores. El conteo queda solo donde informa plata o algo a revisar (Ventas, Caja, Compras, Cuentas a Pagar, Cuentas Corrientes, Reporte de Stock).
- 76: sin conteo en Usuarios, Clientes, Productos (el número sigue en "Stock bajo (N)") y Categorías; Auditoría / Logs sin la etiqueta amarilla ni el conteo (el tope de 500 sigue: se achica el rango de fechas).
- 75: documentación ordenada. Una sola guía (`GUIA-EXPOSICION`) con ABM, desactivados, cómo
  está hecho y cómo leer el código. Se borraron las demás guías. PROGRESO resumido.
- 74: guion de defensa (ya integrado a la guía).
- 73: desactivar un producto con stock se rechaza también desde la ficha y desde el botón.
- 72: no se vende un producto ni a un cliente desactivado.
- 66–69: barra común arriba de los listados, controles del mismo alto, conteo a la derecha.
