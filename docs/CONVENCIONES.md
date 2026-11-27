# KiosMar — convenciones del proyecto

Reglas que sigue el código de KiosMar y la forma de trabajar en él.

**Tecnologías:** Java 17, Swing, Maven, JPA/Hibernate 5.6, MySQL, JUnit 4.

**Capas:** ui → controller → service → dao → model.

## Código

- **Nombres completos y en castellano:** las variables dicen qué guardan (`producto`, `cliente`,
  `detalle`, `pago`, `fila`, `columna`), no una letra suelta.
  - Solo se usan las abreviaturas de siempre en Java: `em` (EntityManager), `e` / `ex`
    (excepción o evento), `i` / `j` (contador de un `for`), `id`, `x` / `y` (coordenadas) y `g`
    (dibujo).
  - Los métodos de acceso a la base siguen la convención CRUD en inglés (`save`, `findById`,
    `delete`); los de negocio van en castellano (`registrarCompra`, `anularVenta`).
- **Comentarios:** se escriben con `//`, en castellano simple, pensando en alguien que recién
  empieza. Se usan ejemplos con datos reales del kiosco ("Ej: Ana Pérez fía $2.000 → debe
  $2.000 más").
  - Cada clase empieza con una frase cuyo verbo va en MAYÚSCULAS y dice qué hace, y después
    "Quién lo usa:". Ej: `// COBRA, ANULA y DEVUELVE ventas.` / `// Quién lo usa: PointOfSaleFrame…`.
    Las clases del modelo empiezan con "REPRESENTA" (`// REPRESENTA una venta…`).
  - Si hay reglas importantes, van debajo de la frase, en una línea `// Reglas:`.
  - Si un método hace varias cosas, se numeran los pasos `1) 2) 3)` en su comentario y se
    marcan igual en el código (`// 1)`).
  - En las consultas de los DAO, cada línea del SQL lleva al lado qué hace
    ("solo los de ese turno", "el más nuevo primero").
  - En las pantallas (`ui`), la lógica va arriba (`// - lo que hace la pantalla`) y el armado
    visual abajo (`// - cómo se ve la UI`).
  - Las palabras técnicas llevan su explicación al lado. Ej: "LAZY = se carga solo cuando se
    lo pide".
- **Reglas de negocio y permisos:** van solo en `service` (`SinPermisoException`, `Permisos.*`).
- **Pantallas (`ui`):** no conocen SQL ni `EntityManager`. Los colores y estilos se toman
  solo de `ui/soporte/Theme.java`.
- **Transacciones JPA:** no se hace `em.merge()` de objetos que vienen de la pantalla o de la
  sesión, porque copia sus datos viejos sobre la base (pisa stock, precio, activo,
  contraseña). Se usa `em.find` / `em.getReference` por id.
- **Reversas (anular, devolver):** repiten exactamente los movimientos originales de caja y de
  cuenta corriente, al revés, incluido el cobro de deuda previa. Cada una tiene un test que
  verifica el efectivo esperado de la caja y el saldo del cliente después de la reversa.

## Base de datos

- **`database/schema.sql` no se modifica.** Los cambios de la base van en
  `database/migrations/`, con la fecha en el nombre del archivo.
- **Toda migración se prueba contra una base MySQL real** antes de darla por buena:
  - se carga sobre una base "vieja", sin el cambio;
  - si es idempotente, se corre dos veces;
  - no alcanza con leer el SQL: hay que ejecutarlo.
- **Ojo con la sintaxis que parece estándar y no vale en MySQL.** Por ejemplo,
  `ADD COLUMN IF NOT EXISTS` no existe en MySQL 8: se usa un chequeo contra
  `information_schema`.

## Forma de trabajo

- **Iteraciones cortas ("tandas"):** de hasta 5 archivos de producción cada una.
- **Después de cada cambio:** `mvn -q clean compile`.
- **Al cerrar una tanda que toca `service` o `dao`:** se corre la suite completa.
  - La suite tiene 412 tests y corre contra H2 en memoria (`-Dkiosco.env=test`).
  - Incluye pruebas de punta a punta de los services.
  - Los tests de `ui/` necesitan pantalla. Sin entorno gráfico, se corren con
    `xvfb-run -a mvn test -Dkiosco.env=test`.
- **Lo único que queda fuera de la suite** son los reportes de ventas de `ReporteDAO`, porque
  usan consultas nativas propias de MySQL. Si se tocan, se verifican a mano contra un MySQL de
  prueba.
- **Git:**
  - cada tanda se trabaja en su propia rama `soso/tanda-N`;
  - a `main` llega solo lo que ya se probó.
- **Al cerrar una tanda:** el detalle va en el mensaje del commit y se arma una checklist para
  probarla a mano antes de unirla a `main`.
