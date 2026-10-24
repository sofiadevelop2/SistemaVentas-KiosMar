# Guía para la exposición — KiosMar

Material de estudio para defender el sistema frente a quien pregunte por el código. Cada
término está explicado con un ejemplo **de este proyecto**, para que puedas abrir el archivo y
mostrarlo. Leela en orden: primero la arquitectura, después el recorrido de una venta y
recién después el glosario.

---

## 1. La arquitectura en un minuto

> "KiosMar es una aplicación de escritorio en Java 17, con pantallas en Swing (con el tema
> FlatLaf) y base de datos MySQL. Está organizada **en capas**: cada capa tiene una sola
> responsabilidad y sólo habla con la de abajo."

```
ui            → pantallas (Swing). Muestran y capturan datos. No tienen reglas de negocio.
controller    → VentaPresenter: la lógica de la pantalla de venta, separada de Swing.
service       → reglas del negocio y transacciones (VentaService, CajaService...).
dao           → acceso a la base: consultas JPA. Sin reglas.
model         → las entidades (Venta, Producto, Cliente...): datos que se guardan en tablas.
```

Además hay paquetes de apoyo:

| Paquete | Qué tiene | Ejemplo |
|---|---|---|
| `constants` | Valores fijos y enums (`MedioPago`, `Permisos`, `EstadoVenta`) | `MedioPago.EFECTIVO` |
| `session` | El usuario logueado (`SesionActual`) | `SesionActual.getUsuario()` |
| `ui/soporte` | Ayudas de pantalla: colores, avisos, errores, tareas en segundo plano | `Theme`, `UiErrores` |
| `infra` | Conexión a la base y permisos | `HibernateUtil`, `PermissionManager` |
| `util` | Funciones puras (no guardan estado ni tocan la base) | `Formato`, `Fechas`, `Montos` |
| `herramientas` | Programas de consola (datos de prueba, crear admin, resetear clave) | `CargarDatosDemo` |

**Por qué en capas:** si mañana cambia la pantalla, no se toca la regla de negocio; si cambia
la base, no se tocan las pantallas. Cada clase tiene un solo motivo para cambiar (SRP).

**Base de datos:** `database/schema.sql` crea todo; los cambios posteriores van en
`database/migrations/` con fecha en el nombre (por ejemplo
`2026-10-21_cuenta_corriente_para_todo_cliente.sql`), así se sabe qué se cambió y cuándo.

---

## 2. Recorrido de una venta, de punta a punta

Es lo más probable que te pidan. Seguilo con los archivos abiertos.

1. **Arranque** — `ui/LoginFrame.java`, método `main`:
   - `Theme.installLookAndFeel()` instala FlatLaf (el aspecto moderno);
   - `SwingUtilities.invokeLater(...)` crea la ventana en el hilo de Swing (EDT, ver glosario);
   - se crea `UsuarioService` "a mano" y se le pasa al `LoginFrame` (inyección por constructor).
2. **Login** — `UsuarioService` compara la clave con el hash BCrypt guardado. Tras 5 intentos
   fallidos la cuenta se bloquea unos minutos. Si está bien, `SesionActual.iniciar(usuario)`.
3. **Pantalla de venta** — `ui/PointOfSaleFrame.java` implementa la interfaz `ui/VentaView.java`.
   Cuando el cajero escanea un código, la pantalla le avisa al presenter:
   `presenter.agregarProducto(codigo)`.
4. **El presenter decide** — `controller/VentaPresenter.java`. No usa Swing: le habla a la
   pantalla sólo a través de `VentaView` (`view.actualizarCarrito(...)`,
   `view.mostrarError(...)`). Por eso se puede testear sin abrir ventanas
   (`VentaPresenterSinConexionTest`).
5. **Pagos** — los botones de medio de pago salen de `MedioPago.paraVentas()`. Lo tipeado se
   arma con `ArmadoPagos.armar(total, pagos)`: el efectivo se toma hasta lo que falta (el resto es
   vuelto), y si no se cubre el total no se puede cobrar.
