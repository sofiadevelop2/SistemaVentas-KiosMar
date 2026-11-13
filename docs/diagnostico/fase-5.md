# Diagnóstico KiosMar — Fase 5: persistencia y rendimiento a futuro

Fecha: 2026-11-13. Rama analizada: `soso/tanda-258`.

En esta fase no se modificó código.

## Cómo se midió (no se estimó a ojo)

**La base de medición:**
- Es una base descartable, `diag_vol`, en MariaDB 10.11.
- Se armó igual que una instalación real: `schema.sql`, las migraciones obligatorias y opcionales, y
  `seed.sql`.
- Encima se cargó **un kiosco con 3 años de operación**, con `volumen.sql` (en el scratchpad de la
  sesión, con las tablas `seq_1_to_N` de MariaDB).

| Tabla | Filas | Supuesto |
|---|---:|---|
| ventas | 164.250 | 150 ventas por día × 1.095 días |
| venta_detalles | 410.625 | 2 o 3 renglones por venta |
| venta_pagos | 164.250 | — |
| movimientos_stock | 410.625 | una SALIDA por renglón |
| caja_movimientos | 141.725 | — |
| auditoria | 165.345 | una línea por venta + un login por día |
| caja_turnos | 1.095 | un turno por día |
| productos | 1.503 | — |
| clientes | 802 | — |
| compras | 3.000 | con 45.000 renglones |
| cc_movimientos | 2.346 | — |

**Cómo se cronometró:**
- `Medir.java` (`/home/user/capturas/f5/`) llama **a los mismos métodos de service que usa cada
  pantalla al abrirse**, con su rango de fechas por defecto.
- Cada llamada corre dos veces y se reporta la segunda (con la caché de MySQL ya caliente).
- Las **consultas SQL** de cada llamada se cuentan con las estadísticas de Hibernate
  (`-Dhibernate.generate_statistics=true`, `getPrepareStatementCount`).
- Las consultas lentas se revisaron con `EXPLAIN`.
- La app apuntó a `diag_vol` solo durante la medición (el `.env` de prueba de este entorno), y
  después se restauró.

**Limitación:** es una PC Linux de nube, no la PC del kiosco con Windows y WAMP. **Los valores
absolutos no son los de Sofia**. Lo que sí vale es la forma: cuántas consultas, cómo crece y qué
parte domina.

## Resultados (segunda corrida)

| Pantalla y acción | Tiempo | Consultas SQL | Filas |
|---|---:|---:|---:|
| POS: buscar producto (cada tecla) | 8 ms | 1 | 8 |
| POS: **COBRAR** una venta de 2 renglones | 30 ms | 39 | — |
| Productos: abrir (`findAll`) | 60 ms | 1 | 1.503 |
| Clientes: abrir (`findByFiltroGlobal`) | 12 ms | 1 | 802 |
| Historial de ventas: 1 mes (por defecto) | 68 ms | 2 | 4.660 |
| Historial de ventas: pagos de ese mes | 79 ms | 10 | 4.660 |
| Historial de ventas: **1 año** | 504 ms | 2 | 54.760 |
| **Historial de caja: desde el primer turno (por defecto)** | 14 + **909 ms** | 3 + **3.285** | 1.095 |
| Movimientos de stock: 1 mes | 129 ms | 1 | 11.650 |
| Logs: 1 mes (tope 500) | 7 ms | 2 | 500 |
| Logs: combo "acciones distintas" | 89 ms | 1 | 2 |
| Cuentas a pagar: todas las compras | 33 ms | 2 | 3.000 |
| Cuentas corrientes: todas | 11 ms | 1 | 802 |
| Reporte ventas por día: 1 año | 60 ms | 1 | 365 |
| Reporte ventas por producto: 1 año | 455 ms | 1 | 20 |
| Reporte ventas por categoría: 1 año | 508 ms | 1 | 30 |
| Reporte caja por turno: 1 año | 109 ms | 1 | 365 |
| Reimprimir un ticket | 6 ms | 12 | — |
| Efectivo esperado del turno abierto | 2 ms | 4 | — |

**Lectura general:**
- Con 3 años de datos, **todo lo que se usa en el mostrador responde en menos de 100 ms**: POS,
  COBRAR, ticket y caja abierta.
- Lo único que pasa de medio segundo son tres casos:
  - el historial de caja completo;
  - un historial de ventas de un año;
  - los reportes de un año.
