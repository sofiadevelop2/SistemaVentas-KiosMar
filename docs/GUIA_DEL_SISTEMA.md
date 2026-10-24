# KiosMar — Guía del sistema y glosario

Documento para **entender y explicar** el sistema: qué hace, cómo está armado por dentro,
dónde mirar cada cosa y qué significan las siglas y términos que aparecen en el código.

---

## 1. Qué es KiosMar

Un sistema de **punto de venta (POS)** de escritorio para un kiosco. Se instala en la PC
del mostrador y permite:

- **Vender** (efectivo, débito, crédito, transferencia, fiado) y emitir el ticket.
- **Controlar la caja**: abrir turno con un monto inicial, registrar ingresos/egresos y cerrar
  el turno comparando lo que *debería* haber contra lo que hay (el **arqueo**).
- **Administrar productos**, categorías, stock y proveedores.
- **Comprar mercadería** (reponer stock) y llevar las **cuentas a pagar** a proveedores.
- **Clientes y fiado** (cuenta corriente): quién debe cuánto y cuándo pagó.
- **Reportes** y exportación a CSV.
- **Usuarios, roles y permisos**, con **auditoría** de quién hizo qué.

Tecnología: Java 17 + Swing (ventanas), MySQL (base de datos), Hibernate/JPA (acceso a la base),
Maven (compilación). Para las pruebas automáticas se usa H2 (una base en memoria).

---

## 2. Cómo está organizado el código

El proyecto se divide en **capas**. Cada capa solo habla con la que tiene debajo:

```
   ui  ──►  controller  ──►  service  ──►  dao  ──►  base de datos
 (pantallas)  (presenter)   (reglas)     (consultas)     (MySQL)
                               ▲
                            model (las "cosas": Venta, Producto, Cliente...)
```

| Paquete (`com.kiosco.…`) | Qué contiene | Ejemplo |
|---|---|---|
| `ui` | Las pantallas y diálogos (Swing). Solo muestran datos y capturan lo que el usuario hace. | `PointOfSaleFrame` (Punto de Venta), `LoginFrame` |
| `controller` | Lógica de presentación de la pantalla de ventas. | `VentaPresenter` |
| `service` | **Reglas de negocio** y **permisos**. Es el corazón: valida todo aquí aunque la pantalla ya lo haya validado. | `VentaService`, `CajaService`, `UsuarioService` |
| `dao` | **Acceso a datos**: cada clase sabe leer/guardar un tipo de objeto en la base. | `ProductoDAO`, `VentaDAO` |
| `model` | Las **entidades**: clases que representan filas de las tablas. | `Venta`, `Producto`, `Cliente`, `CajaTurno` |
| `constants` | Listas de valores fijos: permisos, formas de pago, estados. | `Permisos`, `FormaPago`, `EstadoVenta` |
| `session` | Quién está logueado en este momento. | `SesionActual` |
| `ui.soporte` | Ayudas para las pantallas: tema visual, avisos, errores, cargas en segundo plano, ticket. | `Theme`, `Avisos`, `UiErrores`, `TareaEnSegundoPlano` |
| `infra` | Conexión con la base (Hibernate + pool HikariCP) y caché de permisos. | `HibernateUtil`, `PermissionManager` |
| `util` | Funciones puras sin estado: formato, fechas, montos, validaciones, contraseñas. | `Formato`, `Fechas`, `Montos`, `PasswordUtils` |
| `herramientas` | Programas de consola: alta del admin, contraseña de emergencia, datos de prueba. | `CargarDatosDemo`, `ResetPasswordEmergencia` |

**Regla de oro:** los permisos se verifican en la capa `service`, no solo en la pantalla.
Ocultar un botón en la UI no alcanza; si alguien llamara al service sin permiso, falla con
`SinPermisoException`.

### Recorrido de una venta (de punta a punta)

1. El cajero carga productos en `PointOfSaleFrame` (pantalla *Punto de Venta*, tecla **F1**).
2. Al cobrar, la pantalla llama a `VentaService.procesarVentaCompleta(...)`.
3. El service **valida**: permiso `VENTAS_NUEVA`, hay caja abierta, descuento dentro del tope,
   stock suficiente, importes con máximo 2 decimales, pagos que suman el total.
