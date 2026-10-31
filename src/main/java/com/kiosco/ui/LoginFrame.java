package com.kiosco.ui;

import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;
import com.kiosco.session.SesionActual;
import com.kiosco.ui.soporte.Theme;
import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Ventana de inicio de sesión: es lo primero que ve quien abre KiosMar (tiene el {@code main}
 * de la aplicación) y la puerta de entrada al sistema. También reaparece al cerrar sesión o al
 * elegir "Cambiar de usuario" desde el bloqueo por inactividad.
 *
 * <p>Qué ve el usuario: el logo y el nombre del negocio (tomados de la configuración), los campos
 * Usuario y Contraseña y el botón INGRESAR. Se puede confirmar con el botón o con Enter, y hay
 * atajos Alt+U (usuario) y Alt+C (contraseña).
 *
 * <p>Flujo:
 * <ol>
 *   <li>Se rechazan los campos vacíos sin consultar a la base.</li>
 *   <li>{@code UsuarioService.autenticar} busca al usuario y compara la contraseña con el hash
 *       BCrypt guardado (BCrypt es un algoritmo de hash lento y con sal, pensado para que la
 *       contraseña real nunca se guarde ni se pueda recuperar). Ahí también se aplican el
 *       bloqueo por intentos fallidos y el rechazo de usuarios inactivos.</li>
 *   <li>Si el usuario tiene una contraseña temporal ({@code debe_cambiar_password}), se abre
 *       {@code CambiarPasswordDialog} y no se entra hasta completar el cambio.</li>
 *   <li>Se registra la sesión en {@code SesionActual} y se abre {@code MainWindow}.</li>
 * </ol>
 *
 * <p>Esta pantalla no exige permisos: los permisos se aplican después, en la ventana principal
 * y en cada pantalla. Los errores de autenticación se muestran en un cuadro de diálogo; la
 * contraseña nunca se escribe en el registro de eventos.
 */
public class LoginFrame extends JFrame {

    /** Logger (registro de eventos) para diagnosticar fallos técnicos del login. */
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(LoginFrame.class);

    /** Campo de texto del nombre de usuario. */
    private JTextField txtUser;
    /** Campo de la contraseña (oculta lo que se escribe). */
    private JPasswordField txtPass;
    /** Botón INGRESAR; se deshabilita mientras se autentica. */
    private JButton btnLogin;
    /** Service de usuarios, recibido por el constructor (inyección de dependencias). */
    private final UsuarioService usuarioService;

    /** Construye la ventana de login recibiendo el service de usuarios que usará para autenticar. */
    public LoginFrame(UsuarioService usuarioService) {
        super("Acceso a KiosMar");
        this.usuarioService = usuarioService;
        initUI();
        setupEvents();
    }

    /**
     * Punto de entrada de la aplicación: instala el aspecto visual (Look &amp; Feel y paleta de
     * colores) y muestra el login. No se crea ninguna otra ventana hasta que el usuario ingresa.
     */
    public static void main(String[] args) {
        // 1. Look & Feel (aspecto visual): FlatLaf en vez del nativo de Windows (ver Theme.installLookAndFeel).
        com.kiosco.ui.soporte.Theme.installLookAndFeel();
        // Tema visual KiosMar (paleta global): va después del L&F y antes de crear ventanas.
        com.kiosco.ui.soporte.Theme.install();

        // 2. La interfaz se crea en el Event Dispatch Thread (EDT), el hilo de Swing donde deben correr los componentes visuales.
        javax.swing.SwingUtilities.invokeLater(() -> {
            // 3. El service se crea manualmente (sin framework de inyección).
            com.kiosco.service.UsuarioService usuarioService = new com.kiosco.service.UsuarioService();
            new LoginFrame(usuarioService).setVisible(true);
        });
    }

