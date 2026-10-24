package com.kiosco.infra;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Archivos y carpetas que sólo debe poder leer quien los creó (credenciales del respaldo, copias de
 * la base con DNI y teléfonos de clientes). Sin esto, otro usuario de la misma PC podría abrir un
 * respaldo y llevarse datos personales de los clientes.
 *
 * <ul>
 *   <li>Linux/Mac: permisos 600 (lectura y escritura sólo para el dueño) en archivos y 700 en carpetas.</li>
 *   <li>Windows: ACL (lista de control de acceso: quién puede hacer qué con el archivo) con permiso
 *       sólo para el dueño y para la cuenta SYSTEM, así una tarea programada que corra como SYSTEM
 *       sigue funcionando. Este camino no pudo probarse en Linux: conviene verificarlo en la PC del
 *       cliente.</li>
 * </ul>
 *
 * Todo es "mejor esfuerzo": si el sistema de archivos no lo permite, el archivo queda como estaba y
 * se devuelve false; el respaldo nunca se interrumpe por esto.
 *
 * Lo usa {@code BackupService}: {@link #escribir} para el archivo de credenciales y
 * {@link #restringir} para el respaldo generado y su carpeta.
 */
public final class ArchivosPrivados {

    private ArchivosPrivados() {}

    /**
     * Crea el archivo ya restringido y recién después escribe el texto (UTF-8). El orden importa:
     * si se escribiera primero y se restringiera después, habría un instante en que el contenido
     * (por ejemplo una contraseña) sería legible por otros usuarios.
     *
     * Pasos: 1) borra el archivo si existía, para no heredar permisos viejos; 2) lo crea ya con
     * permisos {@code rw-------} si el sistema es POSIX (Linux/Mac), o lo crea y le aplica la ACL
     * si no lo es; 3) escribe el contenido.
     *
     * @throws IOException si no se puede borrar, crear o escribir el archivo
     */
    public static void escribir(Path archivo, String contenido) throws IOException {
        Files.deleteIfExists(archivo);
        try {
            if (Files.getFileStore(archivo.toAbsolutePath().getParent()).supportsFileAttributeView("posix")) {
                FileAttribute<Set<PosixFilePermission>> rw = PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rw-------"));
                Files.createFile(archivo, rw);
            } else {
                Files.createFile(archivo);
                restringir(archivo);
            }
        } catch (UnsupportedOperationException e) {
            Files.createFile(archivo);
            restringir(archivo);
        }
        Files.write(archivo, contenido.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Deja un archivo o carpeta ya existente accesible sólo para el dueño (y SYSTEM en Windows).
     * Si el sistema de archivos es POSIX usa permisos 600 (archivo) o 700 (carpeta); si no, arma
     * una ACL con el dueño y, si existe esa cuenta, SYSTEM. En las carpetas la ACL se hereda a lo
     * que se cree adentro.
     *
     * @return {@code true} si se aplicó la restricción; {@code false} si el sistema no lo
     *         soporta o falló (nunca lanza excepción: es un refuerzo, no una condición)
     */
    public static boolean restringir(Path ruta) {
        try {
            boolean esCarpeta = Files.isDirectory(ruta);
            if (Files.getFileStore(ruta).supportsFileAttributeView("posix")) {
                Files.setPosixFilePermissions(ruta,
                    PosixFilePermissions.fromString(esCarpeta ? "rwx------" : "rw-------"));
                return true;
            }
            AclFileAttributeView acl = Files.getFileAttributeView(ruta, AclFileAttributeView.class);
            if (acl == null) return false;
            UserPrincipal dueno = Files.getOwner(ruta);
            List<AclEntry> entradas = new ArrayList<>();
            entradas.add(entrada(dueno, esCarpeta));
            try {
                entradas.add(entrada(ruta.getFileSystem().getUserPrincipalLookupService()
                    .lookupPrincipalByName("SYSTEM"), esCarpeta));
            } catch (IOException | UnsupportedOperationException sinSystem) {
                // sin SYSTEM: queda sólo el dueño
            }
            acl.setAcl(entradas);
            return true;
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            return false;
        }
    }

    /** Entrada de ACL que permite todo a {@code quien}; en carpetas se propaga a archivos y subcarpetas. */
    private static AclEntry entrada(UserPrincipal quien, boolean esCarpeta) {
        Set<AclEntryFlag> herencia = esCarpeta
            ? EnumSet.of(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT)
            : EnumSet.noneOf(AclEntryFlag.class);
        return AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(quien)
            .setPermissions(EnumSet.allOf(AclEntryPermission.class)).setFlags(herencia).build();
    }
}
