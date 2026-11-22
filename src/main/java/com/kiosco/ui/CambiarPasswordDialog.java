package com.kiosco.ui;

import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.MensajesDeError;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;

import javax.swing.*;

/**
 * Cambio obligatorio de contraseña tras un reseteo administrativo.
 *
 * Cuando un administrador resetea la contraseña de un usuario, el sistema genera una temporal y
 * marca la cuenta con debe_cambiar_password. Este diálogo es el paso que obliga a elegir una
 * contraseña propia. Pide la actual (precargada con la temporal que se acaba de usar), la nueva y su
 * repetición; la nueva se guarda con UsuarioService.cambiarPasswordPropia, que no exige
 * permisos de administración porque la operación autoriza a quien conoce la contraseña vigente.
 *
 * Se abre desde LoginFrame cuando el usuario autentica con debe_cambiar_password
 * en true, ANTES de abrir MainWindow: la idea es que nadie entre al sistema con la
 * contraseña temporal todavía activa.
 *
 * Sobre poder cancelar: el diálogo SE PUEDE cerrar, y al hacerlo el login se aborta
 * y se vuelve a la pantalla de acceso. No se abre MainWindow ni se inicia sesión.
 * La alternativa —un modal sin salida— daría la misma garantía de seguridad (en los
 * dos casos no se entra) pero dejaría trabado a quien abrió la aplicación por error
 * o se sentó en la terminal equivocada, sin más salida que matar el proceso. La
 * contraseña temporal sigue vigente hasta que se cambie, así que cancelar no gana
 * nada: la próxima vez vuelve a pedirlo.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - CambiarPasswordDialog: ventana de login sobre la que se centra.
 * LÓGICA (lo que hace la pantalla):
 * - cambiarContrasena: Acción de "Cambiar y entrar".
 * - isCambiada: true si el usuario completó el cambio; false si canceló o cerró.
 * - getUsuarioActualizado: El usuario releído tras el cambio (con debe_cambiar_password ya en
 *   false).
 * DISEÑO (cómo se ve):
 * - construirPantalla: Arma el formulario: aviso, tres campos de contraseña, línea de error y
 *   botones.
 * - etiqueta: Etiqueta asociada a su campo (lector de pantalla + Alt+tecla).
 */
public class CambiarPasswordDialog extends JDialog {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(CambiarPasswordDialog.class);

    /** Service que valida la política de contraseñas y guarda el hash nuevo. */
    private final UsuarioService usuarioService;
    /** Usuario que acaba de autenticarse con la contraseña temporal. */
    private final Usuario usuario;

    private JPasswordField txtActual;
    private JPasswordField txtNueva;
    private JPasswordField txtRepetir;
    /** Línea de error visible dentro del diálogo (en lugar de ventanas emergentes). */
    private JLabel lblError;

    /** Usuario ya actualizado si el cambio se completó; null si se canceló. */
    private Usuario usuarioActualizado = null;

