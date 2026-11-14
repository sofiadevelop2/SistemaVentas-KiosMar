# Diagnóstico KiosMar, ronda 2 — Fase 1: coherencia de los datos entre módulos

Fecha: 2026-11-14. Rama analizada: `soso/tanda-286`. La suite tiene 387 tests y está en verde.

En esta fase no se modificó código.

**Por qué esta fase.** La primera ronda probó cada regla por separado: una venta, un cierre,
una devolución. Acá se mira el conjunto, sobre un mes de uso. La pregunta es si, después de
cientos de operaciones mezcladas, el stock sigue coincidiendo con sus movimientos, la caja con
los suyos, el fiado con sus cuotas y las compras con sus pagos.

**Cómo se hizo:**
1. Base de prueba `diag_r2` en MariaDB: copia de la demo, vaciada con
   `database/limpiar_datos_de_prueba.sql`.
2. Un mes de datos cargado con `CargarDatosDemo` y el código actual (tanda 286). Todo entra por
   los services. Quedaron:
   - 47 productos;
   - 1.075 ventas, con 8 anulaciones, 6 devoluciones y 21 cobros de fiado;
   - 30 compras con 6 pagos;
   - 31 turnos de caja.
3. 32 consultas de coherencia, guardadas en `docs/diagnostico/ronda-2/comprobaciones-coherencia.sql`.
   Solo leen, así que se pueden correr sobre la base real desde phpMyAdmin. En una base sana
   dan todas 0.
4. Revisión registro por registro de anulaciones, devoluciones y diferencias de caja, y lectura del
   código que las interpreta.

**Límite de la prueba:** los datos los cargó el mismo código que se prueba. Esto detecta
operaciones que se contradicen entre sí, pero no un cálculo que esté mal en los dos lados de la
misma forma. Ese tipo de error lo cubre la Fase R2-3 (plata), que compara contra cuentas hechas a
mano.

---

## Resultado de las comprobaciones

```
$ mysql diag_r2 < docs/diagnostico/ronda-2/comprobaciones-coherencia.sql | awk -F'\t' '$2!=0'
(sin salida: las 32 dan 0)
```

| Grupo | Comprobaciones | Resultado |
|---|---|---|
| **Stock** | I1–I3, I7, I13, I20 | `stock_actual` coincide con el último movimiento y con entradas − salidas. La cadena anterior → nuevo no se corta. Las salidas suman lo vendido (2.396 unidades) y las entradas por compra suman lo comprado (3.213). No hay stock negativo. |
| **Ventas** | I4–I6, I16–I19, I30 | Cada renglón da cantidad × precio × (1 − descuento). Cada venta da sus renglones menos el descuento, y coincide con sus pagos. Ninguna venta cae fuera del horario de su turno y no hay números repetidos. Cada pago en efectivo tiene su movimiento de caja y cada venta fiada su deuda. |
| **Fiado** | I8–I10, I21, I22, I25, I29 | La deuda coincide con el último movimiento y con deudas − pagos, y la cadena no se corta. No hay deuda negativa ni por encima del límite. Todo cliente tiene su cuenta. |
| **Compras** | I11, I12, I26 | El total da la suma de los renglones y el saldo pendiente da total − pagos. |
| **Caja** | I14, I15, I27, I28 | Los totales guardados al cerrar coinciden con los movimientos. Hay un solo turno abierto. |
| **Estados** | I23, I24, I31, I32 | No hay producto activo en una categoría inactiva, ni inactivo con stock, ni sin categoría o sin costo, ni vendido por debajo del costo. |

**Registro por registro:**
```
anuladas: efectivo cobrado vs. egreso de caja por anulación ........... 0 diferencias (8 ventas)
anuladas: unidades no devueltas vs. entrada de stock por anulación ...... 0 diferencias
devoluciones: unidades devueltas (6) vs. entradas por devolución (6) ... 0
turnos cerrados: diferencia guardada vs. contado − esperado ........... 0 diferencias (30 turnos)
```

Se descartó un falso positivo: 9 compras figuran "RECIBIDA" y todavía tienen saldo. Es correcto,
porque `compras.estado` habla de la mercadería y no del pago (`constants/EstadoCompra.java:3-13`).
Son compras a crédito.

---

## Hallazgos

### R2-01 — El texto "Cobro deuda previa en Venta #" está escrito dos veces y de él dependen los reportes

| Campo | Contenido |
|---|---|
| **ID** | R2-01 |
| **Archivo** | `service/VentaService.java:734` (constante `DESCRIPCION_COBRO_DEUDA_PREVIA`); `dao/ReporteDAO.java:55` (el mismo texto, escrito a mano dentro del SQL) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:**
```
VentaService.java:734  DESCRIPCION_COBRO_DEUDA_PREVIA = "Cobro deuda previa en Venta #";
ReporteDAO.java:55     + "AND descripcion LIKE 'Cobro deuda previa en Venta #%' GROUP BY venta_id) dp ..."

$ SELECT SUBSTRING_INDEX(descripcion,' ',2), COUNT(*) FROM cc_movimientos WHERE tipo_movimiento='PAGO' GROUP BY 1
Anulación -   1      ← la anulación de una venta fiada
Pago de      21      ← cobros de deuda
(en otros datos, además: "Cobro deuda previa en Venta #…" y "Devolución …")
```

