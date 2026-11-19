# Diagnóstico KiosMar — Fase 7: seguridad para modificar y factibilidad

Fecha: 2026-11-13. Rama analizada: `soso/tanda-264`. La suite tiene 358 tests y está en verde.

En esta fase no se modificó código.

**Programas y bases usados:**
- `cobertura.py` (en el scratchpad de la sesión): qué métodos públicos de service llama algún test.
- `BusquedaH2vsMySQL.java` (`/home/user/capturas/f7/`): la misma búsqueda contra H2 y contra
  MariaDB.
- `LoginLimpio.java` (`/home/user/capturas/f7/`): instalación limpia siguiendo el README.
- Las bases `diag_inst` y `diag_vol` fueron descartables: se borraron al terminar y el `.env` de
  prueba se restauró.

---

## 1. Cobertura real por service

`cobertura.py`: **60 de 113 métodos públicos (53 %)** se llaman directamente desde algún test. La
mayoría de los que faltan son lecturas simples (`findAll`, `findByFiltro`).

| Service | Métodos con test | Tests propios | Lo que no tiene test |
|---|---|---:|---|
| VentaService | 6/10 | 62 (`VentaServiceTest` 43, `…DevolucionTest` 19) | `getDetallesDeVenta`, `pagosPorVentas`, `hayConexion`, `porcentajeTopeParaMostrar` (lecturas) |
| CompraService | 4/7 | 26 | 3 lecturas |
| CajaService | 13/17 | 23 | **`movimientosConSaldo`** (la grilla de Control de Caja), `fechaPrimerTurno`, `hayCajaAbierta`, `exigirEfectivoDisponible` (cubierto indirectamente) |
| ClienteService | 4/7 | 10 | 3 lecturas |
| ProductoService | 5/16 | 10 | **`actualizarPreciosPorPorcentaje` y `previsualizarAjustePrecios`** (ajuste masivo), `resumirStock`, búsquedas |
| UsuarioService | 7/12 | 11 | **`resetearPassword`** (reset hecho por el administrador), listados |
| CuentaCorrienteService | 3/6 | (cubierto desde VentaServiceTest y ClienteServiceEdicionTest) | 3 lecturas |
| CuentaPagarService | 3/5 | (cubierto desde CompraServiceTest) | 2 lecturas |
| CategoriaService | 5/8 | 7 | 3 lecturas |
| ProveedorService | 5/7 | 5 | 2 lecturas |
| ReporteService | **1/8** | 4 | Los 5 reportes nativos más `resumenCajaPorTurno`, `topMorosos` y `fiadoAging` |
| AuditoriaService | **0/4** | (5 en `AuditoriaAccionesTest`, indirecto) | `buscar` (con el permiso `AUDITORIA_VER`) y `getAccionesDistintas` |
| BackupService | 2/2 | 4 | — |
| ConfiguracionService | 1/3 | — | `getString`/`getInt` (lecturas) |

**Pantallas:** 14 tests en `ui/` para 40 pantallas (Login, POS, Reportes, Cierre de caja, bloqueo por
inactividad, filtro del historial). Los cambios de pantalla se verifican a mano y con capturas.

### F7-01 — Flujos que mueven plata o seguridad sin ningún test

| Campo | Contenido |
|---|---|
| **ID** | F7-01 |
| **Archivo** | `service/ProductoService.java:672` (`actualizarPreciosPorPorcentaje`); `service/UsuarioService.java:476` (`resetearPassword`); `service/CajaService.java` (`movimientosConSaldo`) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA (3 tests nuevos) |

**Evidencia:**
```
$ grep -rln "actualizarPreciosPorPorcentaje\|previsualizarAjustePrecios\|aplicarPrecios\|resetearPassword\|movimientosConSaldo" src/test/java
(nada; solo aparece la herramienta de emergencia en UsuarioServiceLoginTest)
```

