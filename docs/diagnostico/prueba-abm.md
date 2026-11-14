# Prueba de validaciones de las pantallas de alta (ABM)

Fecha: 2026-11-13. Pedido de Sofia: ver qué reglas se cumplen en los ABM.

**Cómo se probó:** un programa (`/home/user/capturas/t278/ProbarAbm.java`, fuera del proyecto) llama a
los mismos services que usan las pantallas (`CategoriaService`, `ProveedorService`,
`ProductoService`, `ClienteService` y `UsuarioService`) con datos inválidos, contra una copia
vaciada de la base en MariaDB. Las validaciones están en el service, así que valen para la
pantalla y para cualquier otra forma de cargar datos.

Los acentos de los mensajes se ven bien en la aplicación; acá se copiaron de la consola.

| Pantalla | Caso | Resultado | Mensaje |
|---|---|---|---|
| Categorias | valida: Golosinas | aceptado (dato válido) |  |
| Categorias | nombre vacio | rechazado | El nombre es obligatorio. |
| Categorias | nombre repetido 'Golosinas' | rechazado | Ya existe una categora con ese nombre. |
| Categorias | nombre repetido con otra mayuscula 'GOLOSINAS' | rechazado | Ya existe una categora con ese nombre. |
| Categorias | nombre de solo numeros '12345' | **ACEPTADO** |  |
| Categorias | nombre de 1 letra 'x' | **ACEPTADO** |  |
| Categorias | nombre con simbolos '@@##!!' | **ACEPTADO** |  |
| Proveedores | valido: Distribuidora Norte | aceptado (dato válido) |  |
| Proveedores | nombre vacio | rechazado | El nombre del proveedor es obligatorio. |
| Proveedores | nombre repetido | rechazado | Ya existe un proveedor con el nombre: … |
| Proveedores | CUIT con letras 'ABC' | rechazado | El CUIT invlido. Formato: XX-XXXXXXXX-X (ej: 20-12345678-6). |
| Proveedores | CUIT corto '123' | rechazado | El CUIT invlido. Formato: XX-XXXXXXXX-X (ej: 20-12345678-6). |
| Proveedores | CUIT repetido | rechazado | Ya existe un proveedor con el CUIT: 30-71234567-1 |
| Proveedores | telefono con letras 'llamar al mediodia' | rechazado | El formato del Teléfono es inválido. Use números, +, -, (), espacios. |
| Proveedores | email sin arroba 'ventasnorte.com' | rechazado | El formato del Email es incorrecto. |
| Productos | valido: Coca-Cola 500ml | aceptado (dato válido) |  |
| Productos | nombre vacio | rechazado | El nombre del producto es obligatorio. |
| Productos | sin precio de venta | rechazado | El precio de venta debe ser mayor a cero. |
| Productos | precio de venta 0 | rechazado | El precio de venta debe ser mayor a cero. |
| Productos | precio de venta negativo | rechazado | El precio de venta debe ser mayor a cero. |
| Productos | precio de compra negativo | rechazado | El precio de costo no puede ser negativo. |
| Productos | venta MENOR que compra (vende a perdida) | **ACEPTADO** |  |
| Productos | codigo de barras repetido | rechazado | Ya existe un producto con ese cdigo de barras. |
| Productos | codigo de barras con letras 'ABC' | **ACEPTADO** |  |
| Productos | nombre repetido 'Coca-Cola 500ml' | rechazado | Ya existe un producto con ese nombre. |
| Productos | stock negativo en el alta | rechazado | El stock actual no puede ser negativo. |
| Productos | stock minimo mayor que maximo (50 > 10) | **ACEPTADO** |  |
| Productos | stock minimo negativo | rechazado | El stock mnimo no puede ser negativo. |
| Productos | precio con 3 decimales 10.555 | rechazado | El precio de venta admite hasta 2 decimales. |
| Productos | controla vencimiento sin fecha | rechazado | Debe ingresar la fecha de vencimiento. |
| Productos | fecha de vencimiento ya pasada | rechazado | La fecha de vencimiento no puede ser anterior a hoy. |
| Clientes | valido: Juan Perez 30123456 | aceptado (dato válido) |  |
| Clientes | nombre vacio | rechazado | El campo Nombre es obligatorio. |
| Clientes | apellido vacio | rechazado | El campo Apellido es obligatorio. |
| Clientes | DNI repetido | rechazado | Ya existe un cliente con ese documento. |
| Clientes | DNI con letras | rechazado | El campo Documento debe contener solo nmeros, sin puntos. |
| Clientes | DNI de 5 digitos | rechazado | El campo Documento debe tener 7 u 8 nmeros. |
| Clientes | nombre con numeros 'Juan123' | rechazado | El campo Nombre debe contener solo letras. |
| Clientes | telefono con letras 'no tiene' | rechazado | El formato del Telfono es invlido. Use nmeros, +, -, (), espacios. |
| Clientes | email sin arroba 'ana.gmail.com' | rechazado | El formato del Email es incorrecto. |
| Usuarios | valido: vendedor1 | aceptado (dato válido) |  |
| Usuarios | username repetido | rechazado | Ya existe un usuario con ese nombre de usuario. |
| Usuarios | username con espacios 'juan perez' | rechazado | El usuario solo puede contener letras, nmeros y guin bajo (_), entre 3 y 20 caracteres. |
| Usuarios | contrase?a corta '123' | rechazado | La contrasea debe tener al menos 8 caracteres. |
| Usuarios | contrase?a igual al usuario 'vendedor3' | rechazado | La contrasea no puede ser igual al nombre de usuario. |
| Usuarios | email sin arroba | rechazado | El formato del Email es incorrecto. |
| Usuarios | nombre vacio | rechazado | El nombre es obligatorio. |

