package com.kiosco.ui;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import javax.persistence.EntityManager;
import javax.swing.JTabbedPane;
import javax.swing.JTable;

import org.junit.BeforeClass;
import org.junit.Test;

import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.util.PasswordUtils;

/**
 * Pruebas de la pantalla de Reportes: que Exportar e Imprimir actúen sobre la tabla de la
 * pestaña y subpestaña que el usuario está viendo (y no sobre otra). Usa H2, la base en
 * memoria de las pruebas. Se accede por reflexión a los campos privados porque el método
 * que elige la tabla no es público.
 */
public class ReportesFrameTest {

    private static final int ROL_ADMIN = 1;

    /** Activa el perfil de pruebas: el sistema se conecta a H2 en memoria en vez de MySQL. */
    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    private Usuario crearAdmin() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("DELETE FROM auditoria").executeUpdate();
            em.createNativeQuery("DELETE FROM usuarios WHERE username = 'admin_rep'").executeUpdate();
            Usuario u = new Usuario();
            u.setUsername("admin_rep");
            u.setPasswordHash(PasswordUtils.hashear("x"));
            u.setNombre("Test");
            u.setApellido("Reportes");
            u.setRol(em.find(Rol.class, ROL_ADMIN));
            u.setActivo(true);
            u.setDebeCambiarPassword(false);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    private static Object campo(Object o, String nombre) throws Exception {
        Field f = ReportesFrame.class.getDeclaredField(nombre);
        f.setAccessible(true);
        return f.get(o);
    }

    private static JTable tablaActual(ReportesFrame frame) throws Exception {
        Method m = ReportesFrame.class.getDeclaredMethod("getTablaActual");
        m.setAccessible(true);
        return (JTable) m.invoke(frame);
    }

    /**
     * Cada subpestaña de Ventas (día, forma de pago, vendedor, categoría, producto) debe
     * exportar su propia tabla; Stock y Exportación, que tienen botones propios, no devuelven tabla.
     */
    @Test
    public void getTablaActual_sigueLaPestaniaVisible() throws Exception {
        ReportesFrame frame = new ReportesFrame(crearAdmin());
        JTabbedPane tabs = (JTabbedPane) campo(frame, "tabs");
        JTabbedPane tabsVentas = (JTabbedPane) campo(frame, "tabsVentas");

        tabs.setSelectedIndex(ReportesFrame.TAB_VENTAS);
        String[] esperadas = {"tblVentasDia", "tblVentasFormaPago", "tblVentasVendedor",
                              "tblVentasCategoria", "tblVentasProducto"};
        for (int i = 0; i < esperadas.length; i++) {
            tabsVentas.setSelectedIndex(i);
            assertSame("Subpestaña " + i + " de Ventas", campo(frame, esperadas[i]), tablaActual(frame));
        }

        tabs.setSelectedIndex(ReportesFrame.TAB_CAJA);
        assertSame(campo(frame, "tblCaja"), tablaActual(frame));

        tabs.setSelectedIndex(3);
        assertSame("Rentabilidad", campo(frame, "tblRentProducto"), tablaActual(frame));

        tabs.setSelectedIndex(4);
        assertNull("Stock tiene sus propios botones", tablaActual(frame));
        tabs.setSelectedIndex(5);
        assertNull("Exportación tiene sus propios botones", tablaActual(frame));
    }
}
