package com.kiosco.service;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Usuario;

/**
 * Copia de seguridad (backup) de la base completa mediante mysqldump, la herramienta
 * estándar de MySQL que vuelca la base a un archivo .sql. Para el volumen de datos de
 * un kiosco no hace falta nada más elaborado (replicación, snapshots de disco).
 * <p>
 * Qué resuelve: si se rompe la PC o se corrompe la base, el kiosco no pierde ventas,
 * stock ni cuentas corrientes, porque queda un archivo .sql con todo el contenido que
 * se puede volver a cargar en MySQL.
 * <p>
 * Cómo funciona:
 * <ul>
 *   <li>{@link #ejecutarBackup(File, String, Usuario)} lanza mysqldump como proceso externo,
 *       guarda la salida en un archivo con fecha y hora, y borra los backups más viejos.</li>
 *   <li>{@link #generarScriptTareaProgramada(File, String, Usuario)} arma un .bat para que el
 *       Programador de Tareas de Windows haga el mismo backup todos los días sin intervención.</li>
 *   <li>Los datos de conexión (host, puerto, base, usuario y contraseña) son los mismos con
 *       los que se conecta la aplicación ({@code ~/.kiosco-sistema/.env}).</li>
 * </ul>
 * Reglas: toda operación exige el permiso {@code CONFIGURACION_SISTEMA} (se valida con
 * {@code UsuarioService}) y los archivos generados quedan legibles solo para su dueño, porque
 * contienen datos personales de clientes. {@code ConfiguracionService} aporta la ruta guardada
 * del ejecutable mysqldump.
 * <p>
 * Requiere que mysqldump esté instalado y accesible. Viene con cualquier instalación
 * de MySQL Server, pero en Windows a veces no queda en el PATH si se instaló solo el
 * servidor sin las herramientas de línea de comandos. Por eso el ejecutable es
 * configurable (ver rutaMysqldump).
 */
public class BackupService {

    /** Formato de fecha y hora que se incluye en el nombre del archivo de backup (ordena cronológicamente). */
    private static final DateTimeFormatter FORMATO_ARCHIVO =
        DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss");

    /** Cuántos backups se conservan en la carpeta destino antes de borrar los más viejos.
     *  Mismo número que maxHistory en logback.xml: para un kiosco alcanza con un mes
     *  hacia atrás y se evita llenar el disco. */
    private static final int RETENCION = 30;

    /** Lee la ruta de mysqldump guardada en la tabla de configuración. */
    private final ConfiguracionService configuracionService;
    /** Se usa solo para consultar si el usuario tiene el permiso requerido. */
    private final UsuarioService usuarioService;

    public BackupService() {
        this.configuracionService = new ConfiguracionService();
        this.usuarioService = new UsuarioService();
    }

    /**
     * Corta la operación si el usuario no tiene el permiso {@code CONFIGURACION_SISTEMA}.
     * El chequeo está en el service (y no solo en la pantalla) para que ningún otro camino
     * de código pueda hacer un backup sin autorización.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso
     */
    private void exigirConfiguracionSistema(Usuario usuario) {
        if (!usuarioService.hasPermission(usuario, Permisos.CONFIGURACION_SISTEMA)) {
            throw new SinPermisoException(Permisos.CONFIGURACION_SISTEMA,
                "No tiene permiso para hacer backups ni configurar el sistema.");
        }
    }

