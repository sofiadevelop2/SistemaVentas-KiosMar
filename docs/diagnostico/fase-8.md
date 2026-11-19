# Diagnóstico KiosMar — Fase 8: consolidación

Fecha: 2026-11-13. Rama: `soso/tanda-265`. La suite tiene 358 tests y está en verde.

Esta fase junta los hallazgos de las fases 1 a 7 (`docs/diagnostico/fase-1.md` … `fase-7.md`). No
agrega hallazgos nuevos ni modifica código. El estado de cada uno se tomó de las secciones "Estado
después de…" de cada fase y se volvió a mirar en el código cuando hacía falta:
- F1-14: `grep "@Entity"` da 21, igual que el README.
- F3-06: el README:100-103 ya nombra las tres herramientas.
- F1-11 y F1-12: la tabla de migraciones del README:190-199.

---

## 1. Números

| | Total | CRÍTICA | ALTA | MEDIA | BAJA |
|---|---:|---:|---:|---:|---:|
| Hallazgos | 61 | 0 | 1 | 19 | 41 |
| Corregidos | 29 | 0 | 1 | 9 | 19 |
| Resueltos con documentación | 2 | — | — | 1 | 1 |
| Pendientes | 30 | 0 | 0 | 9 | 21 |

- **No hubo ningún hallazgo CRÍTICO.** El único ALTA (F2B-05, el borrado de producto que perdía el
  historial) se corrigió en las tandas 251 y 252, con la regla que decidió Sofia.
- De los 30 pendientes, **6 se recomienda no tocarlos** (§5).

---

## 2. Tabla de consolidación

### Corregidos

| ID | Sev. | Qué | Tanda |
|---|---|---|---|
| F2B-05 | ALTA | Borrar un producto perdía su historial de stock: ahora solo se borra si no tiene ventas ni compras, y la auditoría guarda el rastro | 251–252 |
| F1-10 | BAJA | `clientes.deuda_total` (se escribía y nunca se leía) | 245 |
| F1-15 | BAJA | `fecha_ultima_compra` (se escribía y nunca se leía) | 247 |
| F1-01…09, F1-13 | BAJA | Código, dependencias, imports y comentarios huérfanos | 243–245 |
| F1-14 | BAJA | Números del README (tests y entidades) | 245, 256 |
| F2-02 | MEDIA | El descuento del POS es un porcentaje y se recalcula con el carrito | 248 |
| F2-05 | BAJA | Tipos de movimiento de caja como texto en `Theme` | 257 |
| F2B-01 | MEDIA | Largos máximos validados en los services | 254 |
| F2B-02 | MEDIA | Stock negativo cargado a mano | 253 |
| F2B-03 | MEDIA | DNI de 7 u 8 dígitos y el mensaje cuando el campo está vacío | 250 |
| F2B-06 | MEDIA | No se desactiva un proveedor con deuda | 253 |
| F2B-07 | BAJA | Categoría o proveedor inactivos en productos | 253 |
| F2B-09 | BAJA | Botón Eliminar de Clientes según el permiso | 255 |
| F3-06 | BAJA | README: `System.err` en las tres herramientas | 256 |
| F4-02 | MEDIA | Ciclo entre services por el permiso | 258 |
| F4-07 | MEDIA | Signo de los movimientos de caja en un solo lugar | 257 |
| F5-01 | MEDIA | Historial de Caja: de 3.285 consultas a 3 | 264 |
| F6-01 | BAJA | Comentarios que narraban historia | 261–262 |
| F6-02 | BAJA | Referencias rotas en comentarios (en Java; quedan 2 en `schema.sql`) | 261 |
| F6-05 | MEDIA | Estado de pago de compra como constantes | 263 |

**Resueltos con documentación:** F1-11 (MEDIA, la migración de la FK de auditoría que falla en una
base nueva) y F1-12 (BAJA, qué migraciones son obligatorias). La tabla del README:190-199 dice cuáles
correr y que `fk_auditoria_usuario` no se corre. El archivo de la migración sigue sin chequear antes
de crear la FK.

### Pendientes