- Los tres corren fuera del hilo de la pantalla (`TareaEnSegundoPlano`: HistorialCajaFrame,
  HistorialVentasFrame y ReportesFrame, ver Fase 2, F2-03), así que la ventana no se congela.

---

## Hallazgos

### F5-01 — Historial de Caja: N+1, tres consultas por turno, y por defecto desde el primer turno de la historia

| Campo | Contenido |
|---|---|
| **ID** | F5-01 |
| **Archivo** | `ui/HistorialCajaFrame.java:400` y `:413` (`cajaService.resumirTurno(turno)` dentro del bucle de turnos), `:462` (el filtro "desde" arranca en `fechaPrimerTurno()`); `service/CajaService.java:442-448` (`resumirTurno`: `calcularVentasEfectivo`, `calcularIngresosManuales` y `calcularEgresos`, una consulta cada uno) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO (medido) |
| **Alcance** | MEDIA |

**Evidencia:**
```
Historial caja: turnos desde el primero     14 ms  consultas=3
Historial caja: resumirTurno x 1095        909 ms  consultas=3285   (= 3 × 1095)
```

**Problema:**
- Es el único N+1 real del sistema: el tiempo crece con la cantidad de turnos, uno por día (o dos,
  si hay mañana y tarde).
- Además, la pantalla abre por defecto **toda la historia**, no el último mes como las demás.
- Ya estaba anotado en PROGRESO.md como pendiente ("Historial de Caja hace una consulta por turno").

**Riesgo:**
- Medido: 0,9 s con 3 años. Crece lineal: **unos 2 s a los 6–7 años con un turno por día, o a los
  3 años con dos turnos por día.**
- No congela la ventana, porque carga en segundo plano, pero el cursor de espera es cada vez más
  largo.
- Con la base en otra PC, cada una de las 3.285 consultas suma la latencia de la red.

**Acción** (cualquiera de las dos, de menor a mayor cambio):
- (a) que el filtro arranque en el último mes, como Historial de Ventas;
- (b) que los totales por turno salgan de **una** consulta agrupada. Ya existe:
  `ReporteDAO.resumenCajaPorTurno` (109 ms para un año, 1 consulta) suma por turno exactamente esos
  tres conceptos. Se puede reusar, con el mismo `TipoMovimientoCaja.ENTRAN/SALEN` de la tanda 257.

### F5-02 — Historial de Ventas con rango largo: trae entidades completas

| Campo | Contenido |
|---|---|
| **ID** | F5-02 |
| **Archivo** | `ui/HistorialVentasFrame.java:131` (por defecto 1 mes); `dao/VentaDAO.java:110-123` (`findByFecha` devuelve entidades `Venta` completas, con `usuario` EAGER) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO (medido) |
| **Alcance** | MEDIA |

**Evidencia:**
```
Historial ventas: 1 mes      68 ms  consultas=2  filas=4.660
Historial ventas: 1 año     504 ms  consultas=2  filas=54.760
```

**Problema:**
- No hay N+1: son 2 consultas por la carga EAGER del vendedor, y los pagos van en lotes de 500.
- Lo que hay es volumen: un año son 55.000 objetos `Venta` en memoria y 55.000 filas en una
  `JTable`, para mostrar 6 columnas.

**Riesgo:**
- El rango por defecto (1 mes) va bien.
- Si alguien pide "todo el año" o más, el tiempo y la memoria crecen lineal: medio segundo por año
  de datos, más el dibujo de la tabla.

**Acción:** ninguna urgente. Si se quiere, una proyección (DTO con número, fecha, cliente, total y
estado) en lugar de la entidad completa, o un tope de filas con aviso, como ya hace Logs
(`MAX_LOGS = 500`).

### F5-03 — Reportes de un año: recorren todas las ventas

| Campo | Contenido |
|---|---|
| **ID** | F5-03 |
| **Archivo** | `dao/ReporteDAO.java:192-204` (`ventasPorProducto`) y `:166-180` (`ventasPorCategoria`), con el fragmento `NETO_RENGLON` (`:64-67`), que hace una subconsulta por renglón para repartir el descuento |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO (medido con `EXPLAIN`) |
| **Alcance** | SIMPLE |

