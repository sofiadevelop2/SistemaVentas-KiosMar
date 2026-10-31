package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.math.BigDecimal;
import java.sql.SQLException;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import com.kiosco.model.Usuario;
import com.kiosco.service.CajaService;

/**
 * Diálogo para registrar un movimiento manual de caja: ingreso (entra efectivo al cajón) o egreso
 * (retiro). Cubre el efectivo que entra o sale del cajón sin que haya una venta de por medio, por
 * ejemplo dejar cambio, pagar un servicio o retirar plata el dueño. Se abre desde
 * {@code ControlCajaPanel} y es modal (bloquea la ventana de atrás hasta cerrarse).
 *
 * <p>Qué ve el usuario: el operador, un campo Monto, un combo Motivo (editable, con opciones
 * distintas para ingreso y egreso) y una Descripción opcional. Al aceptar se pide una confirmación
 * con el monto y el motivo. Atajos: Alt+R registrar, Alt+C cancelar, Alt+M monto, Alt+O motivo,
 * Alt+D descripción; Enter en Monto o Descripción también acepta.
 *
 * <p>Reglas:
 * <ul>
 *   <li>El monto se lee como {@code BigDecimal} (número decimal exacto, sin errores de redondeo,
 *       que es lo correcto para dinero) y debe ser mayor a cero. Solo acepta punto como separador
 *       decimal (por ejemplo {@code 1500.50}).</li>
 *   <li>Si la descripción queda vacía se usa el motivo como descripción.</li>
 *   <li>El registro lo hace {@code CajaService.registrarIngreso} / {@code registrarEgreso}, que exige
 *       el permiso {@code CAJA_MOVIMIENTOS}, una caja abierta y un monto válido, y guarda el
 *       movimiento en una transacción propia. Este diálogo solo traduce esas excepciones a mensajes.</li>
 *   <li>El pago a proveedores no se hace acá: en el retiro hay un botón que lleva a Cuentas a Pagar.</li>
 * </ul>
 *
 * <p>Después de cerrarse, quien lo abrió consulta {@link #isAceptado()} para saber si se registró
 * algo y así refrescar sus totales.
 */
public class MovimientoManualDialog extends JDialog {
    
    /** Service que registra el movimiento y valida permiso, caja abierta y monto. */
    private final CajaService cajaService;
    /** Usuario que registra el movimiento (queda como autor del movimiento de caja). */
    private final Usuario usuarioActual;
    /** true = ingreso de efectivo; false = egreso (retiro). Cambia motivos, textos y color del botón. */
    private final boolean esIngreso;
    
    /** Monto a registrar, en pesos y con punto decimal. */
    private JTextField txtMonto;
    /** Motivo elegido de la lista o escrito a mano (el combo es editable). */
    private JComboBox<String> cmbMotivo;
    /** Detalle libre; es lo que se guarda como descripción del movimiento. */
    private JTextField txtDescripcion;
    private JButton btnAceptar;
    private JButton btnCancelar;
    /** Solo se crea en el retiro (egreso); en el ingreso queda null. */
    private JButton btnIrCuentasPagar;
    
    /** true solo si el movimiento se registró; se consulta con {@link #isAceptado()}. */
    private boolean aceptado = false;
    
    /**
     * Arma el diálogo modal.
     *
     * @param parent    ventana dueña (normalmente {@code MainWindow})
     * @param titulo    título de la ventana
     * @param esIngreso true para ingreso de efectivo, false para egreso
     * @param usuario   operador que registra el movimiento
     */
    public MovimientoManualDialog(java.awt.Frame parent, String titulo, boolean esIngreso, Usuario usuario) {
        super(parent, titulo, true);
        this.cajaService = new CajaService();
        this.usuarioActual = usuario;
        this.esIngreso = esIngreso;
        
        initializeComponents();
        setupLayout();
        setupEvents();
        setupDialog();
    }
    