6. **COBRAR** — `VentaPresenter.finalizarVenta()`:
   - chequea que haya carrito;
   - `ventaService.hayConexion()`: si la base no responde avisa al instante, sin congelar;
   - llama a `ventaService.procesarVentaCompleta(venta, usuario)`.
7. **El service hace todo en UNA transacción** — `service/VentaService.java`,
   `procesarVentaCompleta`:
   - verifica el permiso `Permisos.VENTAS_NUEVA` (si no, `SinPermisoException`);
   - `em.getTransaction().begin()`;
   - bloquea el turno de caja (que siga abierto) y los productos, siempre en el mismo orden
     (evita *deadlocks*, ver glosario);
   - guarda la venta y sus renglones, descuenta stock (si no alcanza, se cancela todo);
   - registra los pagos: el efectivo entra a la caja con `CajaService.asentar(...)`, el fiado
     suma deuda con `CuentaCorrienteService.aplicarMovimiento(...)`;
   - `commit()`. Si algo falla, `rollback()`: **o se guarda todo, o nada**.
8. **Ticket** — el service devuelve el texto; la pantalla lo muestra
   (`TicketPreviewDialog`) y se puede imprimir (`TicketPrinter`).

Frase para cerrar: *"La pantalla no sabe de base de datos y la base no sabe de pantallas; la
regla de negocio vive en un solo lugar: el service."*

---

## 3. Glosario (las palabras que te van a preguntar)

### Java básico

| Término | Qué es | Dónde está en KiosMar |
|---|---|---|
| **Clase / objeto** | La clase es el molde; el objeto, cada cosa creada con `new`. | `new VentaService()`; cada venta es un objeto `Venta`. |
| **Paquete** (`package`) | Carpeta lógica que agrupa clases. | `com.kiosco.service`, `com.kiosco.ui.soporte`. |
| **`import`** | Permite usar una clase de otro paquete por su nombre corto. | `import com.kiosco.util.Formato;` |
| **`public` / `private`** | Quién puede usar el método o campo. `private`: sólo la propia clase. | Los campos de `MedioPago` son `private final`. |
| **`static`** | Pertenece a la clase, no a un objeto: se usa sin `new`. | `Formato.numero(...)`, `HibernateUtil.getEntityManager()`. |
| **`final`** | No se puede cambiar (variable) ni heredar (clase). | `public final class SesionActual`. |
| **Constructor** | Método que se ejecuta al hacer `new`; inicializa el objeto. | `VentaPresenter(VentaView view, Usuario usuario, ...)`. |
| **Interfaz** (`interface`) | Contrato: lista de métodos sin implementar. Quien la implementa promete tenerlos. | `VentaView`; `PointOfSaleFrame implements VentaView`. |
| **Herencia** (`extends`) | Una clase toma todo de otra y agrega lo suyo. | Las pantallas `extends JFrame` o `JDialog`. |
| **`enum`** | Lista cerrada de valores con nombre; en Java pueden tener campos y métodos. | `MedioPago { EFECTIVO, TRANSFERENCIA, FIADO }`. |
| **Excepción** | Objeto que representa un error; se "lanza" (`throw`) y se "atrapa" (`try/catch`). | `throw new IllegalStateException("Stock insuficiente...")`. |
| **Excepción propia** | Una clase de error del negocio. | `SinPermisoException`. |
| **`try / catch / finally`** | Intentar, atrapar el error, y hacer algo siempre (pase lo que pase). | En los service: `finally { em.close(); }`. |
| **`BigDecimal`** | Número decimal exacto. `double` redondea mal con plata (0,1+0,2 ≠ 0,3). | Todos los importes: `getTotalFinal()`, `Montos`. |
| **`List`, `Map`** | Colecciones: lista ordenada / pares clave→valor. | `List<VentaDetalle>`, `Map<Integer, List<VentaPago>>`. |
| **Genéricos** `<T>` | Indican el tipo que guarda una colección o método. | `List<Producto>`; `TareaEnSegundoPlano.ejecutar(...)` con `<T>`. |
| **Lambda** `x -> ...` | Función corta escrita en el lugar. | `SwingUtilities.invokeLater(() -> ...)`. |
| **Stream** | Procesar colecciones en cadena (filtrar, mapear, ordenar). | En `procesarVentaCompleta`: `.map(...).distinct().sorted()`. |
| **Anotación** `@Algo` | Etiqueta con información para el compilador o una librería. | `@Entity`, `@Test`, `@Override`. |
| **`null`** | "No hay objeto". Usarlo sin chequear da `NullPointerException`. | `if (venta.getCliente() != null)`. |