**Evidencia:**
```
Reporte ventas por producto: 1 año   455 ms
Reporte ventas por categoría: 1 año  508 ms
EXPLAIN (1 año): ventas → type: ALL, rows: 163.616, Using temporary; Using filesort
                 venta_detalles → ref idx_venta_detalles_venta; productos → eq_ref PRIMARY
```

**Problema:**
- Para un año (un tercio de la tabla), MySQL prefiere leer toda `ventas` en lugar de usar
  `idx_ventas_fecha`. Eso es correcto con ese volumen.
- El costo extra lo pone la subconsulta correlacionada de `NETO_RENGLON`: suma los subtotales de
  cada venta por cada renglón.

**Riesgo:** bajo. Unos 0,5 s por año pedido, en segundo plano. Un reporte de "toda la historia"
con 3 años tarda alrededor de 1,5 s.

**Acción:** ninguna por ahora. Si molestara, precalcular el subtotal de cada venta en una
subconsulta agrupada (`JOIN (SELECT venta_id, SUM(subtotal) …)`), en lugar de una subconsulta por
renglón.

### F5-04 — Búsquedas que filtran en Java: Productos y Clientes cargan la tabla entera en cada tecla

| Campo | Contenido |
|---|---|
| **ID** | F5-04 |
| **Archivo** | `ui/ProductManagementFrame.java:111-125` (`buscar`: `findAll()` y después filtra con `stream()`; además, en cada búsqueda `cargarCategorias()` y `actualizarContadorStockBajo()`); `service/ClienteService.java:57-72` (`findByFiltroGlobal`: `findAll()` y filtro en Java) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:**
```
Productos: abrir (findAll)               60 ms  consultas=1  filas=1.503
Clientes: abrir (findByFiltroGlobal)      12 ms  consultas=1  filas=802
Búsqueda instantánea con espera de 200 ms (ListadoAbm): cada pausa al tipear = findAll + categorías + contador.
```

**Problema:** en lugar de un `WHERE nombre LIKE …`, se trae todo y se filtra en memoria. Es un
diseño simple que anda bien con un catálogo de kiosco.

**Riesgo:** casi ninguno con 1.500 productos y 800 clientes, que es el volumen de un kiosco grande.
Empezaría a notarse con decenas de miles de productos (más de 0,5 s por tecla), un volumen que un
kiosco no tiene.

**Acción:** ninguna (KISS). Va en la lista "no conviene tocar".

### F5-05 — Combo de acciones de Logs: `DISTINCT` sobre toda la auditoría

| Campo | Contenido |
|---|---|
| **ID** | F5-05 |
| **Archivo** | `service/AuditoriaService.java:116-117` (`getAccionesDistintas`, que también es F4-03) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** 89 ms, `EXPLAIN` → `type: ALL, rows: 164.659`. No hay índice en `auditoria.accion`.

**Riesgo:** crece con la auditoría: alrededor de 0,3 s a los 10 años. Es despreciable, pero es la
única consulta que lee toda una tabla grande para llenar un combo.

**Acción:** como las acciones son un enum fijo (`AccionAuditoria.values()`), el combo puede salir
del enum sin ir a la base. Si no, un índice en `accion`.

---

## Categorías sin hallazgos (qué se buscó)

**FetchType.EAGER y N+1.** Sin hallazgos, salvo F5-01, que no es un problema de EAGER sino de
consultas en un bucle.
- **Qué se revisó:** las 13 relaciones EAGER (`grep FetchType.EAGER`), todas `@ManyToOne` hacia
  tablas chicas (usuario, rol, categoría, proveedor, producto, cliente).
- **Resultado medido:** las pantallas con miles de filas hacen 1 o 2 consultas. Ejemplos:
  movimientos de stock, 11.650 filas en 1 consulta; ventas, 54.760 filas en 2 consultas.
- **Por qué no explota:** Hibernate trae cada vendedor, categoría o proveedor una sola vez por
  carga, porque son pocos y distintos. Las listas que muestran relaciones LAZY usan `JOIN FETCH`
  (Fase 2).
- Ninguna `@OneToMany` es EAGER.

**Cálculos en memoria que deberían ser SUM o COUNT.** Sin hallazgos en dinero.
- El efectivo esperado, los totales por turno, los reportes y los saldos se calculan con `SUM` en
  la base: `CajaMovimientoDAO.sumarPorTipos`, `ReporteDAO` y `CcMovimientoDAO`.
