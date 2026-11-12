# Diagnóstico KiosMar — Fase 2B: reglas de datos y bajas

Fecha: 2026-11-12. Rama analizada: `soso/tanda-248`.

Cada caso se probó llamando a los services de verdad contra `kiosco_demo`, en MariaDB 10.11, con
`sql_mode` = `STRICT_TRANS_TABLES,...` (`SELECT @@global.sql_mode`). Los programas de prueba
quedaron fuera del repo, en `/home/user/capturas/f2/`:
- `Validaciones`;
- `ProveedorConDeuda`;
- `PagarProveedorInactivo`;
- `InactivosEnAlta`.

La salida literal de cada uno está en la evidencia de cada hallazgo.

**Comandos de base usados:**
- `cruce.py`, que compara `schema.sql` contra los `@Column` de las entidades;
- las claves foráneas de `schema.sql` (los `CONSTRAINT ... FOREIGN KEY` y el `ALTER` final de
  `:612-614`);
- `grep` de `validar*` en cada service y en cada diálogo.

---

## A) Campos y validaciones

### Tablas por entidad

**Leyenda de columnas:**
- **UI:** obligatorio en la pantalla.
- **Service:** lo valida el service.
- **BD:** NOT NULL o UNIQUE en `schema.sql`.
- **@Column:** el mapeo de la entidad.
- **Largo BD / validado:** máximo de la columna contra el máximo que se valida antes de guardar.
- **Probado:** lo que pasó al llamar al service directo.

Las celdas en **negrita** contradicen a otra celda de la misma fila.

**Cliente** (`clientes`; `ClienteDialog`, `ClienteService.validarFormato:142`)

| Campo | UI | Service | BD | @Column | Largo BD / validado | Probado |
|---|---|---|---|---|---|---|
| nombre | sí, letras | sí, letras | NOT NULL | — | 100 / **ninguno** | **120 letras → `MysqlDataTruncation`** |
| apellido | sí, letras | sí, letras | **NULL** | — | 100 / **ninguno** | — |
| documento | sí, **exactamente 8 dígitos** | sí, **exactamente 8 dígitos** | NULL, UNIQUE | — | 50 / 8 | **DNI de 7 dígitos rechazado**; vacío → "debe contener solo números" |
| teléfono o email | al menos uno | al menos uno | NULL | — | 20/100 / **ninguno** | email de 120 → `MysqlDataTruncation` |
| dirección | no | **no** | NULL | — | 200 / **solo en la UI** (`ClienteDialog:238`) | **300 → `MysqlDataTruncation`** |

**Producto** (`productos`; `ProductoEditFrame:373-408`, `ProductoRapidoDialog:250-290`, `ProductoService.validarFormato:244-275`)

| Campo | UI | Service | BD | Largo / rango | Probado |
|---|---|---|---|---|---|
| nombre | sí | sí | NOT NULL | 150 / **ninguno** | **160 → `MysqlDataTruncation`** |
| código de barras | no | duplicado sí | UNIQUE | 50 / **ninguno** | **60 → `MysqlDataTruncation`** |
| precio venta | > 0 | > 0, 2 decimales, máximo | NOT NULL | — | 10,555 → "admite hasta 2 decimales" ✔ |
| stock actual | **≥ 0** (`:407`, `:288`) | **no se valida** | NULL, default 0 | — | **−5 → ACEPTADO, guardado −5** |
| stock mínimo | ≥ 0 | ≥ 0 | NULL | — | — |
| categoría | opcional | opcional | NULL | — | sin categoría → aceptado (coherente) |

**Proveedor** (`ProveedorDialog:210`, `ProveedorService.validarFormato:79-92`)

| Campo | UI | Service | BD | Largo | Probado |
|---|---|---|---|---|---|
| nombre | sí | sí | NOT NULL | 150 / **ninguno** | **200 → `MysqlDataTruncation`** |
| CUIT | sí, con dígito verificador | sí, con dígito verificador | **NULL** | 13 / formato | sin CUIT → rechazado ✔ |
| dirección | no | **no** | NULL | 200 / **solo en la UI** | — |

**Categoría**: el nombre se valida en la UI y en el service, con el mismo máximo de 100
(`CategoriaService.java:33` y `CategoriaDialog:146`). La descripción, 500 en los dos. Solo
espacios → rechazado ✔. **Sin contradicciones.**

