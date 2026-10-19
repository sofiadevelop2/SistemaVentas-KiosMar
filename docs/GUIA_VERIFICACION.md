# Guía de verificación paso a paso

Sirve para comprobar, con el sistema abierto, que cada corrección funciona como se espera.
Cada prueba tiene: **qué hacer** y **qué tiene que pasar**. Si algo no coincide, anotá el
número de la prueba y qué viste en pantalla.

## 0. Preparación (una sola vez)

1. **Tests automáticos.** En la carpeta del proyecto: `mvn clean test`. Tiene que terminar en
   `BUILD SUCCESS` con `Tests run: 184, Failures: 0, Errors: 0`. Esto prueba la lógica, pero
   **no** prueba las pantallas ni MySQL real: para eso es el resto de la guía.
2. **Usá una copia de la base**, nunca la del cliente. Hacé un respaldo antes de empezar.
3. **Tres usuarios de prueba:** un ADMINISTRADOR, un VENDEDOR y, si existe, uno de otro rol
   con pocos permisos. Muchas pruebas comparan lo que cada uno puede hacer.
4. **Datos mínimos:** 2 productos con stock (uno de $1.000), 1 cliente con cuenta corriente
   (límite alto), 1 proveedor y una caja abierta con $5.000.

Regla general: después de cada prueba que cambia dinero, mirá **tres lugares**: la pantalla
donde lo hiciste, el reporte o historial relacionado, y el saldo de caja o de la cuenta.

---

## 1. Ventas y devoluciones

### 1.1 Devolución con descuento
1. Vendé 2 unidades de un producto de $1.000 con **10 % de descuento general**, en efectivo (cobrás $1.800).
2. En Historial de Ventas → Detalle, devolvé 1 unidad.
3. **Esperado:** se reembolsan **$900** (no $1.000), el total de la venta pasa a $900 y el
   egreso de caja es de $900. El stock sube 1.

### 1.2 Devolución sin caja abierta
1. Cerrá la caja y devolvé un ítem de una venta en efectivo.
2. **Esperado:** mensaje claro de que hace falta una caja abierta; no cambia stock ni total.

### 1.3 Deuda previa cobrada junto con la venta
1. Cliente con deuda de $500. Vendé 2 unidades ($2.000) y tildá cobrar la deuda previa: total $2.500, efectivo.
2. Devolvé 1 unidad.
3. **Esperado:** el total de la venta queda en **$1.500** ($1.000 de lo que quedó + $500 de deuda ya cobrada). La deuda del cliente sigue en $0.

### 1.4 Ticket
1. Con el VENDEDOR (si no tiene permiso de historial), intentá ver un ticket.
2. **Esperado:** mensaje de falta de permiso, sin error técnico. Con el ADMIN se ve normal.

### 1.5 Historial de ventas
1. Abrí Historial de Ventas.
2. **Esperado:** abre rápido, muestra una sola vez las ventas del rango y la columna "Pago" con la forma de pago de mayor monto ("-" si no hay).

---

## 2. Fiado y cuentas corrientes

### 2.1 Vencimiento automático
1. En Configuración mirá el valor de `dias_plazo_fiado` (30 por defecto).
2. Cliente sin deuda: hacele una venta fiada.
3. **Esperado:** su vencimiento es **hoy + 30 días**. Verificalo en el reporte de morosos/antigüedad o en la base:
   `SELECT fecha_vencimiento, saldo_deuda FROM cuentas_corrientes WHERE ...;`
4. Hacele **otro** fiado: la fecha **no cambia**.
5. Pagá toda la deuda: la fecha queda **vacía (NULL)**.
6. Cambiá el plazo en Configuración: las deudas ya abiertas **conservan** su fecha; solo las nuevas usan el plazo nuevo.