**Problema:**
- En el fiado, el tipo `PAGO` se usa para cuatro cosas distintas:
  - el cobro de una deuda;
  - la deuda vieja cobrada junto con una venta;
  - la reversa de una anulación;
  - la reversa de una devolución.
- **Lo único que las distingue es el comienzo del texto de la descripción.**
- `VentaService` lee ese texto por medio de una constante (`:905`, `:1120`, `:1153`), pero
  `ReporteDAO` lo vuelve a escribir a mano.

**Riesgo:**
- Si alguien corrige ese texto en un lugar (por ejemplo, "Cobro de deuda previa…"), los cinco
  reportes de ventas empiezan a contar la deuda vieja como venta del día y no lo avisa nadie.
- Esos reportes son SQL nativo y no corren en la suite (Fase 7, F7-02 y la afirmación g).
- Las filas ya guardadas en la base conservan el texto viejo, así que tampoco alcanza con cambiar
  los dos lugares a la vez.
- Es el mismo patrón de F6-05 (el estado de pago de una compra guardado como texto), que se corrigió
  en la tanda 263.

**Acción:**
- (a) **Mínima:** que `ReporteDAO` use la misma constante, movida a `TipoMovimientoCC` para que la
  compartan el DAO y el service, en lugar de repetir el texto.
- (b) **Completa:** tipos propios para cada caso (`ANULACION`, `DEVOLUCION`), con una migración que
  reclasifique las filas existentes por su descripción.

La (a) es SIMPLE y elimina el riesgo de que los dos textos se desincronicen. La (b) cambia datos
guardados y cuatro consultas, y solo vale la pena si se quiere mostrar cada caso distinto
(ver R2-02).

### R2-02 — En el historial de fiado del cliente, una anulación aparece como "PAGO", en verde

| Campo | Contenido |
|---|---|
| **ID** | R2-02 |
| **Archivo** | `ui/CuentasCorrientesFrame.java:776` (color por tipo), `:250` (filtro "Todos / DEUDA / PAGO"); origen en `service/VentaService.java:895` y `:958` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** `cc_movimientos` id 14 → `PAGO | 1000.00 | venta 82 | "Anulación - Venta #V-00000082"`.
La pantalla pinta de verde todo `PAGO` (`:776`), y el filtro "PAGO" junta cobros con reversas.

**Problema:** el saldo es correcto: anular una venta fiada baja la deuda. Pero en la columna
Tipo dice "PAGO", y si el cajero filtra por "PAGO" para ver lo que cobró, también le aparecen las
anulaciones y las devoluciones. La descripción sí lo aclara.

**Riesgo:** la confusión al explicarle el saldo a un cliente ("yo no pagué eso") o al contar lo
cobrado mirando la pantalla. No afecta ni la caja ni los reportes de ventas.

**Acción:** en la pantalla, mostrar el tipo según la descripción ("Anulación", "Devolución",
"Cobro") o, si se hace la (b) de R2-01, según el tipo propio. Es solo de pantalla.

### R2-03 — Los importes negativos se muestran "$-500,00"

| Campo | Contenido |
|---|---|
| **ID** | R2-03 |
| **Archivo** | `util/Formato.java:37-39` (`"$" + MONEDA.format(valor)`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** `caja_turnos.observaciones` → "Faltante: vuelto mal dado | Diferencia: $-500,00".
La misma función arma la columna Diferencia de Historial de Caja (`ui/HistorialCajaFrame.java:617`).

**Problema:** el signo queda entre el "$" y el número. En Argentina se escribe "-$500,00" (o
"$ -500,00"). Es cosmético, pero aparece justo en el faltante de caja, que es lo que más se mira.

**Riesgo:** lectura incómoda. El texto ya guardado en las observaciones de turnos viejos queda
como está.

**Acción:** que `Formato.moneda` ponga el signo antes del "$". Cambia todas las pantallas a la
vez. Conviene revisar si algún test compara un texto con "$-".

---

## Sin hallazgos (qué se buscó)

- **Coherencia stock / ventas / compras / anulaciones / devoluciones:** las 32 consultas y las 4
  revisiones registro por registro (ver arriba).
- **Estados imposibles:** producto activo en una categoría inactiva, producto inactivo con stock,
  cliente inactivo con deuda, proveedor inactivo con saldo, dos cajas abiertas, usuario inactivo
  con la caja abierta. Ninguno se puede producir por los services.

## Lo que no se pudo verificar

- **La base real de Sofia:** no hay acceso. El archivo `comprobaciones-coherencia.sql` sirve para
  correrlo allá. Si la base se cargó con datos de antes de usar el sistema, I2 e I9 pueden dar
  distinto de 0 sin que sea un error, porque suponen que todo arrancó de cero.
- **Operaciones simultáneas:** se verificaron en la primera ronda contra MariaDB, no en esta.

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| R2-01 | MEDIA | CONFIRMADO | SIMPLE | El texto que distingue un tipo de movimiento de fiado está repetido a mano en ReporteDAO |
| R2-02 | BAJA | CONFIRMADO | SIMPLE | En el historial de fiado, la anulación aparece como "PAGO" verde |
| R2-03 | BAJA | CONFIRMADO | SIMPLE | Importes negativos como "$-500,00" |

**Totales:** 1 MEDIA y 2 BAJA.

**Lo más importante:** después de un mes de operaciones mezcladas, **los datos de los cinco
módulos cierran entre sí, sin ninguna diferencia.**