**Usuario** (`UsuarioService.validarFormato:233-262`)

| Campo | Service | BD | Largo | Probado |
|---|---|---|---|---|
| username | patrón `^[a-zA-Z0-9_]{3,20}$` (**dos copias**: `UsuarioService:57` y `ValidationUtils:41`) | NOT NULL, UNIQUE | 50 / 20 | — |
| nombre y apellido | obligatorios | nombre NOT NULL, **apellido NULL** | 100 / **ninguno** | **nombre de 120 → `MysqlDataTruncation`** |
| contraseña de un usuario nuevo | obligatoria, con `PasswordPolicy` | NOT NULL | — | sin contraseña → rechazado ✔ |

**Venta, compra y movimientos:**
- Montos: los validan `Montos.validar`/`validarEscalaYMaximo` en `CajaService`, `CompraService`,
  `CuentaCorrienteService`, `CuentaPagarService` y `VentaService` (mayor a 0, 2 decimales, máximo).
- Compras (`CompraService:110-138`): cantidad y precio > 0, factura obligatoria y sin repetir por
  proveedor.
- `venta_pagos.forma_pago` y `compra_pagos.forma_pago` admiten NULL en la base, y la entidad dice
  `nullable=false` (`cruce.py`). La base es más permisiva que el código.
- La fecha de compra no tiene tope: se acepta una fecha futura. No se probó.

### F2B-01 — Los largos máximos no se validan en los services: la base rechaza y el usuario ve un error técnico

| Campo | Contenido |
|---|---|
| **ID** | F2B-01 |
| **Archivos** | `service/ClienteService.java`, `ProductoService.java`, `ProveedorService.java`, `UsuarioService.java` (validarFormato); `ui/soporte/UiErrores.java:operacion` y `detalle()` |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA (4 services) |

**Evidencia:**
```
$ grep -rn "validarLongitudMaxima" src/main/java | grep -v ValidationUtils.java
ProveedorDialog.java:210 (dirección 200), ClienteDialog.java:238 (dirección 200), CategoriaDialog.java:146/150
   → 0 usos en services; CategoriaService valida su largo con código propio (NOMBRE_MAX)
$ java Validaciones   (8 casos de largo)
RECHAZADO | Cliente nombre 120 letras (BD varchar 100) | SQLException: Error al guardar cliente:
           org.hibernate.exception.DataException: could not execute statement [causa raíz: MysqlDataTruncation]
(igual para el email y la dirección del cliente, el nombre y el código de barras del producto,
 el nombre del proveedor y el nombre del usuario)
UiErrores.operacion → "No se pudo <acción>.\n\n" + detalle(e) → detalle(e) = e.getMessage() (sin traducir)
```

**Problema:**
- Ningún service valida el largo máximo de los textos, salvo `CategoriaService`.
- Las pantallas lo limitan solo en 3 campos.
- El resto llega a MySQL, que en modo estricto rechaza el INSERT.

**Riesgo:**
- El cajero ve "No se pudo guardar el cliente. Error al guardar cliente:
  org.hibernate.exception.DataException: could not execute statement". El mensaje no dice qué
  campo es demasiado largo.
- **SOSPECHA:** si el MySQL de Sofia no está en modo estricto (`sql_mode` vacío, posible en
  instalaciones WAMP viejas), MySQL no rechaza: **corta el texto en silencio y lo guarda**.

**Acción:**
- validar el largo en cada service, con el máximo de su columna y un mensaje con el nombre del campo;
- reusar `ValidationUtils.validarLongitudMaxima`, que ya existe.

**Verificación pendiente:** `SELECT @@global.sql_mode;` en la base real.

### F2B-02 — El stock negativo se rechaza en la pantalla pero el service lo acepta

