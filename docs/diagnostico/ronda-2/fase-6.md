# Diagnóstico KiosMar, ronda 2 — Fase 6: auditoría completa

Fecha: 2026-11-15. Rama analizada: `soso/tanda-292`. La suite tiene 387 tests y está en verde.

En esta fase no se modificó código.

> **Fase R2-5 (backup y restauración): pospuesta por decisión de Sofia.** Ver la nota al final.

**Por qué esta fase.** Sofia fijó la regla: "se registra TODO lo que se hace en el sistema". La
primera ronda revisó *cuándo* se escribe la auditoría (F3-01, resuelto en las tandas 273-274). Esta
fase revisa dos cosas:
- **que no falte ninguna operación** en Logs;
- **que lo que queda escrito alcance para reconstruir qué pasó.**

**Cómo se hizo:**
1. **En el código:** cada método público de `service/*.java` que escribe en la base, revisado para
   ver si escribe la auditoría (script sobre el código).
2. **En los datos:** la cantidad de registros de cada acción en `auditoria`, comparada con la cantidad
   de operaciones reales en las tablas, sobre el mes simulado de `diag_r2`.
3. **En vivo:** ediciones e intentos de login con los services reales
   (`/home/user/capturas/r2f6/Ediciones.java`), mirando qué queda escrito.

---

## 1. ¿Falta alguna operación en Logs?

**En el código:** los 33 métodos que escriben en la base registran auditoría. La única excepción es
`BackupService.ejecutarBackup`, que ya figura como **F3-03** (pendiente desde la primera ronda).

**En los datos**, comparados uno a uno:

| Operación | Cantidad real | Registros en Logs |
|---|---:|---:|
| Ventas | 1.085 | 1.085 `PROCESAR_VENTA` ✓ |
| Anulaciones | 8 | 8 ✓ |
| Devoluciones (renglones) | 13 | 13 ✓ |
| Aperturas / cierres de caja | 31 / 30 | 31 / 30 ✓ |
| Ingresos / retiros manuales | 5 / 14 | 5 / 14 ✓ |
| Cobros de fiado | 21 | 21 ✓ |
| Compras | 30 | 30 ✓ (cada una dice "Abonado … · Pagos: N") |
| Pagos a proveedor después de la compra | 9 | 9 ✓ (los otros 22 se pagaron con la compra y figuran en su registro) |
| Altas de producto, cliente, categoría, proveedor y usuario | 50 · 12 · 10 · 10 · 10 | iguales ✓ |

**No falta ninguna operación.**

## 2. ¿Lo que queda escrito sirve?

```
[cambiar precio de un producto]     EDITAR_PRODUCTO   | antes: - | ahora: Producto: Agua saborizada Levité 1,5 L
[corregir stock de un producto]     EDITAR_PRODUCTO   | antes: - | ahora: Producto: Alfajor Guaymallén dulce de leche
[cambiar teléfono de un cliente]    EDITAR_CLIENTE    | antes: - | ahora: Cliente: Diego Acosta
[cambiar teléfono de un proveedor]  EDITAR_PROVEEDOR  | antes: - | ahora: Proveedor: Almacén Mayorista Sosa
[renombrar una categoría]           EDITAR_CATEGORIA  | antes: - | ahora: Categoría: Almacén Varias
[cambiar el nombre del negocio]     CAMBIO_CONFIGURACION | ahora: nombre_negocio: KiosMar → KiosMar Centro   ✓
[5 intentos de login con clave mala] -> SIN REGISTRO EN LOGS
   intento 5: Cuenta bloqueada por demasiados intentos fallidos. Volvé a intentar en 15 minuto(s).
```

---

## Hallazgos

### R2-15 — Las ediciones dicen quién editó y qué registro, pero no qué cambió (por ejemplo, el precio)

| Campo | Contenido |
|---|---|
| **ID** | R2-15 |
| **Archivo** | `service/ProductoService.java:457` (`EDITAR_PRODUCTO` con "Producto: nombre"); lo mismo en `ClienteService`, `ProveedorService`, `CategoriaService` y `UsuarioService` (`EDITAR_*`). Contraejemplo correcto: `ConfiguracionService.set` ("clave: viejo → nuevo") |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO (reproducido) |
| **Alcance** | MEDIA (5 services; empezar por Producto) |