### 2.2 Límite de crédito
1. Cuentas Corrientes → elegí un cliente con deuda de $1.000 → "Configurar Límite/Estado".
2. Poné **500**: **Esperado:** pregunta de confirmación avisando que es menor a la deuda; si aceptás se guarda y no se le puede fiar más hasta que baje la deuda.
3. Poné **0**: **Esperado:** se guarda sin preguntar; 0 significa sin límite.
4. Poné **-5**: **Esperado:** rechaza (no puede ser negativo).
5. Probá escribir `1.500,50` y `1500.50`: ambos se entienden como 1500,50.

---

## 3. Compras y proveedores

### 3.1 Cancelar una compra
1. Registrá una compra pagada parcialmente y cancelala desde Historial de Compras.
2. **Esperado:** aparece el aviso de que **el dinero no vuelve a la caja automáticamente**; el saldo pendiente queda en 0 y el stock se revierte si estaba recibida.

### 3.2 Historial del proveedor
1. Con un proveedor que tenga una compra cancelada, abrí su historial.
2. **Esperado:** la compra cancelada se ve en la tabla pero **no suma** al "Saldo total a pagar".

### 3.3 Baja de proveedor
1. Proveedores → Eliminar → elegí **Desactivar**.
2. **Esperado:** queda inactivo y aparece un registro en Auditoría ("DESACTIVAR_PROVEEDOR").
3. Con el VENDEDOR (sin permiso de gestión): **Esperado:** mensaje de falta de permiso.
4. Con un proveedor que tenga compras pendientes: **Esperado:** rechaza con el motivo.

### 3.4 Nombres con números
1. Creá una categoría "Gaseosas 2,25 L" y un proveedor "Arcor S.A.".
2. **Esperado:** se guardan. Con "Lácteos@" o "<b>x</b>" rechaza.
3. En Clientes, un apellido "D'Angelo" o "Pérez-Gómez" se acepta; "Juan123" se rechaza.

---

## 4. Reportes, exportaciones y permisos

### 4.1 Exportar reportes
1. Con un usuario **sin** permiso de exportar, intentá exportar desde Reportes y desde Exportación.
2. **Esperado:** mensaje de falta de permiso. Con permiso, exporta.
3. En Reportes, cambiá de pestaña (Fiado, Rentabilidad, otras) y exportá: **Esperado:** el archivo corresponde a la **pestaña activa**.

### 4.2 CSV en Excel (hacela en la PC del cliente o una con Excel en español)
1. Exportá un CSV y abrilo con doble clic.
2. **Esperado:** las tildes se ven bien, los importes se leen como números, un teléfono `+54 376 4123456` aparece sin apóstrofe, y un nombre de producto que empiece con `=` aparece como texto (con apóstrofe), nunca calculado.
3. Si las columnas se juntan en una sola, hay que cambiar el separador (`CsvUtil.SEPARADOR`).

### 4.3 Reporte de stock en TXT
1. Reporte de Stock → exportar TXT con productos con tildes.
2. **Esperado:** al abrirlo con el Bloc de notas las tildes se ven bien.

### 4.4 Movimientos de stock y cuentas a pagar
1. Con un usuario sin `PRODUCTOS_STOCK`, abrí Movimientos de Stock; con uno sin permiso de compras, Cuentas a Pagar.
2. **Esperado:** mensaje de falta de permiso, no una pantalla vacía ni un error.

---

## 5. Usuarios, contraseñas y pantallas

### 5.1 Contraseñas
1. Crear usuario con contraseña de 5 caracteres: rechaza (mínimo 8).
2. `12345678`, `password`, o igual al usuario: rechaza por fácil de adivinar.
3. 37 letras "ñ": rechaza con mensaje que habla de **bytes**.
4. Una frase larga normal (por ejemplo 30 caracteres): se acepta.

### 5.2 Login
1. Ingresá con datos correctos e incorrectos.
2. **Esperado:** la ventana no se congela mientras valida; con datos incorrectos el mensaje es el mismo para usuario inexistente y contraseña errónea.

### 5.3 Apertura de caja
1. Abrí el diálogo de apertura y esperá sin tocar nada.
2. **Esperado:** el cierre automático no deja timers colgados; con un importe "1500,50" lo entiende bien.

