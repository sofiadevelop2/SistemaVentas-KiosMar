# Guion de la demo en vivo (exposición)

Este guion recorre lo que suelen pedir en la defensa:
- **carga** (altas), **edición** y **desactivación**;
- **compra** (el stock sube) y **venta** (el stock baja);
- **fiado**, **devolución** y **anulación**;
- **reportes**, **cierre de caja** y **Logs**;
- **qué puede hacer cada rol** y **qué ve el dueño** de lo que hizo cada uno.

El sistema ya tiene **un mes de uso simulado** (ventas, compras, fiado, cajas, Logs), así las
pantallas y los reportes se ven como en un kiosco real. La demo en vivo se hace **hoy**, con un
producto, un proveedor, una clienta y una vendedora nuevos, para que cada número se pueda seguir.

Todos los números salieron de una corrida real del sistema sobre esa base, el 19/11/2026:
**30 comprobaciones OK, 0 fallas**. Si se siguen los mismos pasos con los mismos datos, tienen que
dar lo mismo.

---

## 0. Antes de empezar (el día de la defensa, o el anterior)

1. **Vaciar los datos de prueba:** ejecutar `database/limpiar_datos_de_prueba.sql` en phpMyAdmin.
   - **Se conservan** los usuarios, los roles, los permisos y la configuración.
   - **Se borra** lo demás: productos, ventas, caja, etc.
2. **Cargar el mes de historia:** en una ventana de comandos, en la carpeta del proyecto:
   ```
   mvnw.cmd -q package -DskipTests
   java -cp target\sistema-ventas-1.0.0-jar-with-dependencies.jar com.kiosco.herramientas.CargarDatosDemo --hasta-ayer
   ```
   - Tarda menos de un minuto y termina con "Todas las cajas cerradas; hoy no tiene movimientos".
   - Carga los 30 días anteriores a hoy. Por eso conviene correrlo **el mismo día o el día
     anterior**: si se corre antes, entre ese día y la defensa no habría ventas.
   - Si dice "la base ya tiene datos", falta el paso 1.
3. Entrar como `admin`.
4. Tener a mano esta hoja, con la columna **"Tiene que dar"** para ir comprobando en voz alta.

## Lo que ya está cargado (para mostrar antes o si lo piden)

| Pantalla | Qué se ve |
|---|---|
| Productos | 47 productos de kiosco en 10 categorías (Bebidas, Golosinas, Cigarrillos, Almacén…), con su stock. |
| Proveedores | 10 proveedores con teléfono y dirección. |
| Clientes / Cuentas Corrientes | 12 clientes; 7 con fiado y varios con deuda. |
| Historial de Ventas | Unas 1.060 ventas del último mes, con efectivo, transferencia y fiado; algunas anuladas y con devoluciones. |
| Historial de Caja | Un turno por día, todos cerrados; algunos con faltante o sobrante. |
| Historial de Compras / Cuentas a Pagar | 26 compras; algunas pagadas, otras a crédito. |
| Reportes | Rango "últimos 30 días": ventas por día, por vendedor, por producto, fiado y antigüedad de deuda. |
| Usuarios | `carla` (encargada), `lucia`, `martin` y 7 vendedores más. Contraseña `Kiosco.Demo26`; al entrar piden cambiarla. |
| Auditoría / Logs | Todo lo del mes, con quién y cuándo. |

---

## 1. Altas (carga)

| Pantalla | Qué cargar | Qué mostrar |
|---|---|---|
| Categorías | `Helados` | Probá `Helados 2`: lo rechaza, porque una categoría lleva solo letras. |
| Proveedores | `Distribuidora Norte`, CUIT `30-71234567-1`, tel. `376 448-5521` | Sin teléfono no guarda: el campo queda en rojo. |
| Productos | `Helado palito frutilla`, código `7790580123457`, Helados, Distribuidora Norte, costo `1000`, venta `1600`, stock `0`, mínimo `6` | Sin categoría o sin costo no guarda (rojo). Con venta menor que costo, pregunta antes de guardar. |
| Clientes | `Ana Pérez`, DNI `30123456`, tel. `376 455-1234` | Se le crea sola su cuenta corriente (fiado). |
| Usuarios | `rocio`, Rocío Fernández, rol **VENDEDOR**, contraseña inicial | Al entrar por primera vez, el sistema le pide cambiar la contraseña. |

