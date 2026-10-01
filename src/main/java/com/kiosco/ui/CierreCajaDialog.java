package com.kiosco.ui;

import com.kiosco.model.Usuario;
import com.kiosco.model.CajaTurno;
import com.kiosco.service.CajaService;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class CierreCajaDialog extends JDialog {

    private final CajaService cajaService;
    private final Usuario usuarioActual;
    private final BigDecimal montoEsperado;

    private JTextField txtMontoFisico;
    private JTextField txtDiferencia;
    private JTextArea txtObservaciones;
    private JPanel panelResumen;
    private JButton btnCerrarTurno;
    private JButton btnCancelar;

    private boolean turnoCerrado = false;

    /**
     * El esperado ya no se recibe por parámetro: se calcula acá, del turno activo.
     *
     * Antes lo pasaba ControlCajaPanel con su propia llamada al service. No estaba
     * mal, pero eran dos lugares desde donde podía llegar el número, y el diálogo
     * no tenía forma de saber si el que le dieron seguía siendo el vigente — entre
     * que se abre el panel y se aprieta "Cerrar Caja" puede haber entrado una venta.
     */
    public CierreCajaDialog(Frame parent, Usuario usuario) {
        super(parent, "Cierre de Caja - Arqueo", true);
        this.usuarioActual = usuario;
        this.cajaService = new CajaService();

        BigDecimal esperado = BigDecimal.ZERO;
        try {
            CajaTurno activo = cajaService.getTurnoActivo();
            if (activo != null) esperado = cajaService.resumirTurno(activo).esperado;
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "el resumen del turno", ex);
        }
        this.montoEsperado = esperado;

        initializeComponents();
        setupLayout();
        setupEvents();
        setupWindow();
        calcularDiferencia();
    }
    
    private void initializeComponents() {
        txtMontoFisico = new JTextField(15);
        txtMontoFisico.setFont(new Font("Arial", Font.BOLD, 16));
        txtMontoFisico.setHorizontalAlignment(JTextField.RIGHT);
        
        txtDiferencia = new JTextField(15);
        txtDiferencia.setFont(new Font("Arial", Font.BOLD, 16));
        txtDiferencia.setHorizontalAlignment(JTextField.RIGHT);
        txtDiferencia.setEditable(false);
        txtDiferencia.setFocusable(false);
        
        txtObservaciones = new JTextArea(4, 30);
        txtObservaciones.setLineWrap(true);
        txtObservaciones.setWrapStyleWord(true);
        
        btnCerrarTurno = new JButton("Cerrar Turno");
        com.kiosco.util.Theme.applyButtonStyle(btnCerrarTurno, "destructive");

        btnCancelar = new JButton("Cancelar");
        com.kiosco.util.Theme.applyButtonStyle(btnCancelar, "secondary");
        
        // Resumen del turno: el MISMO componente que usa "Ver Detalles" en el
        // Historial de Caja. Antes las dos pantallas armaban estas líneas por
        // separado, con las mismas llamadas al service escritas dos veces.
        panelResumen = new JPanel(new BorderLayout());
        actualizarResumen();
    }
    
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        // Panel principal
        JPanel mainPanel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        
        // Título del resumen
        gbc.gridx = 0; gbc.gridy = 0; gbc.gridwidth = 2;
        gbc.anchor = GridBagConstraints.CENTER;
        mainPanel.add(panelResumen, gbc);
        
        gbc.anchor = GridBagConstraints.WEST;
        gbc.gridwidth = 1;
        
        // Monto físico
        gbc.gridx = 0; gbc.gridy = 1;
        mainPanel.add(new JLabel("Monto físico en caja:"), gbc);
        
        gbc.gridx = 1; gbc.gridy = 1;
        mainPanel.add(txtMontoFisico, gbc);
        
        // Diferencia
        gbc.gridx = 0; gbc.gridy = 2;
        mainPanel.add(new JLabel("Diferencia:"), gbc);
        
        gbc.gridx = 1; gbc.gridy = 2;
        mainPanel.add(txtDiferencia, gbc);
        
        // Observaciones
        gbc.gridx = 0; gbc.gridy = 3; gbc.gridwidth = 2; gbc.fill = GridBagConstraints.BOTH;
        gbc.weightx = 1.0; gbc.weighty = 1.0;
        mainPanel.add(new JLabel("Observaciones:"), gbc);
        
        gbc.gridy = 4;
        JScrollPane scrollObservaciones = new JScrollPane(txtObservaciones);
        mainPanel.add(scrollObservaciones, gbc);
        
        // Botones
        gbc.gridy = 5; gbc.gridwidth = 1; gbc.fill = GridBagConstraints.NONE; gbc.weightx = 0; gbc.weighty = 0;
        gbc.anchor = GridBagConstraints.CENTER;
        
        JPanel panelBotones = new JPanel(new FlowLayout());
        panelBotones.add(btnCerrarTurno);
        panelBotones.add(btnCancelar);
        
        gbc.gridx = 0; gbc.gridwidth = 2;
        mainPanel.add(panelBotones, gbc);
        
        add(mainPanel, BorderLayout.CENTER);
    }
    
    private void setupEvents() {
        txtMontoFisico.addActionListener(e -> calcularDiferencia());

        // La diferencia se recalcula con cada tecla, no solo al apretar Enter:
        // contar la plata y ver el faltante recién al confirmar obliga a volver
        // atrás. Los tres métodos hacen lo mismo porque a un JTextField le
        // llegan los tres (insert al tipear, remove al borrar, changed nunca en
        // un documento sin atributos, pero se implementa igual por contrato).
        txtMontoFisico.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { calcularDiferencia(); }
            @Override public void removeUpdate(DocumentEvent e)  { calcularDiferencia(); }
            @Override public void changedUpdate(DocumentEvent e) { calcularDiferencia(); }
        });
        
        btnCerrarTurno.addActionListener(this::handleCerrarTurno);
        btnCancelar.addActionListener(e -> dispose());
        
        // Enter en monto físico
        txtMontoFisico.addActionListener(e -> handleCerrarTurno(null));
    }
    
    private void setupWindow() {
        setSize(500, 400);
        setLocationRelativeTo(getParent());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
    }
    
    private void calcularDiferencia() {
        try {
            String montoStr = txtMontoFisico.getText().trim();
            if (montoStr.isEmpty()) {
                txtDiferencia.setText("");
                txtDiferencia.setBackground(Color.WHITE);
                return;
            }
            
            BigDecimal montoFisico = new BigDecimal(montoStr);
            BigDecimal diferencia = montoFisico.subtract(montoEsperado);
            
            txtDiferencia.setText(com.kiosco.util.Formato.moneda(diferencia));
            
            // Colorear según el signo
            if (diferencia.compareTo(BigDecimal.ZERO) > 0) {
                txtDiferencia.setBackground(new Color(144, 238, 144)); // Verde - sobrante
                txtDiferencia.setForeground(Color.BLACK);
            } else if (diferencia.compareTo(BigDecimal.ZERO) < 0) {
                txtDiferencia.setBackground(new Color(255, 205, 210)); // Rojo - faltante
                txtDiferencia.setForeground(Color.BLACK);
            } else {
                txtDiferencia.setBackground(Color.WHITE);
                txtDiferencia.setForeground(Color.BLACK);
            }
            
        } catch (NumberFormatException ex) {
            // Numero a medio escribir ("1.", "-"): con el DocumentListener esto
            // pasa en casi cada tecla, asi que no es un error que mostrar sino un
            // "todavia no se". Se deja el recuadro neutro y se espera. Cerrar el
            // turno con un monto invalido sigue avisando en handleCerrarTurno().
            txtDiferencia.setText("");
            txtDiferencia.setBackground(Color.WHITE);
            txtDiferencia.setForeground(Color.BLACK);
        }
    }
    
    private void actualizarResumen() {
        panelResumen.removeAll();
        try {
            CajaTurno turnoActivo = cajaService.getTurnoActivo();
            panelResumen.add(new ResumenTurnoPanel(turnoActivo,
                turnoActivo != null ? cajaService.resumirTurno(turnoActivo) : null,
                "Resumen del Turno"), BorderLayout.CENTER);
        } catch (SQLException ex) {
            panelResumen.add(new ResumenTurnoPanel(null, null, "Resumen del Turno"),
                BorderLayout.CENTER);
        }
        panelResumen.revalidate();
        panelResumen.repaint();
    }
    
    private void handleCerrarTurno(ActionEvent e) {
        String montoStr = txtMontoFisico.getText().trim();
        
        if (montoStr.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                "Debe ingresar el monto físico en caja",
                "Error",
                JOptionPane.ERROR_MESSAGE);
            txtMontoFisico.requestFocus();
            return;
        }
        
        try {
            BigDecimal montoFisico = new BigDecimal(montoStr);
            if (montoFisico.compareTo(BigDecimal.ZERO) < 0) {
                JOptionPane.showMessageDialog(this,
                    "El monto físico no puede ser negativo",
                    "Error",
                    JOptionPane.ERROR_MESSAGE);
                txtMontoFisico.requestFocus();
                return;
            }
            String observaciones = txtObservaciones.getText().trim();

            // Confirmación
            BigDecimal diferencia = montoFisico.subtract(montoEsperado);
            String mensajeConfirmacion;
            if (diferencia.compareTo(BigDecimal.ZERO) > 0) {
                mensajeConfirmacion = "Hay un SOBRANTE de "
                    + com.kiosco.util.Formato.moneda(diferencia.abs())
                    + "\n\n¿Confirma el cierre del turno?";
            } else if (diferencia.compareTo(BigDecimal.ZERO) < 0) {
                mensajeConfirmacion = "Hay un FALTANTE de "
                    + com.kiosco.util.Formato.moneda(diferencia.abs())
                    + "\n\n¿Confirma el cierre del turno?";
            } else {
                mensajeConfirmacion = "La caja cuadra exacto\n\n¿Confirma el cierre del turno?";
            }
            
            int opcion = JOptionPane.showConfirmDialog(
                this,
                mensajeConfirmacion,
                "Confirmar Cierre",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE
            );
            
            if (opcion == JOptionPane.YES_OPTION) {
                cajaService.cerrarCaja(montoFisico, observaciones, usuarioActual);
                
                turnoCerrado = true;
                
                JOptionPane.showMessageDialog(this,
                    "Turno cerrado exitosamente\n" +
                    "Diferencia: $" + com.kiosco.util.Formato.numero(diferencia),
                    "Éxito",
                    JOptionPane.INFORMATION_MESSAGE);
                
                dispose();
            }
            
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this,
                "Monto inválido",
                "Error",
                JOptionPane.ERROR_MESSAGE);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.operacion(this, "cerrar la caja", ex);
        }
    }
    
    public boolean isTurnoCerrado() {
        return turnoCerrado;
    }
}
