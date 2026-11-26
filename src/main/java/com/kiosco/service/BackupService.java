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
import com.kiosco.model.Usuario;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// HACE la copia de seguridad (backup) de toda la base, con mysqldump.
// Ejemplo: ejecutarBackup(carpeta, admin) → crea "kiosco_ventas_2026-11-23_183000.sql".
//
// ¿Para qué? Si se rompe la PC o la base, no se pierden ventas, stock ni fiados: ese archivo
// .sql tiene todo y se puede volver a cargar en MySQL.
// mysqldump es el programa de MySQL que pasa la base entera a un archivo .sql.
//
// Mapa del archivo:
// - ejecutarBackup: hace el backup ahora (con el botón).
// - generarScriptTareaProgramada: arma un .bat para que Windows lo haga solo todos los días.
// - crearCarpetaPrivada / borrarBackupsViejos: la carpeta, y guardar solo los últimos 30.
// - leerConexion / opcionesCliente: los datos para conectarse (los mismos del .env).
//
// Reglas: todo pide el permiso CONFIGURACION_SISTEMA, y los archivos quedan para que solo
// los abra su dueño (tienen DNI y teléfonos de clientes).
// En Windows, mysqldump a veces no se encuentra solo: por eso su ruta se puede configurar.
//
// Quién lo usa:
//   - pantallas: ConfiguracionFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - exigirPermiso(usuario, PERMISO, "mensaje"): si el usuario no tiene ese permiso, corta con el mensaje (va al principio de cada operación).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// - ProcessBuilder: ejecutar otro programa desde Java (acá, mysqldump).
// ═══════════════════════════════════════════════════════════════════════════════
public class BackupService {

    // La fecha y hora en el nombre del archivo. Ejemplo: "2026-11-23_183000" (así quedan ordenados).
    private static final DateTimeFormatter FORMATO_ARCHIVO =
        DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss");

    // Cuántos backups se guardan: 30 (un mes). Los más viejos se borran, para no llenar el disco.
    private static final int RETENCION = 30;

    // Para leer la ruta de mysqldump guardada en Configuración.
    private final ConfiguracionService configuracionService;
    // Para revisar el permiso.
    private final UsuarioService usuarioService;

    // Crea el service con sus ayudantes.
    public BackupService() {
        this.configuracionService = new ConfiguracionService();
        this.usuarioService = new UsuarioService();
    }

    // Si el usuario no tiene CONFIGURACION_SISTEMA, corta con un error (nadie hace un backup sin permiso).
    private void exigirConfiguracionSistema(Usuario usuario) {
        usuarioService.exigirPermiso(usuario, Permisos.CONFIGURACION_SISTEMA,
            "No tiene permiso para hacer backups ni configurar el sistema.");
    }

    // Hace el backup ahora y devuelve el archivo creado.
    // Ejemplo: ejecutarBackup(C:/Respaldos, "mysqldump", admin) → C:/Respaldos/kiosco_ventas_2026-11-23_183000.sql
    // 1) Permiso y carpeta (se crea si no existe; tiene que poder escribirse).
    // 2) Datos de conexión y nombre del archivo (con fecha y hora, así no se pisan).
    // 3) La contraseña va en un archivo temporal privado, que se borra al terminar. No va en el
    //    comando porque se vería en la lista de programas abiertos.
    // 4) Corre mysqldump (ver correrMysqldump).
    // Solo lee la base, no la cambia. Si algo falla, lanza BackupException con un mensaje claro.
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