| Campo | Contenido |
|---|---|
| **ID** | F2B-02 |
| **Archivo** | `service/ProductoService.java:244-275` (`validarFormato`, no mira `stockActual`); `ui/ProductoEditFrame.java:407`, `ui/ProductoRapidoDialog.java:288` |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ java Validaciones
ACEPTADO  | Producto stock actual -5 | stock guardado=-5
ProductoEditFrame.java:407  if (stockActual < 0) throw new IllegalArgumentException("El stock actual no puede ser negativo.");
```

**Problema:**
- La misma regla está en dos lugares con criterios distintos: la pantalla dice "no negativo" y el
  service no dice nada.
- Vender en negativo es una decisión que solo el administrador puede tomar, y vive en
  `VentaService`. La ficha del producto no tiene esa excepción.

**Riesgo:**
- Cualquier otro llamador (una herramienta, una pantalla nueva, un error en la UI) puede dejar
  stock negativo.
- Ese stock genera un movimiento "AJUSTE MANUAL" con un valor sin sentido, que después distorsiona
  "stock bajo" y la reposición.

**Acción:** validar `stockActual >= 0` en `ProductoService.validarFormato`.

### F2B-03 — DNI de exactamente 8 dígitos, y mensaje engañoso con el documento vacío

| Campo | Contenido |
|---|---|
| **ID** | F2B-03 |
| **Archivo** | `service/ClienteService.java` (`validarFormato`: `validarSoloNumerosLongitud(documento, 8)`); `ui/ClienteDialog.java:218-221`; `util/ValidationUtils.java:105-110` |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ java Validaciones
RECHAZADO | Cliente DNI de 7 dígitos (5123456) | El campo Documento debe tener exactamente 8 números.
RECHAZADO | Cliente documento vacío           | El campo Documento debe contener solo números.
schema.sql: `documento` varchar(50) DEFAULT NULL  (la base lo admite vacío y largo)
```

**Problema:**
- El sistema exige 8 dígitos exactos. En Argentina hay DNI vigentes de 7 dígitos (personas mayores),
  y la base admite el documento vacío.
- Con el documento vacío, el mensaje dice "debe contener solo números" en vez de "es obligatorio".

**Riesgo:** un cliente habitual con DNI de 7 dígitos no puede tener cuenta de fiado, salvo que el
cajero invente un 0 adelante.

**Acción:** es **DECISIÓN DE NEGOCIO PENDIENTE**. Opciones:
- (a) aceptar 7 u 8 dígitos;
- (b) hacer el documento opcional, como dice la base;
- (c) dejarlo como está.

En cualquier caso, que el mensaje del documento vacío diga "es obligatorio".

### F2B-04 — La regla del nombre de usuario está escrita dos veces

| Campo | Contenido |
|---|---|
| **ID** | F2B-04 |
| **Archivos** | `service/UsuarioService.java:57`, `util/ValidationUtils.java:41` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** las dos copias son el mismo patrón, `^[a-zA-Z0-9_]{3,20}$`. El service usa la
suya (`:236-240`), con un mensaje distinto al de `ValidationUtils.validarUsername`.

**Riesgo:** hoy coinciden. Si se cambia una sola, la pantalla y el service dirán cosas distintas.

**Acción:** que el service use `ValidationUtils.validarUsername`.

---

## B) Baja: eliminar o desactivar

### Lo que hace el código hoy (UI → service → DAO)

Las pantallas de alta y baja heredan de `ListadoAbm`. "Eliminar" abre `DialogoBaja.pregunta`
(`ListadoAbm.java:370`) y llama al service según la opción elegida. Los errores se muestran con
`UiErrores.operacion` (`:385`).

| Caso | Desactivar | Eliminar | Resultado |
|---|---|---|---|
| Cliente con fiado y saldo > 0 | `ClienteService.cambiarEstado` → `tieneDeudaActiva` → **rechaza** | `deleteFisico` → `tieneHistorial` (ventas + cc_movimientos) → **rechaza** | ✔ |
| Cliente con historial y saldo 0 | permitido | rechaza (`tieneHistorial`) | ✔ |
| Cliente sin actividad | permitido | permitido: `ClienteDAO.delete` borra también su cuenta corriente vacía, en la misma transacción (`:124-145`) | ✔ |
| Producto con stock > 0 | **rechaza** ("Ajuste el stock a cero…", `ProductoService:491`) | rechaza también (pide stock 0 antes) | ✔ |
| Producto en un carrito abierto que se desactiva | — | — | El POS no lo ofrece más (`buscarActivosParaPOS`). Si ya estaba en el carrito, al cobrar `VentaService:537-540` rechaza con "está desactivado: no se puede vender. Quitalo de la venta." ✔ |
| Producto sin ventas ni compras pero con movimientos de stock | — | **permitido, y borra su historial de stock** | ✘ F2B-05 |
| Proveedor con cuentas a pagar pendientes | **permitido** si no tiene productos activos | rechaza (tiene compras) | ✘ F2B-06 |
| Usuario con ventas o auditoría | permitido | rechaza: `tieneHistorial` revisa 11 referencias = las 11 FK hacia `usuarios` | ✔ |
| Usuario: ¿desactivar corta el login? | `UsuarioService:117`, un inactivo no entra (mismo mensaje que clave incorrecta) | — | ✔ |
| Usuario: a sí mismo | rechaza (`:513-514`) | rechaza (`:552-553`) | ✔ |
| Usuario: el último administrador | no se puede (ver nota) | no se puede | ✔ implícito |
| Usuario con caja abierta | rechaza (`:515-519`) | rechaza (tiene historial) | ✔ |
| Categoría con productos | rechaza si tiene productos **activos** | rechaza si tiene **cualquier** producto | ✔ |

