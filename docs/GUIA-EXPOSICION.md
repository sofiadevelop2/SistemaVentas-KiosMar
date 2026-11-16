# Guía para la exposición — KiosMar

Material de estudio para defender el sistema frente a quien pregunte por el código. Cada
término está explicado con un ejemplo **de este proyecto**, para que puedas abrir el archivo y
mostrarlo. Leela en orden: arquitectura, recorrido de una venta, ABM y desactivados, y cómo está hecho
(conexión, JPA, DAO, MVC). Después, el glosario y las preguntas.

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
| `infra` | Conexión a la base y permisos | `HibernateUtil`, `BaseDeDatos`, `GestorDePermisos` |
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
3. **Pantalla de venta** — `ui/PointOfSaleFrame.java` implementa la interfaz `controller/VentaView.java`
   (la interfaz la define el presenter, por eso está en `controller`: la pantalla depende del
   controller y no al revés).
   Cuando el cajero escanea o escribe, la pantalla le pide al presenter las coincidencias
   (`presenter.buscarProductos(texto)`); si hay una sola, o el cajero elige una de la lista,
   la agrega con `presenter.agregarProductoSeleccionado(producto)`.
4. **El presenter decide** — `controller/VentaPresenter.java`. No usa Swing: le habla a la
   pantalla sólo a través de `VentaView` (`view.actualizarCarrito(...)`,
   `view.mostrarError(...)`). Por eso se puede testear sin abrir ventanas
   (`VentaPresenterSinConexionTest`).
5. **Descuento** — se escribe en porcentaje y el presenter guarda el **porcentaje**, no el monto
   (`VentaPresenter.aplicarDescuentoPorcentaje`). Si después se quita o se agrega un producto,
   el monto se recalcula sobre el nuevo subtotal, así nunca supera el subtotal ni el tope del
   vendedor (test `VentaPresenterDescuentoTest`).
6. **Pagos** — los botones de medio de pago salen de `MedioPago.paraVentas()`. Lo tipeado se
   arma con `ArmadoPagos.armar(total, pagos)`: el efectivo se toma hasta lo que falta (el resto es
   vuelto), y si no se cubre el total no se puede cobrar.
7. **COBRAR** — `VentaPresenter.finalizarVenta()`:
   - chequea que haya carrito;
   - `ventaService.hayConexion()`: si la base no responde avisa al instante, sin congelar;
   - llama a `ventaService.procesarVentaCompleta(venta, usuario)`.
8. **El service hace todo en UNA transacción** — `service/VentaService.java`,
   `procesarVentaCompleta`:
   - verifica el permiso `Permisos.VENTAS_NUEVA` (si no, `SinPermisoException`);
   - `em.getTransaction().begin()`;
   - bloquea el turno de caja (que siga abierto) y los productos, siempre en el mismo orden
     (evita *deadlocks*, ver glosario);
   - guarda la venta y sus renglones, descuenta stock (si no alcanza, se cancela todo);
   - registra los pagos: el efectivo entra a la caja con `CajaService.asentar(...)`, el fiado
     suma deuda con `CuentaCorrienteService.aplicarMovimiento(...)`;
   - `commit()`. Si algo falla, `rollback()`: **o se guarda todo, o nada**.
9. **Ticket** — el service arma el texto (`TicketTexto`); la pantalla lo muestra
   (`TicketPreviewDialog`) y se puede imprimir (`TicketPrinter`). Ninguna capa de abajo
   conoce a la UI.

Frase para cerrar: *"La pantalla no sabe de base de datos y la base no sabe de pantallas; la
regla de negocio vive en un solo lugar: el service."*

---

## 3. ABM y desactivados (siempre lo preguntan)

**Frase:** *"Todas las pantallas de ABM funcionan igual: el alta y la modificación validan los
datos en el service, y la baja ofrece dos caminos: **desactivar**, que es reversible y conserva
el historial, o **eliminar definitivamente**, que solo se permite si el registro nunca se usó."*

### La baja: desactivar vs. eliminar

Al apretar **Eliminar** en cualquier listado sale el mismo diálogo (`ui/soporte/DialogoBaja`):

```
[ Desactivar ]  [ Eliminar definitivamente ]  [ Cancelar ]
```

| | Desactivar (baja lógica) | Eliminar definitivamente (baja física) |
|---|---|---|
| Qué hace en la base | `UPDATE ... SET activo = false`: la fila sigue. | `DELETE`: la fila desaparece. |
| ¿Se puede deshacer? | Sí, con "Mostrar inactivos" y reactivar. | No. |
| ¿Cuándo se permite? | Casi siempre (ver reglas abajo). | Solo si **no tiene nada vinculado** (ventas, compras, fiado, etc.). |
| Para qué sirve | Dejar de usar algo sin perder el historial. | Corregir una carga equivocada (un duplicado). |

**¿Por qué no borrar siempre?** Porque una venta vieja apunta a su producto y a su cliente. Si
se borraran, el ticket y los reportes quedarían con huecos. Además la base no lo permite: las
claves foráneas (FK) impiden borrar una fila que otra tabla usa.

### Reglas por entidad (todas en el service, no en la pantalla)

| Entidad | Alta / Modificación | Desactivar se rechaza si... | Eliminar se rechaza si... | Archivo |
|---|---|---|---|---|
| **Producto** | Nombre y código de barras sin duplicar; precio > 0 con 2 decimales; **stock no negativo**; **categoría y proveedor activos**. Cada cambio de stock deja un movimiento. | Tiene **stock** (hay que dejarlo en 0) | Alguna vez se **vendió o compró**. Si solo tiene movimientos de alta o ajuste (un producto cargado por error), se elimina con ellos y la auditoría guarda nombre, stock y cuántos movimientos se borraron. | `ProductoService` |
| **Categoría** | Nombre sin duplicar. | Tiene **productos activos** | Tiene **productos** (activos o no) | `CategoriaService` |
| **Proveedor** | CUIT (con dígito verificador), teléfono y email con formato válido. | Tiene **compras con saldo impago** o **productos activos** | Tiene **compras o productos** | `ProveedorService` |
| **Cliente** | Nombre, apellido, DNI argentino (7 u 8 dígitos, sin puntos) sin duplicar, y teléfono o email. **Al darlo de alta se le crea su cuenta de fiado.** | Tiene **deuda** | Tiene **ventas o movimientos de fiado** | `ClienteService` |
| **Usuario** | Usuario único, contraseña con política (se guarda con hash BCrypt). | — | Es **uno mismo**, o tiene **ventas, caja o auditoría** | `UsuarioService` |

Además, en todas:
- **Permisos:** cada operación exige su permiso (por ejemplo `PRODUCTOS_GESTION`,
  `CLIENTES_ELIMINAR`). Sin permiso, el service lanza `SinPermisoException`.
- **Largos máximos:** cada texto se valida contra el tamaño de su columna en el service, con un
  mensaje que nombra el campo ("El campo Nombre no debe superar los 100 caracteres.").
- **Auditoría:** cada alta, modificación, desactivación y borrado queda registrada (pantalla
  Auditoría / Logs).