**Resultado:** de 42 casos inválidos, el service rechazó
36 con un mensaje claro.
Se aceptaron 6, que quedan como decisión de Sofia (ver abajo).

## Lo que se acepta y podría no deberse aceptar

| Caso | Por qué se acepta hoy | Propuesta |
|---|---|---|
| Categoría con nombre "12345", "x" o "@@##!!" | Solo se exige que no esté vacía ni repetida. | Exigir al menos 2 caracteres y al menos una letra. |
| Producto con stock mínimo mayor que el máximo (50 > 10) | No se comparan entre sí. | Rechazarlo: es un error de carga seguro. |
| Producto con precio de venta menor que el de compra | No se comparan. | Avisar y pedir confirmación (puede ser una liquidación a propósito), sin prohibirlo. |
| Producto con código de barras "ABC" | El código se usa también como código interno (por ejemplo "ALF01"). | Dejarlo así, o exigir solo números si el kiosco usa únicamente lector de barras. |

## Datos de prueba realistas

`CargarDatosDemo` (tanda 278) carga todo pasando por los services, o sea **por las mismas
validaciones**. Ninguna rechazó un dato. Sobre una base vaciada con
`database/limpiar_datos_de_prueba.sql` deja:

- 10 categorías;
- 10 proveedores, con CUIT válido;
- 47 productos;
- 12 clientes, 7 de ellos con fiado;
- 11 usuarios: admin, una encargada y 9 vendedores;
- un mes de movimiento: 31 compras, unas 1.080 ventas con anulaciones, devoluciones y cobros
  de deuda, y 31 turnos de caja (el de hoy, abierto).

## Decisiones de Sofia y estado (tanda 279)

| Caso | Decisión | Estado |
|---|---|---|
| Nombre de categoría | Solo letras | **Hecho.** `ValidationUtils.validarNombreDeCategoria`: letras, espacios y acentos, con al menos 2 letras. Lo exigen `CategoriaService` y la pantalla (borde rojo al salir del campo). "12345", "x", "@@##!!" y "Bebidas 2" se rechazan; "Lácteos y Fiambres" se acepta. |
| Stock mínimo mayor que máximo | Rechazar | **Hecho** en `ProductoService`: "El stock mínimo no puede ser mayor que el stock máximo." |
| Venta menor que costo | Avisar y pedir confirmación | **Hecho** en `ProductoEditFrame`: pregunta "¿Guardar igual?" mostrando los dos precios. No es una regla del service: una liquidación a propósito se puede guardar. |
| Código de barras con letras | Dejarlo así | Sin cambios: sirve como código interno. |
| Producto sin categoría o sin costo | Categoría y costo obligatorios; proveedor opcional | **Hecho (tanda 281)** en `ProductoService`: "La categoría es obligatoria." y "El precio de costo es obligatorio y debe ser mayor a cero." El alta rápida (punto de venta y compras) ahora pide el costo, que en una compra se sugiere después como costo de la línea. |
| Email del proveedor | Opcional; teléfono obligatorio | **Hecho (tanda 282)** en `ProveedorService` y en la pantalla (el email ya no lleva (*)). |
| Usuario nuevo | Que cambie la contraseña en el primer ingreso | **Hecho (tanda 282)** en `UsuarioService`: queda con `debe_cambiar_password`, igual que después de un reset. |
| Bordes rojos en obligatorios | Marcar al apretar Guardar | **Hecho (tandas 283 y 284).** `Formularios.completos` pinta en rojo todos los obligatorios vacíos de una vez y avisa una sola vez; el rojo se va al escribir o al elegir. Lo usan Categoría, Cliente (con Teléfono o Email: si faltan los dos, se marcan los dos), Proveedor y Usuario (283), y Producto y el alta rápida (284). En Cliente, el DNI también se valida al salir del campo. |
| Email del usuario | Opcional | **Hecho (tanda 285)** en la pantalla, que ahora coincide con `UsuarioService`: el sistema no manda correos. |
