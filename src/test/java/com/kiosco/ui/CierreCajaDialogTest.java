package com.kiosco.ui;

import com.kiosco.constants.EstadoCaja;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.service.CajaService;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.util.PasswordUtils;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

/**
 * Test de CierreCajaDialog, el diálogo con el que la cajera cierra su turno de caja al terminar
 * el día: se cuenta el efectivo, se ingresa el monto físico y el sistema compara contra lo
 * esperado (apertura más ventas en efectivo y movimientos). Cierra el turno de punta a punta
 * manejando la pantalla real, igual que LoginFrameTest y PointOfSaleFrameTest. Usa H2
 * (base de datos en memoria) con -Dkiosco.env=test. Antes de cada test se vacían las tablas,
 * así cada prueba parte de una base limpia.
 *
 * Camino feliz: caja abierta sin ventas (esperado == monto de apertura), se
 * ingresa el mismo monto como físico (diferencia $0, "La caja cuadra exacto"),
 * se confirman el diálogo de confirmación (YES_NO_OPTION) y el de éxito (ambos
 * modales, al igual que el propio CierreCajaDialog) y se verifica que el turno
 * quedó CERRADO en la base.
 */
public class CierreCajaDialogTest {

    /** Id del rol administrador en la tabla roles (uno de los tres roles base que siempre existen). */
    private static final int ROL_ADMIN = 1;

    /** Activa el perfil de pruebas: el sistema se conecta a H2 en memoria en vez de MySQL. */
    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /**
     * Vacía las tablas en orden de dependencia (primero las hijas, que tienen claves foráneas
     * hacia las demás) y deja sólo los tres roles base.
     */
    @Before
    public void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("DELETE FROM auditoria").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_pagos").executeUpdate();
            em.createNativeQuery("DELETE FROM cc_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_detalles").executeUpdate();
            em.createNativeQuery("DELETE FROM movimientos_stock").executeUpdate();
            em.createNativeQuery("DELETE FROM ventas").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_turnos").executeUpdate();
            em.createNativeQuery("DELETE FROM productos").executeUpdate();
            em.createNativeQuery("DELETE FROM cuentas_corrientes").executeUpdate();
            em.createNativeQuery("DELETE FROM clientes").executeUpdate();
            em.createNativeQuery("DELETE FROM usuarios").executeUpdate();
            em.createNativeQuery("DELETE FROM roles WHERE id > 3").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** Inserta un usuario activo con el rol indicado; la clave se guarda como hash BCrypt. */
    private Usuario crearUsuario(int rolId, String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Rol rol = em.find(Rol.class, rolId);
            Usuario u = new Usuario();
            u.setUsername(username);
            u.setPasswordHash(PasswordUtils.hashear("x"));
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(rol);
            u.setActivo(true);
            u.setDebeCambiarPassword(false);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    /** Recorre el árbol de componentes y devuelve todos los de un tipo (campos, botones, etc.). */
    private static <T> List<T> find(Container root, Class<T> tipo) {
        List<T> out = new ArrayList<>();
        for (Component c : root.getComponents()) {
            if (tipo.isInstance(c)) out.add(tipo.cast(c));
            if (c instanceof Container) out.addAll(find((Container) c, tipo));
        }
        return out;
    }

    /** Espera hasta que la condición sea verdadera (la evalúa en el EDT, hilo de eventos de Swing) o falla por tiempo. */
    private void esperar(java.util.function.BooleanSupplier condicion, long timeoutMs) throws Exception {
        long limite = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < limite) {
            boolean[] cumplida = new boolean[1];
            SwingUtilities.invokeAndWait(() -> cumplida[0] = condicion.getAsBoolean());
            if (cumplida[0]) return;
            Thread.sleep(50);
        }
        fail("Timeout esperando la condición (" + timeoutMs + "ms)");
    }