4. En **una sola transacción** guarda la venta, sus ítems y pagos, descuenta stock, registra el
   movimiento de caja (si hubo efectivo) o el cargo en la cuenta corriente (si fue fiado) y deja
   un registro de auditoría. Si algo falla, **no se guarda nada** (rollback).
5. Se arma el ticket (`TicketPrinter`) y se imprime en la impresora térmica de 80 mm.

---

## 3. Roles y permisos

- Un **usuario** tiene un **rol**; cada **rol** tiene un conjunto de **permisos**.
- Roles de ejemplo: `ADMINISTRADOR` (todo), `ENCARGADO`, `VENDEDOR`.
- Un permiso es un nombre fijo (en `constants/Permisos`), por ejemplo:

| Grupo | Permisos |
|---|---|
| Caja | `CAJA_APERTURA_CIERRE`, `CAJA_MOVIMIENTOS`, `CAJA_REPORTES` |
| Ventas | `VENTAS_NUEVA`, `VENTAS_ANULAR`, `VENTAS_HISTORIAL`, `DEVOLVER_VENTAS` |
| Productos | `PRODUCTOS_GESTION`, `PRODUCTOS_PRECIOS`, `PRODUCTOS_STOCK`, `CATEGORIAS_GESTION` |
| Compras | `COMPRAS_NUEVA`, `COMPRAS_HISTORIAL`, `COMPRAS_ANULAR`, `PROVEEDORES_GESTION`, `CUENTAS_PAGAR` |
| Clientes | `CLIENTES_GESTION`, `CLIENTES_ELIMINAR`, `CUENTAS_CORRIENTES_GESTION` |
| Reportes | `REPORTES_VER`, `REPORTES_EXPORTAR` |
| Sistema | `USUARIOS_GESTION`, `ROLES_GESTION`, `AUDITORIA_VER`, `CONFIGURACION_SISTEMA` |

- El menú principal (`MainWindow`) muestra solo las opciones para las que el usuario tiene permiso.
- Solo el rol llamado exactamente `ADMINISTRADOR` se trata como administrador (no vale
  "ADMINISTRATIVO" ni nada parecido): se compara el nombre exacto.

---

## 4. Pantallas del menú

| Grupo | Pantallas |
|---|---|
| Operación diaria | Punto de Venta (F1), Control de Caja (F2), Historial de Ventas, Historial de Caja |
| Catálogo | Productos, Categorías, Movimientos de Stock, Proveedores |
| Clientes | Clientes, Cuentas Corrientes (Fiado) |
| Compras | Nueva Compra (Stock), Historial de Compras, Cuentas a Pagar |
| Reportes | Reportes (pestañas Ventas, Caja, Fiado, Rentabilidad, Stock y Exportación) |
| Sistema | Usuarios, Auditoría / Logs, Configuración del Sistema |

Atajo extra: **Ctrl+Shift+L** cierra la sesión.

---

## 5. Base de datos (tablas principales)

| Tabla | Para qué sirve |
|---|---|
| `usuarios`, `roles`, `permisos`, `roles_permisos` | Quién entra y qué puede hacer |
| `productos`, `categorias`, `movimientos_stock` | Catálogo y cada entrada/salida de stock |
| `ventas`, `venta_detalles`, `venta_pagos` | La venta, sus ítems y cómo se pagó (puede ser pago mixto) |
| `caja_turnos`, `caja_movimientos` | Cada turno de caja y sus movimientos de dinero |
| `clientes`, `cuentas_corrientes`, `cc_movimientos` | Fiado: deuda de cada cliente y su historial |
| `proveedores`, `compras`, `compra_detalles`, `compra_pagos` | Reposición de mercadería y pagos a proveedores |
| `auditoria` | Registro de quién hizo qué y cuándo |
| `configuracion` | Parámetros del negocio (nombre, tope de descuento, minutos de bloqueo, etc.) |

Los scripts están en `database/`: `schema.sql` (estructura inicial), `seed.sql` (datos de prueba,
**no** usar en un negocio real) y `migrations/` (cambios posteriores a una base ya existente).

**Dinero:** se guarda como `DECIMAL(12,2)` (hasta 2 decimales) y en Java se usa `BigDecimal`,
nunca `double`, para no perder centavos por redondeo.

---

## 6. Seguridad en pocas palabras

