# KiosMar — reglas para el agente

STACK: Java 17, Swing, Maven, JPA/Hibernate 5.6, MySQL, JUnit 4.
CAPAS: ui -> controller -> service -> dao -> model.

REGLAS:
- Reglas de negocio y permisos SOLO en service (SinPermisoException, Permisos.*).
- ui no conoce SQL ni EntityManager. Colores y estilos solo vía util/Theme.java.
- NO modificar database/schema.sql. Cambios de BD van en database/migrations/ con fecha.
- Toda migración de BD se corre contra una base de prueba real (MySQL) antes de darla
  por buena: cargarla sobre una base "vieja" (sin el cambio) y, si es idempotente,
  correrla dos veces. No alcanza con leer el SQL — verificar en ejecución. Ojo con
  sintaxis que no es válida en MySQL aunque parezca estándar (ej. "ADD COLUMN IF NOT
  EXISTS" no existe en MySQL 8; usar un chequeo contra information_schema).
- Usá nombres EXACTOS de clases y métodos. Si algo no existe, avisá antes de inventarlo.
- Una TANDA por vez (máx. 5 archivos). Tras cada cambio: mvn -q clean compile.
- Si tocás service o dao: mvn test al cerrar la tanda. Hoy "mvn test" solo corre
  ValidationUtilsTest (no toca la base) — no lo tomes como prueba de que la lógica de
  service/dao funciona hasta que exista infraestructura de tests contra una BD real
  (pendiente: decidir H2 vs MySQL de prueba, ver PROGRESO.md).
- Leé solo los archivos o métodos que se indiquen. No recorras todo el proyecto salvo
  que la tarea sea explícitamente una auditoría o búsqueda amplia.
- Git: NUNCA `git add`, `git commit`, `git checkout --`, `git reset` ni `git push`.
  Como mucho, `git status`/`git diff` de solo lectura si hace falta para diagnosticar
  algo. Los commits los hace Sofia con su propia identidad. Nunca "Co-Authored-By"
  ni mención de IA en mensajes de commit.
- Al cerrar una tanda: actualizá PROGRESO.md (3 líneas) y dá una CHECKLIST [ ] para
  que Sofia valide a mano.