**Nota sobre el último administrador:**
- Solo ADMINISTRADOR tiene `USUARIOS_GESTION` (matriz de la parte C), y nadie puede desactivarse ni
  borrarse a sí mismo. Siempre queda al menos el administrador que hace la acción.
- No hay una regla explícita "último admin". Si en el futuro otro rol recibe `USUARIOS_GESTION`,
  esa garantía desaparece sin aviso.

### Regla 4 — ¿"tiene actividad" consulta todas las FK?

| Entidad | FK reales hacia la tabla (schema.sql) | Lo que consulta `tieneHistorial` | ¿Coincide? |
|---|---|---|---|
| clientes | `cuentas_corrientes.cliente_id`; `ventas.cliente_id` **sin FK** | ventas + cc_movimientos; la cuenta se borra con el cliente | ✔ (pero ver F2B-08) |
| productos | `venta_detalles`, `compra_detalles`, **`movimientos_stock`** | VentaDetalle + CompraDetalle | **✘ falta movimientos_stock** (F2B-05) |
| proveedores | `compras`, `productos` | Compra + Producto | ✔ |
| categorias | `productos` | Producto (`contarProductos`) | ✔ |
| usuarios | 11 (ventas ×2, venta_pagos, compras, compra_pagos, caja_turnos, caja_movimientos, cuentas_corrientes, cc_movimientos, movimientos_stock, auditoria) | las 11 (`UsuarioDAO:340-352`) | ✔ |

### F2B-05 — Eliminar un producto borra su historial de movimientos de stock

| Campo | Contenido |
|---|---|
| **ID** | F2B-05 |
| **Archivo** | `dao/ProductoDAO.java` (`delete`: `DELETE FROM MovimientoStock m WHERE m.producto.id = :id`); `tieneHistorial` (solo VentaDetalle y CompraDetalle) |
| **Severidad** | ALTA |
| **Confianza** | CONFIRMADO (lectura del código) |
| **Alcance** | SIMPLE |

**Evidencia:**
```
ProductoDAO.delete:  em.createQuery("DELETE FROM MovimientoStock m WHERE m.producto.id = :id").executeUpdate(); em.remove(p);
ProductoDAO.tieneHistorial: for (String entidad : {"VentaDetalle", "CompraDetalle"}) ...
schema.sql: movimientos_stock.producto_id → FK a productos (por eso el DAO los borra antes)
```

**Problema:**
- La regla esperada cuenta los movimientos como actividad.
- El código decide que un producto sin ventas ni compras se puede eliminar, y para que la FK no lo
  impida, **borra antes sus movimientos de stock**: el stock inicial y los ajustes manuales.

**Riesgo:** se pierde el rastro de stock que entró o salió a mano. Por ejemplo, un producto cargado
con stock, ajustado a 0 ("se rompieron") y después eliminado no deja ninguna constancia del ajuste
en Movimientos de Stock. Solo queda la línea de auditoría "eliminó el producto". Es justo el
escenario que el historial de stock existe para cubrir.

**Acción:**
- que `tieneHistorial` incluya `MovimientoStock`;
- que `delete` no borre movimientos: con historial, solo se desactiva.

Hay que decidir si un movimiento "STOCK INICIAL" solo (alta con stock y nada más) cuenta como
actividad. Es **DECISIÓN DE NEGOCIO PENDIENTE**.

