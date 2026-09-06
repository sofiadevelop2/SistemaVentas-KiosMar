package com.kiosco.ui;

import com.kiosco.model.Usuario;
import com.kiosco.model.CajaTurno;
import com.kiosco.service.CajaService;
import com.kiosco.service.UsuarioService;
import com.kiosco.session.SesionActual;
import com.kiosco.constants.Permisos;

import javax.swing.*;
import javax.swing.plaf.basic.BasicInternalFrameUI;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.SQLException;

public class MainWindow extends JFrame {

    private final Usuario usuarioActual;
    private final CajaService cajaService;
    private final UsuarioService usuarioService;
    
    private JDesktopPane desktopPane;

    // Colores del palette proporcionado (igual que en LoginFrame)
    private static final Color COLOR_MISTRAL = new Color(0xA3DFF1); // #A3DFF1 (fondo claro o acentos)
    private static final Color COLOR_ZEPHIR = new Color(0xFEE4B8); // #FEE4B8 (fondo suave)
    private static final Color COLOR_SOLARA = new Color(0xFFC065); // #FFC065 (botones o highlights)
    private static final Color TEXT_DARK = new Color(0x2C3E50); // Color oscuro para texto (complementario)

    public MainWindow(Usuario usuario) {
        // Usar SesionActual como fuente de verdad
        if (!SesionActual.haySesion()) {
            SesionActual.iniciar(usuario);
        }
        this.usuarioActual = SesionActual.getUsuario();
        this.cajaService = new CajaService();
        this.usuarioService = new UsuarioService();
        
        initUI();
        configurarMenuSegunRol();

        // El inicio es la primera pantalla: entrar a un escritorio vacío obliga a
        // ir a buscar al menú lo que se debería ver de entrada.
        abrirInicio();
    }

