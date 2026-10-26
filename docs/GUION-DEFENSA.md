# Guion para la defensa — ABM, ventas y desactivados, y cómo está hecho

Orden sugerido:
1. **ABM**: qué se puede dar de alta, modificar y dar de baja, y con qué reglas.
2. **Cómo interactúan las ventas con lo desactivado**: es la pregunta que siempre hacen.
3. **Cómo está hecho**: conexión → JPA → DAO → Service → pantalla (MVC), con el código real.

Cada bloque trae una **frase para decir** y **qué archivo abrir**.

---

## 1. ABM (Alta, Baja, Modificación)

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
| ¿Cuándo se permite? | Casi siempre (ver reglas abajo). | Solo si **nunca** se usó (sin ventas, compras, etc.). |
| Para qué sirve | Dejar de usar algo sin perder el historial. | Corregir una carga equivocada (un duplicado). |

**¿Por qué no borrar siempre?** Porque una venta vieja apunta a su producto y a su cliente. Si
se borraran, el ticket y los reportes quedarían con huecos. Además la base no lo permite: las
claves foráneas (FK) impiden borrar una fila que otra tabla usa.

### Reglas por entidad (todas en el service, no en la pantalla)

| Entidad | Alta / Modificación | Desactivar se rechaza si... | Eliminar se rechaza si... | Archivo |
|---|---|---|---|---|
| **Producto** | Nombre y código de barras sin duplicar; precios y stock válidos. Cada cambio de stock deja un movimiento. | Tiene **stock** (hay que dejarlo en 0) | Alguna vez se **vendió o compró** | `ProductoService` |
| **Categoría** | Nombre sin duplicar. | Tiene **productos activos** | Tiene **productos** (activos o no) | `CategoriaService` |
| **Proveedor** | CUIT, teléfono y email con formato válido. | Tiene **compras sin pagar** | Tiene **compras o productos** | `ProveedorService` |
| **Cliente** | Nombre, apellido, DNI de 8 dígitos sin duplicar, y teléfono o email. **Al darlo de alta se le crea su cuenta de fiado.** | Tiene **deuda** | Tiene **ventas o movimientos de fiado** | `ClienteService` |
| **Usuario** | Usuario único, contraseña con política (se guarda con hash BCrypt). | — | Es **uno mismo**, o tiene **ventas, caja o auditoría** | `UsuarioService` |

Además, en todas:
- **Permisos:** cada operación exige su permiso (por ejemplo `PRODUCTOS_GESTION`,
  `CLIENTES_ELIMINAR`). Sin permiso, el service lanza `SinPermisoException`.
- **Auditoría:** cada alta, modificación, desactivación y borrado queda registrada (pantalla
  Auditoría / Logs).

---

## 2. Cómo interactúan las ventas con lo desactivado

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
  borra).
- *¿Y si devuelve un solo producto?* `devolverItem`: devuelve ese stock y dice cuánto sale de la
  caja y cuánto por transferencia.
- *¿Y si no hay stock?* Un vendedor no puede vender en negativo; un administrador sí (queda
  avisado).
- *¿Y si dos cajas venden el último a la vez?* El producto se bloquea durante la venta: la
  segunda ve que no alcanza y se rechaza.

---

## 3. Cómo está hecho (con el código)

**Frase:** *"Está en capas: la pantalla le pide al service, el service aplica las reglas y usa
al DAO, el DAO habla con la base a través de JPA, y JPA usa la conexión que arma HibernateUtil."*

```
Pantalla (ui)  →  Service (reglas)  →  DAO (consultas)  →  JPA/Hibernate  →  MySQL
                                                          ↑
                                         HibernateUtil (conexión, .env, pool)
```

### 3.1 La conexión — `infra/HibernateUtil.java` + `META-INF/persistence.xml`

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

### 3.2 JPA: una clase = una tabla — `model/Cliente.java`

```java
@Entity                         // esta clase se guarda en la base
@Table(name = "clientes")       // en la tabla "clientes"
public class Cliente {

    @Id                                                  // clave primaria
    @GeneratedValue(strategy = GenerationType.IDENTITY)  // la genera MySQL (AUTO_INCREMENT)
    @Column(name = "id")
    private Integer id;

    @Column(name = "nombre", nullable = false, length = 100)
    private String nombre;

    @Column(name = "documento", unique = true, length = 50)
    private String documento;
    ...
    @Column(name = "activo")
    private Boolean activo;      // ← la baja lógica es este campo
```