| ID | Sev. | Conf. | Alcance | Qué | Recomendación |
|---|---|---|---|---|---|
| F7-02 | MEDIA | CONFIRMADO | SIMPLE | Una entidad sin migración pasa los tests y la app no arranca | **Top 5** |
| F2-01 | MEDIA | CONFIRMADO | SIMPLE | El POS muestra las reglas de negocio como "Error crítico" | **Top 5** |
| F3-07 | MEDIA | CONFIRMADO (mecanismo) | SIMPLE | La app arranca con la contraseña de base publicada en el repo | **Top 5** |
| F7-01 | MEDIA | CONFIRMADO | MEDIA | Ajuste masivo, reset de contraseña y grilla de caja sin test | **Top 5** |
| F3-04 | MEDIA | CONFIRMADO/PROBABLE | MEDIA | Errores técnicos (Hibernate o driver) mostrados al usuario | **Top 5** |
| F7-03 | MEDIA | CONFIRMADO | SIMPLE | La búsqueda sin acentos depende de la collation de MySQL | Hacer (junto con F3-07: control al arrancar) |
| F3-01 | MEDIA | CONFIRMADO | MEDIA | La auditoría va después del commit | Decisión de Sofia |
| F3-02 | MEDIA | CONFIRMADO | MEDIA | Exportar: el permiso se chequea en la UI y no queda auditado | Decisión de Sofia |
| F2-03 | MEDIA | CONFIRMADO/PROBABLE | COMPLEJA | 36 pantallas consultan la base en el hilo de la interfaz | Solo de a una, cuando se toque esa pantalla |
| F2B-10 | BAJA | CONFIRMADO | SIMPLE | Una categoría nueva nace inactiva si no se marca | Hacer (1 línea) |
| F2B-04 | BAJA | CONFIRMADO | SIMPLE | Patrón del nombre de usuario duplicado | Hacer |
| F2-04 | BAJA | CONFIRMADO/PROBABLE | SIMPLE | Backup manual: cursor colgado y doble clic | Hacer |
| F3-05 | BAJA | CONFIRMADO | SIMPLE | El log de una venta fallida incluye el total | Hacer |
| F3-03 | BAJA | CONFIRMADO | SIMPLE | Respaldos sin auditoría | Hacer |
| F2B-08 | BAJA | CONFIRMADO | SIMPLE | `ventas.cliente_id` sin FK | Migración (la base de Sofia no tiene huérfanas) |
| F6-02 (resto) | BAJA | CONFIRMADO | SIMPLE | 2 referencias rotas en `schema.sql` | Junto con la regeneración de F7-02 |
| F6-03 | BAJA | CONFIRMADO | MEDIA | Largos de columna repetidos a mano | Opcional |
| F4-01 | BAJA | CONFIRMADO | SIMPLE | La regla de capas de CONVENCIONES.md no describe el sistema | Ajustar el texto |
| F4-03 | BAJA | CONFIRMADO | SIMPLE | 4 consultas armadas fuera de su DAO | Opcional |
| F4-04 | BAJA | CONFIRMADO | SIMPLE | 2 DAO repiten lo que hace `BaseDeDatos` | Opcional |
| F4-05 | BAJA | CONFIRMADO | SIMPLE | Pantallas que buscan `MainWindow` con `instanceof` | Opcional |
| F4-08 | BAJA | CONFIRMADO | SIMPLE | Rentabilidad calculada en la pantalla | Opcional |
| F4-09 | BAJA | CONFIRMADO | SIMPLE | Callback de producto con métodos vacíos | Opcional |
| F5-05 | BAJA | CONFIRMADO | SIMPLE | Combo de Logs: `DISTINCT` sobre toda la auditoría | Opcional |
| F2-06 | BAJA | CONFIRMADO | MEDIA | Dos convenciones de "hasta" (sin bug en MySQL) | Opcional |
| F3-08 | BAJA | CONFIRMADO | SIMPLE | "Cuenta bloqueada" revela que el usuario existe | **No tocar** (§5) |
| F4-06 | BAJA | CONFIRMADO | SIMPLE | La sesión se inicia en dos lugares | **No tocar** (§5) |
| F5-02 | BAJA | CONFIRMADO | MEDIA | Historial de ventas largo carga entidades completas | **No tocar** (§5) |
| F5-03 | BAJA | CONFIRMADO | SIMPLE | Reportes de un año: subconsulta por renglón | **No tocar** (§5) |
| F5-04 | BAJA | CONFIRMADO | SIMPLE | Productos y Clientes filtran en Java | **No tocar** (§5) |
| F6-04 | BAJA | CONFIRMADO | SIMPLE | `cerrarCaja` y `ProductoService.guardar` mezclan niveles | **No tocar** salvo que se modifiquen (§5) |