### Base de datos y JPA

| Término | Qué es | Dónde |
|---|---|---|
| **JDBC** | La forma básica de Java de hablar con una base. | `HibernateUtil.baseResponde()` usa JDBC directo para un ping rápido. |
| **ORM** | Traduce objetos Java ↔ filas de tablas, para no escribir SQL a mano. | Hibernate. |
| **JPA** | El estándar de Java para ORM (las anotaciones `@Entity`...). | Todo `model/`. |
| **Hibernate** | La implementación de JPA que usamos. | Configurado en `infra/HibernateUtil`. |
| **`@Entity` / `@Table`** | "Esta clase se guarda en esta tabla". | `Venta` → tabla `ventas`. |
| **`@Id`, `@Column`** | Clave primaria / columna. | `@Column(name = "numero_venta")`. |
| **`@ManyToOne` / `@OneToMany`** | Relaciones: muchas ventas → un cliente; una venta → muchos renglones. | `Venta` ↔ `VentaDetalle`. |
| **EntityManager** (`em`) | La "conversación" con la base: buscar, guardar, transacciones. | `HibernateUtil.getEntityManager()`. |
| **Transacción** | Grupo de operaciones que se confirman juntas (`commit`) o se deshacen juntas (`rollback`). | Toda venta, anulación o devolución. |
| **Bloqueo** (`PESSIMISTIC_WRITE`, "FOR UPDATE") | Reservar una fila mientras dura la transacción, para que otra no la cambie al mismo tiempo. | Turno de caja, productos y cuenta corriente al vender. |
| **Deadlock** | Dos transacciones se esperan mutuamente. Se evita bloqueando siempre en el mismo orden. | Orden fijo: turno → productos (por id) → cuenta corriente. |
| **JPQL / consulta parametrizada** | Consulta sobre las entidades con parámetros (`:p`), nunca pegando texto. | `ClienteDAO`: `.setParameter("patron", ...)`. |
| **Pool de conexiones (HikariCP)** | Conexiones abiertas listas para reusar, así no se abre una por consulta. | Configurado en `HibernateUtil`; `db.pool.*` en el `.env`. |
| **Migración** | Script SQL con fecha que cambia la base ya instalada. | `database/migrations/`. |
| **H2** | Base en memoria que usan los tests (no hace falta MySQL para correrlos). | `db-test.properties`. |

### Swing (pantallas)

| Término | Qué es | Dónde |
|---|---|---|
| **Swing** | La librería de pantallas de escritorio de Java. | Todo `ui/`. |
| **`JFrame` / `JDialog`** | Ventana / ventana emergente. | `MainWindow` (JFrame), `ClienteDialog` (JDialog). |
| **`JTable`, `JButton`, `JTextField`** | Tabla, botón, campo de texto. | El carrito del POS es un `JTable`. |
| **Layout** | Cómo se acomodan los componentes. | `LoginFrame` usa `GridBagLayout`. |
| **Look & Feel / FlatLaf** | El "aspecto" de Swing. FlatLaf lo hace plano y moderno. **Sigue siendo Swing.** | `Theme.installLookAndFeel()`. |
| **Listener / evento** | Código que se ejecuta cuando pasa algo (clic, tecla). | `boton.addActionListener(e -> ...)`. |
| **EDT** (Event Dispatch Thread) | El único hilo que puede tocar la pantalla. Si se traba, la ventana se congela. | `invokeLater` en el `main`. |
| **SwingWorker / segundo plano** | Hacer la consulta en otro hilo y volver al EDT sólo para mostrar. | `ui/soporte/TareaEnSegundoPlano` (historial, reportes). |

### Herramientas

