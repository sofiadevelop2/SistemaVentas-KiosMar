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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Hace que un archivo lo pueda abrir SOLO quien lo creó, y nadie más de esa PC.
// Ej: el respaldo de la base tiene DNI y teléfonos de clientes. Si otro usuario de la misma PC
// lo abre, se lleva esos datos. Con esto, no puede.
//
// Cómo protege, según la PC:
// - Linux / Mac: permisos "rw-------" (archivo) o "rwx------" (carpeta) = solo el dueño.
// - Windows: una lista de quién puede abrirlo (ACL) con solo el dueño y la cuenta SYSTEM
//   (SYSTEM hace falta para que el respaldo automático de Windows siga funcionando).
// Si no se puede proteger, el archivo queda como estaba: el respaldo nunca se corta por esto.
//
// Quién lo usa: BackupService (el respaldo de la base).
//
// PALABRAS QUE VAS A VER ACÁ
// - Path: la ubicación de un archivo o carpeta. Ej: C:\Respaldos\kiosco.sql
// - Files: herramientas de Java para crear, borrar y escribir archivos.
// - POSIX: el sistema de permisos de Linux / Mac ("r" = leer, "w" = escribir, "x" = entrar).
// - ACL: la lista de permisos de Windows ("quién puede hacer qué").
// - AclEntry: una línea de esa lista. Ej: "el dueño puede hacer todo".
// - herencia: en una carpeta, que lo que se cree adentro tenga los mismos permisos.
// - try / catch: intentar algo / qué hacer si falla.
// ═══════════════════════════════════════════════════════════════════════════════
public final class ArchivosPrivados {

    // Nadie crea objetos de esta clase: se usa directo, ArchivosPrivados.escribir(...).
    private ArchivosPrivados() {}

    // Crea un archivo protegido y le escribe un texto.
    // Ej: escribir(credenciales, "password=...") → solo el dueño lo puede leer.
    // 1) Borra el archivo si ya existía (para no quedarse con permisos viejos).
    // 2) Lo crea vacío y YA protegido.
    // 3) Recién ahora le escribe el texto.
    // El orden importa: si escribiera primero, habría un instante en que otro podría leer la contraseña.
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

    // Protege un archivo o carpeta que ya existe. Devuelve si pudo (nunca corta con un error).
    // Ej: restringir(carpetaDeRespaldos) → true.
    // 1) Linux / Mac: le pone "solo el dueño" y listo.
    // 2) Windows: arma la lista de permitidos: primero el dueño...
    // 3) ...y después SYSTEM, si esa cuenta existe.
    // 4) Le pone la lista.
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
                // Sin SYSTEM: queda solo el dueño.
            }
            // 4) Poner la lista.
            acl.setAcl(entradas);
            return true;
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            // No se pudo (la PC no lo permite o no hay acceso): queda como estaba.
            return false;
        }
    }

    // Una línea de la lista de Windows: "esta persona puede hacer TODO con esto".
    // Si es carpeta, vale también para lo que haya adentro (herencia).
    private static AclEntry entrada(UserPrincipal quien, boolean esCarpeta) {
        Set<AclEntryFlag> herencia = esCarpeta
            ? EnumSet.of(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT)
            : EnumSet.noneOf(AclEntryFlag.class);
        return AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(quien)
            .setPermissions(EnumSet.allOf(AclEntryPermission.class)).setFlags(herencia).build();
    }
}
