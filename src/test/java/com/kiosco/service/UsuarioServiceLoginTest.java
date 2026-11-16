package com.kiosco.service;

import static org.junit.Assert.*;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.dao.UsuarioDAO;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.util.PasswordUtils;
import com.kiosco.herramientas.ResetPasswordEmergencia;

import javax.persistence.EntityManager;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * Pruebas del inicio de sesión (login) de {@code UsuarioService} y de las herramientas de
 * contraseña que lo rodean.
 *
 * <p>Qué se verifica:</p>
 * <ul>
 *   <li>Respuesta uniforme: usuario inexistente, usuario dado de baja y clave incorrecta
 *       reciben exactamente el mismo mensaje, para que nadie pueda averiguar qué nombres
 *       de usuario existen probando el login.</li>
 *   <li>Costo del hash: las contraseñas se guardan con BCrypt (algoritmo de hash con sal,
 *       pensado para claves y deliberadamente lento). El "costo" (12) es cuánto trabajo
 *       lleva calcular cada hash; los hashes viejos de costo 10 siguen sirviendo y se
 *       recalculan solos al ingresar, sin perder la marca de "debe cambiar contraseña".</li>
 *   <li>Política de contraseñas al cambiar la propia clave.</li>
 *   <li>Reseteo de emergencia ({@code ResetPasswordEmergencia}): deja una clave temporal,
 *       levanta el bloqueo por intentos fallidos, deja constancia en la auditoría y no
 *       reactiva cuentas desactivadas.</li>
 * </ul>
 *
 * <p>Escenario: H2 es una base de datos en memoria que reemplaza a MySQL en las pruebas
 * (se activa con {@code kiosco.env=test}). Cada test crea sus usuarios con el rol VENDEDOR (id 2)
 * y la base se vacía antes y después de cada uno, porque se comparte con las demás clases de test.</p>
 */
public class UsuarioServiceLoginTest {

    /** Servicio bajo prueba. */
    private final UsuarioService service = new UsuarioService();

    /** Hace que {@code HibernateUtil} se conecte a H2 (memoria) en lugar de MySQL. */
    @BeforeClass public static void h2() { System.setProperty("kiosco.env", "test"); }
    /** Parte de una base vacía. */
    @Before public void antes() { limpiarBD(); }
    /** Deja la base vacía para no afectar a otras clases de test. */
    @After public void despues() { limpiarBD(); }