    private void initUI() {
        setTitle("Sistema de Gestión Kiosco - " + usuarioActual.getNombreCompleto());
        setSize(1200, 800);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setLocationRelativeTo(null);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cerrarSesion();
            }
        });
        
        // DesktopPane con fondo degradado similar al LoginFrame (de Zéphir a Mistral)
        desktopPane = new JDesktopPane() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2d = (Graphics2D) g;
                g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                int w = getWidth();
                int h = getHeight();
                GradientPaint gp = new GradientPaint(0, 0, COLOR_ZEPHIR, 0, h, COLOR_MISTRAL);
                g2d.setPaint(gp);
                g2d.fillRect(0, 0, w, h);
            }
        };
        add(desktopPane, BorderLayout.CENTER);

        // Mantener el form actual ocupando todo el contenedor cuando se redimensiona la ventana
        desktopPane.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                ajustarFrameActivoAlContenedor();
            }
        });

        // Sin barra de estado inferior: el usuario logueado se muestra en la esquina
        // derecha de la barra de menú (ver configurarMenuSegunRol).
    }

    /**
     * Construye el JMenuBar filtrando cada ítem según los permisos del usuario.
     *
     * Regla: un JMenuItem se agrega solo si el usuario tiene el permiso; un JMenu
     * se agrega a la barra solo si quedó con al menos un ítem. Se conservan los
     * estilos (colores/borde) y los aceleradores (F1, F2, Ctrl+Shift+L) del menú
     * original — solo se agrega el filtrado por permiso.
     *
     * Los permisos provienen de roles_permisos vía Usuario.hasPermission()
     * (PermissionManager con caché).
     */
    private void configurarMenuSegunRol() {
        JMenuBar menuBar = new JMenuBar();
        menuBar.setBackground(COLOR_MISTRAL);
        menuBar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, COLOR_SOLARA));

        // --- MENÚ INICIO — siempre visible: el panel se arma solo con lo que el
        //     usuario puede ver, así que no hay permiso que filtrar acá.
        JMenu menuInicio = new JMenu("Inicio");
        menuInicio.setForeground(TEXT_DARK);
        JMenuItem itemInicio = new JMenuItem("Ver el Inicio (F3)");
        itemInicio.setAccelerator(KeyStroke.getKeyStroke("F3"));
        itemInicio.addActionListener(e -> abrirInicio());
        menuInicio.add(itemInicio);
        menuBar.add(menuInicio);

        // --- MENÚ CAJA ---
        JMenu menuCaja = new JMenu("Caja");
        menuCaja.setForeground(TEXT_DARK);
        if (tienePermiso(Permisos.CAJA_APERTURA_CIERRE)) {
            JMenuItem item = new JMenuItem("Control de Caja (F2)");
            item.setAccelerator(KeyStroke.getKeyStroke("F2"));
            item.addActionListener(e -> abrirControlCaja());
            menuCaja.add(item);
        }
        if (tienePermiso(Permisos.CAJA_REPORTES)) {
            JMenuItem item = new JMenuItem("Historial de Caja");
            item.addActionListener(e -> abrirInternalFrame(new HistorialCajaFrame()));
            menuCaja.add(item);
        }
        if (menuCaja.getMenuComponentCount() > 0) menuBar.add(menuCaja);

        // --- MENÚ VENTAS ---
        JMenu menuVentas = new JMenu("Ventas");
        menuVentas.setForeground(TEXT_DARK);
        if (tienePermiso(Permisos.VENTAS_NUEVA)) {
            JMenuItem item = new JMenuItem("Punto de Venta (F1)");
            item.setAccelerator(KeyStroke.getKeyStroke("F1"));
            item.addActionListener(e -> abrirPuntoDeVenta());
            menuVentas.add(item);
        }
        if (tienePermiso(Permisos.VENTAS_HISTORIAL)) {
            JMenuItem item = new JMenuItem("Historial de Ventas");
            item.addActionListener(e -> abrirInternalFrame(new HistorialVentasFrame(usuarioActual)));
            menuVentas.add(item);
        }
        if (menuVentas.getMenuComponentCount() > 0) menuBar.add(menuVentas);

        // --- MENÚ PRODUCTOS ---
        JMenu menuProductos = new JMenu("Productos");
        menuProductos.setForeground(TEXT_DARK);
        if (tienePermiso(Permisos.PRODUCTOS_GESTION)) {
            JMenuItem item = new JMenuItem("Gestión de Productos");
            item.addActionListener(e -> abrirInternalFrame(new ProductManagementFrame(usuarioActual)));
            menuProductos.add(item);
        }
        if (tienePermiso(Permisos.CATEGORIAS_GESTION)) {
            JMenuItem item = new JMenuItem("Gestión de Categorías");
            item.addActionListener(e -> abrirInternalFrame(new CategoriasFrame(usuarioActual)));
            menuProductos.add(item);
        }
        if (tienePermiso(Permisos.PRODUCTOS_STOCK)) {
            JMenuItem item = new JMenuItem("Movimientos de Stock");
            item.addActionListener(e -> abrirInternalFrame(new MovimientosStockFrame(usuarioActual)));
            menuProductos.add(item);
        }
        if (menuProductos.getMenuComponentCount() > 0) menuBar.add(menuProductos);

        // --- MENÚ CLIENTES ---
        JMenu menuClientes = new JMenu("Clientes");
        menuClientes.setForeground(TEXT_DARK);
        if (tienePermiso(Permisos.CLIENTES_GESTION)) {
            JMenuItem itemClientes = new JMenuItem("Gestión de Clientes");
            itemClientes.addActionListener(e -> abrirInternalFrame(new ClientesFrame(this.usuarioActual)));
            menuClientes.add(itemClientes);

            JMenuItem itemCC = new JMenuItem("Cuentas Corrientes (Fiado)");
            itemCC.addActionListener(e -> abrirInternalFrame(new CuentasCorrientesFrame(usuarioActual)));
            menuClientes.add(itemCC);
        }
        if (menuClientes.getMenuComponentCount() > 0) menuBar.add(menuClientes);

        // --- MENÚ COMPRAS ---
        JMenu menuCompras = new JMenu("Compras");
        menuCompras.setForeground(TEXT_DARK);
        if (tienePermiso(Permisos.COMPRAS_NUEVA)) {
            JMenuItem item = new JMenuItem("Nueva Compra (Stock)");
            item.addActionListener(e -> abrirInternalFrame(new NuevaCompraFrame(usuarioActual)));
            menuCompras.add(item);
        }
        if (tienePermiso(Permisos.COMPRAS_HISTORIAL)) {
            JMenuItem item = new JMenuItem("Historial de Compras");
            item.addActionListener(e -> abrirInternalFrame(new HistorialComprasFrame(usuarioActual)));
            menuCompras.add(item);
        }
        if (menuCompras.getMenuComponentCount() > 0) menuBar.add(menuCompras);

        // --- MENÚ PROVEEDORES ---
        JMenu menuProveedores = new JMenu("Proveedores");
        menuProveedores.setForeground(TEXT_DARK);
        if (tienePermiso(Permisos.PROVEEDORES_GESTION)) {
            JMenuItem item = new JMenuItem("Gestión de Proveedores");
            item.addActionListener(e -> abrirInternalFrame(new ProveedoresFrame(usuarioActual)));
            menuProveedores.add(item);
        }
        if (tienePermiso(Permisos.CUENTAS_PAGAR)) {
            JMenuItem item = new JMenuItem("Cuentas a Pagar");
            item.addActionListener(e -> abrirInternalFrame(new CuentasPagarFrame(usuarioActual)));
            menuProveedores.add(item);
        }
        if (menuProveedores.getMenuComponentCount() > 0) menuBar.add(menuProveedores);

        // --- MENÚ REPORTES ---
        JMenu menuReportes = new JMenu("Reportes");
        menuReportes.setForeground(TEXT_DARK);
        if (tienePermiso(Permisos.REPORTES_VER)) {
            // Unificado: una sola ventana con pestañas (Ventas · Caja · Fiado · Stock · Exportación).
            JMenuItem item = new JMenuItem("Reportes");
            item.addActionListener(e -> abrirInternalFrame(new ReportesFrame(usuarioActual)));
            menuReportes.add(item);
        }
        if (menuReportes.getMenuComponentCount() > 0) menuBar.add(menuReportes);

        // --- MENÚ ADMINISTRACIÓN ---
        JMenu menuAdmin = new JMenu("Administración");
        menuAdmin.setForeground(TEXT_DARK);
        if (tienePermiso(Permisos.USUARIOS_GESTION)) {
            JMenuItem item = new JMenuItem("Usuarios");
            item.addActionListener(e -> abrirInternalFrame(new UsuariosFrame(this.usuarioActual)));
            menuAdmin.add(item);
        }
        if (tienePermiso(Permisos.AUDITORIA_VER)) {
            JMenuItem item = new JMenuItem("Auditoría / Logs");
            item.addActionListener(e -> abrirInternalFrame(new LogsActividadFrame(usuarioActual)));
            menuAdmin.add(item);
        }
        if (tienePermiso(Permisos.CONFIGURACION_SISTEMA)) {
            JMenuItem item = new JMenuItem("Configuración del Sistema");
            item.addActionListener(e -> abrirInternalFrame(new ConfiguracionFrame(usuarioActual)));
            menuAdmin.add(item);
        }
        if (menuAdmin.getMenuComponentCount() > 0) menuBar.add(menuAdmin);

        // --- MENÚ SESIÓN (Logout) — siempre visible ---
        JMenu menuSesion = new JMenu("Sesión");
        menuSesion.setForeground(TEXT_DARK);
        JMenuItem itemCerrarSesion = new JMenuItem("Cerrar Sesión");
        itemCerrarSesion.setAccelerator(KeyStroke.getKeyStroke("ctrl shift L"));
        itemCerrarSesion.addActionListener(e -> cerrarSesion());
        menuSesion.add(itemCerrarSesion);
        menuBar.add(menuSesion);

        // FIX 5: barra de menú más legible y con más espacio entre ítems
        Font menuFont = new Font("Segoe UI", Font.PLAIN, 14);
        for (int i = 0; i < menuBar.getMenuCount(); i++) {
            JMenu mm = menuBar.getMenu(i);
            if (mm != null) {
                mm.setFont(menuFont);
                mm.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 10, 4, 10));
            }
        }

        // Usuario logueado en la esquina derecha de la barra de menú
        menuBar.add(javax.swing.Box.createHorizontalGlue());
        JLabel lblUsuarioMenu = new JLabel(usuarioActual.getUsername() + "  -  " +
            (usuarioActual.getRol() != null ? usuarioActual.getRol().getNombre() : "N/A") + "   ");
        lblUsuarioMenu.setForeground(TEXT_DARK);
        lblUsuarioMenu.setFont(new Font("Segoe UI", Font.BOLD, 12));
        menuBar.add(lblUsuarioMenu);

        setJMenuBar(menuBar);
    }

    /**
     * Atajo interno para no repetir usuarioActual en cada llamada.
     * Delega a PermissionManager vía Usuario.hasPermission().
     */
    private boolean tienePermiso(String permiso) {
        return usuarioActual != null && usuarioActual.hasPermission(permiso);
    }


    private void abrirPuntoDeVenta() {
        try {
            if (!cajaService.isCajaAbierta()) {
                int resp = JOptionPane.showConfirmDialog(this, 
                    "La caja está cerrada. ¿Desea abrirla ahora?", 
                    "Caja Cerrada", JOptionPane.YES_NO_OPTION);
                if (resp == JOptionPane.YES_OPTION) abrirControlCaja();
                return;
            }
        } catch (SQLException e) {
            com.kiosco.util.UiErrores.carga(this, "el estado de la caja", e);
        }
        abrirInternalFrame(new PointOfSaleFrame(usuarioActual));
    }

    public void abrirControlCaja() {
        JInternalFrame frame = new JInternalFrame("Control de Caja", true, true, true, true);
        frame.putClientProperty("kiosco.modulo", "Caja");
        frame.setContentPane(new ControlCajaPanel(usuarioActual));
        frame.setSize(850, 650);
        abrirInternalFrame(frame);
    }

    /**
     * Lleva al usuario a Cuentas a Pagar desde otra pantalla.
     *
     * Existe para que el diálogo de retiro de caja pueda ofrecer el camino
     * correcto cuando alguien iba a sacar plata para pagarle a un proveedor:
     * ese retiro movía el efectivo sin descontar el saldo de la factura.
     */
    public void abrirCuentasAPagar() {
        abrirInternalFrame(new CuentasPagarFrame(usuarioActual));
    }

    // ── Navegación desde la pantalla de inicio ──────────────────────────────
    //
    // Cada tarjeta del inicio ofrece el salto a la pantalla donde se actúa. Son
    // los MISMOS destinos que arma el menú; la tarjeta decide cuál ofrecer según
    // el permiso, igual que se decide ahí si el ítem se agrega o no.

    public void abrirInicio() {
        abrirInternalFrame(new InicioFrame(usuarioActual, this));
    }

    public void abrirProductos() {
        abrirInternalFrame(new ProductManagementFrame(usuarioActual));
    }

    public void abrirMovimientosStock() {
        abrirInternalFrame(new MovimientosStockFrame(usuarioActual));
    }

    public void abrirHistorialVentas() {
        abrirInternalFrame(new HistorialVentasFrame(usuarioActual));
    }

    public void abrirCuentasCorrientes() {
        abrirInternalFrame(new CuentasCorrientesFrame(usuarioActual));
    }

    public void abrirHistorialCompras() {
        abrirInternalFrame(new HistorialComprasFrame(usuarioActual));
    }

    private void abrirInternalFrame(JInternalFrame frame) {
        // Requisito: al abrir un form se cierra el anterior
        for (JInternalFrame f : desktopPane.getAllFrames()) {
            try {
                f.dispose();
            } catch (Exception ignored) {
            }
        }

        configurarComoVistaPrincipal(frame);
        com.kiosco.util.Theme.styleButtonsByText(frame); // tema AMELIA: estila los botones del frame
        com.kiosco.util.Theme.normalizeFonts(frame);     // tipografía uniforme (Segoe UI)
        desktopPane.add(frame);
        ajustarFrameAlContenedor(frame);

        frame.setVisible(true);
        try {
            frame.setSelected(true);
        } catch (java.beans.PropertyVetoException e) {
        }
    }

    private void configurarComoVistaPrincipal(JInternalFrame frame) {
        if (!Boolean.TRUE.equals(frame.getClientProperty("kiosco.headerWrapped"))) {
            Container originalContent = frame.getContentPane();
            JPanel wrapper = new JPanel(new BorderLayout());
            String modulo = (String) frame.getClientProperty("kiosco.modulo");
            if (modulo == null || modulo.isBlank()) {
                modulo = inferirModulo(frame);
            }
            String headerText = (modulo != null && !modulo.isBlank())
                ? ("  " + modulo)
                : ("  " + frame.getTitle());
            JLabel header = new JLabel(headerText);
            header.setFont(new Font("Segoe UI", Font.BOLD, 16));
            header.setForeground(TEXT_DARK);
            header.setBackground(COLOR_ZEPHIR); // Usando Zéphir para fondo de header
            header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, COLOR_SOLARA)); // Borde con Solara
            header.setOpaque(true);
            wrapper.add(header, BorderLayout.NORTH);
            wrapper.add(originalContent, BorderLayout.CENTER);
            frame.setContentPane(wrapper);
            frame.putClientProperty("kiosco.headerWrapped", Boolean.TRUE);
        }

        // Quitar min/max/cerrar y la barra de título (para que se vea como pantalla completa dentro del Main)
        frame.setClosable(false);
        frame.setIconifiable(false);
        frame.setMaximizable(false);
        frame.setResizable(false);

        frame.setBorder(null);
        // Intentar quitar la barra de título de forma segura
        try {
            BasicInternalFrameUI ui = (BasicInternalFrameUI) frame.getUI();
            if (ui != null) {
                ui.setNorthPane(null);
            }
        } catch (Exception ex) {
            // Si falla, solo quitamos borde y dejamos sin título
            frame.putClientProperty("JInternalFrame.isPalette", Boolean.TRUE);
        }
    }

    private String inferirModulo(JInternalFrame frame) {
        if (frame instanceof PointOfSaleFrame || frame instanceof HistorialVentasFrame) {
            return "Ventas";
        }

        if (frame instanceof ProductManagementFrame) {
            return "Productos";
        }

        if (frame instanceof MovimientosStockFrame) {
            return "Movimientos de Stock";
        }

        if (frame instanceof CategoriasFrame) {
            return "Categorías";
        }

        if (frame instanceof ProveedoresFrame) {
            return "Proveedores";
        }

        if (frame instanceof HistorialComprasFrame) {
            return "Historial de Compras";
        }

        if (frame instanceof NuevaCompraFrame) {
            return "Compras";
        }

        if (frame instanceof HistorialCajaFrame) {
            return "Historial de Caja";
        }

        if (frame instanceof ClientesFrame) {
            return "Clientes";
        }

        if (frame instanceof CuentasCorrientesFrame) {
            return "Cuentas Corrientes";
        }

        if (frame instanceof CuentasPagarFrame) {
            return "Cuentas a Pagar Proveedores";
        }

        if (frame instanceof UsuariosFrame) {
            return "Usuarios";
        }

        if (frame instanceof LogsActividadFrame) {
            return "Logs";
        }

        return null;
    }

    private void ajustarFrameAlContenedor(JInternalFrame frame) {
        Dimension size = desktopPane.getSize();
        frame.setLocation(0, 0);
        frame.setSize(size);
    }

    private void ajustarFrameActivoAlContenedor() {
        JInternalFrame[] frames = desktopPane.getAllFrames();
        if (frames.length == 0) return;

        // Como siempre dejamos uno solo abierto, tomamos el primero
        ajustarFrameAlContenedor(frames[0]);
    }


    private void cerrarSesion() {
        // Verificar caja abierta antes de permitir logout
        try {
            CajaTurno turnoAbierto = cajaService.getTurnoActivo();
            if (turnoAbierto != null) {
                JOptionPane.showMessageDialog(this,
                    "Debe cerrar la caja antes de cerrar sesión.",
                    "Caja abierta",
                    JOptionPane.WARNING_MESSAGE);
                return;
            }
        } catch (Exception e) {
            com.kiosco.util.UiErrores.carga(this, "el estado de la caja", e);
        }

        // Cerrar todos los frames hijos primero (dispara windowClosed → desuscribe listeners)
        cerrarFramesHijos();

        // Cerrar sesión centralizada
        SesionActual.cerrar();

        dispose();
        SwingUtilities.invokeLater(() -> new LoginFrame(usuarioService).setVisible(true));
    }

    private void cerrarFramesHijos() {
        // Obtener todos los frames abiertos
        for (Window window : Window.getWindows()) {
            if (window != this && window.isVisible()) {
                window.dispose(); // dispara windowClosed → desuscribe el listener
            }
        }
    }
}
