# Progreso KiosMar

Resumen del proyecto en una página. El detalle de cada cambio (qué se tocó, cómo se probó, con
qué números) está en el historial de Git: cada tanda es un commit en una rama `soso/tanda-N`.

## Cómo se trabajó
- Iteraciones cortas ("tandas"), de hasta 5 archivos de producción cada una, con un objetivo por
  tanda y prioridad decidida por Sofia (backlog estilo Scrum).
- Cada tanda: compila, corre la suite completa (H2 en memoria; los tests de pantalla con
  `xvfb-run`), se verifica contra MySQL/MariaDB real cuando toca la base, y termina con una
  checklist para que Sofia la pruebe en su PC antes de unirla a `main`.
- Reglas de trabajo para la IA: `AGENTS.md`.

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
  Algunas consultas de MySQL (`ReporteDAO`, `ConfiguracionDAO`, la racha de
  `CuentaCorrienteDAO`) quedan fuera de la suite H2 y se verifican a mano.
- **Diseño:** FlatLaf. Listados con la barra común arriba (`BarraResumen` + `FilaDeControles`):
  filtros, botones del mismo alto y el conteo a la derecha. Nada debajo de la tabla. Menú lateral
  que se oculta.
- **Desactivados:**
  - no se vende un producto ni a un cliente desactivado (control en el POS y en el service);
  - un producto con stock no se desactiva;
  - nada con historial se borra: se desactiva.
- **Tests:** 303, todos en verde.
- **Documentación:** una sola guía, `docs/GUIA-EXPOSICION.md`, para la defensa.

## Pendiente
- **Antes de instalar desde cero:** seguir el README (schema.sql + migración de la secuencia de ventas + usuario `kiosmar_app`). Pendiente de fondo: regenerar `schema.sql` desde la base real para que ya traiga `venta_secuencia`.
- **Producción:** usar el usuario `kiosmar_app` (migración `2026-09-24_...`) en vez de root, y
  dejar MySQL escuchando solo en la PC (localhost).
- **dependency-check:** correrlo de punta a punta con una `NVD_API_KEY` y revisar todo lo que
  dé CVSS ≥ 7.
- **Mejoras propuestas (no hechas):**
  - anonimizar a un cliente con historial (Ley 25.326);
  - control de versión (`@Version`) para dos fichas editadas a la vez;
  - quitar la columna `auditoria.ip_address`, que no se usa;
  - escapar los textos libres que se muestran en tablas;
  - Historial de Caja hace una consulta por turno (N+1).

## Decisiones
- Sofia decide y une a `main`. La IA trabaja solo en sus ramas `soso/...`.
- La contraseña "admin" de la base de demo es a propósito para la presentación, no para
  producción.

## Últimas tandas
Se agrega una línea por tanda nueva.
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