- **Contraseñas:** nunca se guardan en texto; se guarda un *hash* **BCrypt** (costo 12). Si el
  hash es de un costo menor, se actualiza solo en el siguiente ingreso correcto.
- **Login endurecido:** mensajes iguales para "usuario inexistente" y "contraseña incorrecta";
  **5 intentos fallidos bloquean la cuenta 15 minutos** (queda guardado en la base).
- **Bloqueo por inactividad:** si nadie toca la PC unos minutos (configurable, 15 por defecto),
  vuelve a pedir contraseña.
- **Política de contraseñas:** `PasswordPolicy`: mínimo 8 caracteres, máximo 72 bytes (límite de BCrypt), distinta del nombre de usuario y fuera de una lista de contraseñas comunes.
- **Olvido de contraseña:** otro administrador la restablece desde *Usuarios*; si no hay ninguno,
  se usa `ResetPasswordEmergencia` en la PC del local.
- **Credenciales de la base:** viven en `~/.kiosco-sistema/.env`, fuera del repositorio.
  El usuario de base de datos de la aplicación (`kiosmar_app`) tiene privilegios acotados y solo
  se conecta desde la misma PC.
- **Backups:** se guardan en una carpeta con permisos restringidos al usuario.
- **Auditoría:** cada acción relevante (venta, anulación, cambio de precio, alta de usuario…)
  queda registrada con usuario y fecha.

---

## 7. Cómo compilar y probar

```
mvn clean compile          # compilar
mvn test                   # correr las pruebas (usan H2, no tocan MySQL)
xvfb-run -a mvn test       # igual, en un servidor sin pantalla (Linux)
mvn package                # genera el .jar ejecutable (clase principal: ui.LoginFrame)
```

Las pruebas de pantalla manejan ventanas reales, por eso necesitan un entorno gráfico
(o `xvfb-run` en Linux).

---

## 8. Glosario

### Negocio y operación
| Término | Significado |
|---|---|
| **POS** (*Point of Sale*) | Punto de venta: el sistema/pantalla donde se cobra. |
| **Caja / turno** | Período desde que se abre la caja con un monto inicial hasta que se cierra y se cuenta el dinero. |
| **Arqueo** | Contar el dinero real de la caja y compararlo con lo que el sistema dice que debería haber. |
| **Diferencia** | Dinero contado − dinero esperado. Positiva = sobra; negativa = falta. |
| **Fiado / CC** (*Cuenta Corriente*) | Venta a crédito sin intereses: el cliente se lleva la mercadería y paga después. "CC" = cuenta corriente. |
| **Cuentas a pagar** | Lo que el kiosco le debe a sus proveedores por compras no pagadas del todo. |
| **Pago mixto** | Una misma venta pagada con más de una forma (ej. parte efectivo, parte débito). |
| **Anulación** | Dejar sin efecto una venta/compra: devuelve el stock y revierte los movimientos de dinero. |
| **Devolución** | Devolver solo algunos ítems de una venta. |
| **Ticket** | Comprobante impreso de la venta (no es factura fiscal). |
| **Stock** | Cantidad disponible de un producto. |
| **Descuento (tope)** | Porcentaje máximo de descuento que el administrador permite aplicar. |

### Argentina / legal
| Sigla | Significado |
|---|---|
| **CUIT** | Clave Única de Identificación Tributaria: número fiscal de empresas y personas. Se valida por formato (ej. 20-12345678-9). |
| **CBU** | Clave Bancaria Uniforme: 22 dígitos que identifican una cuenta bancaria (para transferencias). |
| **CVU** | Clave Virtual Uniforme: lo mismo que el CBU pero para billeteras virtuales. |
| **ARCA** (ex AFIP) | Organismo fiscal nacional. Este sistema **no** emite factura electrónica. |
| **Ley 25.326** | Ley de Protección de Datos Personales: aplica porque se guardan datos de clientes. |
| **RNBD** | Registro Nacional de Bases de Datos (de datos personales): donde se inscriben las bases que contienen datos de terceros, según corresponda. |
| **EULA** | Acuerdo de licencia de usuario final (términos de uso del software). |

