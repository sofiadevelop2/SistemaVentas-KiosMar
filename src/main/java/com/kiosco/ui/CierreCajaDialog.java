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

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.sql.SQLException;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Diálogo modal de cierre de caja con arqueo. El arqueo es el control de fin de turno: se cuenta
 * el efectivo que hay físicamente en el cajón y se compara con el efectivo que el sistema espera
 * (apertura + ventas en efectivo + ingresos manuales - egresos).
 *
 * Qué ve el usuario: el resumen del turno activo (el mismo panel que "Ver Detalles" del historial de
 * caja), un campo para el monto físico contado, la diferencia calculada en vivo (verde si sobra,
 * rojo si falta) y un campo de observaciones. Acciones: "Cerrar Turno" (Alt+T o Enter en el monto)
 * y "Cancelar" (Alt+C).
 *
 * Reglas:
 * - El monto contado es obligatorio y no puede ser negativo (puede ser $0).
 * - Cerrar con sobrante o faltante está permitido: antes de cerrar se muestra el importe y se
 *   pide confirmación; la diferencia queda registrada en el turno.
 * - El permiso CAJA_APERTURA_CIERRE, los decimales y el máximo los verifica
 *   CajaService.cerrarCaja, que cierra el turno y guarda el movimiento de cierre en una
 *   sola transacción.
 * Quien lo invoca (ControlCajaPanel) consulta isTurnoCerrado() para saber si se concretó
 * el cierre y refrescar la pantalla.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - CierreCajaDialog: El monto esperado en caja se calcula acá, a partir del turno activo, y no lo
 *   recibe quien abre el diálogo: así siempre es el vigente (entre que se abre el panel de caja y
 *   se aprieta "Cerrar Caja" puede haber entrado una venta).
 * LÓGICA (lo que hace la pantalla):
 * - conectarEventos: Conecta el cálculo en vivo de la diferencia y las acciones de los botones.
 * - diferenciaCon: Contado menos esperado: positiva es sobrante y negativa es faltante.
 * - calcularDiferencia: Calcula y muestra la diferencia entre lo contado y lo esperado.
 * - actualizarResumen: Rearma el panel de resumen con el turno activo y sus totales.
 * - cerrarTurno: Acción de "Cerrar Turno".
 * - isTurnoCerrado: true si el turno quedó cerrado desde este diálogo; false si se canceló o
 *   falló.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea los campos, botones y el panel de resumen.
 * - ubicarComponentes: Ubica los componentes con GridBagLayout: resumen, monto físico, diferencia,
 *   observaciones y botones.
 * - configurarVentana: Define tamaño fijo, posición y comportamiento de cierre de la ventana.
 */
public class CierreCajaDialog extends JDialog {

    /** Service que calcula el resumen del turno y lo cierra; aplica permisos y validaciones. */
    private final CajaService cajaService;
    /** Usuario que cierra el turno; queda registrado en el movimiento de cierre y en la auditoría. */
    private final Usuario usuarioActual;
    /** Efectivo que el sistema espera encontrar en el cajón; base de la comparación con lo contado. */
    private final BigDecimal montoEsperado;

    /** Efectivo contado a mano por el cajero. */
    private JTextField txtMontoFisico;
    /** Contado menos esperado, calculado al tipear (solo lectura). */
    private JTextField txtDiferencia;
    /** Nota opcional del cajero; el service le agrega la diferencia al guardarla. */
    private JTextArea txtObservaciones;
    /** Contenedor del resumen del turno (ventas, ingresos, egresos, esperado). */
    private JPanel panelResumen;
    private JButton btnCerrarTurno;
    private JButton btnCancelar;

    /** true solo si el cierre se confirmó y el service lo guardó. */
    private boolean turnoCerrado = false;

