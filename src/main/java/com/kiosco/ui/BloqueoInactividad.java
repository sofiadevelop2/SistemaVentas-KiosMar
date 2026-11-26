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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Tapa la pantalla si nadie usa el sistema por un rato, y pide la contraseña para volver.
// Ejemplo: rocio se aleja 15 minutos → se bloquea → vuelve, escribe su contraseña → sigue donde estaba.
// NO cierra la sesión ni toca la venta en curso: es una tapa. La caja, el carrito y las pantallas
// quedan como estaban. Los intentos fallidos cuentan igual que en el login (5 → bloqueo de cuenta).
// Lo crea MainWindow con los minutos de Configuración (0 = nunca bloquear).
//
// Mapa del archivo:
// - BloqueoInactividad: Prepara el vigilante, sin arrancarlo (falta iniciar()).
// LÓGICA (lo que hace la pantalla):
// - iniciar: Empieza a vigilar.
// - detener: Deja de vigilar (MainWindow lo llama al cerrarse).
// - bloquear: Muestra la pantalla bloqueada; no vuelve hasta que se desbloquea o se cambia de
//   usuario.
// - verificar: Revisa la contraseña de quien tiene la sesión.
//
// Quién lo usa: MainWindow.
//
// PALABRAS QUE VAS A VER ACÁ
// - JFrame: una ventana común de Windows (con su barra y la X).
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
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
public class BloqueoInactividad {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(BloqueoInactividad.class);

    // Ventana principal: se usa de dueña del diálogo y para copiar su posición y tamaño.
    private final JFrame ventana;
    // Quien tiene la sesión; es la persona cuya contraseña desbloquea.
    private final Usuario usuario;
    // Verifica la contraseña (con el mismo conteo de intentos fallidos que el login).
    private final UsuarioService usuarioService;
    // Acción para "Cambiar de usuario" (la define quien crea el bloqueo; puede ser null).
    private final Runnable cambiarUsuario;
    // Cuenta regresiva de inactividad; dispara una sola vez y se reinicia con cada actividad.
    private final Timer temporizador;
    // Escucha global de eventos de mouse y teclado que reinicia el temporizador.
    private final AWTEventListener actividad;
    // true entre iniciar() y detener(): el vigilante está funcionando.
    private boolean activo;
    // true mientras la pantalla de bloqueo está visible; evita bloquear dos veces y no cuenta actividad.
    private volatile boolean bloqueado;

    // Prepara el vigilante, sin arrancarlo (falta iniciar()). Cualquier clic, tecla o movimiento del
    // mouse vuelve a empezar la cuenta.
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

    // Empieza a vigilar. Si ya estaba vigilando, no hace nada.
    public void iniciar() {
        if (activo) return;
        activo = true;
        Toolkit.getDefaultToolkit().addAWTEventListener(actividad,
            AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK
            | AWTEvent.MOUSE_WHEEL_EVENT_MASK | AWTEvent.KEY_EVENT_MASK);
        temporizador.start();
    }

    // Deja de vigilar (MainWindow lo llama al cerrarse).
    public void detener() {
        if (!activo) return;
        activo = false;
        Toolkit.getDefaultToolkit().removeAWTEventListener(actividad);
        temporizador.stop();
    }

    // Muestra la pantalla bloqueada; no vuelve hasta que se desbloquea o se cambia de usuario.
    // 1) Una ventana sin bordes ni X: la única salida es desbloquear o cambiar de usuario.
    // 2) En el medio: el título, quién tiene la sesión, la contraseña y dos botones.
    // 3) "Desbloquear" (o Enter) revisa la contraseña: bien → se destapa; mal → muestra el motivo.
    // "Cambiar de usuario" destapa y vuelve al login. Al salir, la cuenta regresiva empieza de nuevo.
    void bloquear() {
        if (bloqueado || !activo) return;
        bloqueado = true;
        temporizador.stop();

        // 1) Ventana sin bordes ni X.
        JDialog dialogo = new JDialog(ventana, "Pantalla bloqueada", true);
        dialogo.setUndecorated(true);
        dialogo.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);

        // 2) El contenido.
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

        // 3) Desbloquear: revisar la contraseña.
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
        // Cambiar de usuario: destapa y vuelve al login.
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

    // Revisa la contraseña de quien tiene la sesión. Devuelve null si está bien, o el motivo si no.
    // Ejemplo: Lucía intenta desbloquear la sesión de rocio con su propia contraseña → no se puede
    // (tiene que ser la misma persona).
    // Usa UsuarioService.autenticar (cuenta los intentos fallidos). Es static para poder probarlo sin ventanas.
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