**Frase:** *"JPA es el estándar de Java para guardar objetos en tablas, y Hibernate es la
implementación que uso. Con las anotaciones le digo qué tabla y qué columna es cada cosa, y no
escribo los INSERT ni los UPDATE a mano."*

### 3.3 DAO: las consultas — `dao/ClienteDAO.java`

```java
public List<Cliente> buscarActivosParaPOS(String texto, int max) throws SQLException {
    EntityManager em = HibernateUtil.getEntityManager();      // 1. abro la conversación
    try {
        return em.createQuery(
            "SELECT c FROM Cliente c " +                       // 2. JPQL: consulta sobre la CLASE
            "WHERE c.activo = true AND (" +                    //    solo activos
            "     c.nombre LIKE :patron " +                    //    :patron es un PARÁMETRO
            "  OR c.apellido LIKE :patron ...) " +
            "ORDER BY c.apellido, c.nombre",
            Cliente.class
        )
        .setParameter("patron", "%" + texto.trim() + "%")     // 3. el texto va como parámetro
        .setMaxResults(max)                                    //    (evita inyección SQL)
        .getResultList();
    } catch (Exception e) {
        throw new SQLException("Error en buscarActivosParaPOS clientes: " + e.getMessage(), e);
    } finally {
        em.close();                                            // 4. siempre se cierra
    }
}
```

**Frase:** *"El DAO solo sabe consultar y guardar; no decide nada. Uso JPQL, que se escribe sobre
las clases y no sobre las tablas, y lo que tipea el usuario siempre va como parámetro, nunca
pegado en la consulta."*

### 3.4 Service: las reglas — `service/ProductoService.java` (la baja)

```java
public void cambiarEstado(Integer productoId, boolean activar, Usuario usuario) throws Exception {
    if (!usuarioService.hasPermission(usuario, Permisos.PRODUCTOS_GESTION))      // 1. permiso
        throw new SinPermisoException(...);
    if (!activar) {
        Producto producto = productoDAO.findById(productoId);
        if (producto.getStockActual() != null && producto.getStockActual() > 0)   // 2. regla
            throw new IllegalStateException(NO_DESACTIVAR_CON_STOCK);
    }
    productoDAO.cambiarEstado(productoId, activar);                              // 3. DAO
    auditoriaService.registrarAccion(usuario,                                    // 4. auditoría
        activar ? "ACTIVAR_PRODUCTO" : "DESACTIVAR_PRODUCTO", "productos", "ProductoId: " + productoId);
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

### 3.5 La pantalla y el MVC — `ui/` y `controller/`

**MVC** separa **M**odelo (los datos), **V**ista (la pantalla) y **C**ontrolador (la lógica que
une las dos). En KiosMar:

| MVC | En KiosMar |
|---|---|
| Modelo | `model/` (las entidades) + `service/` y `dao/` (reglas y datos) |
| Vista | `ui/` (las pantallas Swing) |
| Controlador | `controller/VentaPresenter` en el punto de venta; en los ABM, la propia pantalla llama al service |

**El punto de venta usa MVP** (Modelo-Vista-Presentador), una variante de MVC en la que la vista
es "tonta":
- `ui/VentaView` es una **interfaz**: la lista de cosas que la pantalla sabe hacer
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

### 3.6 Una baja de punta a punta (para recorrer en vivo)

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

## 4. Demo sugerida (10 minutos)

1. **ABM de producto:** alta de un producto con stock 5 → intentar desactivarlo (*"tiene stock en
   existencia"*) → ajustar el stock a 0 → desactivar → mostrarlo con "Mostrar inactivos".
2. **Venta con desactivado:** en el POS, escanear su código → *"está desactivado: no se puede
   vender"*.
3. **Eliminar con historial:** intentar eliminar un producto vendido → *"tiene ventas o compras
   registradas. Usá Desactivar"*.
4. **Cliente:** alta (se crea su cuenta de fiado) → venderle fiado → intentar desactivarlo
   (*"tiene deuda pendiente"*).
5. **Código:** abrir en este orden `persistence.xml` → `HibernateUtil.getEntityManager` →
   `Cliente` (anotaciones) → `ClienteDAO.buscarActivosParaPOS` →
   `ProductoService.cambiarEstado` → `VentaView` + `VentaPresenter`.

Para las palabras de Java que aparezcan, ver `docs/COMO-LEER-EL-CODIGO.md`. Para más preguntas,
`docs/GUIA-EXPOSICION.md`.
