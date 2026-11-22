package com.kiosco.ui;

import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.MensajesDeError;

import java.awt.*;
import java.awt.event.AWTEventListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.*;

/**
 * Bloqueo de pantalla por inactividad. En un mostrador compartido evita que la sesión quede abierta,
 * con los permisos de su dueño, cuando éste se aleja del puesto.
 *
 * Funcionamiento:
 * - Un temporizador se reinicia con cualquier movimiento de mouse, clic, rueda o tecla en
 *   cualquier ventana de la aplicación (escucha de eventos AWT a nivel de todo el programa).
 * - Pasados N minutos sin actividad, un diálogo modal sin bordes, del tamaño de la ventana
 *   principal y con fondo opaco, tapa todo (no se ve nada del negocio) y pide la contraseña de
 *   quien tiene la sesión.
 * - Se destapa con esa contraseña, o con "Cambiar de usuario", que ejecuta la acción recibida
 *   (volver al login), útil en un cambio de turno.
 * NO cierra la sesión ni toca la venta en curso: es una tapa, no un logout. La caja, el carrito y las
 * pantallas abiertas quedan tal cual debajo. La contraseña se verifica con
 * UsuarioService.autenticar, así que los intentos fallidos cuentan para el bloqueo de cuenta
 * (5 intentos) igual que en el login.
 *
 * Lo crea MainWindow al iniciar sesión, con los minutos leídos de Configuración
 * (0 significa que no se usa). Todo se maneja en el EDT (el hilo de la interfaz de Swing).
 *
 * Mapa del archivo, en el orden en que aparece:
 * - BloqueoInactividad: Prepara el vigilante, sin activarlo (falta llamar a iniciar()).
 * LÓGICA (lo que hace la pantalla):
 * - iniciar: Empieza a vigilar: registra la escucha de actividad y arranca la cuenta regresiva.
 * - detener: Deja de vigilar: quita la escucha global y frena el temporizador (MainWindow lo hace
 *   al cerrarse).
 * - bloquear: Muestra la pantalla de bloqueo (modal: no vuelve hasta que se destapa o se cambia de
 *   usuario).
 * - verificar: Comprueba la contraseña de quien tiene la sesión.
 */
public class BloqueoInactividad {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(BloqueoInactividad.class);

    /** Ventana principal: se usa de dueña del diálogo y para copiar su posición y tamaño. */
    private final JFrame ventana;
    /** Quien tiene la sesión; es la persona cuya contraseña desbloquea. */
    private final Usuario usuario;
    /** Verifica la contraseña (con el mismo conteo de intentos fallidos que el login). */
    private final UsuarioService usuarioService;
    /** Acción para "Cambiar de usuario" (la define quien crea el bloqueo; puede ser null). */
    private final Runnable cambiarUsuario;
    /** Cuenta regresiva de inactividad; dispara una sola vez y se reinicia con cada actividad. */
    private final Timer temporizador;
    /** Escucha global de eventos de mouse y teclado que reinicia el temporizador. */
    private final AWTEventListener actividad;
    /** true entre iniciar() y detener(): el vigilante está funcionando. */
    private boolean activo;
    /** true mientras la pantalla de bloqueo está visible; evita bloquear dos veces y no cuenta actividad. */
    private volatile boolean bloqueado;