**Tiene que dar:** el helado arranca con **stock 0**.

## 2. Compra: el stock SUBE

En **Nueva Compra (Stock)**:
- proveedor Distribuidora Norte, factura `A-0001-00000123`;
- **24** helados a **$1.000**;
- a crédito (sin pagar), vence en 15 días.

| Dónde mirar | Tiene que dar |
|---|---|
| Productos | Helado palito frutilla: **stock 24** |
| Movimientos de Stock | una **ENTRADA** de 24 por la compra |
| Cuentas a Pagar | deuda con el proveedor **$24.000** |

Después, en **Cuentas a Pagar**, pagarle **$10.000** por transferencia.
**Tiene que dar:** la deuda queda en **$14.000**.

## 3. Edición

En **Productos**, editar el helado y cambiar el precio de venta de $1.600 a **$1.700**.

**Tiene que dar:** en **Auditoría / Logs** aparece la acción `Editar producto` con
"Precio venta: **$1.600,00 → $1.700,00**". Queda el antes y el ahora, no solo "se editó".

## 4. Abrir la caja

**Control de Caja** → abrir con **$5.000**.
**Tiene que dar:** efectivo esperado **$5.000**.

## 5. Venta en efectivo: el stock BAJA

En el **Punto de Venta**: 2 helados, pago en efectivo.

| Dónde mirar | Tiene que dar |
|---|---|
| Ticket | total **$3.400**; el número es el que sigue al último del historial (en la prueba, **V-00001063**) |
| Productos | Helado: **stock 22** |
| Control de Caja | efectivo esperado **$8.400** |

## 6. Venta fiada

En el **Punto de Venta**: elegir la clienta **Ana Pérez**, 1 helado, forma de pago **Fiado**.

| Dónde mirar | Tiene que dar |
|---|---|
| Productos | **stock 21** |
| Cuentas Corrientes (Fiado) | Ana debe **$1.700** |
| Control de Caja | sigue en **$8.400**: el fiado no entra a la caja |

## 7. Cobro de fiado

En **Cuentas Corrientes**: Ana → Registrar Pago de Deuda → **$1.000** en efectivo.

**Tiene que dar:** Ana debe **$700** y la caja sube a **$9.400**.

## 8. Devolución de un producto: el stock SUBE

En **Historial de Ventas** (rango: hoy): la primera venta de hoy, la de 2 helados → Devolver
**1** helado.

**Tiene que dar:**
- el mensaje *"Devolución registrada. Salen $1.700,00 en efectivo de la caja."*;
- **stock 22**;
- caja **$7.700**.

## 9. Anulación de una venta

En **Historial de Ventas** (rango: hoy): la venta fiada de Ana → **Anular**, con el motivo "Error de carga".

**Tiene que dar:**
- el mensaje *"Venta anulada. Se descontaron $700,00 de la deuda del cliente. Salen $1.000,00 en
  efectivo de la caja."*;
  - Ana había pagado $1.000 de esa venta: se le devuelven en efectivo.
- **stock 23**;
- Ana debe **$0**;
- caja **$6.700**.

La venta no se borra: queda como **ANULADA** en el historial.

## 10. Desactivación

- **Desactivar el helado:** lo rechaza, porque *"el producto tiene stock en existencia"*. Un producto
  con mercadería no se puede sacar de la venta por error.
- **Para mostrar una baja que sí funciona:**
  1. crear un producto con stock 0;
  2. desactivarlo;
  3. buscarlo en el Punto de Venta: **no aparece para vender**.
