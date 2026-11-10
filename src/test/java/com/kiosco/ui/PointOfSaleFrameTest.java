package com.kiosco.ui;

import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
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
import java.util.List;

import static org.junit.Assert.*;

/**
 * Test de PointOfSaleFrame (pantalla de venta, POS = punto de venta, donde la cajera arma el
 * carrito y cobra): venta completa de punta a punta manejando la pantalla real, igual que
 * LoginFrameTest. Usa H2 (base de datos en memoria) con -Dkiosco.env=test.
 *
 * Escenario: antes de cada test se vacían las tablas; el test crea un administrador, un producto
 * con stock y abre un turno de caja (sin caja abierta el sistema no deja vender).
 *
 * Camino feliz: buscar un producto por nombre único y Enter (lo agrega directo,
 * sin pasar por el popup de autocompletar cuando hay un solo resultado), cobrar
 * sin elegir método de pago (cobrar() usa EFECTIVO por el total completo cuando
 * no hay ninguno activo) y confirmar que la venta quedó registrada en la base.
 */
public class PointOfSaleFrameTest {

    /** Id del rol administrador en la tabla roles. */
    private static final int ROL_ADMIN = 1;

    /** Activa el perfil de pruebas: el sistema se conecta a H2 en memoria en vez de MySQL. */
    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /**
     * Vacía las tablas en orden de dependencia (primero las hijas, con claves foráneas hacia las
     * demás) y deja sólo los tres roles base.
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

    /** Inserta un producto activo que controla stock (sin vencimiento), con el precio y el stock indicados. */
    private Producto crearProducto(String nombre, BigDecimal precio, int stock) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto p = new Producto();
            p.setNombre(nombre);
            p.setPrecioVenta(precio);
            p.setStockActual(stock);
            p.setControlaStock(true);
            p.setControlaVencimiento(false);
            p.setActivo(true);
            em.persist(p);
            em.getTransaction().commit();
            return p;
        } finally {
            em.close();
        }
    }

    /** Recorre el árbol de componentes y devuelve todos los de un tipo. */
    private static <T> List<T> find(Container root, Class<T> tipo) {
        List<T> out = new ArrayList<>();
        for (Component c : root.getComponents()) {
            if (tipo.isInstance(c)) out.add(tipo.cast(c));
            if (c instanceof Container) out.addAll(find((Container) c, tipo));
        }
        return out;
    }

    /** Espera (bombeando el EDT) hasta que la condición se cumpla o venza el timeout. */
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

    /**
     * Busca, entre las ventanas abiertas, la primera NUEVA (no presente en
     * `antes`) que coincida con el tipo dado. El filtro por "nueva" importa al
     * correr toda la suite: Surefire (ejecutor de tests de Maven) comparte la JVM
     * y el EDT (hilo de eventos de Swing) entre clases de test, y sin el filtro
     * podría tomarse una ventana vieja de otra clase en vez del diálogo esperado.
     */
    private <T extends Window> T esperarVentana(Class<T> tipo, java.util.Set<Window> antes, long timeoutMs) throws Exception {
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

    // ── Test ─────────────────────────────────────────────────────────────────

    /**
     * Venta completa: se busca un producto, se cobra sin elegir método de pago y la venta queda
     * guardada por el total del producto (efectivo por defecto); el carrito se vacía para la
     * próxima venta. Verifica que la pantalla, el servicio de ventas y la base trabajan juntos.
     */
    @Test
    public void ventaCompleta_productoUnico_pagoEfectivo_quedaRegistrada() throws Exception {
        // Preparar: administrador, producto de $1500 con stock 10 y caja abierta.
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_pos_test");
        Producto producto = crearProducto("Gaseosa 1.5L Test", new BigDecimal("1500.00"), 10);
        // VentaService.procesarVentaCompleta exige un turno de caja abierto
        // ("Debe abrir la caja antes de registrar ventas").
        new CajaService().abrirCaja(admin, new BigDecimal("5000.00"));

        PointOfSaleFrame[] holder = new PointOfSaleFrame[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = new PointOfSaleFrame(admin));
        PointOfSaleFrame frame = holder[0];

        try {
            // Al no estar dentro de un JDesktopPane real, el JInternalFrame no
            // es "displayable" por sí solo; igual se puede operar sobre sus
            // componentes y su estado interno (presenter), que es lo que importa acá.
            // De los JTextField de la pantalla (cliente, producto, descuento %),
            // el primero con ActionListener propio es txtBuscarProd (Enter agrega
            // el producto); el del descuento también tiene uno, pero está después,
            // en la columna de cobro.
            List<JTextField> campos = find(frame, JTextField.class);
            JTextField txtBuscarProd = campos.stream()
                .filter(t -> !(t instanceof JPasswordField))
                .filter(t -> t.getActionListeners().length > 0)
                .findFirst()
                .orElseThrow(() -> new AssertionError("No se encontró el campo de búsqueda de producto"));

            // recomputarEstado() agrega el total al texto del botón ("COBRAR · $0.00"),
            // por lo que se lo busca por prefijo y no por igualdad.
            JButton btnCobrar = find(frame, JButton.class).stream()
                .filter(b -> b.getText() != null && b.getText().startsWith("COBRAR"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No se encontró el botón COBRAR"));

            // 1. Buscar el producto por nombre único y confirmar con Enter
            //    (dispara buscarProductoUI(true), que agrega directo cuando hay 1 resultado).
            SwingUtilities.invokeAndWait(() -> {
                txtBuscarProd.setText("Gaseosa 1.5L Test");
                for (java.awt.event.ActionListener l : txtBuscarProd.getActionListeners()) {
                    l.actionPerformed(new java.awt.event.ActionEvent(txtBuscarProd, 0, ""));
                }
            });

            boolean[] carritoTieneUnItem = new boolean[1];
            SwingUtilities.invokeAndWait(() -> carritoTieneUnItem[0] =
                find(frame, JLabel.class).stream().anyMatch(l -> "Items: 1".equals(l.getText())));
            assertTrue("El carrito debería tener 1 ítem tras buscar y confirmar el producto",
                carritoTieneUnItem[0]);

            // 2. Elegir Efectivo (sugiere el total) y cobrar. El ticket y el aviso de "Venta
            //    registrada" se abren con invokeLater, así que el clic vuelve enseguida.
            clicEnFormaDePago(frame, com.kiosco.constants.FormaPago.EFECTIVO);
            SwingUtilities.invokeAndWait(btnCobrar::doClick);

            // 3. Esperar a que la vista se reinicie: es la señal de que la venta terminó.
            esperar(() -> find(frame, JLabel.class).stream().anyMatch(l -> "Items: 0".equals(l.getText())), 5000);

            // 4. No se espera TicketPreviewDialog: TicketTexto.armar() lee
            //    la configuración del negocio vía ConfiguracionDAO (DAO = clase de
            //    acceso a datos), que usa SQL nativo de MySQL (ON DUPLICATE KEY
            //    UPDATE) no soportado por H2. VentaService.construirTextoTicket
            //    atrapa esa excepción y devuelve null a propósito (el ticket es
            //    accesorio y no revierte la venta), y mostrarTicket(null) no abre
            //    ninguna ventana; esperarla dejaría el test colgado.

            // 5. La venta quedó en la base, y la vista se resetea para la próxima.
            EntityManager em = HibernateUtil.getEntityManager();
            List<Venta> ventas;
            try {
                // JOIN FETCH: getTotalFinal() recorre detalles, que es lazy —
                // sin esto, la colección queda sin inicializar al cerrar el EM.
                ventas = em.createQuery(
                    "SELECT DISTINCT v FROM Venta v LEFT JOIN FETCH v.detalles", Venta.class)
                    .getResultList();
            } finally {
                em.close();
            }
            assertEquals(1, ventas.size());
            assertEquals(new BigDecimal("1500.00"), ventas.get(0).getTotalFinal().setScale(2));

            boolean[] carritoVacio = new boolean[1];
            SwingUtilities.invokeAndWait(() -> carritoVacio[0] =
                find(frame, JLabel.class).stream().anyMatch(l -> "Items: 0".equals(l.getText())));
            assertTrue("El carrito debería quedar vacío tras cobrar (resetearVista)", carritoVacio[0]);
        } finally {
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }

    /**
     * El monto que sugiere el sistema para una forma de pago (y que nadie tipeó a mano) se
     * reajusta solo: al quitar otra forma y al cambiar el monto de otra. Antes Fiado quedaba
     * con el faltante viejo hasta que se lo volvía a tocar.
     */
    @Test
    public void montoSugerido_seReajustaAlQuitarOCambiarOtraForma() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_pos_montos");
        crearProducto("Galletitas Test Montos", new BigDecimal("1500.00"), 10);
        com.kiosco.model.Cliente cliente = new com.kiosco.model.Cliente();
        cliente.setNombre("Cliente");
        cliente.setApellido("Montos");
        cliente.setDocumento("30111222");
        cliente.setTelefono("1155554444");
        cliente.setActivo(true);
        cliente = new com.kiosco.service.ClienteService().save(cliente, admin);
        com.kiosco.model.Cliente elegido = cliente;

        PointOfSaleFrame[] holder = new PointOfSaleFrame[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = new PointOfSaleFrame(admin));
        PointOfSaleFrame frame = holder[0];
        try {
            JTextField txtBuscarProd = find(frame, JTextField.class).stream()
                .filter(t -> !(t instanceof JPasswordField))
                .filter(t -> t.getActionListeners().length > 0)
                .findFirst().orElseThrow(() -> new AssertionError("Sin campo de producto"));
            java.lang.reflect.Method elegirCliente =
                PointOfSaleFrame.class.getDeclaredMethod("seleccionarClienteDelPopup", com.kiosco.model.Cliente.class);
            elegirCliente.setAccessible(true);
            SwingUtilities.invokeAndWait(() -> {
                txtBuscarProd.setText("Galletitas Test Montos");
                for (java.awt.event.ActionListener l : txtBuscarProd.getActionListeners()) {
                    l.actionPerformed(new java.awt.event.ActionEvent(txtBuscarProd, 0, ""));
                }
                try { elegirCliente.invoke(frame, elegido); } catch (Exception e) { throw new RuntimeException(e); }
            });

            // Efectivo $500 tipeado a mano; Fiado sugiere el faltante.
            clicEnFormaDePago(frame, com.kiosco.constants.FormaPago.EFECTIVO);
            SwingUtilities.invokeAndWait(() -> montoDe(frame, com.kiosco.constants.FormaPago.EFECTIVO).setText("500"));
            clicEnFormaDePago(frame, com.kiosco.constants.FormaPago.CUENTA_CORRIENTE);
            assertEquals("1000.00", textoDe(frame, com.kiosco.constants.FormaPago.CUENTA_CORRIENTE));

            // Cambiar el efectivo reajusta el fiado sugerido.
            SwingUtilities.invokeAndWait(() -> montoDe(frame, com.kiosco.constants.FormaPago.EFECTIVO).setText("600"));
            assertEquals("900.00", textoDe(frame, com.kiosco.constants.FormaPago.CUENTA_CORRIENTE));

            // Quitar el efectivo deja al fiado cubriendo todo el total.
            clicEnFormaDePago(frame, com.kiosco.constants.FormaPago.EFECTIVO);
            assertEquals("1500.00", textoDe(frame, com.kiosco.constants.FormaPago.CUENTA_CORRIENTE));
        } finally {
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }

    /**
     * Se carga el carrito y se espera a que el cliente diga con qué paga: ninguna forma viene
     * marcada y COBRAR queda apagado, pidiendo elegir una. Al tocar Efectivo, sugiere el total y
     * COBRAR se habilita. Además, el carrito muestra arriba el último producto agregado.
     */
    @Test
    public void sinFormaDePago_cobrarApagadoHastaElegir_yUltimoProductoArriba() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_pos_efectivo");
        crearProducto("Turron Test Efectivo", new BigDecimal("800.00"), 10);
        crearProducto("Chicle Test Ultimo", new BigDecimal("200.00"), 10);
        PointOfSaleFrame[] holder = new PointOfSaleFrame[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = new PointOfSaleFrame(admin));
        PointOfSaleFrame frame = holder[0];
        try {
            JTextField txtBuscarProd = find(frame, JTextField.class).stream()
                .filter(t -> !(t instanceof JPasswordField))
                .filter(t -> t.getActionListeners().length > 0 && t.getColumns() == 0)
                .findFirst().orElseThrow(() -> new AssertionError("Sin campo de producto"));
            JButton cobrar = find(frame, JButton.class).stream()
                .filter(b -> b.getText() != null && b.getText().startsWith("COBRAR"))
                .findFirst().orElseThrow(() -> new AssertionError("No se encontró COBRAR"));
            for (String nombre : new String[]{"Turron Test Efectivo", "Chicle Test Ultimo"}) {
                SwingUtilities.invokeAndWait(() -> {
                    txtBuscarProd.setText(nombre);
                    for (java.awt.event.ActionListener l : txtBuscarProd.getActionListeners()) {
                        l.actionPerformed(new java.awt.event.ActionEvent(txtBuscarProd, 0, ""));
                    }
                });
            }

            // El último agregado (Chicle) es la primera fila del carrito.
            String[] primero = new String[1];
            SwingUtilities.invokeAndWait(() -> {
                try {
                    java.lang.reflect.Field f = PointOfSaleFrame.class.getDeclaredField("pCarritoRows");
                    f.setAccessible(true);
                    JPanel filas = (JPanel) f.get(frame);
                    primero[0] = find((Container) filas.getComponent(0), JLabel.class).get(0).getText();
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            assertEquals("Chicle Test Ultimo", primero[0]);

            boolean[] habilitado = new boolean[1];
            SwingUtilities.invokeAndWait(() -> habilitado[0] = cobrar.isEnabled());
            assertFalse("Sin forma de pago COBRAR debería quedar apagado", habilitado[0]);
            boolean[] pide = new boolean[1];
            SwingUtilities.invokeAndWait(() -> pide[0] = find(frame, JLabel.class).stream()
                .anyMatch(l -> "Elegí una forma de pago".equals(l.getText())));
            assertTrue("Debería pedir que se elija una forma de pago", pide[0]);

            clicEnFormaDePago(frame, com.kiosco.constants.FormaPago.EFECTIVO);
            assertEquals("1000.00", textoDe(frame, com.kiosco.constants.FormaPago.EFECTIVO));
            SwingUtilities.invokeAndWait(() -> habilitado[0] = cobrar.isEnabled());
            assertTrue("Con Efectivo elegido por el total se debería poder cobrar", habilitado[0]);
        } finally {
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }

    /** Aprieta el botón de esa forma de pago (lo activa o lo quita). */
    @SuppressWarnings("unchecked")
    private static void clicEnFormaDePago(PointOfSaleFrame frame, String forma) throws Exception {
        java.lang.reflect.Field f = PointOfSaleFrame.class.getDeclaredField("botonesMetodo");
        f.setAccessible(true);
        JToggleButton boton = ((java.util.Map<String, JToggleButton>) f.get(frame)).get(forma);
        SwingUtilities.invokeAndWait(boton::doClick);
    }

    /** Campo de monto de una forma de pago activa. */
    @SuppressWarnings("unchecked")
    private static JTextField montoDe(PointOfSaleFrame frame, String forma) {
        try {
            java.lang.reflect.Field f = PointOfSaleFrame.class.getDeclaredField("metodosActivos");
            f.setAccessible(true);
            Object metodo = ((java.util.Map<String, Object>) f.get(frame)).get(forma);
            java.lang.reflect.Field campo = metodo.getClass().getDeclaredField("txtMonto");
            campo.setAccessible(true);
            return (JTextField) campo.get(metodo);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static String textoDe(PointOfSaleFrame frame, String forma) throws Exception {
        String[] texto = new String[1];
        SwingUtilities.invokeAndWait(() -> texto[0] = montoDe(frame, forma).getText());
        return texto[0];
    }

    /**
     * El botón COBRAR ocupa todo el ancho de la zona derecha, así el total entra completo.
     * Antes, dentro de un BoxLayout con alineaciones distintas, se dibujaba desde la mitad del
     * panel y el total quedaba cortado ("COBRAR · $...").
     */
    @Test
    public void cobrar_ocupaTodoElAnchoDeLaZonaDerecha() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_pos_ancho");
        PointOfSaleFrame[] holder = new PointOfSaleFrame[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = new PointOfSaleFrame(admin));
        PointOfSaleFrame frame = holder[0];
        // Se monta en una ventana real (como en MainWindow) para que Swing calcule los tamaños.
        JFrame ventana = new JFrame();
        try {
            int[] anchos = new int[2];
            SwingUtilities.invokeAndWait(() -> {
                JDesktopPane escritorio = new JDesktopPane();
                ventana.setContentPane(escritorio);
                ventana.setSize(1400, 800);
                escritorio.add(frame);
                frame.setBounds(0, 0, 1380, 760);
                frame.setVisible(true);
                ventana.setVisible(true);
                ventana.validate();
                JButton cobrar = find(frame, JButton.class).stream()
                    .filter(b -> b.getText() != null && b.getText().startsWith("COBRAR"))
                    .findFirst().orElseThrow(() -> new AssertionError("No se encontró COBRAR"));
                anchos[0] = cobrar.getWidth();
                anchos[1] = cobrar.getParent().getWidth() - cobrar.getParent().getInsets().left
                    - cobrar.getParent().getInsets().right;
            });
            assertTrue("COBRAR debería tener ancho visible", anchos[0] > 0);
            assertEquals("COBRAR debería ocupar todo el ancho de la zona derecha", anchos[1], anchos[0]);
        } finally {
            SwingUtilities.invokeAndWait(ventana::dispose);
        }
    }
}