    /**
     * Arma la interfaz con un {@code GridBagLayout} (distribución en grilla): logo y nombre del
     * negocio, los dos campos con su etiqueta y el botón Ingresar. El nombre y el logo se leen de
     * la tabla de configuración ({@code nombre_negocio} y {@code logo_path}); si no están
     * cargados se usa "KiosMar" y no se muestra logo. Las etiquetas quedan asociadas a sus
     * campos y con nombre accesible, para que funcionen los atajos Alt+letra y los lectores de pantalla.
     */
    private void initUI() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);

        // Mismo fondo plano que el escritorio de la ventana principal, para que el
        // login se vea como parte de la misma aplicación.
        JPanel panel = new JPanel();
        panel.setBackground(Theme.PAGE_BACKGROUND);
        panel.setLayout(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(30, 30, 30, 30)); // Más padding para aire moderno
        
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(15, 15, 15, 15); // Espaciado más amplio
        gbc.fill = GridBagConstraints.HORIZONTAL;

        // Nombre y logo del local desde la configuración
        com.kiosco.service.ConfiguracionService cfg = new com.kiosco.service.ConfiguracionService();
        String nombreNegocio = cfg.getString("nombre_negocio", "KiosMar");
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
        lblTitulo.setForeground(Theme.TEXT_PRIMARY);
        lblTitulo.setHorizontalAlignment(SwingConstants.CENTER);
        gbc.gridx = 0; gbc.gridy = y++; gbc.gridwidth = 2; gbc.weightx = 0;
        panel.add(lblTitulo, gbc);

        // Campos de entrada con bordes redondeados y fondo claro.
        gbc.gridwidth = 1;

        gbc.gridx = 0; gbc.gridy = y; gbc.weightx = 0;
        JLabel lblUser = new JLabel("Usuario:");
        lblUser.setForeground(Theme.TEXT_PRIMARY);
        panel.add(lblUser, gbc);

        txtUser = new JTextField(16);
        txtUser.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Theme.BORDER_INPUT, 1, true), // Borde redondeado
            BorderFactory.createEmptyBorder(5, 10, 5, 10)
        ));
        txtUser.setBackground(Theme.CARD_WHITE);
        lblUser.setLabelFor(txtUser);
        lblUser.setDisplayedMnemonic(java.awt.event.KeyEvent.VK_U);
        txtUser.getAccessibleContext().setAccessibleName("Usuario");
        gbc.gridx = 1; gbc.gridy = y++; gbc.weightx = 1.0; // Permitir que el campo se expanda horizontalmente
        panel.add(txtUser, gbc);

        gbc.gridx = 0; gbc.gridy = y; gbc.weightx = 0;
        JLabel lblPass = new JLabel("Contraseña:");
        lblPass.setForeground(Theme.TEXT_PRIMARY);
        panel.add(lblPass, gbc);

        txtPass = new JPasswordField(16);
        txtPass.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Theme.BORDER_INPUT, 1, true),
            BorderFactory.createEmptyBorder(5, 10, 5, 10)
        ));
        txtPass.setBackground(Theme.CARD_WHITE);
        lblPass.setLabelFor(txtPass);
        lblPass.setDisplayedMnemonic(java.awt.event.KeyEvent.VK_C);
        txtPass.getAccessibleContext().setAccessibleName("Contraseña");
        gbc.gridx = 1; gbc.gridy = y++; gbc.weightx = 1.0; // Permitir que el campo se expanda horizontalmente
        panel.add(txtPass, gbc);

        // Botón de ingreso redondeado. Se redefine paintComponent para dibujar el fondo con
        // esquinas redondeadas; por eso contentAreaFilled y opaque quedan en false (si no, Swing
        // pintaría encima su propio fondo rectangular).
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
        btnLogin.getAccessibleContext().setAccessibleDescription("Ingresar al sistema con el usuario y la contraseña indicados");
        btnLogin.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnLogin.setBackground(Theme.BTN_PRIMARY_BG);
        btnLogin.setForeground(Theme.TEXTO_SOBRE_OSCURO);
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

    /**
     * Carga el logo del negocio desde un archivo de imagen y lo escala para que entre en
     * 180x100 píxeles conservando la proporción (nunca lo agranda). Es tolerante: si la ruta está
     * vacía, el archivo no existe o no se puede leer como imagen, devuelve {@code null} y el login
     * simplemente se muestra sin logo, en lugar de fallar.
     *
     * @param logoPath ruta del archivo configurada en {@code logo_path}
     * @return una etiqueta con la imagen, o {@code null} si no hay un logo válido
     */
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

    /**
     * Conecta el botón y la tecla Enter (en cualquiera de los dos campos) con
     * {@link #executeLogin()}, y deja el foco inicial en el campo de usuario cuando la ventana se abre.
     */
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
        
        // Foco inicial en el campo de usuario al abrirse la ventana.
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowOpened(java.awt.event.WindowEvent e) {
                txtUser.requestFocus();
            }
        });
    }

    /**
     * Valida los campos, autentica al usuario y abre la ventana principal.
     *
     * <p>Pasos: 1) rechazar campos vacíos; 2) autenticar con el service; 3) si la contraseña es
     * temporal, forzar el cambio antes de continuar; 4) iniciar la sesión y abrir {@code MainWindow}.
     *
     * <p>Cómo se informan los errores, según la excepción que lance el service:
     * <ul>
     *   <li>{@code IllegalArgumentException}: usuario o contraseña incorrectos (el mensaje es el
     *       mismo para un usuario inexistente, inactivo o con mala contraseña, para no revelar
     *       qué nombres existen).</li>
     *   <li>{@code IllegalStateException}: cuenta bloqueada por intentos fallidos o contraseña que
     *       debe restablecerse.</li>
     *   <li>Cualquier otra: falla técnica (por ejemplo, base de datos caída); se registra en el
     *       log con el nombre de usuario, nunca con la contraseña.</li>
     * </ul>
     *
     * <p>La autenticación se difiere con {@code invokeLater} para que Swing alcance a pintar el
     * estado "AUTENTICANDO..." antes de empezar; igualmente corre en el hilo de la interfaz (EDT),
     * así que la ventana queda sin responder durante la consulta.
     */
    private void executeLogin() {
        String user = txtUser.getText();
        String pass = new String(txtPass.getPassword());

        // Los campos vacíos se rechazan sin consultar al service.
        if (user.trim().isEmpty() || pass.isEmpty()) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Por favor ingrese usuario y contraseña.");
            return;
        }

        setLoading(true);

        // La verificación BCrypt (costo 12) y la consulta a la base tardan; se hacen en un hilo
        // aparte (SwingWorker) para que la ventana no se congele. El resultado se procesa luego
        // en el hilo de la interfaz (EDT), que es el único que puede tocar los componentes.
        new javax.swing.SwingWorker<Usuario, Void>() {
            @Override
            protected Usuario doInBackground() throws Exception {
                return usuarioService.autenticar(user, pass);
            }

            @Override
            protected void done() {
            try {
                // La autenticación verifica la contraseña contra el hash BCrypt.
                Usuario usuario = resultado();

                if (usuario != null) {
                    // Cambio de contraseña obligatorio ANTES de entrar: cuando se
                    // resetea una contraseña queda marcada debe_cambiar_password y la
                    // temporal no debe usarse de forma permanente. El diálogo se muestra
                    // antes de iniciar sesión y de abrir MainWindow: si no se completa,
                    // no se ingresa.
                    if (usuario.isDebeCambiarPassword()) {
                        CambiarPasswordDialog dlg =
                            new CambiarPasswordDialog(LoginFrame.this, usuario, usuarioService, pass);
                        dlg.setVisible(true);   // modal: bloquea acá hasta que se cierre

                        if (!dlg.isCambiada()) {
                            // Canceló: se aborta el login y se vuelve a esta pantalla.
                            // No se inicia sesión ni se abre MainWindow. La temporal
                            // sigue vigente, así que el próximo intento vuelve a pedirlo.
                            setLoading(false);
                            txtPass.setText("");
                            txtPass.requestFocusInWindow();
                            com.kiosco.ui.soporte.Avisos.advertencia(LoginFrame.this, "Tenés que cambiar la contraseña para poder entrar.");
                            return;
                        }
                        // Se sigue con el usuario releído: debe_cambiar_password en false.
                        usuario = dlg.getUsuarioActualizado();
                    }

                    // Se inicia la sesión global (SesionActual) y se abre la ventana principal.
                    final Usuario autenticado = usuario;
                    SesionActual.iniciar(autenticado);
                    SwingUtilities.invokeLater(() -> {
                        LoginFrame.this.dispose();
                        new MainWindow(autenticado).setVisible(true);
                    });
                }
            } catch (IllegalArgumentException e) {
                setLoading(false);
                com.kiosco.ui.soporte.Avisos.error(LoginFrame.this, e.getMessage());
            } catch (IllegalStateException e) {
                // Cubre dos casos del Service: usuario inactivo y contraseña que debe
                // restablecerse (password guardado que no es un hash BCrypt válido).
                setLoading(false);
                com.kiosco.ui.soporte.Avisos.advertencia(LoginFrame.this, e.getMessage());
            } catch (Exception e) {
                setLoading(false);
                // Nivel ERROR: si el login falla por algo técnico (base caída, driver,
                // etc.) el usuario no puede trabajar y hace falta poder diagnosticarlo
                // después. Se registra el nombre de usuario, NUNCA la contraseña.
                log.error("Fallo técnico al autenticar al usuario '{}': {}",
                        user, e.getMessage(), e);
                String mensajeConexion = com.kiosco.ui.soporte.UiErrores.mensajeSiEsFalloDeConexion(e);
                com.kiosco.ui.soporte.Avisos.error(LoginFrame.this, mensajeConexion != null ? mensajeConexion : "Error técnico: " + e.getMessage());
            }
            }

            /** Resultado de la autenticación; relanza la excepción original del service (no la envoltura). */
            private Usuario resultado() throws Exception {
                try {
                    return get();
                } catch (java.util.concurrent.ExecutionException ex) {
                    Throwable causa = ex.getCause();
                    if (causa instanceof Exception) throw (Exception) causa;
                    throw ex;
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Se interrumpió el ingreso. Intente de nuevo.");
                }
            }
        }.execute();
    }

    /**
     * Bloquea o libera la pantalla de login: deshabilita campos y botón mientras se autentica
     * (evita doble envío) y cambia el texto del botón entre "AUTENTICANDO..." e "INGRESAR".
     */
    private void setLoading(boolean loading) {
        btnLogin.setEnabled(!loading);
        txtUser.setEnabled(!loading);
        txtPass.setEnabled(!loading);
        btnLogin.setText(loading ? "AUTENTICANDO..." : "INGRESAR");
    }
}