    /**
     * Corre mysqldump y escribe el volcado en carpetaDestino, con nombre
     * kiosco_ventas_2026-09-16_143022.sql. Borra los backups más viejos que
     * excedan la retención en esa misma carpeta.
     * <p>
     * Pasos: 1) verifica el permiso, 2) prepara la carpeta, 3) lee los datos de conexión
     * (los del {@code .env}), 4) lanza mysqldump con la salida redirigida al archivo,
     * 5) espera a que termine y revisa el resultado, 6) restringe el archivo a su dueño y
     * aplica la retención. No modifica la base: solo la lee.
     *
     * @param carpetaDestino carpeta donde guardar el .sql (se crea si no existe)
     * @param rutaMysqldump  ruta al ejecutable, o "mysqldump" a secas si está en el PATH
     * @param usuario        quien pide el backup; debe tener {@code CONFIGURACION_SISTEMA}
     * @return el archivo de backup creado
     * @throws BackupException si mysqldump no se encuentra, falla, o la carpeta no es escribible
     * @throws SinPermisoException si el usuario no tiene permiso
     */
    public File ejecutarBackup(File carpetaDestino, String rutaMysqldump, Usuario usuario) throws BackupException {
        // 1) Permiso y carpeta de destino.
        exigirConfiguracionSistema(usuario);
        crearCarpetaPrivada(carpetaDestino);
        if (!carpetaDestino.canWrite()) {
            throw new BackupException(
                "No hay permiso de escritura en: " + carpetaDestino.getAbsolutePath());
        }

        // 2) Datos de conexión y nombre del archivo (con fecha y hora, así no se pisan backups).
        ConexionInfo conexion = leerConexion();
        String nombreArchivo = "kiosco_ventas_" + LocalDateTime.now().format(FORMATO_ARCHIVO) + ".sql";
        File destino = new File(carpetaDestino, nombreArchivo);

        // 3) Armado del comando. Cada argumento va separado (sin pasar por un shell), por eso
        //    una ruta rara no puede inyectar comandos. --routines y --triggers incluyen en el
        //    volcado los procedimientos y disparadores de la base, además de tablas y datos.
        // La contraseña va en un archivo de opciones temporal, legible solo por este usuario,
        // que se borra al terminar. No va como argumento (quedaría visible al listar los
        // procesos) ni por la variable MYSQL_PWD, que MySQL declaró obsoleta y puede sacar.
        File opciones;
        try {
            opciones = File.createTempFile("kiosco_backup_", ".cnf");
            com.kiosco.infra.ArchivosPrivados.escribir(opciones.toPath(), opcionesCliente(conexion.password));
        } catch (IOException e) {
            throw new BackupException("No se pudo preparar el respaldo: " + e.getMessage(), e);
        }
        try {
            return correrMysqldump(rutaMysqldump, opciones, conexion, destino, carpetaDestino);
        } finally {
            opciones.delete();
        }
    }

    /** Lanza mysqldump con el archivo de opciones ya escrito y valida el resultado. */
    private File correrMysqldump(String rutaMysqldump, File opciones, ConexionInfo conexion,
                                 File destino, File carpetaDestino) throws BackupException {
        ProcessBuilder pb = new ProcessBuilder(
            rutaMysqldump,
            "--defaults-extra-file=" + opciones.getAbsolutePath(), // tiene que ir primero
            "--host=" + conexion.host,
            "--port=" + conexion.puerto,
            "--user=" + conexion.usuario,
            "--single-transaction", // consistente sin bloquear las tablas mientras alguien vende
            "--routines",
            "--triggers",
            conexion.baseDatos
        );
        pb.redirectOutput(destino);      // el volcado SQL va directo al archivo
        pb.redirectErrorStream(false);   // los errores se leen aparte para poder mostrarlos

        // 4) Ejecución. Si el ejecutable no existe, start() falla y se explica cómo configurarlo.
        Process proceso;
        try {
            proceso = pb.start();
        } catch (IOException e) {
            // Java crea el archivo de salida antes de lanzar el programa: si no arrancó, queda
            // un .sql vacío que parecería un respaldo. Se borra.
            destino.delete();
            throw new BackupException(
                "No se encontró mysqldump en \"" + rutaMysqldump + "\". " +
                "Verificá que MySQL esté instalado y, si hace falta, configurá la ruta completa " +
                "al ejecutable (por ejemplo, en Windows: " +
                "C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqldump.exe).", e);
        }

        // 5) Espera y verificación. Se lee el canal de errores completo y recién después se
        //    espera el fin del proceso; código 0 significa éxito.
        String errorSalida;
        int codigoSalida;
        try {
            errorSalida = new String(proceso.getErrorStream().readAllBytes());
            codigoSalida = proceso.waitFor();
        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
            destino.delete(); // tampoco se deja un respaldo a medias
            throw new BackupException("El backup se interrumpió antes de terminar.", e);
        }

        if (codigoSalida != 0) {
            destino.delete(); // no dejar un .sql parcial/corrupto
            throw new BackupException(
                "mysqldump terminó con error (código " + codigoSalida + "): " + errorSalida.trim());
        }
        if (destino.length() == 0) {
            // Un archivo vacío daría una falsa sensación de seguridad: se rechaza.
            destino.delete();
            throw new BackupException("mysqldump no escribió ningún dato — el backup habría quedado vacío.");
        }

        // 6) La copia lleva DNI, teléfonos y mails de clientes: solo para quien la generó.
        com.kiosco.infra.ArchivosPrivados.restringir(destino.toPath());
        borrarBackupsViejos(carpetaDestino);
        return destino;
    }