- Lo único que se agrupa en memoria es la rentabilidad por categoría (F4-08), que no suma montos
  históricos sino que promedia márgenes del catálogo.

**Índices.** Sin hallazgos: cada consulta real filtra o une por columnas con índice.
- **Qué se cruzó:** `SHOW INDEX` contra los `WHERE`/`JOIN` de los DAO. Tienen índice:
  - fechas: `idx_ventas_fecha`, `idx_movimientos_stock_fecha`, `idx_auditoria_fecha`,
    `idx_compras_fecha`;
  - estados: `idx_ventas_estado`, `idx_compras_estado`, `idx_compras_saldo`;
  - todas las FK (`caja_turno_id`, `venta_id`, `cc_id`, `producto_id`, `usuario_id`,
    `proveedor_id`), porque InnoDB les crea índice.
- **Las dos únicas lecturas completas** son las que `EXPLAIN` muestra como decisión correcta del
  optimizador (F5-03) y el combo de F5-05.

**Paginación.** Las pantallas que crecen sin límite tienen un rango de fechas con valor por defecto
de 1 mes (ventas, movimientos de stock, logs, compras) o un tope (Logs, `MAX_LOGS = 500`). La
excepción es el Historial de Caja (F5-01). Cuentas a Pagar trae todas las compras (3.000 en 33 ms),
lo que con el volumen de un kiosco no justifica paginar.

**Recargar toda la tabla después de cada operación.** Sí ocurre (`ListadoAbm.recargar`), y es
correcto con estos volúmenes: menos de 60 ms. No se reporta.

---

## Dónde empieza a doler (extrapolación lineal de lo medido)

| Qué | 3 años (medido) | Umbral de ~2 s | Cuándo |
|---|---|---|---|
| Historial de caja completo | 0,9 s | ~2.400 turnos | 6–7 años con 1 turno por día; 3 años con 2 |
| Historial de ventas de 1 año | 0,5 s | — | Solo si se pide un rango de varios años |
| Reportes por producto o categoría | 0,5 s por año pedido | ~4 años pedidos | Solo con rangos muy largos |
| POS, COBRAR, ticket, caja abierta | < 100 ms | — | No crece con la historia: usa índices y filas puntuales |

**Lo que no se pudo medir:** el tiempo en la PC del kiosco (Windows, WAMP, disco y memoria
distintos) y el costo de dibujar en pantalla una `JTable` de 55.000 filas.

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| F5-01 | MEDIA | CONFIRMADO | MEDIA | Historial de Caja: 3 consultas por turno (3.285 con 3 años) y por defecto toda la historia |
| F5-02 | BAJA | CONFIRMADO | MEDIA | Historial de ventas con rango largo: entidades completas |
| F5-03 | BAJA | CONFIRMADO | SIMPLE | Reportes de un año: lectura completa más una subconsulta por renglón |
| F5-04 | BAJA | CONFIRMADO | SIMPLE | Productos y Clientes filtran en Java (no conviene tocar) |
| F5-05 | BAJA | CONFIRMADO | SIMPLE | Combo de acciones de Logs: `DISTINCT` sobre toda la auditoría |

**Totales:** 1 MEDIA y 4 BAJA.

**Conclusión:** con 3 años de un kiosco con mucho movimiento, la operación diaria sigue por debajo
de 100 ms. El único punto que va a empeorar con el tiempo es el Historial de Caja.

---

## Estado después de la tanda 264

**F5-01: corregido.**
- `CajaService.resumirTurnos(turnos)` calcula el resumen de todos los turnos con **una consulta
  agrupada** (`CajaMovimientoDAO.sumarPorTurnoYTipo`, en lotes de 500), y `resumirTurno` comparte
  con él la misma cuenta (`armarResumen`).
- Se volvió a medir sobre la base de 3 años, regenerada:

  | Método | Tiempo | Consultas |
  |---|---:|---:|
  | Uno por uno (antes) | 995 ms | 3.285 |
  | `resumirTurnos` | 249 ms | 3 |

  Los resultados son iguales en los 1.095 turnos.
- Test `CajaServiceTest.resumirTurnos_daLoMismoQueResumirTurnoPorTurno`: un turno cerrado y uno
  abierto, con ventas, ingreso y retiro.
- El filtro por defecto ("desde el primer turno") se dejó como estaba: con una consulta, toda la
  historia carga rápido y no hace falta cambiarle la pantalla a Sofia.
