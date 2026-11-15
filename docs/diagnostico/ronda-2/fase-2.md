# Diagnóstico KiosMar, ronda 2 — Fase 2: recorrido por rol

Fecha: 2026-11-15. Rama analizada: `soso/tanda-287`. La suite tiene 387 tests y está en verde.

En esta fase no se modificó código.

**Por qué esta fase.** La primera ronda verificó que cada service exige su permiso (F3, F4-02).
Acá se mira desde el otro lado, el del usuario: qué ve y qué puede hacer de verdad un
**Vendedor** y un **Encargado**. La pregunta es si lo que la pantalla ofrece coincide con lo que
el service permite, y si hay operaciones de plata que un rol puede hacer por un camino y no por otro.

**Cómo se hizo:**
1. **Matriz de permisos** sacada de la base (`roles_permisos`, base de prueba `diag_r2`).
2. **Menú por rol:** de `ui/Modulo.java:21-42`, más las capturas de la ventana principal con
   `lucia` (Vendedor) y `carla` (Encargada).
3. **Permisos de cada service:** qué permiso exige cada método (script sobre `service/*.java`).
4. **Botones de cada pantalla:** cuáles se esconden según el permiso
   (`grep tienePermiso ui/*.java`).
5. **Prueba en vivo** sobre `diag_r2`, entrando como `lucia` y `carla` con los services reales
   (`/home/user/capturas/r2f2/PorRol.java` y `DevolverVieja.java`). El `.env` de prueba se restauró.

---

## Qué tiene cada rol

| Permiso | Admin | Encargado | Vendedor |
|---|:-:|:-:|:-:|
| Vender, abrir y cerrar caja, ingresos y retiros, historial de ventas | ✓ | ✓ | ✓ |
| **Devolver artículos** (`DEVOLVER_VENTAS`) | ✓ | ✓ | **✓** |
| **Anular una venta** (`VENTAS_ANULAR`) | ✓ | ✓ | ✗ |
| Ver movimientos de stock, gestionar clientes | ✓ | ✓ | ✓ |
| Productos, categorías, proveedores, compras, reportes, Logs, historial de caja | ✓ | ✓ | ✗ |
| **Cobrar deuda de fiado y fijar límites** (`CUENTAS_CORRIENTES_GESTION`) | ✓ | ✓ | ✗ |
| Ajuste masivo de precios, anular compras, Cuentas a Pagar | ✓ | ✗ | ✗ |
| Usuarios, Configuración | ✓ | ✗ | ✗ |

**Menú (captura: `img/menus-por-rol.png`, Vendedor a la izquierda y Encargado a la derecha):**
- **Vendedor:** Punto de Venta, Control de Caja, Historial de Ventas, Movimientos de Stock,
  Clientes y Cuentas Corrientes (Fiado).
- **Encargado:** todo, salvo Cuentas a Pagar, Usuarios y Configuración.
- Cada ítem del menú coincide con el permiso que exige su pantalla (`Modulo.java`), y el service
  vuelve a exigirlo.

**Prueba en vivo:**
```
lucia   rechazado  | Fiado: Registrar Pago de Deuda $100 -> SinPermisoException: No tiene permiso para cobrar deuda de cuenta corriente.
lucia   rechazado  | Fiado: Configurar límite            -> SinPermisoException: No tiene permiso para modificar el límite de crédito.
lucia   PERMITIDO  | POS: cobrar deuda vieja $100 junto con una venta
lucia   rechazado  | POS: alta rápida de producto        -> SinPermisoException: No tiene permiso para crear o editar productos.
carla   rechazado  | Productos: Actualización Masiva     -> SinPermisoException: No tiene permiso para actualizar precios.
carla   rechazado  | Historial de Compras: Anular Compra -> SinPermisoException: No tiene permiso para cancelar compras.
```

---

## Hallazgos

### R2-04 — Un vendedor puede devolver por completo cualquier venta vieja y sacar el efectivo de la caja de hoy