    /**
     * Variante que toma la ruta de mysqldump guardada en Configuración (o "mysqldump" si no
     * hay ninguna), para que la pantalla no tenga que conocerla. Hace el mismo backup que
     * {@link #ejecutarBackup(File, String, Usuario)}.
     *
     * @throws BackupException si el backup falla
     * @throws SinPermisoException si el usuario no tiene {@code CONFIGURACION_SISTEMA}
     */
    public File ejecutarBackup(File carpetaDestino, Usuario usuario) throws BackupException {
        exigirConfiguracionSistema(usuario);
        String ruta = configuracionService.getString(CLAVE_RUTA_MYSQLDUMP, "mysqldump");
        return ejecutarBackup(carpetaDestino, ruta, usuario);
    }

    /**
     * Genera un .bat que corre el mismo backup vía línea de comandos, para
     * registrar en el Programador de Tareas de Windows — un botón manual no
     * sirve de nada si depende de que alguien se acuerde de apretarlo todos
     * los días.
     * <p>
     * Genera dos archivos en la carpeta de destino: {@code backup_diario.bat} (el script) y
     * {@code backup_credenciales.cnf} (la contraseña). El nombre de cada backup que produzca
     * el script lleva la fecha y la hora del momento en que corre. A diferencia de
     * {@link #ejecutarBackup(File, String, Usuario)}, el script no aplica la retención de 30
     * copias: no borra backups viejos.
     * <p>
     * La contraseña NO va en el .bat, porque cualquiera que abriera el archivo (o que
     * este terminara copiado a un pendrive, un mail o un backup de backups) la vería
     * en texto plano. Va en un segundo archivo (.cnf, formato "options file" de MySQL)
     * al que el .bat apunta con --defaults-extra-file. Ese archivo queda con permisos
     * de lectura restringidos al dueño; no elimina el riesgo del todo (un administrador
     * con acceso a la carpeta igual puede leerlo), pero evita dejar la contraseña a la
     * vista en un archivo que se abre con el Bloc de notas.
     *
     * @param carpetaDestino carpeta donde quedan el .bat, el .cnf y los backups futuros
     * @param rutaMysqldump  ruta al ejecutable; se valida porque se copia como texto dentro del .bat
     * @param usuario        quien pide el script; debe tener {@code CONFIGURACION_SISTEMA}
     * @return el archivo .bat generado, en la propia carpeta de destino de los backups
     * @throws BackupException si la ruta tiene caracteres no permitidos o no se pueden escribir los archivos
     * @throws SinPermisoException si el usuario no tiene permiso
     */
    public File generarScriptTareaProgramada(File carpetaDestino, String rutaMysqldump, Usuario usuario) throws BackupException {
        exigirConfiguracionSistema(usuario);
        validarRutaParaBat(rutaMysqldump);
        crearCarpetaPrivada(carpetaDestino);
        ConexionInfo conexion = leerConexion();

        // 1) Archivo de credenciales en formato "options file" de MySQL (sección [client]).
        File credenciales = new File(carpetaDestino, "backup_credenciales.cnf");
        String contenidoCredenciales = opcionesCliente(conexion.password);
        try {
            // Se crea ya restringido (600 / ACL solo dueño), en vez de escribirlo y
            // restringirlo después: así no hay un lapso en que otros usuarios puedan leerlo.
            com.kiosco.infra.ArchivosPrivados.escribir(credenciales.toPath(), contenidoCredenciales);
        } catch (IOException e) {
            throw new BackupException("No se pudo escribir el archivo de credenciales: " + e.getMessage(), e);
        }

        // 2) Script .bat. En el texto del script, %%a y similares son variables de la
        //    herramienta "for" de Windows (el doble % es solo el escape para que Java no
        //    lo interprete); %FECHA% y %HORA% se completan cuando el script corre.
        File script = new File(carpetaDestino, "backup_diario.bat");

        String contenido =
            "@echo off\r\n" +
            "REM Backup diario de KiosMar — generado por el sistema, no editar a mano.\r\n" +
            "REM Para que corra solo, registrar este archivo en el Programador de Tareas\r\n" +
            "REM de Windows (una vez, no hace falta repetirlo cada dia).\r\n" +
            "REM La contraseña NO esta en este archivo: esta en backup_credenciales.cnf,\r\n" +
            "REM al lado. No borrar ese archivo ni moverlo a otro lado sin este .bat.\r\n" +
            "\r\n" +
            // Arma FECHA (año-mes-día) y HORA a partir de los comandos date y time de Windows.
            "for /f \"tokens=1-3 delims=/ \" %%a in ('date /t') do set FECHA=%%c-%%b-%%a\r\n" +
            "for /f \"tokens=1-2 delims=: \" %%a in ('time /t') do set HORA=%%a%%b\r\n" +
            "\r\n" +
            "\"" + rutaMysqldump + "\" --defaults-extra-file=\"" + credenciales.getAbsolutePath() + "\"" +
            " --host=" + conexion.host +
            " --port=" + conexion.puerto +
            " --user=" + conexion.usuario +
            " --single-transaction --routines --triggers " + conexion.baseDatos +
            " > \"" + carpetaDestino.getAbsolutePath() + "\\kiosco_ventas_%FECHA%_%HORA%.sql\"\r\n";

        try {
            java.nio.file.Files.writeString(script.toPath(), contenido);
        } catch (IOException e) {
            throw new BackupException("No se pudo escribir el script: " + e.getMessage(), e);
        }
        return script;
    }

