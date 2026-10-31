package com.kiosco.ui;

import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;
import com.kiosco.session.SesionActual;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.util.PasswordUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Tests de LoginFrame, la pantalla de ingreso al sistema (usuario y contraseña), contra H2
 * (base de datos en memoria), manejando la pantalla real de Swing en vez de probar sólo
 * UsuarioService.autenticar(): lo que se verifica es la conexión entre la pantalla y el
 * servicio (campos, flujo de login fallido, etc.), no la lógica de autenticación, que tiene
 * su propia cobertura.
 *
 * Escenario: antes de cada test se cierra la sesión (SesionActual, que guarda quién está
 * logueado) y se vacían las tablas; cada test crea el usuario que necesita. Después de cada
 * test se vuelve a cerrar la sesión para no contaminar a otras clases.
 *
 * No se usa una librería de pruebas de Swing: la pantalla se maneja con
 * SwingUtilities.invokeAndWait y los componentes se ubican recorriendo el
 * árbol con getComponents(), sin reflexión sobre campos privados.
 */
public class LoginFrameTest {

    /** Activa el perfil de pruebas: el sistema se conecta a H2 en memoria en vez de MySQL. */
    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /** Cierra cualquier sesión previa y deja la base sin usuarios, caja ni ventas (más los tres roles base). */
    @Before
    public void limpiarBD() {
        SesionActual.cerrar();
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            // Limpia también lo que hayan dejado otras clases de test en la misma
            // base H2 en memoria (comparten la JVM del fork de Surefire): sin esto,
            // borrar "usuarios" falla por clave foránea (FK) si otra clase dejó
            // caja_turnos/caja_movimientos apuntando a un usuario que acá se borra.
            em.createNativeQuery("DELETE FROM auditoria").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_pagos").executeUpdate();
            em.createNativeQuery("DELETE FROM cc_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_detalles").executeUpdate();
            em.createNativeQuery("DELETE FROM movimientos_stock").executeUpdate();
            em.createNativeQuery("DELETE FROM ventas").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_turnos").executeUpdate();
            em.createNativeQuery("DELETE FROM usuarios").executeUpdate();
            em.createNativeQuery("DELETE FROM roles WHERE id > 3").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    /** Cierra la sesión que haya dejado el test, para que el siguiente no vea un usuario logueado. */
    @After
    public void cerrarSesion() {
        SesionActual.cerrar();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** Id del rol administrador en la tabla roles. */
    private static final int ROL_ADMIN = 1;

    /** Inserta un usuario activo que no debe cambiar la clave; la contraseña se guarda como hash BCrypt. */
    private Usuario crearUsuario(String username, String passwordPlano) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Rol rol = em.find(Rol.class, ROL_ADMIN);
            Usuario u = new Usuario();
            u.setUsername(username);
            u.setPasswordHash(PasswordUtils.hashear(passwordPlano));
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

    /** Camina el árbol de componentes buscando instancias de un tipo (sin reflexión). */
    private static <T> List<T> find(Container root, Class<T> tipo) {
        List<T> out = new ArrayList<>();
        for (Component c : root.getComponents()) {
            if (tipo.isInstance(c)) out.add(tipo.cast(c));
            if (c instanceof Container) out.addAll(find((Container) c, tipo));
        }
        return out;
    }

    /** Ubica el campo de texto del usuario (el primer JTextField que no es de contraseña). */
    private JTextField buscarCampoUsuario(LoginFrame frame) {
        return find(frame, JTextField.class).stream()
            .filter(t -> !(t instanceof JPasswordField))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No se encontró el campo de usuario"));
    }

    /** Ubica el campo de contraseña de la pantalla. */
    private JPasswordField buscarCampoPassword(LoginFrame frame) {
        return find(frame, JPasswordField.class).stream()
            .findFirst()
            .orElseThrow(() -> new AssertionError("No se encontró el campo de contraseña"));
    }

    /** Ubica el botón "INGRESAR" por su texto. */
    private JButton buscarBotonIngresar(LoginFrame frame) {
        return find(frame, JButton.class).stream()
            .filter(b -> "INGRESAR".equals(b.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No se encontró el botón INGRESAR"));
    }

    /**
     * Espera (bombeando el EDT) hasta que la condición se cumpla o pase el
     * timeout. executeLogin() encadena dos SwingUtilities.invokeLater (uno
     * para autenticar, otro para abrir MainWindow), así que un solo
     * invokeAndWait no alcanza para esperar el resultado final.
     */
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

    // ── Tests ────────────────────────────────────────────────────────────────

    /**
     * Login correcto: con usuario y clave válidos se inicia la sesión, la pantalla de login se
     * cierra y se abre la ventana principal. Es el camino que recorre cada persona al empezar el día.
     */
    @Test
    public void loginExitoso_cierraLoginYAbreMainWindow() throws Exception {
        // 1) Preparar el usuario y abrir la pantalla en el EDT (hilo de eventos de Swing).
        crearUsuario("vendedor1", "claveSegura123");

        LoginFrame[] holder = new LoginFrame[1];
        SwingUtilities.invokeAndWait(
            () -> holder[0] = new LoginFrame(new UsuarioService()));
        LoginFrame frame = holder[0];

        try {
            JTextField txtUser = buscarCampoUsuario(frame);
            JPasswordField txtPass = buscarCampoPassword(frame);
            JButton btnLogin = buscarBotonIngresar(frame);

            // 2) Completar los campos y presionar INGRESAR.
            SwingUtilities.invokeAndWait(() -> {
                txtUser.setText("vendedor1");
                txtPass.setText("claveSegura123");
            });
            SwingUtilities.invokeAndWait(btnLogin::doClick);

            // 3) Verificar: el login se cierra y la sesión actual es la de ese usuario.

            esperar(() -> !frame.isDisplayable(), 5000);

            assertNotNull("Debería haber una sesión iniciada tras el login", SesionActual.getUsuario());
            assertEquals("vendedor1", SesionActual.getUsuario().getUsername());

            // MainWindow quedó abierta (y hay que cerrarla para no dejar la
            // ventana colgada entre tests).
            Window[] abiertas = Window.getWindows();
            MainWindow main = null;
            for (Window w : abiertas) {
                if (w instanceof MainWindow && w.isDisplayable()) { main = (MainWindow) w; break; }
            }
            assertNotNull("MainWindow debería haberse abierto tras el login exitoso", main);
            final MainWindow mainFinal = main;
            SwingUtilities.invokeAndWait(mainFinal::dispose);
        } finally {
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }

    /**
     * Login con clave incorrecta: se muestra un diálogo de error, no se inicia sesión y la
     * pantalla de login sigue abierta para reintentar. Importa porque una clave mala nunca debe dar acceso.
     */
    @Test
    public void loginConPasswordIncorrecta_noAbreSesionYMantieneLaPantalla() throws Exception {
        crearUsuario("vendedor2", "claveCorrecta");

        LoginFrame[] holder = new LoginFrame[1];
        SwingUtilities.invokeAndWait(
            () -> holder[0] = new LoginFrame(new UsuarioService()));
        LoginFrame frame = holder[0];

        try {
            JTextField txtUser = buscarCampoUsuario(frame);
            JPasswordField txtPass = buscarCampoPassword(frame);
            JButton btnLogin = buscarBotonIngresar(frame);

            SwingUtilities.invokeAndWait(() -> {
                txtUser.setText("vendedor2");
                txtPass.setText("claveIncorrecta");
            });

            // No se usa invokeAndWait acá: executeLogin() termina mostrando un
            // JOptionPane modal (showMessageDialog), que abre su propio loop de
            // eventos y no devuelve el control hasta que se cierra. invokeAndWait
            // se quedaría esperando ese retorno para siempre. Con invokeLater el
            // click se encola y el hilo de test queda libre para cerrar el
            // diálogo cuando aparezca.
            // Se toma una foto de las ventanas ya abiertas ANTES del click: al correr
            // toda la suite puede haber ventanas de otras clases de test en la misma
            // JVM de Surefire (comparten el EDT, hilo de eventos de Swing). Así el
            // loop de abajo ignora esas ventanas y sólo cierra el diálogo de error nuevo.
            java.util.Set<Window> antes = new java.util.HashSet<>(java.util.Arrays.asList(Window.getWindows()));

            SwingUtilities.invokeLater(btnLogin::doClick);

            // Buscar y cerrar el diálogo de error apenas aparezca (tiene que ser
            // una ventana NUEVA, no una que ya estuviera abierta).
            long limite = System.currentTimeMillis() + 5000;
            JDialog dialogo = null;
            while (System.currentTimeMillis() < limite && dialogo == null) {
                Thread.sleep(50);
                for (Window w : Window.getWindows()) {
                    if (w instanceof JDialog && w.isDisplayable() && !antes.contains(w)) {
                        dialogo = (JDialog) w;
                        break;
                    }
                }
            }
            assertNotNull("Debería haber aparecido un diálogo de error", dialogo);
            final JDialog dialogoFinal = dialogo;
            List<JButton> botones = find(dialogoFinal, JButton.class);
            assertFalse("El diálogo debería tener un botón para cerrarlo", botones.isEmpty());
            SwingUtilities.invokeAndWait(botones.get(0)::doClick);

            esperar(() -> !dialogoFinal.isDisplayable(), 2000);

            assertFalse("No debería haber sesión iniciada tras una contraseña incorrecta",
                SesionActual.haySesion());
            assertTrue("La pantalla de login debe seguir abierta tras el fallo", frame.isDisplayable());
        } finally {
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }
}
