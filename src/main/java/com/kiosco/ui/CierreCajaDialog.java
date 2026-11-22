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
     * 1) Ventana modal, quién cierra y el service.
     * 2) Calcular el efectivo esperado del turno activo.
     * 3) Armar la pantalla y mostrar la diferencia inicial (vacía).
     *
     * @param parent ventana sobre la que se centra
     * @param usuario quien cierra el turno; sus permisos los verifica el service al confirmar
     */
    public CierreCajaDialog(Frame parent, Usuario usuario) {
        // 1) Ventana modal, usuario y service.
        super(parent, "Cierre de Caja - Arqueo", true);
        this.usuarioActual = usuario;
        this.cajaService = new CajaService();

        // 2) Efectivo esperado del turno activo (cero si no hay o si falla la lectura).
        BigDecimal esperado = BigDecimal.ZERO;
        try {
            CajaTurno activo = cajaService.getTurnoActivo();
            if (activo != null) esperado = cajaService.resumirTurno(activo).esperado;
        } catch (SQLException ex) {
            UiErrores.carga(this, "el resumen del turno", ex);
        }
        this.montoEsperado = esperado;

        // 3) Armar la pantalla.
        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        configurarVentana();
        calcularDiferencia();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    /**
     * Conecta el cálculo en vivo de la diferencia y las acciones de los botones.
     * 1) La diferencia se recalcula con Enter y con cada tecla en el monto contado.
     * 2) "Cerrar Turno" cierra; "Cancelar" cierra la ventana sin hacer nada.
     * 3) Enter en el monto también intenta cerrar el turno.
     */
    private void conectarEventos() {
        // 1) Diferencia en vivo: con Enter...
        txtMontoFisico.addActionListener(e -> calcularDiferencia());

        // ...y con cada tecla (no sólo al apretar Enter), para ver
        // el faltante o sobrante mientras se cuenta la plata. Los tres métodos del
        // listener hacen lo mismo: insert al tipear, remove al borrar y changed, que en
        // un campo de texto simple no se dispara pero la interfaz obliga a implementarlo.
        txtMontoFisico.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { calcularDiferencia(); }
            @Override public void removeUpdate(DocumentEvent e)  { calcularDiferencia(); }
            @Override public void changedUpdate(DocumentEvent e) { calcularDiferencia(); }
        });
        
        // 2) Botones.
        btnCerrarTurno.addActionListener(this::cerrarTurno);
        btnCancelar.addActionListener(e -> dispose());
        
        // 3) Enter en el monto físico intenta cerrar el turno.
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
     * es faltante. Usa BigDecimal, el tipo exacto para dinero.
     * 1) Campo vacío: recuadro en blanco.
     * 2) Calcular y mostrar la diferencia.
     * 3) Pintarla: verde si sobra, rojo si falta, neutro si cuadra.
     * Si el número está a medio escribir: recuadro en blanco, sin avisar.
     */
    private void calcularDiferencia() {
        try {
            // 1) Campo vacío.
            String montoStr = txtMontoFisico.getText().trim();
            if (montoStr.isEmpty()) {
                txtDiferencia.setText("");
                txtDiferencia.setBackground(Theme.CARD_WHITE);
                return;
            }
            
            // 2) Calcular y mostrar.
            BigDecimal montoFisico = Formato.parsearImporte(montoStr);
            BigDecimal diferencia = diferenciaCon(montoFisico);
            
            txtDiferencia.setText(Formato.moneda(diferencia));
            
            // 3) Color según el signo: verde si sobra, rojo si falta, neutro si cuadra.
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
            // Si el número está a medio escribir ("1.", "-"): con el listener de texto ocurre en casi
            // cada tecla, por lo que no se informa como error; se deja el recuadro neutro.
            // Cerrar el turno con un monto inválido se avisa en cerrarTurno().
            txtDiferencia.setText("");
            txtDiferencia.setBackground(Theme.CARD_WHITE);
            txtDiferencia.setForeground(Theme.TEXT_PRIMARY);
        }
    }
    
    /**
     * Rearma el panel de resumen con el turno activo y sus totales.
     * 1) Vaciar el panel.
     * 2) Poner el resumen del turno activo (si falla la lectura, el resumen va sin datos).
     * 3) Redibujar.
     */
    private void actualizarResumen() {
        // 1) Vaciar.
        panelResumen.removeAll();
        // 2) Resumen del turno activo.
        try {
            CajaTurno turnoActivo = cajaService.getTurnoActivo();
            panelResumen.add(new ResumenTurnoPanel(turnoActivo,
                turnoActivo != null ? cajaService.resumirTurno(turnoActivo) : null,
                "Resumen del Turno"), BorderLayout.CENTER);
        } catch (SQLException ex) {
            panelResumen.add(new ResumenTurnoPanel(null, null, "Resumen del Turno"),
                BorderLayout.CENTER);
        }
        // 3) Redibujar.
        panelResumen.revalidate();
        panelResumen.repaint();
    }
    
    /**
     * Acción de "Cerrar Turno".
     *
     * 1) Validar que haya un monto y que no sea negativo.
     * 2) Calcular la diferencia contra el esperado.
     * 3) Pedir confirmación, diciendo si hay sobrante, faltante o si cuadra exacto.
     * 4) Si confirma: CajaService.cerrarCaja verifica el permiso, cierra el turno y queda en Logs.
     * 5) Avisar el resultado y cerrar el diálogo.
     * Si falla, según el error:
     * - SinPermisoException: se avisa que no tiene permiso.
     * - NumberFormatException: el monto no es un número.
     * - IllegalArgumentException / IllegalStateException: una regla del service (por ejemplo, ya
     *   no hay caja abierta).
     * - SQLException: falló la base; el service ya deshizo todo (rollback).
     */
    private void cerrarTurno(ActionEvent e) {
        // 1) Que haya monto y que no sea negativo.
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

            // 2) Diferencia contra el esperado.
            BigDecimal diferencia = diferenciaCon(montoFisico);

            // 3) Confirmación: se avisa el sobrante o faltante antes de cerrar definitivamente el turno.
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
                // 4) El service cierra el turno (permiso, guardado y Logs).
                cajaService.cerrarCaja(montoFisico, observaciones, usuarioActual);
                
                // 5) Avisar y cerrar.
                turnoCerrado = true;
                
                Avisos.info(this, "Turno cerrado exitosamente\n" +
                    "Diferencia: " + Formato.moneda(diferencia));
                
                dispose();
            }
            
        } catch (SinPermisoException ex) {
            // Si falla por permiso: avisar.
            UiErrores.sinPermiso(this, ex);
        } catch (NumberFormatException ex) {
            // Si el monto no es un número: avisar.
            Avisos.error(this, "Monto inválido");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            // Si falla una regla de cerrarCaja (más de 2 decimales, monto excesivo, no hay caja abierta).
            Avisos.advertencia(this, ex.getMessage());
        } catch (SQLException ex) {
            // Si falla la base: avisar (el service ya deshizo todo).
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