| Término | Qué es |
|---|---|
| **Maven** (`pom.xml`) | Descarga las librerías y compila. `mvnw.cmd clean package` arma el `.jar`. |
| **`.jar`** | El programa empaquetado; `jar-with-dependencies` trae todas las librerías adentro. |
| **JUnit** | Librería de tests automáticos (`@Test`). Hay 269 tests en `src/test`. |
| **Git / rama / commit** | Control de versiones: cada cambio queda registrado con su explicación. |
| **logback / log** | Registro de errores en archivo (`log.error(...)`), para investigar sin mostrar detalles técnicos al cajero. |
| **`.env`** | Archivo con usuario y clave de la base, **fuera del proyecto** (`~/.kiosco-sistema/.env`) para que nunca termine en GitHub ni dentro del `.jar`. |

---

## 4. Patrones y principios (con dónde mostrarlos)

| Nombre | Qué significa | Dónde |
|---|---|---|
| **Capas** | Cada capa una responsabilidad. | `ui → controller → service → dao → model`. |
| **MVP** (Model-View-Presenter) | La pantalla (View) es "tonta"; la lógica está en el Presenter, que habla con la pantalla por una interfaz. | `VentaView` + `PointOfSaleFrame` + `VentaPresenter`. |
| **DAO** (Data Access Object) | Una clase por tabla que sabe consultar/guardar. | `dao/ProductoDAO`, `dao/VentaDAO`... |
| **Strategy / enum con comportamiento** | Cada medio de pago sabe cómo se comporta; nadie hace `if (forma.equals("EFECTIVO"))`. | `MedioPago`: `afectaCaja()`, `generaDeuda()`, `requiereCliente()`. |
| **Singleton** | Una sola instancia para toda la app. | `PermissionManager.getInstance()` (con caché de permisos). |
| **Inyección por constructor** | Una clase recibe lo que necesita en vez de crearlo adentro: se puede testear con otra cosa. | `new LoginFrame(usuarioService)`, `VentaPresenter(view, ...)`. |
| **SRP** (una responsabilidad) | Un solo dueño por tarea. | Plata en caja: sólo `CajaService.asentar`. Deuda de cliente: sólo `CuentaCorrienteService.aplicarMovimiento`. |
| **DRY** (no repetir) | Lo mismo no se escribe dos veces. | Antes cada operación armaba su movimiento de caja; ahora todas usan `asentar`. |
| **Open/Closed** | Se agrega sin modificar lo que anda. | Medio de pago nuevo = una línea en `MedioPago`. |
| **KISS / YAGNI** | Simple, y no programar lo que no se pidió. | Sin frameworks extra (sin Spring): los services se crean con `new`. Se borró código que nadie usaba (tanda 58). |
| **Funciones puras** | Mismo dato de entrada → mismo resultado, sin tocar base ni pantalla. Fáciles de testear. | `ArmadoPagos.armar`, `Fechas`, `Montos`, `Formato`. |

---

## 5. Seguridad (pregunta casi segura)

- **Contraseñas:** nunca se guardan en texto; se guarda un hash **BCrypt** (costo 12) con sal
  (`util/PasswordUtils`). Política de claves en `PasswordPolicy`.
- **Fuerza bruta:** 5 intentos fallidos → cuenta bloqueada unos minutos (`UsuarioService`).
  Además, `BloqueoInactividad` tapa la pantalla si el cajero se va.
- **Inyección SQL:** todas las consultas usan parámetros (`setParameter`), nunca se pega lo
  que escribe el usuario dentro del SQL.
- **Inyección de fórmulas en Excel:** al exportar CSV, `CsvUtil` neutraliza celdas que empiezan
  con `=`, `+`, `-`, `@`.
- **Permisos por rol:** cada operación del service chequea su permiso (`Permisos`,
  `PermissionManager`), no sólo la pantalla. Aunque alguien habilite un botón, el service dice
  que no.
- **Credenciales fuera del código:** `~/.kiosco-sistema/.env`; en GitHub sólo está la plantilla
  `.env.example`.
- **Datos personales:** los respaldos se crean con permisos sólo para el dueño
  (`infra/ArchivosPrivados`).
- **Auditoría:** las acciones sensibles quedan registradas (`AuditoriaService`, pantalla
  `LogsActividadFrame`).
