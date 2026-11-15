# Diagnóstico KiosMar, ronda 2 — Fase 3: plata y redondeo

Fecha: 2026-11-15. Rama analizada: `soso/tanda-288`. La suite tiene 387 tests y está en verde.

En esta fase no se modificó código.

**Por qué esta fase.** La Fase R2-1 comprobó que los módulos cierran entre sí, pero con datos que
cargó el mismo código: un cálculo mal hecho igual en los dos lados no se vería. Acá se compara
contra **cuentas hechas a mano**, con importes con centavos elegidos a propósito, y se verifica que
los **reportes** den lo mismo que sumar los datos.

**Cómo se hizo**, sobre la base de prueba `diag_r2` (el mes simulado de la Fase R2-1 más las
operaciones de la R2-2):
1. Los 8 reportes de `ReporteService` sobre todo el período, comparados entre sí y contra SQL
   escrito a mano (`/home/user/capturas/r2f3/Reportes.java`).
2. Casos con centavos por los services reales (`Centavos.java`, `DevolverCentavo.java`, `Cuotas.java`).
   Los resultados esperados se calcularon a mano antes de correrlos.

---

## 1. Reportes contra los datos

```
porDia        total=4700000.00 cant=1068
porVendedor   total=4700000.00 cant=1068
porCategoria  total=4699999.99 cant=2373
porProducto   total=4699999.99 cant=2373
porFormaPago  total=4700000.00   (EFECTIVO 3175100.00 · TRANSFERENCIA 1249000.00 · CUENTA_CORRIENTE 275900.00)
fiadoAging    total=61700.00
topMorosos    total=61700.00

SQL a mano:
ventas activas ......................... 1068   4700100.00
deuda vieja cobrada con una venta ..........  1       100.00   → neto 4700000.00 ✓
renglones netos (descuento repartido) ..... 4700000.00 en 2373 unidades ✓
deuda total de clientes ................... 61700.00 ✓
pagos crudos: EFECTIVO 3200650 · TRANSF. 1252900 · FIADO 275900
reembolsos de devoluciones: efectivo 25450 (caja) + transferencia 3900 → Forma de pago los descuenta ✓
```

**Resultado:**
- Por día, por vendedor y por forma de pago dan **exactamente** lo mismo: lo vendido, sin la deuda
  vieja cobrada y sin lo devuelto.
- Fiado (antigüedad y morosos) coincide con la deuda real.
- Por categoría y por producto dan **un centavo menos** (R2-09).

## 2. Casos con centavos, calculados a mano

**S1 — Descuento del 7 % y pago mixto, después devuelto en tres partes.** La venta: 3 × $999,99 +
1 × $333,33 = $3.333,30. El 7 % da $233,33, así que el total es $3.099,97. Se pagó $1.000 fiado,
$1.000 en efectivo y $1.099,97 por transferencia.

| Paso | A mano | Sistema |
|---|---|---|
| Total | $3.099,97 | $3.099,97 ✓ |
| Devolver 1 de $999,99 | $929,99 | $929,99, todo a fiado ✓ |
| Devolver 2 de $999,99 | $1.859,98 | $70,01 fiado + $1.000 efectivo + $789,97 transferencia = $1.859,98 ✓ |
| Devolver 1 de $333,33 | $310,00 | $310,00 por transferencia ✓ |
| Total de la venta al final | $0,00 | $0,00 ✓ |
| Deuda del cliente | igual que antes | $9.100 → $9.100 ✓ |
| Efectivo esperado de la caja | igual que antes | $32.300 → $32.300 ✓ |

Se devolvió exactamente lo cobrado, al centavo, y en el orden de la regla: primero el fiado,
después el efectivo y por último la transferencia.

**S2 — Pagar un centavo menos.** Ver R2-08.

**S3 — Pagar a un proveedor $31.954 en tres partes.**
```
pago 10651.33 ok, saldo 21302.67
pago 10651.33 ok, saldo 10651.34
pago 10651.35 rechazado: El pago excede la deuda pendiente ($10.651,34)
pago 10651.34 ok, saldo 0.00
pago 0.01     rechazado: El pago excede la deuda pendiente ($0,00)
```
Exacto: no se puede pagar ni un centavo de más ✓.

---

## Hallazgos

### R2-08 — La venta acepta un pago con un centavo de diferencia, y la devolución "inventa" una transferencia

