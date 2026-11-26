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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La ventana que obliga a cambiar la contraseña provisoria antes de entrar.
// Ejemplo: el admin reseteó la contraseña de Lucía → Lucía entra con "K7XM3PQA" → se abre esta
// ventana → elige "mi perro toto" → recién ahí entra al sistema.
// La abre LoginFrame, ANTES de abrir el sistema: así nadie trabaja con la contraseña provisoria.
// La actual viene ya cargada (la que acaba de usar) y el cursor va a la nueva.
// Se puede cancelar: se vuelve al login sin entrar. La próxima vez lo vuelve a pedir.
// El cambio lo hace UsuarioService.cambiarPasswordPropia (no pide permiso de administrador:
// alcanza con saber la contraseña actual).
//
// Mapa del archivo:
// - CambiarPasswordDialog: Abre la ventana centrada sobre el login.
// LÓGICA (lo que hace la pantalla):
// - cambiarContrasena: Botón "Cambiar y entrar".
// - isCambiada: true si cambió la contraseña; false si canceló o cerró.
// - getUsuarioActualizado: El usuario leído de nuevo después del cambio (ya sin la marca de "debe
//   cambiarla").
// DISEÑO (cómo se ve):
// - construirPantalla: Arma el formulario:
// - etiqueta: La etiqueta unida a su campo, con Alt+letra y nombre para el lector de pantalla.
//
// Quién lo usa: LoginFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - SwingUtilities.invokeLater: hacerlo "en un ratito", cuando la pantalla esté libre.
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - log.info / warn / error: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class CambiarPasswordDialog extends JDialog {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(CambiarPasswordDialog.class);

    // Service que valida la política de contraseñas y guarda el hash nuevo.
    private final UsuarioService usuarioService;
    // Usuario que acaba de autenticarse con la contraseña temporal.
    private final Usuario usuario;

    private JPasswordField txtActual;
    private JPasswordField txtNueva;
    private JPasswordField txtRepetir;
    // Línea de error visible dentro del diálogo (en lugar de ventanas emergentes).
    private JLabel lblError;

    // Usuario ya actualizado si el cambio se completó; null si se canceló.
    private Usuario usuarioActualizado = null;

    // Abre la ventana centrada sobre el login. passwordUsadaEnLogin = la provisoria que acaba de
    // escribir: se carga en "actual" para no pedirla dos veces.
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

    // Botón "Cambiar y entrar".
    // Ejemplo: nueva "toto1234" y repetir "toto1243" → "La nueva contraseña y su repetición no coinciden."
    // 1) La nueva y la repetición tienen que ser iguales (los caracteres no se ven: así no se guarda
    //    una mal tipeada).
    // 2) UsuarioService la cambia (revisa el largo, que sea distinta y que la actual sea correcta).
    // 3) Bien: avisa y cierra.
    // Los errores se muestran en la línea roja y la ventana sigue abierta.
    private void cambiarContrasena(ActionEvent e) {
        String actual  = new String(txtActual.getPassword());
        String nueva   = new String(txtNueva.getPassword());
        String repetir = new String(txtRepetir.getPassword());

        // 1) ¿Coinciden?
        if (!nueva.equals(repetir)) {
            lblError.setText("La nueva contraseña y su repetición no coinciden.");
            return;
        }

        try {
            // 2) Cambiarla.
            usuarioActualizado = usuarioService.cambiarPasswordPropia(usuario, actual, nueva);
            // 3) Listo.
            Avisos.exito(this, "Contraseña actualizada.");
            dispose();
        } catch (IllegalArgumentException | IllegalStateException ex) {
            // No cumple una regla (muy corta, igual a la actual, actual incorrecta): el motivo en rojo.
            lblError.setText(ex.getMessage());
        } catch (Exception ex) {
            // Falla de la base: se anota y se avisa en rojo.
            log.error("No se pudo cambiar la contraseña de {}: {}", usuario.getUsername(), ex.getMessage(), ex);
            lblError.setText(UiErrores.paraEtiqueta(MensajesDeError.fallaBreve("cambiar la contraseña", ex)));
        }
    }

    // true si cambió la contraseña; false si canceló o cerró.
    public boolean isCambiada() {
        return usuarioActualizado != null;
    }

    // El usuario leído de nuevo después del cambio (ya sin la marca de "debe cambiarla").
    public Usuario getUsuarioActualizado() {
        return usuarioActualizado;
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Arma el formulario:
    // Ejemplo:
    //   Tu contraseña fue restablecida. Elegí una nueva para poder entrar al sistema.
    //   Contraseña actual: [••••]   Contraseña nueva: [••••]   Repetir nueva: [••••]
    //   (línea roja si hay un error, por ejemplo si las dos nuevas no coinciden)
    //   [Cambiar y entrar] [Cancelar]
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

    // La etiqueta unida a su campo, con Alt+letra y nombre para el lector de pantalla.
    // Ejemplo: etiqueta("Contraseña nueva:", txtNueva, KeyEvent.VK_N).
    private static JLabel etiqueta(String texto, JPasswordField campo, int mnemonico) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setLabelFor(campo);
        etiqueta.setDisplayedMnemonic(mnemonico);
        campo.getAccessibleContext().setAccessibleName(texto.replace(":", ""));
        return etiqueta;
    }
}