    /**
     * El monto esperado en caja se calcula acá, a partir del turno activo, y no lo
     * recibe quien abre el diálogo: así siempre es el vigente (entre que se abre el
     * panel de caja y se aprieta "Cerrar Caja" puede haber entrado una venta).
     * Si no hay turno activo o la consulta falla, el esperado queda en cero.
     *
     * @param parent ventana sobre la que se centra
     * @param usuario quien cierra el turno; sus permisos los verifica el service al confirmar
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
            UiErrores.carga(this, "el resumen del turno", ex);
        }
        this.montoEsperado = esperado;

        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        configurarVentana();
        calcularDiferencia();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    /** Conecta el cálculo en vivo de la diferencia y las acciones de los botones. */
    private void conectarEventos() {
        txtMontoFisico.addActionListener(e -> calcularDiferencia());

        // La diferencia se recalcula con cada tecla (no sólo al apretar Enter), para ver
        // el faltante o sobrante mientras se cuenta la plata. Los tres métodos del
        // listener hacen lo mismo: insert al tipear, remove al borrar y changed, que en
        // un campo de texto simple no se dispara pero la interfaz obliga a implementarlo.
        txtMontoFisico.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { calcularDiferencia(); }
            @Override public void removeUpdate(DocumentEvent e)  { calcularDiferencia(); }
            @Override public void changedUpdate(DocumentEvent e) { calcularDiferencia(); }
        });
        
        btnCerrarTurno.addActionListener(this::cerrarTurno);
        btnCancelar.addActionListener(e -> dispose());
        
        // Enter en el monto físico intenta cerrar el turno
        txtMontoFisico.addActionListener(e -> cerrarTurno(null));
    }
    
    /** Contado menos esperado: positiva es sobrante y negativa es faltante. */
    private BigDecimal diferenciaCon(BigDecimal montoFisico) {
        return montoFisico.subtract(montoEsperado);
    }

    /**
     * Calcula y muestra la diferencia entre lo contado y lo esperado.
     *
     * Diferencia = contado - esperado: positiva es sobrante (hay más plata de la esperada), negativa
     * es faltante. Usa BigDecimal, el tipo exacto para dinero. Con el campo vacío o con un número
     * incompleto deja el recuadro en blanco.
     */
    private void calcularDiferencia() {
        try {
            String montoStr = txtMontoFisico.getText().trim();
            if (montoStr.isEmpty()) {
                txtDiferencia.setText("");
                txtDiferencia.setBackground(Theme.CARD_WHITE);
                return;
            }
            
            BigDecimal montoFisico = Formato.parsearImporte(montoStr);
            BigDecimal diferencia = diferenciaCon(montoFisico);
            
            txtDiferencia.setText(Formato.moneda(diferencia));
            
            // Se colorea según el signo de la diferencia: verde si sobra, rojo si falta, neutro si cuadra
            if (diferencia.compareTo(BigDecimal.ZERO) > 0) {
                txtDiferencia.setBackground(Theme.BADGE_ACTIVE_BG); // sobrante
                txtDiferencia.setForeground(Theme.BADGE_ACTIVE_TEXT);
            } else if (diferencia.compareTo(BigDecimal.ZERO) < 0) {
                txtDiferencia.setBackground(Theme.BADGE_DANGER_BG); // faltante
                txtDiferencia.setForeground(Theme.BADGE_DANGER_TEXT);
            } else {
                txtDiferencia.setBackground(Theme.CARD_WHITE);
                txtDiferencia.setForeground(Theme.TEXT_PRIMARY);
            }
            
        } catch (NumberFormatException ex) {
            // Número a medio escribir ("1.", "-"): con el listener de texto ocurre en casi
            // cada tecla, por lo que no se informa como error; se deja el recuadro neutro.
            // Cerrar el turno con un monto inválido se avisa en cerrarTurno().
            txtDiferencia.setText("");
            txtDiferencia.setBackground(Theme.CARD_WHITE);
            txtDiferencia.setForeground(Theme.TEXT_PRIMARY);
        }
    }
    
    /**
     * Rearma el panel de resumen con el turno activo y sus totales. Si no hay turno o la consulta
     * falla, el panel se muestra sin datos.
     */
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
    
    /**
     * Acción de "Cerrar Turno".
     *
     * Pasos: 1) validar que haya un monto y que no sea negativo, 2) calcular la diferencia contra el
     * esperado, 3) pedir confirmación indicando si hay sobrante, faltante o si cuadra exacto,
     * 4) si confirma, CajaService.cerrarCaja verifica el permiso, cierra el turno y audita,
     * 5) avisar el resultado y cerrar el diálogo.
     *
     * Sin permiso se informa como tal (no como falla del sistema); si falla la base, el service ya
     * deshizo todo (rollback) y se muestra el error.
     */
    private void cerrarTurno(ActionEvent e) {
        String montoStr = txtMontoFisico.getText().trim();
        
        if (montoStr.isEmpty()) {
            Avisos.error(this, "Debe ingresar el monto físico en caja");
            txtMontoFisico.requestFocus();
            return;
        }
        
        try {
            BigDecimal montoFisico = Formato.parsearImporte(montoStr);
            if (montoFisico.compareTo(BigDecimal.ZERO) < 0) {
                Avisos.error(this, "El monto físico no puede ser negativo");
                txtMontoFisico.requestFocus();
                return;
            }
            String observaciones = txtObservaciones.getText().trim();

            // Confirmación: se avisa el sobrante o faltante antes de cerrar definitivamente el turno
            BigDecimal diferencia = diferenciaCon(montoFisico);
            String mensajeConfirmacion;
            if (diferencia.compareTo(BigDecimal.ZERO) > 0) {
                mensajeConfirmacion = "Hay un SOBRANTE de "
                    + Formato.moneda(diferencia.abs())
                    + "\n\n¿Confirma el cierre del turno?";
            } else if (diferencia.compareTo(BigDecimal.ZERO) < 0) {
                mensajeConfirmacion = "Hay un FALTANTE de "
                    + Formato.moneda(diferencia.abs())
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
                
                Avisos.info(this, "Turno cerrado exitosamente\n" +
                    "Diferencia: " + Formato.moneda(diferencia));
                
                dispose();
            }
            
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        } catch (NumberFormatException ex) {
            Avisos.error(this, "Monto inválido");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            // Reglas de negocio de cerrarCaja (más de 2 decimales, monto excesivo, no hay caja abierta).
            Avisos.advertencia(this, ex.getMessage());
        } catch (SQLException ex) {
            UiErrores.operacion(this, "cerrar la caja", ex);
        }
    }
    
    /** @return true si el turno quedó cerrado desde este diálogo; false si se canceló o falló. */
    public boolean isTurnoCerrado() {
        return turnoCerrado;
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    /** Crea los campos, botones y el panel de resumen. */
    private void construirPantalla() {
        txtMontoFisico = new JTextField(15);
        txtMontoFisico.setFont(Theme.FONT_TITULO);
        txtMontoFisico.setHorizontalAlignment(JTextField.RIGHT);
        
        txtDiferencia = new JTextField(15);
        txtDiferencia.setFont(Theme.FONT_TITULO);
        txtDiferencia.setHorizontalAlignment(JTextField.RIGHT);
        txtDiferencia.setEditable(false);
        txtDiferencia.setFocusable(false);
        
        txtObservaciones = new JTextArea(4, 30);
        txtObservaciones.setLineWrap(true);
        txtObservaciones.setWrapStyleWord(true);
        
        btnCerrarTurno = new JButton("Cerrar Turno");
        btnCerrarTurno.setMnemonic(KeyEvent.VK_T);
        Theme.applyButtonStyle(btnCerrarTurno, "destructive");

        btnCancelar = new JButton("Cancelar");
        btnCancelar.setMnemonic(KeyEvent.VK_C);
        Theme.applyButtonStyle(btnCancelar, "secondary");
        
        // Resumen del turno: componente compartido con "Ver Detalles" del Historial de Caja
        // (ResumenTurnoPanel), para que ambas pantallas muestren lo mismo.
        panelResumen = new JPanel(new BorderLayout());
        actualizarResumen();
    }
    
    /** Ubica los componentes con GridBagLayout: resumen, monto físico, diferencia, observaciones y botones. */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        
        // Panel principal
        JPanel mainPanel = new JPanel(new GridBagLayout());
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.anchor = GridBagConstraints.WEST;
        ubicacion.fill = GridBagConstraints.HORIZONTAL;
        
        // Título del resumen
        ubicacion.gridx = 0; ubicacion.gridy = 0; ubicacion.gridwidth = 2;
        ubicacion.anchor = GridBagConstraints.CENTER;
        mainPanel.add(panelResumen, ubicacion);
        
        ubicacion.anchor = GridBagConstraints.WEST;
        ubicacion.gridwidth = 1;
        
        // Monto físico
        ubicacion.gridx = 0; ubicacion.gridy = 1;
        mainPanel.add(Accesibilidad.etiqueta("Monto físico en caja:", txtMontoFisico, KeyEvent.VK_M), ubicacion);
        
        ubicacion.gridx = 1; ubicacion.gridy = 1;
        mainPanel.add(txtMontoFisico, ubicacion);
        
        // Diferencia
        ubicacion.gridx = 0; ubicacion.gridy = 2;
        mainPanel.add(Accesibilidad.etiqueta("Diferencia:", txtDiferencia, 0), ubicacion);
        
        ubicacion.gridx = 1; ubicacion.gridy = 2;
        mainPanel.add(txtDiferencia, ubicacion);
        
        // Observaciones
        ubicacion.gridx = 0; ubicacion.gridy = 3; ubicacion.gridwidth = 2; ubicacion.fill = GridBagConstraints.BOTH;
        ubicacion.weightx = 1.0; ubicacion.weighty = 1.0;
        mainPanel.add(Accesibilidad.etiqueta("Observaciones:", txtObservaciones, KeyEvent.VK_O), ubicacion);
        
        ubicacion.gridy = 4;
        JScrollPane scrollObservaciones = new JScrollPane(txtObservaciones);
        mainPanel.add(scrollObservaciones, ubicacion);
        
        // Botones
        ubicacion.gridy = 5; ubicacion.gridwidth = 1; ubicacion.fill = GridBagConstraints.NONE; ubicacion.weightx = 0; ubicacion.weighty = 0;
        ubicacion.anchor = GridBagConstraints.CENTER;
        
        JPanel panelBotones = new JPanel(new FlowLayout());
        panelBotones.add(btnCerrarTurno);
        panelBotones.add(btnCancelar);
        
        ubicacion.gridx = 0; ubicacion.gridwidth = 2;
        mainPanel.add(panelBotones, ubicacion);
        
        add(mainPanel, BorderLayout.CENTER);
    }
    
    /** Define tamaño fijo, posición y comportamiento de cierre de la ventana. */
    private void configurarVentana() {
        setSize(500, 400);
        setLocationRelativeTo(getParent());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
    }
}