| Campo | Contenido |
|---|---|
| **ID** | R2-08 |
| **Archivo** | `model/Venta.java:198-207` (`esPagada`: "con tolerancia de un centavo"); se usa en `service/VentaService.java:248` y `controller/VentaPresenter.java:365` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO (reproducido por el service); hoy no se puede hacer desde la pantalla |
| **Alcance** | SIMPLE |

**Evidencia:**
```
S2: venta de $333,33 pagada con $333,32 en efectivo
  → ACEPTADA; total guardado 333.33, pagos 333.32
Devolución de esa venta:
  "Salen $333,32 en efectivo de la caja. - Devolvele $0,01 por transferencia (se había pagado así; no sale de la caja)."
  (no se pagó nada por transferencia)
ArmadoPagos.java:83-84 (punto de venta):  if (falta.signum() > 0) return error("Faltan … para cubrir el total.");   → exacto
CuentaPagarService (S3):                  exacto
```

**Problema:**
- La regla del service tolera un centavo de más o de menos. La pantalla (`ArmadoPagos`) y los pagos
  a proveedor son exactos. Son tres reglas para "está pagado".
- Por eso, desde el punto de venta no pasa, pero cualquier otro camino que llame al service, por
  ejemplo una herramienta, puede guardar una venta cuyo total no coincide con sus pagos.
- Esa venta queda incoherente, y la comprobación I5 de la Fase R2-1 la detecta.
- Al devolverla, el reparto del reembolso pone el centavo que falta en un medio que no se usó.

**Riesgo:** bajo, porque es latente: la pantalla no lo deja pasar. Si alguna vez ocurre, el cajero
ve una instrucción falsa ("devolvele $0,01 por transferencia").

**Acción:** que `esPagada` compare exacto, igual que `ArmadoPagos` y Cuentas a Pagar. Los importes ya
llegan redondeados a 2 decimales (el descuento por porcentaje se redondea en `Montos.porcentaje`),
así que la tolerancia no hace falta. Si se cambia, revisar que ningún test se apoye en ella.

### R2-09 — Los reportes por categoría y por producto pueden diferir unos centavos del total por día

| Campo | Contenido |
|---|---|
| **ID** | R2-09 |
| **Archivo** | `dao/ReporteDAO.java:64-67` (`NETO_RENGLON` reparte el descuento general entre los renglones); `:167` y `:193` (`ROUND(SUM(...), 2)` por grupo) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** $4.699.999,99 en categoría y producto contra $4.700.000,00 en día, vendedor y forma
de pago, sobre los mismos datos. Sumando los renglones sin redondear y redondeando una sola vez al
final da $4.700.000,00.

**Problema:** el descuento general de una venta se reparte entre sus renglones en proporción. Eso da
fracciones de centavo, y cada categoría (o producto) se redondea por separado. La suma de lo
redondeado no siempre da el total redondeado. No se pierde plata: es la manera de mostrar el reparto.

**Riesgo:** que alguien compare las dos pestañas, vea $0,01 de diferencia y piense que hay un error.
Con más ventas con descuento, pueden ser unos centavos.

**Acción:** no cambiar el cálculo. Repartir sin perder centavos (método del mayor resto) sumaría
complejidad para algo cosmético. Alcanza con una nota debajo de esas dos pestañas: "Los importes
reparten el descuento general entre los productos y pueden diferir en centavos del total por día."
Si se prefiere ni eso, queda documentado acá y en la guía.

---

### R2-10 — Sin configurar, el vendedor puede dar hasta 99,99 % de descuento

| Campo | Contenido |
|---|---|
| **ID** | R2-10 |
| **Archivo** | `service/ConfiguracionService.java:73` (`DESCUENTO_MAXIMO_PORCENTAJE_DEFAULT = 100`); `service/VentaService.java:100-125` (tope por rol; el administrador está exento) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO (reproducido) |
| **Alcance** | SIMPLE (es un ajuste en Configuración, no hace falta código) |

**Evidencia** (`/home/user/capturas/r2f3b/Tope.java` sobre `diag_r2`):
```
lucia descuento 95% -> GUARDADA                      (sin tope configurado)
-- tope configurado en 10%
lucia descuento 10% -> GUARDADA
lucia descuento 20% -> rechazada: El descuento ($620,00) supera el máximo permitido (10 % = $310,00).
                       Pedile a un administrador que lo autorice o que cambie el tope en Configuración.
admin descuento 50% -> GUARDADA
```

**Problema:**
- El tope de descuento existe y funciona: se configura en Configuración del Sistema, rige para
  Vendedor y Encargado, y no para el administrador.
