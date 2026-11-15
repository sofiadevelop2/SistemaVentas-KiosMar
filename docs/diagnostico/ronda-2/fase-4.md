# Diagnóstico KiosMar, ronda 2 — Fase 4: fechas y bordes

Fecha: 2026-11-15. Rama analizada: `soso/tanda-290`. La suite tiene 387 tests y está en verde.

En esta fase no se modificó código.

**Por qué esta fase.** Las fechas fallan en los bordes: el producto que vence hoy, la deuda que
vence hoy, el turno que cruza la medianoche, la fecha mal tipeada. Las pruebas de la primera ronda
usaban fechas "del medio".

**Cómo se hizo:**
- Sobre la base de prueba `diag_r2`, con los services reales y moviendo fechas con SQL para simular
  el paso del tiempo (`/home/user/capturas/r2f3b/Vencido.java` y `Bordes.java`).
- Comparando los dos lectores de fechas del sistema (`/home/user/capturas/r2f4/LeerFechas.java`).
- Leyendo los filtros por rango de `dao/*.java` y la regla de "vencida" en el modelo y en el reporte.

---

## Hallazgos

### R2-11 — Un producto vencido no se puede editar ni dar de baja

| Campo | Contenido |
|---|---|
| **ID** | R2-11 |
| **Archivo** | `service/ProductoService.java:276-279` ("La fecha de vencimiento no puede ser anterior a hoy", controlada en cada guardado) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO (reproducido) |
| **Alcance** | SIMPLE |

**Evidencia** (`Vencido.java`): un yogur cargado con vencimiento en 3 días. Después se simula que
venció ayer.
```
editar solo el precio            -> rechazado: La fecha de vencimiento no puede ser anterior a hoy.
dar de baja (stock 0, inactivo)  -> rechazado: La fecha de vencimiento no puede ser anterior a hoy.
```

**Problema:**
- La regla tiene sentido al **cargar** una fecha: nadie carga un producto ya vencido.
- Pero se revisa en **cada** guardado. Cuando un producto vence, que es lo normal con el paso de los
  días, queda trabado: no se le puede cambiar el precio, corregir el stock ni darlo de baja, salvo
  inventándole una fecha nueva.
- Es el mismo patrón que tenía el stock negativo (F2B-02), que se resolvió en la tanda 253: la regla
  solo aplica si el dato **cambió**.

**Riesgo:** justo cuando el kiosco quiere sacar de la venta un producto vencido, el sistema no lo
deja. El cajero termina poniéndole una fecha falsa para poder guardarlo, y eso esconde que está
vencido.

**Acción:** controlar la fecha pasada solo en un alta, o si la fecha cambió respecto de la
guardada, igual que el stock negativo de la tanda 253. Un test: un producto vencido se puede editar
y desactivar.

### R2-12 — Se vende un producto vencido sin ningún aviso

| Campo | Contenido |
|---|---|
| **ID** | R2-12 |
| **Archivo** | `service/VentaService.java` (las validaciones de la venta no miran `isVencido`); `ui/PointOfSaleFrame.java` (no avisa); `model/Producto.java:172-176` (`isVencido` existe y se usa solo en el listado de Productos) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO (reproducido) |
| **Alcance** | SIMPLE (aviso) a MEDIA (bloqueo con permiso) |

**Evidencia:**
```
lucia vende el vencido -> VENDIDO V-00001082
admin vende el vencido -> VENDIDO V-00001083
$ grep -n "isVencido\|getFechaVencimiento" ui/PointOfSaleFrame.java controller/*.java service/VentaService.java   → nada
```

**Problema:** el sistema sabe que el producto está vencido (en Productos sale "VENCIDO" y existe el
filtro "Por vencer"), pero el punto de venta lo vende como cualquier otro.

**Riesgo:** vender un alimento vencido es un problema para el cliente y para el negocio. El cajero no
tiene cómo enterarse en el mostrador.

**Acción:** **DECISIÓN DE NEGOCIO**:
- (a) avisar al agregarlo al carrito ("Este producto venció el 14/11. ¿Venderlo igual?");
- (b) bloquearlo, salvo para el administrador.

La (a) es SIMPLE y sirve también para lo que tiene fecha pero no es comida. **Estado:** Sofia
todavía no decidió. La recomendación es la (a) y se resuelve en la consolidación (R2-7).

### R2-13 — El formulario de producto cambia sin avisar una fecha imposible (31/02 → 28/02)