- **Botones según el permiso:** en Clientes, el vendedor ve la lista (también los inactivos)
  pero no el botón Eliminar/Reactivar, que exige `CLIENTES_ELIMINAR`. La pantalla solo lo
  oculta: quien lo bloquea de verdad es el service.

### Cómo interactúan las ventas con lo desactivado

**Frase:** *"Desactivar algo lo saca de la operación diaria, pero no del pasado: no se puede
vender, pero las ventas viejas se siguen viendo completas."*

| Si está desactivado... | En una venta nueva | En las ventas viejas |
|---|---|---|
| **Producto** | No aparece en la búsqueda del POS. Si se escanea su código: *"'X' está desactivado: no se puede vender"*. Si lo desactivan mientras se está cobrando, el service rechaza la venta y no se guarda nada. | Se sigue viendo en el historial, el ticket y los reportes. Una devolución le devuelve el stock. |
| **Cliente** | No aparece en la búsqueda del POS. No se le vende ni se le fía (el service lo rechaza). | La venta guarda el nombre del cliente como texto, así el ticket no cambia. |
| **Usuario** | No puede entrar. Ve *"Usuario o contraseña incorrectos"*, a propósito: no se le confirma que el usuario existe. | Sus ventas y cierres de caja siguen con su nombre. |
| **Categoría** | Solo se puede desactivar sin productos activos, así que no afecta las ventas. | — |
| **Proveedor** | No se le pueden registrar compras (`CompraService`). | Sus compras viejas se siguen viendo. |

**Dónde está el control:** en tres lugares, a propósito.
1. **La búsqueda del POS** solo trae activos (`ProductoDAO.buscarActivosParaPOS`,
   `ClienteDAO.buscarActivosParaPOS`).
2. **El presenter** no agrega al carrito un producto escaneado si está desactivado
   (`VentaPresenter.agregarProducto`).
3. **El service**, dentro de la transacción, vuelve a leer producto y cliente y rechaza los
   desactivados (`VentaService.procesarVentaCompleta`). Es la barrera que no se puede saltear.

**Otras preguntas típicas sobre ventas:**
- *¿Y si anulo una venta?* `anularVenta` hace el movimiento inverso exacto: devuelve el stock,
  saca la plata de la caja o baja la deuda del fiado. La venta queda como ANULADA (no se
  borra). Si era fiada y el cliente ya había pagado una parte, la deuda baja hasta cero y lo
  que ya pagó se le devuelve en efectivo. Al terminar, la pantalla dice qué devolver
  ("Se descontaron $700 de la deuda · Salen $1.000 en efectivo de la caja").
- *¿Y si devuelve un solo producto?* `devolverItem`: devuelve ese stock y dice cuánto sale de la
  caja y cuánto por transferencia.
- *¿Y si no hay stock?* Un vendedor no puede vender en negativo; un administrador sí (queda
  avisado).
- *¿Y si dos cajas venden el último a la vez?* El producto se bloquea durante la venta: la
  segunda ve que no alcanza y se rechaza.

---

## 4. Cómo está hecho, con el código (conexión, JPA, DAO, MVC)

**Frase:** *"Está en capas: la pantalla le pide al service, el service aplica las reglas y usa
al DAO, el DAO habla con la base a través de JPA, y JPA usa la conexión que arma HibernateUtil."*

```
Pantalla (ui)  →  Service (reglas)  →  DAO (consultas)  →  JPA/Hibernate  →  MySQL
                                                          ↑
                                         HibernateUtil (conexión, .env, pool)
```

### 4.1 La conexión — `infra/HibernateUtil.java` + `META-INF/persistence.xml`

**Cómo funciona, en 4 pasos:**
1. `persistence.xml` declara la **unidad de persistencia** `kioscoPU`: qué clases son tablas y
   que se usa MySQL con el pool HikariCP. No tiene la clave: va al repositorio.
2. `HibernateUtil` lee usuario, clave y URL de `~/.kiosco-sistema/.env` (fuera del proyecto) y
   con eso arma la **fábrica** de conexiones (`EntityManagerFactory`). Se crea **una sola vez**
   (patrón Singleton), la primera vez que se usa.
3. Cada operación pide un `EntityManager` (la "conversación" con la base) y lo cierra al
   terminar.
4. **HikariCP** mantiene conexiones abiertas listas para reusar, así no se abre una por
   consulta.

```java
// infra/HibernateUtil.java
public static EntityManager getEntityManager() {
    return obtenerEmf().createEntityManager();   // la fábrica se crea una sola vez
}
```

**Para mostrar:** `persistence.xml` (la lista de `<class>`), `.env.example` (las claves que
pide) y `HibernateUtil.getEntityManager`.

### 4.2 JPA: una clase = una tabla — `model/Cliente.java`

```java
@Entity                         // esta clase se guarda en la base
@Table(name = "clientes")       // en la tabla "clientes"
public class Cliente extends EntidadBase {   // hereda el id y la igualdad (ver abajo)

    @Column(name = "nombre", nullable = false, length = 100)
    private String nombre;

    @Column(name = "documento", unique = true, length = 50)
    private String documento;
    ...
    @Column(name = "activo")
    private Boolean activo;      // ← la baja lógica es este campo
```

Lo que todas las entidades repetían (el `id` autonumérico y el `equals`/`hashCode` por id)
está una sola vez en `model/EntidadBase`, una clase abstracta con `@MappedSuperclass`:

```java
@MappedSuperclass                       // no es una tabla: le pasa sus campos a cada subclase
public abstract class EntidadBase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)   // la genera MySQL (AUTO_INCREMENT)
    @Column(name = "id")
    private Integer id;
    ...  // getId/setId, equals y hashCode por id
}
```

**Frase:** *"JPA es el estándar de Java para guardar objetos en tablas, y Hibernate es la
implementación que uso. Con las anotaciones le digo qué tabla y qué columna es cada cosa, y no
escribo los INSERT ni los UPDATE a mano. Lo común a todas las entidades lo heredan de
`EntidadBase`: eso es herencia de POO aplicada a JPA."*

### 4.3 DAO: las consultas — `dao/ClienteDAO.java`

```java
public List<Cliente> buscarActivosParaPOS(String texto, int max) throws SQLException {
    return BaseDeDatos.leer("Error en buscarActivosParaPOS clientes", em ->   // 1. abre y cierra solo
        em.createQuery(
            "SELECT c FROM Cliente c " +                       // 2. JPQL: consulta sobre la CLASE
            "WHERE c.activo = true AND (" +                    //    solo activos
            "     c.nombre LIKE :patron " +                    //    :patron es un PARÁMETRO
            "  OR c.apellido LIKE :patron ...) " +
            "ORDER BY c.apellido, c.nombre",
            Cliente.class
        )
        .setParameter("patron", "%" + texto.trim() + "%")     // 3. el texto va como parámetro
        .setMaxResults(max)                                    //    (evita inyección SQL)
        .getResultList());
}
```

`BaseDeDatos.leer` (en `infra`) hace lo de alrededor que todos los DAO repetían: abrir el
EntityManager, convertir el error en `SQLException` y cerrarlo siempre. Para escribir está
`BaseDeDatos.enTransaccion`, que además abre la transacción y la deshace si algo falla.