    /**
     * Crea la carpeta de respaldos si no existe, y en ese caso la deja privada (solo el dueño). Una carpeta
     * que YA existía no se toca: puede ser una que el cliente eligió y comparte con otras cosas.
     */
    private void crearCarpetaPrivada(File carpeta) throws BackupException {
        // Si ya existe se respeta tal cual (ver Javadoc).
        if (carpeta.exists()) return;
        if (!carpeta.mkdirs()) {
            throw new BackupException("No se pudo crear la carpeta de backups: " + carpeta.getAbsolutePath());
        }
        com.kiosco.infra.ArchivosPrivados.restringir(carpeta.toPath());
    }

    /** Clave en la tabla de configuración donde se guarda la carpeta destino de los backups. */
    public static final String CLAVE_CARPETA_BACKUP = "backup_carpeta_destino";
    /** Clave en la tabla de configuración donde se guarda la ruta del ejecutable mysqldump. */
    public static final String CLAVE_RUTA_MYSQLDUMP  = "backup_ruta_mysqldump";

    /**
     * Aplica la retención: si en la carpeta hay más de {@code RETENCION} backups
     * (archivos que empiezan con "kiosco_ventas_" y terminan en ".sql"), borra los más
     * antiguos según su fecha de modificación y deja los {@code RETENCION} más recientes.
     * Solo toca archivos con ese patrón de nombre, nunca otros archivos de la carpeta.
     */
    private void borrarBackupsViejos(File carpeta) {
        File[] backups = carpeta.listFiles((dir, nombre) ->
            nombre.startsWith("kiosco_ventas_") && nombre.endsWith(".sql"));
        if (backups == null || backups.length <= RETENCION) return;

        Arrays.sort(backups, Comparator.comparingLong(File::lastModified));
        int aBorrar = backups.length - RETENCION;
        for (int i = 0; i < aBorrar; i++) {
            backups[i].delete();
        }
    }