    /**
     * Crea los campos y botones. Los motivos disponibles dependen del tipo de movimiento. El combo es
     * editable, así que el usuario también puede escribir un motivo propio.
     */
    private void initializeComponents() {
        txtMonto = new JTextField(15);
        txtMonto.setFont(com.kiosco.ui.soporte.Theme.FONT_ENTRADA);
        
        cmbMotivo = new JComboBox<>();
        if (esIngreso) {
            cmbMotivo.addItem("Fondo de cambio");
            cmbMotivo.addItem("Ingreso extra");
            cmbMotivo.addItem("Devolución de proveedor");
            cmbMotivo.addItem("Otro ingreso");
        } else {
            // "Pago de proveedor" NO está entre los motivos: este retiro saca el efectivo del cajón
            // pero no descuenta el saldo de la factura, así que el proveedor seguiría figurando como
            // impago. El camino completo es Cuentas a Pagar, que registra el pago y el egreso de caja
            // en la misma transacción; el botón "Ir a Cuentas a Pagar" lleva hasta ahí.
            cmbMotivo.addItem("Gasto operativo");
            cmbMotivo.addItem("Pago de servicios");
            cmbMotivo.addItem("Retiro personal");
            cmbMotivo.addItem("Otro egreso");
        }
        cmbMotivo.setEditable(true);
        cmbMotivo.setFont(com.kiosco.ui.soporte.Theme.FONT_BASE);
        
        txtDescripcion = new JTextField(30);
        txtDescripcion.setFont(com.kiosco.ui.soporte.Theme.FONT_BASE);
        btnAceptar = new JButton(esIngreso ? "Registrar Ingreso" : "Registrar Egreso");
        btnAceptar.setMnemonic(java.awt.event.KeyEvent.VK_R);
        btnCancelar = new JButton("Cancelar");
        btnCancelar.setMnemonic(java.awt.event.KeyEvent.VK_C);
    }
    
    /** Acomoda los componentes en una grilla (GridBagLayout); el egreso suma el aviso hacia Cuentas a Pagar. */
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        // Panel principal
        JPanel panelPrincipal = new JPanel(new GridBagLayout());
        panelPrincipal.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        
        // Título
        gbc.gridx = 0; gbc.gridy = 0; gbc.gridwidth = 2;
        JLabel lblTitulo = new JLabel(esIngreso ? "Ingreso de Efectivo" : "Egreso de Efectivo");
        lblTitulo.setFont(com.kiosco.ui.soporte.Theme.FONT_TITULO);
        panelPrincipal.add(lblTitulo, gbc);
        
        // Espacio
        gbc.gridy = 1;
        panelPrincipal.add(new JLabel(" "), gbc);
        
        // Usuario
        gbc.gridy = 2; gbc.gridwidth = 1;
        gbc.gridx = 0;
        JLabel lblUsuario = new JLabel("Operador:");
        lblUsuario.setFont(com.kiosco.ui.soporte.Theme.FONT_BASE);
        panelPrincipal.add(lblUsuario, gbc);
        gbc.gridx = 1;
        JLabel lblUsuarioValor = new JLabel(usuarioActual.getNombreCompleto());
        lblUsuarioValor.setFont(com.kiosco.ui.soporte.Theme.FONT_HEADER);
        panelPrincipal.add(lblUsuarioValor, gbc);
        
        // Monto
        gbc.gridx = 0; gbc.gridy = 3;
        JLabel lblMonto = com.kiosco.ui.soporte.Accesibilidad.etiqueta("Monto ($):", txtMonto, java.awt.event.KeyEvent.VK_M);
        lblMonto.setFont(com.kiosco.ui.soporte.Theme.FONT_BASE);
        panelPrincipal.add(lblMonto, gbc);
        gbc.gridx = 1;
        panelPrincipal.add(txtMonto, gbc);
        
        // Motivo
        gbc.gridx = 0; gbc.gridy = 4;
        JLabel lblMotivo = com.kiosco.ui.soporte.Accesibilidad.etiqueta("Motivo:", cmbMotivo, java.awt.event.KeyEvent.VK_O);
        lblMotivo.setFont(com.kiosco.ui.soporte.Theme.FONT_BASE);
        panelPrincipal.add(lblMotivo, gbc);
        gbc.gridx = 1;
        panelPrincipal.add(cmbMotivo, gbc);
        
        // Descripción
        gbc.gridx = 0; gbc.gridy = 5;
        JLabel lblDescripcion = com.kiosco.ui.soporte.Accesibilidad.etiqueta("Descripción:", txtDescripcion, java.awt.event.KeyEvent.VK_D);
        lblDescripcion.setFont(com.kiosco.ui.soporte.Theme.FONT_BASE);
        panelPrincipal.add(lblDescripcion, gbc);
        gbc.gridx = 1;
        panelPrincipal.add(txtDescripcion, gbc);
        