**Evidencia:** ver la sección 2. Cambiar el precio de venta de un producto deja solo
"Producto: Agua saborizada Levité 1,5 L". No figura ni el precio anterior ni el nuevo.

**Problema:**
- Con la regla de Sofia ("se registra TODO"), Logs tiene que poder contestar *"¿quién cambió el
  precio de la Coca y de cuánto a cuánto?"*. Hoy contesta quién y cuándo, pero no el cambio.
- El stock sí se puede reconstruir, porque `movimientos_stock` guarda el anterior y el nuevo.
- **El precio y el costo no quedan en ningún lado.**
- Además, `registrarAccion` guarda siempre `registro_id = 0` (`AuditoriaService.java:156` y `:195`), así que
  el registro solo se identifica por su nombre: si después se lo renombra, se pierde el hilo.

**Riesgo:** un cambio de precio no autorizado, o un error de tipeo (1600 → 160), queda en Logs sin
el dato que hace falta para detectarlo y corregirlo. Es lo más sensible de un kiosco después de la
caja.

**Acción:** en las ediciones, escribir solo los campos que cambiaron, con el mismo formato que ya
usa Configuración. Por ejemplo: "Precio venta: $1.600,00 → $1.700,00 · Costo: $1.000,00 → $1.050,00".
- **Primero Producto** (precio de venta, costo, stock, activo, categoría): es lo que mueve plata.
- **Después**, si se quiere, Cliente, Proveedor, Categoría y Usuario.
- De paso, guardar el `registro_id` del producto.

### R2-16 — Los intentos de login fallidos y el bloqueo de una cuenta no quedan en Logs

| Campo | Contenido |
|---|---|
| **ID** | R2-16 |
| **Archivo** | `service/UsuarioService.java:93-182` (`autenticar`: audita solo el ingreso correcto, `INICIO_SESION` en `:130`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO (reproducido) |
| **Alcance** | SIMPLE |

**Evidencia:** 6 intentos con clave mala para `martin`. Al quinto, la cuenta se bloquea 15 minutos
(la regla funciona), pero en `auditoria` no aparece ninguna fila nueva.

**Problema:** el bloqueo por intentos fallidos protege la cuenta, pero el administrador no se entera
de que alguien estuvo probando contraseñas, ni de qué cuenta quedó bloqueada.

**Riesgo:** bajo en un kiosco de un solo puesto, pero es justo el tipo de evento que un registro de
actividad debería mostrar.

**Acción:** registrar el **bloqueo** (una fila: "Cuenta bloqueada por 5 intentos fallidos"). No
conviene registrar cada intento fallido, para no llenar Logs de ruido. Ojo con F3-08: el mensaje al
usuario sigue igual; esto es solo para Logs.

---

## Sin hallazgos (qué se buscó)

- **Cobertura:** ninguna operación que escribe en la base deja de registrarse, salvo el backup (F3-03).
- **Ventas, caja, fiado y compras:** los registros incluyen montos y medios ("Abonado · Saldo ·
  Pagos", "Monto: $… | motivo", "Venta #… | detalle | x3 | $…").
- **Configuración:** registra el valor anterior y el nuevo.
- **Una sola fila por operación:** no hay registros duplicados. Por ejemplo, 8 anulaciones dan 8
  filas, aunque un comentario de `HistorialVentasFrame` diga lo contrario (R2-07).

## Fase R2-5 — Backup y restauración (pospuesta)

Sofia decidió dejarla para más adelante. Queda anotado lo que se vio al plantearla:
- la app **hace** backups (Respaldar Ahora y el script para la tarea programada de Windows);
- **no hay instrucciones de cómo restaurarlos**, ni en el README ni en `GUIA-EXPOSICION.md`
  (`grep -i restaur` no encuentra nada).

Cuando se retome: restaurar un backup en una base aparte, verificar que la app arranca y que los
datos coinciden (con `comprobaciones-coherencia.sql`), y escribir los pasos de restauración.

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| R2-15 | MEDIA | CONFIRMADO | MEDIA | Las ediciones no dicen qué cambió: un cambio de precio no deja el valor anterior ni el nuevo |
| R2-16 | BAJA | CONFIRMADO | SIMPLE | El bloqueo de una cuenta por intentos fallidos no queda en Logs |

**Totales:** 1 MEDIA y 1 BAJA.

**Lo más importante:** **no falta ninguna operación en Logs.** Lo que falta en las ediciones es el
"de cuánto a cuánto".