    /**
     * Vacía todas las tablas con datos de test, de las hijas a las padres (por las claves
     * foráneas). Se conservan los roles 1 a 3, que son los de fábrica.
     */
    private void limpiarBD() {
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

    /**
     * Crea y guarda un usuario VENDEDOR con el hash, el estado activo y la marca de
     * "debe cambiar contraseña" indicados.
     */
    private Usuario crear(String username, String hash, boolean activo, boolean debeCambiar) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername(username);
            u.setPasswordHash(hash);
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(em.find(Rol.class, 2));
            u.setActivo(activo);
            u.setDebeCambiarPassword(debeCambiar);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    /** Hash BCrypt con costo 10, como los que pueden existir en bases instaladas con un costo anterior al actual (12). */
    private static String hashViejo(String pass) {
        return org.mindrot.jbcrypt.BCrypt.hashpw(pass, org.mindrot.jbcrypt.BCrypt.gensalt(10));
    }

    /**
     * Intenta autenticar y devuelve "TipoDeExcepción: mensaje" de la falla, para poder
     * comparar respuestas completas. Si el login funciona, el test falla.
     */
    private String mensajeDeLogin(String user, String pass) {
        try {
            service.autenticar(user, pass);
            fail("No debía autenticar a " + user);
            return null;
        } catch (Exception e) {
            return e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    /**
     * Seguridad: si las respuestas fueran distintas, un atacante sabría qué usuarios
     * existen y cuáles están dados de baja. Las tres fallas deben ser idénticas, incluso
     * cuando la clave del usuario inactivo es la correcta.
     */
    @Test
    public void inexistenteInactivoYClaveMala_danExactamenteLaMismaRespuesta() {
        crear("activa", PasswordUtils.hashear("clave-correcta-1"), true, false);
        crear("baja", PasswordUtils.hashear("clave-correcta-2"), false, false);
        String inexistente = mensajeDeLogin("nadie", "loquesea");
        String inactivoClaveBuena = mensajeDeLogin("baja", "clave-correcta-2");
        String claveMala = mensajeDeLogin("activa", "otra-cosa");
        assertEquals("IllegalArgumentException: Usuario o contraseña incorrectos.", inexistente);
        assertEquals(inexistente, inactivoClaveBuena);
        assertEquals(inexistente, claveMala);
    }

    /**
     * Los hashes nuevos usan costo 12 (prefijo {@code $2a$12$}). {@code necesitaRehash} es
     * verdadero solo para un hash BCrypt de costo menor; para texto plano o nulo es falso
     * (no hay nada que recalcular, y esos casos se tratan por otro camino).
     */
    @Test
    public void hashNuevoUsaCosto12() {
        assertTrue(PasswordUtils.hashear("clave-nueva-1").startsWith("$2a$12$"));
        assertTrue(PasswordUtils.necesitaRehash(hashViejo("x")));
        assertFalse(PasswordUtils.necesitaRehash(PasswordUtils.hashear("x")));
        assertFalse(PasswordUtils.necesitaRehash("texto-plano"));
        assertFalse(PasswordUtils.necesitaRehash(null));
    }

    /**
     * Al ingresar con un hash de costo 10, el sistema lo reemplaza por uno de costo 12 sin
     * que la persona lo note (la clave sigue siendo la misma). Esa actualización no debe
     * borrar la marca "debe cambiar contraseña": si lo hiciera, se saltearía un cambio
     * obligatorio solo por haber iniciado sesión.
     */
    @Test
    public void ingresoConHashViejo_loActualizaAlCostoNuevo_yConservaLaMarcaDeCambio() throws Exception {
        Usuario u = crear("vieja", hashViejo("clave-vieja-1"), true, true);
        assertNotNull(service.autenticar("vieja", "clave-vieja-1"));
        Usuario releido = new UsuarioDAO().findById(u.getId());
        assertTrue("Debe quedar con costo 12", releido.getPasswordHash().startsWith("$2a$12$"));
        assertTrue("La misma contraseña sigue valiendo", PasswordUtils.verificar("clave-vieja-1", releido.getPasswordHash()));
        assertTrue("No debe borrar 'debe cambiar contraseña'", releido.isDebeCambiarPassword());
    }

    /**
     * Cambiar la propia clave aplica la política de contraseñas ({@code PasswordPolicy}):
     * se rechazan una clave demasiado corta ("corta1"), una común de solo números
     * ("12345678") y una que coincide con el nombre de usuario ("cambia", que además es
     * corta). Una frase larga nueva se acepta y permite iniciar sesión.
     */
    @Test
    public void cambiarPasswordPropia_aplicaLaPolitica() throws Exception {
        Usuario u = crear("cambia", PasswordUtils.hashear("clave-actual-1"), true, false);
        for (String mala : new String[]{"corta1", "12345678", "cambia"}) {
            try {
                service.cambiarPasswordPropia(u, "clave-actual-1", mala);
                fail("Debía rechazar " + mala);
            } catch (IllegalArgumentException e) {
                assertNotNull(e.getMessage());
            }
        }
        service.cambiarPasswordPropia(u, "clave-actual-1", "una frase nueva larga");
        assertNotNull(service.autenticar("cambia", "una frase nueva larga"));
    }

    /**
     * Escenario: el dueño olvidó su clave y su cuenta quedó bloqueada (5 intentos fallidos y
     * bloqueo por una hora, cargados con un UPDATE directo). El reseteo debe: generar una
     * clave temporal de 8 caracteres, levantar el bloqueo, obligar a cambiarla en el próximo
     * ingreso, invalidar la clave vieja, permitir entrar con la temporal y dejar
     * exactamente un registro {@code RESET_PASSWORD_EMERGENCIA} en la auditoría.
     */
    @Test
    public void resetDeEmergencia_dejaTemporal_levantaBloqueo_yAudita() throws Exception {
        Usuario u = crear("dueno", PasswordUtils.hashear("olvidada-123"), true, false);
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("UPDATE usuarios SET intentos_fallidos = 5, bloqueado_hasta = DATEADD('HOUR', 1, CURRENT_TIMESTAMP) WHERE id = :id")
                .setParameter("id", u.getId()).executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }

        ResetPasswordEmergencia.Resultado r = ResetPasswordEmergencia.resetear("DUENO", new UsuarioDAO(), new AuditoriaService());

        assertEquals(8, r.temporal.length());
        assertFalse(r.cuentaInactiva);
        Usuario releido = new UsuarioDAO().findById(u.getId());
        assertNull("Bloqueo levantado", releido.getBloqueadoHasta());
        assertTrue("Obliga a cambiar la contraseña", releido.isDebeCambiarPassword());
        assertFalse("La vieja ya no sirve", PasswordUtils.verificar("olvidada-123", releido.getPasswordHash()));
        assertNotNull("La temporal entra", service.autenticar("dueno", r.temporal));

        EntityManager em2 = HibernateUtil.getEntityManager();
        try {
            Number n = (Number) em2.createNativeQuery("SELECT COUNT(*) FROM auditoria WHERE accion = 'RESET_PASSWORD_EMERGENCIA'").getSingleResult();
            assertEquals(1, n.intValue());
        } finally {
            em2.close();
        }
    }

    /** Si el usuario no existe, la herramienta informa "No existe el usuario" en lugar de fallar con un error técnico. */
    @Test
    public void resetDeEmergencia_usuarioInexistente_dejaUnErrorClaro() throws Exception {
        try {
            ResetPasswordEmergencia.resetear("fantasma", new UsuarioDAO(), new AuditoriaService());
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("No existe el usuario"));
        }
    }

    /**
     * Reactivar una cuenta dada de baja es una decisión del dueño, no del reseteo de
     * emergencia: el resultado avisa que la cuenta está inactiva y sigue inactiva.
     */
    @Test
    public void resetDeEmergencia_noReactivaCuentasDesactivadas() throws Exception {
        crear("baja2", PasswordUtils.hashear("clave-correcta-9"), false, false);
        ResetPasswordEmergencia.Resultado r = ResetPasswordEmergencia.resetear("baja2", new UsuarioDAO(), new AuditoriaService());
        assertTrue(r.cuentaInactiva);
        assertFalse(new UsuarioDAO().findByUsername("baja2").isActivo());
    }

    /** Crea un administrador (rol 1, con el permiso de gestionar usuarios). */
    private Usuario crearAdmin(String username) throws Exception {
        Usuario u = crear(username, PasswordUtils.hashear("clave-admin-77"), true, false);
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("UPDATE usuarios SET rol_id = 1 WHERE id = " + u.getId()).executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
        return new UsuarioDAO().findById(u.getId());
    }

    /**
     * Reset hecho por el administrador desde Usuarios: la contraseña vieja deja de servir, la
     * temporal entra, obliga a cambiarla en el próximo ingreso y queda en la auditoría.
     */
    @Test
    public void resetearPassword_dejaUnaTemporalQueEntra_yObligaACambiarla() throws Exception {
        Usuario admin = crearAdmin("admin_reset");
        Usuario cajero = crear("cajero_reset", PasswordUtils.hashear("vieja-clave-12"), true, false);

        String temporal = service.resetearPassword(cajero.getId(), admin);

        assertNotNull(temporal);
        Usuario releido = new UsuarioDAO().findById(cajero.getId());
        assertTrue("Obliga a cambiar la contraseña", releido.isDebeCambiarPassword());
        assertFalse("La vieja ya no sirve", PasswordUtils.verificar("vieja-clave-12", releido.getPasswordHash()));
        Usuario logueado = service.autenticar("cajero_reset", temporal);
        assertTrue(logueado.isDebeCambiarPassword());

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            Number n = (Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'RESET_PASSWORD'").getSingleResult();
            assertEquals(1, n.intValue());
        } finally {
            em.close();
        }
    }

    /** Un vendedor no puede resetear la contraseña de otro, y la contraseña no cambia. */
    @Test
    public void resetearPassword_sinPermiso_seRechaza_yLaClaveNoCambia() throws Exception {
        Usuario vendedor = crear("vendedor_reset", PasswordUtils.hashear("clave-vend-34"), true, false);
        Usuario otro = crear("otro_reset", PasswordUtils.hashear("clave-otro-56"), true, false);

        try {
            service.resetearPassword(otro.getId(), vendedor);
            fail("Un vendedor no debía poder resetear contraseñas");
        } catch (SinPermisoException esperado) {
            // correcto
        }
        Usuario releido = new UsuarioDAO().findById(otro.getId());
        assertTrue(PasswordUtils.verificar("clave-otro-56", releido.getPasswordHash()));
        assertFalse(releido.isDebeCambiarPassword());
    }

    /** El bloqueo por contraseñas incorrectas queda en Logs, una sola vez (diagnóstico R2-16). */
    @Test
    public void bloqueoPorIntentosFallidos_quedaEnLogs() throws Exception {
        crear("bloqueable_logs", PasswordUtils.hashear("clave-buena-77"), true, false);
        for (int i = 0; i < 5; i++) {
            try { service.autenticar("bloqueable_logs", "mala-" + i); } catch (Exception esperado) { }
        }
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            Number n = (Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'CUENTA_BLOQUEADA'").getSingleResult();
            assertEquals(1, n.intValue());
        } finally {
            em.close();
        }
    }
}