        // Instrucciones
        gbc.gridx = 0; gbc.gridy = 6; gbc.gridwidth = 2;
        String instruccion = esIngreso 
            ? "<html><i>Registre el ingreso de efectivo a la caja.</i></html>"
            : "<html><i>Registre el retiro de efectivo de la caja.</i></html>";
        JLabel lblInstrucciones = new JLabel(instruccion);
        lblInstrucciones.setForeground(com.kiosco.ui.soporte.Theme.TEXT_SECONDARY);
        lblInstrucciones.setFont(com.kiosco.ui.soporte.Theme.FONT_AYUDA);
        panelPrincipal.add(lblInstrucciones, gbc);
        
        // Panel de botones
        JPanel panelBotones = new JPanel(new FlowLayout());
        panelBotones.setBorder(BorderFactory.createEmptyBorder(15, 0, 0, 0));
        panelBotones.add(btnAceptar);
        panelBotones.add(btnCancelar);

        JPanel panelSur = new JPanel(new BorderLayout());
        panelSur.add(panelBotones, BorderLayout.CENTER);

        // Solo en el retiro: quien viene a sacar plata para pagarle a un proveedor no encuentra
        // ese motivo en el combo, así que se le indica a dónde ir.
        if (!esIngreso) {
            JPanel pAviso = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 0));
            pAviso.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
            JLabel lblAviso = new JLabel("¿Vas a pagarle a un proveedor?");
            lblAviso.setFont(com.kiosco.ui.soporte.Theme.FONT_AYUDA);
            lblAviso.setForeground(com.kiosco.ui.soporte.Theme.TEXT_SECONDARY);
            btnIrCuentasPagar = new JButton("Ir a Cuentas a Pagar");
            btnIrCuentasPagar.setFont(com.kiosco.ui.soporte.Theme.FONT_CHICA);
            btnIrCuentasPagar.setToolTipText(
                "Registra el pago contra la factura y el egreso de caja, todo junto.");
            pAviso.add(lblAviso);
            pAviso.add(btnIrCuentasPagar);
            panelSur.add(pAviso, BorderLayout.NORTH);
        }

        add(panelPrincipal, BorderLayout.CENTER);
        add(panelSur, BorderLayout.SOUTH);
    }
    
    /**
     * Conecta los eventos: aceptar, cancelar, ir a Cuentas a Pagar (solo en egreso), Enter en los
     * campos de texto, autocompletado de la descripción con el motivo y selección automática del monto.
     */
    private void setupEvents() {
        btnAceptar.addActionListener(this::handleAceptar);
        btnCancelar.addActionListener(this::handleCancelar);

        if (btnIrCuentasPagar != null) {
            btnIrCuentasPagar.addActionListener(e -> {
                java.awt.Window w = getOwner();
                dispose();   // se cierra primero: abrir la otra pantalla cierra la de atrás
                if (w instanceof MainWindow) {
                    ((MainWindow) w).abrirCuentasAPagar();
                } else {
                    com.kiosco.ui.soporte.Avisos.info(this, "Buscá Compras → Cuentas a Pagar en el menú.");
                }
            });
        }
        
        // Enter key para aceptar
        txtMonto.addActionListener(this::handleAceptar);
        txtDescripcion.addActionListener(this::handleAceptar);
        
        // Al elegir un motivo, si la descripción está vacía se completa con ese motivo
        // (después se puede editar). Si ya había texto escrito, no se pisa.
        cmbMotivo.addActionListener(e -> {
            if (txtDescripcion.getText().trim().isEmpty()) {
                txtDescripcion.setText((String) cmbMotivo.getSelectedItem());
            }
        });
        
        // Seleccionar todo el texto al enfocar
        txtMonto.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                SwingUtilities.invokeLater(() -> txtMonto.selectAll());
            }
        });
    }
    
    /** Ajustes finales de la ventana: tamaño, posición, cierre y color del botón de aceptar. */
    private void setupDialog() {
        // pack() calcula el alto según el caso: el "Egreso" tiene una fila extra
        // ("¿Vas a pagarle a un proveedor?") que el "Ingreso" no tiene.
        pack();
        setMinimumSize(new java.awt.Dimension(460, 300));
        setLocationRelativeTo(getParent());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
        
        // Ingreso en verde (positive). Egreso en naranja (warning) y no en rojo: "Registrar Egreso"
        // se corrige registrando el ingreso inverso, no es irreversible como Eliminar o Cerrar Caja
        // (ver Theme.variantForText()).
        if (esIngreso) {
            com.kiosco.ui.soporte.Theme.positive(btnAceptar);
        } else {
            com.kiosco.ui.soporte.Theme.warning(btnAceptar);
        }
        btnCancelar.setBorderPainted(false);
        btnCancelar.setFocusPainted(false);
    }
    
    /**
     * Valida el formulario, pide confirmación y registra el movimiento.
     *
     * <p>Pasos: 1) el monto no puede estar vacío ni ser un número inválido ni ser menor o igual a
     * cero (estas validaciones de formato se hacen acá para avisar sin molestar al service);
     * 2) si no hay descripción se usa el motivo; 3) se pide confirmación mostrando el monto;
     * 4) se registra con {@code CajaService} y se cierra el diálogo marcándolo como aceptado.
     *
     * <p>Errores: falta de permiso ({@code SinPermisoException}), falla de base de datos
     * ({@code SQLException}) y reglas de negocio del service ({@code IllegalStateException}, por
     * ejemplo caja cerrada) se muestran con un mensaje y el diálogo queda abierto para corregir.
     * Un monto con más de 2 decimales o demasiado grande lo rechaza el service con
     * {@code IllegalArgumentException}, que este método no captura.
     */
    private void handleAceptar(ActionEvent e) {
        try {
            String montoStr = txtMonto.getText().trim();
            
            if (montoStr.isEmpty()) {
                com.kiosco.ui.soporte.Avisos.error(this, "Debe ingresar el monto");
                txtMonto.requestFocus();
                return;
            }
            
            BigDecimal monto;
            try {
                monto = com.kiosco.util.Formato.parsearImporte(montoStr);
            } catch (NumberFormatException ex) {
                com.kiosco.ui.soporte.Avisos.error(this, "El monto ingresado no es válido");
                txtMonto.requestFocus();
                return;
            }
            
            if (monto.compareTo(BigDecimal.ZERO) <= 0) {
                com.kiosco.ui.soporte.Avisos.error(this, "El monto debe ser mayor a cero");
                txtMonto.requestFocus();
                return;
            }
            
            String motivo = (String) cmbMotivo.getSelectedItem();
            String descripcion = txtDescripcion.getText().trim();
            
            if (descripcion.isEmpty()) {
                descripcion = motivo;
            }
            
            // Confirmación antes de tocar la caja: evita registrar por error un monto mal tipeado.
            String tipoOperacion = esIngreso ? "ingreso" : "egreso";
            int option = JOptionPane.showConfirmDialog(
                this,
                "¿Confirma registrar el " + tipoOperacion + " de $" + com.kiosco.util.Formato.numero(monto) + "?\n" +
                "Motivo: " + motivo,
                "Confirmar " + (esIngreso ? "Ingreso" : "Egreso"),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE
            );
            
            if (option == JOptionPane.YES_OPTION) {
                // El service valida permiso, caja abierta y monto, y guarda el movimiento en el turno activo.
                if (esIngreso) {
                    cajaService.registrarIngreso(monto, descripcion, usuarioActual);
                } else {
                    cajaService.registrarEgreso(monto, descripcion, usuarioActual);
                }
                
                com.kiosco.ui.soporte.Avisos.exito(this, (esIngreso ? "Ingreso" : "Egreso") + " registrado correctamente");
                
                aceptado = true;
                dispose();
            }
            
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (SQLException ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "registrar el movimiento de caja", ex);
        } catch (IllegalStateException ex) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        }
    }
    
    /** Cierra el diálogo sin registrar nada. */
    private void handleCancelar(ActionEvent e) {
        aceptado = false;
        dispose();
    }
    
    /** @return true si el movimiento se registró; false si se canceló o se cerró la ventana */
    public boolean isAceptado() {
        return aceptado;
    }
}
