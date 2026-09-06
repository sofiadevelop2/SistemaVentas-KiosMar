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

public class MovimientoManualDialog extends JDialog {
    
    private final CajaService cajaService;
    private final Usuario usuarioActual;
    private final boolean esIngreso;
    
    private JTextField txtMonto;
    private JComboBox<String> cmbMotivo;
    private JTextField txtDescripcion;
    private JButton btnAceptar;
    private JButton btnCancelar;
    /** Solo se crea en el retiro; en el ingreso queda null. */
    private JButton btnIrCuentasPagar;
    
    private boolean aceptado = false;
    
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
    
    private void initializeComponents() {
        txtMonto = new JTextField(15);
        txtMonto.setFont(new java.awt.Font("Arial", java.awt.Font.PLAIN, 14));
        
        cmbMotivo = new JComboBox<>();
        if (esIngreso) {
            cmbMotivo.addItem("Traje más cambio");
            cmbMotivo.addItem("Ingreso extra");
            cmbMotivo.addItem("Devolución de proveedor");
            cmbMotivo.addItem("Otro ingreso");
        } else {
            // "Pago de proveedor" NO va acá: este retiro saca el efectivo del cajón
            // pero no descuenta el saldo de la factura, así que el proveedor queda
            // figurando como impago. El camino completo es Cuentas a Pagar, que
            // registra el pago Y el egreso de caja en la misma transacción.
            // Para eso está el botón "Ir a Cuentas a Pagar" abajo.
            cmbMotivo.addItem("Gasto operativo");
            cmbMotivo.addItem("Pago de servicios");
            cmbMotivo.addItem("Retiro personal");
            cmbMotivo.addItem("Otro egreso");
        }
        cmbMotivo.setEditable(true);
        cmbMotivo.setFont(new java.awt.Font("Arial", java.awt.Font.PLAIN, 12));
        
        txtDescripcion = new JTextField(30);
        txtDescripcion.setFont(new java.awt.Font("Arial", java.awt.Font.PLAIN, 12));
        btnAceptar = new JButton(esIngreso ? "Registrar Ingreso" : "Registrar Egreso");
        btnCancelar = new JButton("Cancelar");
    }
    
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
        lblTitulo.setFont(new java.awt.Font("Arial", java.awt.Font.BOLD, 16));
        panelPrincipal.add(lblTitulo, gbc);
        
        // Espacio
        gbc.gridy = 1;
        panelPrincipal.add(new JLabel(" "), gbc);
        
        // Usuario
        gbc.gridy = 2; gbc.gridwidth = 1;
        gbc.gridx = 0;
        JLabel lblUsuario = new JLabel("Operador:");
        lblUsuario.setFont(new java.awt.Font("Arial", java.awt.Font.PLAIN, 12));
        panelPrincipal.add(lblUsuario, gbc);
        gbc.gridx = 1;
        JLabel lblUsuarioValor = new JLabel(usuarioActual.getNombreCompleto());
        lblUsuarioValor.setFont(new java.awt.Font("Arial", java.awt.Font.BOLD, 12));
        panelPrincipal.add(lblUsuarioValor, gbc);
        
        // Monto
        gbc.gridx = 0; gbc.gridy = 3;
        JLabel lblMonto = new JLabel("Monto ($):");
        lblMonto.setFont(new java.awt.Font("Arial", java.awt.Font.PLAIN, 12));
        panelPrincipal.add(lblMonto, gbc);
        gbc.gridx = 1;
        panelPrincipal.add(txtMonto, gbc);
        
        // Motivo
        gbc.gridx = 0; gbc.gridy = 4;
        JLabel lblMotivo = new JLabel("Motivo:");
        lblMotivo.setFont(new java.awt.Font("Arial", java.awt.Font.PLAIN, 12));
        panelPrincipal.add(lblMotivo, gbc);
        gbc.gridx = 1;
        panelPrincipal.add(cmbMotivo, gbc);
        
        // Descripción
        gbc.gridx = 0; gbc.gridy = 5;
        JLabel lblDescripcion = new JLabel("Descripción:");
        lblDescripcion.setFont(new java.awt.Font("Arial", java.awt.Font.PLAIN, 12));
        panelPrincipal.add(lblDescripcion, gbc);
        gbc.gridx = 1;
        panelPrincipal.add(txtDescripcion, gbc);
        
        // Instrucciones
        gbc.gridx = 0; gbc.gridy = 6; gbc.gridwidth = 2;
        String instruccion = esIngreso 
            ? "<html><i>Registre el ingreso de efectivo a la caja.</i></html>"
            : "<html><i>Registre el retiro de efectivo de la caja.</i></html>";
        JLabel lblInstrucciones = new JLabel(instruccion);
        lblInstrucciones.setForeground(java.awt.Color.GRAY);
        lblInstrucciones.setFont(new java.awt.Font("Arial", java.awt.Font.ITALIC, 11));
        panelPrincipal.add(lblInstrucciones, gbc);
        
