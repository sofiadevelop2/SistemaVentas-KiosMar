package com.kiosco.ui;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Usuario;
import com.kiosco.service.CajaService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.Timer;


/**
 * Diálogo modal para abrir el turno de caja. Un turno es el período en que la caja está operativa:
 * empieza con un efectivo inicial (el "fondo de caja" o cambio) y termina con el cierre y arqueo.
 * <p>
 * Qué ve el usuario: la fecha y hora actuales (solo lectura), un campo para el monto de apertura y
 * un aviso de estado. Acciones: "Abrir Caja" (Alt+A o Enter en el monto) y "Cancelar" (Alt+C).
 * <p>
 * Qué hace al abrirse: consulta a {@link CajaService} si ya hay un turno abierto.
 * <ul>
 *   <li>Abierto hoy: lo informa (quién y a qué hora), deshabilita el formulario y se cierra solo a
 *       los 3 segundos dando la caja por operativa.</li>
 *   <li>Abierto de un día anterior: avisa que debe cerrarse primero y no deja abrir otra.</li>
 *   <li>Sin turno abierto: pide el monto inicial.</li>
 * </ul>
 * Reglas: el monto no puede estar vacío ni ser negativo, y si supera $999.999 pide confirmar
 * (evita un cero de más al tipear). El permiso {@code CAJA_APERTURA_CIERRE}, los decimales y el
 * máximo los verifica {@code CajaService.abrirCaja}, que además guarda el turno y su movimiento
 * de apertura en una sola transacción. Quien lo invoca (ControlCajaPanel) consulta
 * {@link #isCajaAbierta()} para saber si quedó una caja operativa.
 */
public class AperturaCajaDialog extends JDialog {
    
    /** Service que sabe si hay turno abierto y que lo abre; aplica permisos y validaciones. */
    private final CajaService cajaService;

    /** Usuario que abre el turno; queda registrado como responsable de la caja. */
    private final Usuario usuarioActual;
    
    /** Efectivo con el que arranca el cajón; se lee como texto y se convierte a BigDecimal. */
    private JTextField txtMontoApertura;
    /** Fecha y hora de apertura, informativa (no editable). */
    private JTextField txtFechaHora;

    private JButton btnAbrirCaja;
    private JButton btnCancelar;
    /** Mensaje de estado: caja ya abierta, caja vieja pendiente de cierre o falta abrir. */
    private JLabel lblEstado;
    
    /** true si al cerrar el diálogo hay una caja operativa (se abrió ahora o ya estaba abierta hoy). */
    private boolean cajaAbierta = false;
    /** Temporizador que cierra el diálogo a los 3 s cuando ya hay caja abierta; se cancela si se cierra antes. */
    private Timer cierreAutomatico;
    
    /** Formato de la fecha y hora que se muestra en pantalla. */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    
    /**
     * Arma el diálogo y consulta de inmediato el estado de la caja.
     *
     * @param parent  ventana sobre la que se centra y a la que bloquea mientras está abierto
     * @param usuario quien abre el turno; sus permisos los verifica el service al confirmar
     */
    public AperturaCajaDialog(Frame parent, Usuario usuario) {
        super(parent, "Apertura de Caja", true);
        this.usuarioActual = usuario;
        this.cajaService = new CajaService();

        
        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        configurarVentana();
        verificarEstadoCaja();
    }
    
    /** Crea los campos, botones y la etiqueta de estado. */
    private void construirPantalla() {
        txtMontoApertura = new JTextField(15);
        txtFechaHora = new JTextField(20);
        txtFechaHora.setEditable(false);
        txtFechaHora.setText(LocalDateTime.now().format(DF));
        

        btnAbrirCaja = new JButton("Abrir Caja");
        btnAbrirCaja.setMnemonic(KeyEvent.VK_A);
        Theme.applyButtonStyle(btnAbrirCaja, "positive");

        btnCancelar = new JButton("Cancelar");
        btnCancelar.setMnemonic(KeyEvent.VK_C);
        Theme.applyButtonStyle(btnCancelar, "secondary");
        
        lblEstado = new JLabel(" ");
        lblEstado.setForeground(Theme.TEXT_INFO);
    }
    
    /** Ubica los componentes con GridBagLayout: fecha, monto, estado y botones. */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        
        // Panel principal
        JPanel mainPanel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        
        // Fecha y hora
        gbc.gridx = 0; gbc.gridy = 0;
        mainPanel.add(Accesibilidad.etiqueta("Fecha y Hora:", txtFechaHora, KeyEvent.VK_F), gbc);
        gbc.gridx = 1; gbc.gridwidth = 2;
        mainPanel.add(txtFechaHora, gbc);
        
