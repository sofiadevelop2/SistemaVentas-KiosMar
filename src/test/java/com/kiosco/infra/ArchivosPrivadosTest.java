package com.kiosco.infra;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Pruebas de {@code ArchivosPrivados}, que protege los archivos sensibles (credenciales del
 * respaldo, copias de la base con datos de clientes) para que sólo pueda leerlos quien los creó:
 * escritura de archivos nuevos con permisos restringidos desde el inicio y restricción de
 * permisos de carpetas y archivos ya existentes.
 *
 * Escenario: se trabaja en una carpeta temporal que JUnit crea y borra sola. Los permisos se
 * verifican con el modelo POSIX (Linux y Mac: rw------- y rwx------); en sistemas de archivos que
 * no lo soportan (Windows, que usa otro mecanismo) esas pruebas se omiten con {@code assumeTrue}.
 */
public class ArchivosPrivadosTest {

    /** Carpeta temporal propia de cada test; se elimina automáticamente al terminar. */
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    /** Indica si la ruta está en un sistema de archivos con permisos POSIX (dueño/grupo/otros). */
    private static boolean esPosix(Path p) throws Exception {
        return Files.getFileStore(p).supportsFileAttributeView("posix");
    }

    /**
     * Escribir sobre un archivo que ya existía lo recrea con permisos 600 (sólo el dueño lee y
     * escribe) y con el contenido nuevo: la clave del respaldo nunca queda legible por otros usuarios del equipo.
     */
    @Test
    public void escribir_creaElArchivoSoloParaElDueno_yConElContenido() throws Exception {
        Path dir = tmp.getRoot().toPath();
        assumeTrue(esPosix(dir));
        Path f = dir.resolve("creds.cnf");
        Files.writeString(f, "viejo");                       // existía, con permisos por defecto
        ArchivosPrivados.escribir(f, "[client]\npassword=x\n");
        assertEquals("[client]\npassword=x\n", Files.readString(f));
        Set<PosixFilePermission> p = Files.getPosixFilePermissions(f);
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), p);
    }

    /** Una carpeta queda en 700 y un archivo en 600; devuelve true para avisar que se pudo aplicar. */
    @Test
    public void restringir_carpetaYArchivo() throws Exception {
        Path dir = tmp.newFolder("respaldos").toPath();
        Path f = Files.writeString(dir.resolve("kiosco_ventas.sql"), "datos");
        assumeTrue(esPosix(dir));
        assertTrue(ArchivosPrivados.restringir(dir));
        assertTrue(ArchivosPrivados.restringir(f));
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE),
            Files.getPosixFilePermissions(dir));
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), Files.getPosixFilePermissions(f));
    }

    /** Si la ruta no existe devuelve false en vez de lanzar error: el respaldo nunca debe interrumpirse por esto. */
    @Test
    public void restringir_rutaInexistente_devuelveFalseSinRomper() {
        assertFalse(ArchivosPrivados.restringir(tmp.getRoot().toPath().resolve("no-existe")));
    }
}