    /**
     * @param parent ventana de login sobre la que se centra
     * @param usuario quien debe cambiar su contraseña
     * @param usuarioService service que realiza el cambio
     * @param passwordUsadaEnLogin la contraseña temporal que acaba de tipear; si no es null se
     * precarga en "actual" para no pedirla dos veces
     */
    public CambiarPasswordDialog(Window parent, Usuario usuario, UsuarioService usuarioService,
                                 String passwordUsadaEnLogin) {
        super(parent, "Cambio de contraseña obligatorio", ModalityType.APPLICATION_MODAL);
        this.usuario = usuario;
        this.usuarioService = usuarioService;

        construirPantalla();
        // La contraseña con la que acaba de entrar ya la sabemos: se precarga para que
        // no tenga que tipearla dos veces, y el foco arranca en la nueva.
        if (passwordUsadaEnLogin != null) txtActual.setText(passwordUsadaEnLogin);

        pack();
        setLocationRelativeTo(parent);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Acción de "Cambiar y entrar".
     *
     * Pasos: 1) comprobar en pantalla que la nueva y su repetición coincidan (evita guardar una
     * contraseña mal tipeada, ya que los caracteres no se ven), 2) delegar en
     * cambiarPasswordPropia, 3) si sale bien, guardar el usuario releído, avisar y cerrar.
     * Los errores de validación (largo, igual a la actual, actual incorrecta) se muestran en la
     * línea roja del propio diálogo y la ventana queda abierta para corregir.
     */
    private void cambiarContrasena(ActionEvent e) {
        String actual  = new String(txtActual.getPassword());
        String nueva   = new String(txtNueva.getPassword());
        String repetir = new String(txtRepetir.getPassword());

        if (!nueva.equals(repetir)) {
            lblError.setText("La nueva contraseña y su repetición no coinciden.");
            return;
        }

        try {
            // El Service valida largo, que sea distinta de la actual, y verifica la
            // vigente contra el hash. Acá solo se muestra lo que devuelva.
            usuarioActualizado = usuarioService.cambiarPasswordPropia(usuario, actual, nueva);
            Avisos.exito(this, "Contraseña actualizada.");
            dispose();
        } catch (IllegalArgumentException | IllegalStateException ex) {
            lblError.setText(ex.getMessage());
        } catch (Exception ex) {
            log.error("No se pudo cambiar la contraseña de {}: {}", usuario.getUsername(), ex.getMessage(), ex);
            lblError.setText(UiErrores.paraEtiqueta(MensajesDeError.fallaBreve("cambiar la contraseña", ex)));
        }
    }

    /** true si el usuario completó el cambio; false si canceló o cerró. */
    public boolean isCambiada() {
        return usuarioActualizado != null;
    }

    /** El usuario releído tras el cambio (con debe_cambiar_password ya en false). */
    public Usuario getUsuarioActualizado() {
        return usuarioActualizado;
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /** Arma el formulario: aviso, tres campos de contraseña, línea de error y botones. */
    private void construirPantalla() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(15, 20, 15, 20));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5, 5, 5, 5);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        int y = 0;

        JLabel lblAviso = new JLabel("<html><b>Tu contraseña fue restablecida.</b><br>"
                + "Elegí una nueva para poder entrar al sistema.</html>");
        g.gridx = 0; g.gridy = y++; g.gridwidth = 2;
        panel.add(lblAviso, g);

        g.gridwidth = 1;

        txtActual = new JPasswordField(18);
        g.gridx = 0; g.gridy = y; panel.add(etiqueta("Contraseña actual:", txtActual, KeyEvent.VK_A), g);
        g.gridx = 1; g.gridy = y++; panel.add(txtActual, g);

        txtNueva = new JPasswordField(18);
        g.gridx = 0; g.gridy = y; panel.add(etiqueta("Contraseña nueva:", txtNueva, KeyEvent.VK_N), g);
        g.gridx = 1; g.gridy = y++; panel.add(txtNueva, g);

        txtRepetir = new JPasswordField(18);
        g.gridx = 0; g.gridy = y; panel.add(etiqueta("Repetir nueva:", txtRepetir, KeyEvent.VK_R), g);
        g.gridx = 1; g.gridy = y++; panel.add(txtRepetir, g);

        lblError = new JLabel(" ");
        lblError.setForeground(Theme.BADGE_DANGER_TEXT);
        g.gridx = 0; g.gridy = y++; g.gridwidth = 2;
        panel.add(lblError, g);

        JButton btnCambiar = new JButton("Cambiar y entrar");
        JButton btnCancelar = new JButton("Cancelar");
        btnCambiar.addActionListener(this::cambiarContrasena);
        btnCancelar.addActionListener(e -> dispose());

        JPanel pBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        pBtns.add(btnCancelar);
        pBtns.add(btnCambiar);
        g.gridx = 0; g.gridy = y; g.gridwidth = 2;
        panel.add(pBtns, g);

        getRootPane().setDefaultButton(btnCambiar);
        add(panel);

        SwingUtilities.invokeLater(() -> txtNueva.requestFocusInWindow());
    }

    /** Etiqueta asociada a su campo (lector de pantalla + Alt+tecla). */
    private static JLabel etiqueta(String texto, JPasswordField campo, int mnemonico) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setLabelFor(campo);
        etiqueta.setDisplayedMnemonic(mnemonico);
        campo.getAccessibleContext().setAccessibleName(texto.replace(":", ""));
        return etiqueta;
    }
}