- Pero arranca en 100 %, que significa "sin tope". Hasta que alguien lo baje, un vendedor puede
  vender cualquier producto a un 5 % de su precio.
- Además, ningún test prueba el tope (`grep -rn tope src/test/java` no encuentra nada de descuento).

**Riesgo:** es el mismo tipo de control que R2-04 (sacar plata sin autorización), pero por otro
camino. El descuento queda guardado en la venta, aunque no se ve en Logs como una acción aparte.

**Acción:**
- (a) **Sin código:** configurar el tope en Configuración (por ejemplo, 10 %) en la instalación real
  y en la de la defensa.
- (b) Que el valor por defecto sea un tope razonable, como 10 %, en vez de 100 %.
- (c) Un test del tope: 10 % pasa, 20 % se rechaza, el administrador queda exento.

La (a) alcanza para la defensa. La (b) y la (c) son de una línea cada una.

## Consulta de Sofia: ¿se puede guardar una venta en $0, o con una forma de pago en 0?

| Caso | Resultado |
|---|---|
| Efectivo $1.000 + Transferencia $0 (o vacía), total $1.000 | **No se cobra:** "Ingresá el monto de Transferencia / QR." Hay que poner el monto o sacar esa forma de pago. |
| Efectivo $0 + Transferencia $1.000 | **No se cobra:** "Ingresá el monto de Efectivo." |
| Efectivo $1.500 + Transferencia $500, total $1.000 | Se cobra: transferencia $500 y efectivo $500. Los $1.000 de más son vuelto y no entran a la caja. |
| Venta con descuento igual al total ($0), con o sin pagos | **Rechazada por el service:** "El total de la venta debe ser mayor a $0." |
| El service recibe un pago en $0 junto a otro por el total | **Rechazada:** "Cada pago debe tener un monto mayor a cero." |

Las dos cosas están cubiertas, en la pantalla (`ArmadoPagos`) y en el service. Una venta casi
regalada, en cambio, sí pasa si el tope de descuento no está configurado (R2-10).

## Sin hallazgos (qué se buscó)

- **Descuento por porcentaje y devolución proporcional:** exactos al centavo en S1, también con un
  precio de $999,99 y un descuento que da fracciones.
- **Reparto del reembolso con pago mixto:** respeta el orden fiado → efectivo → transferencia, y no
  devuelve más de lo que se cobró por cada medio.
- **Vuelto:** el efectivo que el cliente da de más no entra a la caja (`ArmadoPagos.java:75-80`).
  El aviso "Faltan $-400" que podría armar `VentaPresenter:367` con un pago de más no se llega a ver,
  porque `ArmadoPagos` ya recorta el efectivo.
- **Pagos a proveedor en partes:** exactos y sin sobrepago (S3).
- **Reportes de ventas:** por día, vendedor y forma de pago coinciden entre sí y con el SQL a mano.
  Fiado coincide con la deuda real.

## Corrección a la Fase R2-1

La comprobación **I6** de `comprobaciones-coherencia.sql` no tenía en cuenta la deuda vieja que se
cobra junto con una venta. El total de esa venta la incluye, así que la I6 la marcaba como error sin
serlo. Apareció con la venta que cobró $100 de deuda en la Fase R2-2. **Se corrigió el archivo**:
ahora suma esa deuda, y las 32 comprobaciones vuelven a dar 0. Era un error de la comprobación, no
del sistema.

## Lo que no se pudo verificar

- **Tarjeta y cuotas:** la tabla `venta_pagos` tiene columnas para cuotas, banco y tarjeta, pero el
  punto de venta solo ofrece efectivo, transferencia y fiado. No hay nada que probar.

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| R2-08 | BAJA | CONFIRMADO (latente) | SIMPLE | La venta tolera un centavo de diferencia; al devolverla, aparece una transferencia que no existió |
| R2-09 | BAJA | CONFIRMADO | SIMPLE | Categoría y producto pueden diferir unos centavos del total por día |
| R2-10 | BAJA | CONFIRMADO | SIMPLE | Sin configurar, el vendedor puede dar hasta 99,99 % de descuento (tope en Configuración) |

**Totales:** 3 BAJA.

**Lo más importante:** **la plata cierra al centavo** en descuentos, devoluciones parciales, pagos
mixtos, pagos a proveedor y reportes. Los dos hallazgos son de un centavo y ninguno se puede
provocar hoy desde la pantalla.