        // Panel de botones
        JPanel panelBotones = new JPanel(new FlowLayout());
        panelBotones.setBorder(BorderFactory.createEmptyBorder(15, 0, 0, 0));
        panelBotones.add(btnAceptar);
        panelBotones.add(btnCancelar);

        JPanel panelSur = new JPanel(new BorderLayout());
        panelSur.add(panelBotones, BorderLayout.CENTER);

        // Solo en el retiro: quien venía a sacar plata para pagarle a un proveedor
        // ya no encuentra ese motivo en el combo, así que hay que decirle a dónde ir
        // en vez de dejarlo buscando.
        if (!esIngreso) {
            JPanel pAviso = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 0));
            pAviso.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
            JLabel lblAviso = new JLabel("¿Vas a pagarle a un proveedor?");
            lblAviso.setFont(new java.awt.Font("Arial", java.awt.Font.ITALIC, 11));
            lblAviso.setForeground(java.awt.Color.GRAY);
            btnIrCuentasPagar = new JButton("Ir a Cuentas a Pagar");
            btnIrCuentasPagar.setFont(new java.awt.Font("Arial", java.awt.Font.PLAIN, 11));
            btnIrCuentasPagar.setToolTipText(
                "Registra el pago contra la factura y el egreso de caja, todo junto.");
            pAviso.add(lblAviso);
            pAviso.add(btnIrCuentasPagar);
            panelSur.add(pAviso, BorderLayout.NORTH);
        }

        add(panelPrincipal, BorderLayout.CENTER);
        add(panelSur, BorderLayout.SOUTH);
    }
    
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
                    JOptionPane.showMessageDialog(this,
                        "Buscá Proveedores → Cuentas a Pagar en el menú.",
                        "Cuentas a Pagar", JOptionPane.INFORMATION_MESSAGE);
                }
            });
        }
        
        // Enter key para aceptar
        txtMonto.addActionListener(this::handleAceptar);
        txtDescripcion.addActionListener(this::handleAceptar);
        
        // Actualizar descripción cuando cambia el motivo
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
    
    private void setupDialog() {
        setSize(500, 350);
        setLocationRelativeTo(getParent());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
        
        // Configurar colores según tipo
        if (esIngreso) {
            btnAceptar.setBackground(new java.awt.Color(46, 125, 50));
            btnAceptar.setForeground(java.awt.Color.WHITE);
        } else {
            btnAceptar.setBackground(new java.awt.Color(211, 47, 47));
            btnAceptar.setForeground(java.awt.Color.WHITE);
        }
        btnAceptar.setOpaque(true);
        btnAceptar.setBorderPainted(false);
        btnAceptar.setFocusPainted(false);
        
        // Estilo para botón Cancelar
        btnCancelar.setBackground(new java.awt.Color(108, 117, 125));
        btnCancelar.setForeground(java.awt.Color.WHITE);
        btnCancelar.setOpaque(true);
        btnCancelar.setBorderPainted(false);
        btnCancelar.setFocusPainted(false);
    }
    
    private void handleAceptar(ActionEvent e) {
        try {
            String montoStr = txtMonto.getText().trim();
            
            if (montoStr.isEmpty()) {
                JOptionPane.showMessageDialog(this, 
                    "Debe ingresar el monto", 
                    "Error", JOptionPane.ERROR_MESSAGE);
                txtMonto.requestFocus();
                return;
            }
            
            BigDecimal monto;
            try {
                monto = new BigDecimal(montoStr);
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, 
                    "El monto ingresado no es válido", 
                    "Error", JOptionPane.ERROR_MESSAGE);
                txtMonto.requestFocus();
                return;
            }
            
            if (monto.compareTo(BigDecimal.ZERO) <= 0) {
                JOptionPane.showMessageDialog(this, 
                    "El monto debe ser mayor a cero", 
                    "Error", JOptionPane.ERROR_MESSAGE);
                txtMonto.requestFocus();
                return;
            }
            
            String motivo = (String) cmbMotivo.getSelectedItem();
            String descripcion = txtDescripcion.getText().trim();
            
            if (descripcion.isEmpty()) {
                descripcion = motivo;
            }
            
            // Confirmar operación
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
                // Registrar movimiento
                if (esIngreso) {
                    cajaService.registrarIngreso(monto, descripcion, usuarioActual);
                } else {
                    cajaService.registrarEgreso(monto, descripcion, usuarioActual);
                }
                
                JOptionPane.showMessageDialog(this, 
                    (esIngreso ? "Ingreso" : "Egreso") + " registrado correctamente", 
                    "Éxito", JOptionPane.INFORMATION_MESSAGE);
                
                aceptado = true;
                dispose();
            }
            
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.operacion(this, "registrar el movimiento de caja", ex);
        } catch (IllegalStateException ex) {
            JOptionPane.showMessageDialog(this, 
                ex.getMessage(), 
                "Advertencia", JOptionPane.WARNING_MESSAGE);
        }
    }
    
    private void handleCancelar(ActionEvent e) {
        aceptado = false;
        dispose();
    }
    
    public boolean isAceptado() {
        return aceptado;
    }
}