### Programación y tecnología
| Sigla / término | Significado |
|---|---|
| **Java / JDK / JVM** | Lenguaje; kit para desarrollar; máquina virtual que ejecuta el programa. |
| **Swing** | Biblioteca de Java para ventanas de escritorio. |
| **FlatLaf** | Biblioteca que le da el aspecto visual moderno a Swing. |
| **Maven / `pom.xml`** | Herramienta que compila, prueba y empaqueta; `pom.xml` declara dependencias y configuración. |
| **JAR** | Archivo `.jar`: el programa empaquetado, listo para ejecutar. |
| **UI** | *User Interface*: la interfaz, lo que se ve y se toca. |
| **EDT** | *Event Dispatch Thread*: el único hilo de Java que debe tocar los componentes de Swing. Las tareas lentas (base de datos) van en otro hilo para no congelar la ventana. |
| **DAO** | *Data Access Object*: clase que concentra las consultas a la base de una entidad. |
| **Service** | Clase con las reglas de negocio y los permisos. |
| **Presenter / Controller** | Intermediario que prepara datos para una pantalla sin dibujar nada. |
| **Entidad / Model** | Clase que representa una fila de una tabla (ej. `Producto`). |
| **ORM** | *Object-Relational Mapping*: traduce objetos Java a filas de tablas. Hibernate es un ORM. |
| **JPA** | *Jakarta/Java Persistence API*: el estándar de Java para ORM. Hibernate lo implementa. |
| **Hibernate** | Implementación de JPA que usa este proyecto. |
| **HikariCP** | Administrador de conexiones a la base ("pool"): reutiliza conexiones en vez de abrir una por consulta. |
| **EntityManager** | Objeto de JPA con el que se leen/guardan entidades dentro de una transacción. |
| **Transacción / commit / rollback** | Grupo de operaciones que se guardan **todas o ninguna**. *Commit* = confirmar; *rollback* = deshacer. |
| **EAGER / LAZY** | Cuándo se cargan los datos relacionados: de inmediato (EAGER) o recién cuando se piden (LAZY). |
| **SQL** | Lenguaje de consultas de bases de datos. |
| **MySQL** | Motor de base de datos de producción. |
| **H2** | Base de datos liviana **en memoria** que se usa solo para las pruebas. |
| **PK / FK** | *Primary Key* (clave primaria: identifica cada fila) / *Foreign Key* (clave foránea: referencia a otra tabla). |
| **AUTO_INCREMENT** | La base asigna sola el siguiente número de ID. |
| **DECIMAL(12,2)** | Número con hasta 12 dígitos, 2 de ellos decimales: formato para dinero. |
| **BigDecimal** | Tipo de Java para decimales exactos (dinero). |
| **Migración** | Script SQL que modifica una base ya existente para llevarla a la estructura nueva. |
| **Schema / seed** | Estructura de las tablas / datos iniciales de prueba. |
| **CRUD / ABM** | Crear, Leer, Actualizar, Borrar (ABM = Altas, Bajas y Modificaciones). |
| **CSV** | Archivo de texto con valores separados por comas o punto y coma; se abre en Excel. |
| **`.env`** | Archivo de configuración con credenciales, fuera del repositorio. |
| **CLI** | Programa que se usa desde la línea de comandos (ej. `ResetPasswordEmergencia`). |
| **`main`** | Método de entrada de un programa Java. |
| **JUnit** | Biblioteca para escribir pruebas automáticas. |
| **Surefire** | Plugin de Maven que ejecuta las pruebas. |
| **xvfb** | Pantalla virtual para correr pruebas con ventanas en un servidor sin monitor. |
| **Logger / logback / SLF4J** | Sistema que escribe mensajes de error/aviso en archivos de log (`~/.kiosco-sistema/logs/`). |
| **serialVersionUID** | Número de versión que Java pide en las excepciones; es una convención, no hace falta tocarlo. |

### Seguridad
| Término | Significado |
|---|---|
| **Hash** | Resultado irreversible de transformar una contraseña; permite comprobarla sin guardarla. |
| **BCrypt** | Algoritmo de hash pensado para contraseñas, deliberadamente lento. Máximo 72 bytes de entrada. |
| **Costo (12)** | Cuánto trabajo exige BCrypt (cada +1 duplica el tiempo). Frena ataques de fuerza bruta. |
| **Hash señuelo (*decoy*)** | Hash falso que se verifica cuando el usuario no existe, para que tarde igual y no se pueda adivinar qué usuarios hay. |
| **Lockout / bloqueo** | Bloqueo temporal tras demasiados intentos fallidos. |
| **Auditoría** | Registro de acciones: quién, qué, cuándo. |
| **Privilegios mínimos** | Dar a un usuario solo lo estrictamente necesario (por eso `kiosmar_app` no es `root`). |
| **`root`** | Usuario todopoderoso de MySQL; no debe usarlo la aplicación. |

