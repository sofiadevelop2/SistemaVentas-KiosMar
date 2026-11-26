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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// PIDE usuario y contraseña para entrar. Acá ARRANCA el programa (main).
//
// Es lo primero que se ve: acá está el main del programa.
// Ejemplo: usuario "rocio", contraseña → INGRESAR (o Enter) → se abre el sistema.
// Muestra el logo y el nombre del negocio (de Configuración). Atajos: Alt+U y Alt+C.
// Vuelve a aparecer al cerrar sesión o al "Cambiar de usuario" desde la pantalla bloqueada.
// No pide permisos (eso es después, en cada pantalla). La contraseña nunca se anota en el registro.
//
// Mapa del archivo:
// - LoginFrame: Arma la ventana con el service que va a revisar usuario y contraseña.
// LÓGICA (lo que hace la pantalla):
// - main: Donde arranca KiosMar.
// - cargarLogo: El logo del negocio, achicado para que entre en 180×100 (nunca lo agranda).
// - conectarEventos: El botón y Enter (en cualquiera de los dos campos) llaman a ingresar(); al
//   abrir, el cursor va a Usuario.
// - ingresar: Botón INGRESAR.
// - entrar: Entró bien.
// - mostrarFalloDeIngreso: Muestra por qué no pudo entrar.
// - setLoading: Traba o libera los campos y el botón mientras se revisa ("AUTENTICANDO..." /
//   "INGRESAR").
// DISEÑO (cómo se ve):
// - construirPantalla: Arma la ventana de ingreso, en una grilla (GridBagLayout):
// - agregarCampo: Agrega una fila "Etiqueta: [campo]".
// - crearBotonIngresar: El botón INGRESAR: azul oscuro, letra blanca, esquinas redondeadas.
//
// Quién lo usa: MainWindow.
//
// PALABRAS QUE VAS A VER ACÁ
// - JFrame: una ventana común de Windows (con su barra y la X).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - SwingUtilities.invokeLater: hacerlo "en un ratito", cuando la pantalla esté libre.
// - segundo plano: buscar en la base sin que la pantalla se congele.
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - log.info / warn / error: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class LoginFrame extends JFrame {

    // Logger (registro de eventos) para diagnosticar fallos técnicos del login.
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(LoginFrame.class);

    // Campo de texto del nombre de usuario.
    private JTextField txtUser;
    // Campo de la contraseña (oculta lo que se escribe).
    private JPasswordField txtPass;
    // Botón INGRESAR; se deshabilita mientras se autentica.
    private JButton btnLogin;
    // Service de usuarios, recibido por el constructor (inyección de dependencias).
    private final UsuarioService usuarioService;

    // Arma la ventana con el service que va a revisar usuario y contraseña.
    public LoginFrame(UsuarioService usuarioService) {
        super("Acceso a KiosMar");
        this.usuarioService = usuarioService;
        construirPantalla();
        conectarEventos();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Donde arranca KiosMar.
    // 1) El aspecto visual (FlatLaf) y los colores de KiosMar, antes de abrir ventanas.
    // 2) Las ventanas se crean en el hilo de la pantalla (EDT).
    // 3) Crea el service y muestra el login.
    public static void main(String[] args) {
        // 1) Aspecto visual (FlatLaf) y colores.
        Theme.installLookAndFeel();
        Theme.install();

        // 2) Las ventanas, en el hilo de la pantalla (EDT).
        SwingUtilities.invokeLater(() -> {
            // 3) El service y el login.
            UsuarioService usuarioService = new UsuarioService();
            new LoginFrame(usuarioService).setVisible(true);
        });
    }

    // El logo del negocio, achicado para que entre en 180×100 (nunca lo agranda).
    // Si no hay ruta, no existe o no es una imagen → null, y el login se muestra sin logo.
    private JLabel cargarLogo(String logoPath) {
        ImageIcon logo = LogoDelNegocio.escalado(logoPath, 180, 100);
        if (logo == null) return null;
        JLabel etiqueta = new JLabel(logo);
        etiqueta.setHorizontalAlignment(SwingConstants.CENTER);
        return etiqueta;
    }

    // El botón y Enter (en cualquiera de los dos campos) llaman a ingresar(); al abrir, el cursor va a Usuario.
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

    // Botón INGRESAR.
    // Ejemplo: contraseña mal → "Usuario o contraseña incorrectos." (el mismo mensaje si el usuario no existe).
    // 1) Usuario y contraseña no pueden estar vacíos.
    // 2) Botón en "AUTENTICANDO..." (así no se aprieta dos veces).
    // 3) Revisa usuario y contraseña en otro hilo (SwingWorker), así la ventana no se congela.
    // 4) Bien → entrar(...). Mal → mostrarFalloDeIngreso(...).
    private void ingresar() {
        String user = txtUser.getText();
        String pass = new String(txtPass.getPassword());

        // 1) ¿Vacíos?
        if (user.trim().isEmpty() || pass.isEmpty()) {
            Avisos.advertencia(this, "Por favor ingrese usuario y contraseña.");
            return;
        }

        // 2) AUTENTICANDO...
        setLoading(true);

        // 3) En otro hilo (revisar la contraseña tarda un poco); el resultado vuelve al hilo de la pantalla.
        new SwingWorker<Usuario, Void>() {
            @Override
            protected Usuario doInBackground() throws Exception {
                return usuarioService.autenticar(user, pass);
            }

            @Override
            protected void done() {
                try {
                    // 4) ¿Entró?
                    Usuario usuario = resultado();
                    if (usuario != null) entrar(usuario, pass);
                } catch (Exception e) {
                    mostrarFalloDeIngreso(e, user);
                }
            }

            // Resultado de la autenticación; relanza la excepción original del service (no la envoltura).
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

    // Entró bien.
    // 1) Si la contraseña es provisoria, obliga a cambiarla ANTES de entrar (CambiarPasswordDialog).
    //    Si cancela, vuelve al login sin entrar.
    // 2) Inicia la sesión (SesionActual) y abre la ventana principal.
    private void entrar(Usuario usuario, String pass) {
        // 1) ¿Contraseña provisoria? Hay que cambiarla antes de entrar.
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
            // Se sigue con el usuario leído de nuevo (ya sin la marca).
            usuario = dlg.getUsuarioActualizado();
        }

        // 2) Sesión y ventana principal.
        final Usuario autenticado = usuario;
        SesionActual.iniciar(autenticado);
        SwingUtilities.invokeLater(() -> {
            dispose();
            new MainWindow(autenticado).setVisible(true);
        });
    }

    // Muestra por qué no pudo entrar.
    // - Contraseña o usuario mal → error.
    // - Cuenta bloqueada o contraseña a restablecer → aviso.
    // - Falla técnica (base caída) → error, y se anota en el registro con el usuario (nunca la contraseña).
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
            // Falla técnica: se anota para poder revisarla (el usuario, NUNCA la contraseña).
            log.error("Fallo técnico al autenticar al usuario '{}': {}",
                    user, e.getMessage(), e);
            String mensajeConexion = MensajesDeError.siEsFalloDeConexion(e);
            Avisos.error(this, mensajeConexion != null ? mensajeConexion : MensajesDeError.fallaTecnica("ingresar"));
        }
    }

    // Traba o libera los campos y el botón mientras se revisa ("AUTENTICANDO..." / "INGRESAR").
    private void setLoading(boolean loading) {
        btnLogin.setEnabled(!loading);
        txtUser.setEnabled(!loading);
        txtPass.setEnabled(!loading);
        btnLogin.setText(loading ? "AUTENTICANDO..." : "INGRESAR");
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Arma la ventana de ingreso, en una grilla (GridBagLayout):
    // Ejemplo: [logo] / "KiosMar" / Usuario: [____] / Contraseña: [____] / [INGRESAR]
    // 1) La ventana: la X cierra el programa, no se agranda, mismo fondo que la ventana principal.
    // 2) Nombre y logo del local, de Configuración (si no hay: "KiosMar" y sin logo).
    // 3) El logo arriba (si hay) y el nombre, grande.
    // 4) Usuario y Contraseña, con Alt+U y Alt+C.
    // 5) El botón INGRESAR, a lo ancho.
    // 6) Tamaño justo para lo que tiene, centrada en la pantalla.
    private void construirPantalla() {
        // 1) La ventana.
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);

        JPanel panel = new JPanel();
        panel.setBackground(Theme.PAGE_BACKGROUND);
        panel.setLayout(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(30, 30, 30, 30)); // margen de 30 px alrededor
        
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(15, 15, 15, 15); // 15 px entre cada pieza
        ubicacion.fill = GridBagConstraints.HORIZONTAL;

        // 2) Nombre y logo, de Configuración.
        ConfiguracionService cfg = new ConfiguracionService();
        String nombreNegocio = cfg.getString("nombre_negocio", "KiosMar");
        String logoPath = cfg.getString("logo_path", "");
        setTitle("Acceso a " + nombreNegocio);

        int y = 0;

        // 3) Logo (si hay) y nombre.
        JLabel lblLogo = cargarLogo(logoPath);
        if (lblLogo != null) {
            ubicacion.gridx = 0; ubicacion.gridy = y++; ubicacion.gridwidth = 2; ubicacion.weightx = 0;
            panel.add(lblLogo, ubicacion);
        }

        JLabel lblTitulo = new JLabel(nombreNegocio);
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 32));
        lblTitulo.setForeground(Theme.TEXT_PRIMARY);
        lblTitulo.setHorizontalAlignment(SwingConstants.CENTER);
        ubicacion.gridx = 0; ubicacion.gridy = y++; ubicacion.gridwidth = 2; ubicacion.weightx = 0;
        panel.add(lblTitulo, ubicacion);

        // 4) Usuario y Contraseña.
        ubicacion.gridwidth = 1;

        txtUser = new JTextField(16);
        agregarCampo(panel, ubicacion, y++, "Usuario:", KeyEvent.VK_U, txtUser, "Usuario");
        txtPass = new JPasswordField(16);
        agregarCampo(panel, ubicacion, y++, "Contraseña:", KeyEvent.VK_C, txtPass, "Contraseña");

        // 5) INGRESAR.
        btnLogin = crearBotonIngresar();
        ubicacion.gridx = 0; ubicacion.gridy = y; ubicacion.gridwidth = 2; ubicacion.weightx = 0;
        ubicacion.ipady = 15; // 15 px más alto que un botón común
        panel.add(btnLogin, ubicacion);

        add(panel);
        // 6) Tamaño y posición.
        pack();                       // tamaño justo para lo que tiene (con o sin logo)
        setLocationRelativeTo(null);
    }

    // Agrega una fila "Etiqueta: [campo]".
    // Ejemplo: agregarCampo(panel, ubicacion, 2, "Usuario:", KeyEvent.VK_U, txtUser, "Usuario").
    // 1) La etiqueta, en la columna 0.
    // 2) El campo con borde redondeado y fondo blanco, en la columna 1 (se estira a lo ancho).
    // La etiqueta queda unida al campo (Alt+letra) y el campo tiene nombre para el lector de pantalla.
    private static void agregarCampo(JPanel panel, GridBagConstraints ubicacion, int fila, String etiqueta,
                                     int atajo, JTextField campo, String nombreAccesible) {
        // 1) La etiqueta.
        ubicacion.gridx = 0; ubicacion.gridy = fila; ubicacion.weightx = 0;
        JLabel lbl = new JLabel(etiqueta);
        lbl.setForeground(Theme.TEXT_PRIMARY);
        panel.add(lbl, ubicacion);

        // 2) El campo.
        campo.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Theme.BORDER_INPUT, 1, true), // borde redondeado
            BorderFactory.createEmptyBorder(5, 10, 5, 10)
        ));
        campo.setBackground(Theme.CARD_WHITE);
        lbl.setLabelFor(campo);
        lbl.setDisplayedMnemonic(atajo);
        campo.getAccessibleContext().setAccessibleName(nombreAccesible);
        ubicacion.gridx = 1; ubicacion.gridy = fila; ubicacion.weightx = 1.0; // el campo se estira a lo ancho
        panel.add(campo, ubicacion);
    }

    // El botón INGRESAR: azul oscuro, letra blanca, esquinas redondeadas.
    // Se dibuja a mano (paintComponent) para redondear las esquinas; por eso se le apaga el fondo
    // cuadrado de siempre (si no, Swing lo pintaría encima).
    private static JButton crearBotonIngresar() {
        JButton boton = new JButton("INGRESAR") {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getBackground());
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 20, 20); // fondo con esquinas redondeadas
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
        boton.setContentAreaFilled(false); // sin el fondo cuadrado (lo dibuja paintComponent)
        boton.setOpaque(false);
        return boton;
    }
}
