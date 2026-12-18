# KiosMar — Sistema de ventas para kiosco

Programa de escritorio para manejar un kiosco: ventas, stock, caja, clientes con fiado,
compras a proveedores, reportes y registro de actividad (Logs).

**Autora:** Sofía De León · [Portfolio](https://sofia-de-leon.vercel.app) · [LinkedIn](https://www.linkedin.com/in/sofiadevleon)

Desarrollado entre septiembre y noviembre de 2026 para un kiosco real, donde está en uso.

![Punto de venta](docs/capturas/kiosmar-venta.webp)

## Qué hace

- Punto de venta con búsqueda por nombre o código de barras, pagos mixtos y fiado.
- Productos, categorías y proveedores.
- Stock y movimientos de stock.
- Apertura, movimientos y cierre de caja con arqueo.
- Historial de ventas (con anulación y devolución) y de compras.
- Clientes y cuentas corrientes (fiado).
- Cuentas a pagar a proveedores.
- Usuarios, roles y permisos.
- Reportes y exportación a CSV.
- Logs: quién hizo qué y cuándo.

## Capturas

Las capturas usan datos de prueba.

| Ticket | Cierre de caja | Reporte de caja |
| --- | --- | --- |
| ![Ticket](docs/capturas/kiosmar-ticket.webp) | ![Cierre de caja](docs/capturas/kiosmar-cierre.webp) | ![Reporte de caja](docs/capturas/kiosmar-reporte-caja.webp) |

## Tecnologías

Java 17, Swing (con FlatLaf), Maven, MySQL, JPA / Hibernate 5.6, HikariCP, SLF4J + Logback,
jBCrypt y JUnit 4.

## Cómo está organizado

```text
ui          -> pantallas
ui.soporte  -> piezas comunes de las pantallas (colores, avisos, errores)
controller  -> el presenter del punto de venta
service     -> reglas del negocio y permisos
dao         -> lectura y escritura en la base
model       -> las tablas como clases Java
constants   -> valores fijos (estados, formas de pago, permisos)
session     -> quién está usando el sistema
infra       -> conexión a la base y permisos
util        -> formato, fechas, montos y validaciones
herramientas-> programas de consola (admin inicial, reset de contraseña, datos de demo)
```

Las pantallas no tocan la base: le piden todo a los services, y los services usan los DAO.
Para leer el código: cada clase empieza con una frase que dice qué hace (el verbo en
MAYÚSCULAS) y quién la usa. Ej: `VentaService` → "COBRA, ANULA y DEVUELVE ventas".
Las reglas de cómo está escrito el código están en `docs/CONVENCIONES.md`.

## Puesta en marcha

1. Crear la base en MySQL:

   ```sql
   CREATE DATABASE kiosco_ventas CHARACTER SET utf8mb4 COLLATE utf8mb4_spanish_ci;
   ```

2. Cargar las tablas y los cambios obligatorios:

   ```bash
   mysql -u root kiosco_ventas < database/schema.sql
   mysql -u root kiosco_ventas < database/migrations/2026-09-21_secuencia_numero_venta.sql
   mysql -u root kiosco_ventas < database/migrations/2026-11-09_una_sola_caja_abierta.sql
   ```

3. Crear el usuario de la base que usa el programa. Antes, editar en el archivo la
   contraseña `CAMBIAR_ESTA_PASSWORD` por una propia:

   ```bash
   mysql -u root kiosco_ventas < database/migrations/2026-09-24_usuario_bd_privilegios_acotados.sql
   ```

4. Copiar `.env.example` a `~/.kiosco-sistema/.env` (en Windows,
   `C:\Users\<usuario>\.kiosco-sistema\.env`) y completar la contraseña del paso 3.
   El archivo va fuera del proyecto para que la contraseña nunca quede dentro del programa.
   Con la contraseña de ejemplo, el programa no arranca.

5. Compilar y habilitar la cuenta `admin` (muestra su contraseña inicial una sola vez):

   ```bash
   mvnw.cmd -q package -DskipTests
   java -cp target\sistema-ventas-1.0.0-jar-with-dependencies.jar com.kiosco.herramientas.SetupAdminInicial
   ```

6. Abrir el programa: la clase principal es `com.kiosco.ui.LoginFrame`.

Opcional: `database/seed.sql` carga datos de ejemplo. `database/limpiar_datos_de_prueba.sql`
vacía ventas, caja, compras, fiado, productos, clientes y Logs (deja usuarios y configuración).

## Herramientas de consola

| Herramienta | Para qué |
|---|---|
| `SetupAdminInicial` | Habilita la cuenta `admin` después de instalar (una sola vez). |
| `ResetPasswordEmergencia <usuario>` | Contraseña provisoria si nadie puede entrar. |
| `CargarDatosDemo` | Llena una base vacía con un mes de movimiento. Con `--hasta-ayer`, deja hoy sin nada para mostrar el sistema en vivo. |

```bash
java -cp target\sistema-ventas-1.0.0-jar-with-dependencies.jar com.kiosco.herramientas.CargarDatosDemo --hasta-ayer
```

## Pruebas

```bash
mvnw.cmd clean test
```

Corre 412 pruebas contra una base H2 en memoria, sin tocar MySQL. Los reportes de ventas
(consultas propias de MySQL) se revisan a mano.

## Datos y privacidad

No se suben credenciales ni datos reales de clientes. Las contraseñas se guardan como huella
BCrypt, nunca en texto.
