# KiosMar — reglas para el agente

STACK: Java 17, Swing, Maven, JPA/Hibernate 5.6, MySQL, JUnit 4.
CAPAS: ui -> controller -> service -> dao -> model.

REGLAS:
- Reglas de negocio y permisos SOLO en service (SinPermisoException, Permisos.*).
- ui no conoce SQL ni EntityManager. Colores y estilos solo vía ui/soporte/Theme.java.
- NO modificar database/schema.sql. Cambios de BD van en database/migrations/ con fecha.
- Toda migración de BD se corre contra una base de prueba real (MySQL) antes de darla
  por buena: cargarla sobre una base "vieja" (sin el cambio) y, si es idempotente,
  correrla dos veces. No alcanza con leer el SQL — verificar en ejecución. Ojo con
  sintaxis que no es válida en MySQL aunque parezca estándar (ej. "ADD COLUMN IF NOT
  EXISTS" no existe en MySQL 8; usar un chequeo contra information_schema).
- En transacciones JPA no hagas em.merge() de objetos que vienen de la pantalla o de la
  sesión: copia sus datos viejos sobre la base (pisa stock, precio, activo, contraseña).
  Usá em.find / em.getReference por id.
- Toda reversa (anular, devolver) espeja exactamente los movimientos originales de caja y
  cuenta corriente, incluido el cobro de deuda previa. Agregá un test que verifique el
  efectivo esperado de la caja y el saldo del cliente después de la reversa.
- Usá nombres EXACTOS de clases y métodos. Si algo no existe, avisá antes de inventarlo.
- Una TANDA por vez (máx. 5 archivos). Tras cada cambio: mvn -q clean compile.
- Si tocás service o dao: mvn test al cerrar la tanda. La suite (294 tests) corre
  contra H2 en memoria (-Dkiosco.env=test) e incluye tests de punta a punta de los
  services. Los tests de ui/ necesitan pantalla: sin entorno gráfico, correr con
  `xvfb-run -a mvn test -Dkiosco.env=test`. Fuera de la suite quedan ReporteDAO,
  ConfiguracionDAO y la racha de CuentaCorrienteDAO (SQL propio de MySQL): si se
  tocan, verificarlos a mano contra un MySQL de prueba.
- Leé solo los archivos o métodos que se indiquen. No recorras todo el proyecto salvo
  que la tarea sea explícitamente una auditoría o búsqueda amplia.
- Git: el agente trabaja SOLO en su propia rama (`soso/...`): ahí puede commitear y
  pushear. NUNCA commitea, pushea, mergea, rebasea ni hace force-push sobre `main` ni
  sobre ramas de Sofia: lo que llega a `main` lo decide y lo une Sofia. Nunca
  "Co-Authored-By" ni mención de IA en mensajes de commit.
- Al cerrar una tanda: agregá UNA línea en "Últimas tandas" de PROGRESO.md (el detalle va
  en el commit) y dá una CHECKLIST [ ] para que Sofia valide a mano.
