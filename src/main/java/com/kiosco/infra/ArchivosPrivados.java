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
 * Hace que un archivo lo pueda abrir solo quien lo creó, y nadie más de esa PC.
 * Ejemplo: el respaldo de la base tiene DNI y teléfonos de clientes; si otro usuario de la PC
 * lo abre, se lleva esos datos. Con esto no puede.
 *
 * Mapa del archivo:
 * - escribir: crea un archivo ya protegido y le escribe el texto (lo usa el archivo de la
 *   contraseña del respaldo).
 * - restringir: protege un archivo o carpeta que ya existe (el respaldo y su carpeta).
 * - entrada: arma un permiso de Windows (ver abajo).
 *
 * Cómo protege, según la PC:
 * - Linux/Mac: permisos "600" (archivo) o "700" (carpeta) = solo el dueño lee y escribe.
 * - Windows: una lista de quién puede abrir el archivo (se llama ACL), con solo el dueño y la
 *   cuenta SYSTEM (para que una tarea programada pueda seguir haciendo respaldos).
 *
 * Si no se puede proteger, el archivo queda como estaba y se sigue: el respaldo nunca se corta
 * por esto. Lo usa BackupService.
 */
public final class ArchivosPrivados {

    private ArchivosPrivados() {}

    /**
     * Crea un archivo protegido y le escribe un texto.
     * Ejemplo: escribir(credenciales, "password=...") → solo el dueño puede leerlo.
     * 1) Borra el archivo si ya existía (para no quedarse con permisos viejos).
     * 2) Lo crea vacío y ya protegido (Linux/Mac: "rw-------"; Windows: con restringir).
     * 3) Recién ahora escribe el texto.
     * El orden importa: si escribiera primero, habría un instante en que otro podría leer la
     * contraseña.
     */
    public static void escribir(Path archivo, String contenido) throws IOException {
        // 1) Borrar el viejo.
        Files.deleteIfExists(archivo);
        // 2) Crearlo protegido.
        try {
            if (Files.getFileStore(archivo.toAbsolutePath().getParent()).supportsFileAttributeView("posix")) {
                FileAttribute<Set<PosixFilePermission>> soloElDueno = PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rw-------"));
                Files.createFile(archivo, soloElDueno);
            } else {
                Files.createFile(archivo);
                restringir(archivo);
            }
        } catch (UnsupportedOperationException e) {
            // Esta PC no entiende los permisos de Linux: se protege como en Windows.
            Files.createFile(archivo);
            restringir(archivo);
        }
        // 3) Escribir el texto.
        Files.write(archivo, contenido.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Protege un archivo o carpeta que ya existe: solo el dueño (y SYSTEM en Windows) lo abre.
     * Ejemplo: restringir(carpetaDeRespaldos) → true.
     * 1) Linux/Mac: le pone "rw-------" (archivo) o "rwx------" (carpeta) y listo.
     * 2) Windows: arma la lista de permitidos: primero el dueño...
     * 3) ...y después SYSTEM, si esa cuenta existe.
     * 4) Le pone la lista. En una carpeta, lo que se cree adentro también queda protegido.
     * Devuelve true si lo protegió y false si no pudo (nunca corta con un error).
     */
    public static boolean restringir(Path ruta) {
        try {
            boolean esCarpeta = Files.isDirectory(ruta);
            // 1) Linux/Mac.
            if (Files.getFileStore(ruta).supportsFileAttributeView("posix")) {
                Files.setPosixFilePermissions(ruta,
                    PosixFilePermissions.fromString(esCarpeta ? "rwx------" : "rw-------"));
                return true;
            }
            // 2) Windows: el dueño.
            AclFileAttributeView acl = Files.getFileAttributeView(ruta, AclFileAttributeView.class);
            if (acl == null) return false;
            UserPrincipal dueno = Files.getOwner(ruta);
            List<AclEntry> entradas = new ArrayList<>();
            entradas.add(entrada(dueno, esCarpeta));
            // 3) SYSTEM.
            try {
                entradas.add(entrada(ruta.getFileSystem().getUserPrincipalLookupService()
                    .lookupPrincipalByName("SYSTEM"), esCarpeta));
            } catch (IOException | UnsupportedOperationException sinSystem) {
                // sin SYSTEM: queda sólo el dueño
            }
            // 4) Poner la lista.
            acl.setAcl(entradas);
            return true;
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            // No se pudo (la PC no lo permite o no hay acceso): queda como estaba.
            return false;
        }
    }

    /**
     * Una línea de la lista de Windows: "quien puede hacer todo con esto".
     * Si es carpeta, vale también para lo que haya adentro.
     */
    private static AclEntry entrada(UserPrincipal quien, boolean esCarpeta) {
        Set<AclEntryFlag> herencia = esCarpeta
            ? EnumSet.of(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT)
            : EnumSet.noneOf(AclEntryFlag.class);
        return AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(quien)
            .setPermissions(EnumSet.allOf(AclEntryPermission.class)).setFlags(herencia).build();
    }
}