### F2B-06 — Un proveedor con deudas impagas se puede desactivar: el chequeo mira un estado que nunca se usa

| Campo | Contenido |
|---|---|
| **ID** | F2B-06 |
| **Archivo** | `dao/ProveedorDAO.java` (`tieneComprasPendientes`: `c.estadoCompra = 'PENDIENTE'`); `service/ProveedorService.java` (`validarQueSePuedaDesactivar`); `service/CompraService.java:430` |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO (reproducido) |
| **Alcance** | SIMPLE |

**Evidencia:**
```
ProveedorService: "No se puede desactivar: el proveedor tiene compras pendientes de pago."
ProveedorDAO.tieneComprasPendientes: "... WHERE c.proveedor.id = :id AND c.estadoCompra = 'PENDIENTE'"
CompraService.java:430  compra.setEstadoCompra(EstadoCompra.RECIBIDA)   (toda compra se registra RECIBIDA)
$ mysql kiosco_demo -e "select estado, count(*), sum(saldo_pendiente>0) from compras group by estado"
CANCELADA 1 0 | RECIBIDA 39 19          → 0 compras PENDIENTE; las impagas son RECIBIDA con saldo
$ java ProveedorConDeuda
compra registrada: estado=RECIBIDA saldo=1000.00
DESACTIVADO con deuda: activo=false
$ java PagarProveedorInactivo
VISIBLE: compra F-73576 de Diag Deuda 73576 saldo 1000.00 → pago registrado
```

**Problema:**
- El mensaje promete que no se desactiva un proveedor que tiene deuda.
- La consulta busca el estado de mercadería "PENDIENTE" (pedida y no recibida), que el sistema nunca
  asigna, en lugar del saldo impago.
- Además usa el literal `'PENDIENTE'` y no `EstadoCompra.PENDIENTE`.

**Riesgo:**
- Moderado. La deuda sigue en Cuentas a Pagar y se puede pagar (verificado), así que **no se pierde
  plata**.
- Pero el proveedor desaparece de los combos y del listado normal, y la regla prometida no existe.

**Acción:** que el chequeo sea "tiene compras no canceladas con `saldo_pendiente > 0`".

### F2B-07 — Categoría o proveedor inactivos: solo los oculta la pantalla, el service los acepta

