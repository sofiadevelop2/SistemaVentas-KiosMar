package com.kiosco.ui;

import static org.junit.Assert.*;

import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.util.PasswordUtils;

import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.persistence.EntityManager;
import javax.swing.*;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * Pruebas de {@code BloqueoInactividad}, la pantalla que tapa el sistema cuando nadie lo usa
 * durante un rato, para que otra persona no opere con la sesión abierta de la cajera.
 *
 * <ul>
 *   <li>Se prueba la verificación de la clave (correcta, incorrecta, vacía) y el conteo de
 *       errores: a los cinco intentos fallidos la cuenta queda bloqueada, igual que en el login.</li>
 *   <li>Se prueba la pantalla real: una clave mala no la destapa, una buena sí, y el botón
 *       "Cambiar de usuario" ejecuta la acción que le pasó quien creó el bloqueo.</li>
 * </ul>
 *
 * Escenario: se usa H2 (base de datos en memoria, con {@code kiosco.env=test}) y antes y después
 * de cada test se vacían las tablas, de modo que cada prueba parte de una base limpia.
 * El diálogo de bloqueo es modal (detiene el hilo que lo abre hasta que se cierra), por eso se
 * lo abre desde el hilo de eventos de Swing (EDT) con {@code invokeLater} y el test lo busca y
 * lo maneja desde el hilo principal.
 */
public class BloqueoInactividadTest {

    /** Servicio real de usuarios: verifica la clave y cuenta los intentos fallidos en la base. */
    private final UsuarioService servicio = new UsuarioService();

    /** Activa el perfil de pruebas: el sistema se conecta a H2 en memoria en vez de MySQL. */
    @BeforeClass public static void h2() { System.setProperty("kiosco.env", "test"); }
    @Before public void antes() { limpiar(); }
    @After public void despues() { limpiar(); }

    /**
     * Vacía las tablas en orden de dependencia (primero las que tienen claves foráneas hacia otras)
     * y deja sólo los tres roles base, para que ninguna clase de test deje datos al siguiente.
     */
    private void limpiar() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            for (String t : new String[]{"auditoria", "venta_pagos", "cc_movimientos", "venta_detalles", "ventas",
                    "caja_movimientos", "caja_turnos", "compra_pagos", "compra_detalles", "compras",
                    "movimientos_stock", "cuentas_corrientes", "clientes", "productos", "proveedores", "usuarios"})
                em.createNativeQuery("DELETE FROM " + t).executeUpdate();
            em.createNativeQuery("DELETE FROM roles WHERE id > 3").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    /** Inserta un usuario activo con rol 2 y la clave dada (guardada como hash BCrypt, nunca en texto plano). */
    private Usuario crear(String username, String pass) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername(username);
            u.setPasswordHash(PasswordUtils.hashear(pass));
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(em.find(Rol.class, 2));
            u.setActivo(true);
            u.setDebeCambiarPassword(false);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    /** Recorre el árbol de componentes y devuelve todos los de un tipo (campos, botones, etiquetas). */
    private static <T> List<T> buscar(Container raiz, Class<T> tipo) {
        List<T> out = new ArrayList<>();
        for (Component c : raiz.getComponents()) {
            if (tipo.isInstance(c)) out.add(tipo.cast(c));
            if (c instanceof Container) out.addAll(buscar((Container) c, tipo));
        }
        return out;
    }