**Frase:** *"El DAO solo sabe consultar y guardar; no decide nada. Uso JPQL, que se escribe sobre
las clases y no sobre las tablas, y lo que tipea el usuario siempre va como parámetro, nunca
pegado en la consulta."*

### 4.4 Service: las reglas — `service/ProductoService.java` (la baja)

```java
public void cambiarEstado(Integer productoId, boolean activar, Usuario usuario) throws SQLException {
    usuarioService.exigirPermiso(usuario, Permisos.PRODUCTOS_GESTION,           // 1. permiso
        "No tiene permiso para activar o desactivar productos.");
    if (!activar) {
        Producto producto = productoDAO.findById(productoId);
        if (producto.getStockActual() != null && producto.getStockActual() > 0)   // 2. regla
            throw new IllegalStateException(NO_DESACTIVAR_CON_STOCK);
    }
    productoDAO.cambiarEstado(productoId, activar);                              // 3. DAO
    auditoriaService.registrarAccion(usuario,                                    // 4. auditoría
        activar ? AccionAuditoria.ACTIVAR_PRODUCTO : AccionAuditoria.DESACTIVAR_PRODUCTO,
        "productos", "ProductoId: " + productoId);
}
```

**Frase:** *"Todos los métodos del service siguen el mismo orden: permiso, regla de negocio,
DAO y auditoría. Si algo no se cumple, lanzo una excepción con el mensaje para el usuario."*

**Transacciones:** cuando una operación toca varias tablas (una venta guarda la venta, los
renglones, el stock, la caja y el fiado), el service abre **una transacción**: o se guarda todo
o nada.

```java
em.getTransaction().begin();
...                       // venta, detalles, stock, caja, fiado
em.getTransaction().commit();
// si algo falla: rollback() → la base queda como estaba
```

### 4.5 La pantalla y el MVC — `ui/` y `controller/`

**MVC** separa **M**odelo (los datos), **V**ista (la pantalla) y **C**ontrolador (la lógica que
une las dos). En KiosMar:

| MVC | En KiosMar |
|---|---|
| Modelo | `model/` (las entidades) + `service/` y `dao/` (reglas y datos) |
| Vista | `ui/` (las pantallas Swing) |
| Controlador | `controller/VentaPresenter` en el punto de venta; en los ABM, la propia pantalla llama al service |

**El punto de venta usa MVP** (Modelo-Vista-Presentador), una variante de MVC en la que la vista
es "tonta":
- `controller/VentaView` es una **interfaz**: la lista de cosas que la pantalla sabe hacer
  (`mostrarError`, `actualizarCarrito`, `mostrarTicket`...).
- `ui/PointOfSaleFrame` **implementa** esa interfaz: dibuja y avisa los clics.
- `controller/VentaPresenter` tiene la lógica y le habla a la pantalla solo por la interfaz.
  Por eso se puede testear sin abrir ventanas (`VentaPresenterSinConexionTest`).

```java
// controller/VentaPresenter.java — escanear un producto
Producto p = productoService.findByCodigoBarras(codigoOrNombre);
if (!p.isActivo()) {
    view.mostrarError("'" + p.getNombre() + "' está desactivado: no se puede vender.");
    return;
}
```

**¿Por qué el POS es MVP y los ABM no?** El POS tiene mucha lógica: carrito, pagos, deuda,
descuentos. Los ABM son "mostrar lista → llamar al service": un presentador por pantalla sería
código de más (KISS). En los dos casos **las reglas están en el service**, nunca en la pantalla.

### 4.6 Una baja de punta a punta (para recorrer en vivo)

1. **Pantalla** `ui/ProductManagementFrame`: apretás *Eliminar* y sale
   `DialogoBaja.preguntar(...)`.
2. Elegís *Desactivar*, y la pantalla llama a `productoService.cambiarEstado(id, false,
   usuario)`.
3. **Service**: chequea el permiso y que el stock sea 0; si no se cumple →
   `IllegalStateException`.
4. **DAO** `ProductoDAO.cambiarEstado`: `em.find(...)`, `p.setActivo(false)`, `commit()`.
   Hibernate genera el `UPDATE`.
5. **Auditoría**: queda "DESACTIVAR_PRODUCTO".
6. **De vuelta en la pantalla**: si hubo un error de regla se muestra tal cual
   (`Avisos.advertencia`); si no, se recarga la lista.

---

## 5. Glosario (las palabras que te van a preguntar)

### Cómo leer un archivo (si aprendiste Java básico)

Más de la mitad de las líneas de un archivo de KiosMar son **comentarios**: si los tapás, queda
código de nivel básico. Lo que asusta es lo que rodea al código; esto lo explica, con
`service/BackupService.java` como ejemplo.

#### El mapa de cualquier archivo

Todos los archivos de KiosMar siguen el mismo orden. Si sabés en qué parte estás, sabés qué
estás leyendo.

```
package com.kiosco.service;          ← 1. En qué carpeta (paquete) vive esta clase
import java.io.File; ...             ← 2. Qué clases de otros lados usa
/** Copia de seguridad ... */        ← 3. Comentario que explica la clase (Javadoc)
public class BackupService {         ← 4. La clase
    private static final int RETENCION = 30;      ← 5. Constantes (valores fijos)
    private final UsuarioService usuarioService;  ← 6. Campos (lo que la clase "tiene")
    public BackupService() { ... }                ← 7. Constructor (se ejecuta con new)
    public File ejecutarBackup(...) { ... }       ← 8. Métodos públicos (lo que otros usan)
    private void borrarBackupsViejos(...) { ... } ← 9. Métodos privados (ayudantes internos)
    private static class ConexionInfo { ... }     ← 10. Clases chiquitas de apoyo
}
```

Para entender qué hace una clase, alcanza con leer **3 y 8**: el comentario de arriba y los
nombres de los métodos públicos. El resto es el "cómo".

#### Los símbolos que no te enseñaron

##### Comentarios

| Lo que ves | Qué es | ¿Lo ejecuta Java? |
|---|---|---|
| `// texto` | Comentario de una línea. | No |
| `/* texto */` | Comentario de varias líneas. | No |
| `/** texto */` | **Javadoc**: comentario de documentación. Va arriba de una clase o método y explica para qué sirve. | No |
| `<p>`, `<ul>`, `<li>` dentro de `/** */` | HTML para que la documentación se vea con párrafos y viñetas. | No |
| `{@code db.url}` dentro de `/** */` | "Esto es código": se muestra en otra letra. | No |
| `{@link #ejecutarBackup}` dentro de `/** */` | Un link a otro método. | No |

##### Las `@`: hay DOS usos distintos

**a) Dentro de un comentario `/** */` son etiquetas de documentación.** No hacen nada, solo
ordenan la explicación:

```java
/**
 * @param carpetaDestino carpeta donde guardar el .sql     ← qué recibe
 * @return el archivo de backup creado                     ← qué devuelve
 * @throws BackupException si mysqldump no se encuentra    ← qué error puede dar
 */
```

