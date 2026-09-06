package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.Timer;

import com.kiosco.model.CajaTurno;
import com.kiosco.model.Usuario;
import com.kiosco.service.AuditoriaService;
import com.kiosco.service.CajaService;

public class AperturaCajaDialog extends JDialog {
    
    private final CajaService cajaService;
    private final AuditoriaService auditoriaService;
    private final Usuario usuarioActual;
    
    private JTextField txtMontoApertura;
    private JTextField txtFechaHora;
    private JTextArea txtObservaciones;
    private JScrollPane scrollObservaciones;
    private JButton btnAbrirCaja;
    private JButton btnCancelar;
    private JLabel lblEstado;
    
    private boolean cajaAbierta = false;
    
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    
    public AperturaCajaDialog(Frame parent, Usuario usuario) {
        super(parent, "Apertura de Caja", true);
        this.usuarioActual = usuario;
        this.cajaService = new CajaService();
        this.auditoriaService = new AuditoriaService();
        
        initializeComponents();
        setupLayout();
        setupEvents();
        setupWindow();
        verificarEstadoCaja();
    }
    
    private void initializeComponents() {
        txtMontoApertura = new JTextField(15);
        txtFechaHora = new JTextField(20);
        txtFechaHora.setEditable(false);
        txtFechaHora.setText(LocalDateTime.now().format(DF));
        
        txtObservaciones = new JTextArea(3, 30);
        txtObservaciones.setLineWrap(true);
        txtObservaciones.setWrapStyleWord(true);
        scrollObservaciones = new JScrollPane(txtObservaciones);
        
        btnAbrirCaja = new JButton("Abrir Caja");
        com.kiosco.util.Theme.applyButtonStyle(btnAbrirCaja, "positive");

        btnCancelar = new JButton("Cancelar");
        com.kiosco.util.Theme.applyButtonStyle(btnCancelar, "secondary");
        
        lblEstado = new JLabel(" ");
        lblEstado.setForeground(Color.BLUE);
    }
    
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        // Panel principal
        JPanel mainPanel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        
        // Fecha y hora
        gbc.gridx = 0; gbc.gridy = 0;
        mainPanel.add(new JLabel("Fecha y Hora:"), gbc);
        gbc.gridx = 1; gbc.gridwidth = 2;
        mainPanel.add(txtFechaHora, gbc);
        
        // Monto de apertura
        gbc.gridx = 0; gbc.gridy = 1; gbc.gridwidth = 1;
        mainPanel.add(new JLabel("Monto Apertura $:"), gbc);
        gbc.gridx = 1;
        mainPanel.add(txtMontoApertura, gbc);
        gbc.gridx = 2;
        mainPanel.add(new JLabel("(Efectivo en caja al iniciar)"), gbc);
        
        // Observaciones
        gbc.gridx = 0; gbc.gridy = 2; gbc.gridwidth = 3;
        mainPanel.add(new JLabel("Observaciones:"), gbc);
        gbc.gridy = 3;
        mainPanel.add(scrollObservaciones, gbc);
        
        // Estado
        gbc.gridx = 0; gbc.gridy = 4; gbc.gridwidth = 3;
        mainPanel.add(lblEstado, gbc);
        
        // Botones
        gbc.gridy = 5; gbc.gridwidth = 1;
        gbc.anchor = GridBagConstraints.CENTER;
        mainPanel.add(btnAbrirCaja, gbc);
        gbc.gridx = 2;
        mainPanel.add(btnCancelar, gbc);
        