| Campo | Contenido |
|---|---|
| **ID** | R2-04 |
| **Archivo** | `service/VentaService.java` (`devolverItem` exige solo `DEVOLVER_VENTAS`); permiso del rol Vendedor en `roles_permisos` |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO (reproducido) |
| **Alcance** | SIMPLE a MEDIA (según la regla que se elija) |

**Evidencia** (`DevolverVieja.java` sobre `diag_r2`, como `lucia`). La venta es la V-00000463, del 27/10,
hecha por `martin`, en efectivo, por $18.100:
```
efectivo esperado antes:   50400.00
devolver detalle 703 x1: Devolución registrada. - Salen $2.900,00 en efectivo de la caja.
devolver detalle 704 x1: Devolución registrada. - Salen $3.200,00 en efectivo de la caja.
devolver detalle 705 x3: Devolución registrada. - Salen $12.000,00 en efectivo de la caja.
efectivo esperado después: 32300.00
```

**Problema:**
- Anular está reservado al Encargado, y además solo se puede hacer en el turno abierto. La razón
  documentada es que mover plata de un día ya cerrado tiene que pasar por alguien con más
  responsabilidad.
- Devolver artículo por artículo hace lo mismo que anular: vuelve el stock y sale el efectivo.
  Pero lo puede hacer el Vendedor, **sobre ventas de cualquier fecha y de cualquier vendedor,
  sin tope ni autorización.**

**Riesgo:**
- Una devolución falsa saca efectivo del cajón, y el arqueo del turno da bien porque el sistema
  "espera" esa salida.
- Queda registrada en Logs (`DEVOLUCION_ITEM`, con venta, importe y usuario), así que se puede
  detectar después, pero el sistema no la frena.
- El stock sube por mercadería que no volvió, y eso solo aparece en un conteo físico.

**Acción:** es **DECISIÓN DE NEGOCIO**. Opciones, de menor a mayor control:
- (a) el Vendedor solo devuelve ventas del **turno abierto**; las más viejas, el Encargado;
- (b) un tope de días, por ejemplo 7;
- (c) sacarle `DEVOLVER_VENTAS` al Vendedor.

La (a) es la misma regla que ya tiene anular, y es la más simple de explicar.

### R2-05 — Cobrar deuda de fiado: el Vendedor puede desde el punto de venta, pero no desde la pantalla de Fiado

| Campo | Contenido |
|---|---|
| **ID** | R2-05 |
| **Archivo** | `service/CuentaCorrienteService.java:124-125` (`registrarPagoDeuda` exige `CUENTAS_CORRIENTES_GESTION`); `service/VentaService.java:743` (el cobro de deuda vieja dentro de una venta exige solo `VENTAS_NUEVA`) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO (reproducido) |
| **Alcance** | SIMPLE |

**Evidencia:** ver la prueba en vivo de arriba. `lucia` es rechazada en Fiado y aceptada en el
punto de venta, por el mismo cobro de $100 a la misma cuenta.

**Problema:** es la misma operación (entra plata y baja la deuda del cliente), con dos reglas
distintas según la pantalla. O el Vendedor puede cobrar fiado o no puede, pero hoy depende de por
dónde lo haga.

**Riesgo:**
- Si la intención es que el Vendedor no cobre, el punto de venta lo deja igual.
- Si la intención es que sí cobre (lo normal en un kiosco: el cliente viene a pagar y lo atiende
  quien está en la caja), la pantalla de Fiado lo rechaza y lo obliga a "inventar" una venta para
  poder cobrar.

**Acción:** **DECISIÓN DE NEGOCIO**. Recomendación: el cobro de deuda es una operación de caja, así
que debería exigir el mismo permiso en los dos caminos. Se puede dejar `CUENTAS_CORRIENTES_GESTION`
solo para fijar límites. Si se decide lo contrario, el punto de venta tiene que pedir el permiso
para agregar deuda vieja.

### R2-06 — Botones a la vista que el rol no puede usar: al hacer clic, "No tiene permiso"