**b) Fuera de los comentarios son anotaciones:** etiquetas que le dan información a Java o a una
librería.

| Anotación | Qué le dice a quién | Dónde |
|---|---|---|
| `@Override` | A Java: "este método reemplaza uno de la clase padre". Si te equivocás en el nombre, avisa. | Pantallas, renderers |
| `@Entity`, `@Table`, `@Column` | A Hibernate: "esta clase es una tabla; este campo, una columna". | `model/` |
| `@Test` | A JUnit: "esto es un test, correlo". | `src/test/` |

##### `throw` y `throws`: lanzar errores

En Java básico, si algo sale mal capaz devolvías `false` o `-1`. En KiosMar se **lanza una
excepción**: un objeto que representa el error y corta el método.

```java
// throw (sin s) = LANZAR el error ahora
throw new BackupException("No hay permiso de escritura en: " + carpeta);

// throws (con s) = AVISAR en la firma que este método puede lanzar ese error
public File ejecutarBackup(...) throws BackupException {
```

Quien llama a ese método lo atrapa con `try/catch` y muestra el mensaje:

```java
try {
    servicio.ejecutarBackup(carpeta, usuario);   // intento
} catch (BackupException e) {
    mostrar(e.getMessage());                      // si falló, muestro por qué
} finally {
    // esto corre SIEMPRE, haya fallado o no (por ejemplo, borrar un archivo temporal)
}
```

**Analogía:** `throw` es tirar una pelota; `throws` es el cartel en la puerta que dice "acá
pueden volar pelotas"; `catch` es quien la ataja.

##### Palabras de la declaración

| Lo que ves | Qué significa |
|---|---|
| `private static final int RETENCION = 30;` | Una **constante**: `private` (solo esta clase la ve), `static` (es una sola para todos), `final` (no cambia). Se escribe en MAYÚSCULAS. Es "el 30" con nombre, para no tener un número suelto en el medio del código. |
| `private final UsuarioService usuarioService;` | Un **campo** que se asigna una vez en el constructor y no cambia. |
| `this.usuarioService = new UsuarioService();` | `this.` = "el campo de este objeto" (para no confundirlo con una variable local). |
| `public static class BackupException extends Exception` | Una clase **dentro** de otra. Es un tipo de error propio del backup. `extends Exception` = "es un error". |

##### Símbolos de Java moderno

| Lo que ves | Qué es | En palabras |
|---|---|---|
| `(dir, nombre) -> nombre.endsWith(".sql")` | **Lambda**: una función corta escrita en el lugar. | "Para cada archivo, quedate con los que terminan en .sql". |
| `File::lastModified` | **Referencia a método**: igual que la lambda `f -> f.lastModified()`. | "Ordená por fecha de modificación". |
| `condicion ? a : b` | **Operador ternario**: un `if/else` en una línea. | `password == null ? "" : password` = "si es null, vacío; si no, la contraseña". |
| `catch (IOException \| InterruptedException e)` | Atrapa **dos** tipos de error con el mismo bloque. | "Si falla por esto o por aquello, hacé lo mismo". |
| `List<Venta>` | **Genérico**: lista que solo guarda `Venta`. | "Una lista de ventas". |

##### Lo que NO es Java aunque esté adentro de un archivo Java

En `generarScriptTareaProgramada` aparece esto:

```java
"@echo off\r\n" +
"for /f \"tokens=1-3 delims=/ \" %%a in ('date /t') do set FECHA=%%c-%%b-%%a\r\n" +
```

**Eso es un texto (`String`) entre comillas.** Java no lo ejecuta: lo escribe tal cual en un
archivo `backup_diario.bat`, que después ejecuta Windows. `@echo off`, `for /f`, `%%a` son
comandos de Windows, no de Java.
- `\r\n` es "salto de línea" (Enter) dentro de un texto.
- `\"` es una comilla dentro del texto (si no, Java pensaría que el texto terminó).

Igual con `Pattern.compile("jdbc:mysql://([^:/]+):(\\d+)/([^?]+)")`: lo de adentro es una
**expresión regular** (un patrón de texto). Se lee: "jdbc:mysql://, después el host, dos
puntos, el puerto (números), barra, el nombre de la base".

#### Cómo leer los nombres

Los nombres siguen patrones. Si los conocés, el nombre ya te dice qué hace el método:

| Empieza con... | Significa | Ejemplo |
|---|---|---|
| `exigir...` | Chequea algo; si no se cumple, lanza error. | `exigirConfiguracionSistema` |
| `validar...` | Revisa que un dato sea correcto; si no, error. | `validarRutaParaBat` |
| `leer...`, `get...`, `find...`, `buscar...` | Trae datos, no cambia nada. | `leerConexion`, `findByFecha` |
| `crear...`, `registrar...`, `guardar...` | Crea o guarda algo. | `crearCarpetaPrivada`, `registrarPagoDeuda` |
| `ejecutar...`, `procesar...` | Hace una operación completa. | `ejecutarBackup`, `procesarVentaCompleta` |
| `es...`, `hay...`, `tiene...` | Pregunta sí/no (devuelve `boolean`). | `hayConexion`, `esPagada` |
| `MAYÚSCULAS` | Constante. | `RETENCION`, `FORMATO_ARCHIVO` |

#### Receta: explicar cualquier método en 3 frases

Cuando te pregunten "¿qué hace este método?", contestá así:

1. **Qué recibe:** mirá los parámetros (o el `@param`).
   *"Recibe la carpeta donde guardar y el usuario que lo pide."*
2. **Qué hace:** leé el nombre y los comentarios numerados (`// 1)`, `// 2)`...).
   *"Chequea el permiso, ejecuta mysqldump y guarda la copia con fecha y hora."*
3. **Qué devuelve o qué error da:** mirá el tipo antes del nombre y el `throws` (o el `@return`
   y el `@throws`).
   *"Devuelve el archivo creado; si algo falla, lanza BackupException con el motivo."*

Con eso alcanza. Nadie espera que expliques cada línea: se espera que sepas **para qué está**
cada parte y **dónde** buscar el detalle.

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
| **Herencia** (`extends`) | Una clase toma todo de otra y agrega lo suyo. | `PointOfSaleFrame extends JInternalFrame`, `ClienteDialog extends JDialog`. |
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

### Palabras reservadas: cuáles uso y dónde

Las palabras reservadas son las que el lenguaje ya tiene tomadas: no se pueden usar como nombre
de variable. Los números son aproximados (búsqueda en `src/main/java`, sin contar comentarios)
y sirven para mostrar que se usan todas las de uso común.

