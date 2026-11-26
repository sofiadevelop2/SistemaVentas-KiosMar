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
import com.kiosco.util.MensajesDeError;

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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La ventana para abrir la caja con el efectivo para dar cambio.
// Ejemplo: rocio abre a las 8:00 con $5.000 → "Abrir Caja" → ya se puede vender.
// Al abrirse, se fija si ya hay una caja abierta:
// - Abierta hoy: lo dice (quién y a qué hora) y se cierra sola a los 3 segundos.
// - Abierta de otro día: avisa que primero hay que cerrarla.
// - Cerrada: pide el monto.
// Reglas: el monto no puede estar vacío ni ser negativo; si pasa de $999.999 pregunta (por si hay
// un cero de más). CajaService.abrirCaja revisa el permiso y guarda el turno.
// "Abrir Caja" con Alt+A o Enter; se cancela con la X.
//
// Mapa del archivo:
// - AperturaCajaDialog: Arma el diálogo y consulta de inmediato el estado de la caja.
// LÓGICA (lo que hace la pantalla):
// - conectarEventos: Las dos formas de confirmar llaman al mismo método, confirmarApertura.
// - verificarEstadoCaja: Le pregunta a CajaService si ya hay una caja abierta y deja el formulario
//   según el caso.
// - confirmarApertura: Lo que pasa al apretar "Abrir Caja" (o Enter en el monto).
// - validarCampos: Revisa el monto escrito antes de mandarlo al service.
// - dispose: Cierra la ventana.
// DISEÑO (cómo se ve):
// - construirPantalla: Crea los campos, el botón y la etiqueta de estado.
// - ubicarComponentes: Acomoda las piezas en una grilla (GridBagLayout) de 4 filas y 3 columnas.
// - configurarVentana: Tamaño, posición y cierre de la ventana.
//
// Quién lo usa: ControlCajaPanel.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - log.info / warn / error: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class AperturaCajaDialog extends JDialog {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(AperturaCajaDialog.class);

    // Service que sabe si hay turno abierto y que lo abre; aplica permisos y validaciones.
    private final CajaService cajaService;

    // Usuario que abre el turno; queda registrado como responsable de la caja.
    private final Usuario usuarioActual;
    
    // Efectivo con el que arranca el cajón; se lee como texto y se convierte a BigDecimal.
    private JTextField txtMontoApertura;
    // Fecha y hora de apertura, informativa (no editable).
    private JTextField txtFechaHora;

    private JButton btnAbrirCaja;
    // Mensaje de estado: caja ya abierta, caja vieja pendiente de cierre o falta abrir.
    private JLabel lblEstado;
    
    // Temporizador que cierra el diálogo a los 3 s cuando ya hay caja abierta; se cancela si se cierra antes.
    private Timer cierreAutomatico;
    
    // Formato de la fecha y hora que se muestra en pantalla.
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    
    // Arma el diálogo y consulta de inmediato el estado de la caja.
    //
    // 1) Configura la ventana: título y modal (bloquea la de atrás).
    // 2) Guarda quién la abre y con qué service trabaja.
    // 3) Arma la pantalla en cinco pasos y al final mira si ya hay caja abierta.
    //
    // parent = ventana sobre la que se centra y a la que bloquea mientras está abierto
    // usuario = quien abre el turno; sus permisos los verifica el service al confirmar
    public AperturaCajaDialog(Frame parent, Usuario usuario) {
        // 1) Ventana sobre "parent", con este título; true = modal.
        super(parent, "Apertura de Caja", true);

        // 2) Quién abre la caja y el service que la abre.
        this.usuarioActual = usuario;
        this.cajaService = new CajaService();

        // 3) Armar la pantalla, en este orden.
        construirPantalla();      // crear las piezas
        ubicarComponentes();      // acomodarlas
        conectarEventos();        // qué hace cada botón
        configurarVentana();      // tamaño y posición
        verificarEstadoCaja();    // ¿ya hay caja abierta?
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    // Las dos formas de confirmar llaman al mismo método, confirmarApertura.
    private void conectarEventos() {
        // Clic en "Abrir Caja".
        btnAbrirCaja.addActionListener(this::confirmarApertura);

        // Enter en el campo del monto.
        txtMontoApertura.addActionListener(this::confirmarApertura);
    }
    
    // Le pregunta a CajaService si ya hay una caja abierta y deja el formulario según el caso.
    //
    // Caso 1, abierta hoy: avisa quién y a qué hora, apaga el formulario y se cierra sola a los
    //   3 segundos.
    // Caso 2, abierta de un día anterior: avisa en rojo que hay que cerrarla primero y apaga el
    //   formulario. Abrir otra mezclaría dos jornadas en un mismo arqueo; por eso el sistema
    //   admite una sola caja abierta.
    // Caso 3, no hay ninguna: deja el cursor en el monto para escribir.
    // Si falla la consulta (SQLException): anota el error y lo muestra en rojo en la etiqueta.
    private void verificarEstadoCaja() {
        try {
            // La consulta: el turno abierto, o null si no hay. El turno sabe si se abrió hoy.
            CajaTurno turnoAbierto = cajaService.getTurnoActivo();
            if (turnoAbierto != null && turnoAbierto.seAbrioHoy()) {
                // Caso 1, abierta hoy: avisar quién y a qué hora, y apagar el formulario.
                lblEstado.setText(Theme.OK + " Caja ya abierta hoy a las " + 
                    turnoAbierto.getFechaApertura().format(DateTimeFormatter.ofPattern("HH:mm")) + 
                    " por " + turnoAbierto.getUsuario().getNombreCompleto());
                lblEstado.setForeground(Theme.BADGE_ACTIVE_TEXT);
                btnAbrirCaja.setEnabled(false);
                txtMontoApertura.setEnabled(false);
                
                // ...y cerrarse sola en 3 segundos (3000 ms), una sola vez.
                cierreAutomatico = new Timer(3000, e -> dispose());
                cierreAutomatico.setRepeats(false);
                cierreAutomatico.start();
            } else if (turnoAbierto != null) {
                // Caso 2, abierta de otro día: avisar en rojo y apagar el formulario.
                lblEstado.setText("Existe caja abierta de días anteriores. Debe cerrarla primero.");
                lblEstado.setForeground(Theme.TEXT_DANGER);
                btnAbrirCaja.setEnabled(false);
                txtMontoApertura.setEnabled(false);
            } else {
                // Caso 3, no hay ninguna: sin aviso, cursor en el monto.
                lblEstado.setText(" ");
                txtMontoApertura.requestFocus();
            }
        } catch (SQLException ex) {
            // Si falla la consulta: anotarlo en el registro y mostrarlo en rojo.
            log.error("No se pudo verificar el estado de la caja: {}", ex.getMessage(), ex);
            lblEstado.setText(UiErrores.paraEtiqueta(MensajesDeError.fallaBreve("verificar el estado de la caja", ex)));
            lblEstado.setForeground(Theme.TEXT_DANGER);
        }
    }
    
    // Lo que pasa al apretar "Abrir Caja" (o Enter en el monto).
    //
    // 1) Revisar el monto escrito (validarCampos).
    // 2) Pasarlo de texto a BigDecimal, el tipo exacto para la plata.
    // 3) Pedirle a CajaService.abrirCaja que abra el turno: ahí se controla el permiso, se
    //    guarda el turno y queda en Logs.
    // 4) Avisar que se abrió y cerrar la ventana.
    // Si falla, según el error:
    // - SinPermisoException: el usuario no puede abrir caja; se le avisa.
    // - IllegalArgumentException: el monto está mal; se muestra el motivo y el cursor vuelve al campo.
    // - IllegalStateException: ya hay una caja abierta (por ejemplo, otra PC la abrió recién).
    // - SQLException: falló la base; el service ya deshizo todo (rollback).
    private void confirmarApertura(ActionEvent e) {
        try {
            // 1) Revisar el monto escrito.
            validarCampos();

            // 2) Texto → plata (BigDecimal).
            BigDecimal montoApertura = Formato.parsearImporte(txtMontoApertura.getText());

            // 3) El service abre el turno (permiso, guardado y Logs).
            cajaService.abrirCaja(usuarioActual, montoApertura);

            // 4) Avisar y cerrar.
            Avisos.exito(this, "Caja abierta exitosamente");
            dispose();

        } catch (SinPermisoException ex) {
            // Si falla por permiso: avisar.
            UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            // Si el monto está mal: mostrar el motivo y volver al campo.
            Avisos.advertencia(this, ex.getMessage());
            txtMontoApertura.requestFocus();
        } catch (IllegalStateException ex) {
            // Si ya hay una caja abierta (por ejemplo, otra PC la abrió recién): avisar.
            Avisos.advertencia(this, ex.getMessage());
        } catch (SQLException ex) {
            // Si falla la base: avisar (el service ya deshizo todo).
            UiErrores.operacion(this, "abrir la caja", ex);
        }
    }

    // Revisa el monto escrito antes de mandarlo al service. Es una primera barrera para dar un
    // mensaje rápido: el service lo vuelve a controlar.
    //
    // 1) Que no esté vacío.
    // 2) Que sea un número y no sea negativo.
    // 3) Si pasa de $999.999, pedir confirmación: puede ser real, pero casi siempre es un cero
    //    de más.
    // Si escribieron letras (NumberFormatException), lo informa como "no es un formato numérico".
    //
    // Error (IllegalArgumentException): con el mensaje para el usuario; también si no confirma el monto alto
    private void validarCampos() {
        String montoStr = txtMontoApertura.getText().trim();

        // 1) Que no esté vacío.
        if (montoStr.isEmpty()) {
            throw new IllegalArgumentException("Debe ingresar el monto de apertura.");
        }

        try {
            // 2) Que sea un número (si no, salta al catch de abajo) y que no sea negativo.
            BigDecimal monto = Formato.parsearImporte(montoStr);
            if (monto.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("El monto de apertura no puede ser negativo.");
            }

            // 3) Más de $999.999: pedir confirmación (suele ser un cero de más).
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
            // Si escribieron letras: avisar que no es un número.
            throw new IllegalArgumentException("El monto ingresado no es un formato numérico válido.");
        }
    }

    // Cierra la ventana. Reemplaza (@Override) el dispose que viene de JDialog para hacer algo antes.
    //
    // 1) Frenar el reloj de cierre automático, si estaba andando.
    // 2) Cerrar como cualquier JDialog (super.dispose).
    @Override
    public void dispose() {
        // 1) Frenar el reloj.
        if (cierreAutomatico != null) cierreAutomatico.stop();
        // 2) Cerrar normalmente.
        super.dispose();
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    // Crea los campos, el botón y la etiqueta de estado.
    //
    // 1) Los dos campos: el monto (se escribe) y la fecha y hora (solo se lee).
    // 2) El botón "Abrir Caja", con Alt+A y estilo de botón principal.
    // 3) La etiqueta de estado, vacía hasta que verificarEstadoCaja la complete.
    private void construirPantalla() {
        // 1) Campos: monto (para escribir) y fecha y hora actual (solo lectura).
        txtMontoApertura = new JTextField(15);
        txtFechaHora = new JTextField(20);
        txtFechaHora.setEditable(false);
        txtFechaHora.setText(LocalDateTime.now().format(DF));

        // 2) Botón "Abrir Caja": Alt+A lo aprieta; estilo principal (oscuro, letras blancas).
        btnAbrirCaja = new JButton("Abrir Caja");
        btnAbrirCaja.setMnemonic(KeyEvent.VK_A);
        Theme.applyButtonStyle(btnAbrirCaja, "primary");

        // 3) Etiqueta de estado: arranca vacía (" " para que ocupe su lugar).
        lblEstado = new JLabel(" ");
        lblEstado.setForeground(Theme.TEXT_INFO);
    }
    
    // Acomoda las piezas en una grilla (GridBagLayout) de 4 filas y 3 columnas.
    //
    // Para cada pieza se cambian los datos de "ubicacion" (columna gridx, fila gridy, cuántas
    // columnas ocupa gridwidth) y se la agrega con esa ubicación.
    // Fila 0: fecha y hora. Fila 1: monto y su aclaración. Fila 2: estado. Fila 3: el botón.
    private void ubicarComponentes() {
        setLayout(new BorderLayout());

        // La grilla y la "ficha de ubicación" que se reutiliza para cada pieza (margen de 5 px).
        JPanel mainPanel = new JPanel(new GridBagLayout());
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.anchor = GridBagConstraints.WEST;
        
        // Fila 0: "Fecha y Hora:" en la columna 0 y el campo en las columnas 1 y 2.
        ubicacion.gridx = 0; ubicacion.gridy = 0;
        mainPanel.add(Accesibilidad.etiqueta("Fecha y Hora:", txtFechaHora, KeyEvent.VK_F), ubicacion);
        ubicacion.gridx = 1; ubicacion.gridwidth = 2;
        mainPanel.add(txtFechaHora, ubicacion);
        
        // Fila 1: "Monto Apertura $:", el campo y la aclaración, una columna cada uno.
        ubicacion.gridx = 0; ubicacion.gridy = 1; ubicacion.gridwidth = 1;
        mainPanel.add(Accesibilidad.etiqueta("Monto Apertura $:", txtMontoApertura, KeyEvent.VK_M), ubicacion);
        ubicacion.gridx = 1;
        mainPanel.add(txtMontoApertura, ubicacion);
        ubicacion.gridx = 2;
        mainPanel.add(new JLabel("(Efectivo en caja al iniciar)"), ubicacion);
        
        // Fila 2: el mensaje de estado, a lo ancho (3 columnas).
        ubicacion.gridx = 0; ubicacion.gridy = 2; ubicacion.gridwidth = 3;
        mainPanel.add(lblEstado, ubicacion);
        
        // Fila 3: el botón, centrado. No hay "Cancelar": se cierra con la X de la ventana.
        ubicacion.gridx = 0; ubicacion.gridy = 3; ubicacion.gridwidth = 3;
        ubicacion.anchor = GridBagConstraints.CENTER;
        mainPanel.add(btnAbrirCaja, ubicacion);
        
        // La grilla va al centro de la ventana.
        add(mainPanel, BorderLayout.CENTER);
    }
    
    // Tamaño, posición y cierre de la ventana.
    private void configurarVentana() {
        // Tamaño justo para el contenido (pack), con un mínimo. pack() deja que GridBagLayout calcule el tamaño que necesita el contenido;
        // un tamaño fijo haría colapsar los campos de fecha y monto.
        pack();
        setMinimumSize(new Dimension(420, 220));
        setLocationRelativeTo(getParent());        // centrada sobre la ventana de atrás
        setDefaultCloseOperation(DISPOSE_ON_CLOSE); // la X la cierra
        setResizable(false);                        // no se puede agrandar
    }
}
