package com.kiosco.ui;

import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;
import com.kiosco.session.SesionActual;
import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.sql.SQLException;
import java.util.Arrays;
import javax.imageio.ImageIO;

public class LoginFrame extends JFrame {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(LoginFrame.class);

    private JTextField txtUser;
    private JPasswordField txtPass;
    private JButton btnLogin;
    private final UsuarioService usuarioService;

    // Colores del palette proporcionado
    private static final Color COLOR_MISTRAL = new Color(0xA3DFF1); // #A3DFF1 (fondo claro o acentos)
    private static final Color COLOR_ZEPHIR = new Color(0xFEE4B8); // #FEE4B8 (fondo suave)
    private static final Color COLOR_SOLARA = new Color(0xFFC065); // #FFC065 (botones o highlights)
    private static final Color COLOR_PULPE = new Color(0xFFA43A); // #FFA43A (títulos o acentos fuertes)
    private static final Color TEXT_DARK = new Color(0x2C3E50); // Color oscuro para texto (complementario)

    // Constructor con Inyección de Dependencias
    public LoginFrame(UsuarioService usuarioService) {
        super("Acceso a kiosMar");
        this.usuarioService = usuarioService;
        initUI();
        setupEvents();
    }

    public static void main(String[] args) {
        // 1. Establecer el Look & Feel del Sistema (opcional, para estética nativa)
        try {
            javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ex) {
            java.util.logging.Logger.getLogger(LoginFrame.class.getName()).log(java.util.logging.Level.SEVERE, null, ex);
        }
        // Tema visual KiosMar (paleta global) — después del L&F, antes de crear ventanas
        com.kiosco.util.Theme.install();

        // 2. Iniciar la aplicación en el Event Dispatch Thread (EDT)
        javax.swing.SwingUtilities.invokeLater(() -> {
            // 3. Inyectar la dependencia manualmente para la ejecución de prueba
            com.kiosco.service.UsuarioService usuarioService = new com.kiosco.service.UsuarioService();
            new LoginFrame(usuarioService).setVisible(true);
        });
    }