- **Lo mismo vale para clientes y proveedores:** lo desactivado no aparece para elegir en
  ventas, compras ni actualización de precios.

## 11. Roles: lo que hace la vendedora

1. **Cerrar KiosMar con la X** y volver a abrirlo, entrando como `rocio`. Pide cambiar la
   contraseña.
   - **No usar "Cerrar sesión":** con la caja abierta, el sistema no deja (*"Debe cerrar la caja
     antes de cerrar sesión."*). Así obliga a que el cambio de turno pase por el arqueo.
   - Con la X la caja queda abierta y Rocío sigue vendiendo en el mismo turno. Se puede mostrar
     como otra regla del sistema.
2. **Mostrar el menú:** tiene menos pantallas (ver la tabla de la sección 15).
3. **Vender 1 helado en efectivo.**
   **Tiene que dar:** **stock 22**, caja **$8.400**.
4. En **Historial de Ventas**, Rocío **no tiene el botón Anular**.
   - Aunque se intentara por otro lado, el sistema responde *"No tiene permiso para anular
     ventas."*
   - El permiso se controla en el service, no solo en la pantalla, y el intento queda en Logs
     como `Intento sin permiso`.
5. Cerrar KiosMar con la X y volver a entrar como `admin`.

## 12. Reportes

En **Reportes**, rango: **hoy** (desde y hasta la fecha de hoy).

| Reporte | Tiene que dar | Por qué |
|---|---|---|
| Ventas por día | **$3.400** | $3.400 de la primera venta, menos $1.700 devueltos, más $1.700 de Rocío. La anulada no cuenta. |
| Productos más vendidos | Helado: **2 unidades** | 2 − 1 devuelta + 1 de Rocío |

Después, cambiar el rango a **los últimos 30 días** para mostrar los reportes con todo el mes.

## 13. Cierre de caja

**Control de Caja** → Cerrar → contado **$8.400**.
**Tiene que dar:** diferencia **$0**. En **Historial de Caja** aparece el turno cerrado.

## 14. Logs: lo que ve el dueño

En **Auditoría / Logs**, con el rango **Desde: hoy**, el registro de la demo queda en este orden,
con quién lo hizo. Se muestra lo que dice la columna **Acción**:

```
admin  Inicio de sesión
admin  Crear categoria → Crear proveedor → Crear producto → Crear cliente → Crear usuario
admin  Registrar compra → Pago proveedor
admin  Editar producto        (Precio venta: $1.600,00 → $1.700,00)
admin  Abrir caja → Procesar venta → Procesar venta → Cobro de fiado
admin  Devolución de ítem → Anular venta
admin  Cierre de sesión       (Cerró KiosMar)
rocio  Inicio de sesión → Cambio de su contraseña → Procesar venta → Cierre de sesión
admin  Inicio de sesión → Cerrar caja
```

La columna **Detalle** lo dice en una frase, por ejemplo *"Rocío Fernández registró una venta"* o
*"Administrador Sistema anuló una venta"*.

- **Filtro por usuario:** elegir **rocio** muestra solo lo que hizo ella. Sacando el filtro de
  fecha, elegir **lucia** muestra todo lo que hizo en el mes.
- **Filtro por acción:** elegir `Anular venta` muestra todas las anulaciones, con quién, cuándo
  y el motivo.

---

## 15. Qué puede hacer cada rol (comprobado)

El menú muestra solo las pantallas del rol, y los botones que el rol no puede usar no aparecen
o están deshabilitados. **Además, cada service vuelve a controlar el permiso.** Por eso, aunque
alguien llegara a la acción por otro camino, el sistema la rechaza.

**Pantallas del menú:**

| Pantalla | Vendedor | Encargado | Administrador (dueño) |
|---|:-:|:-:|:-:|
| Punto de Venta | ✓ | ✓ | ✓ |
| Control de Caja (abrir, cerrar, ingresos y retiros) | ✓ | ✓ | ✓ |
| Historial de Ventas | ✓ | ✓ | ✓ |
| Clientes y Cuentas Corrientes (Fiado) | ✓ | ✓ | ✓ |
| Movimientos de Stock (consulta) | ✓ | ✓ | ✓ |
| Historial de Caja | — | ✓ | ✓ |
| Productos, Categorías, Proveedores | — | ✓ | ✓ |
| Nueva Compra, Historial de Compras | — | ✓ | ✓ |
| Reportes (ver y exportar) | — | ✓ | ✓ |
| Auditoría / Logs | — | ✓ | ✓ |
| Cuentas a Pagar (pagar a proveedores) | — | — | ✓ |
| Usuarios | — | — | ✓ |
| Configuración del Sistema | — | — | ✓ |

**Acciones dentro de las pantallas:**

| Acción | Vendedor | Encargado | Administrador (dueño) |
|---|:-:|:-:|:-:|
| Cobrar una deuda de fiado | ✓ | ✓ | ✓ |
| Devolver un producto | solo del turno abierto | ✓ | ✓ |
| Anular una venta | — | ✓ | ✓ |
| Editar productos (incluido el precio) | — | ✓ | ✓ |
| Cambiar el límite de fiado de un cliente | — | ✓ | ✓ |
| Actualización masiva de precios (%) | — | — | ✓ |
| Anular una compra | — | — | ✓ |

**Cómo se comprobó:** con las cuentas `lucia` (vendedora) y `carla` (encargada).
- **Se abrieron las 17 pantallas del menú con cada rol:** ninguna dio error.
- **Se intentó cada acción con los services reales.** Lo que el rol no tiene se rechaza con un
  mensaje claro, por ejemplo:
  - *"No tiene permiso para anular ventas."*;
  - *"No tiene permiso para registrar pagos a proveedores."*;
  - *"No tiene permiso para actualizar precios."*.

## 16. Qué queda registrado para el dueño

**Cada operación que cambia algo queda en Logs** con:
- **quién** la hizo;
- **cuándo**;
- **qué** cambió.

Ejemplos reales de la prueba:

```
Usuario  Acción             Datos
lucia    Procesar venta     VentaId: 1071
lucia    Devolución de ítem Venta #V-00001071 | x1 | $1.600,00 (CC $0,00 | Efectivo $1.600,00 | Transferencia $0,00)
lucia    Cobro de fiado     CC #1 | Monto: $1.000,00 | Forma: EFECTIVO
lucia    Retiro caja        Monto: $500,00 | Pago de flete
carla    Editar producto    Producto: Coca-Cola 500 ml | Precio venta: $1.600,00 → $1.700,00
carla    Límite de fiado    Cliente: Ana Martínez | Límite: $60.000,00 → $70.000,00
carla    Anular venta       ANULACION_VENTA: El cliente se arrepintió
lucia    Intento sin permiso  Usuario: lucia | Permiso: VENTAS_ANULAR | No tiene permiso para anular ventas.
carla    Intento sin permiso  Usuario: carla | Permiso: CUENTAS_PAGAR | No tiene permiso para registrar pagos a proveedores.
```

**También quedan registrados:**
- inicios y cierres de sesión (con cómo salió: "Cerró sesión", "Cerró KiosMar" o cambio de
  usuario desde la pantalla bloqueada);
- cuentas bloqueadas por 5 claves erróneas;
- cambios y reseteos de contraseña;
- cambios de configuración;
- exportaciones e impresiones de reportes.- **los intentos sin permiso:** si alguien intenta algo que su rol no permite, el sistema lo
  rechaza y deja en Logs quién fue, qué permiso le faltaba y el mensaje que vio.
  - Navegando normalmente no aparecen, porque la pantalla ni muestra el botón: al abrir las
    17 pantallas con los 3 roles quedaron **0** intentos.
  - Si aparece uno, es porque alguien buscó otro camino.
  - **Para verlos:** en Logs, filtrar la acción `Intento sin permiso`.