| Campo | Contenido |
|---|---|
| **ID** | R2-13 |
| **Archivo** | `ui/ProductoEditFrame.java:465` y `ui/ExportacionFrame.java:216-217` (usan su propio `LocalDate.parse(..., "dd/MM/yyyy")`, en lugar de `util/Fechas.leerFecha`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia** (`LeerFechas.java`):
```
31/02/2027  formulario producto -> 2027-02-28   | Fechas.leerFecha rechazada (Fecha inválida: "31/02/2027". Escribila como 1/10/2026.)
29/02/2027  formulario producto -> 2027-02-28   | Fechas.leerFecha rechazada
1/3/2027    formulario producto rechazada       | Fechas.leerFecha -> 2027-03-01
```

**Problema:**
- El lector de fechas de esas dos pantallas "corrige" un día inexistente al último día del mes, sin
  decir nada. Además pide sí o sí dos cifras ("01/03/2027"), cuando el resto del sistema acepta
  "1/3/2027".
- `Fechas.leerFecha` hace las dos cosas bien, y ya lo usan los demás filtros.

**Riesgo:** un error de tipeo en el vencimiento queda guardado como otra fecha, y el producto
aparece "vencido" o "por vencer" en un día que nadie cargó.

**Acción:** usar `Fechas.leerFecha` en las dos pantallas. Es una línea en cada una.

### R2-14 — Las fechas con hora usan el tipo TIMESTAMP, que llega hasta el 19/01/2038

| Campo | Contenido |
|---|---|
| **ID** | R2-14 |
| **Archivo** | `database/schema.sql` (`fecha_venta`, `fecha_movimiento`, `fecha_apertura`, `fecha_cierre`, `fecha_accion`, … son `timestamp`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO (por el tipo de columna) |
| **Alcance** | MEDIA (migración de 12 columnas) |

**Evidencia:**
```
information_schema.COLUMNS: ventas.fecha_venta timestamp · caja_turnos.fecha_apertura timestamp · auditoria.fecha_accion timestamp · ...
```
El tipo `TIMESTAMP` de MySQL guarda hasta el 2038-01-19 03:14:07 UTC. Las fechas sin hora
(vencimientos, `fecha_compra`) son `DATE` y no tienen este límite.

**Problema y riesgo:** a partir de enero de 2038, guardar una venta fallaría. Está fuera del
horizonte de 12 meses de la Fase 7, así que se anota para que no se olvide.

**Acción:** ninguna por ahora. Si el sistema sigue en uso hacia 2035, migrar esas columnas a `DATETIME`.

---

## Sin hallazgos (qué se buscó)

- **Rangos de fechas:** reportes, historial de ventas y Logs filtran con "desde ≤ fecha < día
  siguiente" (`ReporteDAO.java:124`, `VentaDAO.java:120-121`, `AuditoriaService.java:98`). Una venta
  a las 23:59:59 entra en su día. Lo de las fracciones de segundo ya figura en la primera ronda (F2-06).
- **Fiado que vence hoy:** la pantalla (`CuentaCorriente.java:105`, "hoy posterior al vencimiento")
  y el reporte de antigüedad (`ReporteDAO.tramoDeAntiguedad`, días ≤ 0 = no vencida) usan la misma
  regla. El día del vencimiento todavía no figura vencida en ninguno de los dos.
- **Volver a fiar después de pagar todo:** el vencimiento se renueva. Un cliente al día con
  vencimiento viejo (16/09) que fía hoy queda "CON DEUDA" con vencimiento 15/12, no vencido de
  entrada.
- **Turno que cruza la medianoche:** con la caja abierta desde ayer a la noche se puede seguir
  vendiendo (V-00001085). El aviso de "caja de días anteriores" aparece solo al intentar abrir otra.
- **Zona horaria:** en una misma venta, la hora que pone Java (`fecha_venta`) y la que pone la base
  (`venta_pagos.fecha_pago`, `DEFAULT NOW()`) coinciden al segundo. El sistema no mezcla relojes.

## Lo que no se pudo verificar

- **MySQL 8 contra MariaDB con las fracciones de segundo:** en este entorno hay MariaDB, que corta
  las fracciones. MySQL 8, el de la PC de Sofia, las redondea (por ejemplo, 23:59:59,6 pasaría a las
  00:00:00 del día siguiente). Ya figura como F2-06. No se reprodujo acá.
- **La zona horaria de la PC:** el `.env` declara `serverTimezone=America/Argentina/Buenos_Aires`.
  Si Windows o MySQL estuvieran en otra zona, las horas escritas a mano en SQL se verían corridas.
  Así pasó en este entorno, cuya base está en UTC: 20:00 se leyó 23:00. **Verificado por Sofia
  (2026-11-15):** en su PC, `SELECT NOW()` en phpMyAdmin da la hora del reloj de Windows, así que
  allá no hay corrimiento.

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| R2-11 | MEDIA | CONFIRMADO | SIMPLE | Un producto vencido no se puede editar ni dar de baja |
| R2-12 | MEDIA | CONFIRMADO | SIMPLE | Se vende un producto vencido sin aviso (decisión: avisar o bloquear) |
| R2-13 | BAJA | CONFIRMADO | SIMPLE | Producto y Exportación cambian sin avisar 31/02 → 28/02 y rechazan "1/3/2027" |
| R2-14 | BAJA | CONFIRMADO | MEDIA | Las fechas con hora llegan hasta 2038 (fuera de los 12 meses) |

**Totales:** 2 MEDIA y 2 BAJA.