| Grupo | Palabra | Qué hace | Ejemplo en KiosMar |
|---|---|---|---|
| Tipos | `int`, `long`, `double`, `boolean`, `char`, `byte` | Tipos primitivos: número entero, entero grande, decimal, verdadero/falso, un carácter, un byte. | `int filas = tableModel.getRowCount();` · `boolean esAdmin = ...` |
| Tipos | `short`, `float` | Entero chico, decimal chico. | **No se usan** (no hacen falta; para plata se usa `BigDecimal`, que es una clase, no una palabra reservada). |
| Control | `if` / `else` | Decidir. | `if (venta.getCliente() != null) ... else ...` en `VentaService` |
| Control | `for` | Repetir sobre una lista o un rango. | `for (VentaDetalle d : venta.getDetalles())` |
| Control | `while` | Repetir mientras se cumpla algo. | Unos 15 usos, por ejemplo `while (rs.next())` en `ReporteDAO` para recorrer el resultado de una consulta. |
| Control | `do ... while` | Repetir al menos una vez. | **No se usa.** |
| Control | `switch` / `case` / `default` | Elegir entre varios valores. | `LogsActividadFrame` (traduce el código de acción a texto). Pocos usos a propósito: los medios de pago usan `MedioPago` en vez de un `switch`. |
| Control | `break` / `continue` | Cortar el bucle / pasar a la siguiente vuelta. | `continue` en `FilaDeControles` para saltear controles ocultos. |
| Control | `return` | Devolver el resultado y salir del método. | `return estable;` en tu código de la facultad; `return textoTicket;` en KiosMar. |
| POO | `class` | Define un molde. | `public class VentaService` |
| POO | `interface` | Contrato sin implementación. | `public interface VentaView` |
| POO | `enum` | Lista cerrada de valores. | `public enum MedioPago`, `DialogoBaja.Opcion` |
| POO | `extends` | Herencia. | `PointOfSaleFrame extends JInternalFrame` |
| POO | `implements` | Cumplir una interfaz. | `PointOfSaleFrame ... implements VentaView` · `FilaDeControles implements LayoutManager` |
| POO | `new` | Crear un objeto. | `new VentaService()` |
| POO | `this` / `super` | El objeto actual / la clase padre. | `this.codigo = codigo;` en `MedioPago` · `super(new BorderLayout(12, 0))` en `BarraResumen` |
| POO | `instanceof` | Preguntar de qué clase es un objeto. | `c instanceof JLabel` en `FilaDeControles` |
| Modificadores | `public` / `private` / `protected` | Quién puede usarlo. | Los campos son `private`; los métodos del service, `public`; `protected void paintComponent(...)` |
| Modificadores | `static` | Es de la clase, no de un objeto. | `Formato.moneda(...)`, `HibernateUtil.getEntityManager()` |
| Modificadores | `final` | No cambia / no se hereda. | `private final String codigo;` |
| Modificadores | `abstract` | Clase o método incompleto que otra clase termina. | `public abstract class ListadoAbm<T>`: el molde de los ABM; cada pantalla completa sus métodos `abstract`. |
| Modificadores | `synchronized` | Un solo hilo a la vez. | `HibernateUtil` (crear la conexión una sola vez). |
| Excepciones | `try` / `catch` / `finally` | Intentar / atrapar el error / hacer siempre. | En cada service: `finally { em.close(); }` (la conexión se cierra pase lo que pase) |
| Excepciones | `throw` / `throws` | Lanzar un error / avisar que un método puede lanzarlo. | `throw new SinPermisoException(...)` · `... throws SQLException` |
| Otros | `package` / `import` | En qué paquete está la clase / usar otra de otro paquete. | `package com.kiosco.service;` |
| Otros | `void` | El método no devuelve nada. | `public void registrarAccion(...)` (AuditoriaService) |
| Avanzadas | `var` | El compilador deduce el tipo. | 9 usos, en DAOs: `var q = em.createQuery(...)`. |
| Avanzadas | `module` / `exports` | Módulos de Java 9+. | **No se usan:** el proyecto no es modular, lo arma Maven. |

**Si te preguntan por qué no usaste `do-while` o `module`:** no hicieron falta. Usar
algo solo para que aparezca va contra KISS/YAGNI.

### De tu código de la facultad a KiosMar

Tu código de Programación Lógica II (`verificarEstabilidad_PE(Nodo aux, Nodo ant)`) usa las
mismas bases que KiosMar:

| En la facultad | En KiosMar | Qué tienen en común |
|---|---|---|
| `public static boolean verificar...(Nodo aux)` | `public static String htmlSeguro(String texto)` en `Formato` | Método `static`: se llama sin crear un objeto. |
| `boolean estable = true; ... return estable;` | `boolean hay = texto != null && !texto.isEmpty();` en `BarraResumen` | Variable `boolean` que se calcula y se devuelve o se usa. |
| `if (aux != null)` | `if (venta.getCliente() != null)` | Chequear `null` antes de usar el objeto (si no, `NullPointerException`). |
| `Nodo` con `ptr` (lista enlazada hecha a mano) | `List<VentaDetalle>` (lista de Java) | Una colección de elementos; Java ya trae la lista hecha. |
| Recursión: `verificar(aux.ptr, aux)` | Bucle: `for (VentaDetalle d : venta.getDetalles())` | Recorrer elemento por elemento; con listas de Java se usa `for` en vez de recursión. |
| `aux.temp` (acceso directo al campo) | `p.getPrecioVenta()` (getter) | En KiosMar los campos son `private` y se leen con getters (encapsulamiento). |
| `Math.abs(diferencia)` | `BigDecimal.abs()`, `compareTo` | Funciones de la biblioteca de Java. |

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
| **`JFrame` / `JInternalFrame` / `JDialog`** | Ventana principal / pantalla dentro de la ventana principal / ventana emergente. | `MainWindow` (JFrame), `PointOfSaleFrame` (JInternalFrame), `ClienteDialog` (JDialog). |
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
| **JUnit** | Librería de tests automáticos (`@Test`). Hay 410 tests en `src/test`. |
| **Git / rama / commit** | Control de versiones: cada cambio queda registrado con su explicación. |
| **logback / log** | Registro de errores en archivo (`log.error(...)`), para investigar sin mostrar detalles técnicos al cajero. |
| **`.env`** | Archivo con usuario y clave de la base, **fuera del proyecto** (`~/.kiosco-sistema/.env`) para que nunca termine en GitHub ni dentro del `.jar`. |

---

## 6. Patrones y principios (con dónde mostrarlos)

