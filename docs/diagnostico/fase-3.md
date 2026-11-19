# Diagnóstico KiosMar — Fase 3: seguridad

Fecha: 2026-11-12. Rama analizada: `soso/tanda-255`, que incluye las correcciones de las tandas 243
a 255.

En esta fase no se modificó código. Los scripts (`permisos.py`, `auditados.py`) y los `grep` de cada
sección están descritos en la evidencia.

**Contexto fijo:**
- Un solo equipo y un solo cajero.
- La base es MySQL local (WAMP) en la PC del kiosco.

Con eso, los riesgos de red y de varios puestos no aplican. Sí aplican:
- lo que pueda hacer otra persona sentada en esa PC (otro empleado, otra cuenta de Windows);
- lo que quede en archivos;
- los mensajes que ve el usuario.

---

## Afirmaciones del README

| Afirmación | Resultado | Evidencia |
|---|---|---|
| **a)** Todo acceso a datos va por EntityManager, sin JDBC a mano; solo ReporteDAO usa consultas nativas (5 reportes). | **Se cumple, con un matiz.** Hay **una** conexión JDBC directa: `infra/HibernateUtil.java:226-236` (`baseResponde`), que es un chequeo de "¿MySQL responde?" con 2 s de espera, sin datos. Las nativas de producción son exactamente los 5 `ventasPor*` de ReporteDAO (`:117-218`, todos vía `ventasDelRango`, `:86`). `CargarDatosDemo` usa nativas, pero es una herramienta. | `grep -rnE "DriverManager\|java\.sql\.(Connection\|PreparedStatement\|Statement\|ResultSet)\|\.unwrap\(\|doWork\(\|createNativeQuery" src/main/java` |
| **b)** Las operaciones sensibles verifican el permiso en el service, como primera línea. | **Se cumple en los services.** 32 métodos públicos que escriben llaman a `exigir*` (`permisos.py`). Solo tres no lo hacen, todos con motivo: `AuditoriaService.registrarAnulacionVenta` (es la auditoría), `ProductoService.previsualizarAjustePrecios` (solo lee) y `UsuarioService.cambiarPasswordPropia` (la autoriza la contraseña actual, documentado en `:425-430`). `anularVenta` y `devolverItem` validan los argumentos antes del permiso, sin tocar la base. **No se cumple fuera de los services:** el permiso de **exportar** se verifica en la pantalla (F3-02). | `python3 permisos.py` |
| **c)** La app no usa printStackTrace ni System.err (salvo SetupAdminInicial); los logs no contienen contraseñas, carritos ni saldos. | **Inexacta en dos puntos.** (1) `System.err`/`printStackTrace` aparecen en las **tres** herramientas de consola, no solo en SetupAdminInicial (F3-06). (2) El log de una venta no guardada incluye **el total de la venta** (F3-05). No hay contraseñas, DNI ni saldos de clientes en los 18 `log.*` de la app. | `grep -rn "printStackTrace\|System\.err" src/main/java` y `grep -rnE "log\.(info\|warn\|error)" ...` |

---

## Hallazgos

### F3-01 — La auditoría puede fallar en silencio, después de que la operación ya se guardó

| Campo | Contenido |
|---|---|
| **ID** | F3-01 |
| **Archivo** | `service/AuditoriaService.java:144` y `:187` (`catch (SQLException e) { log.error(...) }`); lo llaman los services después del `commit`, por ejemplo `VentaService.java:406`, `:835` (anulación), `CajaService.java:245` (cierre) y `ProductoService` (ajuste masivo con `valoresAnteriores`) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA |

**Evidencia:**
```
AuditoriaService.escribir: try { auditoriaDAO.insert(...) } catch (SQLException e) { log.error("No se pudo registrar la auditoría de '{}' ...") }
Javadoc (:155): "No lanza excepciones: un fallo de auditoría no debe romper la acción principal."
AuditoriaDAO.insert → BaseDeDatos.enTransaccion (transacción propia, distinta de la de la operación)
```

**Problema:**
- La operación (venta, anulación, cierre, ajuste masivo) se confirma en su transacción.
- La auditoría va después, en otra transacción. Si falla (la base se cae entre una y otra, o se
  llena el disco), queda solo una línea en el log de la PC.
- Es una decisión de diseño documentada, pero contradice "toda acción sensible queda auditada".