**Problema:** son tres operaciones de alto impacto que nadie prueba en forma automática.
- **El ajuste masivo cambia el precio de muchos productos de una vez.** Guarda en la auditoría los
  precios anteriores, que son la única forma de deshacerlo.
- **El reset de contraseña** es una operación de seguridad.
- **`movimientosConSaldo`** arma el saldo fila por fila de Control de Caja, y se tocó en la tanda
  257.

**Riesgo:** un cambio que rompa el redondeo del ajuste, la marca de "debe cambiar contraseña" o el
saldo acumulado de la grilla pasa la suite en verde.

**Acción:** un test por flujo:
- **Ajuste masivo:** +10 % sobre dos productos, que verifique precio y redondeo, `valoresAnteriores`
  en la auditoría y el rechazo de −99 % o menos.
- **Reset:** que deje `debe_cambiar_password` y que la contraseña temporal sirva para entrar.
- **Grilla de caja:** saldo acumulado con venta, ingreso y retiro.

---

## 2. Acoplamiento entre pantallas

- **Referencias:** 40 pantallas, con **51 referencias de una pantalla a otra**, casi todas para
  abrir un diálogo. Las más nombradas son `ClienteDialog` (3), `ProveedorDialog` (3) y `MainWindow`
  (3, ver Fase 4, F4-05).
- **Lógica compartida:** ninguna pantalla depende de la lógica interna de otra. La lógica común
  está en `ui/soporte` (`ListadoAbm`, `Formularios`, `Theme`, `CuadroDeTotales`).
- **Impacto de un cambio:** **tocar una pantalla rara vez rompe otra.** La excepción es `ListadoAbm`,
  base de las 5 pantallas de alta y baja (Productos, Categorías, Clientes, Proveedores, Usuarios).
  Un cambio ahí se ve en las cinco, así que se revisa con capturas de las cinco.

## 3. Radio de explosión

| Si se toca… | Lo usan | Lo cubren tests | Comentario |
|---|---|---|---|
| `Usuario` (entidad) | 68 clases (32 pantallas, 15 services) | 22 | Es el objeto "quién hace la acción" en todo el sistema. Cambiarle un campo obliga a revisar casi todo. |
| `Producto` | 19 | 17 | Bien cubierto (venta, compra, stock). |
| `Venta` | 13 | 11 | Muy bien cubierto (62 tests de venta y devolución). |
| `CajaTurno` / `CajaService` | 14 / 14 | 4 / 11 | La lógica de caja tiene test. La grilla no (F7-01). |
| `Cliente`, `Compra`, `CuentaCorriente` | 12, 12, 9 | 4, 4, 5 | Se cubren por los flujos de venta y compra. |
| `ReporteDAO` | 1 (ReporteService) | **0 directos** | Radio chico (solo los reportes), pero **cero protección automática**: sus 5 consultas nativas solo corren en MySQL (afirmación g). |

### F7-02 — Cambiar una entidad sin su migración pasa los tests y la app no arranca

| Campo | Contenido |
|---|---|
| **ID** | F7-02 |
| **Archivo** | `src/test/resources/db-test.properties` (`db.hibernate.hbm2ddl.auto=create`); `infra/HibernateUtil.java:90-91` (producción: `validate` por defecto) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO (por configuración) |
| **Alcance** | SIMPLE |

**Evidencia:**
```
db-test.properties:  db.hibernate.hbm2ddl.auto=create      → H2 crea las tablas A PARTIR DE LAS ENTIDADES
HibernateUtil:90-91: hbm2ddl.auto = "validate" (default)   → MySQL: si una entidad mapea una columna que no existe, Hibernate no arranca
```

**Problema:** la suite no prueba nunca `schema.sql` ni las migraciones. Si alguien agrega un campo a
una entidad y se olvida la migración, los 358 tests siguen en verde (H2 crea la columna), pero en la
PC del kiosco la aplicación no abre ("Schema-validation: missing column").

En este diagnóstico se evitó a mano en cada cambio de esquema: las tandas 245 y 247 se probaron
contra MariaDB con y sin la columna. La suite no lo protege.