| Nombre | Qué significa | Dónde |
|---|---|---|
| **Capas** | Cada capa una responsabilidad. | `ui → controller → service → dao → model`. |
| **MVP** (Model-View-Presenter) | La pantalla (View) es "tonta"; la lógica está en el Presenter, que habla con la pantalla por una interfaz. | `VentaView` + `PointOfSaleFrame` + `VentaPresenter`. |
| **DAO** (Data Access Object) | Una clase por tabla que sabe consultar/guardar. | `dao/ProductoDAO`, `dao/VentaDAO`... |
| **Strategy / enum con comportamiento** | Cada medio de pago sabe cómo se comporta; nadie hace `if (forma.equals("EFECTIVO"))`. | `MedioPago`: `afectaCaja()`, `generaDeuda()`, `requiereCliente()`. |
| **Singleton** | Una sola instancia para toda la app. | `GestorDePermisos.instancia()` (con caché de permisos). |
| **Herencia (POO) con JPA** | Lo común se escribe una vez en una clase base abstracta. | `model/EntidadBase` (`@MappedSuperclass`): id e igualdad de las 20 entidades. |
| **Execute-around** | Un método hace "lo de alrededor" (abrir, transacción, cerrar) y recibe lo de adentro como lambda. | `infra/BaseDeDatos.leer` y `enTransaccion`: los DAO solo escriben su consulta. |
| **Template Method** | Una clase base arma todo lo común y deja "huecos" (métodos abstractos) que cada subclase completa. | `ui/soporte/ListadoAbm`: filtros, botonera, tabla, baja y errores de los 5 ABM. Cada pantalla (`CategoriasFrame`, `ClientesFrame`…) solo dice sus columnas, cómo busca y qué service llama. Cambiar algo de todos los ABM es tocar un archivo. |
| **Inyección por constructor** | Una clase recibe lo que necesita en vez de crearlo adentro: se puede testear con otra cosa. | `new LoginFrame(usuarioService)`, `VentaPresenter(view, ...)`. |
| **SRP** (una responsabilidad) | Un solo dueño por tarea. | Plata en caja: sólo `CajaService.asentar`. Deuda de cliente: sólo `CuentaCorrienteService.aplicarMovimiento`. |
| **DRY** (no repetir) | Lo mismo no se escribe dos veces. | Movimientos de caja: todos por `asentar`, y qué tipos suman o restan está en un solo lugar (`TipoMovimientoCaja.ENTRAN` / `SALEN`), que usan el cierre, la grilla, el reporte y los colores. Permisos: una línea (`exigirPermiso`), resuelta siempre en `GestorDePermisos.exigir`. Acceso a la base: `BaseDeDatos`. |
| **Open/Closed** | Se agrega sin modificar lo que anda. | Medio de pago nuevo = una línea en `MedioPago`. Pantalla nueva en el menú = una línea en `ui/Modulo`. Acción de auditoría nueva = una línea en `AccionAuditoria` (código + frase). |
| **Excepciones estándar** | Se reusan las de Java en vez de inventar (Effective Java, ítem 72). | Regla de negocio = `IllegalArgumentException` / `IllegalStateException`; `UiErrores` las muestra siempre como "Atención". |
| **KISS / YAGNI** | Simple, y no programar lo que no se pidió. | Sin frameworks extra (sin Spring): los services se crean con `new`. Se borró código que nadie usaba (tanda 58). |
| **Funciones puras** | Mismo dato de entrada → mismo resultado, sin tocar base ni pantalla. Fáciles de testear. | `ArmadoPagos.armar`, `Fechas`, `Montos`, `Formato`. |

---

## 7. Seguridad (pregunta casi segura)

- **Contraseñas:** nunca se guardan en texto; se guarda un hash **BCrypt** (costo 12) con sal
  (`util/PasswordUtils`). Política de claves en `PasswordPolicy`.
- **Fuerza bruta:** 5 intentos fallidos → cuenta bloqueada unos minutos (`UsuarioService`).
  Además, `BloqueoInactividad` tapa la pantalla si el cajero se va.
- **Inyección SQL:** todas las consultas usan parámetros (`setParameter`), nunca se pega lo
  que escribe el usuario dentro del SQL.
- **Inyección de fórmulas en Excel:** al exportar CSV, `CsvUtil` neutraliza celdas que empiezan
  con `=`, `+`, `-`, `@`.
- **Permisos por rol:** cada operación del service chequea su permiso (`Permisos`,
  `GestorDePermisos`), no sólo la pantalla. Aunque alguien habilite un botón, el service dice
  que no.
- **Credenciales fuera del código:** `~/.kiosco-sistema/.env`; en GitHub sólo está la plantilla
  `.env.example`.
- **Datos personales:** los respaldos se crean con permisos sólo para el dueño
  (`infra/ArchivosPrivados`).
- **Auditoría:** las acciones sensibles quedan registradas (`AuditoriaService`, pantalla
  `LogsActividadFrame`).
- **Usuario de base acotado:** la migración `2026-09-24_usuario_bd_privilegios_acotados.sql`
  crea un usuario MySQL que sólo puede leer y escribir datos (no borrar tablas).

### 7.1 La lista de seguridad web, punto por punto

Esa lista es para aplicaciones web (un navegador que habla con un servidor). KiosMar es de
escritorio: la pantalla y las reglas corren en la misma PC y hablan directo con MySQL. Algunos
puntos no aplican tal cual, pero tienen su equivalente.

**Frase para la exposición:** *"La lista es para apps web. KiosMar es de escritorio, así que
estos son los equivalentes."*

| # | Punto | En KiosMar | Dónde mostrarlo |
|---|---|---|---|
| 1 | Claves en variables de entorno, no en el código | **Cumple.** Usuario y clave de la base en `~/.kiosco-sistema/.env`, fuera del proyecto y del `.jar`. En GitHub solo está la plantilla. | `.env.example`, `infra/HibernateUtil` |
| 2 | CORS (solo mi app puede llamar al backend) | **No aplica:** no hay servidor web ni peticiones HTTP. El equivalente es que la base solo acepte a la app: usuario MySQL con permisos mínimos y MySQL escuchando solo en la propia PC (localhost). | Migración `2026-09-24_usuario_bd_privilegios_acotados.sql` |
| 3 | Validar también en el backend | **Cumple.** Las pantallas validan para avisar rápido, pero las reglas y los permisos se vuelven a chequear en el service. Aunque alguien habilite un botón, el service rechaza. | `ClienteService` (DNI, contacto, duplicados), `ValidationUtils`, `SinPermisoException` |
| 4 | Sanitizar los inputs | **Cumple.** Las consultas usan parámetros (`setParameter`) y no hay ninguna que pegue texto del usuario. Nombres validados con listas de caracteres permitidos. CSV protegido contra fórmulas. Texto escapado antes de mostrarlo como HTML. | `ClienteDAO`, `ValidationUtils`, `CsvUtil.celda`, `Formato.htmlSeguro` |
| 5 | Rate limiting | **Cumple el equivalente.** No hay endpoints públicos. Lo que sí se puede abusar es el login: 5 claves mal seguidas bloquean la cuenta unos minutos, y BCrypt hace lento cada intento. | `UsuarioService` (`MAX_INTENTOS_FALLIDOS`), `PasswordUtils.COSTO` |
| 6 | Row level security | **Equivalente por rol.** En un kiosco los datos son del negocio, no de cada empleado: lo que cambia es *qué puede hacer* cada rol. El permiso se chequea en el service, así que no alcanza con cambiar un id. | `Permisos`, `infra/GestorDePermisos` |
| 7 | Content Security Policy | **No aplica:** no hay navegador ni JavaScript. El riesgo parecido es que Swing interpreta como HTML un texto que empieza con `<html>`. Los nombres de personas no admiten `<` (validación). Donde se arma HTML con datos, se escapan. | `Formato.htmlSeguro`, `ValidationUtils` |
| 8 | No guardar datos que no se necesitan | **Casi.** Del cliente se pide DNI y un contacto (teléfono o email) porque hacen falta para cobrar el fiado. La auditoría guarda el id afectado, no los datos personales. Ver mejoras abajo. | `ClienteService`, `AuditoriaService` |

### 7.2 Datos personales (Ley 25.326) y CRM