- **Usuario de base acotado:** la migración `2026-09-24_usuario_bd_privilegios_acotados.sql`
  crea un usuario MySQL que sólo puede leer y escribir datos (no borrar tablas).

---

## 6. Evidencia de calidad (números para citar)

- **269 tests automáticos** (JUnit), todos en verde. Cubren ventas, devoluciones, caja,
  compras, permisos, login, fechas y montos.
- **Reportes validados en MySQL 9.1:** los 5 reportes dan el mismo total ($4.920.850 en
  1060 ventas).
- **Concurrencia probada** con dos cajas a la vez: fiado vs. cobro pasó de 19 deadlocks a 0;
  ficha de producto vs. ventas pasó de 71 unidades "fantasma" a 0.
- **Base caída:** antes COBRAR tardaba 8–10 s y mostraba un "no tiene permiso" falso; ahora
  avisa al instante ("Se perdió la conexión...") y el carrito no se pierde.
- **Pantallas que no se congelan:** historial y reportes cargan en segundo plano.
- **Código limpio:** se borró el código sin uso y `util` se separó en `ui/soporte`, `infra` y
  `util` (tandas 58–60).

---

## 7. Preguntas probables y cómo contestarlas

1. **¿Por qué Java y Swing y no web?** Es un kiosco con una PC: aplicación de escritorio, sin
   servidor web ni internet. Swing viene con Java; FlatLaf le da aspecto moderno.
2. **"Esto no parece Swing."** Es Swing: `JFrame`, `JTable`, `JButton`. Sólo cambia el Look &
   Feel con una línea: `Theme.installLookAndFeel()` (mostrar `LoginFrame.main`). Si la comentás,
   se ve el Swing clásico.
3. **¿Usaste el diseñador de NetBeans?** No: las pantallas están hechas en código. Es más fácil
   de mantener, de revisar en Git, y de aplicar el mismo estilo a todas (`Theme`).
4. **¿Qué es un DAO?** Una clase que sólo sabe guardar y consultar una tabla. Ejemplo:
   `ProductoDAO.restarStockSiAlcanza(...)`.
5. **¿Por qué separar service y DAO?** El DAO no decide nada; el service tiene las reglas
   ("no vender sin stock", "la caja tiene que estar abierta") y maneja la transacción.
6. **¿Qué pasa si se corta la luz en medio de una venta?** Está todo en una transacción: si no
   llegó al `commit`, MySQL deshace todo. No queda una venta a medias ni stock descontado sin
   venta.
7. **¿Qué pasa si dos cajas venden el último producto a la vez?** El producto se bloquea y el
   descuento de stock es condicional (`restarStockSiAlcanza`): la segunda venta ve que no alcanza
   y se rechaza con un mensaje claro.
8. **¿Por qué `BigDecimal` y no `double`?** `double` tiene errores de redondeo; con dinero no
   se puede.
9. **¿Cómo agregás un medio de pago nuevo (ej. Mercado Pago)?** Una constante en `MedioPago`
   con sus características (si mueve caja, si genera deuda, si va en ventas o compras). Aparece
   en el POS, cobra y sale en reportes sin tocar otras clases.
10. **¿Cómo funciona el fiado?** Todo cliente tiene cuenta corriente desde que se registra.
    Vender "Fiado" suma deuda (`aplicarMovimiento`); cuando paga, `registrarPagoDeuda` la baja y
    el dinero entra a la caja.
11. **¿Qué es una cuenta corriente?** El saldo que un cliente le debe al kiosco, con sus
    movimientos (`CcMovimiento`) y una fecha de vencimiento.
12. **¿Cómo se anula o devuelve?** `anularVenta` y `devolverItem` hacen el movimiento inverso
    exacto: devuelven stock, sacan la plata de la caja o bajan la deuda. Cada reverso tiene test.
13. **¿Cómo guardás las contraseñas?** Hash BCrypt con sal; ni el administrador puede verlas.
14. **¿Y la inyección SQL?** Consultas con parámetros; nunca se concatena lo que tipea el
    usuario.
15. **¿Dónde está la contraseña de la base?** En `~/.kiosco-sistema/.env`, fuera del proyecto,
    para que no se suba a GitHub ni quede dentro del `.jar`.