    /** Descompone una URL JDBC como {@code jdbc:mysql://host:puerto/base?opciones} en host, puerto y base. */
    private static final Pattern URL_PATTERN = Pattern.compile(
        "jdbc:mysql://([^:/]+):(\\d+)/([^?]+)");

    /**
     * generarScriptTareaProgramada() escribe rutaMysqldump como texto literal dentro
     * de un .bat, entre comillas ("ruta"). Si el valor trajera una comilla o un salto
     * de línea, se podría "escapar" de esas comillas e inyectar comandos arbitrarios
     * en el script — que después ejecuta el Programador de Tareas de Windows, sin
     * que nadie lo revise antes. ejecutarBackup() no tiene este riesgo (usa
     * ProcessBuilder con argumentos separados, sin shell de por medio), pero acá sí
     * porque el valor termina siendo texto de un script.
     */
    private void validarRutaParaBat(String rutaMysqldump) throws BackupException {
        if (rutaMysqldump != null && (rutaMysqldump.contains("\"")
                || rutaMysqldump.contains("\r") || rutaMysqldump.contains("\n"))) {
            throw new BackupException(
                "La ruta a mysqldump configurada contiene caracteres no permitidos " +
                "(comillas o saltos de línea). Corregila en Configuración antes de generar el script.");
        }
    }

    /**
     * Toma los datos de conexión de la aplicación (los del {@code .env}, vía
     * {@code HibernateUtil.propiedadesConexion}) y extrae host, puerto, base, usuario y contraseña. Host, puerto y base salen de la URL {@code db.url};
     * si no hay usuario se asume "root" y si no hay contraseña queda vacía.
     *
     * @throws BackupException si no se pueden leer los datos o la URL no tiene el formato esperado
     */
    private ConexionInfo leerConexion() throws BackupException {
        // Las mismas credenciales con las que se conecta la aplicación (~/.kiosco-sistema/.env).
        // Antes se buscaba un db.properties dentro del programa que ya no existe (las
        // credenciales se mudaron al .env), y el respaldo fallaba siempre.
        Properties props;
        try {
            props = com.kiosco.infra.HibernateUtil.propiedadesConexion();
        } catch (RuntimeException e) {
            throw new BackupException("No se pudieron leer los datos de conexión: " + e.getMessage(), e);
        }

        String url = props.getProperty("db.url", "");
        Matcher m = URL_PATTERN.matcher(url);
        if (!m.find()) {
            throw new BackupException(
                "No se pudo interpretar db.url para el backup: \"" + url + "\"");
        }

        ConexionInfo c = new ConexionInfo();
        c.host = m.group(1);
        c.puerto = m.group(2);
        c.baseDatos = m.group(3);
        c.usuario = props.getProperty("db.username", "root");
        c.password = props.getProperty("db.password", "");
        return c;
    }

    /**
     * Contenido de un archivo de opciones de MySQL con la contraseña. Va entre comillas y con
     * {@code \} y {@code "} escapados: sin comillas, una contraseña con {@code #} o espacios
     * se cortaría (en estos archivos {@code #} empieza un comentario).
     */
    static String opcionesCliente(String password) {
        String p = password == null ? "" : password.replace("\\", "\\\\").replace("\"", "\\\"");
        return "[client]\r\npassword=\"" + p + "\"\r\n";
    }

    /** Datos de conexión a la base, tal como los necesita mysqldump. */
    private static class ConexionInfo {
        String host, puerto, baseDatos, usuario, password;
    }

    /** Falla de backup — mensaje ya pensado para mostrarse tal cual al usuario. */
    public static class BackupException extends Exception {
        public BackupException(String mensaje) { super(mensaje); }
        public BackupException(String mensaje, Throwable causa) { super(mensaje, causa); }
    }
}