**Qué datos personales guarda KiosMar:**
- de los **clientes**: nombre, apellido, DNI, teléfono, email, dirección y su deuda;
- de los **usuarios**: usuario, nombre, email, y la contraseña como hash (no la contraseña).

**Qué está protegido:**
- las contraseñas, con hash BCrypt;
- las copias de seguridad, que solo puede abrir quien las creó (`ArchivosPrivados`);
- el acceso, por permisos de rol, con registro de los cambios (auditoría);
- los datos del cliente se pueden corregir (ficha), desactivar o borrar si no tiene historial.

**Qué falta para cumplir la ley del todo** (dicho honestamente):
- **Supresión:** un cliente con ventas o fiado no se puede borrar, para no perder el rastro del
  dinero. La salida correcta es *anonimizarlo*: borrar DNI y contacto y dejar las ventas.
- **Consentimiento:** al dar de alta a un cliente no queda registrado que aceptó que se guarden
  sus datos.
- **Plazo:** no hay una regla de cuánto tiempo se guardan los datos de un cliente que dejó de
  comprar.

**¿Es un CRM?** Cubre lo básico de un CRM para un kiosco:
- la ficha y el contacto del cliente;
- el historial de compras;
- la cuenta corriente con límite y vencimiento;
- el reporte de morosos.

No tiene marketing, campañas ni segmentación, porque un kiosco no lo necesita (YAGNI).

### 7.3 Mejoras propuestas (no hechas todavía)

1. **Anonimizar cliente** (Ley 25.326, supresión): borrar DNI y contacto y dejar ventas y
   deudas pagadas con "Cliente anonimizado".
2. **Columna `ip_address` de auditoría:** existe pero no se completa (todo pasa en la misma PC).
   Se puede quitar con una migración.
3. **Textos libres que se muestran en tablas** (nombre de producto o categoría, dirección):
   no se validan contra `<`. Un texto que empiece con `<html>` se mostraría como HTML. No es
   grave (solo lo cargan usuarios autorizados), pero se puede escapar en el dibujo de la tabla.
4. **Instalación:** confirmar en WampServer que MySQL escuche solo en localhost y usar el
   usuario `kiosmar_app` en vez de root, **con una contraseña propia** (el script trae
   `CAMBIAR_ESTA_PASSWORD` de ejemplo; desde la tanda 269 la app se niega a arrancar con
   esa contraseña o con `COMPLETAR` y dice qué cambiar: diagnóstico F3-07).
5. **Exportar desde el service** (hecho en la tanda 272, F3-02): toda exportación (Reportes,
   Exportación y Stock, CSV o TXT) pasa por `ReporteService.exportar`, que exige
   `REPORTES_EXPORTAR` y deja en Logs qué reporte, cuántas filas y el nombre del archivo.
   Imprimir un reporte también queda registrado.
6. **Auditoría en la misma transacción** (F3-01, decisión de Sofia: opción A). Desde la tanda
   273, la anulación, la devolución, el cierre de caja y los ingresos y retiros guardan su
   registro de Logs junto con la operación: quedan los dos o ninguno. Desde la 274, también
   el ajuste masivo de precios (con los precios anteriores, que permiten deshacerlo).
7. **Mensajes técnicos** (hecho en la tanda 270, F3-04): un error inesperado ya no muestra el
   texto de Hibernate sino "No se pudo X. El detalle quedó en el registro del sistema."; el
   detalle completo queda en el log. En la tanda 271 se completó en las tres pantallas chicas
   que faltaban (bloqueo por inactividad, apertura de caja y cambio de contraseña).

---

## 8. Evidencia de calidad (números para citar)

- **410 tests automáticos** (JUnit), todos en verde. Cubren ventas, devoluciones, caja,
  compras, permisos, login, fechas y montos.
- **Reportes validados en MySQL 9.1:** los 5 reportes dan el mismo total ($4.920.850 en
  1060 ventas).
- **Concurrencia probada** con dos cajas a la vez: fiado vs. cobro pasó de 19 deadlocks a 0;
  ficha de producto vs. ventas pasó de 71 unidades "fantasma" a 0.
- **Base caída:** antes COBRAR tardaba 8–10 s y mostraba un "no tiene permiso" falso; ahora
  avisa al instante ("Se perdió la conexión...") y el carrito no se pierde.
- **Pantallas que no se congelan:** historial y reportes cargan en segundo plano.
- **Rendimiento medido con 3 años de datos** (164.250 ventas, 410.625 renglones): buscar en el POS
  8 ms, COBRAR 30 ms, historial de ventas del mes 68 ms, reporte de ventas por día de un año
  60 ms (`docs/diagnostico/fase-5.md`).
- **Código limpio:** se borró el código sin uso y `util` se separó en `ui/soporte`, `infra` y
  `util` (tandas 58–60). En el diagnóstico de noviembre se volvió a barrer (tandas 243–247):
  métodos, constantes, imports, una dependencia vacía y dos columnas que nadie leía.

### 8.1 Diagnóstico técnico (noviembre 2026)

Se hizo una auditoría por fases, con evidencia (archivo:línea y el comando que lo prueba) y cada
hallazgo clasificado por severidad. Está completo en `docs/diagnostico/fase-N.md`.

| Fase | Tema | Hallazgos | Corregidos |
|---|---|---|---|
| 0 | Mapa y línea base | — (147 clases, 34.000 líneas, suite en verde) | — |
| 1 | Código muerto | 15 (1 MEDIA, 14 BAJA) | Todo lo huérfano (tandas 243–247) |
| 2 | Bugs activos y latentes | 6 (3 MEDIA, 3 BAJA) | Descuento por porcentaje (248) y el POS ya no muestra "Error crítico" por una regla de negocio (268) |
| 2B | Reglas de datos y bajas | 10 (1 ALTA, 4 MEDIA, 5 BAJA) | DNI, bajas de producto, proveedor con deuda, stock negativo, inactivos, largos, botones por permiso (250–255) |
| 3 | Seguridad | 8 (4 MEDIA, 4 BAJA), ninguno grave | La app no arranca con la contraseña de ejemplo (269); errores técnicos con mensaje claro (270–271); exportar e imprimir quedan en Logs (272); auditoría en la misma transacción (273–274); el resto, ver 7.3 |
| 4 | Capas y diseño | 9 (2 MEDIA, 7 BAJA): sin ciclos entre paquetes; los 4 flujos de plata siguen el mismo esquema | Los 2 MEDIA: signo de los movimientos de caja en un solo lugar (257) y ciclo entre services cortado (258) |
| 5 | Rendimiento con 3 años de datos (medido: 164.000 ventas) | 5 (1 MEDIA, 4 BAJA): POS, COBRAR y caja abierta siguen debajo de 100 ms | Historial de Caja: de 3.285 consultas a 3 (tanda 264) |
| 6 | Comentarios y nombres | 5 (1 MEDIA, 4 BAJA): Javadoc de contrato en el 99–100 % de services y DAO | Comentarios con historia y estado de pago como texto (tandas 261–263) |
| 7 | Seguridad para modificar y factibilidad a 12 meses | 3 MEDIA: ajuste masivo de precios, reset de contraseña y grilla de caja sin test; una entidad sin migración pasa los tests; la búsqueda sin acentos depende de MySQL. Instalación limpia siguiendo el README: funciona | Los 3 flujos críticos ya tienen test (267) |
| 8 | Consolidación | 61 en total: 0 CRÍTICA, 1 ALTA, 19 MEDIA, 41 BAJA. Top 5 y orden de ataque en `fase-8.md` | 29 corregidos y 2 resueltos con documentación; de los 30 pendientes, 6 conviene no tocarlos |
| R2 | **Segunda ronda** (`docs/diagnostico/ronda-2/`): coherencia de datos, roles, centavos, fechas y Logs | 16 (0 CRÍTICA, 0 ALTA, 6 MEDIA, 10 BAJA). Las 32 comprobaciones de coherencia dan 0; la plata cierra al centavo; no falta ninguna operación en Logs | Pendientes, con orden de ataque en `ronda-2/fase-7.md`; 3 decisiones de negocio abiertas |