16. **¿Qué es el EDT y por qué importa?** Es el hilo que dibuja la pantalla. Si una consulta
    lenta corre ahí, la ventana se congela; por eso los historiales usan
    `TareaEnSegundoPlano`.
17. **¿Qué es un Singleton y dónde lo usás?** Una única instancia compartida:
    `PermissionManager.getInstance()`, que además guarda los permisos en caché 5 minutos.
18. **¿Qué es MVP?** La pantalla de venta (`PointOfSaleFrame`) sólo muestra; la lógica está en
    `VentaPresenter`, que le habla por la interfaz `VentaView`. Así la lógica se testea sin abrir
    ventanas.
19. **¿Cómo probás que funciona?** 269 tests automáticos (`mvnw.cmd test`), datos de prueba
    realistas (`CargarDatosDemo`) y pruebas manuales con checklist en cada cambio.
20. **¿Cómo trabajaste? ¿Scrum?** Por iteraciones cortas ("tandas") con un backlog priorizado:
    cada tanda tiene un objetivo, se prueba, se registra en `PROGRESO.md` y se integra a `main`
    después de probarla (equivalente a un sprint corto con su revisión).
21. **¿Qué mejorarías?** Control de versiones optimista (`@Version`) para cuando dos personas
    editan la misma ficha a la vez, y optimizar el historial de caja (hace una consulta por turno).

---

## 8. Demos en vivo (preparalas antes)

1. **"Es Swing":** abrir `ui/LoginFrame.java`, comentar la línea
   `com.kiosco.ui.soporte.Theme.installLookAndFeel();`, compilar y mostrar el aspecto clásico.
   Volver a dejarla como estaba.
2. **Agregar un medio de pago:** en `constants/MedioPago.java`, mostrar las 3 líneas
   (`EFECTIVO`, `TRANSFERENCIA`, `FIADO`) y explicar cada columna del comentario. No hace falta
   agregar uno real: con explicarlo alcanza.
3. **Base caída:** con la app abierta, detener MySQL desde WampServer y apretar COBRAR → aviso
   inmediato, carrito intacto. Volver a iniciar MySQL y cobrar normal.
4. **Correr los tests:** `mvnw.cmd test` en la carpeta del proyecto → "Tests run: 269,
   Failures: 0".
5. **Venta completa:** escanear, pagar mitad efectivo y mitad fiado a un cliente, mostrar el
   ticket y después la deuda en Cuentas corrientes y el ingreso en Caja.

---

## 9. Mapa rápido: "¿dónde está...?"

| Busco... | Archivo |
|---|---|
| El `main` (arranque) | `ui/LoginFrame.java` |
| El menú principal | `ui/MainWindow.java` |
| La pantalla de venta | `ui/PointOfSaleFrame.java` + `controller/VentaPresenter.java` |
| Guardar una venta | `service/VentaService.java` → `procesarVentaCompleta` |
| Anular / devolver | `service/VentaService.java` → `anularVenta`, `devolverItem` |
| Apertura, cierre y movimientos de caja | `service/CajaService.java` |
| Fiado y cobro de deudas | `service/CuentaCorrienteService.java` |
| Compras a proveedores | `service/CompraService.java`, `service/CuentaPagarService.java` |
| Medios de pago | `constants/MedioPago.java` |
| Permisos | `constants/Permisos.java`, `infra/PermissionManager.java` |
| Conexión a la base | `infra/HibernateUtil.java` |
| Colores y estilos | `ui/soporte/Theme.java` |
| Mensajes de error al usuario | `ui/soporte/UiErrores.java` |
| Contraseñas | `util/PasswordUtils.java`, `util/PasswordPolicy.java` |
| Reportes | `service/ReporteService.java`, `dao/ReporteDAO.java`, `ui/ReportesFrame.java` |
| Estructura de la base | `database/schema.sql` + `database/migrations/` |
| Datos de prueba | `herramientas/CargarDatosDemo.java` |
| Tests | `src/test/java/com/kiosco/...` (mismo paquete que lo que prueban) |

Para el detalle de cada pantalla y regla, ver `docs/GUIA_DEL_SISTEMA.md`.