    /** Busca, entre las ventanas abiertas, la primera NUEVA (no en `antes`) del tipo dado. */
    private <T extends Window> T esperarVentana(Class<T> tipo, Set<Window> antes, long timeoutMs) throws Exception {
        long limite = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < limite) {
            for (Window w : Window.getWindows()) {
                if (tipo.isInstance(w) && w.isDisplayable() && !antes.contains(w)) return tipo.cast(w);
            }
            Thread.sleep(50);
        }
        fail("Timeout esperando una ventana de tipo " + tipo.getSimpleName());
        return null; // inalcanzable
    }

    /** Foto de las ventanas abiertas ahora, para distinguir después cuáles son nuevas. */
    private Set<Window> snapshot() {
        return new HashSet<>(Arrays.asList(Window.getWindows()));
    }

    // ── Test ─────────────────────────────────────────────────────────────────

    /**
     * Cierre sin diferencia: con la caja abierta y sin ventas, el efectivo esperado es el monto de
     * apertura; si la cajera cuenta exactamente ese monto, el turno se cierra y queda en estado
     * CERRADO en la base. Verifica que la pantalla y el servicio de caja trabajan juntos.
     */
    @Test
    public void cierreCaja_cuadraExacto_confirmaYQuedaElTurnoCerrado() throws Exception {
        // 1) Preparar: un usuario administrador y un turno de caja abierto con $5000 de apertura.
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cierre_test");
        BigDecimal montoApertura = new BigDecimal("5000.00");
        CajaService cajaService = new CajaService();
        cajaService.abrirCaja(admin, montoApertura);

        // 2) Abrir el diálogo de cierre sin bloquear el hilo del test.
        // CierreCajaDialog ES modal (super(parent, title, true)): setVisible(true)
        // no devuelve el control hasta que se cierra, así que se crea con
        // invokeLater (no invokeAndWait) desde el hilo de test, igual que los
        // JOptionPane modales de LoginFrameTest/PointOfSaleFrameTest — el EDT
        // sigue atendiendo otras tareas encoladas (invokeAndWait de este test)
        // mientras el diálogo modal está abierto, por el loop de eventos propio
        // que arma un diálogo modal de Swing.
        Set<Window> antesDeAbrir = snapshot();
        SwingUtilities.invokeLater(() -> new CierreCajaDialog(null, admin).setVisible(true));

        CierreCajaDialog dialogo = esperarVentana(CierreCajaDialog.class, antesDeAbrir, 5000);
        try {
            // 3) Ubicar el campo de monto físico (el único campo de texto editable) y el botón "Cerrar Turno".
            JTextField txtMontoFisico = find(dialogo, JTextField.class).stream()
                .filter(t -> t.isEditable())
                .findFirst()
                .orElseThrow(() -> new AssertionError("No se encontró el campo de monto físico"));

            JButton btnCerrarTurno = find(dialogo, JButton.class).stream()
                .filter(b -> "Cerrar Turno".equals(b.getText()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No se encontró el botón 'Cerrar Turno'"));

            // 4) Ingresar como monto físico el mismo de la apertura: la diferencia es $0.
            SwingUtilities.invokeAndWait(() -> txtMontoFisico.setText(montoApertura.toPlainString()));

            // No se usa invokeAndWait: handleCerrarTurno() abre un JOptionPane de
            // confirmación (YES_NO_OPTION) modal, que no devuelve el control hasta
            // que se elige una opción.
            Set<Window> antesDeConfirmar = snapshot();
            SwingUtilities.invokeLater(btnCerrarTurno::doClick);

            JDialog confirmacion = esperarVentana(JDialog.class, antesDeConfirmar, 5000);
            // Sin Theme.install() (no se llama en este test) los botones del
            // JOptionPane conservan el texto por defecto del L&F ("Yes"/"No" con
            // locale en_US). Se busca el botón por texto y no por posición, para no
            // depender del orden.
            JButton btnSi = find(confirmacion, JButton.class).stream()
                .filter(b -> b.getText() != null &&
                    (b.getText().equalsIgnoreCase("Yes") || b.getText().equalsIgnoreCase("Sí")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No se encontró el botón de confirmar (Yes/Sí)"));

            // 5) Confirmar. Tampoco invokeAndWait: confirma el cierre y encadena el JOptionPane
            // de éxito, también modal.
            Set<Window> antesDeExito = snapshot();
            SwingUtilities.invokeLater(btnSi::doClick);

            JDialog dialogoExito = esperarVentana(JDialog.class, antesDeExito, 5000);
            List<JButton> botonesExito = find(dialogoExito, JButton.class);
            assertFalse(botonesExito.isEmpty());
            SwingUtilities.invokeAndWait(botonesExito.get(0)::doClick);
            esperar(() -> !dialogoExito.isDisplayable(), 2000);

            // 6) El propio CierreCajaDialog se dispose() (se cierra y libera) después del mensaje de éxito.
            esperar(() -> !dialogo.isDisplayable(), 2000);

            boolean[] cerrado = new boolean[1];
            SwingUtilities.invokeAndWait(() -> cerrado[0] = dialogo.isTurnoCerrado());
            assertTrue("isTurnoCerrado() debería ser true tras confirmar", cerrado[0]);
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (dialogo.isDisplayable()) dialogo.dispose(); });
        }

        // 7) Comprobar en la base (no sólo en la pantalla): el último turno del usuario quedó CERRADO,
        //    sin diferencia (monto físico == esperado).
        EntityManager em = HibernateUtil.getEntityManager();
        CajaTurno turno;
        try {
            turno = em.createQuery(
                "SELECT t FROM CajaTurno t WHERE t.usuario.id = :uid ORDER BY t.id DESC",
                CajaTurno.class)
                .setParameter("uid", admin.getId())
                .setMaxResults(1)
                .getSingleResult();
        } finally {
            em.close();
        }
        assertEquals(EstadoCaja.CERRADO, turno.getEstado());
    }
}