---

## 3. Top 5

El criterio es la probabilidad de que pase por el costo de arreglarlo, con KISS primero. Ninguno es
urgente: el sistema vende, cobra y cierra la caja bien hoy.

1. **F7-02 — Test de esquema más `schema.sql` regenerado.** Es el cambio más probable en un año (un
   campo nuevo) y, si sale mal, el kiosco no puede abrir la app. De paso se regenera `schema.sql`,
   que ya está desfasado (3 columnas sin uso, sin `venta_secuencia` ni caja única, y las 2
   referencias de F6-02). Así una instalación nueva vuelve a ser "un archivo y listo".
2. **F2-01 — Reglas de negocio del POS como aviso, no como "Error crítico".** Lo ve el cajero en el
   uso diario, y el cambio es de un archivo (`VentaPresenter`) usando el criterio que ya existe en
   `UiErrores.esReglaDeNegocio`. Además limpia el log de falsos `ERROR`.
3. **F3-07 (más F7-03) — Control al arrancar.** La app se niega a arrancar con
   `CAMBIAR_ESTA_PASSWORD` o `COMPLETAR`, y avisa si la base no tiene la collation
   `utf8mb4_spanish_ci`. Es un solo lugar (el arranque) y cubre los dos errores de instalación que
   no se notan hasta que es tarde.
4. **F7-01 — Tres tests de flujos críticos.** Ajuste masivo de precios, reset de contraseña y la
   grilla de caja. No toca código de producción, y protege lo que más cuesta deshacer.
5. **F3-04 — Mensaje fijo ante errores técnicos.** Para un usuario no técnico, "No se pudo guardar.
   El detalle quedó en el registro." es accionable. Un texto de Hibernate no lo es. Ya existe
   `UiErrores` como único punto.

## 4. Orden de ataque

En tandas de hasta 5 archivos de producción, cada una con su test y la suite en verde:

| Orden | Tanda | Hallazgos | Archivos de producción (aprox.) | Por qué en este lugar |
|---|---|---|---|---|
| 1 | Tests de flujos críticos | F7-01 | 0 | No cambia nada y deja la red puesta antes de tocar el resto |
| 2 | POS sin "Error crítico" | F2-01 | 1 | El más visible para el cajero, y chico |
| 3 | Control al arrancar | F3-07, F7-03 | 1–2 | Un solo punto de entrada |
| 4 | Mensajes técnicos | F3-04 | 2–3 (`UiErrores`, `LoginFrame`, `VentaPresenter`) | Va después de la 2 porque toca el mismo presenter |
| 5 | Esquema | F7-02, F6-02 (resto), F2B-08 | `schema.sql` regenerado + 1 migración + 1 test | Es la más larga; necesita probarse contra MariaDB con base nueva y con la base de Sofia |
| 6 | Bajas sueltas | F2B-10, F2B-04, F2-04, F3-05, F3-03 | 4–5 | Una línea o un método cada uno |
| — | Decisiones | F3-01, F3-02 | — | Antes de hacerlas, Sofia decide si vale la pena (§3 de la Fase 3) |
| — | Al pasar | F2-03, F4-03…09, F6-03, F2-06, F5-05 | — | Solo cuando se modifique ese archivo por otro motivo |

**Sobre la regla de `schema.sql`:** CONVENCIONES.md dice que no se modifica, y que los cambios van en
migraciones. Regenerarlo (orden 5) sería una excepción explícita, y la decide Sofia.

## 5. Lo que no conviene tocar

