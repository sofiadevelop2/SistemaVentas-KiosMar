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
- **Comentarios:** las clases y los métodos llevan un comentario `/** ... */` en texto plano (sin
  HTML), con palabras simples y un ejemplo concreto ("Ejemplo: Ana Pérez fía $2.000 → debe
  $2.000 más"). Si un método hace varias cosas, se numeran los pasos `1) 2) 3)` en su comentario
  y se marcan igual en el código (`// 1)`). Las clases empiezan con un "Mapa del archivo".
  - En las pantallas (`ui`), la lógica va arriba (`═══ LÓGICA ═══`) y el armado visual abajo
    (`═══ DISEÑO ═══`).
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
  - La suite tiene 409 tests y corre contra H2 en memoria (`-Dkiosco.env=test`).
  - Incluye pruebas de punta a punta de los services.
  - Los tests de `ui/` necesitan pantalla. Sin entorno gráfico, se corren con
    `xvfb-run -a mvn test -Dkiosco.env=test`.
- **Lo único que queda fuera de la suite** son los reportes de ventas de `ReporteDAO`, porque
  usan consultas nativas propias de MySQL. Si se tocan, se verifican a mano contra un MySQL de
  prueba.
- **Git:**
  - cada tanda se trabaja en su propia rama `soso/tanda-N`;
  - a `main` llega solo lo que ya se probó.
- **Al cerrar una tanda:**
  - se agrega una línea en "Últimas tandas" de `PROGRESO.md` (el detalle va en el commit);
  - se arma una checklist para probarla a mano antes de unirla a `main`.