| Campo | Contenido |
|---|---|
| **ID** | F2B-07 |
| **Archivo** | `service/ProductoService.java` (`validarFormato`, sin chequeo de `isActiva`/`isActivo`); `ui/ProductoEditFrame.java:454-459` (los combos usan `findActivas`/`findActivos`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO (reproducido) |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ java InactivosEnAlta
ACEPTADO: producto nuevo en categoría inactiva
ACEPTADO: producto nuevo con proveedor inactivo (Diag Deuda 73576)
$ grep -n "isActiva\|isActivo" service/ProductoService.java   → solo :186 y :388-393 (otros temas)
```

**Problema:** la regla 3 ("no se puede usar en operaciones nuevas, lo valida el service") se cumple
para ventas (cliente y producto inactivos, `VentaService:502-505` y `:537-540`) y compras (proveedor
y producto inactivos, `CompraService:106-108` y `:136-138`). No se cumple en el alta y la edición de
productos.

**Riesgo:** bajo. Un producto nuevo quedaría bajo una categoría que no se ve.

**Acción:** rechazarlo en el service solo cuando la categoría o el proveedor **cambian**, o en el
alta. Al editar un producto que ya tenía una categoría desactivada, la pantalla la conserva a
propósito (`ProductoEditFrame:466-470`).

### F2B-08 — `ventas.cliente_id` no tiene clave foránea

| Campo | Contenido |
|---|---|
| **ID** | F2B-08 |
| **Archivo** | `database/schema.sql:450`, `:461` (solo `KEY idx_ventas_cliente`, sin `CONSTRAINT`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE (migración) |

**Evidencia:** script de FK sobre `schema.sql`. `clientes <- cuentas_corrientes.cliente_id`, y nada
más. Las otras relaciones de `ventas` sí tienen FK (`fk_ventas_usuario`, `fk_ventas_caja_turno`,
`fk_ventas_usuario_anula`).

**Problema:** la aplicación lo cubre: `ClienteDAO.tieneHistorial` cuenta las ventas antes de
borrar. La base no protege nada: un `DELETE` desde phpMyAdmin deja ventas apuntando a un cliente
inexistente.

**Riesgo:** bajo. El nombre del cliente queda copiado en `ventas.cliente_nombre`, pero
`Venta.cliente` (LAZY) fallaría al navegarse.

**Acción:** una migración que agregue la FK. Antes hay que verificar que no haya ventas huérfanas:
`SELECT COUNT(*) FROM ventas v LEFT JOIN clientes c ON c.id=v.cliente_id WHERE v.cliente_id IS NOT NULL AND c.id IS NULL;`.

### Reglas 5 y 6

- **Regla 5 (FK rechazada → mensaje legible).** Sin hallazgo práctico.
  - Antes de cada `DELETE`, el service chequea la actividad, así que la FK no salta en uso normal.
  - Si saltara, el mensaje sería el técnico de F2B-01 (`UiErrores.detalle`).
  - No se pudo provocar sin forzar datos.
- **Regla 6 (auditoría de baja y reactivación).** Se cumple en las 5 entidades:
  - `ACTIVAR_*`/`DESACTIVAR_*`/`ELIMINAR_*` en `ClienteService:96-97` y `:131`;
  - `ProductoService:497` y `:531`;
  - `ProveedorService:194`;
  - `CategoriaService:189`;
  - `UsuarioService:535-537` y `:565-566`.
  - La escritura va después de la operación y, si falla, solo queda en el log. Eso se trata en la
    Fase 3.

### DECISIÓN DE NEGOCIO PENDIENTE — ¿la auditoría cuenta como "actividad"?

- La regla esperada (2) lista la auditoría como actividad.
- El código no la cuenta para ninguna entidad, salvo usuarios: el usuario es quien la firma, por la
  FK.
- Si contara, **nada se podría eliminar nunca**, porque el alta misma genera una línea de auditoría
  ("CREAR_CLIENTE", etc.).

**Opciones razonables:**
- (a) la auditoría no cuenta: el criterio de hoy;
- (b) cuentan las acciones posteriores al alta (ediciones, cambios de precio);
- (c) nunca se elimina, solo se desactiva.

---

## C) Visibilidad de inactivos por rol

**Roles en la base:** ADMINISTRADOR, ENCARGADO y VENDEDOR (`schema.sql`: 3 roles). La matriz sale
de `roles_permisos` en `kiosco_demo`, cargada desde `schema.sql`.

| Entidad | Pantalla (permiso para abrirla) | Listar inactivos (casilla "Mostrar Inactivos") | Reactivar / eliminar | Ver un inactivo en historial o reportes |
|---|---|---|---|---|
| Clientes | `CLIENTES_GESTION`: ADM, ENC, **VEN** | ADM, ENC, **VEN**. **El service no chequea permiso** (`findByFiltroGlobal`) | `CLIENTES_ELIMINAR` (ADM, ENC), **chequeado en el service** ✔ | Historial de ventas (`VENTAS_HISTORIAL`: los 3) con el nombre copiado en la venta ✔ |
| Productos | `PRODUCTOS_GESTION`: ADM, ENC | ADM, ENC. El service no chequea | `PRODUCTOS_GESTION`, chequeado ✔ | Reportes (`REPORTES_VER`: ADM, ENC) |
| Proveedores | `PROVEEDORES_GESTION`: ADM, ENC | ídem | `PROVEEDORES_GESTION`, chequeado ✔ | Historial de compras (ADM, ENC) |
| Categorías | `CATEGORIAS_GESTION`: ADM, ENC | ídem | `CATEGORIAS_GESTION`, chequeado ✔ | — |
| Usuarios | `USUARIOS_GESTION`: ADM | ADM | `USUARIOS_GESTION`, chequeado ✔ | Logs (`AUDITORIA_VER`: ADM, ENC) |

### F2B-09 — Listar inactivos no exige permiso en el service, y el vendedor ve botones que después fallan

| Campo | Contenido |
|---|---|
| **ID** | F2B-09 |
| **Archivo** | `service/ClienteService.java:57` (`findByFiltroGlobal`); `ui/soporte/ListadoAbm.java:56` y `:203` (la casilla y los botones, sin chequear permiso) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA |

**Evidencia:**
```
$ grep -n "tienePermiso\|Permisos\." ui/soporte/ListadoAbm.java ui/ClientesFrame.java ui/ProductManagementFrame.java ...
(sin resultados) → ninguna pantalla de alta y baja oculta "Eliminar" ni "Mostrar Inactivos" según el permiso
```

**Problema:**
- Las lecturas no tienen permiso propio. Es el criterio de toda la aplicación (por ejemplo,
  `CuentaCorrienteService`: "Las lecturas no exigen permiso").
- El vendedor puede listar clientes inactivos y ve el botón "Eliminar". Al usarlo, el service
  responde "Acción no autorizada: No tiene permiso para eliminar clientes."
- La seguridad está bien, porque la escritura se chequea en el service. El hueco es de
  experiencia de uso.

**Riesgo:** bajo. El vendedor ve datos de clientes dados de baja y botones que fallan.

**Acción:** es **DECISIÓN DE NEGOCIO PENDIENTE**: ¿el vendedor debe ver los clientes inactivos? Si
no, ocultar la casilla y el botón "Eliminar" según el permiso. La seguridad no cambia, porque el
service sigue mandando.

---

## Sospechas

| ID | Sospecha | Verificación |
|---|---|---|
| S2B-01 | El MySQL de Sofia sin modo estricto cortaría los textos largos en silencio, en lugar de rechazarlos (F2B-01). | `SELECT @@global.sql_mode;` en phpMyAdmin. Si incluye `STRICT_TRANS_TABLES`, se descarta. |
| S2B-02 | Ventas huérfanas por falta de FK (F2B-08). | `SELECT COUNT(*) FROM ventas v LEFT JOIN clientes c ON c.id=v.cliente_id WHERE v.cliente_id IS NOT NULL AND c.id IS NULL;` |

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| F2B-05 | ALTA | CONFIRMADO | SIMPLE | Eliminar un producto borra su historial de movimientos de stock |
| F2B-01 | MEDIA | CONFIRMADO | MEDIA | Largos sin validar en los services: error técnico (o texto cortado si no hay modo estricto) |
| F2B-02 | MEDIA | CONFIRMADO | SIMPLE | Stock negativo: la UI lo rechaza, el service lo acepta |
| F2B-03 | MEDIA | CONFIRMADO | SIMPLE | DNI de 8 dígitos exactos (decisión) y mensaje engañoso con el documento vacío |
| F2B-06 | MEDIA | CONFIRMADO | SIMPLE | Proveedor con deuda impaga desactivable (chequea un estado que no se usa) |
| F2B-04 | BAJA | CONFIRMADO | SIMPLE | Patrón del nombre de usuario duplicado |
| F2B-07 | BAJA | CONFIRMADO | SIMPLE | Categoría o proveedor inactivos aceptados por el service en productos |
| F2B-08 | BAJA | CONFIRMADO | SIMPLE | `ventas.cliente_id` sin FK |
| F2B-09 | BAJA | CONFIRMADO | MEDIA | Inactivos y botones visibles sin chequear el permiso (decisión) |

**Totales:** 1 ALTA, 4 MEDIA y 4 BAJA. Quedan 3 decisiones de negocio pendientes:
- DNI;
- si la auditoría y el stock inicial cuentan como actividad;
- si el vendedor ve los clientes inactivos.

**Datos que dejaron los programas de prueba en `kiosco_demo`** (es la base de demo, no la de
Sofia): algunos clientes, productos, una categoría y un proveedor "Diag …", con un pago de $100.
No afectan nada.

---

## Resultados y decisiones (después del informe)

**Consultas en la base real** (Sofia, 2026-11-12, phpMyAdmin):
- **S2B-01, `sql_mode` vacío:** el servidor no está en modo estricto. Igual **se descarta para la
  aplicación**.
  - Se probó en MariaDB con `SET GLOBAL sql_mode=''`: los 7 casos de largo siguieron rechazados con
    `MysqlDataTruncation`.
  - El motivo es el conector: Connector/J tiene `jdbcCompliantTruncation=true` por defecto.
    Ninguna configuración de la app lo cambia (`grep jdbcCompliantTruncation src .env.example` →
    0).
  - Lo que sí queda expuesto: una edición a mano en phpMyAdmin con un texto largo se corta sin
    aviso. Además, sin modo estricto MySQL acepta otros datos inválidos cargados a mano, como
    fechas `0000-00-00`.
- **S2B-02, ventas huérfanas:** 0. **Descartada.** La FK de F2B-08 se puede agregar sin limpiar
  nada antes.

**Decisiones de Sofia:**
- **DNI:** "DNI argentino", es decir 7 u 8 dígitos. **F2B-03 corregido en la tanda 250**:
  - `ValidationUtils.validarDni` lo usan el service y el diálogo;
  - con el documento vacío, el mensaje dice "es obligatorio";
  - se reprodujo contra MariaDB: el DNI 5123456 queda aceptado;
  - se borraron `validarSoloNumerosLongitud` y `validarCampoObligatorioNumerico`, que habían
    quedado sin uso.
- **Actividad:** "un elemento que se usó (venta, compra, etc.) no se elimina; si no tiene nada
  vinculado, se puede eliminar o desactivar". **F2B-05 corregido en la tanda 251**:
  - `tieneHistorial` incluye `MovimientoStock`, y `delete` ya no borra movimientos;
  - un test reproduce el caso: falla con el código anterior y pasa con el nuevo;
  - la auditoría **no** cuenta como vínculo: es la opción (a).
- **El vendedor y los clientes inactivos:** queda pendiente; ver la recomendación en la respuesta
  a Sofia.

### Estado después de las tandas 252 a 255

| ID | Estado |
|---|---|
| F2B-01 | **Corregido (tanda 254).** Los largos máximos se validan en los services de clientes, productos, proveedores, usuarios y compras. Se probó contra MariaDB: los 7 casos dan "El campo X no debe superar los N caracteres." |
| F2B-02 | **Corregido (tanda 253).** El stock no se carga en negativo a mano. Un negativo que ya existía (una venta forzada por el administrador) se conserva si no se toca el stock. Tiene test. |
| F2B-03 | **Corregido (tanda 250).** |
| F2B-04 | Pendiente (BAJA). |
| F2B-05 | **Revisado con Sofia (tanda 252).** Con la tanda 251, un producto cargado por error con stock quedaba imborrable para siempre (basura). La regla final es: **vinculado = ventas o compras**. Los movimientos de alta y de ajuste se borran con el producto, y **la auditoría guarda el nombre, el stock y cuántos movimientos se borraron**, así no se pierde el rastro. Tiene 3 tests y se probó contra MariaDB: `ProductoId: 53 \| Cargado por error … \| stock al eliminar: 0 \| movimientos de stock borrados: 2`. |
| F2B-06 | **Corregido (tanda 253).** "Tiene compras no canceladas con saldo > 0". El test existente forzaba `estado='PENDIENTE'` a mano y por eso no veía el bug; ahora usa el caso real. Reproducido contra MariaDB: rechazado. |
| F2B-07 | **Corregido (tanda 253).** Se rechaza en el alta o al cambiar la categoría o el proveedor; si el producto ya la tenía, se conserva. Tiene test. |
| F2B-08 | Pendiente: migración de la FK (sin ventas huérfanas en la base real). |
| F2B-09 | **Corregido (tanda 255)**, para el único caso con diferencia de permiso (Clientes: abrir con `CLIENTES_GESTION`, dar de baja con `CLIENTES_ELIMINAR`). Captura: el vendedor no ve Eliminar, el administrador sí. Sigue viendo los inactivos, por decisión de Sofia. |

### F2B-10 (agregado) — Una categoría creada sin indicar "activa" nace inactiva

| Campo | Contenido |
|---|---|
| **ID** | F2B-10 |
| **Archivo** | `model/Categoria.java:33-35` (`private Boolean activa;`, sin valor inicial) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO (lo detectó un test de la tanda 253) |
| **Alcance** | SIMPLE |

**Evidencia:** `new Categoria()` seguido de `CategoriaService.save` persiste `activa = NULL`, e
`isActiva()` da false. En cambio, `Proveedor` nace activo (`private Boolean activo = true;`), y la
columna tiene `DEFAULT '1'`, que JPA no usa porque inserta el NULL explícito.

**Riesgo:** hoy ninguno: `CategoriaDialog` siempre marca la casilla. Una herramienta o una pantalla
nueva crearía categorías invisibles.

**Acción:** inicializar `activa = true` en la entidad, igual que `Proveedor`.
