package com.kiosco.service;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;

import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;

import static org.junit.Assert.*;

/**
 * Lo que Reportes y Backup controlan antes de tocar la base o el disco: el permiso, el rango
 * de fechas y que la ruta a mysqldump no pueda inyectar comandos en el script programado.
 * Usan H2 en memoria (las consultas de reportes son de MySQL y se verifican aparte).
 */
public class ReporteYBackupServiceTest {

    private static final int ROL_ADMIN = 1;
    private static final int ROL_VENDEDOR = 2;

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }


    private Usuario crearUsuario(int rolId, String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername(username + "_" + System.nanoTime());
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(em.find(Rol.class, rolId));
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    @Test(expected = SinPermisoException.class)
    public void reportes_vendedorSinPermiso_rechaza() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_rep");
        new ReporteService().ventasPorDia(LocalDate.now().minusDays(7), LocalDate.now(), vendedor);
    }

    @Test
    public void reportes_rangoAlReves_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_rep");
        try {
            new ReporteService().ventasPorDia(LocalDate.now(), LocalDate.now().minusDays(1), admin);
            fail("'hasta' anterior a 'desde' no es un rango válido");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("rango es inválido"));
        }
    }

    @Test(expected = SinPermisoException.class)
    public void backup_vendedorSinPermiso_rechaza() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_bak");
        new BackupService().ejecutarBackup(Files.createTempDirectory("kiosco_bak").toFile(), vendedor);
    }

    @Test
    public void scriptProgramado_rutaConComillas_rechazaSinEscribirNada() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_bak");
        File carpeta = Files.createTempDirectory("kiosco_bak").toFile();
        try {
            new BackupService().generarScriptTareaProgramada(carpeta,
                "C:\\mysql\\mysqldump.exe\" & del /q C:\\*", admin);
            fail("Una comilla en la ruta podría inyectar comandos en el .bat");
        } catch (BackupService.BackupException e) {
            assertTrue(e.getMessage().contains("no permitidos"));
        }
        String[] creados = carpeta.list();
        assertEquals("No se escribió ningún archivo", 0, creados == null ? 0 : creados.length);
    }

    /** Filas de auditoría de un usuario con una acción dada: {valores_nuevos} de cada una. */
    private java.util.List<?> auditoriaDe(Usuario u, String accion) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createNativeQuery("SELECT valores_nuevos FROM auditoria WHERE usuario_id = "
                + u.getId() + " AND accion = '" + accion + "'").getResultList();
        } finally {
            em.close();
        }
    }

    /** Exportar escribe el archivo y deja en la auditoría qué reporte, cuántas filas y el archivo. */
    @Test
    public void exportar_conPermiso_escribeElArchivoYLoRegistra() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_exp");
        java.nio.file.Path destino = Files.createTempDirectory("kiosco_exp").resolve("ventas.csv");

        new ReporteService().exportar(admin, com.kiosco.constants.AccionAuditoria.EXPORTAR_REPORTE_CSV,
            "Reporte de Ventas - Por día | 2 fila(s)", destino, "Fecha;Total\n01/11/2026;100\n");

        assertTrue(Files.readString(destino).endsWith("Fecha;Total\n01/11/2026;100\n"));
        java.util.List<?> filas = auditoriaDe(admin, "EXPORTAR_REPORTE_CSV");
        assertEquals(1, filas.size());
        assertEquals("Reporte de Ventas - Por día | 2 fila(s) | Archivo: ventas.csv", filas.get(0));
    }

    /** Sin REPORTES_EXPORTAR no se escribe el archivo ni queda nada en la auditoría. */
    @Test
    public void exportar_sinPermiso_noEscribeNiRegistra() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_exp");
        java.nio.file.Path destino = Files.createTempDirectory("kiosco_exp").resolve("ventas.csv");

        try {
            new ReporteService().exportar(vendedor, com.kiosco.constants.AccionAuditoria.EXPORTAR_REPORTE_CSV,
                "Reporte de Ventas", destino, "x");
            fail("Un vendedor no debía poder exportar");
        } catch (SinPermisoException esperado) {
            // correcto
        }
        assertFalse(Files.exists(destino));
        assertTrue(auditoriaDe(vendedor, "EXPORTAR_REPORTE_CSV").isEmpty());
    }

    /** Imprimir un reporte también queda registrado. */
    @Test
    public void registrarImpresion_quedaEnLaAuditoria() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_imp");

        new ReporteService().registrarImpresion(admin, "Reporte de Caja | 12 fila(s)");

        assertEquals(java.util.List.of("Reporte de Caja | 12 fila(s)"), auditoriaDe(admin, "IMPRIMIR_REPORTE"));
    }
}