        add(mainPanel, BorderLayout.CENTER);
    }
    
    private void setupEvents() {
        btnAbrirCaja.addActionListener(this::handleAbrirCaja);
        btnCancelar.addActionListener(this::handleCancelar);
        
        // Enter en monto de apertura
        txtMontoApertura.addActionListener(this::handleAbrirCaja);
    }
    
    private void setupWindow() {
        setSize(450, 300);
        setLocationRelativeTo(getParent());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
    }
    
    private void verificarEstadoCaja() {
        try {
            if (cajaService.hayCajaAbiertaHoy()) {
                // Ya hay caja abierta hoy
                CajaTurno turnoHoy = cajaService.getTurnoActivoHoy();
                lblEstado.setText(com.kiosco.util.Theme.OK + " Caja ya abierta hoy a las " + 
                    turnoHoy.getFechaApertura().format(DateTimeFormatter.ofPattern("HH:mm")) + 
                    " por " + turnoHoy.getUsuario().getNombreCompleto());
                lblEstado.setForeground(new Color(46, 125, 50));
                btnAbrirCaja.setEnabled(false);
                txtMontoApertura.setEnabled(false);
                txtObservaciones.setEnabled(false);
                
                // Auto-cerrar después de 3 segundos
                Timer timer = new Timer(3000, e -> {
                    cajaAbierta = true;
                    dispose();
                });
                timer.setRepeats(false);
                timer.start();
            } else if (cajaService.hayCajaAbierta()) {
                // Hay caja abierta de días anteriores
                lblEstado.setText(com.kiosco.util.Theme.AVISO + " Existe caja abierta de días anteriores. Debe cerrarla primero.");
                lblEstado.setForeground(new Color(0xEA580C)); // naranja (no amarillo)
                btnAbrirCaja.setEnabled(false);
                txtMontoApertura.setEnabled(false);
                txtObservaciones.setEnabled(false);
            } else {
                // Se necesita abrir caja
                lblEstado.setText(com.kiosco.util.Theme.AVISO + " Debe abrir la caja para comenzar a operar");
                lblEstado.setForeground(new Color(0xEA580C)); // naranja (no amarillo)
                txtMontoApertura.requestFocus();
            }
        } catch (SQLException ex) {
            lblEstado.setText("Error al verificar estado de caja: " + ex.getMessage());
            lblEstado.setForeground(Color.RED);
        }
    }
    
    private void handleAbrirCaja(ActionEvent e) {
    try {
        // 1. Validar campos (Arregla el error de compilación/lógica)
        validarCampos();
        
        BigDecimal montoApertura = new BigDecimal(txtMontoApertura.getText().trim());
        cajaService.abrirCaja(usuarioActual, montoApertura);
        
        String observaciones = txtObservaciones.getText().trim();
        if (!observaciones.isEmpty()) {
            auditoriaService.registrarAccion(usuarioActual, "APERTURA_CAJA_NOTAS", "caja_turnos", 
                "monto=" + montoApertura + ", obs=" + observaciones);
        }
        
        JOptionPane.showMessageDialog(this, "Caja abierta exitosamente", "Éxito", JOptionPane.INFORMATION_MESSAGE);
        cajaAbierta = true;
        dispose();
        
    } catch (com.kiosco.constants.SinPermisoException ex) {
        com.kiosco.util.UiErrores.sinPermiso(this, ex);
    } catch (IllegalArgumentException ex) {
        JOptionPane.showMessageDialog(this, ex.getMessage(), "Validación", JOptionPane.WARNING_MESSAGE);
        txtMontoApertura.requestFocus();
    } catch (SQLException ex) {
        com.kiosco.util.UiErrores.operacion(this, "abrir la caja", ex);
    } catch (IllegalStateException ex) {
        JOptionPane.showMessageDialog(this, ex.getMessage(), "Error de Estado", JOptionPane.ERROR_MESSAGE);
    }
    }
    private void validarCampos() {
    String montoStr = txtMontoApertura.getText().trim();
    
    if (montoStr.isEmpty()) {
        throw new IllegalArgumentException("Debe ingresar el monto de apertura.");
    }
    
    try {
        BigDecimal monto = new BigDecimal(montoStr);
        if (monto.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El monto de apertura no puede ser negativo.");
        }

        // Techo razonable: $999.999 — si supera, pedir confirmación explícita
        BigDecimal TECHO = new BigDecimal("999999");
        if (monto.compareTo(TECHO) > 0) {
            int confirmacion = JOptionPane.showConfirmDialog(
                this,
                "El monto de apertura es $" + monto + ".\n¿Está seguro que es correcto?",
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
    private void handleCancelar(ActionEvent e) {
        cajaAbierta = false;
        dispose();
    }
    
    public boolean isCajaAbierta() {
        return cajaAbierta;
    }
}