### Accesibilidad e interfaz
| Término | Significado |
|---|---|
| **`VK_`** | Prefijo de las constantes de teclas de Java (*Virtual Key*): `VK_P` = tecla P, `VK_F1` = F1. |
| **Mnemónico** | Letra subrayada en una etiqueta que, con **Alt**, lleva el foco a ese campo (ej. Alt+P → Proveedor). |
| **`setLabelFor`** | Asocia una etiqueta con su campo para que un lector de pantalla diga "Nombre, campo de texto". |
| **Nombre accesible** | Texto que un lector de pantalla anuncia para un componente que no tiene texto (ej. una tabla o un botón con ícono). |
| **NVDA** | Lector de pantalla gratuito para Windows (para personas ciegas o con baja visión). |
| **WCAG 2.1 AA** | Pautas internacionales de accesibilidad web/UI; el nivel AA pide, por ejemplo, contraste mínimo 4,5:1 en texto. |
| **Contraste** | Relación entre luminosidad del texto y su fondo. |
| **DPI** | Densidad de pantalla; en Windows con escalado 125–150 % los textos se agrandan y la interfaz debe adaptarse. |
| **Foco** | Componente que recibe el teclado en este momento. |
| **Tema (`Theme`)** | Clase con los colores y tipografías de toda la aplicación. |
| **Avisos (`Avisos`)** | Clase que muestra los mensajes al usuario: un cartel que se va solo para confirmar un éxito, y diálogos para información, advertencia y error. |
| **Formularios (`Formularios`)** | Clase con el comportamiento común de los formularios de alta: Enter guarda, el cursor arranca en el primer campo y cada campo se revisa al salir de él. |

---

## 9. Dónde mirar cuando…

| Situación | Archivo |
|---|---|
| "¿Por qué no me deja vender?" | `VentaService.validarPrevioATransaccion` (validaciones) y `CajaService` (caja abierta) |
| "¿Quién puede hacer X?" | `constants/Permisos` + tabla `roles_permisos` + `MainWindow` (menú) |
| "Cambió el precio y no sé quién fue" | Pantalla *Auditoría / Logs* |
| "Se olvidó la contraseña" | *Usuarios* → restablecer, o `herramientas/ResetPasswordEmergencia` |
| "Hay que cambiar un parámetro del negocio" | *Configuración del Sistema* (tabla `configuracion`) |
| "Un error en el mostrador" | Logs en `~/.kiosco-sistema/logs/` |
| "¿Qué se hizo y qué falta?" | `PROGRESO.md` y `docs/historial/AUDITORIA_2026-10-07.md` |

## Restaurar un respaldo

Los respaldos (Configuración → Respaldo, o el `backup_diario.bat` programado) son archivos
`kiosco_ventas_AAAA-MM-DD_HHMMSS.sql` en la carpeta de respaldos. No traen `USE` ni
`CREATE DATABASE`, así que se restauran en la base que uno elija:

1. **Probar primero en una base aparte** (no pisa nada): en phpMyAdmin, *Bases de datos* →
   crear `kiosco_restaurada` con cotejamiento `utf8mb4_spanish_ci` → seleccionarla →
   *Importar* → el archivo `.sql` → *Importar*. Revisar que estén las ventas y la caja.
2. **Restaurar sobre la base real** (solo si se perdió o se dañó): exportar antes lo que haya,
   vaciar `kiosco_ventas` (*Operaciones* → *Vaciar la base de datos*, o borrarla y crearla de
   nuevo con el mismo cotejamiento) e importar el `.sql` en ella.

Si el archivo pesa más de lo que phpMyAdmin acepta, se puede importar desde la consola:
`mysql -u root -p kiosco_ventas < kiosco_ventas_AAAA-MM-DD_HHMMSS.sql`.