        // 3) La contraseña, en un archivo temporal privado.
        File opciones;
        try {
            opciones = File.createTempFile("kiosco_backup_", ".cnf");
            com.kiosco.infra.ArchivosPrivados.escribir(opciones.toPath(), opcionesCliente(conexion.password));
        } catch (IOException e) {
            throw new BackupException("No se pudo preparar el respaldo: " + e.getMessage(), e);
        }
        // 4) Correr mysqldump; al final se borra el archivo temporal.
        try {
            return correrMysqldump(rutaMysqldump, opciones, conexion, destino, carpetaDestino);
        } finally {
            opciones.delete();
        }
    }

    // Corre mysqldump y revisa que el backup haya salido bien.
    // 1) Arma el comando: cada dato va separado (sin pasar por la consola de Windows), así una
    //    ruta rara no puede meter otros comandos. --single-transaction copia sin trabar las ventas;
    //    --routines y --triggers copian también lo que no son tablas.
    // 2) Lo arranca. Si no encuentra mysqldump, explica cómo configurar la ruta.
    // 3) Espera que termine. Si salió con error o el archivo quedó vacío, lo borra y avisa
    //    (un backup vacío daría una falsa tranquilidad).
    // 4) Deja el archivo privado y borra los backups que pasan de 30.
    private File correrMysqldump(String rutaMysqldump, File opciones, ConexionInfo conexion,
                                 File destino, File carpetaDestino) throws BackupException {
        // 1) El comando.
        ProcessBuilder comando = new ProcessBuilder(
            rutaMysqldump,
            "--defaults-extra-file=" + opciones.getAbsolutePath(), // la contraseña; va primero
            "--host=" + conexion.host,
            "--port=" + conexion.puerto,
            "--user=" + conexion.usuario,
            "--single-transaction", // consistente sin bloquear las tablas mientras alguien vende
            "--routines",
            "--triggers",
            conexion.baseDatos
        );
        comando.redirectOutput(destino);      // el volcado SQL va directo al archivo
        comando.redirectErrorStream(false);   // los errores se leen aparte para poder mostrarlos

        // 2) Arrancar.
        Process proceso;
        try {
            proceso = comando.start();
        } catch (IOException e) {
            // No se encontró mysqldump: se borra el .sql vacío (parecería un backup) y se explica.
            destino.delete();
            throw new BackupException(
                "No se encontró mysqldump en \"" + rutaMysqldump + "\". " +
                "Verificá que MySQL esté instalado y, si hace falta, configurá la ruta completa " +
                "al ejecutable (por ejemplo, en Windows: " +
                "C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqldump.exe).", e);
        }

        // 3) Esperar y revisar: código 0 = salió bien.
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
            destino.delete();
            throw new BackupException("mysqldump no escribió ningún dato — el backup habría quedado vacío.");
        }

        // 4) Privado (tiene DNI y teléfonos de clientes) y solo los últimos 30.
        com.kiosco.infra.ArchivosPrivados.restringir(destino.toPath());
        borrarBackupsViejos(carpetaDestino);
        return destino;
    }

    // Lo mismo, pero usando la ruta de mysqldump guardada en Configuración (o "mysqldump" si no hay).
    // Así la pantalla no necesita saberla.
    public File ejecutarBackup(File carpetaDestino, Usuario usuario) throws BackupException {
        exigirConfiguracionSistema(usuario);
        String ruta = configuracionService.getString(CLAVE_RUTA_MYSQLDUMP, "mysqldump");
        return ejecutarBackup(carpetaDestino, ruta, usuario);
    }

    // Arma un archivo .bat que hace el backup, para que el Programador de Tareas de Windows lo
    // corra solo todos los días (un botón no sirve si alguien se olvida de apretarlo).
    // Crea dos archivos en la carpeta: backup_diario.bat (el programa) y backup_credenciales.cnf
    // (la contraseña). Este .bat no borra backups viejos.
    // 1) Permiso, ruta segura, carpeta y datos de conexión.
    // 2) El archivo de la contraseña, privado desde que se crea.
    // 3) El .bat. La contraseña NO va adentro: cualquiera que lo abra con el Bloc de notas la vería.
    public File generarScriptTareaProgramada(File carpetaDestino, String rutaMysqldump, Usuario usuario) throws BackupException {
        // 1) Permiso, ruta, carpeta y conexión.
        exigirConfiguracionSistema(usuario);
        validarRutaParaBat(rutaMysqldump);
        crearCarpetaPrivada(carpetaDestino);
        ConexionInfo conexion = leerConexion();

        // 2) El archivo de la contraseña (en el formato de MySQL, sección [client]).
        File credenciales = new File(carpetaDestino, "backup_credenciales.cnf");
        String contenidoCredenciales = opcionesCliente(conexion.password);
        try {
            com.kiosco.infra.ArchivosPrivados.escribir(credenciales.toPath(), contenidoCredenciales);
        } catch (IOException e) {
            throw new BackupException("No se pudo escribir el archivo de credenciales: " + e.getMessage(), e);
        }

        // 3) El .bat. %FECHA% y %HORA% las completa Windows cuando corre; %%a son variables
        //    del comando "for" de Windows.
        File script = new File(carpetaDestino, "backup_diario.bat");

        String contenido =
            "@echo off\r\n" +
            "REM Backup diario de KiosMar — generado por el sistema, no editar a mano.\r\n" +
            "REM Para que corra solo, registrar este archivo en el Programador de Tareas\r\n" +
            "REM de Windows (una vez, no hace falta repetirlo cada dia).\r\n" +
            "REM La contraseña NO esta en este archivo: esta en backup_credenciales.cnf,\r\n" +
            "REM al lado. No borrar ese archivo ni moverlo a otro lado sin este .bat.\r\n" +
            "\r\n" +
            // Arma FECHA (año-mes-día) y HORA con los comandos date y time de Windows.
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

    // Crea la carpeta de backups si no existe, y la deja privada.
    // Si ya existía, no se toca: puede ser una carpeta que el dueño usa para otras cosas.
    private void crearCarpetaPrivada(File carpeta) throws BackupException {
        if (carpeta.exists()) return;
        if (!carpeta.mkdirs()) {
            throw new BackupException("No se pudo crear la carpeta de backups: " + carpeta.getAbsolutePath());
        }
        com.kiosco.infra.ArchivosPrivados.restringir(carpeta.toPath());
    }

    // El nombre de la opción de Configuración con la carpeta de los backups.
    public static final String CLAVE_CARPETA_BACKUP = "backup_carpeta_destino";
    // El nombre de la opción de Configuración con la ruta de mysqldump.
    public static final String CLAVE_RUTA_MYSQLDUMP  = "backup_ruta_mysqldump";

    // Si hay más de 30 backups en la carpeta, borra los más viejos y deja los 30 más nuevos.
    // Solo mira los archivos "kiosco_ventas_....sql": nunca toca otros archivos de la carpeta.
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

    // Para sacar de la dirección de la base el servidor, el puerto y el nombre.
    // Ejemplo: "jdbc:mysql://localhost:3306/kiosco_ventas" → localhost, 3306, kiosco_ventas.
    private static final Pattern URL_PATTERN = Pattern.compile(
        "jdbc:mysql://([^:/]+):(\\d+)/([^?]+)");

    // La ruta de mysqldump se escribe dentro del .bat entre comillas. Si trajera una comilla o un
    // salto de línea, alguien podría meter otros comandos que Windows correría todos los días sin
    // que nadie los vea. Por eso esas rutas se rechazan.
    private void validarRutaParaBat(String rutaMysqldump) throws BackupException {
        if (rutaMysqldump != null && (rutaMysqldump.contains("\"")
                || rutaMysqldump.contains("\r") || rutaMysqldump.contains("\n"))) {
            throw new BackupException(
                "La ruta a mysqldump configurada contiene caracteres no permitidos " +
                "(comillas o saltos de línea). Corregila en Configuración antes de generar el script.");
        }
    }

    // Los datos para conectarse: los mismos que usa el programa (el .env). Así el backup nunca
    // apunta a otra base.
    // 1) Los lee. 2) Saca servidor, puerto y base de la dirección. 3) Usuario (si no hay, "root") y contraseña.
    private ConexionInfo leerConexion() throws BackupException {
        // 1) Leer.
        Properties props;
        try {
            props = com.kiosco.infra.HibernateUtil.propiedadesConexion();
        } catch (RuntimeException e) {
            throw new BackupException("No se pudieron leer los datos de conexión: " + e.getMessage(), e);
        }

        // 2) Servidor, puerto y base.
        String url = props.getProperty("db.url", "");
        Matcher coincidencia = URL_PATTERN.matcher(url);
        if (!coincidencia.find()) {
            throw new BackupException(
                "No se pudo interpretar db.url para el backup: \"" + url + "\"");
        }

        // 3) Armar los datos.
        ConexionInfo conexion = new ConexionInfo();
        conexion.host = coincidencia.group(1);
        conexion.puerto = coincidencia.group(2);
        conexion.baseDatos = coincidencia.group(3);
        conexion.usuario = props.getProperty("db.username", "root");
        conexion.password = props.getProperty("db.password", "");
        return conexion;
    }

    // El texto del archivo de la contraseña para MySQL.
    // Ejemplo: opcionesCliente("mi#clave") → [client] password="mi#clave"
    // Va entre comillas porque en estos archivos # empieza un comentario y cortaría la contraseña.
    static String opcionesCliente(String password) {
        String passwordEscapada = password == null ? "" : password.replace("\\", "\\\\").replace("\"", "\\\"");
        return "[client]\r\npassword=\"" + passwordEscapada + "\"\r\n";
    }

    // Los datos de conexión que necesita mysqldump.
    private static class ConexionInfo {
        String host, puerto, baseDatos, usuario, password;
    }

    // Un error del backup, con un mensaje listo para mostrar. Ejemplo: "No se encontró mysqldump en ...".
    public static class BackupException extends Exception {
        public BackupException(String mensaje) { super(mensaje); }
        public BackupException(String mensaje, Throwable causa) { super(mensaje, causa); }
    }
}
