package com.kiosco.ui;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Usuario;
import com.kiosco.service.CajaService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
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

/**
 * Diálogo para registrar un movimiento manual de caja: ingreso (entra efectivo al cajón) o egreso
 * (retiro). Cubre el efectivo que entra o sale del cajón sin que haya una venta de por medio, por
 * ejemplo dejar cambio, pagar un servicio o retirar plata el dueño. Se abre desde
 * ControlCajaPanel y es modal (bloquea la ventana de atrás hasta cerrarse).
 *
 * Qué ve el usuario: el operador, un campo Monto, un combo Motivo (editable, con opciones
 * distintas para ingreso y egreso) y una Descripción opcional. Al aceptar se pide una confirmación
 * con el monto y el motivo. Atajos: Alt+R registrar, Alt+C cancelar, Alt+M monto, Alt+O motivo,
 * Alt+D descripción; Enter en Monto o Descripción también acepta.
 *
 * Reglas:
 * - El monto se lee como BigDecimal (número decimal exacto, sin errores de redondeo,
 *   que es lo correcto para dinero) y debe ser mayor a cero. Solo acepta punto como separador
 *   decimal (por ejemplo 1500.50).
 * - Si la descripción queda vacía se usa el motivo como descripción.
 * - El registro lo hace CajaService.registrarIngreso / registrarEgreso, que exige
 *   el permiso CAJA_MOVIMIENTOS, una caja abierta y un monto válido, y guarda el
 *   movimiento en una transacción propia. Este diálogo solo traduce esas excepciones a mensajes.
 * - El pago a proveedores no se hace acá: en el retiro hay un botón que lleva a Cuentas a Pagar.
 *
 * Después de cerrarse, quien lo abrió consulta isAceptado() para saber si se registró
 * algo y así refrescar sus totales.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - MovimientoManualDialog: Arma el diálogo modal.
 * LÓGICA (lo que hace la pantalla):
 * - conectarEventos: Conecta los eventos: aceptar, cancelar, ir a Cuentas a Pagar (solo en
 *   egreso), Enter en los campos de texto, autocompletado de la descripción con el motivo y
 *   selección automática del monto.
 * - aceptarMovimiento: Valida el formulario, pide confirmación y registra el movimiento.
 * - cancelarMovimiento: Cierra el diálogo sin registrar nada.
 * - isAceptado: true si el movimiento se registró; false si se canceló o se cerró la ventana.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea los campos y botones.
 * - ubicarComponentes: Acomoda los componentes en una grilla (GridBagLayout); el egreso suma el
 *   aviso hacia Cuentas a Pagar.
 * - armarFormulario: Título, operador, monto, motivo, descripción y la instrucción de abajo.
 * - armarBotones: Aceptar y Cancelar; en un retiro, además, el atajo a Cuentas a Pagar.
 * - configurarVentana: Ajustes finales de la ventana: tamaño, posición, cierre y color del botón
 *   de aceptar.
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
    
    /** true solo si el movimiento se registró; se consulta con isAceptado(). */
    private boolean aceptado = false;
    
    /**
     * Arma el diálogo modal.
     *
     * @param parent ventana dueña (normalmente MainWindow)
     * @param titulo título de la ventana
     * @param esIngreso true para ingreso de efectivo, false para egreso
     * @param usuario operador que registra el movimiento
     */
    public MovimientoManualDialog(Frame parent, String titulo, boolean esIngreso, Usuario usuario) {
        super(parent, titulo, true);
        this.cajaService = new CajaService();
        this.usuarioActual = usuario;
        this.esIngreso = esIngreso;
        
        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        configurarVentana();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    /**
     * Conecta los eventos.
     * 1) Botones Aceptar y Cancelar.
     * 2) Solo en egreso: "Ir a Cuentas a Pagar", que cierra este diálogo y abre esa pantalla.
     * 3) Enter en el monto o en la descripción acepta.
     * 4) Al elegir un motivo, si la descripción está vacía se completa con él.
     * 5) Al entrar al campo del monto, se selecciona todo para escribir encima.
     */
    private void conectarEventos() {
        // 1) Aceptar y Cancelar.
        btnAceptar.addActionListener(this::aceptarMovimiento);
        btnCancelar.addActionListener(this::cancelarMovimiento);

        // 2) Ir a Cuentas a Pagar (solo existe en egreso).
        if (btnIrCuentasPagar != null) {
            btnIrCuentasPagar.addActionListener(e -> {
                Window w = getOwner();
                dispose();   // se cierra primero: abrir la otra pantalla cierra la de atrás
                if (w instanceof MainWindow) {
                    ((MainWindow) w).abrirCuentasAPagar();
                } else {
                    Avisos.info(this, "Buscá Compras → Cuentas a Pagar en el menú.");
                }
            });
        }
        
        // 3) Enter para aceptar.
        txtMonto.addActionListener(this::aceptarMovimiento);
        txtDescripcion.addActionListener(this::aceptarMovimiento);
        
        // 4) Al elegir un motivo, si la descripción está vacía se completa con ese motivo
        // (después se puede editar). Si ya había texto escrito, no se pisa.
        cmbMotivo.addActionListener(e -> {
            if (txtDescripcion.getText().trim().isEmpty()) {
                txtDescripcion.setText((String) cmbMotivo.getSelectedItem());
            }
        });
        
        // 5) Seleccionar todo el monto al entrar al campo.
        txtMonto.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                SwingUtilities.invokeLater(() -> txtMonto.selectAll());
            }
        });
    }
    
    /**
     * Valida el formulario, pide confirmación y registra el movimiento.
     *
     * 1) El monto no puede estar vacío, ni ser un número inválido, ni ser cero o menos (se
     *    controla acá para avisar rápido).
     * 2) Si no hay descripción, se usa el motivo.
     * 3) Pedir confirmación mostrando el monto y el motivo.
     * 4) Si confirma: registrarlo con CajaService (ingreso o egreso), avisar y cerrar el diálogo
     *    marcado como aceptado.
     * Si falla, según el error (el diálogo queda abierto para corregir):
     * - SinPermisoException: se avisa que no tiene permiso.
     * - SQLException: falló la base.
     * - IllegalStateException: una regla del service (por ejemplo, la caja está cerrada).
     * Un monto con más de 2 decimales o demasiado grande lo rechaza el service con
     * IllegalArgumentException, que este método no captura.
     */
    private void aceptarMovimiento(ActionEvent e) {
        try {
            // 1) Monto: no vacío, número válido y mayor a cero.
            String montoStr = txtMonto.getText().trim();
            
            if (montoStr.isEmpty()) {
                Avisos.error(this, "Debe ingresar el monto");
                txtMonto.requestFocus();
                return;
            }
            
            BigDecimal monto;
            try {
                monto = Formato.parsearImporte(montoStr);
            } catch (NumberFormatException ex) {
                Avisos.error(this, "El monto ingresado no es válido");
                txtMonto.requestFocus();
                return;
            }
            
            if (monto.compareTo(BigDecimal.ZERO) <= 0) {
                Avisos.error(this, "El monto debe ser mayor a cero");
                txtMonto.requestFocus();
                return;
            }
            
            // 2) Sin descripción, se usa el motivo.
            String motivo = (String) cmbMotivo.getSelectedItem();
            String descripcion = txtDescripcion.getText().trim();
            
            if (descripcion.isEmpty()) {
                descripcion = motivo;
            }
            
            // 3) Confirmación antes de tocar la caja: evita registrar por error un monto mal tipeado.
            String tipoOperacion = esIngreso ? "ingreso" : "egreso";
            int option = JOptionPane.showConfirmDialog(
                this,
                "¿Confirma registrar el " + tipoOperacion + " de $" + Formato.numero(monto) + "?\n" +
                "Motivo: " + motivo,
                "Confirmar " + (esIngreso ? "Ingreso" : "Egreso"),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE
            );
            
            if (option == JOptionPane.YES_OPTION) {
                // 4) El service valida permiso, caja abierta y monto, y guarda el movimiento en el turno activo.
                if (esIngreso) {
                    cajaService.registrarIngreso(monto, descripcion, usuarioActual);
                } else {
                    cajaService.registrarEgreso(monto, descripcion, usuarioActual);
                }
                
                Avisos.exito(this, (esIngreso ? "Ingreso" : "Egreso") + " registrado correctamente");
                
                aceptado = true;
                dispose();
            }
            
        } catch (SinPermisoException ex) {
            // Si falla por permiso: avisar.
            UiErrores.sinPermiso(this, ex);
        } catch (SQLException ex) {
            // Si falla la base: avisar.
            UiErrores.operacion(this, "registrar el movimiento de caja", ex);
        } catch (IllegalStateException ex) {
            // Si falla una regla del service (por ejemplo, caja cerrada): avisar.
            Avisos.advertencia(this, ex.getMessage());
        }
    }
    
    /** Cierra el diálogo sin registrar nada. */
    private void cancelarMovimiento(ActionEvent e) {
        aceptado = false;
        dispose();
    }
    
    /** @return true si el movimiento se registró; false si se canceló o se cerró la ventana */
    public boolean isAceptado() {
        return aceptado;
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    /**
     * Crea los campos y botones. Los motivos disponibles dependen del tipo de movimiento. El combo es
     * editable, así que el usuario también puede escribir un motivo propio.
     */
    private void construirPantalla() {
        txtMonto = new JTextField(15);
        txtMonto.setFont(Theme.FONT_ENTRADA);
        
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
        cmbMotivo.setFont(Theme.FONT_BASE);
        
        txtDescripcion = new JTextField(30);
        txtDescripcion.setFont(Theme.FONT_BASE);
        btnAceptar = new JButton(esIngreso ? "Registrar Ingreso" : "Registrar Egreso");
        btnAceptar.setMnemonic(KeyEvent.VK_R);
        btnCancelar = new JButton("Cancelar");
        btnCancelar.setMnemonic(KeyEvent.VK_C);
    }
    
    /** Acomoda los componentes en una grilla (GridBagLayout); el egreso suma el aviso hacia Cuentas a Pagar. */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        add(armarFormulario(), BorderLayout.CENTER);
        add(armarBotones(), BorderLayout.SOUTH);
    }

    /** Título, operador, monto, motivo, descripción y la instrucción de abajo. */
    private JPanel armarFormulario() {
        JPanel panelPrincipal = new JPanel(new GridBagLayout());
        panelPrincipal.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(8, 8, 8, 8);
        ubicacion.anchor = GridBagConstraints.WEST;
        ubicacion.fill = GridBagConstraints.HORIZONTAL;
        
        // Título
        ubicacion.gridx = 0; ubicacion.gridy = 0; ubicacion.gridwidth = 2;
        JLabel lblTitulo = new JLabel(esIngreso ? "Ingreso de Efectivo" : "Egreso de Efectivo");
        lblTitulo.setFont(Theme.FONT_TITULO);
        panelPrincipal.add(lblTitulo, ubicacion);
        
        // Espacio
        ubicacion.gridy = 1;
        panelPrincipal.add(new JLabel(" "), ubicacion);
        
        // Usuario
        ubicacion.gridy = 2; ubicacion.gridwidth = 1;
        ubicacion.gridx = 0;
        JLabel lblUsuario = new JLabel("Operador:");
        lblUsuario.setFont(Theme.FONT_BASE);
        panelPrincipal.add(lblUsuario, ubicacion);
        ubicacion.gridx = 1;
        JLabel lblUsuarioValor = new JLabel(usuarioActual.getNombreCompleto());
        lblUsuarioValor.setFont(Theme.FONT_HEADER);
        panelPrincipal.add(lblUsuarioValor, ubicacion);
        
        // Monto
        ubicacion.gridx = 0; ubicacion.gridy = 3;
        JLabel lblMonto = Accesibilidad.etiqueta("Monto ($):", txtMonto, KeyEvent.VK_M);
        lblMonto.setFont(Theme.FONT_BASE);
        panelPrincipal.add(lblMonto, ubicacion);
        ubicacion.gridx = 1;
        panelPrincipal.add(txtMonto, ubicacion);
        
        // Motivo
        ubicacion.gridx = 0; ubicacion.gridy = 4;
        JLabel lblMotivo = Accesibilidad.etiqueta("Motivo:", cmbMotivo, KeyEvent.VK_O);
        lblMotivo.setFont(Theme.FONT_BASE);
        panelPrincipal.add(lblMotivo, ubicacion);
        ubicacion.gridx = 1;
        panelPrincipal.add(cmbMotivo, ubicacion);
        
        // Descripción
        ubicacion.gridx = 0; ubicacion.gridy = 5;
        JLabel lblDescripcion = Accesibilidad.etiqueta("Descripción:", txtDescripcion, KeyEvent.VK_D);
        lblDescripcion.setFont(Theme.FONT_BASE);
        panelPrincipal.add(lblDescripcion, ubicacion);
        ubicacion.gridx = 1;
        panelPrincipal.add(txtDescripcion, ubicacion);
        
        // Instrucciones
        ubicacion.gridx = 0; ubicacion.gridy = 6; ubicacion.gridwidth = 2;
        String instruccion = esIngreso 
            ? "<html><i>Registre el ingreso de efectivo a la caja.</i></html>"
            : "<html><i>Registre el retiro de efectivo de la caja.</i></html>";
        JLabel lblInstrucciones = new JLabel(instruccion);
        lblInstrucciones.setForeground(Theme.TEXT_SECONDARY);
        lblInstrucciones.setFont(Theme.FONT_AYUDA);
        panelPrincipal.add(lblInstrucciones, ubicacion);
        return panelPrincipal;
    }

    /** Aceptar y Cancelar; en un retiro, además, el atajo a Cuentas a Pagar. */
    private JPanel armarBotones() {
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
            lblAviso.setFont(Theme.FONT_AYUDA);
            lblAviso.setForeground(Theme.TEXT_SECONDARY);
            btnIrCuentasPagar = new JButton("Ir a Cuentas a Pagar");
            btnIrCuentasPagar.setFont(Theme.FONT_CHICA);
            btnIrCuentasPagar.setToolTipText(
                "Registra el pago contra la factura y el egreso de caja, todo junto.");
            pAviso.add(lblAviso);
            pAviso.add(btnIrCuentasPagar);
            panelSur.add(pAviso, BorderLayout.NORTH);
        }
        return panelSur;
    }
    
    /** Ajustes finales de la ventana: tamaño, posición, cierre y color del botón de aceptar. */
    private void configurarVentana() {
        // pack() calcula el alto según el caso: el "Egreso" tiene una fila extra
        // ("¿Vas a pagarle a un proveedor?") que el "Ingreso" no tiene.
        pack();
        setMinimumSize(new Dimension(460, 300));
        setLocationRelativeTo(getParent());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
        
        // Ingreso en verde (positive). Egreso en naranja (warning) y no en rojo: "Registrar Egreso"
        // se corrige registrando el ingreso inverso, no es irreversible como Eliminar o Cerrar Caja
        // (ver Theme.variantForText()).
        if (esIngreso) {
            Theme.positive(btnAceptar);
        } else {
            Theme.warning(btnAceptar);
        }
        btnCancelar.setBorderPainted(false);
        btnCancelar.setFocusPainted(false);
    }
}