        // Monto de apertura
        gbc.gridx = 0; gbc.gridy = 1; gbc.gridwidth = 1;
        mainPanel.add(Accesibilidad.etiqueta("Monto Apertura $:", txtMontoApertura, KeyEvent.VK_M), gbc);
        gbc.gridx = 1;
        mainPanel.add(txtMontoApertura, gbc);
        gbc.gridx = 2;
        mainPanel.add(new JLabel("(Efectivo en caja al iniciar)"), gbc);
        
        // Estado
        gbc.gridx = 0; gbc.gridy = 2; gbc.gridwidth = 3;
        mainPanel.add(lblEstado, gbc);
        
        // Botones
        gbc.gridy = 3; gbc.gridwidth = 1;
        gbc.anchor = GridBagConstraints.CENTER;
        mainPanel.add(btnAbrirCaja, gbc);
        gbc.gridx = 2;
        mainPanel.add(btnCancelar, gbc);
        
        add(mainPanel, BorderLayout.CENTER);
    }
    
    /** Conecta los botones y la tecla Enter del campo de monto con sus acciones. */
    private void conectarEventos() {
        btnAbrirCaja.addActionListener(this::confirmarApertura);
        btnCancelar.addActionListener(this::cancelar);
        
        // Enter en monto de apertura
        txtMontoApertura.addActionListener(this::confirmarApertura);
    }
    
    /** Define tamaño, posición y comportamiento de cierre de la ventana. */
    private void configurarVentana() {
        // pack() deja que GridBagLayout calcule el tamaño que necesita el contenido;
        // un tamaño fijo haría colapsar los campos de fecha y monto.
        pack();
        setMinimumSize(new Dimension(420, 220));
        setLocationRelativeTo(getParent());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
    }
    
    /**
     * Consulta el estado de la caja y deja el formulario acorde (tres casos posibles).
     * <p>
     * Se distingue "abierta hoy" de "abierta de días anteriores" porque en el segundo caso el turno
     * viejo nunca se cerró: abrir otro mezclaría dos jornadas en un mismo arqueo, por eso el
     * sistema admite un único turno abierto y obliga a cerrar el anterior.
     * Si la consulta falla (SQLException) muestra el error en la etiqueta de estado.
     */
    private void verificarEstadoCaja() {
        try {
            // Una sola consulta: el turno abierto (si hay) dice él mismo si es de hoy.
            CajaTurno turnoAbierto = cajaService.getTurnoActivo();
            if (turnoAbierto != null && turnoAbierto.seAbrioHoy()) {
                // Caso 1: ya hay caja abierta hoy. Se informa quién y cuándo, y no se permite abrir otra.
                lblEstado.setText(Theme.OK + " Caja ya abierta hoy a las " + 
                    turnoAbierto.getFechaApertura().format(DateTimeFormatter.ofPattern("HH:mm")) + 
                    " por " + turnoAbierto.getUsuario().getNombreCompleto());
                lblEstado.setForeground(Theme.BADGE_ACTIVE_TEXT);
                btnAbrirCaja.setEnabled(false);
                txtMontoApertura.setEnabled(false);
                
                // Se da la caja por operativa y el diálogo se cierra solo a los 3 segundos,
                // dejando tiempo para leer el aviso (el Timer corre una sola vez).
                cierreAutomatico = new Timer(3000, e -> {
                    cajaAbierta = true;
                    dispose();
                });
                cierreAutomatico.setRepeats(false);
                cierreAutomatico.start();
            } else if (turnoAbierto != null) {
                // Caso 2: hay un turno abierto de días anteriores; debe cerrarse antes de abrir uno nuevo.
                lblEstado.setText(Theme.AVISO + " Existe caja abierta de días anteriores. Debe cerrarla primero.");
                lblEstado.setForeground(Theme.BADGE_WARNING_TEXT);
                btnAbrirCaja.setEnabled(false);
                txtMontoApertura.setEnabled(false);
            } else {
                // Caso 3: no hay ningún turno abierto; se pide el monto inicial.
                lblEstado.setText(Theme.AVISO + " Debe abrir la caja para comenzar a operar");
                lblEstado.setForeground(Theme.BADGE_WARNING_TEXT);
                txtMontoApertura.requestFocus();
            }
        } catch (SQLException ex) {
            lblEstado.setText("Error al verificar estado de caja: " + ex.getMessage());
            lblEstado.setForeground(Theme.TEXT_DANGER);
        }
    }
    
    /**
     * Acción de "Abrir Caja": valida el monto en pantalla y le pide al service que abra el turno.
     * <p>
     * Pasos: 1) validar el formato del monto, 2) convertirlo a BigDecimal (tipo exacto para dinero,
     * sin los errores de redondeo de double), 3) {@code CajaService.abrirCaja}, que verifica el
     * permiso, crea el turno y registra la auditoría, 4) avisar y cerrar con la caja operativa.
     * <ul>
     *   <li>{@code SinPermisoException}: el usuario no puede abrir caja; se informa sin tratarlo como falla.</li>
     *   <li>{@code IllegalArgumentException}: monto inválido; se muestra el motivo y se vuelve al campo.</li>
     *   <li>{@code SQLException}: falló la base; el service ya deshizo la operación (rollback).</li>
     *   <li>{@code IllegalStateException}: el service detectó que ya existe una caja abierta.</li>
     * </ul>
     */
    private void confirmarApertura(ActionEvent e) {
    try {
        // Valida el monto antes de pedirle al service que abra el turno.
        validarCampos();
        
        BigDecimal montoApertura = Formato.parsearImporte(txtMontoApertura.getText());
        cajaService.abrirCaja(usuarioActual, montoApertura);
        
        Avisos.exito(this, "Caja abierta exitosamente");
        cajaAbierta = true;
        dispose();
        
    } catch (SinPermisoException ex) {
        UiErrores.sinPermiso(this, ex);
    } catch (IllegalArgumentException ex) {
        Avisos.advertencia(this, ex.getMessage());
        txtMontoApertura.requestFocus();
    } catch (IllegalStateException ex) {
        // Por ejemplo "Ya existe una caja abierta" (otra PC la abrió recién).
        Avisos.advertencia(this, ex.getMessage());
    } catch (SQLException ex) {
        UiErrores.operacion(this, "abrir la caja", ex);
    }
    }
    /**
     * Validación de pantalla del monto de apertura (el service vuelve a validar, esta es solo la
     * primera barrera para dar un mensaje rápido).
     * <p>
     * Rechaza vacío, texto no numérico y negativos. Un monto mayor a $999.999 no se rechaza: se pide
     * confirmación, porque puede ser real pero casi siempre es un error de tipeo.
     *
     * @throws IllegalArgumentException con el mensaje para el usuario; también si no confirma el monto alto
     */
    private void validarCampos() {
    String montoStr = txtMontoApertura.getText().trim();
    
    if (montoStr.isEmpty()) {
        throw new IllegalArgumentException("Debe ingresar el monto de apertura.");
    }
    
    try {
        BigDecimal monto = Formato.parsearImporte(montoStr);
        if (monto.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El monto de apertura no puede ser negativo.");
        }

        // Techo razonable de $999.999: por encima se pide confirmación explícita
        // para evitar errores de tipeo (por ejemplo, un cero de más).
        BigDecimal TECHO = new BigDecimal("999999");
        if (monto.compareTo(TECHO) > 0) {
            int confirmacion = JOptionPane.showConfirmDialog(
                this,
                "El monto de apertura es " + Formato.moneda(monto) + ".\n¿Está seguro que es correcto?",
                "Monto inusualmente alto",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
            );
            if (confirmacion != JOptionPane.YES_OPTION) {
                throw new IllegalArgumentException("Apertura cancelada. Revisá el monto.");
            }
        }
    } catch (NumberFormatException ex) {
        throw new IllegalArgumentException("El monto ingresado no es un formato numérico válido.");
    }
    }
    /** Acción de "Cancelar": cierra sin abrir nada y deja {@code cajaAbierta} en false. */
    private void cancelar(ActionEvent e) {
        cajaAbierta = false;
        dispose();
    }
    
    /**
     * @return true si, al cerrarse el diálogo, hay una caja operativa: la acaba de abrir este
     *         diálogo o ya estaba abierta hoy. false si canceló o no pudo abrirse.
     */
    public boolean isCajaAbierta() {
        return cajaAbierta;
    }

    /** Cierra el diálogo y cancela el temporizador de cierre automático, si estaba corriendo. */
    @Override
    public void dispose() {
        if (cierreAutomatico != null) cierreAutomatico.stop();
        super.dispose();
    }
}