**Riesgo:** el cambio más común en un sistema que crece (un campo nuevo) es el que la suite no
detecta. En la PC del kiosco, la consecuencia es no poder vender.

**Acción:** un test que arme una base con `schema.sql` y las migraciones, y arranque Hibernate con
`validate`. Puede ser en MariaDB local, o en H2 si los scripts son compatibles; hoy no lo son del
todo (por ejemplo, el `DELIMITER` de las migraciones). Si es caro, un paso manual en la checklist
de cada tanda que toque una entidad. Es lo que hace hoy CONVENCIONES.md ("toda migración se corre contra
una base de prueba real"), pero sin cubrir las entidades.

---

## 4. Diferencias entre H2 y MySQL que dejan tests engañosos (afirmación g)

| Diferencia | Efecto en los tests | Verificado |
|---|---|---|
| **El esquema sale de las entidades en H2 y de `schema.sql` + migraciones en MySQL** | F7-02: una entidad sin migración pasa los tests. | Por configuración |
| **Collation** (`utf8mb4_spanish_ci` en MySQL; sensible a mayúsculas y acentos en H2) | F7-03: la búsqueda que no distingue mayúsculas ni acentos no se puede probar. | **Reproducido** |
| **Consultas nativas de `ReporteDAO`** (DATE(), ROUND, subconsulta correlacionada) | Los 5 reportes de ventas no corren en la suite. Lo admite el README y se verifican a mano. | README y CONVENCIONES.md |
| **Fracciones de segundo** (`timestamp` sin fracciones en MySQL; con fracciones en H2) | Un test en el borde de las 23:59:59 se comporta distinto (Fase 2, F2-06). | Por esquema |
| **Restricciones** (H2 crea las FK desde los mapeos; en MySQL `ventas.cliente_id` no tiene FK, F2B-08) | Un test que borre un cliente con ventas por SQL directo falla en H2 y pasa en MySQL. | Por esquema |
| **Bloqueos y deadlocks** (`PESSIMISTIC_WRITE`) | El orden de bloqueo que evita deadlocks se midió en MariaDB, no en la suite. | PROGRESO.md: "probada con hilos contra MariaDB" |
| **Modo estricto / recorte de texto** | Igual en las dos: H2 rechaza el texto largo y en MySQL lo rechaza el conector (Fase 2B). Los largos de las entidades coinciden con `schema.sql` (0 diferencias). | Medido |

### F7-03 — La búsqueda sin mayúsculas ni acentos solo funciona en MySQL: la suite no la puede probar

| Campo | Contenido |
|---|---|
| **ID** | F7-03 |
| **Archivo** | `dao/ProductoDAO.java:153` ("Sin LOWER() sobre las columnas: la collation es utf8mb4_spanish_ci…"); `dao/ClienteDAO.java:51` (lo mismo para clientes) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO (reproducido en las dos bases) |
| **Alcance** | SIMPLE |

**Evidencia** (`BusquedaH2vsMySQL`: el mismo producto "Café Molido Diag…" y la misma llamada a
`ProductoService.buscarPorNombreOCodigo`):
```
MySQL (MariaDB):   'Café Molido…' → 1   'café molido…' → 1   'cafe molido…' → 1
H2 (tests):        'Café Molido…' → 1   'café molido…' → 0   'cafe molido…' → 0
```

**Problema:**
- Lo que el cajero más usa (buscar "coca" y encontrar "Coca-Cola", o "cafe" y encontrar "Café")
  depende de una propiedad de la base de MySQL, no del código.
- La suite no lo puede verificar, y un test escrito con esa expectativa fallaría en H2.

**Riesgo:**
- Si la base real se crea con otra collation (el README advierte que la collation "no es
  decorativa"), la búsqueda pasa a distinguir mayúsculas y acentos. Ningún test avisa.
- Un `CREATE DATABASE` sin `COLLATE` toma la que tenga el servidor por defecto.

**Acción:**
- (a) un control al arrancar que verifique la collation de la base y avise; o
- (b) normalizar en la consulta (por ejemplo `LOWER` más una columna sin acentos), lo que permite
  testear en H2.

La (a) es más simple (KISS).

---

## 5. Instalación limpia siguiendo el README, paso a paso

**Hecho de verdad** (base nueva `diag_inst`):
1. `CREATE DATABASE … utf8mb4_spanish_ci`.
2. `schema.sql`, más las migraciones `2026-09-21_secuencia_numero_venta` y
   `2026-11-09_una_sola_caja_abierta`.
3. `SetupAdminInicial`.
4. Login, cambio de contraseña obligatorio y apertura de caja.

**Resultado:**
```
schema.sql + 2 migraciones obligatorias: sin errores (22 tablas)
SetupAdminInicial: "Cuenta admin habilitada" (contraseña temporal de 8 caracteres); segunda corrida: rechazada ("ya tiene una contraseña")
autenticar con clave equivocada → "Usuario o contraseña incorrectos."
autenticar con la temporal → login OK, rol ADMINISTRADOR, debe cambiar contraseña: true
cambiarPasswordPropia → abrirCaja → "caja abierta: true"
```

**Lo que no se probó:** la migración `2026-09-24` crea un usuario de MySQL (ver la Fase 3, F3-07,
por su contraseña por defecto). Tampoco el `.env` real de una PC Windows, porque en este entorno se
usó el usuario de prueba `kiosco`.

**Antes de esta fase, el README estaba mal en dos puntos** (corregidos en la tanda 256):
- no listaba la migración de caja única;
- decía que el resto de las migraciones "ya está incorporado en schema.sql".

---

## 6. Qué tan seguro es cambiar cada módulo

| Módulo | Seguridad para modificar | Por qué |
|---|---|---|
| **Venta, anulación y devolución** | Alta | 62 tests de service y 6 del presenter, incluida la reversa exacta de caja y fiado. |
| **Caja** (apertura, cierre, movimientos) | Alta | 23 tests. Falta la grilla (F7-01). |
| **Compras y Cuentas a Pagar** | Alta | 26 tests, más el modelo de estado de pago. |
| **Fiado / Cuentas Corrientes** | Media | Sin clase de test propia; se cubre desde venta y cliente. |
| **Productos** | Media | Hay edición, bajas y alta rápida. Falta el ajuste masivo (F7-01). |
| **Usuarios y login** | Media | Login, bloqueo y borrado probados. Falta el reset (F7-01). |
| **Reportes** | **Baja** | 1 de 8 métodos con test. Los 5 nativos solo se verifican a mano en MySQL. |
| **Auditoría (lectura)** | Baja | La consulta con permiso no tiene test. |
| **Pantallas** | Baja (automática) / media (manual) | 14 tests para 40 pantallas. Se compensa con capturas en cada tanda. |
| **Esquema y migraciones** | **Baja** | Ningún test (F7-02). |

---

## 7. Factibilidad para los próximos 12 meses

Sin inventar requisitos: es el kiosco de hoy (un puesto, un cajero, una sucursal), con un año más
de datos y el ritmo de cambios de los últimos meses (tandas chicas de hasta 5 archivos).

**Lo que aguanta, con evidencia:**
- **Volumen:** con **3 años** de datos medidos (164.000 ventas), el mostrador sigue por debajo de
  100 ms. Un año más está lejos de cualquier límite (Fase 5).
- **Dinero y datos:** todas las operaciones de plata son atómicas y tienen test. No apareció ningún
  hallazgo CRÍTICO, y el único ALTA se corrigió (Fases 2 y 2B).
- **Seguridad del uso diario:** permisos en el service, contraseñas con BCrypt y bloqueo de cuenta
  (Fase 3).
- **Cambios chicos en venta, caja y compras:** los cubre la suite (Fase 7 §6).

**Lo que no aguanta tal como está, y por qué:**
- **Cambios de esquema:** el punto más frágil (F7-02). Cada campo nuevo depende de no olvidarse la
  migración. Además, `schema.sql` ya está desfasado de las entidades: tiene 3 columnas que ya no se
  usan y no trae `venta_secuencia` ni la caja única (Fase 6). Hasta que se regenere, una instalación
  nueva depende de seguir la tabla de migraciones del README.
- **Reportes:** cualquier cambio en `ReporteDAO` se verifica a mano en MySQL.
- **Mantenimiento por otra persona:** la convención y las reglas están en CONVENCIONES.md y en la guía,
  pero el 53 % de cobertura por método y los 14 tests de pantalla hacen que cambiar algo fuera de
  venta, caja y compras dependa de probar a mano.
- **Hibernate 5.6 y `javax.persistence`:** la rama actual de Hibernate es 6.x/7.x, con
  `jakarta.persistence`. **No se verificó** el estado de soporte de la 5.6.15. Es un dato a
  confirmar en hibernate.org antes de planear el año. Un salto de versión cambiaría todos los
  imports de las entidades y de los DAO.

**Recomendación para el año, en orden:** cerrar F7-02 (test o paso fijo de esquema) y F7-01 (los 3
tests de flujos críticos). Con eso, los cambios que más probablemente pida el kiosco (un campo
nuevo, un ajuste de precios, un reporte) quedan protegidos.

---

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| F7-01 | MEDIA | CONFIRMADO | MEDIA | Ajuste masivo de precios, reset de contraseña y grilla de caja sin test |
| F7-02 | MEDIA | CONFIRMADO | SIMPLE | Una entidad sin migración pasa los tests y la app no arranca (H2 crea desde las entidades) |
| F7-03 | MEDIA | CONFIRMADO | SIMPLE | La búsqueda sin mayúsculas ni acentos depende de la collation de MySQL y no se puede testear |

**Totales:** 3 MEDIA.

**Verificado de verdad en esta fase:**
- la cobertura por método;
- la diferencia de búsqueda entre H2 y MySQL;
- la instalación limpia completa siguiendo el README.

---

## Estado después de la tanda 267

| ID | Estado |
|---|---|
| F7-01 | **Corregido (tanda 267).** Seis tests nuevos, sin tocar código de producción. `ProductoServiceAjustePreciosTest` (3): +10 % con redondeo al centavo (100,05 → 110,06), la vista previa igual a lo guardado, el inactivo sin tocar, los precios anteriores en la auditoría, y el rechazo de −99,5 % y sin permiso sin cambiar nada. `UsuarioServiceLoginTest` (+2): el reset deja una temporal que entra, la vieja ya no sirve, obliga a cambiarla y queda auditado; un vendedor no puede resetear. `CajaServiceTest` (+1): la grilla acumula 5.000 → 5.500 → 5.200 y la última fila es el efectivo esperado. **Se comprobó que detectan errores:** con el redondeo cambiado a DOWN, con la resta de caja cambiada por suma y con el reset sin la marca de "debe cambiar", falla un test en cada caso. La suite pasa de 358 a 364. |
| F7-02, F7-03 | Pendientes. |

## Estado después de la tanda 269

| ID | Estado |
|---|---|
| F7-03 | **Revisado: baja a BAJA, sin cambios de código.** Al preparar el control al arrancar se verificó el riesgo de verdad: base `diag_col` creada con `COLLATE utf8mb4_bin` (otra collation por defecto), más `schema.sql`. Resultado: `information_schema.COLUMNS` da `utf8mb4_spanish_ci` en todas las columnas de texto, porque `schema.sql` la declara en cada tabla y columna (21 de 21 tablas), y `nombre LIKE '%cafe molido%'` encuentra "Café Molido" (1). La búsqueda depende de `schema.sql`, no de cómo se creó la base, así que un control al arrancar no agregaría nada (YAGNI). Lo que sigue en pie es la limitación de la suite: H2 no puede probar esa búsqueda. |