    /** Espera hasta 10 segundos a que aparezca el diálogo visible titulado "Pantalla bloqueada"; falla si no sale. */
    private JDialog esperarDialogoDeBloqueo() throws Exception {
        long limite = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < limite) {
            for (Window w : Window.getWindows())
                if (w instanceof JDialog && w.isVisible() && "Pantalla bloqueada".equals(((JDialog) w).getTitle()))
                    return (JDialog) w;
            Thread.sleep(50);
        }
        fail("No apareció la pantalla de bloqueo");
        return null;
    }

    /** La verificación devuelve null si la clave es correcta y un mensaje si no: así la pantalla sabe qué mostrar. */
    @Test
    public void verificar_claveCorrectaIncorrectaYVacia() {
        Usuario u = crear("cajera", "clave-de-cajera-1");
        assertNull(BloqueoInactividad.verificar(servicio, u, "clave-de-cajera-1"));
        assertEquals("Contraseña incorrecta.", BloqueoInactividad.verificar(servicio, u, "otra-clave-xx"));
        assertEquals("Ingresá tu contraseña.", BloqueoInactividad.verificar(servicio, u, ""));
    }

    /**
     * Cinco claves malas bloquean la cuenta y, desde ese momento, ni la clave correcta entra:
     * impide adivinar la contraseña probando desde la pantalla de bloqueo.
     */
    @Test
    public void verificar_cincoErroresBloqueanLaCuenta_yElMensajeLoDice() {
        Usuario u = crear("bloqueable", "clave-bloqueable-1");
        for (int i = 0; i < 5; i++) BloqueoInactividad.verificar(servicio, u, "mala-" + i);
        String m = BloqueoInactividad.verificar(servicio, u, "clave-bloqueable-1");
        assertTrue(m, m.contains("bloqueada"));
    }

    /**
     * Con la pantalla real: una clave equivocada deja el diálogo visible y muestra el error; la
     * clave de la persona de la sesión lo cierra y devuelve el control. Es la garantía de que
     * quien no conoce la clave no puede seguir operando.
     */
    @Test
    public void pantallaDeBloqueo_claveMalaNoDestapa_claveBuenaSi() throws Exception {
        Usuario u = crear("mostrador", "clave-mostrador-1");
        // Ventana principal falsa que se bloquea (el arreglo de un elemento permite asignarla dentro del lambda).
        JFrame[] ventana = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> { ventana[0] = new JFrame("principal"); ventana[0].setSize(400, 300); ventana[0].setVisible(true); });
        // 15 minutos de inactividad: el temporizador no dispara solo durante el test; el bloqueo se pide a mano.
        BloqueoInactividad b = new BloqueoInactividad(ventana[0], u, servicio, 15, null);
        b.iniciar();
        // bloquear() es modal y no devuelve hasta destapar: esta marca indica que el diálogo ya se cerró.
        AtomicBoolean termino = new AtomicBoolean(false);
        SwingUtilities.invokeLater(() -> { b.bloquear(); termino.set(true); });
        try {
            JDialog d = esperarDialogoDeBloqueo();
            assertTrue("Debe ser modal", d.isModal());
            // Los componentes se ubican por tipo y texto: el campo de clave, la etiqueta de error (color de peligro) y el botón.

            JPasswordField txt = buscar(d, JPasswordField.class).get(0);
            JLabel error = buscar(d, JLabel.class).stream().filter(l -> l.getForeground().equals(com.kiosco.ui.soporte.Theme.BADGE_DANGER_TEXT)).findFirst().get();
            JButton ok = buscar(d, JButton.class).stream().filter(x -> "Desbloquear".equals(x.getText())).findFirst().get();

            // 1) Clave mala: el diálogo sigue en pantalla, muestra el error y el bloqueo no termina.
            SwingUtilities.invokeAndWait(() -> { txt.setText("clave-equivocada"); ok.doClick(); });
            assertTrue("Sigue bloqueada con clave mala", d.isVisible());
            assertEquals("Contraseña incorrecta.", error.getText());
            assertFalse(termino.get());

            // 2) Clave correcta: el diálogo se cierra y bloquear() retorna (se espera hasta 5 segundos).
            SwingUtilities.invokeAndWait(() -> { txt.setText("clave-mostrador-1"); ok.doClick(); });
            long limite = System.currentTimeMillis() + 5000;
            while (!termino.get() && System.currentTimeMillis() < limite) Thread.sleep(50);
            assertTrue("Se destapó con la clave correcta", termino.get());
        } finally {
            // Se frena el temporizador y se cierra la ventana para no dejar nada abierto en otros tests.
            b.detener();
            SwingUtilities.invokeAndWait(() -> ventana[0].dispose());
        }
    }

    /**
     * "Cambiar de usuario" ejecuta la acción recibida (en el sistema real, volver al login) y
     * también destapa la pantalla: permite el cambio de turno sin conocer la clave de la sesión anterior.
     */
    @Test
    public void cambiarDeUsuario_ejecutaElCallbackYDestapa() throws Exception {
        Usuario u = crear("turno", "clave-turno-1");
        JFrame[] ventana = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> { ventana[0] = new JFrame("principal"); ventana[0].setSize(400, 300); ventana[0].setVisible(true); });
        // Se marca si se ejecutó la acción de cambio de usuario.
        AtomicBoolean cambio = new AtomicBoolean(false);
        BloqueoInactividad b = new BloqueoInactividad(ventana[0], u, servicio, 15, () -> cambio.set(true));
        b.iniciar();
        AtomicBoolean termino = new AtomicBoolean(false);
        SwingUtilities.invokeLater(() -> { b.bloquear(); termino.set(true); });
        try {
            JDialog d = esperarDialogoDeBloqueo();
            JButton otro = buscar(d, JButton.class).stream().filter(x -> "Cambiar de usuario".equals(x.getText())).findFirst().get();
            SwingUtilities.invokeAndWait(otro::doClick);
            long limite = System.currentTimeMillis() + 5000;
            while (!termino.get() && System.currentTimeMillis() < limite) Thread.sleep(50);
            assertTrue(termino.get());
            assertTrue(cambio.get());
        } finally {
            b.detener();
            SwingUtilities.invokeAndWait(() -> ventana[0].dispose());
        }
    }

    /** UsuarioService cuya base falla con la excepción indicada. */
    private static UsuarioService servicioQueFalla(RuntimeException falla) {
        return new UsuarioService() {
            @Override public Usuario autenticar(String username, String password) { throw falla; }
        };
    }

    /** Una falla técnica no muestra el texto de Hibernate: dice qué pasó y que el detalle está en el log. */
    @Test
    public void verificar_fallaTecnica_noMuestraElTextoDeLaBase() {
        Usuario u = new Usuario();
        u.setUsername("cajera");
        String mensaje = BloqueoInactividad.verificar(servicioQueFalla(new javax.persistence.PersistenceException(
            "could not extract ResultSet: Table 'kiosco_ventas.usuarios' doesn't exist")), u, "algo");

        assertEquals("No se pudo verificar la contraseña.\nEl detalle quedó en el registro del sistema.", mensaje);
    }

    /** Con la base caída, el mensaje dice qué revisar. */
    @Test
    public void verificar_sinConexion_diceQueRevisarMySQL() {
        Usuario u = new Usuario();
        u.setUsername("cajera");
        String mensaje = BloqueoInactividad.verificar(servicioQueFalla(new RuntimeException("sin base",
            new java.sql.SQLException("Communications link failure", "08S01"))), u, "algo");

        assertEquals("No se pudo verificar la contraseña.\nRevisá que MySQL esté iniciado (WampServer en verde).", mensaje);
    }
}