**Riesgo:**
- Una anulación de venta o un retiro de caja sin rastro en Logs de Actividad.
- En el ajuste masivo de precios, se perdería además la única forma de deshacerlo: la lista de
  precios anteriores (`valoresAnteriores`).
- La probabilidad es baja: hace falta que la base falle justo entre dos escrituras.

**Acción:** es **DECISIÓN DE DISEÑO PENDIENTE**. Para las 4 o 5 acciones críticas (anulación,
devolución, cierre de caja, retiros, ajuste masivo), escribir la auditoría **dentro** de la misma
transacción, pasándole el EntityManager. El resto puede seguir como está.

### F3-02 — Exportar a CSV: el permiso se verifica en la pantalla y solo el reporte de stock queda auditado

| Campo | Contenido |
|---|---|
| **ID** | F3-02 |
| **Archivo** | `ui/ReportesFrame.java:764-770`, `ui/ExportacionFrame.java:264-270` (`new UsuarioService().tienePermiso(..., REPORTES_EXPORTAR)` en la UI); `ui/ReporteStockFrame.java:527`, `:595` (los únicos `EXPORTAR_*` auditados) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO |
| **Alcance** | MEDIA |

**Evidencia:**
```
$ grep -rn "AccionAuditoria.EXPORTAR" src/main/java  → solo ReporteStockFrame.java:527 y :595
$ grep -n "EXPORTAR" constants/AccionAuditoria.java   → EXPORTAR_REPORTE_STOCK_CSV, EXPORTAR_REPORTE_STOCK_TXT
ExportacionFrame exporta productos, ventas y fiados (con DNI y teléfono de los clientes) sin pasar por un service.
```

**Problema:**
- La regla del proyecto (CONVENCIONES.md) es "permisos SOLO en service".
- Exportar es sacar datos personales de los clientes del sistema, y es la única operación sensible
  cuyo permiso vive en la pantalla y que, salvo el stock, no deja rastro.

**Riesgo:** un empleado con `REPORTES_EXPORTAR` (ADMINISTRADOR y ENCARGADO) puede llevarse la lista
de clientes con DNI y deuda, y no queda constancia. Otra pantalla que exporte en el futuro podría
olvidarse del chequeo.

**Acción:** un método de service (por ejemplo en `ReporteService`) que exija `REPORTES_EXPORTAR` y
audite qué se exportó y cuántas filas. Las pantallas lo llaman antes de escribir el archivo.

### F3-03 — Los respaldos no quedan en la auditoría

| Campo | Contenido |
|---|---|
| **ID** | F3-03 |
| **Archivo** | `service/BackupService.java:95-130` (`ejecutarBackup`) y `:232-291` (`generarScriptTareaProgramada`) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:**
```
$ (auditados.py y revisión manual) ejecutarBackup → audit=0;  grep "BACKUP" constants/AccionAuditoria.java → 0
Sí exigen CONFIGURACION_SISTEMA (exigirConfiguracionSistema, :97, :200, :233) y restringen los archivos (ArchivosPrivados, :118, :186, :244, :291).
```

**Problema:** un respaldo es una copia completa de la base: clientes, ventas y hashes de
contraseñas. Hacerlo exige permiso de administrador, pero no deja registro de quién lo hizo, cuándo
ni dónde quedó.

**Riesgo:** bajo, porque solo lo puede hacer el administrador. No queda rastro de una copia hecha a
un pendrive.

**Acción:** auditar `ejecutarBackup` (con la carpeta de destino) y `generarScriptTareaProgramada`.

### F3-04 — Fuera de los casos de conexión, el usuario ve el mensaje técnico de la excepción

| Campo | Contenido |
|---|---|
| **ID** | F3-04 |
| **Archivo** | `ui/soporte/UiErrores.java:67` y `:124-129` (`detalle(e)` = `e.getMessage()`); `ui/LoginFrame.java:373` ("Error técnico: " + `e.getMessage()`); `controller/VentaPresenter.java:366` ("Error crítico: " + mensaje) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO para el mecanismo, reproducido antes de la tanda 254. Hoy es PROBABLE: los casos de largo ya no llegan a la base. |
| **Alcance** | MEDIA |

**Evidencia** (salida real del programa `Validaciones` contra MariaDB, Fase 2B, antes de la tanda 254):
```
"No se pudo guardar el cliente.\n\nError al guardar cliente: org.hibernate.exception.DataException: could not execute statement"
UiErrores.detalle: return (msg == null || msg.isBlank()) ? "Detalle: " + e.getClass().getSimpleName() : msg;
MensajesDeError.siEsFalloDeConexion: solo traduce los fallos de conexión (SQLState 08…); el resto pasa tal cual.
```

