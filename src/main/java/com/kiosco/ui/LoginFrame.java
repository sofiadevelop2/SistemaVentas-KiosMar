package com.kiosco.ui;

import com.kiosco.model.Usuario;
import com.kiosco.service.ConfiguracionService;
import com.kiosco.service.UsuarioService;
import com.kiosco.session.SesionActual;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.LogoDelNegocio;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.util.MensajesDeError;

import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.ExecutionException;

import javax.swing.*;

/**
 * Ventana de inicio de sesión: es lo primero que ve quien abre KiosMar (tiene el main
 * de la aplicación) y la puerta de entrada al sistema. También reaparece al cerrar sesión o al
 * elegir "Cambiar de usuario" desde el bloqueo por inactividad.
 *
 * Qué ve el usuario: el logo y el nombre del negocio (tomados de la configuración), los campos
 * Usuario y Contraseña y el botón INGRESAR. Se puede confirmar con el botón o con Enter, y hay
 * atajos Alt+U (usuario) y Alt+C (contraseña).
 *
 * Flujo:
 * - Se rechazan los campos vacíos sin consultar a la base.
 * - UsuarioService.autenticar busca al usuario y compara la contraseña con el hash
 *   BCrypt guardado (BCrypt es un algoritmo de hash lento y con sal, pensado para que la
 *   contraseña real nunca se guarde ni se pueda recuperar). Ahí también se aplican el
 *   bloqueo por intentos fallidos y el rechazo de usuarios inactivos.
 * - Si el usuario tiene una contraseña temporal (debe_cambiar_password), se abre
 *   CambiarPasswordDialog y no se entra hasta completar el cambio.
 * - Se registra la sesión en SesionActual y se abre MainWindow.
 *
 * Esta pantalla no exige permisos: los permisos se aplican después, en la ventana principal
 * y en cada pantalla. Los errores de autenticación se muestran en un cuadro de diálogo; la
 * contraseña nunca se escribe en el registro de eventos.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - LoginFrame: Construye la ventana de login recibiendo el service de usuarios que usará para
 *   autenticar.
 * LÓGICA (lo que hace la pantalla):
 * - main: Punto de entrada de la aplicación: instala el aspecto visual (Look & Feel y paleta de
 *   colores) y muestra el login.
 * - cargarLogo: Carga el logo del negocio desde un archivo de imagen y lo escala para que entre en
 *   180x100 píxeles conservando la proporción (nunca lo agranda).
 * - conectarEventos: Conecta el botón y la tecla Enter (en cualquiera de los dos campos) con
 *   ingresar(), y deja el foco inicial en el campo de usuario cuando la ventana se abre.
 * - ingresar: Valida los campos, autentica al usuario y abre la ventana principal.
 * - entrar: Ingreso correcto: si la contraseña es temporal pide cambiarla antes de entrar; después
 *   inicia la sesión y abre la ventana principal.
 * - mostrarFalloDeIngreso: Muestra por qué no se pudo entrar: contraseña incorrecta (error),
 *   cuenta bloqueada o contraseña a restablecer (aviso), o una falla técnica (error, y queda en el
 *   log).
 * - setLoading: Bloquea o libera la pantalla de login: deshabilita campos y botón mientras se
 *   autentica (evita doble envío) y cambia el texto del botón entre "AUTENTICANDO..." e
 *   "INGRESAR".
 * DISEÑO (cómo se ve):
 * - construirPantalla: Arma la interfaz con un GridBagLayout (distribución en grilla): logo y
 *   nombre del negocio, los dos campos con su etiqueta y el botón Ingresar.
 * - agregarCampo: Agrega una fila etiqueta + campo con borde redondeado y fondo claro.
 * - crearBotonIngresar: Botón de ingreso redondeado.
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
        construirPantalla();
        conectarEventos();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Punto de entrada de la aplicación: instala el aspecto visual (Look & Feel y paleta de
     * colores) y muestra el login. No se crea ninguna otra ventana hasta que el usuario ingresa.
     */
    public static void main(String[] args) {
        // 1. Look & Feel (aspecto visual): FlatLaf en vez del nativo de Windows (ver Theme.installLookAndFeel).
        Theme.installLookAndFeel();
        // Tema visual KiosMar (paleta global): va después del L&F y antes de crear ventanas.
        Theme.install();

        // 2. La interfaz se crea en el Event Dispatch Thread (EDT), el hilo de Swing donde deben correr los componentes visuales.
        SwingUtilities.invokeLater(() -> {
            // 3. El service se crea manualmente (sin framework de inyección).
            UsuarioService usuarioService = new UsuarioService();
            new LoginFrame(usuarioService).setVisible(true);
        });
    }

    /**
     * Carga el logo del negocio desde un archivo de imagen y lo escala para que entre en
     * 180x100 píxeles conservando la proporción (nunca lo agranda). Es tolerante: si la ruta está
     * vacía, el archivo no existe o no se puede leer como imagen, devuelve null y el login
     * simplemente se muestra sin logo, en lugar de fallar.
     *
     * @param logoPath ruta del archivo configurada en logo_path
     * @return una etiqueta con la imagen, o null si no hay un logo válido
     */
    private JLabel cargarLogo(String logoPath) {
        ImageIcon logo = LogoDelNegocio.escalado(logoPath, 180, 100);
        if (logo == null) return null;
        JLabel etiqueta = new JLabel(logo);
        etiqueta.setHorizontalAlignment(SwingConstants.CENTER);
        return etiqueta;
    }

    /**
     * Conecta el botón y la tecla Enter (en cualquiera de los dos campos) con
     * ingresar(), y deja el foco inicial en el campo de usuario cuando la ventana se abre.
     */
    private void conectarEventos() {
        btnLogin.addActionListener(e -> ingresar());

        KeyAdapter enterKey = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) ingresar();
            }
        };
        txtUser.addKeyListener(enterKey);
        txtPass.addKeyListener(enterKey);
        
        // Foco inicial en el campo de usuario al abrirse la ventana.
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                txtUser.requestFocus();
            }
        });
    }

    /**
     * Valida los campos, autentica al usuario y abre la ventana principal.
     *
     * Pasos: 1) rechazar campos vacíos; 2) autenticar con el service; 3) si la contraseña es
     * temporal, forzar el cambio antes de continuar; 4) iniciar la sesión y abrir MainWindow.
     *
     * Cómo se informan los errores, según la excepción que lance el service:
     * - IllegalArgumentException: usuario o contraseña incorrectos (el mensaje es el
     *   mismo para un usuario inexistente, inactivo o con mala contraseña, para no revelar
     *   qué nombres existen).
     * - IllegalStateException: cuenta bloqueada por intentos fallidos o contraseña que
     *   debe restablecerse.
     * - Cualquier otra: falla técnica (por ejemplo, base de datos caída); se registra en el
     *   log con el nombre de usuario, nunca con la contraseña.
     *
     * La autenticación se difiere con invokeLater para que Swing alcance a pintar el
     * estado "AUTENTICANDO..." antes de empezar; igualmente corre en el hilo de la interfaz (EDT),
     * así que la ventana queda sin responder durante la consulta.
     */
    private void ingresar() {
        String user = txtUser.getText();
        String pass = new String(txtPass.getPassword());

        // Los campos vacíos se rechazan sin consultar al service.
        if (user.trim().isEmpty() || pass.isEmpty()) {
            Avisos.advertencia(this, "Por favor ingrese usuario y contraseña.");
            return;
        }

        setLoading(true);

        // La verificación BCrypt (costo 12) y la consulta a la base tardan; se hacen en un hilo
        // aparte (SwingWorker) para que la ventana no se congele. El resultado se procesa luego
        // en el hilo de la interfaz (EDT), que es el único que puede tocar los componentes.
        new SwingWorker<Usuario, Void>() {
            @Override
            protected Usuario doInBackground() throws Exception {
                return usuarioService.autenticar(user, pass);
            }

            @Override
            protected void done() {
                try {
                    // La autenticación verifica la contraseña contra el hash BCrypt.
                    Usuario usuario = resultado();
                    if (usuario != null) entrar(usuario, pass);
                } catch (Exception e) {
                    mostrarFalloDeIngreso(e, user);
                }
            }

            /** Resultado de la autenticación; relanza la excepción original del service (no la envoltura). */
            private Usuario resultado() throws Exception {
                try {
                    return get();
                } catch (ExecutionException ex) {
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
     * Ingreso correcto: si la contraseña es temporal pide cambiarla antes de entrar; después
     * inicia la sesión y abre la ventana principal.
     */
    private void entrar(Usuario usuario, String pass) {
        // Cambio de contraseña obligatorio ANTES de entrar: cuando se
        // resetea una contraseña queda marcada debe_cambiar_password y la
        // temporal no debe usarse de forma permanente. El diálogo se muestra
        // antes de iniciar sesión y de abrir MainWindow: si no se completa,
        // no se ingresa.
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
                Avisos.advertencia(this, "Tenés que cambiar la contraseña para poder entrar.");
                return;
            }
            // Se sigue con el usuario releído: debe_cambiar_password en false.
            usuario = dlg.getUsuarioActualizado();
        }

        // Se inicia la sesión global (SesionActual) y se abre la ventana principal.
        final Usuario autenticado = usuario;
        SesionActual.iniciar(autenticado);
        SwingUtilities.invokeLater(() -> {
            dispose();
            new MainWindow(autenticado).setVisible(true);
        });
    }

    /**
     * Muestra por qué no se pudo entrar: contraseña incorrecta (error), cuenta bloqueada o
     * contraseña a restablecer (aviso), o una falla técnica (error, y queda en el log).
     */
    private void mostrarFalloDeIngreso(Exception e, String user) {
        if (e instanceof IllegalArgumentException) {
            setLoading(false);
            Avisos.error(this, e.getMessage());
        } else if (e instanceof IllegalStateException) {
            // Cuenta bloqueada por intentos fallidos, o contraseña que debe restablecerse
            // (lo guardado no es un hash BCrypt válido).
            setLoading(false);
            Avisos.advertencia(this, e.getMessage());
        } else {
            setLoading(false);
            // Nivel ERROR: si el login falla por algo técnico (base caída, driver,
            // etc.) el usuario no puede trabajar y hace falta poder diagnosticarlo
            // después. Se registra el nombre de usuario, NUNCA la contraseña.
            log.error("Fallo técnico al autenticar al usuario '{}': {}",
                    user, e.getMessage(), e);
            String mensajeConexion = MensajesDeError.siEsFalloDeConexion(e);
            Avisos.error(this, mensajeConexion != null ? mensajeConexion : MensajesDeError.fallaTecnica("ingresar"));
        }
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

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * Arma la interfaz con un GridBagLayout (distribución en grilla): logo y nombre del
     * negocio, los dos campos con su etiqueta y el botón Ingresar. El nombre y el logo se leen de
     * la tabla de configuración (nombre_negocio y logo_path); si no están
     * cargados se usa "KiosMar" y no se muestra logo. Las etiquetas quedan asociadas a sus
     * campos y con nombre accesible, para que funcionen los atajos Alt+letra y los lectores de pantalla.
     */
    private void construirPantalla() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);

        // Mismo fondo plano que el escritorio de la ventana principal, para que el
        // login se vea como parte de la misma aplicación.
        JPanel panel = new JPanel();
        panel.setBackground(Theme.PAGE_BACKGROUND);
        panel.setLayout(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(30, 30, 30, 30)); // Más padding para aire moderno
        
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(15, 15, 15, 15); // Espaciado más amplio
        ubicacion.fill = GridBagConstraints.HORIZONTAL;

        // Nombre y logo del local desde la configuración
        ConfiguracionService cfg = new ConfiguracionService();
        String nombreNegocio = cfg.getString("nombre_negocio", "KiosMar");
        String logoPath = cfg.getString("logo_path", "");
        setTitle("Acceso a " + nombreNegocio);

        int y = 0;

        // Logo (si está configurado y el archivo existe)
        JLabel lblLogo = cargarLogo(logoPath);
        if (lblLogo != null) {
            ubicacion.gridx = 0; ubicacion.gridy = y++; ubicacion.gridwidth = 2; ubicacion.weightx = 0;
            panel.add(lblLogo, ubicacion);
        }

        // Título = nombre del local
        JLabel lblTitulo = new JLabel(nombreNegocio);
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 32)); // Fuente más grande
        lblTitulo.setForeground(Theme.TEXT_PRIMARY);
        lblTitulo.setHorizontalAlignment(SwingConstants.CENTER);
        ubicacion.gridx = 0; ubicacion.gridy = y++; ubicacion.gridwidth = 2; ubicacion.weightx = 0;
        panel.add(lblTitulo, ubicacion);

        // Campos de entrada con bordes redondeados y fondo claro.
        ubicacion.gridwidth = 1;

        txtUser = new JTextField(16);
        agregarCampo(panel, ubicacion, y++, "Usuario:", KeyEvent.VK_U, txtUser, "Usuario");
        txtPass = new JPasswordField(16);
        agregarCampo(panel, ubicacion, y++, "Contraseña:", KeyEvent.VK_C, txtPass, "Contraseña");

        btnLogin = crearBotonIngresar();
        ubicacion.gridx = 0; ubicacion.gridy = y; ubicacion.gridwidth = 2; ubicacion.weightx = 0;
        ubicacion.ipady = 15; // Más alto para look moderno
        panel.add(btnLogin, ubicacion);

        add(panel);
        pack();                       // tamaño según contenido (incluye logo si hay)
        setLocationRelativeTo(null);
    }

    /**
     * Agrega una fila etiqueta + campo con borde redondeado y fondo claro. La etiqueta queda
     * asociada al campo (atajo Alt+letra) y el campo lleva nombre accesible.
     */
    private static void agregarCampo(JPanel panel, GridBagConstraints ubicacion, int fila, String etiqueta,
                                     int atajo, JTextField campo, String nombreAccesible) {
        ubicacion.gridx = 0; ubicacion.gridy = fila; ubicacion.weightx = 0;
        JLabel lbl = new JLabel(etiqueta);
        lbl.setForeground(Theme.TEXT_PRIMARY);
        panel.add(lbl, ubicacion);

        campo.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Theme.BORDER_INPUT, 1, true), // Borde redondeado
            BorderFactory.createEmptyBorder(5, 10, 5, 10)
        ));
        campo.setBackground(Theme.CARD_WHITE);
        lbl.setLabelFor(campo);
        lbl.setDisplayedMnemonic(atajo);
        campo.getAccessibleContext().setAccessibleName(nombreAccesible);
        ubicacion.gridx = 1; ubicacion.gridy = fila; ubicacion.weightx = 1.0; // Permitir que el campo se expanda horizontalmente
        panel.add(campo, ubicacion);
    }

    /**
     * Botón de ingreso redondeado. Se redefine paintComponent para dibujar el fondo con
     * esquinas redondeadas; por eso contentAreaFilled y opaque quedan en false (si no, Swing
     * pintaría encima su propio fondo rectangular).
     */
    private static JButton crearBotonIngresar() {
        JButton boton = new JButton("INGRESAR") {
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
        boton.getAccessibleContext().setAccessibleDescription("Ingresar al sistema con el usuario y la contraseña indicados");
        boton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        boton.setBackground(Theme.BTN_PRIMARY_BG);
        boton.setForeground(Theme.TEXTO_SOBRE_OSCURO);
        boton.setFont(new Font("Segoe UI", Font.BOLD, 14));
        boton.setFocusPainted(false);
        boton.setBorderPainted(false);
        boton.setContentAreaFilled(false); // Para custom paint
        boton.setOpaque(false);
        return boton;
    }
}