    /**
     * Prepara el vigilante, sin activarlo (falta llamar a iniciar()).
     *
     * @param ventana ventana principal que se va a tapar
     * @param usuario quien tiene la sesión
     * @param usuarioService service que verifica la contraseña
     * @param minutos minutos de inactividad antes de bloquear (mayor a 0; un valor menor se toma como 1)
     * @param cambiarUsuario qué hacer si eligen "Cambiar de usuario" (volver al login)
     */
    public BloqueoInactividad(JFrame ventana, Usuario usuario, UsuarioService usuarioService,
                              int minutos, Runnable cambiarUsuario) {
        this.ventana = ventana;
        this.usuario = usuario;
        this.usuarioService = usuarioService;
        this.cambiarUsuario = cambiarUsuario;
        this.temporizador = new Timer(Math.max(1, minutos) * 60_000, e -> bloquear());
        this.temporizador.setRepeats(false);
        // Cualquier movimiento, clic, rueda o tecla en cualquier ventana de la aplicación cuenta como actividad.
        this.actividad = ev -> { if (!bloqueado) temporizador.restart(); };
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Empieza a vigilar: registra la escucha de actividad y arranca la cuenta regresiva.
     * Si ya estaba activo no hace nada, así que llamarlo dos veces es inofensivo.
     */
    public void iniciar() {
        if (activo) return;
        activo = true;
        Toolkit.getDefaultToolkit().addAWTEventListener(actividad,
            AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK
            | AWTEvent.MOUSE_WHEEL_EVENT_MASK | AWTEvent.KEY_EVENT_MASK);
        temporizador.start();
    }

    /** Deja de vigilar: quita la escucha global y frena el temporizador (MainWindow lo hace al cerrarse). */
    public void detener() {
        if (!activo) return;
        activo = false;
        Toolkit.getDefaultToolkit().removeAWTEventListener(actividad);
        temporizador.stop();
    }

    /**
     * Muestra la pantalla de bloqueo (modal: no vuelve hasta que se destapa o se cambia de usuario).
     *
     * Pasos: 1) marcar como bloqueado y frenar la cuenta regresiva, 2) armar el diálogo sin bordes ni
     * botón de cierre, con título, nombre de la persona, campo de contraseña y dos botones,
     * 3) mostrarlo, 4) al volver (siempre, aun ante un error) quitar la marca y reiniciar la cuenta.
     * Un clic en "Desbloquear" (o Enter) verifica la contraseña con verificar: si es
     * correcta cierra el diálogo; si no, muestra el motivo y limpia el campo.
     */
    void bloquear() {
        if (bloqueado || !activo) return;
        bloqueado = true;
        temporizador.stop();

        // 1) Diálogo sin bordes ni botón de cierre (DO_NOTHING): la única salida es desbloquear o cambiar de usuario.
        JDialog dialogo = new JDialog(ventana, "Pantalla bloqueada", true);
        dialogo.setUndecorated(true);
        dialogo.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);

        // 2) Contenido: tarjeta centrada con título, aviso de quién tiene la sesión, contraseña y botones.
        JPanel fondo = new JPanel(new GridBagLayout());
        fondo.setBackground(Theme.PAGE_BACKGROUND);   // opaco: tapa todo lo de abajo
        JPanel tarjeta = new JPanel(new GridBagLayout());
        tarjeta.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.gridx = 0; g.gridwidth = 2; g.fill = GridBagConstraints.HORIZONTAL;

        JLabel titulo = new JLabel("Pantalla bloqueada", SwingConstants.CENTER);
        titulo.setFont(titulo.getFont().deriveFont(Font.BOLD, 22f));
        titulo.setForeground(Theme.TEXT_PRIMARY);
        g.gridy = 0; tarjeta.add(titulo, g);

        JLabel quien = new JLabel("Sesión de " + usuario.getNombreCompleto()
            + ". Ingresá tu contraseña para seguir.", SwingConstants.CENTER);
        quien.setForeground(Theme.TEXT_SECONDARY);
        g.gridy = 1; tarjeta.add(quien, g);

        JPasswordField txtPass = new JPasswordField(18);
        txtPass.getAccessibleContext().setAccessibleName("Contraseña para desbloquear");
        g.gridy = 2; tarjeta.add(txtPass, g);

        JLabel lblError = new JLabel(" ", SwingConstants.CENTER);
        lblError.setForeground(Theme.BADGE_DANGER_TEXT);
        g.gridy = 3; tarjeta.add(lblError, g);

        JButton btnDesbloquear = new JButton("Desbloquear");
        Theme.applyButtonStyle(btnDesbloquear, "primary");
        JButton btnOtro = new JButton("Cambiar de usuario");
        g.gridy = 4; g.gridwidth = 1; g.gridx = 0; tarjeta.add(btnOtro, g);
        g.gridx = 1; tarjeta.add(btnDesbloquear, g);

        // 3) Desbloquear: verificar contraseña; si falla, mostrar el motivo y reintentar.
        btnDesbloquear.addActionListener(e -> {
            String error = verificar(usuarioService, usuario, new String(txtPass.getPassword()));
            if (error == null) {
                dialogo.dispose();
            } else {
                lblError.setText(UiErrores.paraEtiqueta(error));
                txtPass.setText("");
                txtPass.requestFocusInWindow();
            }
        });
        // Cambiar de usuario: se destapa y se ejecuta la acción recibida (volver al login).
        btnOtro.addActionListener(e -> {
            dialogo.dispose();
            if (cambiarUsuario != null) cambiarUsuario.run();
        });
        dialogo.getRootPane().setDefaultButton(btnDesbloquear);

        fondo.add(tarjeta);
        dialogo.setContentPane(fondo);
        dialogo.setBounds(ventana.getBounds());   // misma posición y tamaño que la ventana principal: la tapa por completo
        dialogo.addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent e) { txtPass.requestFocusInWindow(); }
        });
        try {
            dialogo.setVisible(true);            // bloquea acá (modal) hasta destapar
        } finally {
            bloqueado = false;
            if (activo) temporizador.restart();
        }
    }

    /**
     * Comprueba la contraseña de quien tiene la sesión.
     *
     * Reutiliza UsuarioService.autenticar (que compara contra el hash BCrypt, una huella
     * irreversible de la contraseña, y cuenta los intentos fallidos). Además exige que la persona
     * autenticada sea la misma de la sesión (mismo id), para que no se desbloquee con la clave de otro usuario.
     * Es estático y recibe sus dependencias para poder probarlo sin abrir ventanas.
     *
     * @param password lo que se escribió en el campo; vacío o null devuelve un pedido de contraseña
     * @return null si es correcta; si no, el mensaje para mostrar (clave incorrecta o cuenta bloqueada)
     */
    static String verificar(UsuarioService servicio, Usuario usuario, String password) {
        if (password == null || password.isEmpty()) return "Ingresá tu contraseña.";
        try {
            Usuario autenticado = servicio.autenticar(usuario.getUsername(), password);
            return (autenticado != null && autenticado.getId().equals(usuario.getId())) ? null : "Contraseña incorrecta.";
        } catch (IllegalArgumentException e) {
            return "Contraseña incorrecta.";
        } catch (IllegalStateException e) {
            return e.getMessage();   // cuenta bloqueada por intentos fallidos
        } catch (Exception e) {
            log.error("No se pudo verificar la contraseña de {}: {}", usuario.getUsername(), e.getMessage(), e);
            return MensajesDeError.fallaBreve("verificar la contraseña", e);
        }
    }
}