| Campo | Contenido |
|---|---|
| **ID** | R2-06 |
| **Archivo** | `ui/CuentasCorrientesFrame.java:188-190` (Configurar Límite, Registrar Pago); `ui/PointOfSaleFrame.java:443` (alta rápida de producto); `ui/ProductManagementFrame.java:103` (Actualización Masiva); `ui/HistorialComprasFrame.java:133` (Anular Compra); `ui/HistorialVentasFrame.java:465` (Anular) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA (5 pantallas) |

**Evidencia:** `grep -n tienePermiso ui/*.java`. Solo Clientes (tanda 255), Historial y Detalle de
Ventas adaptan sus botones al permiso. En las 5 pantallas de arriba el botón aparece igual, y el
service lo rechaza (prueba en vivo).

**Problema:** el permiso está bien cuidado: el service no deja hacerlo. Pero el usuario ve un
botón, lo usa y recibe un rechazo. Es el mismo caso que F2B-09, que se corrigió solo en Clientes.

**Riesgo:** confusión ("¿por qué me ofrece algo que no puedo hacer?"). No hay riesgo de seguridad.

**Acción:** esconder o deshabilitar esos botones según el permiso, como se hizo en Clientes
(`ListadoAbm.permisoDeBaja`). **Conviene hacerla después de R2-04 y R2-05**, porque esas decisiones
cambian qué botones le quedan al Vendedor en Fiado y en el historial.

### R2-07 — "Acceso denegado" al anular, y un Javadoc que dice que la pantalla audita

| Campo | Contenido |
|---|---|
| **ID** | R2-07 |
| **Archivo** | `ui/HistorialVentasFrame.java:466` (mensaje) y `:460-461` (Javadoc) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:**
```
HistorialVentasFrame.java:466  Avisos.advertencia(this, "Acceso denegado");
HistorialVentasFrame.java:460  "...5) llamar a VentaService.anularVenta y 6) registrar la anulación en la auditoría..."
$ grep -n "auditoriaService\.\|registrarAccion" ui/*.java   → solo LogsActividadFrame (lectura)
diag_r2: 8 ventas anuladas, 8 filas ANULAR_VENTA   → no se audita dos veces
```

**Problema:**
- **El mensaje:** el resto del sistema dice "No tiene permiso para…" con el motivo. Este dice solo
  "Acceso denegado".
- **El Javadoc:** dice que la pantalla registra la auditoría, pero desde la tanda 273 la escribe
  el service, en la misma transacción. Es un comentario que miente, la misma categoría que la
  Fase 6.

**Acción:** usar el mensaje estándar y corregir el paso 6 del Javadoc.

---

## Sin hallazgos (qué se buscó)

- **Menú contra permiso:** cada ítem de `Modulo.java` coincide con el permiso que exige el service
  para leer esa pantalla. Un rol no ve pantallas que el service le niega.
- **Escalada:** ninguna operación de un rol menor pasa por un camino que saltee el service. Todos
  los rechazos de la prueba en vivo vinieron del service, no de la pantalla.
- **Encargado sin Cuentas a Pagar:** registra compras a crédito (`COMPRAS_NUEVA`) pero no las paga.
  Es coherente con el rol: el pago lo hace el Administrador.

## Lo que no se pudo verificar

- **Roles personalizados:** solo se probaron los tres de fábrica. Un rol nuevo con permisos
  mezclados podría dejar combinaciones raras de botones, y eso se ve en R2-06.

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| R2-04 | MEDIA | CONFIRMADO | SIMPLE–MEDIA | El vendedor devuelve completa cualquier venta vieja y saca el efectivo (decisión) |
| R2-05 | MEDIA | CONFIRMADO | SIMPLE | Cobrar fiado: permitido desde el punto de venta, rechazado en Fiado (decisión) |
| R2-06 | BAJA | CONFIRMADO | MEDIA | 5 botones a la vista que el rol no puede usar |
| R2-07 | BAJA | CONFIRMADO | SIMPLE | "Acceso denegado" al anular y un Javadoc desactualizado |

**Totales:** 2 MEDIA y 2 BAJA. Las dos MEDIA son decisiones de negocio.