| Qué | Por qué |
|---|---|
| **F3-08** "Cuenta bloqueada" | Ocultar el bloqueo confundiría al cajero legítimo, que no sabría por qué no entra. En una PC de un solo puesto, el "usuario existe" no le sirve a nadie de afuera. |
| **F4-06** La sesión se inicia en dos lugares | Login normal y cambio de contraseña obligatorio. Unificarlo toca el login, que tiene 7 tests y funciona, para ganar una línea. |
| **F5-02, F5-03, F5-04** Rendimiento de historial, reportes y filtros | Medido con 3 años de datos (Fase 5): por debajo de lo que se nota. Optimizar ahora suma código sin beneficio visible (YAGNI). |
| **F6-04** Niveles mezclados en `cerrarCaja` y `guardar` | Los dos tienen tests y andan. Reordenarlos solo vale si hay que cambiarlos por otro motivo. |
| **F2-03 de una sola vez** Pasar las 36 pantallas a segundo plano | Una por una y solo las que listan mucho. Hacerlo todo junto es la forma más segura de introducir errores de hilos en pantallas que hoy andan. |
| **Las 5 consultas nativas de `ReporteDAO`** | No tienen test (Fase 7) y dan bien contra MySQL. Reescribirlas sin una red de tests es arriesgar los reportes por estética. |
| **Migrar a Hibernate 6 / `jakarta.persistence`** | Cambia los imports de todas las entidades y DAO. Antes de planearlo hay que confirmar en hibernate.org el estado de soporte de la 5.6.15 (no verificado, Fase 7). |
| **`ListadoAbm`** sin capturas | Es la base de 5 pantallas. Cualquier cambio se revisa con capturas de las cinco. |

## 6. Cierre

El sistema está en buen estado para lo que es: un kiosco de un puesto.
- **Lo que mejor está:** el dinero y los datos. Las operaciones de plata son atómicas y tienen test,
  y no queda ningún hallazgo CRÍTICO ni ALTA.
- **Lo que queda pendiente es de dos tipos:**
  - lo que el usuario ve cuando algo sale mal (F2-01, F3-04);
  - lo que la suite no puede ver: el esquema real y MySQL (F7-02, F7-03).

Las cinco tandas del orden de ataque cubren las dos cosas sin cambiar el diseño.

Las sospechas que quedaron abiertas en cada fase siguen en su sección "Sospechas", con la
verificación mínima que las confirmaría o descartaría.

---

## Avance del orden de ataque

| Orden | Estado |
|---|---|
| 1 — F7-01 | **Hecho (tanda 267).** 6 tests nuevos; suite de 358 a 364. |
| 2 — F2-01 | **Hecho (tanda 268).** Un archivo de producción (`VentaPresenter`) y 2 tests; suite de 364 a 366. |
| 3 — F3-07 + F7-03 | **Hecho (tanda 269).** La app no arranca con la contraseña de ejemplo. F7-03 no necesitó código: `schema.sql` fija la collation en cada columna (verificado). De paso se corrigió F3-09: con MySQL apagado o sin `.env` la app no mostraba nada. Ahora abre el login y explica el motivo. Suite de 366 a 368. |
| 4 — F3-04 | **Hecho en los 3 lugares del hallazgo (tanda 270).** 4 archivos de producción y 2 tests nuevos; suite de 368 a 370. Quedan 3 pantallas chicas para la tanda 271. |
| 4 — F3-04 (resto) | **Hecho (tanda 271).** Bloqueo por inactividad, apertura de caja y cambio de contraseña. Suite de 370 a 372. |
| Decisión — F3-02 | **Hecho (tanda 272).** Exportar pasa por el service con permiso y auditoría; imprimir también se registra. Suite de 372 a 375. |
| Decisión — F3-01 | **4 de 5 hechas (tanda 273):** anulación, devolución, cierre e ingresos/retiros guardan su auditoría en la misma transacción. Falta el ajuste masivo (274). Suite de 375 a 379. |
| Decisión — F3-01 | **Completo (tanda 274):** también el ajuste masivo. Suite de 379 a 380. |
| 5 — Esquema (F7-02, regenerar `schema.sql`) | **Pospuesto por decisión de Sofia (2026-11-13).** Por ahora el sistema lo usa solo ella y el objetivo es la defensa, no venderlo. La instalación desde cero siguiendo el README (schema.sql + 2 migraciones obligatorias + usuario `kiosmar_app`) ya está verificada (Fase 7 §5), así que regenerar el esquema antes de la defensa sumaría riesgo sin beneficio. Se retoma si el sistema se instala en otra PC o se vende. |