### 5.4 Botones Editar
1. En Clientes y en Productos: sin seleccionar fila, "Editar" no hace nada (o está deshabilitado en Productos); con una fila seleccionada abre la edición. El doble clic sigue funcionando.

### 5.5 Emails
1. `ana+kiosco@gmail.com`, `ventas@empresa.com.ar` → se aceptan.
2. `ana@`, `ana@x`, `ana @x.com` → se rechazan.

---

## 6. Base de datos (en el servidor)

Hacelo **primero en una copia**:
1. Ejecutá `database/migrations/2026-10-09_fiado_vencimiento_inicial.sql` y leé la consulta de verificación del final: no deben quedar clientes con deuda y fecha vacía.
2. Ejecutá la migración de privilegios (`2026-09-24_...`) y comprobá que la app funciona con el usuario `kiosmar_app`, no con root.
3. Ejecutá la de secuencia (`2026-09-21_...`) y hacé dos ventas seguidas: los números de venta no se repiten.

---

## 6 bis. Aspecto y manejo de la interfaz

### 6.1 Avisos
1. Guardá un cliente, un proveedor o una categoría.
2. **Esperado:** aparece un cartel oscuro abajo y al centro ("✓ Cliente guardado.") que **se va solo a los 3 segundos** y no pide apretar Aceptar. Un clic lo cierra.
3. Dejá un dato obligatorio vacío y guardá: **Esperado:** diálogo con ícono de advertencia y título "Atención".
4. Cerrá un turno de caja: **Esperado:** diálogo que **espera** (muestra la diferencia, hay que leerla). Lo mismo con una ruta de exportación o de backup.
5. Cobrá una venta en el punto de venta: **Esperado:** cartel "Venta registrada con éxito. Ticket N°…" y la pantalla queda lista para la siguiente venta sin clics extra.

### 6.2 Formularios (Cliente, Proveedor, Categoría, Usuario)
1. Abrí el formulario: **Esperado:** el cursor ya está en el primer campo.
2. Completá los campos y apretá **Enter**: **Esperado:** guarda (equivale a "Guardar").
3. Escribí un email incompleto (`ana@`) y pasá al campo siguiente: **Esperado:** el campo se marca en rojo y, al pasar el mouse, dice el motivo. Corregilo: la marca desaparece.
4. Pasá con Tab por un campo obligatorio sin escribir nada: **Esperado:** no se marca (solo se marca si escribiste algo mal).

### 6.3 Tablas
1. Abrí Cuentas Corrientes, Cuentas a Pagar, Historial de Caja, Reporte de Stock y Logs con un filtro que no devuelva nada.
2. **Esperado:** en el centro de la tabla aparece "No hay … para mostrar" con una pista de qué probar.
3. En cualquier tabla con cantidades o importes numéricos sin formato propio, los números van **alineados a la derecha**.

### 6.4 Colores
1. Mirá una fila inactiva (cliente, producto, proveedor, usuario): fondo rosado suave y texto gris oscuro **legible**.
2. En Productos: vencido (rojo), por vencer (amarillo), stock bajo (naranja). En Cuentas Corrientes: deuda en rojo, bloqueada en gris oscuro con letra blanca.
3. En el punto de venta el **total** es lo más grande de la pantalla.

### 6.5 Rol sin permisos
1. Creá un rol sin ningún permiso de pantalla y entrá con un usuario de ese rol.
2. **Esperado:** el menú lateral dice "Tu rol no tiene módulos habilitados" en vez de quedar vacío.

---

## 7. Cómo registrar el resultado

Copiá esta tabla y completala:

| Prueba | Resultado (OK / Falla) | Qué vi si falló |
|---|---|---|
| 1.1 | | |
| 1.2 | | |

Si una prueba falla, no sigas con las que dependen de ella (por ejemplo, 1.3 depende de que 1.1 ande). Pasame el número y el mensaje exacto y lo corrijo.