**Problema:**
- Las reglas de negocio y la base caída tienen mensajes cuidados.
- Cualquier otro error técnico (una FK, un duplicado que llega a la base, una contraseña de la base
  equivocada en el `.env`) muestra al usuario el texto de Hibernate o del driver.
  - Ese texto puede incluir el usuario de la base (por ejemplo "Access denied for user
    'kiosmar_app'@'localhost'") o nombres de tablas y columnas.

**Riesgo:** un usuario no técnico ve un mensaje que no entiende y no sabe qué hacer. No se filtran
contraseñas, pero sí detalles internos.

**Acción:**
- mostrar un mensaje fijo ("No se pudo X. El detalle quedó en el registro del sistema.") y dejar el
  detalle técnico solo en el log, que ya se escribe en `UiErrores.java:64`;
- aplicar lo mismo en LoginFrame y en VentaPresenter.

### F3-05 — El log de una venta no guardada incluye el total

| Campo | Contenido |
|---|---|
| **ID** | F3-05 |
| **Archivo** | `controller/VentaPresenter.java:446-451` (`ventaParaLog`); se usa en `:350`, `:393` y `:396` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:**
```
ventaParaLog: "(sin número todavía, " + detalles.size() + " ítems, total $" + getTotalFinal() + ")"
Salida de la suite en la PC de Sofia:
13:44:10 WARN  c.k.c.VentaPresenter - COBRAR sin conexión con la base: venta (sin número todavía, 1 ítems, total $900.00) no guardada
Comentario de :389-391: "Se registra el número de venta para rastrearla, no el detalle del carrito"
```

**Problema:** contradice el propio comentario y la afirmación c: se registran montos. No incluye
productos ni cliente.

**Riesgo:** bajo. El archivo de log (`~/.kiosco-sistema/logs`, 30 días) muestra importes de ventas
que fallaron.

**Acción:** registrar solo la cantidad de ítems, o quitar el total.

### F3-06 — README: `System.err` también está en otras dos herramientas

| Campo | Contenido |
|---|---|
| **ID** | F3-06 |
| **Archivo** | `README.md:100-103`; `herramientas/CargarDatosDemo.java` (3), `ResetPasswordEmergencia.java` (3), `SetupAdminInicial.java` (4) |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:** `grep -rn "printStackTrace\|System\.err" src/main/java | awk -F: '{print $1}' | sort | uniq -c`

**Problema:** las tres son herramientas de consola, así que usar `System.err` es correcto. Lo que
está mal es el README, que dice "salvo SetupAdminInicial". La app de ventas en sí no lo usa: se
cumple.

**Acción:** que el README diga "salvo las herramientas de consola de `herramientas/`".

### F3-07 — La migración del usuario de base trae una contraseña por defecto que nada impide usar

| Campo | Contenido |
|---|---|
| **ID** | F3-07 |
| **Archivo** | `database/migrations/2026-09-24_usuario_bd_privilegios_acotados.sql:46` (`CREATE USER IF NOT EXISTS 'kiosmar_app'@'localhost' IDENTIFIED BY 'CAMBIAR_ESTA_PASSWORD'`) |
| **Severidad** | MEDIA |
| **Confianza** | CONFIRMADO el mecanismo. Se desconoce si la base de Sofia la usa (ver la sospecha S3-01). |
| **Alcance** | SIMPLE |

**Evidencia:**
```
:29 "Reemplazá 'CAMBIAR_ESTA_PASSWORD' por una contraseña propia ..."
$ grep -rn "CAMBIAR_ESTA\|COMPLETAR" src/main/java   → 0 (la app no rechaza el valor por defecto)
Fase 1: al correr la migración sin editar sobre diag_f1, se creó kiosmar_app con esa contraseña.
```

**Problema:**
- Si quien instala corre el script sin editarlo, el usuario de la base queda con una contraseña que
  está publicada en el repositorio.
- `IF NOT EXISTS` hace que corregirlo después corriendo de nuevo el script no cambie nada.
- La app arranca igual con esa contraseña.

**Riesgo:** acotado, porque el usuario solo existe para `localhost`. Cualquiera con acceso a esa PC
puede entrar a la base con privilegios de lectura y escritura sobre todas las tablas, sin pasar por
el login ni por la auditoría de la app.

**Acción:**
- que la app se niegue a arrancar (con un mensaje claro) si `db.password` es `CAMBIAR_ESTA_PASSWORD`
  o `COMPLETAR`;
- o que la migración no traiga ninguna contraseña y obligue a escribirla.

### F3-08 — Mensajes del login: "cuenta bloqueada" confirma que el usuario existe

| Campo | Contenido |
|---|---|
| **ID** | F3-08 |
| **Archivo** | `service/UsuarioService.java:152-165` (`exigirQueNoEsteBloqueado`) y `:186-191` |
| **Severidad** | BAJA |
| **Confianza** | CONFIRMADO |
| **Alcance** | SIMPLE |

**Evidencia:**
- Un usuario inexistente o inactivo recibe "Usuario o contraseña incorrectos." y gasta el mismo
  tiempo de BCrypt (`:107-119`).
- Un usuario existente recibe, a los 5 fallos, "Cuenta bloqueada por demasiados intentos fallidos".

**Problema:** el mensaje distinto revela que ese nombre de usuario existe. Es la única fuga del
diseño anti-enumeración, que por lo demás está bien hecho.

**Riesgo:** muy bajo en un kiosco con un solo puesto; los nombres de usuario no son secretos ahí.

**Acción:** ninguna, salvo que se quiera coherencia total. Va en la lista "no conviene tocar".

---

## Categorías sin hallazgos (qué se buscó)

**Concatenación en JPQL o SQL.** Sin hallazgos.
- **Qué se buscó:** `grep -rnE '(SELECT|FROM|WHERE|...)[^"]*"\s*\+\s*[a-zA-Z_]'` y concatenaciones
  con variables.
- **Resultado:** lo único que se concatena son constantes.
  - Nombres de entidad fijos: `UsuarioDAO:373` (`REFERENCIAS_A_USUARIO`), `ProductoDAO:313`
    (`{"VentaDetalle","CompraDetalle"}`).
  - Fragmentos `static final`: `ReporteDAO` `NETO_RENGLON`/`NETO_VENTA`.
  - Condiciones fijas con `StringBuilder`: `AuditoriaDAO:95-97`, `ProductoDAO:444-446`.
- Todo dato del usuario va con `setParameter`, incluidos los `LIKE` (`"%" + filtro + "%"` como
  parámetro).
- `CargarDatosDemo` concatena ids enteros y nombres de tabla propios, y es una herramienta.

**Credenciales en el código.** Sin hallazgos en la app.
- La conexión se lee de `~/.kiosco-sistema/.env` (`HibernateUtil.java:181`), fuera del repo y
  del `.jar`.
- `.env.example` trae `db.password=COMPLETAR`.
- `BackupService.java:368` usa `"root"` solo como valor por defecto si falta `db.username`.
- `CargarDatosDemo.java:76` tiene una clave fija para los vendedores de demo. La herramienta se
  niega a correr sobre una base con datos (`:126-127`), así que no aplica a la base real.

**Permisos de escritura en los services.** Sin hallazgos (ver la afirmación b).
- Además, el permiso se resuelve por `usuario.getId()` contra la base (`GestorDePermisos`). Un
  objeto `Usuario` armado en la pantalla con otro rol no da más permisos.

**Validaciones que existen solo en la UI.** Las que había se corrigieron en las tandas 250, 253 y
254 (F2B-01, 02 y 07). La que queda es el permiso de exportar (F3-02).

**Política de contraseñas y bloqueo.** Sin hallazgos.
- `PasswordPolicy`: mínimo 8, máximo 72 bytes (el límite de BCrypt), lista de claves comunes, no
  puede ser igual al nombre de usuario.
- Bloqueo: 5 intentos y 15 minutos, guardado en la base, así que reiniciar la app no lo levanta
  (`UsuarioService:62-63`).
- Hash con BCrypt, con re-hash si el costo es viejo (`actualizarHashSiEsViejo`).
- El admin inicial no tiene contraseña conocida (`schema.sql:614-641`).
- Una contraseña reseteada obliga a cambiarla antes de entrar (`LoginFrame.entrar`).
- Nota menor: `cambiarPasswordPropia` no limita los intentos con la contraseña actual. Solo sirve
  desde una sesión ya abierta de ese usuario, así que no se reporta.

**Auditoría de acciones sensibles.** Cubre todas las escrituras de los services.
- `auditados.py` encontró 0 métodos públicos que escriben sin auditar.
- Se revisaron a mano registrarIngreso y registrarEgreso (`registrarMovimientoInterno`),
  registrarPago, anularPago, cancelarCompra, registrarCompra, registrarPagoDeuda, abrirCaja, cierre,
  ajuste masivo y reset de contraseña.
- Las excepciones son F3-02 (exportar) y F3-03 (backup). Que falle en silencio es F3-01.

**Archivos sensibles generados por la app.** Sin hallazgos.
- El backup, su carpeta y el archivo de credenciales del `.bat` se escriben con permisos solo para
  el dueño (`ArchivosPrivados`; 600/700 en Linux, ACL en Windows).
- El camino de Windows **no se pudo probar acá**, como dice el propio Javadoc (`:28-30`).

**Mensajes de error de conexión.** Sin hallazgos: `MensajesDeError.SIN_CONEXION` (`:16-18`) es
claro, en castellano y no técnico. Lo técnico es el resto de los errores (F3-04).

---

## Sospechas

| ID | Sospecha | Verificación |
|---|---|---|
| S3-01 | `kiosmar_app` en la PC de Sofia tiene la contraseña por defecto `CAMBIAR_ESTA_PASSWORD` (F3-07). | En una consola de WAMP: `mysql -u kiosmar_app -pCAMBIAR_ESTA_PASSWORD -e "select 1"`. Si entra, hay que cambiarla (`ALTER USER`) y actualizar el `.env`. Si da "Access denied", se descarta. |
| S3-02 | El `.env` (con la contraseña de la base, en texto plano) lo puede leer otra cuenta de Windows de la misma PC. La app no le restringe permisos porque lo crea la persona. | En una consola: `icacls %USERPROFILE%\.kiosco-sistema\.env`. Si aparece `BUILTIN\Users` o `Everyone` con lectura, restringirlo. |
| S3-03 | Las ACL de Windows de `ArchivosPrivados` no se aplican como dice el Javadoc. | `icacls` sobre un backup generado: solo deben figurar el dueño y `SYSTEM`. |

## Lo que no se pudo verificar

- **Comportamiento en Windows:** ACL, permisos del perfil y `mysqldump` de WAMP. Este entorno es
  Linux.
- **Credenciales de la base real** (S3-01).

## Resumen de la fase

| ID | Severidad | Confianza | Alcance | Qué |
|---|---|---|---|---|
| F3-01 | MEDIA | CONFIRMADO | MEDIA | La auditoría va después del commit y si falla solo queda en el log (decisión pendiente) |
| F3-02 | MEDIA | CONFIRMADO | MEDIA | Exportar: permiso en la UI y sin auditoría (salvo stock) |
| F3-04 | MEDIA | CONFIRMADO/PROBABLE | MEDIA | Errores técnicos (Hibernate/driver) mostrados al usuario |
| F3-07 | MEDIA | CONFIRMADO (mecanismo) | SIMPLE | Contraseña por defecto de `kiosmar_app` sin ningún freno |
| F3-03 | BAJA | CONFIRMADO | SIMPLE | Respaldos sin auditoría |
| F3-05 | BAJA | CONFIRMADO | SIMPLE | El log de venta fallida incluye el total |
| F3-06 | BAJA | CONFIRMADO | SIMPLE | README: `System.err` en las 3 herramientas |
| F3-08 | BAJA | CONFIRMADO | SIMPLE | "Cuenta bloqueada" revela que el usuario existe (no conviene tocar) |

**Totales:** 4 MEDIA y 4 BAJA. No hay CRÍTICA ni ALTA. Quedan 3 sospechas que se verifican en la PC
de Sofia.

---

## Estado después de la tanda 269

| ID | Estado |
|---|---|
| F3-07 | **Corregido (tanda 269).** `HibernateUtil.exigirPasswordPropia`: si `db.password` del `.env` es `COMPLETAR` o `CAMBIAR_ESTA_PASSWORD`, la app no se conecta y el login muestra "La contraseña de la base de datos sigue siendo la de ejemplo (…). Elegí una contraseña propia, cambiala en MySQL y en <ruta del .env>". Test `HibernateUtilPasswordTest` (2) y captura del login real con el `.env` de prueba. El script de la migración no se tocó: sigue trayendo el texto de ejemplo, que ahora es inofensivo porque la app no arranca con él. |

**Hallazgo nuevo encontrado al probar F3-07 (F3-09, MEDIA, CONFIRMADO, corregido en la misma tanda):**
- **Problema:** con MySQL apagado (WampServer sin iniciar) o sin el archivo `.env`, al abrir la app no aparecía nada.
- **Causa:** `LoginFrame` lee el nombre del negocio con `ConfiguracionService.getString`, que solo atrapaba `SQLException`. La falla al crear la conexión es una `RuntimeException` (`ServiceException` de Hibernate, o `IllegalStateException`), salía de la construcción de la ventana y el hilo de Swing la descartaba.
- **Evidencia:** `Exception in thread "AWT-EventQueue-0" org.hibernate.service.spi.ServiceException: Unable to create requested service [...JdbcEnvironment]` con MariaDB detenido; con el `.env` renombrado, `IllegalStateException: …/.env no existe`. En los dos casos la captura de pantalla quedaba vacía.
- **Corrección:** `getString` también atrapa `RuntimeException` y devuelve el valor por defecto, como ya prometía su Javadoc ("nunca lanza excepción"). La ventana abre con "KiosMar", y al apretar INGRESAR se ve el motivo: "Se perdió la conexión… Revisá que MySQL esté iniciado (WampServer en verde)", "…/.env no existe. Copiá .env.example…" o el aviso de la contraseña de ejemplo. Verificado con capturas de los tres casos.

## Estado después de la tanda 270

| ID | Estado |
|---|---|
| F3-04 | **Corregido en los tres lugares del hallazgo (tanda 270).** `MensajesDeError.fallaTecnica(accion)` arma "No se pudo X.\n\nEl detalle quedó en el registro del sistema." y lo usan `UiErrores.operacion` y `carga`, `LoginFrame` ("No se pudo ingresar.") y `VentaPresenter` (búsquedas, cuenta del cliente, alta de cliente y COBRAR). El texto de la excepción va solo al log; las búsquedas del POS, que antes no lo registraban, ahora sí. De paso, en el alta de cliente desde el POS una regla (DNI repetido) se ve tal cual, sin el "No se pudo guardar el cliente:" delante. Tests: `VentaPresenterReglasTest` (+2) y el de `VentaPresenterSinConexionTest` actualizado; con el código anterior fallan mostrando `Error crítico: could not execute statement: Duplicate entry…`. Captura real de `UiErrores` con el `DataException` de la evidencia: muestra solo "No se pudo guardar el cliente. El detalle quedó en el registro del sistema." y el log tiene el texto completo. **Quedan 3 lugares** que no estaban en el hallazgo y se encontraron al revisarlo (`grep -rn "getMessage()" src/main/java/com/kiosco/ui`): `BloqueoInactividad.java:201`, `AperturaCajaDialog.java:206` y `CambiarPasswordDialog.java:164`. Van en la tanda siguiente por el tope de 5 archivos. Los mensajes de backup (`BackupException`) y el aviso de `ReportesFrame` son textos pensados para el usuario y se dejan. |

## Estado después de la tanda 271

| ID | Estado |
|---|---|
| F3-04 | **Completo.** Los 3 lugares que quedaban muestran ahora `MensajesDeError.fallaBreve`: "No se pudo X." y en la línea siguiente qué revisar ("Revisá que MySQL esté iniciado (WampServer en verde)." si es de conexión, o "El detalle quedó en el registro del sistema."). El detalle va al log, que estas 3 pantallas antes no escribían. Los lugares son `BloqueoInactividad.verificar` (además, la cuenta bloqueada se sigue mostrando con su motivo), `AperturaCajaDialog` y `CambiarPasswordDialog` (una `IllegalStateException` se ve tal cual). `UiErrores.paraEtiqueta` muestra el texto en dos líneas dentro de la etiqueta. **Captura de la apertura de caja** con MariaDB detenido después de conectar, como pasa en la app real: el mensaje anterior ("Error al verificar estado de caja: Error en findTurnoActivo: org.hibernate…") ensanchaba la etiqueta y aplastaba los campos; ahora entra en dos líneas y los campos quedan normales. Tests: `BloqueoInactividadTest` (+2); con el código anterior fallan mostrando el texto de la base. El cambio de contraseña no se capturó; usa la misma etiqueta de dos líneas. |

**Lo que se descartó:** con MariaDB detenido **antes** de cualquier conexión, `BaseDeDatos.leer` deja salir la falla como `RuntimeException`, porque pide el EntityManager fuera del `try`. En la app real esto no pasa: el login es siempre la primera conexión, y desde la tanda 269 lo maneja. Después del login, una caída llega como `SQLException` (verificado). No se tocó `BaseDeDatos`, que usan todos los DAO.

## Estado después de la tanda 272

| ID | Estado |
|---|---|
| F3-02 | **Corregido (tanda 272), por decisión de Sofia: "se registra TODO lo que hace en el sistema".** `ReporteService.exportar(usuario, accion, detalle, destino, contenido)` exige `REPORTES_EXPORTAR`, escribe el archivo (CSV con `CsvUtil`, UTF-8 con BOM; TXT en UTF-8) y audita "<reporte> \| N fila(s) \| Archivo: <nombre>". Lo usan las 4 exportaciones: Reportes (CSV), Exportación (CSV) y Stock (CSV y TXT). Las pantallas preguntan el permiso antes del selector de archivo con `exigirExportar`, y el service lo vuelve a exigir. **Nuevo:** `ReporteService.registrarImpresion` deja constancia de cada impresión de un reporte (acción `IMPRIMIR_REPORTE`), sin pedir un permiso nuevo. Stock antes no exigía el permiso de exportar. Hoy no cambia nada para ningún rol, porque Reportes solo lo ven Administrador y Encargado, y los dos lo tienen. Las exportaciones de stock se registran ahora con tabla `reportes` (antes `reporte_stock`). Tests en `ReporteYBackupServiceTest` (+3): con permiso escribe y audita, sin permiso no escribe ni audita, y la impresión se audita. Verificado contra MariaDB (`kiosco_demo`): archivo de 11 bytes (BOM + contenido) y las dos filas `EXPORTAR_REPORTE_CSV` e `IMPRIMIR_REPORTE`; las filas de prueba se borraron. No se hizo una captura del botón Exportar, porque el selector de archivos no se puede manejar con el robot. |

## Estado después de la tanda 273

| ID | Estado |
|---|---|
| F3-01 | **Corregido en 4 de las 5 acciones (tanda 273), con la opción A elegida por Sofia.** `AuditoriaDAO.insert(em, …)` persiste en la transacción de quien llama, y `AuditoriaService.registrarEnLaTransaccion` (y `registrarAnulacionVenta(em, …)`) la usan antes del commit de: anulación (`VentaService.anularVenta`), devolución (`devolverItem`), cierre de caja (`CajaService.cerrarCaja`) e ingresos y retiros manuales (`registrarMovimientoInterno`). **Cambio de comportamiento, a propósito:** si la auditoría no se puede escribir, la operación se deshace y el usuario ve "No se pudo…". Antes la operación quedaba sin rastro en Logs. El resto de las acciones sigue con `registrarAccion`, que escribe después y no frena. Test nuevo `AuditoriaEnLaTransaccionTest` (4): una restricción CHECK en H2 hace fallar la auditoría de esa acción, y se verifica que la venta no se anuló, no se devolvió nada, la caja sigue abierta y el retiro no salió. **Con el código anterior fallan los 4.** Verificado contra MariaDB (`kiosco_demo`): un ingreso y un retiro de $1 dejan movimiento y auditoría con la misma hora (filas de prueba borradas). Falta el ajuste masivo de precios: necesita cambiar `ProductoDAO.aplicarPrecios` y va en la tanda 274 por el tope de 5 archivos. |

## Estado después de la tanda 274

| ID | Estado |
|---|---|
| F3-01 | **Completo (tanda 274).** El ajuste masivo de precios aplica los precios (`ProductoDAO.aplicarPrecios(nuevos, em)`, ahora en la transacción de quien llama) y escribe la auditoría con los precios anteriores (`registrarEnLaTransaccion` con `valoresAnteriores`) en una sola transacción. Si la auditoría falla, ningún precio cambia. Test `ProductoServiceAjustePreciosTest.siLaAuditoriaFalla_ningunPrecioCambia`, que con el código anterior falla. Verificado contra MariaDB con un ajuste de 0 % sobre los 44 productos activos: la suma de precios no cambió (91.210,00) y la fila `UPDATE_MASIVO` quedó con la lista `id:precio` (fila de prueba borrada). |