Si preguntan *"¿cómo sabés que no hay errores?"*: *"No lo sé de memoria: lo medí. Cada regla se
probó llamando al service con datos inválidos contra MySQL (texto largo, vacío, negativo, tres
decimales); lo que falló quedó documentado, se corrigió con un test que lo reproduce, y el test
falla con el código anterior."*

---

## 9. Preguntas probables y cómo contestarlas

**¿Por qué las pantallas de alta y baja llaman al service sin pasar por un controller?** *"El
controller existe donde hay algo que coordinar: el punto de venta tiene carrito, pagos y descuento,
y `VentaPresenter` coordina todo eso (lo medí: ninguno de sus 18 métodos solo reenvía al service).
En las pantallas de alta y baja, un controller serían 30 clases que solo pasan la llamada. Por
KISS, ahí la pantalla llama al service, y la regla de negocio y el permiso siguen en el service."*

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
    `GestorDePermisos.instancia()`, que además guarda los permisos en caché 5 minutos.
18. **¿Qué es MVP?** La pantalla de venta (`PointOfSaleFrame`) sólo muestra; la lógica está en
    `VentaPresenter`, que le habla por la interfaz `VentaView`. Así la lógica se testea sin abrir
    ventanas.
19. **¿Cómo probás que funciona?** 408 tests automáticos (`mvnw.cmd test`), datos de prueba
    realistas (`CargarDatosDemo`) y pruebas manuales con checklist en cada cambio.
20. **¿Cómo trabajaste? ¿Scrum?** Por iteraciones cortas ("tandas") con un backlog priorizado:
    cada tanda tiene un objetivo, se prueba, se registra en `PROGRESO.md` y se integra a `main`
    después de probarla (equivalente a un sprint corto con su revisión).
21. **¿Qué mejorarías?** Control de versiones optimista (`@Version`) para cuando dos personas
    editan la misma ficha a la vez, y optimizar el historial de caja (hace una consulta por turno).

22. **¿Configuraste CORS?** No aplica: no hay servidor web. El equivalente es que MySQL solo
    acepte a la app: usuario con permisos mínimos y conexión local.
23. **¿Tenés rate limiting?** No hay endpoints públicos; lo que se protege es el login: 5 intentos
    y bloqueo por minutos, más BCrypt, que hace lento cada intento.
24. **¿Cumple la ley de datos personales?** En gran parte: hash de contraseñas, copias
    protegidas, permisos y auditoría. Falta anonimizar a un cliente con historial y registrar su
    consentimiento (está en mejoras propuestas).
25. **¿Es un CRM?** Un CRM básico: ficha del cliente, historial de compras, cuenta corriente con
    límite y morosos. Sin marketing, porque un kiosco no lo necesita.
26. **¿Por qué no usaste `abstract` o `do-while`?** Sí uso `abstract`: `ListadoAbm` es una clase abstracta (patrón Template Method) que
    comparten los 5 ABM. `do-while` no hizo falta.

---

## 10. Demos en vivo (preparalas antes)

> **Guion completo paso a paso:** `docs/GUION-DEMO.md` tiene la carga, la edición, la
> desactivación, la compra, la venta, el fiado, la devolución, la anulación, los reportes, el
> cierre y Logs, con el número que tiene que dar cada paso. También tiene la tabla de qué puede
> hacer cada rol y qué queda registrado para el dueño.

1. **"Es Swing":** abrir `ui/LoginFrame.java`, comentar la línea
   `com.kiosco.ui.soporte.Theme.installLookAndFeel();`, compilar y mostrar el aspecto clásico.
   Volver a dejarla como estaba.
2. **Agregar un medio de pago:** en `constants/MedioPago.java`, mostrar las 3 líneas
   (`EFECTIVO`, `TRANSFERENCIA`, `FIADO`) y explicar cada columna del comentario. No hace falta
   agregar uno real: con explicarlo alcanza.
3. **Base caída:** con la app abierta, detener MySQL desde WampServer y apretar COBRAR → aviso
   inmediato, carrito intacto. Volver a iniciar MySQL y cobrar normal.
4. **Correr los tests:** `mvnw.cmd test` en la carpeta del proyecto → "Tests run: 410,
   Failures: 0".
5. **Venta completa:** escanear, pagar mitad efectivo y mitad fiado a un cliente, mostrar el
   ticket y después la deuda en Cuentas corrientes y el ingreso en Caja.
6. **ABM y desactivados:** alta de un producto con stock 5 → intentar desactivarlo ("tiene stock
   en existencia") → stock a 0 → desactivar → en el POS escanear su código ("está desactivado:
   no se puede vender") → intentar eliminar un producto ya vendido ("Usá Desactivar").
7. **Código, en este orden:** `persistence.xml` → `HibernateUtil.getEntityManager` → `Cliente`
   (anotaciones) → `ClienteDAO.buscarActivosParaPOS` → `ProductoService.cambiarEstado` →
   `VentaView` + `VentaPresenter`.

---

## 11. Mapa rápido: "¿dónde está...?"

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
| Permisos | `constants/Permisos.java`, `infra/GestorDePermisos.java` |
| Menú principal (pantallas, permisos, atajos) | `ui/Modulo.java` |
| Acciones de auditoría y sus frases | `constants/AccionAuditoria.java` |
| Una sola caja abierta (índice en la base) | `database/migrations/2026-11-09_una_sola_caja_abierta.sql` |
| Conexión a la base | `infra/HibernateUtil.java` |
| Colores y estilos | `ui/soporte/Theme.java` |
| Mensajes de error al usuario | `util/MensajesDeError.java` (el texto) y `ui/soporte/UiErrores.java` (la ventana) |
| Contraseñas | `util/PasswordUtils.java`, `util/PasswordPolicy.java` |
| Reportes | `service/ReporteService.java`, `dao/ReporteDAO.java`, `ui/ReportesFrame.java` |
| Estructura de la base | `database/schema.sql` + `database/migrations/` |
| Datos de prueba | `herramientas/CargarDatosDemo.java` |
| Tests | `src/test/java/com/kiosco/...` (mismo paquete que lo que prueban) |