    private void initUI() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);

        // Panel principal con fondo degradado para un look moderno (de Zéphir a Mistral)
        JPanel panel = new JPanel() {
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
        panel.setLayout(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(30, 30, 30, 30)); // Más padding para aire moderno
        
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(15, 15, 15, 15); // Espaciado más amplio
        gbc.fill = GridBagConstraints.HORIZONTAL;

        // Nombre y logo del local desde la configuración
        com.kiosco.service.ConfiguracionService cfg = new com.kiosco.service.ConfiguracionService();
        String nombreNegocio = cfg.getString("nombre_negocio", "kiosMar");
        String logoPath = cfg.getString("logo_path", "");
        setTitle("Acceso a " + nombreNegocio);

        int y = 0;

        // Logo (si está configurado y el archivo existe)
        JLabel lblLogo = cargarLogo(logoPath);
        if (lblLogo != null) {
            gbc.gridx = 0; gbc.gridy = y++; gbc.gridwidth = 2; gbc.weightx = 0;
            panel.add(lblLogo, gbc);
        }

        // Título = nombre del local
        JLabel lblTitulo = new JLabel(nombreNegocio);
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 32)); // Fuente más grande
        lblTitulo.setForeground(COLOR_PULPE);
        lblTitulo.setHorizontalAlignment(SwingConstants.CENTER);
        gbc.gridx = 0; gbc.gridy = y++; gbc.gridwidth = 2; gbc.weightx = 0;
        panel.add(lblTitulo, gbc);

        // Campos de entrada con bordes redondeados y fondo claro
        gbc.gridwidth = 1;

        gbc.gridx = 0; gbc.gridy = y; gbc.weightx = 0;
        JLabel lblUser = new JLabel("Usuario:");
        lblUser.setForeground(TEXT_DARK);
        panel.add(lblUser, gbc);

        txtUser = new JTextField(16);
        txtUser.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(COLOR_SOLARA, 1, true), // Borde redondeado
            BorderFactory.createEmptyBorder(5, 10, 5, 10)
        ));
        txtUser.setBackground(Color.WHITE);
        gbc.gridx = 1; gbc.gridy = y++; gbc.weightx = 1.0; // Permitir que el campo se expanda horizontalmente
        panel.add(txtUser, gbc);

        gbc.gridx = 0; gbc.gridy = y; gbc.weightx = 0;
        JLabel lblPass = new JLabel("Contraseña:");
        lblPass.setForeground(TEXT_DARK);
        panel.add(lblPass, gbc);

        txtPass = new JPasswordField(16);
        txtPass.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(COLOR_SOLARA, 1, true),
            BorderFactory.createEmptyBorder(5, 10, 5, 10)
        ));
        txtPass.setBackground(Color.WHITE);
        gbc.gridx = 1; gbc.gridy = y++; gbc.weightx = 1.0; // Permitir que el campo se expanda horizontalmente
        panel.add(txtPass, gbc);

        // Botón de ingreso con estilo moderno: redondeado, sombra ligera
        btnLogin = new JButton("INGRESAR") {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getBackground());
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 20, 20); // Redondeado
                super.paintComponent(g2);
                g2.dispose();
            }
        };
        btnLogin.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnLogin.setBackground(COLOR_SOLARA);
        btnLogin.setForeground(Color.WHITE);
        btnLogin.setFont(new Font("Segoe UI", Font.BOLD, 14));
        btnLogin.setFocusPainted(false);
        btnLogin.setBorderPainted(false);
        btnLogin.setContentAreaFilled(false); // Para custom paint
        btnLogin.setOpaque(false);
        
        gbc.gridx = 0; gbc.gridy = y; gbc.gridwidth = 2; gbc.weightx = 0;
        gbc.ipady = 15; // Más alto para look moderno
        panel.add(btnLogin, gbc);

        add(panel);
        pack();                       // tamaño según contenido (incluye logo si hay)
        setLocationRelativeTo(null);
    }

    /** Carga el logo escalado (máx 180x100) si la ruta existe; null si no hay logo válido. */
    private JLabel cargarLogo(String logoPath) {
        if (logoPath == null || logoPath.trim().isEmpty()) return null;
        File f = new File(logoPath.trim());
        if (!f.isFile()) return null;

        BufferedImage original;
        try {
            original = ImageIO.read(f);
        } catch (Exception ex) {
            return null;
        }
        if (original == null) return null;

        int iw = original.getWidth(), ih = original.getHeight();
        if (iw <= 0 || ih <= 0) return null;
        double scale = Math.min(180.0 / iw, 100.0 / ih);
        if (scale > 1) scale = 1; // no agrandar
        int nw = Math.max(1, (int) Math.round(iw * scale));
        int nh = Math.max(1, (int) Math.round(ih * scale));

        BufferedImage scaled = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = scaled.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(original, 0, 0, nw, nh, null);
        g.dispose();

        JLabel l = new JLabel(new ImageIcon(scaled));
        l.setHorizontalAlignment(SwingConstants.CENTER);
        return l;
    }

    private void setupEvents() {
        btnLogin.addActionListener(e -> executeLogin());

        KeyAdapter enterKey = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) executeLogin();
            }
        };
        txtUser.addKeyListener(enterKey);
        txtPass.addKeyListener(enterKey);
        
        // Foco inicial en el campo de usuario
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowOpened(java.awt.event.WindowEvent e) {
                txtUser.requestFocus();
            }
        });
    }

    // Dentro de LoginFrame
    private void executeLogin() {
        String user = txtUser.getText();
        String pass = new String(txtPass.getPassword());

        // Validar campos vacíos
        if (user.trim().isEmpty() || pass.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                "Por favor ingrese usuario y contraseña.",
                "Campos incompletos",
                JOptionPane.WARNING_MESSAGE);
            return;
        }

        setLoading(true);

        SwingUtilities.invokeLater(() -> {
            try {
                // Usar nuevo método con verificación BCrypt
                Usuario usuario = usuarioService.autenticar(user, pass);

                if (usuario != null) {
                    // Cambio obligatorio ANTES de entrar. Hasta ahora la columna
                    // debe_cambiar_password se escribía en tres lugares y no se leía en
                    // ninguno: un usuario al que le reseteaban la contraseña se quedaba
                    // con la temporal para siempre. El diálogo va antes de iniciar
                    // sesión y antes de abrir MainWindow: si no se completa, no se entra.
                    if (usuario.isDebeCambiarPassword()) {
                        CambiarPasswordDialog dlg =
                            new CambiarPasswordDialog(this, usuario, usuarioService, pass);
                        dlg.setVisible(true);   // modal: bloquea acá hasta que se cierre

                        if (!dlg.isCambiada()) {
                            // Canceló: se aborta el login y se vuelve a esta pantalla.
                            // No se inicia sesión ni se abre MainWindow. La temporal
                            // sigue vigente, así que el próximo intento vuelve a pedirlo.
                            setLoading(false);
                            txtPass.setText("");
                            txtPass.requestFocusInWindow();
                            JOptionPane.showMessageDialog(this,
                                "Tenés que cambiar la contraseña para poder entrar.",
                                "Cambio pendiente", JOptionPane.WARNING_MESSAGE);
                            return;
                        }
                        // Se sigue con el usuario releído: debe_cambiar_password en false.
                        usuario = dlg.getUsuarioActualizado();
                    }

                    // Iniciar sesión centralizada
                    final Usuario autenticado = usuario;
                    SesionActual.iniciar(autenticado);
                    SwingUtilities.invokeLater(() -> {
                        this.dispose();
                        new MainWindow(autenticado).setVisible(true);
                    });
                }
            } catch (IllegalArgumentException e) {
                setLoading(false);
                JOptionPane.showMessageDialog(this,
                    e.getMessage(),
                    "Error de autenticación",
                    JOptionPane.ERROR_MESSAGE);
            } catch (IllegalStateException e) {
                // Cubre dos casos del Service: usuario inactivo y contraseña que debe
                // restablecerse (password guardado que no es un hash BCrypt válido).
                setLoading(false);
                JOptionPane.showMessageDialog(this,
                    e.getMessage(),
                    "Cuenta no disponible",
                    JOptionPane.WARNING_MESSAGE);
            } catch (Exception e) {
                setLoading(false);
                // ERROR: si el login falla por algo técnico (base caída, driver, etc.)
                // el usuario no puede trabajar y hace falta poder diagnosticarlo después.
                // Se registra el nombre de usuario, NUNCA la contraseña.
                log.error("Fallo técnico al autenticar al usuario '{}': {}",
                        user, e.getMessage(), e);
                JOptionPane.showMessageDialog(this,
                    "Error técnico: " + e.getMessage(),
                    "Error",
                    JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    private void setLoading(boolean loading) {
        btnLogin.setEnabled(!loading);
        txtUser.setEnabled(!loading);
        txtPass.setEnabled(!loading);
        btnLogin.setText(loading ? "AUTENTICANDO..." : "INGRESAR");
    }
}
